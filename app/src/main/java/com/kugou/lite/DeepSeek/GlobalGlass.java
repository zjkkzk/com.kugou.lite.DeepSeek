package com.kugou.lite.DeepSeek;

import android.app.Activity;
import android.content.res.Configuration;
import android.graphics.drawable.Drawable;
import android.util.DisplayMetrics;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import com.kugou.lite.DeepSeek.glass.GlassConfig;
import com.kugou.lite.DeepSeek.glass.GlassTarget;
import com.kugou.lite.DeepSeek.glass.LiquidGlass;

import java.lang.ref.WeakReference;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModule;

/**
 * 全局液态玻璃风格（v1.19.0）。
 *
 * 把 v1.18.5 设置页那套「渐变光斑底图 + LiquidGlass」铺到整个酷狗概念版（5.3.4）：
 *
 * ① 全局玻璃底图：在内容根 MainContainerLayout 的最底层（index 0）插一块 {@link GlassBackdrop}，
 *    并把「整屏实色/图片背景」的页面根清成透明 —— 全站都透出玻璃渐变底图；
 * ② HnVisualEffectLayout 通用玻璃化：宿主自己的毛玻璃容器（发现页搜索框 kg_music_search_button_glass_layout、
 *    听歌识曲 kg_music_hunter_button_glass_layout、播放页顶栏、二楼返回条…）逐个 hook onLayout，
 *    在 index 0 插 LiquidGlass（圆角 = min(45dp, 短边/2)，胶囊按钮就是半高圆角）；
 * ③ 面板玻璃：AdditionalLayout 四个 setter（迷你播放条 / 播放队列 / 分享条 / KTV 条）proceed 之后
 *    给面板套 LiquidGlass（大面板顶部圆角，全屏面板直角）；
 * ④ 底栏玻璃仍是 FloatingTabBar（v1.18.3）那一套，不动。
 *
 * 全部跟 ModConfig.KEY_GLOBAL_GLASS（globalglass）开关走；关掉 → {@link #restore()} 还原。
 * 采样源（LiquidGlass.init 的 target）：HnVisualEffectLayout 用全局底图（它就在页面背后，
 * 直接录底图＝录到那一块渐变）；面板用内容根（不是祖先时）否则底图。
 * 自愈：GlassBar 的 500ms/4s 轮询调 {@link #ensure(Activity, View)}，背景被宿主重设 / 玻璃被摘
 * 都会重新压回去。
 */
public final class GlobalGlass {

    private static final String TAG = MainHook.TAG;

    /** 我们自己的 tag（玻璃层 / 底图 / 跳过标记） */
    private static final String TAG_GLASS = "lite_global_glass";
    private static final String TAG_BACKDROP = "lite_global_backdrop";

    // ---- 玻璃参数（与底栏 / 设置页同源）----
    private static final float REFRACTION_HEIGHT_DP = 8f;
    private static final float REFRACTION_OFFSET_DP = -14f;
    private static final float BLUR_DP = 8f;
    private static final float DISPERSION = 0.35f;
    private static final float CONTRAST = 0.12f;
    private static final float WHITE_POINT = 0.10f;
    private static final float CHROMA = 1.15f;
    private static final float TINT_LIGHT = 0.10f;
    private static final float TINT_DARK = 0.22f;
    private static final long RECORD_INTERVAL_MS = 16L;
    private static final float MAX_CORNER_DP = 45f;

    /** 5.3.4 页面级背景 View（资源 id 直接写死，与 v1.18.3 底栏同一张 id 表） */
    private static final int ID_MUSIC_TOP_BG = 0x7f0a2127;        // music_top_bg_view（发现页顶部 351dp 占位）
    private static final int ID_MUSIC_TOP_BG_YUEKU = 0x7f0a2128;  // music_top_bg_view_for_yueku（发现页全屏底）
    private static final int ID_MUSIC_CONTENT = 0x7f0a2111;       // music_content_layout（发现 / 我的 页面根）
    private static final int ID_MINE_TITLE_BAR = 0x7f0a07ca;      // common_mine_title_layout（我的页顶栏）
    private static final int ID_NAV_FM1 = 0x7f0a21fa;             // 底栏 HnVisualEffectLayout（FloatingTabBar 已接管）

    /** 遍历上限：防大树爆栈/掉帧 */
    private static final int WALK_MAX_NODES = 900;
    private static final int WALK_MAX_DEPTH = 10;

    private static volatile boolean installed;
    private static volatile boolean applied;

    private static WeakReference<Activity> actRef = new WeakReference<>(null);
    private static WeakReference<View> decorRef = new WeakReference<>(null);
    private static WeakReference<ViewGroup> rootRef = new WeakReference<>(null);
    private static WeakReference<GlassBackdrop> backdropRef = new WeakReference<>(null);

    /** 被我们清掉背景的视图 → 原背景（WeakHashMap：视图销毁自动释放） */
    private static final Map<View, Drawable> CLEARED = new WeakHashMap<>();
    /** 已套玻璃的宿主（HnVisualEffectLayout / 面板） */
    private static final Set<View> GLASSED = Collections.newSetFromMap(new WeakHashMap<View, Boolean>());
    /** 待套玻璃的宿主（尺寸未就绪 / 底图还没挂上） */
    private static final List<WeakReference<View>> PENDING = new ArrayList<>();

    private static long lastLogAt;
    private static int failStreak;

    private GlobalGlass() {
    }

    public static boolean isApplied() {
        return applied;
    }

    // ------------------------------------------------------------------ 安装

    public static void install(XposedModule xposed, ClassLoader cl) {
        if (installed) return;
        installed = true;
        int n = 0;
        n += hookVisualEffect(xposed, cl);
        n += hookPanels(xposed, cl);
        GlassLog.log("全局玻璃: 安装 hook " + n + " 个");
    }

    /** HnVisualEffectLayout.onLayout → 每个毛玻璃容器套一块 LiquidGlass */
    private static int hookVisualEffect(XposedModule xposed, ClassLoader cl) {
        try {
            Class<?> cls = Class.forName(
                    "com.hihonor.uikit.transparency.api.HnVisualEffectLayout", false, cl);
            Method m = cls.getDeclaredMethod("onLayout",
                    boolean.class, int.class, int.class, int.class, int.class);
            xposed.hook(m)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(chain -> {
                        Object r = chain.proceed();
                        try {
                            Object self = chain.getThisObject();
                            if (self instanceof ViewGroup && GlassCfg.isGlobalGlass()) {
                                final ViewGroup vg = (ViewGroup) self;
                                // 在 onLayout 回调里直接 addView 会触发 "requestLayout during layout"，
                                // 投递到下一帧循环再做（已套玻璃的直接跳过，不产生额外 post）
                                if (!GLASSED.contains(vg)) vg.post(() -> scheduleVisualEffect(vg));
                            }
                        } catch (Throwable ignored) {
                        }
                        return r;
                    });
            return 1;
        } catch (Throwable t) {
            GlassLog.log("全局玻璃: hook HnVisualEffectLayout.onLayout 失败 " + t);
            return 0;
        }
    }

    /** AdditionalLayout 四个面板 setter → 面板套玻璃 */
    private static int hookPanels(XposedModule xposed, ClassLoader cl) {
        int n = 0;
        try {
            Class<?> cls = Class.forName(
                    "com.kugou.android.app.additionalui.AdditionalLayout", false, cl);
            String[] setters = {
                    "setPlayingBarRoot",       // 迷你播放条
                    "setQueuePanelRoot",       // 播放列表 / 队列抽屉
                    "setSharePlayingBarRoot",  // 分享播放条
                    "setKtvMiniBarRoot"        // KTV 条
            };
            for (final String name : setters) {
                try {
                    Method m = cls.getDeclaredMethod(name, View.class);
                    xposed.hook(m)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept(chain -> {
                                Object r = chain.proceed();
                                try {
                                    Object arg = chain.getArg(0);
                                    if (arg instanceof View && GlassCfg.isGlobalGlass()) {
                                        final View panel = (View) arg;
                                        panel.post(() -> wrapPanel(panel, 0));
                                    }
                                } catch (Throwable ignored) {
                                }
                                return r;
                            });
                    n++;
                } catch (Throwable t) {
                    GlassLog.log("全局玻璃: hook " + name + " 失败 " + t);
                }
            }
        } catch (Throwable t) {
            GlassLog.log("全局玻璃: 找不到 AdditionalLayout " + t);
        }
        return n;
    }

    // ------------------------------------------------------------------ 每轮驱动（GlassBar 调）

    /**
     * 每轮（500ms 未就绪 / 4s 已就绪）驱动一次：挂底图 → 清整屏底色 → 自愈玻璃 → 处理待办。
     */
    public static void ensure(Activity act, View decor) {
        if (act == null || decor == null) return;
        if (!GlassCfg.isGlobalGlass()) return;
        actRef = new WeakReference<>(act);
        decorRef = new WeakReference<>(decor);
        try {
            ViewGroup root = findContentRoot(decor);
            if (root == null) return;   // 主界面还没建好，下轮再试
            rootRef = new WeakReference<>(root);

            // ① 全局玻璃底图
            GlassBackdrop bd = backdropRef.get();
            if (bd == null || bd.getParent() == null) {
                bd = ensureBackdrop(act, root);
                if (bd == null) return;
            }

            // ② 清整屏背景（让底图透出来；宿主 updateSkin 重设的会被再清一次）
            clearOpaquePageBackgrounds(act, decor, root);

            // ③ 已套玻璃的宿主自愈
            verifyGlass();
            // ③' 固定宿主：我的页顶栏（不是 HnVisualEffectLayout，单独套）
            ensureFixedHost(decor, ID_MINE_TITLE_BAR);

            // ④ 待办队列（尺寸/底图就绪后补挂）
            drainPending();

            if (!applied) {
                applied = true;
                GlassLog.log("全局玻璃: 已启用 root=" + root.getClass().getSimpleName()
                        + " 已清背景=" + CLEARED.size() + " 玻璃宿主=" + GLASSED.size());
            }
        } catch (Throwable t) {
            if (failStreak++ < 5) GlassLog.log("全局玻璃 ensure 异常: " + t);
        }
    }

    /** 关开关 → 全量还原 */
    public static void restore() {
        applied = false;
        GlassBackdrop bd = backdropRef.get();
        if (bd != null) {
            try {
                ViewGroup p = (ViewGroup) bd.getParent();
                if (p != null) p.removeView(bd);
            } catch (Throwable ignored) {
            }
        }
        backdropRef = new WeakReference<>(null);
        for (View host : new ArrayList<>(GLASSED)) {
            try {
                if (host instanceof ViewGroup) {
                    LiquidGlass g = findGlassChild((ViewGroup) host);
                    if (g != null) ((ViewGroup) host).removeView(g);
                }
            } catch (Throwable ignored) {
            }
        }
        GLASSED.clear();
        PENDING.clear();
        for (Map.Entry<View, Drawable> e : CLEARED.entrySet()) {
            try {
                e.getKey().setBackground(e.getValue());
            } catch (Throwable ignored) {
            }
        }
        CLEARED.clear();
        GlassLog.log("全局玻璃: 已还原");
    }

    // ------------------------------------------------------------------ 底图

    private static ViewGroup findContentRoot(View decor) {
        try {
            return GlassTarget.INSTANCE.locate(decor, null);
        } catch (Throwable t) {
            return null;
        }
    }

    private static GlassBackdrop ensureBackdrop(Activity act, ViewGroup root) {
        try {
            GlassBackdrop bd = new GlassBackdrop(act);
            bd.setTag(TAG_BACKDROP);
            root.addView(bd, 0, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            backdropRef = new WeakReference<>(bd);
            GlassLog.log("全局玻璃: 底图已挂到 " + root.getClass().getSimpleName()
                    + " 子数=" + root.getChildCount());
            return bd;
        } catch (Throwable t) {
            GlassLog.log("全局玻璃: 挂底图失败 " + t);
            return null;
        }
    }

    // ------------------------------------------------------------------ 清整屏背景

    private static void clearOpaquePageBackgrounds(Activity act, View decor, ViewGroup root) {
        DisplayMetrics dm = act.getResources().getDisplayMetrics();
        int sw = dm.widthPixels;
        int sh = dm.heightPixels;
        int[] budget = {WALK_MAX_NODES};
        walkAndClear(root, sw, sh, 0, budget);
        // 页面级已知背景 View（发现页顶部占位 / 全屏底 / 页面根）
        clearById(decor, ID_MUSIC_TOP_BG);
        clearById(decor, ID_MUSIC_TOP_BG_YUEKU);
        clearById(decor, ID_MUSIC_CONTENT);
    }

    private static void walkAndClear(View v, int sw, int sh, int depth, int[] budget) {
        if (v == null || depth > WALK_MAX_DEPTH || budget[0] <= 0) return;
        if (TAG_GLASS.equals(v.getTag()) || TAG_BACKDROP.equals(v.getTag())) return;
        budget[0]--;
        try {
            if (v.getWidth() >= sw * 0.9f && v.getHeight() >= sh * 0.45f) {
                clearBg(v);
            }
        } catch (Throwable ignored) {
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            int n = Math.min(g.getChildCount(), 64);
            for (int i = 0; i < n; i++) walkAndClear(g.getChildAt(i), sw, sh, depth + 1, budget);
        }
    }

    private static void clearById(View decor, int id) {
        try {
            View v = decor.findViewById(id);
            if (v != null) clearBg(v);
        } catch (Throwable ignored) {
        }
    }

    private static void clearBg(View v) {
        try {
            Drawable bg = v.getBackground();
            if (bg == null) return;
            if (!CLEARED.containsKey(v)) CLEARED.put(v, bg);
            v.setBackground(null);
        } catch (Throwable ignored) {
        }
    }

    // ------------------------------------------------------------------ HnVisualEffectLayout 玻璃化

    private static void scheduleVisualEffect(ViewGroup vg) {
        if (GLASSED.contains(vg)) return;
        try {
            if (vg.getId() == ID_NAV_FM1) return;   // 底栏 fm1 由 FloatingTabBar 接管（且被它藏掉）
            if (vg.getWidth() <= 0 || vg.getHeight() <= 0) {
                addPending(vg);
                return;
            }
            ViewGroup target = pickTarget(vg);
            if (target == null) {
                addPending(vg);
                return;
            }
            float density = vg.getResources().getDisplayMetrics().density;
            float r = Math.min(MAX_CORNER_DP * density, Math.min(vg.getWidth(), vg.getHeight()) / 2f);
            LiquidGlass g = attachGlass(vg, r, null, target);
            if (g != null) {
                GLASSED.add(vg);
                log(false, "玻璃: HnVisualEffect " + idName(vg) + " " + vg.getWidth() + "x"
                        + vg.getHeight() + " r=" + (int) r);
            }
        } catch (Throwable ignored) {
        }
    }

    // ------------------------------------------------------------------ 面板玻璃

    private static void wrapPanel(View panel, int attempt) {
        try {
            if (!(panel instanceof ViewGroup)) return;
            ViewGroup vg = (ViewGroup) panel;
            if (GLASSED.contains(vg)) return;
            if (vg.getWidth() <= 0 || vg.getHeight() <= 0) {
                if (attempt < 8) vg.postDelayed(() -> wrapPanel(vg, attempt + 1), 80L);
                return;
            }
            ViewGroup target = pickTarget(vg);
            if (target == null) {
                if (attempt < 8) vg.postDelayed(() -> wrapPanel(vg, attempt + 1), 120L);
                return;
            }
            float density = vg.getResources().getDisplayMetrics().density;
            int h = vg.getHeight();
            int screenH = vg.getResources().getDisplayMetrics().heightPixels;
            float radius;
            float[] radii = null;
            if (h >= screenH * 0.85f) {
                radius = 0f;                                   // 全屏面板：直角
            } else if (h >= screenH * 0.30f) {
                float r = 20f * density;                       // 大面板：只圆上两角
                radii = new float[]{r, r, 0f, 0f};
                radius = r;
            } else {
                radius = Math.min(MAX_CORNER_DP * density, h / 2f);   // 条状：胶囊
            }
            LiquidGlass g = attachGlass(vg, radius, radii, target);
            if (g != null) {
                GLASSED.add(vg);
                log(false, "玻璃: 面板 " + vg.getClass().getSimpleName() + " " + vg.getWidth() + "x" + h);
            }
        } catch (Throwable t) {
            log(false, "wrapPanel 失败: " + t);
        }
    }

    // ------------------------------------------------------------------ 公共：attachGlass / target

    private static ViewGroup pickTarget(View v) {
        ViewGroup root = rootRef.get();
        if (root != null && root.getParent() != null && sameWindow(root, v)
                && !GlassTarget.INSTANCE.isAncestorOf(root, v)) {
            return root;   // 面板浮在内容根之上（同一窗口）→ 录真实页面内容
        }
        ViewGroup bd = backdropRef.get();
        if (bd != null && bd.getParent() != null && sameWindow(bd, v)) {
            return bd;     // 页面内的玻璃 → 录全局底图
        }
        return null;       // 别的窗口（弹窗等）→ 不套，避免跨窗口录制错位
    }

    private static boolean sameWindow(View a, View b) {
        try {
            return a.getRootView() == b.getRootView();
        } catch (Throwable t) {
            return false;
        }
    }

    private static LiquidGlass attachGlass(ViewGroup host, float radiusPx, float[] cornerRadii,
                                           ViewGroup target) {
        LiquidGlass existing = findGlassChild(host);
        if (existing != null) return existing;
        try {
            float density = host.getResources().getDisplayMetrics().density;
            boolean dark = isDark(host);
            GlassConfig cfg = new GlassConfig();
            GlassConfig.Overrides o = new GlassConfig.Overrides();
            if (cornerRadii != null && cornerRadii.length == 4) {
                o.cornerRadii(cornerRadii[0], cornerRadii[1], cornerRadii[2], cornerRadii[3]);
            } else {
                o.cornerRadius(radiusPx);
            }
            o.refractionHeight(REFRACTION_HEIGHT_DP * density)
                    .refractionOffset(REFRACTION_OFFSET_DP * density)
                    .blurRadius(BLUR_DP * density)
                    .dispersion(DISPERSION)
                    .contrast(CONTRAST)
                    .whitePoint(WHITE_POINT)
                    .chromaMultiplier(CHROMA)
                    .tintAlpha(dark ? TINT_DARK : TINT_LIGHT)
                    .tintColor(dark ? 0.05f : 1f, dark ? 0.05f : 1f, dark ? 0.08f : 1f)
                    .recordIntervalMs(RECORD_INTERVAL_MS);
            cfg.configure(o);

            LiquidGlass glass = new LiquidGlass(host.getContext(), cfg);
            glass.setTag(TAG_GLASS);
            host.addView(glass, 0, new ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            glass.init(target);
            if (!glass.isActive()) {
                // Android 13 以下 / shader 起不来 → 摘掉，别留一层空的
                host.removeView(glass);
                log(false, "玻璃未激活（SDK<33 或 shader 失败），跳过 " + idName(host));
                return null;
            }
            return glass;
        } catch (Throwable t) {
            log(false, "attachGlass 失败: " + t);
            return null;
        }
    }

    private static LiquidGlass findGlassChild(ViewGroup host) {
        try {
            for (int i = 0; i < host.getChildCount(); i++) {
                View c = host.getChildAt(i);
                if (c instanceof LiquidGlass && TAG_GLASS.equals(c.getTag())) {
                    return (LiquidGlass) c;
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    /** 固定 id 的宿主（我的页顶栏）：直角整条玻璃，高 <= 45dp 时按半高圆角 */
    private static void ensureFixedHost(View decor, int id) {
        try {
            View v = decor.findViewById(id);
            if (!(v instanceof ViewGroup)) return;
            ViewGroup vg = (ViewGroup) v;
            if (GLASSED.contains(vg)) return;
            if (vg.getWidth() <= 0 || vg.getHeight() <= 0) return;
            ViewGroup target = pickTarget(vg);
            if (target == null) return;
            float density = vg.getResources().getDisplayMetrics().density;
            float r = Math.min(MAX_CORNER_DP * density, vg.getHeight() / 2f);
            LiquidGlass g = attachGlass(vg, r, null, target);
            if (g != null) {
                GLASSED.add(vg);
                GlassLog.log("玻璃: 我的页顶栏 " + vg.getWidth() + "x" + vg.getHeight());
            }
        } catch (Throwable ignored) {
        }
    }

    private static void verifyGlass() {
        ViewGroup backdrop = backdropRef.get();
        for (View host : new ArrayList<>(GLASSED)) {
            if (!(host instanceof ViewGroup)) continue;
            ViewGroup vg = (ViewGroup) host;
            if (vg.getParent() == null) {
                GLASSED.remove(vg);
                continue;
            }
            if (findGlassChild(vg) != null) continue;
            ViewGroup target = pickTarget(vg);
            if (target == null) continue;
            float density = vg.getResources().getDisplayMetrics().density;
            float r = Math.min(MAX_CORNER_DP * density, Math.min(vg.getWidth(), vg.getHeight()) / 2f);
            attachGlass(vg, r, null, target);
        }
        if (backdrop != null && backdrop.getParent() == null) {
            backdropRef = new WeakReference<>(null);
        }
    }

    // ------------------------------------------------------------------ 待办

    private static void addPending(View v) {
        for (int i = PENDING.size() - 1; i >= 0; i--) {
            View p = PENDING.get(i).get();
            if (p == null) PENDING.remove(i);
            else if (p == v) return;
        }
        if (PENDING.size() < 64) PENDING.add(new WeakReference<>(v));
    }

    private static void drainPending() {
        for (int i = PENDING.size() - 1; i >= 0; i--) {
            View v = PENDING.get(i).get();
            if (v == null) {
                PENDING.remove(i);
                continue;
            }
            if (v instanceof ViewGroup && v.getWidth() > 0 && v.getHeight() > 0) {
                PENDING.remove(i);
                scheduleVisualEffect((ViewGroup) v);
            }
        }
    }

    // ------------------------------------------------------------------ 工具

    private static boolean isDark(View v) {
        try {
            return (v.getResources().getConfiguration().uiMode
                    & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        } catch (Throwable t) {
            return false;
        }
    }

    private static String idName(View v) {
        try {
            int id = v.getId();
            if (id == View.NO_ID) return "-";
            return v.getResources().getResourceEntryName(id);
        } catch (Throwable t) {
            return "-";
        }
    }

    private static void log(boolean always, String msg) {
        if (!always) {
            long now = android.os.SystemClock.uptimeMillis();
            if (now - lastLogAt < 8000L) return;
            lastLogAt = now;
        }
        GlassLog.log(msg);
    }

}
