package com.kugou.lite.DeepSeek;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.PorterDuff;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.util.Log;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.List;

import com.kugou.lite.DeepSeek.glass.GlassConfig;
import com.kugou.lite.DeepSeek.glass.LiquidGlass;

import io.github.libxposed.api.XposedModule;

/**
 * 设置页「酷狗概念版模块」入口（v1.17.0，v1.17.1 改为并入 SettingsTrim 的现有 hook）。
 *
 * v1.17.0 自己另 hook 了 SettingFragment.onCreate / PreferenceFragment.onStart，
 * 与 SettingsTrim 的同方法 hook 重复 —— 实机（HKP 2.0-281）上两个 hook 装上了但回调没触发、
 * 一条 entry 日志都没有。v1.17.1 不再单独 hook：由 SettingsTrim 的 hook 回调里调 ensureFor(this)，
 * 走已经实机验证会触发的同一条路径（settingstrim removed=14 的日志证明它跑）。
 *
 * 5.3.4 的 SettingFragment 继承 PreferenceFragment → KGSwipeBackActivity（是 Activity 不是 Fragment）。
 * 往 PreferenceScreen 末尾加一条宿主 Preference：
 *   Preference.r0(CharSequence)  -> setTitle（写字段 h，getter u()）
 *   Preference.p0(CharSequence)  -> setSummary（写字段 i，getter t()）
 *   Preference.l0(OnPreferenceClickListener) -> 点击监听（写字段 f，点击时 X() 调 onPreferenceClick）
 *   Preference.n()               -> getKey；字段 j = key
 *   PreferenceGroup.y0(Preference) -> addPreference（内部 z0）
 */
public final class SettingsEntry {

    private static final String TAG = MainHook.TAG;
    private static final String KEY = "KG_LITE_MOD_SETTINGS";
    private static final String TITLE = "酷狗概念版高级功能";
    private static final String SUMMARY = "功能开关 · 点击进入";
    /** 插入锚点：设置页「隐私设置」条目的 key（5.3.4 t.xml 0x7f100eef） */
    private static final String KEY_PRIVACY = "PRIVACY_SETTING";

    private static final String CLS_SETTING = DexKitPreload.cls(
            "setting.fragment", "com.kugou.android.setting.activity.SettingFragment");
    private static final String CLS_PREF = "com.kugou.framework.setting.preference.Preference";
    private static final String CLS_LISTENER = "com.kugou.framework.setting.preference.Preference$OnPreferenceClickListener";

    private static XposedModule sXposed;
    /** 每个 class 只打一次诊断日志，防止刷屏 */
    private static final java.util.Set<String> diagOnce = java.util.Collections.newSetFromMap(
            new java.util.concurrent.ConcurrentHashMap<String, Boolean>());

    private SettingsEntry() {}

    /** 只记日志用；hook 由 SettingsTrim 统一装 */
    public static void init(XposedModule xposed) {
        sXposed = xposed;
    }

    // ------------------------------------------------------------------ 入口注入

    /** 由 SettingsTrim 的 onCreate/onStart after 回调调用 */
    public static void ensureFor(Object activity) {
        if (activity == null) return;
        String cn = activity.getClass().getName();
        boolean isCtx = activity instanceof Context;
        boolean isSetting;
        try {
            Class<?> sf = Class.forName(CLS_SETTING, false, activity.getClass().getClassLoader());
            isSetting = sf.isInstance(activity);
        } catch (Throwable t) {
            isSetting = CLS_SETTING.equals(cn);
        }
        if (diagOnce.add(cn)) {
            log("entry: call cls=" + cn + " isCtx=" + isCtx + " isSetting=" + isSetting);
        }
        if (!isCtx || !isSetting) {
            // 只在设置页加；PreferenceFragment.onStart 其他子类会进来，静默跳过
            return;
        }
        Context ctx = (Context) activity;

        Object screen;
        try {
            Method m = activity.getClass().getMethod("getPreferenceScreen");
            screen = m.invoke(activity);
        } catch (Throwable t) {
            log("entry: getPreferenceScreen failed: " + t);
            return;
        }
        if (screen == null) {
            log("entry: screen null (wait next hook)");
            return;
        }
        if (hasEntry(screen)) {
            log("entry: already present");
            return;
        }

        try {
            ClassLoader cl = activity.getClass().getClassLoader();
            Class<?> prefCls = Class.forName(CLS_PREF, false, cl);
            Object pref = prefCls.getConstructor(Context.class).newInstance(ctx);

            // key（字段 j，5.3.4 dex 实测；拿不到也不影响点击）
            try {
                Field kf = prefCls.getDeclaredField("j");
                kf.setAccessible(true);
                kf.set(pref, KEY);
            } catch (Throwable t) {
                log("entry: set key field failed: " + t);
            }

            // 标题 / 摘要
            prefCls.getMethod("r0", CharSequence.class).invoke(pref, TITLE);
            prefCls.getMethod("p0", CharSequence.class).invoke(pref, SUMMARY);

            // 点击监听：动态代理 OnPreferenceClickListener（接口方法 onPreferenceClick(Preference)Z）
            Class<?> lcls = Class.forName(CLS_LISTENER, false, cl);
            Object listener = Proxy.newProxyInstance(cl, new Class<?>[]{lcls}, (proxy, method, args) -> {
                String mn = method.getName();
                if ("toString".equals(mn)) return "LiteModSettingsListener";
                if ("hashCode".equals(mn)) return System.identityHashCode(proxy);
                if ("equals".equals(mn)) return proxy == (args != null && args.length > 0 ? args[0] : null);
                try {
                    showSettings(ctx);
                } catch (Throwable t) {
                    log("entry: showSettings error: " + t);
                }
                Class<?> rt = method.getReturnType();
                if (rt == boolean.class) return true;
                if (rt == int.class) return 0;
                return null;
            });
            prefCls.getMethod("l0", lcls).invoke(pref, listener);

            // 插入位置：找「隐私设置」条目（PRIVACY_SETTING），插到它下面；
            // 找不到就退回加在 root screen 并置顶。
            Object[] anchor = findInTree(screen, KEY_PRIVACY, 0);
            Object targetGroup = anchor != null ? anchor[0] : screen;
            int targetIdx = anchor != null ? ((Integer) anchor[1]) + 1 : 0;

            boolean added = false;
            try {
                Method add = targetGroup.getClass().getMethod("y0", prefCls);
                add.invoke(targetGroup, pref);
                added = true;
            } catch (Throwable t) {
                log("entry: y0 add failed, fallback list: " + t);
            }
            if (!added) {
                Field lf = findListField(targetGroup.getClass());
                if (lf != null) {
                    Object l = lf.get(targetGroup);
                    if (l instanceof List) {
                        //noinspection unchecked
                        ((List<Object>) l).add(pref);
                        added = true;
                    }
                }
            }
            log("entry: added=" + added + " anchor=" + (anchor != null) + " idx=" + targetIdx);

            // y0/z0 用 binarySearch 插位（compareTo 还有 title 分支，不可控）→ 手动挪到目标下标
            try {
                Field lf = findListField(targetGroup.getClass());
                if (lf != null && lf.get(targetGroup) instanceof List) {
                    @SuppressWarnings("unchecked")
                    List<Object> list = (List<Object>) lf.get(targetGroup);
                    list.remove(pref);
                    int at = Math.max(0, Math.min(targetIdx, list.size()));
                    list.add(at, pref);
                    try {
                        targetGroup.getClass().getMethod("D").invoke(targetGroup);
                    } catch (Throwable ignored) {
                    }
                    if (!targetGroup.getClass().equals(screen.getClass())) {
                        try {
                            screen.getClass().getMethod("D").invoke(screen);
                        } catch (Throwable ignored) {
                        }
                    }
                    log("entry: placed at idx=" + at + " total=" + list.size());
                }
            } catch (Throwable t) {
                log("entry: move failed: " + t);
            }
        } catch (Throwable t) {
            log("entry: inject failed: " + t);
        }
    }

    private static Object itemOf(Object group, int i) {
        try {
            return group.getClass().getMethod("B0", int.class).invoke(group, i);
        } catch (Throwable ignored) {
        }
        try {
            Field f = findListField(group.getClass());
            if (f != null && f.get(group) instanceof List) {
                return ((List<?>) f.get(group)).get(i);
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static String keyOf(Object pref) {
        try {
            Object k = pref.getClass().getMethod("n").invoke(pref);
            if (k instanceof String) return (String) k;
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static boolean isGroupObj(Object p) {
        try {
            Class<?> g = Class.forName("com.kugou.framework.setting.preference.PreferenceGroup",
                    false, p.getClass().getClassLoader());
            return g.isInstance(p);
        } catch (Throwable t) {
            return false;
        }
    }

    /** 在 Preference 树里找 key 所在组和下标，返回 {group, Integer index} */
    private static Object[] findInTree(Object group, String key, int depth) {
        if (depth > 4) return null;
        try {
            int count = countOf(group);
            for (int i = 0; i < count; i++) {
                Object p = itemOf(group, i);
                if (p == null) continue;
                if (key.equals(keyOf(p))) return new Object[]{group, i};
                if (isGroupObj(p)) {
                    Object[] r = findInTree(p, key, depth + 1);
                    if (r != null) return r;
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    /** 全树扫描：入口实际插在「设置」分组里（非 root 直接子项），只扫一层会永远判漏 → 每次 onStart 重复注入 */
    private static boolean hasEntry(Object screen) {
        return findInTree(screen, KEY, 0) != null;
    }

    private static int countOf(Object group) {
        try {
            Object r = group.getClass().getMethod("C0").invoke(group);
            if (r instanceof Integer) return (Integer) r;
        } catch (Throwable ignored) {
        }
        try {
            Field f = findListField(group.getClass());
            if (f != null) {
                Object l = f.get(group);
                if (l instanceof List) return ((List<?>) l).size();
            }
        } catch (Throwable ignored) {
        }
        return 0;
    }

    private static Field findListField(Class<?> cls) {
        for (Class<?> c = cls; c != null && c != Object.class; c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                if (List.class.isAssignableFrom(f.getType())) {
                    f.setAccessible(true);
                    return f;
                }
            }
        }
        return null;
    }

    // ------------------------------------------------------------------ 设置 Dialog

    /** 酷狗蓝（概念版主题色） */
    /** 设置页分组：{分类名, key...}（v1.18.4） */
    private static final String[][] GROUPS = {
            {"会员 · 音效", ModConfig.KEY_VIP_AUTO, ModConfig.KEY_EQ, ModConfig.KEY_VIP_PAGE},
            {"下载", ModConfig.KEY_DOWNLOAD, ModConfig.KEY_AI, ModConfig.KEY_ID3},
            {"界面净化", ModConfig.KEY_AD_BLOCK, ModConfig.KEY_GUIDE, ModConfig.KEY_SETTING_TRIM,
                    ModConfig.KEY_MINE_TRIM, ModConfig.KEY_MINE_DYNAMIC, ModConfig.KEY_NO_FREE,
                    ModConfig.KEY_SECOND_FLOOR, ModConfig.KEY_FREE_TAB, ModConfig.KEY_FLOAT_PLUS,
                    ModConfig.KEY_NO_CARDS, ModConfig.KEY_SEARCH_BANNER},
            {"液态玻璃", ModConfig.KEY_FLOATING_BAR, ModConfig.KEY_LIQUID_GLASS, ModConfig.KEY_GLOBAL_GLASS},
            {"系统 · 分享", ModConfig.KEY_SIGNATURE, ModConfig.KEY_SPEEDUP, ModConfig.KEY_NO_UPDATE,
                    ModConfig.KEY_WX_SHARE, ModConfig.KEY_SHARE_TRIM, ModConfig.KEY_DEXKIT},
    };

    private static int featureIndex(String key) {
        for (int i = 0; i < ModConfig.FEATURES.length; i++) {
            if (ModConfig.FEATURES[i][0].equals(key)) return i;
        }
        return -1;
    }

    private static final int COLOR_BLUE = 0xFF14AAF5;
    private static final int COLOR_GRAY_TRACK = 0x33707070;
    private static final int COLOR_THUMB_OFF = 0xFFF7F7F7;

    private static int dp(Context ctx, int v) {
        return (int) (v * ctx.getResources().getDisplayMetrics().density + 0.5f);
    }

    /** 入口：能拿到 Activity 就打开全屏页面（像设置页那样），否则退回 Dialog */
    private static void showSettings(Context ctx) {
        if (ctx instanceof Activity) {
            try {
                if (showPage((Activity) ctx)) return;
            } catch (Throwable t) {
                log("page: open failed, fallback dialog: " + t);
            }
        }
        showDialogFallback(ctx);
    }

    /** 页面根 View 的 tag：判断是否已打开 */
    private static final String PAGE_TAG = "LiteModSettingsPage";

    /**
     * 全屏页面（v1.18.0）：直接替换设置页 Activity 的 android.R.id.content 子 View。
     * 布局与酷狗设置页同款：顶部标题栏（← 返回 + 标题 + 保存）、中间 21 行开关列表、底部「保存 / 保存并重启酷狗」。
     * 返回时把原 content 恢复回去，不改 Activity 栈、不新增 Activity（模块的 Activity 未在宿主 Manifest 注册，不能直接 startActivity）。
     */
    private static boolean showPage(final Activity act) {
        final ViewGroup content = act.findViewById(android.R.id.content);
        if (content == null) return false;

        // 已打开则不重复
        for (int i = 0; i < content.getChildCount(); i++) {
            if (PAGE_TAG.equals(content.getChildAt(i).getTag())) return true;
        }
        final View original = content.getChildCount() > 0 ? content.getChildAt(0) : null;

        final int n = ModConfig.FEATURES.length;
        final boolean[] checked = ModConfig.readStates();

        // 状态栏避让：content 顶到屏幕顶（沉浸式）时补状态栏高度
        int sbh = statusBarHeight(act);
        int[] loc = new int[2];
        content.getLocationOnScreen(loc);
        int topPad = Math.max(0, sbh - loc[1]);

        // v1.18.5：液态玻璃（跟「液态玻璃」开关 KEY_LIQUID_GLASS 走）
        final boolean glassOn = GlassCfg.isLiquidGlass();
        final float density = act.getResources().getDisplayMetrics().density;

        // 最外层 page：玻璃开启时 = 背景层（GlassBackdrop）+ 前景层（root）；关闭时退化为原白底
        final FrameLayout page = new FrameLayout(act);
        page.setTag(PAGE_TAG);
        final GlassBackdrop backdrop;
        if (glassOn) {
            backdrop = new GlassBackdrop(act);
            page.addView(backdrop, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        } else {
            backdrop = null;
        }

        final LinearLayout root = new LinearLayout(act);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(glassOn ? 0x00000000 : 0xFFFFFFFF);
        root.setPadding(0, topPad, 0, 0);
        root.setClickable(true);
        root.setFocusableInTouchMode(true);
        page.addView(root, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        final Runnable close = () -> {
            try {
                content.removeView(page);
                if (original != null && original.getParent() == null) {
                    content.addView(original, 0);
                }
            } catch (Throwable t) {
                log("page: close failed: " + t);
            }
        };
        final Runnable save = () -> {
            boolean ok = ModConfig.save(act, checked);
            Toast.makeText(act, ok ? "已保存，重启酷狗后生效" : "保存失败，看 log", Toast.LENGTH_SHORT).show();
        };
        final Runnable saveReboot = () -> {
            ModConfig.save(act, checked);
            try {
                android.os.Process.killProcess(android.os.Process.myPid());
            } catch (Throwable ignored) {
            }
        };

        // ---- 顶部标题栏 ----
        LinearLayout topBar = new LinearLayout(act);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setBackgroundColor(glassOn ? 0x00000000 : 0xFFFFFFFF);
        topBar.setPadding(dp(act, 4), 0, dp(act, 8), 0);

        // 返回按钮：酷狗设置页同款（TitleDelegate 的 comm_titlebar_back_selector → kg_common_title_back 60x60 白图标 + 黑色 tint）
        View back;
        Drawable backIcon = loadKugouBackDrawable(act);
        if (backIcon != null) {
            ImageView iv = new ImageView(act);
            iv.setImageDrawable(backIcon);
            iv.setScaleType(ImageView.ScaleType.CENTER);
            iv.setColorFilter(0xFF222222, PorterDuff.Mode.SRC_IN);
            iv.setContentDescription("返回");
            try {
                android.util.TypedValue tv = new android.util.TypedValue();
                if (act.getTheme().resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, tv, true)
                        && tv.resourceId != 0) {
                    iv.setBackgroundResource(tv.resourceId);
                }
            } catch (Throwable ignored) {
            }
            back = iv;
        } else {
            TextView tv = new TextView(act);
            tv.setText("←");
            tv.setTextSize(22f);
            tv.setTextColor(0xFF222222);
            tv.setGravity(Gravity.CENTER);
            back = tv;
        }
        back.setOnClickListener(v -> close.run());
        topBar.addView(back, new LinearLayout.LayoutParams(dp(act, 44), dp(act, 52)));

        TextView title = new TextView(act);
        title.setText(TITLE);
        title.setTextSize(17f);
        title.setTextColor(0xFF222222);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setSingleLine(true);
        topBar.addView(title, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView saveTop = new TextView(act);
        saveTop.setText("保存");
        saveTop.setTextSize(15f);
        saveTop.setTextColor(COLOR_BLUE);
        saveTop.setTypeface(Typeface.DEFAULT_BOLD);
        saveTop.setPadding(dp(act, 12), dp(act, 8), dp(act, 12), dp(act, 8));
        saveTop.setOnClickListener(v -> save.run());
        topBar.addView(saveTop, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        if (glassOn) {
            FrameLayout topWrap = new FrameLayout(act);
            LiquidGlass topGlass = newGlass(act, density, 0f, backdrop);
            topGlass.setBackground(roundBg(0xCCFFFFFF, 0));
            topWrap.addView(topGlass, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
            topWrap.addView(topBar, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
            root.addView(topWrap, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, dp(act, 52)));
        } else {
            root.addView(topBar, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, dp(act, 52)));
        }

        View topDiv = new View(act);
        topDiv.setBackgroundColor(0xFFF0F0F0);
        root.addView(topDiv, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, Math.max(1, dp(act, 1))));

        // ---- 开关列表（v1.18.4：按分类分组 + 白底圆角卡片）----
        LinearLayout list = new LinearLayout(act);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setBackgroundColor(glassOn ? 0x00000000 : 0xFFF4F6F8);
        list.setPadding(0, 0, 0, dp(act, 14));

        TextView hint = new TextView(act);
        hint.setText("共 " + n + " 项 · 关闭后重启酷狗生效");
        hint.setTextSize(12f);
        hint.setTextColor(0xFF9AA0A6);
        hint.setPadding(dp(act, 22), dp(act, 12), dp(act, 22), dp(act, 2));
        list.addView(hint, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        // 分组：GROUPS 里列出的 key 按组显示；没列到的进「其他」
        java.util.ArrayList<String[]> sections = new java.util.ArrayList<>();
        for (String[] g : GROUPS) sections.add(g);
        java.util.ArrayList<String> rest = new java.util.ArrayList<>();
        for (int i = 0; i < n; i++) {
            String k = ModConfig.FEATURES[i][0];
            boolean in = false;
            for (String[] g : GROUPS) {
                for (int j = 1; j < g.length; j++) {
                    if (g[j].equals(k)) {
                        in = true;
                        break;
                    }
                }
                if (in) break;
            }
            if (!in) rest.add(k);
        }
        if (!rest.isEmpty()) {
            String[] g = new String[rest.size() + 1];
            g[0] = "其他";
            for (int i = 0; i < rest.size(); i++) g[i + 1] = rest.get(i);
            sections.add(g);
        }

        for (String[] sec : sections) {
            // 分类标题
            TextView sh = new TextView(act);
            sh.setText(sec[0]);
            sh.setTextSize(13f);
            sh.setTextColor(0xFF8A9099);
            sh.setTypeface(Typeface.DEFAULT_BOLD);
            sh.setPadding(dp(act, 22), dp(act, 16), dp(act, 22), dp(act, 7));
            list.addView(sh, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

            // 卡片
            LinearLayout card = new LinearLayout(act);
            card.setOrientation(LinearLayout.VERTICAL);
            if (!glassOn) {
                card.setBackground(roundBg(0xFFFFFFFF, dp(act, 16)));
                try {
                    card.setElevation(dp(act, 1));
                } catch (Throwable ignored) {
                }
            }

            boolean firstRow = true;
            for (int j = 1; j < sec.length; j++) {
                int idx = featureIndex(sec[j]);
                if (idx < 0) continue;
                if (!firstRow) {
                    View line = new View(act);
                    line.setBackgroundColor(0xFFF1F3F5);
                    LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT, Math.max(1, dp(act, 1)));
                    llp.setMargins(dp(act, 18), 0, dp(act, 18), 0);
                    card.addView(line, llp);
                }
                firstRow = false;

                final int fi = idx;
                LinearLayout row = new LinearLayout(act);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(dp(act, 18), dp(act, 12), dp(act, 14), dp(act, 12));
                row.setMinimumHeight(dp(act, 56));

                LinearLayout col = new LinearLayout(act);
                col.setOrientation(LinearLayout.VERTICAL);
                LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                        0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
                clp.rightMargin = dp(act, 10);
                row.addView(col, clp);

                TextView tv = new TextView(act);
                tv.setText(ModConfig.FEATURES[idx][1]);
                tv.setTextSize(15f);
                tv.setTextColor(0xFF222222);
                col.addView(tv, new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

                String desc = ModConfig.FEATURES[idx].length > 2 ? ModConfig.FEATURES[idx][2] : null;
                if (desc != null && !desc.isEmpty()) {
                    TextView dv = new TextView(act);
                    dv.setText(desc);
                    dv.setTextSize(12f);
                    dv.setTextColor(0xFF9AA0A6);
                    dv.setPadding(0, dp(act, 2), 0, 0);
                    col.addView(dv, new LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
                }

                Switch sw = new Switch(act);
                sw.setChecked(checked[fi]);
                sw.setFocusable(false);
                sw.setFocusableInTouchMode(false);
                // 开关配色：酷狗蓝 / 灰
                try {
                    sw.setThumbTintList(new ColorStateList(
                            new int[][]{{android.R.attr.state_checked}, {}},
                            new int[]{COLOR_BLUE, COLOR_THUMB_OFF}));
                    sw.setTrackTintList(new ColorStateList(
                            new int[][]{{android.R.attr.state_checked}, {}},
                            new int[]{COLOR_BLUE, COLOR_GRAY_TRACK}));
                } catch (Throwable ignored) {
                }
                sw.setOnCheckedChangeListener((btn, isChecked) -> checked[fi] = isChecked);
                row.addView(sw, new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));

                card.addView(row, new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
            }

            LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            cardLp.setMargins(dp(act, 16), 0, dp(act, 16), 0);
            if (glassOn) {
                LiquidGlass cardGlass = newGlass(act, density, dp(act, 16), backdrop);
                // 玻璃起不来（Android 13 以下 / shader 编译失败）时靠这层半透明白底兜住可读性
                cardGlass.setBackground(roundBg(0xCCFFFFFF, dp(act, 16)));
                cardGlass.addView(card, new FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT));
                list.addView(cardGlass, cardLp);
            } else {
                list.addView(card, cardLp);
            }
        }

        ScrollView sv = new ScrollView(act);
        sv.setBackgroundColor(glassOn ? 0x00000000 : 0xFFF4F6F8);
        sv.setFillViewport(true);
        sv.addView(list, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT));
        root.addView(sv, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        // ---- 底部按钮栏 ----
        View botDiv = new View(act);
        botDiv.setBackgroundColor(0xFFF0F0F0);
        root.addView(botDiv, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, Math.max(1, dp(act, 1))));

        LinearLayout bottom = new LinearLayout(act);
        bottom.setOrientation(LinearLayout.HORIZONTAL);
        bottom.setBackgroundColor(glassOn ? 0x00000000 : 0xFFFFFFFF);
        bottom.setPadding(dp(act, 16), dp(act, 10), dp(act, 16), dp(act, 14));

        TextView btnSave = new TextView(act);
        btnSave.setText("保存");
        btnSave.setTextSize(15f);
        btnSave.setTextColor(0xFF333333);
        btnSave.setGravity(Gravity.CENTER);
        btnSave.setBackground(roundBg(0xFFF1F3F5, dp(act, 22)));
        btnSave.setOnClickListener(v -> save.run());

        TextView btnReboot = new TextView(act);
        btnReboot.setText("保存并重启酷狗");
        btnReboot.setTextSize(15f);
        btnReboot.setTextColor(0xFFFFFFFF);
        btnReboot.setTypeface(Typeface.DEFAULT_BOLD);
        btnReboot.setGravity(Gravity.CENTER);
        btnReboot.setBackground(roundBg(COLOR_BLUE, dp(act, 22)));
        btnReboot.setOnClickListener(v -> saveReboot.run());

        LinearLayout.LayoutParams blp1 = new LinearLayout.LayoutParams(0, dp(act, 44), 1f);
        blp1.rightMargin = dp(act, 10);
        bottom.addView(btnSave, blp1);
        bottom.addView(btnReboot, new LinearLayout.LayoutParams(0, dp(act, 44), 1.6f));

        if (glassOn) {
            FrameLayout botWrap = new FrameLayout(act);
            LiquidGlass botGlass = newGlass(act, density, 0f, backdrop);
            botGlass.setBackground(roundBg(0xCCFFFFFF, 0));
            botWrap.addView(botGlass, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
            botWrap.addView(bottom, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT));
            // 高 68dp = bottom 的 padding(10+14) + 按钮 44
            root.addView(botWrap, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, dp(act, 68)));
        } else {
            root.addView(bottom, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        }

        // 返回键：root 持有焦点时拦 BACK，恢复设置页原内容
        root.setOnKeyListener((v, keyCode, event) -> {
            if (keyCode == KeyEvent.KEYCODE_BACK) {
                if (event.getAction() == KeyEvent.ACTION_UP) close.run();
                return true;
            }
            return false;
        });

        if (original != null) content.removeView(original);
        content.addView(page, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        root.requestFocus();
        log("page: opened n=" + n + " topPad=" + topPad);
        return true;
    }

    /** 酷狗设置页同款返回图标：com.kugou.common.R$drawable.comm_titlebar_back_selector (0x7f080281 → res/m/fy.xml → kg_common_title_back 60x60 webp) */
    private static Drawable loadKugouBackDrawable(Context ctx) {
        try {
            Class<?> r = Class.forName("com.kugou.common.R$drawable", false, ctx.getClassLoader());
            int id = r.getField("comm_titlebar_back_selector").getInt(null);
            if (id != 0) return ctx.getResources().getDrawable(id, ctx.getTheme());
        } catch (Throwable ignored) {
        }
        try {
            int id = ctx.getResources().getIdentifier("comm_titlebar_back_selector", "drawable", ctx.getPackageName());
            if (id != 0) return ctx.getResources().getDrawable(id, ctx.getTheme());
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static int statusBarHeight(Context ctx) {
        try {
            int res = ctx.getResources().getIdentifier("status_bar_height", "dimen", "android");
            if (res > 0) return ctx.getResources().getDimensionPixelSize(res);
        } catch (Throwable ignored) {
        }
        return 0;
    }

    /**
     * 建一块液态玻璃（v1.18.5）。
     * 参数沿用 FloatingTabBar 的 GLASS_* 常量（8dp 折射带 / -14dp 折射 / 4dp 模糊 / 0.35 色散 / 1.15 彩度），
     * 圆角按调用方给（卡片 16dp；顶栏 / 底栏整条 = 0）。
     *
     * @param radiusPx 圆角半径（px），0 = 直角条
     * @param backdrop 玻璃背后要录的「内容根」（页面底的 GlassBackdrop）
     */
    private static LiquidGlass newGlass(Context ctx, float density, float radiusPx, ViewGroup backdrop) {
        GlassConfig cfg = new GlassConfig();
        GlassConfig.Overrides o = new GlassConfig.Overrides();
        o.cornerRadius(radiusPx);
        o.refractionHeight(8f * density);
        o.refractionOffset(-14f * density);
        o.blurRadius(4f * density);
        o.dispersion(0.35f);
        o.contrast(0.12f);
        o.whitePoint(0.10f);
        o.chromaMultiplier(1.15f);
        o.tintAlpha(0.12f);
        o.tintColor(1f, 1f, 1f);
        o.recordIntervalMs(16L);
        cfg.configure(o);
        LiquidGlass g = new LiquidGlass(ctx, cfg);
        g.init(backdrop);
        return g;
    }

    private static GradientDrawable roundBg(int color, int radiusPx) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(radiusPx);
        return g;
    }

    /** 旧版 AlertDialog（v1.17.4 那套）：拿不到 Activity / content 时兜底 */
    private static void showDialogFallback(Context ctx) {
        final int n = ModConfig.FEATURES.length;
        final boolean[] checked = ModConfig.readStates();

        LinearLayout list = new LinearLayout(ctx);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setBackgroundColor(0xFFFFFFFF);
        list.setPadding(0, dp(ctx, 4), 0, dp(ctx, 4));

        int padH = dp(ctx, 20);
        int padV = dp(ctx, 7);

        for (int i = 0; i < n; i++) {
            final int idx = i;

            LinearLayout row = new LinearLayout(ctx);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(padH, padV, padH, padV);

            TextView tv = new TextView(ctx);
            tv.setText(ModConfig.FEATURES[i][1]);
            tv.setTextSize(15f);
            tv.setTextColor(0xFF333333);
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            row.addView(tv, tlp);

            Switch sw = new Switch(ctx);
            sw.setChecked(checked[i]);
            try {
                sw.setThumbTintList(new ColorStateList(
                        new int[][]{{android.R.attr.state_checked}, {}},
                        new int[]{COLOR_BLUE, COLOR_THUMB_OFF}));
                sw.setTrackTintList(new ColorStateList(
                        new int[][]{{android.R.attr.state_checked}, {}},
                        new int[]{COLOR_BLUE, COLOR_GRAY_TRACK}));
            } catch (Throwable ignored) {
            }
            sw.setOnCheckedChangeListener((btn, isChecked) -> checked[idx] = isChecked);
            row.addView(sw, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));

            list.addView(row, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

            if (i < n - 1) {
                View div = new View(ctx);
                div.setBackgroundColor(0xFFF0F0F0);
                LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, Math.max(1, dp(ctx, 1)));
                dlp.setMargins(padH, 0, padH, 0);
                list.addView(div, dlp);
            }
        }

        ScrollView sv = new ScrollView(ctx);
        sv.setBackgroundColor(0xFFFFFFFF);
        sv.addView(list);
        int maxH = (int) (ctx.getResources().getDisplayMetrics().heightPixels * 0.65f);
        sv.setLayoutParams(new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, maxH));

        AlertDialog.Builder b = new AlertDialog.Builder(ctx,
                android.R.style.Theme_DeviceDefault_Light_Dialog_Alert);
        b.setTitle(TITLE + " · 功能开关");
        b.setView(sv);
        b.setPositiveButton("保存", (d, w) -> {
            boolean ok = ModConfig.save(ctx, checked);
            Toast.makeText(ctx, ok ? "已保存，重启酷狗后生效" : "保存失败，看 log", Toast.LENGTH_SHORT).show();
        });
        b.setNeutralButton("保存并重启酷狗", (d, w) -> {
            ModConfig.save(ctx, checked);
            try {
                android.os.Process.killProcess(android.os.Process.myPid());
            } catch (Throwable ignored) {
            }
        });
        b.setNegativeButton("取消", null);
        b.show();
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
