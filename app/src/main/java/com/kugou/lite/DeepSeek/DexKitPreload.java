package com.kugou.lite.DeepSeek;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.os.SystemClock;
import android.util.Log;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import org.luckypray.dexkit.DexKitBridge;
import org.luckypray.dexkit.query.FindClass;
import org.luckypray.dexkit.query.matchers.ClassMatcher;
import org.luckypray.dexkit.result.ClassData;
import org.luckypray.dexkit.result.ClassDataList;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModule;

/**
 * 统一 DexKit 预加载（v1.20.0）。
 *
 * 背景：模块里一批 hook 点写死了 5.3.4 的类名（SplashActivity / MediaActivity / SettingFragment…）。
 * 这里把 DexKit 的「类名匹配」收进一个统一入口：
 *
 *   ① Boot 阶段（MainHook 同步相位，轻量）：只挂 Activity.onResume 探针，不碰 DexKit。
 *   ② 首个 Activity onResume：
 *        - 缓存有效（host 版本 + 模块版本都对上）→ 直接跳过，全程不跑 DexKit；
 *        - 否则弹「DexKit 预加载」进度弹窗，后台线程跑统一匹配表：
 *            · splash            = SplashActivity        （usingStrings "start MediaActivity ...."）
 *            · media             = MediaActivity         （usingStrings "handlePlayTimingColdStart openPlayerPage: "）
 *            · setting.fragment  = SettingFragment       （usingStrings "CATEGORY_KEY_9"）
 *          每一项进度推进一次进度条，全部完成写入缓存文件后**重启宿主**，
 *          重启后 cache 命中 —— 之后每次冷启动都不再跑 DexKit。
 *   ③ 各功能用 {@link #cls(String, String)} 取类名：缓存里有就用匹配值，没有就退回硬编码默认值
 *      （首次启动 / 匹配失败 / 开关关闭 都不影响既有功能）。
 *
 * 缓存文件：宿主私有 files/litemod_dexkit_cache.conf
 *   host=<宿主 versionCode>
 *   module=<模块版本>
 *   status=ok|fail
 *   <key>=<匹配到的类名>
 *
 * 开关：ModConfig.KEY_DEXKIT = "dexkitpreload"（默认开）。
 */
public final class DexKitPreload {

    private static final String TAG = MainHook.TAG;
    private static final String HOST_PKG = "com.kugou.android.lite";
    private static final String CACHE_NAME = "litemod_dexkit_cache.conf";
    /** 修改 MOD_VER → 缓存失效 → 下次启动重新匹配（匹配表变动时手动改这里） */
    private static final String MOD_VER = "1.20.0";

    // ---- 状态 ----
    private static final int S_IDLE = 0;
    private static final int S_RUNNING = 1;
    private static final int S_DONE = 2;
    private static final int S_FAILED = 3;

    private static volatile int sState = S_IDLE;
    private static volatile boolean sCacheRead = false;
    private static final Map<String, String> CACHE = new LinkedHashMap<>();

    private static XposedModule sXposed;
    private static Handler sMain;

    // ---- 弹窗 ----
    private static Dialog sDialog;
    private static Activity sDialogAct;
    private static ProgressBar sDialogPb;
    private static TextView sDialogMsg;
    private static volatile int sPct = 0;
    private static volatile String sMsg = "准备中…";

    // ---- 统一匹配表：key / 说明 ----
    private static final String[] TASK_KEYS = {"splash", "media", "setting.fragment"};
    private static final String[] TASK_DESC = {"SplashActivity（启动页）", "MediaActivity（主界面）", "SettingFragment（设置页）"};

    private DexKitPreload() {}

    // =====================================================================
    // 统一读取入口：各功能 module 用这个拿类名（缓存命中用匹配值，否则 default）
    // =====================================================================

    public static String cls(String key, String fallback) {
        ensureCache();
        String v;
        synchronized (CACHE) {
            v = CACHE.get(key);
        }
        return (v == null || v.isEmpty()) ? fallback : v;
    }

    // =====================================================================
    // 安装：只挂 Activity.onResume 探针（轻量，不跑 DexKit）
    // =====================================================================

    public static void install(XposedModule xposed, ClassLoader cl) {
        sXposed = xposed;
        sMain = new Handler(Looper.getMainLooper());
        try {
            Class<?> act = Class.forName("android.app.Activity", false, cl);
            xposed.hook(act.getDeclaredMethod("onResume"))
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(chain -> {
                        Object r = chain.proceed();
                        try {
                            Object self = chain.getThisObject();
                            if (self instanceof Activity) onActivityResumed((Activity) self);
                        } catch (Throwable t) {
                            log("onResume probe error: " + t);
                        }
                        return r;
                    });
            log("DexKitPreload installed (Activity.onResume probe)");
        } catch (Throwable t) {
            log("hook Activity.onResume failed: " + t);
        }
    }

    private static void onActivityResumed(Activity act) {
        if (sState == S_DONE || sState == S_FAILED) return;
        if (!ModConfig.isEnabled(ModConfig.KEY_DEXKIT)) {
            sState = S_DONE;
            return;
        }
        if (!isMainProcess()) return;

        if (sState == S_IDLE) {
            ensureCache();
            if (cacheValid(act)) {
                sState = S_DONE;
                log("cache valid (host=" + hostVersion(act) + ", module=" + MOD_VER + "), skip DexKit preload");
                return;
            }
            sState = S_RUNNING;
            showDialog(act);
            Thread t = new Thread(() -> runWorker(act), "kgmod-dexkit-preload");
            t.setDaemon(true);
            t.start();
            return;
        }
        if (sState == S_RUNNING) {
            // Activity 切换（SplashActivity → MediaActivity 等）→ 把弹窗重新挂到新 Activity 上
            showDialog(act);
        }
    }

    private static boolean isMainProcess() {
        String p = MainHook.PROCESS;
        return p == null || p.isEmpty() || HOST_PKG.equals(p);
    }

    // =====================================================================
    // 缓存
    // =====================================================================

    private static void ensureCache() {
        if (sCacheRead) return;
        synchronized (CACHE) {
            if (sCacheRead) return;
            File f = resolveCacheFile();
            if (f != null && f.exists()) {
                try (BufferedReader br = new BufferedReader(
                        new InputStreamReader(new FileInputStream(f), StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = br.readLine()) != null) {
                        line = line.trim();
                        if (line.isEmpty() || line.startsWith("#")) continue;
                        int eq = line.indexOf('=');
                        if (eq <= 0) continue;
                        CACHE.put(line.substring(0, eq).trim(), line.substring(eq + 1).trim());
                    }
                    log("cache loaded: " + CACHE);
                } catch (Throwable t) {
                    log("cache read failed: " + t);
                }
            }
            sCacheRead = true;
        }
    }

    /** 无 Context 时的缓存路径（与 ModConfig.resolveFile 同一套 uid 推算） */
    private static File resolveCacheFile() {
        int uid = -1;
        try {
            uid = Process.myUid();
        } catch (Throwable ignored) {
        }
        if (uid >= 0) {
            int user = uid / 100000;
            File f = new File("/data/user/" + user + "/" + HOST_PKG + "/files/" + CACHE_NAME);
            if (f.exists()) return f;
        }
        File f0 = new File("/data/user/0/" + HOST_PKG + "/files/" + CACHE_NAME);
        if (f0.exists()) return f0;
        return new File("/data/data/" + HOST_PKG + "/files/" + CACHE_NAME);
    }

    private static boolean cacheValid(Context ctx) {
        long host = hostVersion(ctx);
        synchronized (CACHE) {
            String ch = CACHE.get("host");
            String cm = CACHE.get("module");
            String st = CACHE.get("status");
            return ch != null && cm != null && st != null
                    && String.valueOf(host).equals(ch) && MOD_VER.equals(cm);
        }
    }

    private static long hostVersion(Context ctx) {
        try {
            PackageInfo pi = ctx.getPackageManager().getPackageInfo(HOST_PKG, 0);
            if (Build.VERSION.SDK_INT >= 28) return pi.getLongVersionCode();
            return pi.versionCode;
        } catch (Throwable t) {
            return -1L;
        }
    }

    private static void writeCache(Context ctx, Map<String, String> values, String status) {
        long host = hostVersion(ctx);
        StringBuilder sb = new StringBuilder();
        sb.append("# com.kugou.lite.DeepSeek DexKit preload cache\n");
        sb.append("host=").append(host).append('\n');
        sb.append("module=").append(MOD_VER).append('\n');
        sb.append("status=").append(status).append('\n');
        if (values != null) {
            for (Map.Entry<String, String> e : values.entrySet()) {
                sb.append(e.getKey()).append('=').append(e.getValue()).append('\n');
            }
        }
        try {
            File f = new File(ctx.getFilesDir(), CACHE_NAME);
            try (FileOutputStream fos = new FileOutputStream(f, false)) {
                fos.write(sb.toString().getBytes(StandardCharsets.UTF_8));
            }
            synchronized (CACHE) {
                CACHE.clear();
                CACHE.put("host", String.valueOf(host));
                CACHE.put("module", MOD_VER);
                CACHE.put("status", status);
                if (values != null) CACHE.putAll(values);
            }
            log("cache written: " + sb);
        } catch (Throwable t) {
            log("cache write failed: " + t);
        }
    }

    // =====================================================================
    // 进度弹窗（不下任何资源 id，纯代码搭）
    // =====================================================================

    private static void showDialog(Activity act) {
        if (act == null || act.isFinishing() || act.isDestroyed()) return;
        if (sDialog != null && sDialog.isShowing() && sDialogAct == act) return;
        try {
            if (sDialog != null) sDialog.dismiss();
        } catch (Throwable ignored) {
        }
        try {
            sDialog = buildDialog(act);
            sDialogAct = act;
            sDialog.show();
            applyProgressUi();
        } catch (Throwable t) {
            log("dialog show failed: " + t);
        }
    }

    private static Dialog buildDialog(Activity act) {
        final Dialog d = new Dialog(act);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);

        final int pad = dp(act, 22);
        LinearLayout root = new LinearLayout(act);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(pad, pad, pad, pad);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xFFFFFFFF);
        bg.setCornerRadius(dp(act, 18));
        root.setBackground(bg);

        TextView title = new TextView(act);
        title.setText("DexKit 预加载");
        title.setTextSize(17f);
        title.setTextColor(0xFF1A1A1A);
        root.addView(title, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView sub = new TextView(act);
        sub.setText("首次启动进行一次类名匹配，完成后自动重启");
        sub.setTextSize(12f);
        sub.setTextColor(0xFF8A8A8A);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.topMargin = dp(act, 4);
        root.addView(sub, slp);

        ProgressBar pb = new ProgressBar(act, null, android.R.attr.progressBarStyleHorizontal);
        pb.setMax(100);
        pb.setProgress(sPct);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(act, 8));
        plp.topMargin = dp(act, 16);
        root.addView(pb, plp);
        sDialogPb = pb;

        TextView msg = new TextView(act);
        msg.setText(sMsg);
        msg.setTextSize(13f);
        msg.setTextColor(0xFF444444);
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mlp.topMargin = dp(act, 10);
        root.addView(msg, mlp);
        sDialogMsg = msg;

        d.setContentView(root);
        d.setCancelable(false);
        d.setCanceledOnTouchOutside(false);
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(0));
            int width = (int) (act.getResources().getDisplayMetrics().widthPixels * 0.82f);
            w.setLayout(width, ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        return d;
    }

    private static void update(int pct, String msg) {
        sPct = pct;
        sMsg = msg;
        applyProgressUi();
    }

    private static void applyProgressUi() {
        Handler h = sMain;
        if (h == null) return;
        h.post(() -> {
            try {
                if (sDialogPb != null) sDialogPb.setProgress(sPct);
                if (sDialogMsg != null) sDialogMsg.setText(sMsg);
            } catch (Throwable ignored) {
            }
        });
    }

    private static int dp(Context ctx, int v) {
        return (int) (v * ctx.getResources().getDisplayMetrics().density + 0.5f);
    }

    // =====================================================================
    // 后台工作线程：加载 native → 建 DexKitBridge → 跑匹配表 → 写缓存 → 重启宿主
    // =====================================================================

    private static void runWorker(final Activity act) {
        final Context app = act.getApplicationContext();
        final long t0 = SystemClock.elapsedRealtime();
        try {
            update(3, "加载 DexKit native…");
            loadNative(app);

            String apkPath = app.getApplicationInfo().sourceDir;
            update(8, "初始化 DexKit…");
            Map<String, String> found = new LinkedHashMap<>();
            try (DexKitBridge bridge = DexKitBridge.create(apkPath)) {
                if (bridge == null || !bridge.isValid()) {
                    throw new IllegalStateException("DexKitBridge.create 返回无效");
                }
                for (int i = 0; i < TASK_KEYS.length; i++) {
                    final String key = TASK_KEYS[i];
                    final String desc = TASK_DESC[i];
                    update(10 + (int) (85.0 * i / TASK_KEYS.length),
                            "匹配 " + desc + "（" + (i + 1) + "/" + TASK_KEYS.length + "）");
                    long ts = SystemClock.elapsedRealtime();
                    String v = null;
                    try {
                        v = match(bridge, key);
                    } catch (Throwable t) {
                        log("match " + key + " error: " + t);
                    }
                    long cost = SystemClock.elapsedRealtime() - ts;
                    if (v != null) {
                        found.put(key, v);
                        log("match " + key + " = " + v + " (" + cost + " ms)");
                    } else {
                        log("match " + key + " = <none> (" + cost + " ms)");
                    }
                }
            }

            update(94, "写入匹配缓存…");
            writeCache(app, found, "ok");
            update(100, "匹配完成，正在重启酷狗…");
            log("DexKit preload done in " + (SystemClock.elapsedRealtime() - t0) + " ms: " + found);

            Handler h = sMain;
            if (h != null) {
                h.postDelayed(() -> restartHost(act), 700L);
            } else {
                restartHost(act);
            }
        } catch (Throwable t) {
            log("DexKit preload failed: " + t);
            try {
                writeCache(app, null, "fail");
            } catch (Throwable ignored) {
            }
            sState = S_FAILED;
            update(100, "匹配失败（不影响现有功能）：" + shortMsg(t));
            Handler h = sMain;
            if (h != null) {
                h.postDelayed(() -> {
                    try {
                        if (sDialog != null) sDialog.dismiss();
                    } catch (Throwable ignored) {
                    }
                }, 2600L);
            }
        }
    }

    /** 统一匹配表（DexKit 2.0.6 Java API） */
    private static String match(DexKitBridge bridge, String key) {
        ClassDataList list = null;
        if ("splash".equals(key)) {
            // SplashActivity：唯一使用 "start MediaActivity ...." 的类（classes8.dex）
            list = bridge.findClass(FindClass.create().matcher(
                    ClassMatcher.create().usingStrings("start MediaActivity ....")));
        } else if ("media".equals(key)) {
            // MediaActivity：唯一使用 "handlePlayTimingColdStart openPlayerPage: " 的类（classes3.dex）
            list = bridge.findClass(FindClass.create().matcher(
                    ClassMatcher.create().usingStrings("handlePlayTimingColdStart openPlayerPage: ")));
        } else if ("setting.fragment".equals(key)) {
            // SettingFragment：唯一使用 "CATEGORY_KEY_9" 的类（classes12.dex）
            list = bridge.findClass(FindClass.create().matcher(
                    ClassMatcher.create().usingStrings("CATEGORY_KEY_9")));
        }
        if (list == null || list.isEmpty()) return null;
        if (list.size() > 1) {
            StringBuilder sb = new StringBuilder();
            for (ClassData c : list) sb.append(c == null ? "null" : c.getName()).append(' ');
            log("match " + key + " 命中 " + list.size() + " 个: " + sb);
        }
        ClassData c = list.get(0);
        return c == null ? null : c.getName();
    }

    private static void restartHost(Activity act) {
        try {
            if (sDialog != null) {
                try {
                    sDialog.dismiss();
                } catch (Throwable ignored) {
                }
            }
            Intent it = act.getPackageManager().getLaunchIntentForPackage(HOST_PKG);
            if (it != null) {
                it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                act.startActivity(it);
            }
            Handler h = sMain;
            if (h != null) {
                h.postDelayed(() -> {
                    try {
                        Process.killProcess(Process.myPid());
                    } catch (Throwable ignored) {
                    }
                }, 250L);
            } else {
                Process.killProcess(Process.myPid());
            }
        } catch (Throwable t) {
            log("restartHost failed: " + t);
        }
    }

    // =====================================================================
    // native 加载：先 System.loadLibrary，失败再从模块 APK lib/<abi>/libdexkit.so 解压 System.load
    // =====================================================================

    private static void loadNative(Context app) throws Throwable {
        Throwable first = null;
        try {
            System.loadLibrary("dexkit");
            return;
        } catch (Throwable t) {
            first = t;
        }
        ApplicationInfo mi = null;
        try {
            mi = sXposed.getModuleApplicationInfo();
        } catch (Throwable t) {
            log("getModuleApplicationInfo failed: " + t);
        }
        // (a) 模块 APK 的 nativeLibraryDir（minSdk 26 → so 已解压到磁盘，直接 load）
        try {
            if (mi != null && mi.nativeLibraryDir != null) {
                File lib = new File(mi.nativeLibraryDir, "libdexkit.so");
                if (lib.exists() && lib.length() > 0) {
                    System.load(lib.getAbsolutePath());
                    log("libdexkit.so loaded from nativeLibraryDir: " + lib);
                    return;
                }
            }
        } catch (Throwable t3) {
            log("nativeLibraryDir load failed: " + t3);
        }
        // (b) 从模块 APK 里解压 lib/<abi>/libdexkit.so 到宿主私有目录再 load
        try {
            if (mi == null || mi.sourceDir == null) throw new IllegalStateException("module sourceDir null");
            String abi = pickAbi();
            File dir = new File(app.getFilesDir(), "litemod_dexkit");
            if (!dir.exists() && !dir.mkdirs()) throw new IllegalStateException("mkdirs failed: " + dir);
            File so = new File(dir, "libdexkit.so");
            extractFromZip(mi.sourceDir, "lib/" + abi + "/libdexkit.so", so);
            System.load(so.getAbsolutePath());
            log("libdexkit.so loaded from module apk (" + abi + ")");
        } catch (Throwable t2) {
            log("loadNative failed: loadLibrary=" + first + "; extract=" + t2);
            throw t2;
        }
    }

    private static String pickAbi() {
        try {
            String[] abis = Build.SUPPORTED_ABIS;
            if (abis != null) {
                for (String a : abis) {
                    if ("arm64-v8a".equals(a) || "armeabi-v7a".equals(a)
                            || "x86_64".equals(a) || "x86".equals(a)) return a;
                }
            }
        } catch (Throwable ignored) {
        }
        return "arm64-v8a";
    }

    private static void extractFromZip(String zipPath, String entryName, File out) throws Throwable {
        try (ZipFile zip = new ZipFile(zipPath)) {
            ZipEntry e = zip.getEntry(entryName);
            if (e == null) throw new IllegalStateException("zip 里没有 " + entryName);
            long size = e.getSize();
            if (out.exists() && out.length() == size && size > 0) return;
            try (InputStream in = zip.getInputStream(e);
                 OutputStream os = new FileOutputStream(out, false)) {
                byte[] buf = new byte[64 * 1024];
                int n;
                while ((n = in.read(buf)) > 0) os.write(buf, 0, n);
            }
            log("extracted " + entryName + " -> " + out + " (" + out.length() + " B)");
        }
    }

    private static String shortMsg(Throwable t) {
        String s = t == null ? "" : String.valueOf(t.getMessage());
        if (s.length() > 60) s = s.substring(0, 60) + "…";
        return s;
    }

    private static void log(String msg) {
        try {
            if (sXposed != null) sXposed.log(Log.INFO, TAG, msg);
        } catch (Throwable ignored) {
        }
        try {
            Log.i(TAG, msg);
        } catch (Throwable ignored) {
        }
    }
}
