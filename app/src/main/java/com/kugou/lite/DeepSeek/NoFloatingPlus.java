package com.kugou.lite.DeepSeek;

import android.util.Log;
import android.view.View;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModule;

/**
 * 酷狗概念版 5.3.4 去发现页「悬浮加号」（右下角发布 / AI 创作悬浮球）。
 *
 * 5.3.4 坐标：
 *   DiscoveryBaseFragment.Ie()V（initStatusViews）里：
 *       K = 是否显示悬浮加号（n.H().h(KGConfigKeys.hk) && !p.g(false)）
 *       J = ViewUtils.a(getView(), i.discovery_more_layout)  (资源 0x7f0a0a44)
 *       K==true → J.setVisibility(0)；K==false → J.setVisibility(8)
 *   DiscoveryBaseFragment.Se()V：滚动到顶部时 K==true 会把 J 再 setVisibility(0)
 *   DiscoveryBaseFragment$q.b()V（FloorsRefreshListener）：J.setVisibility(0)
 *
 * 改法：hook 这三个点 after，把 K 压成 false，把 J（discovery_more_layout 容器）强制 GONE。
 */
public final class NoFloatingPlus {

    private static final String TAG = MainHook.TAG;
    private static final String BASE =
            "com.kugou.android.app.home.discovery.DiscoveryBaseFragment";
    private static final String REFRESH_LISTENER = BASE + "$q";
    private static final int ID_MORE_LAYOUT = 0x7f0a0a44;

    private static XposedModule sXposed;
    private static volatile boolean sDiagLogged = false;

    private NoFloatingPlus() {
    }

    public static void install(XposedModule xposed, ClassLoader cl) {
        sXposed = xposed;
        int n = 0;

        Class<?> base;
        try {
            base = Class.forName(BASE, false, cl);
        } catch (Throwable t) {
            log("nofloatingplus load class failed: " + t);
            return;
        }

        // 1) Ie()V after
        try {
            Method ie = base.getDeclaredMethod("Ie");
            xposed.hook(ie)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(chain -> {
                        Object r = chain.proceed();
                        Object self = chain.getThisObject();
                        hidePlus(self, "Ie");
                        if (!sDiagLogged) {
                            sDiagLogged = true;
                            log("Ie diag: " + describe(self));
                        }
                        return r;
                    });
            n++;
        } catch (Throwable t) {
            log("hook DiscoveryBaseFragment.Ie failed: " + t);
        }

        // 2) Se()V after
        try {
            Method se = base.getDeclaredMethod("Se");
            xposed.hook(se)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(chain -> {
                        Object r = chain.proceed();
                        hidePlus(chain.getThisObject(), "Se");
                        return r;
                    });
            n++;
        } catch (Throwable t) {
            log("hook DiscoveryBaseFragment.Se failed: " + t);
        }

        // 3) DiscoveryBaseFragment$q.b()V after
        try {
            Class<?> q = Class.forName(REFRESH_LISTENER, false, cl);
            Method b = q.getDeclaredMethod("b");
            xposed.hook(b)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(chain -> {
                        Object r = chain.proceed();
                        try {
                            Object self = chain.getThisObject();
                            Object outer = null;
                            for (Field f : self.getClass().getDeclaredFields()) {
                                try {
                                    f.setAccessible(true);
                                    Object v = f.get(self);
                                    if (v != null && v.getClass().getName().equals(BASE)) {
                                        outer = v;
                                        break;
                                    }
                                } catch (Throwable ignored) {
                                }
                            }
                            if (outer != null) hidePlus(outer, "q.b");
                        } catch (Throwable t) {
                            log("q.b hide failed: " + t);
                        }
                        return r;
                    });
            n++;
        } catch (Throwable t) {
            log("hook DiscoveryBaseFragment$q.b failed: " + t);
        }

        log("nofloatingplus install done: hooks=" + n);
    }

    private static void hidePlus(Object fragment, String where) {
        if (fragment == null) return;
        try {
            // K=false（字段在父类 DiscoveryBaseFragment，运行时 getClass() 是子类 DiscoveryFragment5，
            // 必须沿继承链找，否则 getDeclaredField 抛 NoSuchFieldException 被吞）
            try {
                Field k = findField(fragment.getClass(), "K");
                if (k != null) {
                    k.setAccessible(true);
                    if (k.getBoolean(fragment)) {
                        k.setBoolean(fragment, false);
                    }
                }
            } catch (Throwable ignored) {
            }
            // J → GONE
            View target = null;
            try {
                Field j = findField(fragment.getClass(), "J");
                if (j != null) {
                    j.setAccessible(true);
                    Object v = j.get(fragment);
                    if (v instanceof View) target = (View) v;
                }
            } catch (Throwable ignored) {
            }
            if (target == null) {
                // 兜底：按资源 id 在 View 字段里找
                for (Field f : allFields(fragment.getClass())) {
                    if (!View.class.isAssignableFrom(f.getType())) continue;
                    try {
                        f.setAccessible(true);
                        Object v = f.get(fragment);
                        if (v instanceof View && ((View) v).getId() == ID_MORE_LAYOUT) {
                            target = (View) v;
                            break;
                        }
                    } catch (Throwable ignored) {
                    }
                }
            }
            if (target != null && target.getVisibility() != View.GONE) {
                target.setVisibility(View.GONE);
                log("floating plus hidden (" + where + ")");
            }
        } catch (Throwable t) {
            log("hidePlus failed (" + where + "): " + t);
        }
    }

    private static String describe(Object fragment) {
        try {
            StringBuilder sb = new StringBuilder("cls=").append(fragment.getClass().getName());
            Field k = findField(fragment.getClass(), "K");
            if (k != null) {
                k.setAccessible(true);
                sb.append(" K=").append(k.getBoolean(fragment));
            } else {
                sb.append(" K=<null>");
            }
            Field j = findField(fragment.getClass(), "J");
            if (j != null) {
                j.setAccessible(true);
                Object v = j.get(fragment);
                if (v instanceof View) {
                    sb.append(" J.vis=").append(((View) v).getVisibility())
                            .append(" J.id=").append(Integer.toHexString(((View) v).getId()));
                } else {
                    sb.append(" J=<null>");
                }
            } else {
                sb.append(" J=<nofield>");
            }
            return sb.toString();
        } catch (Throwable t) {
            return "describe failed: " + t;
        }
    }

    private static Field findField(Class<?> c, String name) {
        while (c != null) {
            try {
                return c.getDeclaredField(name);
            } catch (Throwable ignored) {
                c = c.getSuperclass();
            }
        }
        return null;
    }

    private static java.util.List<Field> allFields(Class<?> c) {
        java.util.List<Field> out = new java.util.ArrayList<>();
        while (c != null && c != Object.class) {
            for (Field f : c.getDeclaredFields()) out.add(f);
            c = c.getSuperclass();
        }
        return out;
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
