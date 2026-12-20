package com.kugou.lite.DeepSeek;

import android.util.Log;
import android.view.View;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModule;

/**
 * 酷狗概念版 5.3.4 去「发现页顶部免费听」（首页 MusicFragment 顶部三 tab：发现 / 免费听 / 乐库）。
 *
 * 5.3.4 坐标（MusicFragment）：
 *   H=0 发现（DiscoveryFragment5, 字段 c, 按钮 f=kg_music_a_button）
 *   I=1 免费听（AIFreeListenFragment, 字段 d, 按钮 g=kg_music_c_button）
 *   J=2 乐库（YuekuFragment, 字段 b, 按钮 h=kg_music_b_button）
 * onViewCreated 里 new 三个 fragment 放进 ArrayList，再调 SwipeDelegate$ViewPageAdapter.C(fragments, titles, index)。
 *
 * 改法（全部走 hook，不动 smali）：
 *  1) MusicFragment.le()I → 默认 tab 恒返回 0（发现），原逻辑可能返回 I(1) 越到免费听。
 *  2) SwipeDelegate$ViewPageAdapter.C(ArrayList,ArrayList,int) 之前：
 *       从 fragments 删掉 AIFreeListenFragment，同下标删 titles；
 *       静态字段改写 I=-1（免费听作废）、J=1（乐库 = 过滤后的第 2 页）。
 *  3) onViewCreated 之后：隐藏 免费听 按钮字段 g（MainTopImageView, kg_music_c_button），
 *       再压一次静态 I/J 兜底（onViewCreated 里会重新 sput I=1/J=2）。
 *  4) Re(int) 之后：再隐藏一次 g（防其他分支把它 setVisibility 回来）。
 *  5) Le()（免费听按钮点击入口）入口短路：I=-1 时 setCurrentItem 会越界。
 */
public final class NoFreeListenTab {

    private static final String TAG = MainHook.TAG;
    private static final String MUSIC = "com.kugou.android.app.home.discovery.MusicFragment";
    private static final String ADAPTER =
            "com.kugou.android.common.delegate.SwipeDelegate$ViewPageAdapter";
    private static final String FREE_FRAGMENT =
            "com.kugou.android.app.home.discovery.aifreelisten.AIFreeListenFragment";
    /** 顶部按钮皮肤/滚动显隐控制器（a0.z(IF) 按滚动位置把 h/i/j 三个按钮 setVisibility(0/8)） */
    private static final String TOP_CTRL = "com.kugou.android.app.home.discovery.a0";

    private static XposedModule sXposed;
    private static ClassLoader sCl;

    private NoFreeListenTab() {
    }

    public static void install(XposedModule xposed, ClassLoader cl) {
        sXposed = xposed;
        sCl = cl;
        int n = 0;

        Class<?> music;
        try {
            music = Class.forName(MUSIC, false, cl);
        } catch (Throwable t) {
            log("nofreelisten load MusicFragment failed: " + t);
            return;
        }

        // 1) le() 恒返回 0（H = 发现）
        try {
            Method le = music.getDeclaredMethod("le");
            xposed.hook(le)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(chain -> 0);
            n++;
        } catch (Throwable t) {
            log("hook MusicFragment.le failed: " + t);
        }

        // 2) ViewPageAdapter.C 之前过滤掉 AIFreeListenFragment
        try {
            Class<?> adapter = Class.forName(ADAPTER, false, cl);
            Method c = adapter.getDeclaredMethod("C",
                    java.util.ArrayList.class, java.util.ArrayList.class, int.class);
            xposed.hook(c)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(chain -> {
                        try {
                            Object[] args = chain.getArgs().toArray(new Object[0]);
                            filterAdapterLists(args);
                        } catch (Throwable t) {
                            log("filter adapter lists failed: " + t);
                        }
                        return chain.proceed();
                    });
            n++;
        } catch (Throwable t) {
            log("hook ViewPageAdapter.C failed: " + t);
        }

        // 3) onViewCreated after：隐藏 免费听 按钮 + 压静态字段
        try {
            Method ovc = music.getDeclaredMethod("onViewCreated",
                    View.class, android.os.Bundle.class);
            xposed.hook(ovc)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(chain -> {
                        Object r = chain.proceed();
                        Object self = chain.getThisObject();
                        fixStatics();
                        hideFreeButton(self, "onViewCreated");
                        return r;
                    });
            n++;
        } catch (Throwable t) {
            log("hook MusicFragment.onViewCreated failed: " + t);
        }

        // 4) Re(int) after：隐藏 免费听 按钮
        try {
            Method re = music.getDeclaredMethod("Re", int.class);
            xposed.hook(re)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(chain -> {
                        Object r = chain.proceed();
                        hideFreeButton(chain.getThisObject(), "Re");
                        return r;
                    });
            n++;
        } catch (Throwable t) {
            log("hook MusicFragment.Re failed: " + t);
        }

        // 5) Le() 免费听按钮点击入口 → 短路（I=-1 防越界）
        try {
            Method le = music.getDeclaredMethod("Le");
            xposed.hook(le)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(chain -> null);
            n++;
        } catch (Throwable t) {
            log("hook MusicFragment.Le failed: " + t);
        }

        // 6) a0.z(IF) after：滚动时会把 kg_music_c_button(字段 i) 重新 setVisibility(0)，这里再压回 GONE
        try {
            Class<?> ctrl = Class.forName(TOP_CTRL, false, cl);
            Method z = ctrl.getDeclaredMethod("z", int.class, float.class);
            xposed.hook(z)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(chain -> {
                        Object r = chain.proceed();
                        try {
                            Object self = chain.getThisObject();
                            Field f = findField(self.getClass(), "i");
                            if (f != null) {
                                f.setAccessible(true);
                                Object v = f.get(self);
                                if (v instanceof View && ((View) v).getVisibility() != View.GONE) {
                                    ((View) v).setVisibility(View.GONE);
                                    log("free listen button hidden (a0.z)");
                                }
                            }
                        } catch (Throwable t) {
                            log("hide a0.i failed: " + t);
                        }
                        return r;
                    });
            n++;
        } catch (Throwable t) {
            log("hook a0.z failed: " + t);
        }

        log("nofreelistentab install done: hooks=" + n);
    }

    /** 在 C(fragments, titles, index) 里把 AIFreeListenFragment 删掉（两边同下标） */
    private static void filterAdapterLists(Object[] args) {
        if (args == null || args.length < 2) return;
        if (!(args[0] instanceof java.util.List) || !(args[1] instanceof java.util.List)) return;

        @SuppressWarnings("unchecked")
        java.util.List<Object> fragments = (java.util.List<Object>) args[0];
        @SuppressWarnings("unchecked")
        java.util.List<Object> titles = (java.util.List<Object>) args[1];

        boolean removed = false;
        for (int i = fragments.size() - 1; i >= 0; i--) {
            Object f = fragments.get(i);
            if (f == null) continue;
            if (FREE_FRAGMENT.equals(f.getClass().getName())) {
                fragments.remove(i);
                if (i < titles.size()) titles.remove(i);
                removed = true;
                log("removed AIFreeListenFragment at index " + i);
            }
        }
        if (removed) {
            fixStatics();
            log("adapter lists filtered: fragments=" + fragments.size()
                    + " titles=" + titles.size());
        }
    }

    /** I=-1（免费听作废）、J=1（乐库 = 过滤后的第 2 页） */
    private static void fixStatics() {
        if (sCl == null) return;
        try {
            Class<?> music = Class.forName(MUSIC, false, sCl);
            try {
                Field fI = music.getDeclaredField("I");
                fI.setAccessible(true);
                fI.setInt(null, -1);
            } catch (Throwable ignored) {
            }
            try {
                Field fJ = music.getDeclaredField("J");
                fJ.setAccessible(true);
                fJ.setInt(null, 1);
            } catch (Throwable ignored) {
            }
        } catch (Throwable t) {
            log("fixStatics failed: " + t);
        }
    }

    private static void hideFreeButton(Object fragment, String where) {
        if (fragment == null) return;
        try {
            Field f = findField(fragment.getClass(), "g");
            if (f == null) return;
            f.setAccessible(true);
            Object v = f.get(fragment);
            if (v instanceof View) {
                View view = (View) v;
                if (view.getVisibility() != View.GONE) {
                    view.setVisibility(View.GONE);
                    log("free listen button hidden (" + where + ")");
                }
            }
        } catch (Throwable t) {
            log("hideFreeButton failed (" + where + "): " + t);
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
