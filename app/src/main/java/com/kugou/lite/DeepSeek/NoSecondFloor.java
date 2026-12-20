package com.kugou.lite.DeepSeek;

import android.util.Log;
import android.view.View;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModule;

/**
 * 酷狗概念版 5.3.4 去发现页下拉「二楼 / 消消乐」，保留下拉刷新。
 *
 * 5.3.4 坐标（与 5.3.1 同包同名，但行为类在 behaviors 子包）：
 * 1) PullStatusBehavior.onDependentViewChanged(CoordinatorLayout, View, View)Z
 *    下拉超过 ENTRY_FLOOR_HEIGHT → 分支把 k 置 5（进二楼态）+ 调 C()（o=true + 震动）。
 *    Xposed 在 proceed 后把字段 k 从 5 改回 3（释放刷新态）→ 只停「释放刷新」，不进二楼。
 * 2) PullStatusBehavior.C()V （private）
 *    进二楼的触发点，入口短路直接返回。
 * 3) SecondFloorContainerBehavior
 *    onLayoutChild / onDependentViewChanged 按比例把二楼容器（字段 l，资源名
 *    second_floor_fragment_container）渐显；after hook 里每次强制 GONE + alpha 0。
 * 4) com.kugou.android.app.home.discovery.floor.b.i()V （private）
 *    把 ChannelMainFragment / ChannelFreeModeFragment add 进二楼容器的总入口，短路。
 */
public final class NoSecondFloor {

    private static final String TAG = MainHook.TAG;
    private static final String PULL =
            "com.kugou.android.app.home.discovery.behaviors.PullStatusBehavior";
    private static final String CONTAINER =
            "com.kugou.android.app.home.discovery.behaviors.SecondFloorContainerBehavior";
    private static final String FLOOR_LOADER =
            "com.kugou.android.app.home.discovery.floor.b";

    private static XposedModule sXposed;

    private NoSecondFloor() {
    }

    public static void install(XposedModule xposed, ClassLoader cl) {
        sXposed = xposed;
        int n = 0;

        // 1) PullStatusBehavior.onDependentViewChanged after：k=5（进二楼）→ 3（释放刷新）
        try {
            Class<?> pull = Class.forName(PULL, false, cl);
            Method m = findBoolMethod(pull, "onDependentViewChanged", 3);
            if (m != null) {
                xposed.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept(chain -> {
                            Object r = chain.proceed();
                            try {
                                fixPullState(chain.getThisObject());
                            } catch (Throwable t) {
                                log("fixPullState failed: " + t);
                            }
                            return r;
                        });
                n++;
            } else {
                log("PullStatusBehavior.onDependentViewChanged not found");
            }
        } catch (Throwable t) {
            log("hook PullStatusBehavior.onDependentViewChanged failed: " + t);
        }

        // 2) PullStatusBehavior.C() 入口短路（进二楼 + 震动触发点）
        try {
            Class<?> pull = Class.forName(PULL, false, cl);
            Method c = pull.getDeclaredMethod("C");
            xposed.hook(c)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(chain -> null);
            n++;
        } catch (Throwable t) {
            log("hook PullStatusBehavior.C failed: " + t);
        }

        // 3) SecondFloorContainerBehavior：二楼容器常 GONE
        try {
            Class<?> container = Class.forName(CONTAINER, false, cl);
            Method layout = findBoolMethod(container, "onLayoutChild", 3);
            if (layout != null) {
                xposed.hook(layout)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept(chain -> {
                            Object r = chain.proceed();
                            hideContainer(chain.getThisObject());
                            return r;
                        });
                n++;
            } else {
                log("SecondFloorContainerBehavior.onLayoutChild not found");
            }
            Method dep = findBoolMethod(container, "onDependentViewChanged", 3);
            if (dep != null) {
                xposed.hook(dep)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept(chain -> {
                            Object r = chain.proceed();
                            hideContainer(chain.getThisObject());
                            return r;
                        });
                n++;
            } else {
                log("SecondFloorContainerBehavior.onDependentViewChanged not found");
            }
        } catch (Throwable t) {
            log("hook SecondFloorContainerBehavior failed: " + t);
        }

        // 4) floor.b.i() 二楼内容加载短路
        try {
            Class<?> loader = Class.forName(FLOOR_LOADER, false, cl);
            Method i = loader.getDeclaredMethod("i");
            xposed.hook(i)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(chain -> null);
            n++;
        } catch (Throwable t) {
            log("hook floor.b.i failed: " + t);
        }

        log("nosecondfloor install done: hooks=" + n);
    }

    private static Method findBoolMethod(Class<?> cls, String name, int argc) {
        for (Method m : cls.getDeclaredMethods()) {
            if (m.getName().equals(name) && m.getParameterCount() == argc
                    && m.getReturnType() == boolean.class) {
                return m;
            }
        }
        for (Method m : cls.getDeclaredMethods()) {
            if (m.getName().equals(name) && m.getParameterCount() == argc) {
                return m;
            }
        }
        return null;
    }

    private static void fixPullState(Object self) {
        if (self == null) return;
        try {
            Field k = self.getClass().getDeclaredField("k");
            k.setAccessible(true);
            if (k.getInt(self) == 5) {
                k.setInt(self, 3);
                log("pull state 5->3");
            }
        } catch (Throwable t) {
            // 名字不符时兜底：任意 int 字段值为 5 → 3
            for (Field f : self.getClass().getDeclaredFields()) {
                if (f.getType() != int.class) continue;
                try {
                    f.setAccessible(true);
                    if (f.getInt(self) == 5) {
                        f.setInt(self, 3);
                        log("pull state fallback 5->3 field=" + f.getName());
                    }
                } catch (Throwable ignored) {
                }
            }
        }
    }

    private static void hideContainer(Object self) {
        if (self == null) return;
        try {
            Object v = null;
            try {
                Field l = self.getClass().getDeclaredField("l");
                l.setAccessible(true);
                v = l.get(self);
            } catch (Throwable ignored) {
            }
            if (!(v instanceof View)) {
                for (Field f : self.getClass().getDeclaredFields()) {
                    if (View.class.isAssignableFrom(f.getType())) {
                        try {
                            f.setAccessible(true);
                            Object o = f.get(self);
                            if (o instanceof View) {
                                v = o;
                                break;
                            }
                        } catch (Throwable ignored) {
                        }
                    }
                }
            }
            if (v instanceof View) {
                View view = (View) v;
                if (view.getVisibility() != View.GONE) view.setVisibility(View.GONE);
                if (view.getAlpha() != 0f) view.setAlpha(0f);
            }
        } catch (Throwable ignored) {
        }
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
