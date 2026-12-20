package com.kugoulite.module;

import android.util.Log;

import java.lang.reflect.Method;

import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModule;

/**
 * 酷狗概念版 5.3.4 精简设置页（等价 5.3.1 第六步改 XML 的 Xposed 版）。
 *
 * SettingFragment.onCreate → addPreferencesFromResource(preferences) 之后：
 *   删 4 条（福利分类）：EPP_TICKET_KEY / KG_STORE_KEY / KG_CD_STORE_KEY / UNICOM
 *   删 3 个整分类：CATEGORY_KEY_7（模式）/ CATEGORY_KEY_8（帮助与反馈/分享）/ CATEGORY_KEY_9（隐私/关于）
 * 条目在 onCreate 之后才从 PreferenceScreen 摘掉，onCreate 内所有 findPreference 都已正常执行，不触发空指针。
 */
public final class SettingsTrim {

    private static final String TAG = MainHook.TAG;
    private static XposedModule sXposed;

    private static final String[] REMOVE_KEYS = {
            "EPP_TICKET_KEY",
            "KG_STORE_KEY",
            "KG_CD_STORE_KEY",
            "UNICOM",
            "CATEGORY_KEY_7",
            "CATEGORY_KEY_8",
            "CATEGORY_KEY_9",
    };

    private SettingsTrim() {}

    public static void install(XposedModule xposed, ClassLoader cl) {
        sXposed = xposed;
        int n = 0;
        try {
            Class<?> cls = Class.forName("com.kugou.android.setting.activity.SettingFragment", false, cl);
            Method m = cls.getDeclaredMethod("onCreate", android.os.Bundle.class);
            xposed.hook(m)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(chain -> {
                        Object r = chain.proceed();
                        try {
                            trim(chain.getThisObject());
                        } catch (Throwable t) {
                            log("settings trim failed: " + t);
                        }
                        return r;
                    });
            n++;
        } catch (Throwable t) {
            log("hook SettingFragment.onCreate failed: " + t);
        }
        log("settingstrim install done: hooks=" + n);
    }

    private static void trim(Object fragment) {
        if (fragment == null) return;
        Object screen = null;
        try {
            screen = fragment.getClass().getMethod("getPreferenceScreen").invoke(fragment);
        } catch (Throwable ignored) {
        }
        int removed = 0;
        for (String key : REMOVE_KEYS) {
            try {
                Object pref = find(fragment, key);
                if (pref == null) {
                    log("pref missing: " + key);
                    continue;
                }
                boolean ok = removeFromParent(pref) || (screen != null && callRemove(screen, pref));
                if (ok) removed++;
                else log("remove failed: " + key);
            } catch (Throwable t) {
                log("remove " + key + " error: " + t);
            }
        }
        log("settingstrim removed=" + removed + "/" + REMOVE_KEYS.length);
    }

    private static Object find(Object fragment, String key) {
        for (Method m : fragment.getClass().getMethods()) {
            if (!m.getName().equals("findPreference") || m.getParameterCount() != 1) continue;
            Class<?> pt = m.getParameterTypes()[0];
            if (pt == String.class || pt == CharSequence.class) {
                try {
                    return m.invoke(fragment, key);
                } catch (Throwable ignored) {
                }
            }
        }
        return null;
    }

    private static boolean removeFromParent(Object pref) {
        try {
            Object parent = pref.getClass().getMethod("getParent").invoke(pref);
            if (parent == null) return false;
            return callRemove(parent, pref);
        } catch (Throwable t) {
            return false;
        }
    }

    private static boolean callRemove(Object group, Object pref) {
        for (Method m : group.getClass().getMethods()) {
            if (!m.getName().equals("removePreference") || m.getParameterCount() != 1) continue;
            Class<?> pt = m.getParameterTypes()[0];
            if (pt.isInstance(pref)) {
                try {
                    m.invoke(group, pref);
                    return true;
                } catch (Throwable ignored) {
                }
            }
        }
        return false;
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
