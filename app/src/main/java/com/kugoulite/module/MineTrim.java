package com.kugoulite.module;

import android.util.Log;
import android.view.View;
import android.view.ViewGroup;

import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;

import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModule;

/**
 * 酷狗概念版 5.3.4 我的页精简（v1.3.8：只隐藏「福利与活动 / 会员中心」卡片 + 现场快照诊断）。
 *
 * 隐藏目标（res/z/af0.xml，被 res/z/abu.xml = kg_mine_main_fragment include）：
 *   0x7f0a3379 userMainLayout_func_content_wrapper（卡片外壳，里面还有免模板 bar / 任务条 ViewStub）
 *   0x7f0a3378 userMainLayout_func_content（福利与活动 | 会员中心 那一行）
 * tab 保持原样「音乐 / AI作品 / 社区」（v1.3.5/v1.3.6 的 T9/B5 裁剪已在 v1.3.7 回退）。
 *
 * v1.3.8 加诊断：onViewCreated / onResume 之后把 MineMainTabPagerDelegate 的状态
 * （tab 视图可见性/子控件数/tabArray 数、ViewPager 可见性/getAdapter、adapter i/j 长度、
 * MineMainFragment.b[]）写日志（sXposed.log → HKP 日志文件）。
 * 若发现 tab 视图子控件为 0，则反射重调一次 MineMainTabPagerDelegate.e(0)。
 */
public final class MineTrim {

    private static final String TAG = MainHook.TAG;
    private static final String MINE = "com.kugou.android.app.home.mine.MineMainFragment";
    private static final String DELEGATE = "com.kugou.android.app.home.mine.MineMainTabPagerDelegate";

    private static final int ID_FUNC_CONTENT_WRAPPER = 0x7f0a3379;
    private static final int ID_FUNC_CONTENT = 0x7f0a3378;

    private static XposedModule sXposed;
    private static volatile boolean sHiddenLogged = false;
    private static volatile int sSnapCount = 0;

    private MineTrim() {
    }

    public static void install(XposedModule xposed, ClassLoader cl) {
        sXposed = xposed;
        int n = 0;

        Class<?> mine;
        try {
            mine = Class.forName(MINE, false, cl);
        } catch (Throwable t) {
            flog("minetrim load class failed: " + t);
            return;
        }

        // 1) onViewCreated：隐藏卡片 + 快照
        try {
            Method ovc = mine.getDeclaredMethod("onViewCreated", View.class, android.os.Bundle.class);
            xposed.hook(ovc)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(chain -> {
                        Object r = chain.proceed();
                        Object self = chain.getThisObject();
                        try {
                            hideCard(self, "onViewCreated");
                        } catch (Throwable t) {
                            flog("minetrim hide card failed: " + t);
                        }
                        try {
                            snapshot(self, "onViewCreated");
                        } catch (Throwable t) {
                            flog("minetrim snap onViewCreated failed: " + t);
                        }
                        return r;
                    });
            n++;
        } catch (Throwable t) {
            flog("minetrim hook onViewCreated failed: " + t);
        }

        // 2) onResume / onFragmentResume：再隐藏 + 快照一次
        for (String name : new String[]{"onResume", "onFragmentResume"}) {
            try {
                Method m = mine.getDeclaredMethod(name);
                xposed.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept(chain -> {
                            Object r = chain.proceed();
                            Object self = chain.getThisObject();
                            try {
                                hideCard(self, name);
                            } catch (Throwable t) {
                                flog("minetrim hide card failed: " + t);
                            }
                            try {
                                if (sSnapCount < 4) snapshot(self, name);
                            } catch (Throwable t) {
                                flog("minetrim snap failed: " + t);
                            }
                            return r;
                        });
                n++;
            } catch (Throwable t) {
                flog("minetrim hook " + name + " failed: " + t);
            }
        }

        // 3) MineMainTabPagerDelegate.e(int) 之后记一行完成日志
        try {
            Class<?> del = Class.forName(DELEGATE, false, cl);
            Method e = del.getDeclaredMethod("e", int.class);
            xposed.hook(e)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(chain -> {
                        Object r = chain.proceed();
                        flog("minetrim delegate.e done");
                        return r;
                    });
            n++;
        } catch (Throwable t) {
            flog("minetrim hook delegate.e failed: " + t);
        }

        flog("minetrim install done: hooks=" + n);
    }

    /** 现场快照：MineMainTabPagerDelegate 的 tab/pager/adapter 状态 */
    private static void snapshot(Object self, String from) {
        sSnapCount++;
        StringBuilder sb = new StringBuilder("minetrim snap[" + from + "]");
        try {
            sb.append(" rootView=").append(fragmentView(self) != null);
            Object g0 = fld(self, "g0");
            sb.append(" g0=").append(g0 != null);
            Object tab = g0 != null ? fld(g0, "c") : null;
            Object pager = g0 != null ? fld(g0, "d") : null;
            Object ad = g0 != null ? fld(g0, "e") : null;
            if (tab instanceof View) {
                View tv = (View) tab;
                sb.append(" tabVis=").append(tv.getVisibility())
                        .append(" tabH=").append(tv.getHeight())
                        .append(" tabW=").append(tv.getWidth());
                try {
                    Object arr = invokeNoArg(tab, "getTabArray");
                    sb.append(" tabArr=").append(arr instanceof List ? ((List<?>) arr).size() : String.valueOf(arr));
                } catch (Throwable t) {
                    sb.append(" tabArr=err");
                }
                Object h = fld(tab, "h");
                if (h instanceof ViewGroup) {
                    sb.append(" tabChildren=").append(((ViewGroup) h).getChildCount());
                }
            } else {
                sb.append(" tab=null");
            }
            if (pager instanceof View) {
                View pv = (View) pager;
                sb.append(" pagerVis=").append(pv.getVisibility())
                        .append(" pagerH=").append(pv.getHeight());
                try {
                    Object adp = invokeNoArg(pager, "getAdapter");
                    sb.append(" pagerAdapter=").append(adp != null);
                } catch (Throwable t) {
                    sb.append(" pagerAdapter=err");
                }
            } else {
                sb.append(" pager=null");
            }
            if (ad != null) {
                Object li = fld(ad, "i");
                Object lj = fld(ad, "j");
                sb.append(" i=").append(li instanceof List ? ((List<?>) li).size() : -1)
                        .append(" j=").append(lj instanceof List ? ((List<?>) lj).size() : -1);
            } else {
                sb.append(" ad=null");
            }
            Object b = fld(self, "b");
            if (b != null && b.getClass().isArray()) {
                int len = Array.getLength(b);
                int nn = 0;
                for (int k = 0; k < len; k++) if (Array.get(b, k) != null) nn++;
                sb.append(" bLen=").append(len).append(" bNonNull=").append(nn);
            }
            flog(sb.toString());

            // 兜底修复：tab 视图没有子控件 → 重跑一次 delegate.e(0)
            boolean needRepair = false;
            if (tab instanceof ViewGroup) {
                Object h = fld(tab, "h");
                if (h instanceof ViewGroup && ((ViewGroup) h).getChildCount() == 0) needRepair = true;
            } else if (tab == null && g0 != null) {
                needRepair = true;
            }
            if (needRepair && g0 != null) {
                try {
                    Method e = g0.getClass().getDeclaredMethod("e", int.class);
                    e.setAccessible(true);
                    e.invoke(g0, 0);
                    flog("minetrim repair delegate.e(0) invoked");
                    snapshot2(g0);
                } catch (Throwable t) {
                    flog("minetrim repair delegate.e failed: " + t);
                }
            }
        } catch (Throwable t) {
            flog("minetrim snap failed: " + t);
        }
    }

    private static void snapshot2(Object g0) {
        try {
            Object tab = fld(g0, "c");
            Object ad = fld(g0, "e");
            StringBuilder sb = new StringBuilder("minetrim snap2");
            if (tab != null) {
                Object h = fld(tab, "h");
                sb.append(" tabChildren=").append(h instanceof ViewGroup ? ((ViewGroup) h).getChildCount() : -1);
            }
            if (ad != null) {
                Object li = fld(ad, "i");
                Object lj = fld(ad, "j");
                sb.append(" i=").append(li instanceof List ? ((List<?>) li).size() : -1)
                        .append(" j=").append(lj instanceof List ? ((List<?>) lj).size() : -1);
            }
            flog(sb.toString());
        } catch (Throwable t) {
            flog("minetrim snap2 failed: " + t);
        }
    }

    private static Object fragmentView(Object fragment) {
        try {
            Method getView = fragment.getClass().getMethod("getView");
            return getView.invoke(fragment);
        } catch (Throwable t) {
            flog("minetrim getView failed: " + t);
            return null;
        }
    }

    private static void hideCard(Object fragment, String from) {
        if (fragment == null) return;
        Object v = fragmentView(fragment);
        if (!(v instanceof View)) return;
        View root = (View) v;
        View wrapper = root.findViewById(ID_FUNC_CONTENT_WRAPPER);
        View content = root.findViewById(ID_FUNC_CONTENT);
        if (wrapper != null && wrapper.getVisibility() != View.GONE) {
            wrapper.setVisibility(View.GONE);
            if (!sHiddenLogged) {
                sHiddenLogged = true;
                flog("minetrim card hidden(" + from + ") wrapper=" + ID_FUNC_CONTENT_WRAPPER);
            }
        }
        if (content != null && content.getVisibility() != View.GONE) {
            content.setVisibility(View.GONE);
        }
    }

    private static Object fld(Object obj, String name) throws Exception {
        Class<?> c = obj.getClass();
        while (c != null) {
            try {
                Field f = c.getDeclaredField(name);
                f.setAccessible(true);
                return f.get(obj);
            } catch (NoSuchFieldException e) {
                c = c.getSuperclass();
            }
        }
        return null;
    }

    private static Object invokeNoArg(Object obj, String name) throws Exception {
        Method m = obj.getClass().getMethod(name);
        return m.invoke(obj);
    }

    private static void flog(String msg) {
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
