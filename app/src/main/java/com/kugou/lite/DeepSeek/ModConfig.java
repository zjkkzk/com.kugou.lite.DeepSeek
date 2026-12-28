package com.kugou.lite.DeepSeek;

import android.content.Context;
import android.util.Log;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.io.BufferedReader;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 模块功能开关（v1.17.0）。
 *
 * 存储：宿主进程私有 files 目录下 `litemod_switches.conf`，一行一个 `key=true|false`。
 * 读取端在 onPackageLoaded 阶段（还没有 Context）直接按 uid 拼路径读文件；
 * 写入端在设置页 Dialog 里用 Context.getFilesDir() 写同一个文件。
 * 文件不存在 = 全部开启（与 v1.16.0 行为一致）。
 */
public final class ModConfig {

    private static final String TAG = MainHook.TAG;
    private static final String FILE_NAME = "litemod_switches.conf";
    private static final String PKG = "com.kugou.android.lite";

    // ---- 功能 key（与 MainHook 的 install 一一对应）----
    public static final String KEY_SIGNATURE    = "sigbypass";
    public static final String KEY_AD_BLOCK     = "adblock";
    public static final String KEY_VIP_AUTO     = "vipauto";
    public static final String KEY_DOWNLOAD     = "download";
    public static final String KEY_AI           = "ai";
    public static final String KEY_MINE_DYNAMIC = "minedynamic";
    public static final String KEY_SPEEDUP      = "speedup";
    public static final String KEY_GUIDE        = "guide";
    public static final String KEY_SETTING_TRIM = "settingstrim";
    public static final String KEY_MINE_TRIM    = "minetrim";
    public static final String KEY_NO_FREE      = "nofreeentry";
    public static final String KEY_SECOND_FLOOR = "secondfloor";
    public static final String KEY_FREE_TAB     = "freetab";
    public static final String KEY_FLOAT_PLUS   = "floatingplus";
    public static final String KEY_NO_CARDS     = "nocards";
    public static final String KEY_SEARCH_BANNER= "searchbanner";
    public static final String KEY_WX_SHARE     = "wxshare";
    public static final String KEY_SHARE_TRIM   = "sharetrim";
    public static final String KEY_EQ           = "eq";
    public static final String KEY_VIP_PAGE     = "vippage";
    public static final String KEY_NO_UPDATE    = "noupdate";
    public static final String KEY_ID3          = "id3";
    public static final String KEY_FLOATING_BAR = "floatingbar";
    public static final String KEY_LIQUID_GLASS = "liquidglass";
    public static final String KEY_GLOBAL_GLASS = "globalglass";
    public static final String KEY_DEXKIT       = "dexkitpreload";

    /** {key, 显示名, 说明} —— 设置页列表顺序（v1.18.4 起带第三列副标题） */
    public static final String[][] FEATURES = {
            {KEY_SIGNATURE,    "过签（签名伪装 + 校验绕过）", "签名伪装 + DetectUtils / cmic / libj 校验兜底"},
            {KEY_AD_BLOCK,     "去广告（广告规则表）", "优量汇 / 穿山甲 / TME 广告 SDK 拦截"},
            {KEY_VIP_AUTO,     "自动领取会员（每日畅听 + 概念VIP）", "每日自动领畅听 VIP + 概念 VIP"},
            {KEY_DOWNLOAD,     "下载解密（强制解密 + 去密文后缀）", "强制 DECRYPT + 去掉 .kgm 等密文后缀"},
            {KEY_AI,           "AI 歌曲下载解除", "解除 AI 歌曲的下载限制"},
            {KEY_MINE_DYNAMIC, "我的页：赚钱 Tab → 动态", "我的页原「赚钱」Tab 改为「动态」"},
            {KEY_SPEEDUP,      "启动加速（直落 + 去延迟 + 线程池）", "启动页直落 + 去 500ms 延迟 + 线程池开关"},
            {KEY_GUIDE,        "去首次引导页", "首次启动的引导页直接跳过"},
            {KEY_SETTING_TRIM, "设置页精简", "设置页摘掉 4 条 + 3 个分类"},
            {KEY_MINE_TRIM,    "我的页精简", "我的页白卡 / 福利行 / 一年卡 / 分类栏"},
            {KEY_NO_FREE,      "我的页：去「免」字入口", "我的页「免」字入口（源头拦截）"},
            {KEY_SECOND_FLOOR, "发现页：去下拉二楼", "发现页下拉不再进「二楼」容器"},
            {KEY_FREE_TAB,     "发现页：去「免费听」Tab", "发现页去「免费听」Tab"},
            {KEY_FLOAT_PLUS,   "发现页：去悬浮加号", "发现页去悬浮「+」加号"},
            {KEY_NO_CARDS,     "发现页：去推荐卡片 / 实验室 / 广告卡", "发现页去推荐卡片 / 实验室 / 广告卡"},
            {KEY_SEARCH_BANNER,"搜索页：去顶部 Banner", "搜索页去顶部 Banner"},
            {KEY_WX_SHARE,     "微信分享 → 系统分享", "微信分享改成系统分享"},
            {KEY_SHARE_TRIM,   "分享面板：去「微信状态」", "分享面板去「微信状态」项"},
            {KEY_EQ,           "蝰蛇音效：3D丽音Plus + 去试听弹窗", "3D丽音Plus 解锁 + 去试听弹窗"},
            {KEY_VIP_PAGE,     "会员页 H5 精简", "会员页 H5 精简"},
            {KEY_NO_UPDATE,    "禁止更新", "屏蔽更新检测与更新弹窗"},
            {KEY_ID3,          "下载写 ID3 标签 / .lrc 歌词", "下载时写 ID3 标签 / .lrc 歌词"},
            {KEY_FLOATING_BAR, "液态玻璃悬浮底栏（胶囊）", "贴底胶囊 + 液态折射（Android 13+）"},
            {KEY_LIQUID_GLASS, "悬浮底栏：液态玻璃（关=实色圆角兜底）", "关：实色圆角兜底；开：实时折射玻璃"},
            {KEY_GLOBAL_GLASS, "全局液态玻璃风格", "玻璃底图 + 搜索框 / 听歌识曲 / 播放条 / 面板 全站玻璃化"},
            {KEY_DEXKIT,       "DexKit 预加载（首次匹配后自动重启）", "首次启动进度弹窗 → DexKit 匹配类名 → 写缓存 → 重启宿主"},
    };

    private static final Map<String, Boolean> sMap = new LinkedHashMap<>();
    private static volatile boolean sLoaded = false;
    private static volatile io.github.libxposed.api.XposedModule sXposed;

    /** 让 config 的日志也进 HKP/xposed 日志（只 Log.i 的话 HKP 日志看不到） */
    public static void attach(io.github.libxposed.api.XposedModule xposed) {
        sXposed = xposed;
    }

    private ModConfig() {}

    /** 读取开关文件（文件不存在 → 空表 → isEnabled 全部返回 true） */
    public static synchronized void load() {
        sMap.clear();
        sLoaded = true;
        File f = resolveFile();
        if (f == null || !f.exists()) {
            log("config: no file, all features on");
            return;
        }
        try (BufferedReader br = new BufferedReader(
                new InputStreamReader(new FileInputStream(f), StandardCharsets.UTF_8))) {
            String line;
            while ((line = br.readLine()) != null) {
                line = line.trim();
                if (line.isEmpty() || line.startsWith("#")) continue;
                int eq = line.indexOf('=');
                if (eq <= 0) continue;
                String k = line.substring(0, eq).trim();
                String v = line.substring(eq + 1).trim();
                sMap.put(k, "true".equalsIgnoreCase(v) || "1".equals(v));
            }
            log("config: loaded " + sMap.size() + " switches from " + f);
        } catch (Throwable t) {
            log("config: read failed: " + t);
        }
    }

    /** 开关是否开启（未写过的 key 默认 true） */
    public static synchronized boolean isEnabled(String key) {
        if (!sLoaded) load();
        Boolean b = sMap.get(key);
        return b == null || b;
    }

    /** 当前开关状态数组（与 FEATURES 同序），给设置页 Dialog 用 */
    public static synchronized boolean[] readStates() {
        load();
        boolean[] out = new boolean[FEATURES.length];
        for (int i = 0; i < FEATURES.length; i++) out[i] = isEnabled(FEATURES[i][0]);
        return out;
    }

    /** 设置页保存：写进宿主进程 files 目录（与 load() 的读取路径同一份） */
    public static synchronized boolean save(Context ctx, boolean[] values) {
        try {
            File dir = ctx.getFilesDir();
            File f = new File(dir, FILE_NAME);
            StringBuilder sb = new StringBuilder();
            sb.append("# com.kugou.lite.DeepSeek switches (v1.17.0)\n");
            for (int i = 0; i < FEATURES.length; i++) {
                boolean on = i < values.length && values[i];
                sb.append(FEATURES[i][0]).append('=').append(on ? "true" : "false").append('\n');
                sMap.put(FEATURES[i][0], on);
            }
            try (FileOutputStream fos = new FileOutputStream(f, false)) {
                fos.write(sb.toString().getBytes(StandardCharsets.UTF_8));
            }
            log("config: saved " + values.length + " switches -> " + f);
            return true;
        } catch (Throwable t) {
            log("config: save failed: " + t);
            return false;
        }
    }

    /**
     * 读取路径：/data/user/<userId>/<pkg>/files/litemod_switches.conf
     * userId 由当前进程 uid 推算（uid / 100000），换用户 / 双开也能对上；
     * 同时兼容 /data/data 与 /data/user/0 两种软链写法。
     */
    private static File resolveFile() {
        int uid = -1;
        try {
            uid = android.os.Process.myUid();
        } catch (Throwable ignored) {
        }
        if (uid >= 0) {
            int user = uid / 100000;
            File f = new File("/data/user/" + user + "/" + PKG + "/files/" + FILE_NAME);
            if (f.exists()) return f;
        }
        File f0 = new File("/data/user/0/" + PKG + "/files/" + FILE_NAME);
        if (f0.exists()) return f0;
        File fd = new File("/data/data/" + PKG + "/files/" + FILE_NAME);
        if (fd.exists()) return fd;
        if (uid >= 0) {
            int user = uid / 100000;
            return new File("/data/user/" + user + "/" + PKG + "/files/" + FILE_NAME);
        }
        return f0;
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
