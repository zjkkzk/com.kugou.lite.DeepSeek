package com.kugou.lite.DeepSeek;

import android.app.AlertDialog;
import android.content.Context;
import android.util.Log;
import android.widget.Toast;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.List;

import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModule;

/**
 * 设置页「酷狗概念版模块」入口（v1.17.0）。
 *
 * 5.3.4 的 SettingFragment 继承 PreferenceFragment → KGSwipeBackActivity（是 Activity 不是 Fragment）。
 * 在 SettingFragment.onCreate / PreferenceFragment.onStart after 往 PreferenceScreen 末尾加一条
 * 宿主自己的 Preference（标题 r0 / 摘要 p0 / 点击 l0 / 加入 PreferenceGroup.y0），
 * 点击弹出 MultiChoice AlertDialog：勾选各功能开关，保存写 litemod_switches.conf，重启酷狗生效。
 *
 * 名字全部来自 5.3.4 dex 实测（baksmali 反编译 classes13.dex 核对）：
 *   Preference.r0(CharSequence)  -> setTitle（写字段 h，getter u()）
 *   Preference.p0(CharSequence)  -> setSummary（写字段 i，getter t()）
 *   Preference.l0(OnPreferenceClickListener) -> setOnPreferenceClickListener（写字段 f，点击时 X() 调 onPreferenceClick）
 *   Preference.n()               -> getKey
 *   PreferenceGroup.y0(Preference) -> addPreference（内部走 z0）
 */
public final class SettingsEntry {

    private static final String TAG = MainHook.TAG;
    private static final String KEY = "KG_LITE_MOD_SETTINGS";
    private static final String TITLE = "酷狗概念版模块";
    private static final String SUMMARY = "功能开关 · 点击进入";

    private static final String CLS_SETTING = "com.kugou.android.setting.activity.SettingFragment";
    private static final String CLS_PREF_FRAGMENT = "com.kugou.framework.setting.preference.PreferenceFragment";
    private static final String CLS_PREF = "com.kugou.framework.setting.preference.Preference";
    private static final String CLS_LISTENER = "com.kugou.framework.setting.preference.Preference$OnPreferenceClickListener";

    private static XposedModule sXposed;

    private SettingsEntry() {}

    public static void install(XposedModule xposed, ClassLoader cl) {
        sXposed = xposed;
        int n = 0;

        try {
            Class<?> cls = Class.forName(CLS_SETTING, false, cl);
            Method onCreate = cls.getDeclaredMethod("onCreate", android.os.Bundle.class);
            xposed.hook(onCreate)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(chain -> {
                        Object r = chain.proceed();
                        try {
                            ensure(chain.getThisObject());
                        } catch (Throwable t) {
                            log("entry onCreate error: " + t);
                        }
                        return r;
                    });
            n++;
        } catch (Throwable t) {
            log("hook SettingFragment.onCreate failed: " + t);
        }

        try {
            Class<?> pf = Class.forName(CLS_PREF_FRAGMENT, false, cl);
            Method onStart = pf.getDeclaredMethod("onStart");
            xposed.hook(onStart)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(chain -> {
                        Object r = chain.proceed();
                        try {
                            ensure(chain.getThisObject());
                        } catch (Throwable t) {
                            log("entry onStart error: " + t);
                        }
                        return r;
                    });
            n++;
        } catch (Throwable t) {
            log("hook PreferenceFragment.onStart failed: " + t);
        }

        log("settings entry install done: hooks=" + n);
    }

    // ------------------------------------------------------------------ 入口注入

    private static void ensure(Object activity) {
        if (activity == null || !(activity instanceof Context)) return;
        if (!CLS_SETTING.equals(activity.getClass().getName())) return;
        Context ctx = (Context) activity;

        Object screen;
        try {
            Method m = activity.getClass().getMethod("getPreferenceScreen");
            screen = m.invoke(activity);
        } catch (Throwable t) {
            log("entry: getPreferenceScreen failed: " + t);
            return;
        }
        if (screen == null) return;
        if (hasEntry(screen)) return;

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
        b.setTitle("酷狗概念版模块 · 功能开关");
        b.setMessage("勾选 = 启用；修改后需重启酷狗生效");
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
