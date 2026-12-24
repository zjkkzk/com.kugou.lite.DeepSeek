package com.kugou.lite.DeepSeek;

import android.app.AlertDialog;
import android.content.Context;
import android.util.Log;
import android.widget.Toast;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.List;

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
    private static final String TITLE = "酷狗概念版模块";
    private static final String SUMMARY = "功能开关 · 点击进入";

    private static final String CLS_SETTING = "com.kugou.android.setting.activity.SettingFragment";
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
                    showDialog(ctx);
                } catch (Throwable t) {
                    log("entry: showDialog error: " + t);
                }
                Class<?> rt = method.getReturnType();
                if (rt == boolean.class) return true;
                if (rt == int.class) return 0;
                return null;
            });
            prefCls.getMethod("l0", lcls).invoke(pref, listener);

            // 排序：Preference.m0(int) = setOrder（写字段 g，o() 读 g，compareTo 按 g 排）
            // 设 Integer.MIN_VALUE → 插到 PreferenceScreen 最顶部（y0/z0 里 binarySearch 按 order 插入）
            try {
                prefCls.getMethod("m0", int.class).invoke(pref, Integer.MIN_VALUE);
            } catch (Throwable t) {
                log("entry: set order failed: " + t);
            }

            // 加进 PreferenceScreen：首选 PreferenceGroup.y0(Preference)，失败再直接加内部 List
            boolean added = false;
            try {
                Method add = screen.getClass().getMethod("y0", prefCls);
                add.invoke(screen, pref);
                added = true;
            } catch (Throwable t) {
                log("entry: y0 add failed, fallback list: " + t);
            }
            if (!added) {
                Field lf = findListField(screen.getClass());
                if (lf != null) {
                    Object l = lf.get(screen);
                    if (l instanceof List) {
                        //noinspection unchecked
                        ((List<Object>) l).add(pref);
                        added = true;
                    }
                }
            }
            log("entry: added=" + added + " screenNow=" + countOf(screen));

            // 置顶：Preference.compareTo 有「order==MAX 时改按 title 排」的分支，binarySearch 插位不可控（实测落到底部）。
            // 所以 add 完之后直接把条目从 List 里挪到 index 0，再 D()（notifyChanged）刷新。
            try {
                Field lf = findListField(screen.getClass());
                if (lf != null && lf.get(screen) instanceof List) {
                    @SuppressWarnings("unchecked")
                    List<Object> list = (List<Object>) lf.get(screen);
                    if (list.remove(pref)) {
                        list.add(0, pref);
                        try {
                            screen.getClass().getMethod("D").invoke(screen);
                        } catch (Throwable ignored) {
                        }
                        log("entry: moved to top index=0");
                    }
                }
            } catch (Throwable t) {
                log("entry: move top failed: " + t);
            }
        } catch (Throwable t) {
            log("entry: inject failed: " + t);
        }
    }

    private static boolean hasEntry(Object screen) {
        try {
            int count = countOf(screen);
            for (int i = 0; i < count; i++) {
                Object p = screen.getClass().getMethod("B0", int.class).invoke(screen, i);
                if (p == null) continue;
                try {
                    Object k = p.getClass().getMethod("n").invoke(p);
                    if (KEY.equals(k)) return true;
                } catch (Throwable ignored) {
                }
            }
        } catch (Throwable ignored) {
        }
        return false;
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

    private static void showDialog(Context ctx) {
        final int n = ModConfig.FEATURES.length;
        final String[] labels = new String[n];
        for (int i = 0; i < n; i++) labels[i] = ModConfig.FEATURES[i][1];
        final boolean[] checked = ModConfig.readStates();

        AlertDialog.Builder b = new AlertDialog.Builder(ctx);
        // 注意：setMessage + setMultiChoiceItems 在 AlertDialog 里会优先显示 message，多选列表会被挤掉（v1.17.2 实机现象：只有标题/提示/三个按钮，21 项空白）
        // 所以这里不设 message，提示语并进标题。
        b.setTitle("酷狗概念版模块 · 功能开关（勾选=启用，重启生效）");
        b.setMultiChoiceItems(labels, checked, (d, which, isChecked) -> checked[which] = isChecked);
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
