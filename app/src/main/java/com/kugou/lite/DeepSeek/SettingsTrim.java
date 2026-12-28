package com.kugou.lite.DeepSeek;

import android.util.Log;

import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModule;

/**
 * 酷狗概念版 5.3.4 精简设置页。
 *
 * v1.3.2 用「removePreference / getParent」这种静态方法名反射删除 —— 5.3.4 里
 * Preference 被混淆，没有 getParent；PreferenceScreen 也没有 removePreference。
 * 结果 7 项全部 remove failed，界面没变化。
 *
 * v1.3.3 改用 5.3.4 实物方法（动态反射真实名）：
 *   PreferenceGroup.C0()            → getPreferenceCount
 *   PreferenceGroup.B0(int)         → getPreference(i)
 *   PreferenceGroup.F0(Preference)  → removePreference 本体（G0 + D 刷新）
 *   Preference.n()                  → getKey
 *   PreferenceGroup.C               → 内部 List（F0 失败时的兜底直删）
 *
 * hook 点：SettingFragment.onCreate(Bundle) after + PreferenceFragment.onStart() after（幂等兜底）。
 * 删除目标：5 条（EPP_TICKET_KEY / KG_STORE_KEY / KG_CD_STORE_KEY / PUTAO_STORE_KEY / UNICOM）
 *         + 2 个整分类（CATEGORY_KEY_7 模式 / CATEGORY_KEY_8 帮助与反馈、分享）
 *         + 隐私 7 条（CATEGORY_KEY_9 里除 ABOUT 外全删，ABOUT「关于酷狗概念版」保留）。
 */
public final class SettingsTrim {

    private static final String TAG = MainHook.TAG;
    private static XposedModule sXposed;
    private static ClassLoader sCl;
    private static volatile boolean sTrimEnabled = true;

    private static final Set<String> REMOVE = new HashSet<String>();

    static {
        REMOVE.add("EPP_TICKET_KEY");
        REMOVE.add("KG_STORE_KEY");
        REMOVE.add("KG_CD_STORE_KEY");
        REMOVE.add("PUTAO_STORE_KEY");          // 扑淘商城
        REMOVE.add("UNICOM");
        REMOVE.add("CATEGORY_KEY_7");           // 模式（未成年人模式）
        REMOVE.add("CATEGORY_KEY_8");           // 帮助与反馈 + 分享
        // CATEGORY_KEY_9 不再整分类删：保留「关于酷狗概念版」(ABOUT)，其余 7 条逐条删
        REMOVE.add("ST_PRIVACY_USER_SERVER");
        REMOVE.add("ST_PRIVACY_POLICY_SUMMARY");
        REMOVE.add("PRIVACY_POLICY_KEY");
        REMOVE.add("PRIVACY_CHILDREN_POLICY_CENTER");
        REMOVE.add("ST_PERMISSION_DES");
        REMOVE.add("ST_USER_INFO_LSIT");
        REMOVE.add("ST_THIRD_SDK_LIST");
    }

    private static final String CLS_SETTING = DexKitPreload.cls(
            "setting.fragment", "com.kugou.android.setting.activity.SettingFragment");
    private static final String CLS_PREF_FRAGMENT = "com.kugou.framework.setting.preference.PreferenceFragment";
    private static final String CLS_GROUP = "com.kugou.framework.setting.preference.PreferenceGroup";

    private SettingsTrim() {}

    public static void install(XposedModule xposed, ClassLoader cl) {
        install(xposed, cl, true);
    }

    /**
     * v1.17.1：设置页「酷狗概念版模块」入口改由这里统一驱动（SettingsTrim 的两条 hook 在 5.3.4 实机确认会触发）。
     * trimEnabled=false 时只注入入口、不精简设置项（对应功能开关里的 settingstrim）。
     */
    public static void install(XposedModule xposed, ClassLoader cl, boolean trimEnabled) {
        sXposed = xposed;
        sCl = cl;
        sTrimEnabled = trimEnabled;
        SettingsEntry.init(xposed);
        int n = 0;

        try {
            Class<?> cls = Class.forName(CLS_SETTING, false, cl);
            Method onCreate = cls.getDeclaredMethod("onCreate", android.os.Bundle.class);
            xposed.hook(onCreate)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(chain -> {
                        Object r = chain.proceed();
                        try {
                            if (sTrimEnabled) trim(chain.getThisObject());
                        } catch (Throwable t) {
                            log("settingstrim onCreate trim error: " + t);
                        }
                        try {
                            SettingsEntry.ensureFor(chain.getThisObject());
                        } catch (Throwable t) {
                            log("settingstrim onCreate entry error: " + t);
                        }
                        return r;
                    });
            n++;
        } catch (Throwable t) {
            log("hook SettingFragment.onCreate failed: " + t);
        }

        // 幂等兜底：PreferenceFragment.onStart after 再扫一遍（防止 Sword 壳下 onCreate 返回时屏还没建好）
        try {
            Class<?> pf = Class.forName(CLS_PREF_FRAGMENT, false, cl);
            Method onStart = pf.getDeclaredMethod("onStart");
            xposed.hook(onStart)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(chain -> {
                        Object r = chain.proceed();
                        try {
                            if (sTrimEnabled) trim(chain.getThisObject());
                        } catch (Throwable t) {
                            log("settingstrim onStart trim error: " + t);
                        }
                        try {
                            SettingsEntry.ensureFor(chain.getThisObject());
                        } catch (Throwable t) {
                            log("settingstrim onStart entry error: " + t);
                        }
                        return r;
                    });
            n++;
        } catch (Throwable t) {
            log("hook PreferenceFragment.onStart failed: " + t);
        }

        log("settingstrim install done: hooks=" + n + " trim=" + trimEnabled);
    }

    private static void trim(Object fragment) {
        if (fragment == null) return;
        try {
            Object screen = invokeNoArg(fragment, "getPreferenceScreen");
            if (screen == null) {
                log("settingstrim: screen null");
                return;
            }
            int removed = prune(screen, 0);
            if (removed > 0) {
                log("settingstrim removed=" + removed + " screenNow=" + countOf(screen));
            }
        } catch (Throwable t) {
            log("settingstrim error: " + t);
        }
    }

    private static int prune(Object group, int depth) {
        if (depth > 4) return 0;
        int removed = 0;
        int count = countOf(group);
        for (int i = count - 1; i >= 0; i--) {
            Object p = itemOf(group, i);
            if (p == null) continue;
            String key = keyOf(p);
            if (key != null && REMOVE.contains(key)) {
                if (removeChild(group, p)) {
                    removed++;
                    log("settingstrim removed: " + key);
                } else {
                    log("settingstrim remove failed: " + key);
                }
            } else if (isGroup(p)) {
                removed += prune(p, depth + 1);
            }
        }
        return removed;
    }

    /** PreferenceGroup.C0()I → getPreferenceCount */
    private static int countOf(Object group) {
        try {
            Method m = group.getClass().getMethod("C0");
            Object r = m.invoke(group);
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

    /** PreferenceGroup.B0(I) → getPreference(i) */
    private static Object itemOf(Object group, int i) {
        try {
            Method m = group.getClass().getMethod("B0", int.class);
            return m.invoke(group, i);
        } catch (Throwable ignored) {
        }
        try {
            Field f = findListField(group.getClass());
            if (f != null) {
                Object l = f.get(group);
                if (l instanceof List) return ((List<?>) l).get(i);
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    /** Preference.n() → getKey */
    private static String keyOf(Object pref) {
        try {
            Method m = pref.getClass().getMethod("n");
            Object r = m.invoke(pref);
            if (r instanceof String) return (String) r;
        } catch (Throwable ignored) {
        }
        try {
            Method m = pref.getClass().getMethod("getKey");
            Object r = m.invoke(pref);
            if (r instanceof String) return (String) r;
        } catch (Throwable ignored) {
        }
        return null;
    }

    /** PreferenceGroup.F0(Preference)Z → removePreference 本体；失败兜底直删 C 列表 */
    private static boolean removeChild(Object group, Object p) {
        for (Method m : group.getClass().getMethods()) {
            if (!m.getName().equals("F0") || m.getParameterCount() != 1) continue;
            if (!m.getParameterTypes()[0].isInstance(p)) continue;
            try {
                Object r = m.invoke(group, p);
                if (!(r instanceof Boolean) || ((Boolean) r)) return true;
            } catch (Throwable ignored) {
            }
        }
        try {
            Field f = findListField(group.getClass());
            if (f != null) {
                Object l = f.get(group);
                if (l instanceof List) return ((List<?>) l).remove(p);
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    private static boolean isGroup(Object p) {
        try {
            Class<?> g = Class.forName(CLS_GROUP, false, sCl);
            return g.isInstance(p);
        } catch (Throwable t) {
            return false;
        }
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

    private static Object invokeNoArg(Object target, String name) throws Exception {
        Method m = target.getClass().getMethod(name);
        return m.invoke(target);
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
        try {
            File f = new File("/sdcard/Download/com.kugou.lite.DeepSeek.log");
            FileOutputStream fos = new FileOutputStream(f, true);
            fos.write((msg + "\n").getBytes("UTF-8"));
            fos.close();
        } catch (Throwable ignored) {
        }
    }
}
