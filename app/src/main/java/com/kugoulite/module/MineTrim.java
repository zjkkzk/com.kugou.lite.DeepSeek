package com.kugoulite.module;

import android.util.Log;
import android.view.View;

import java.io.FileOutputStream;
import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;

import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModule;

/**
 * 酷狗概念版 5.3.4 我的页精简（v1.3.5 起，v1.3.6 增加诊断日志 + e() 兜底修复）。
 *
 * 1) 我的页二级 tab「音乐 / AI作品 / 社区」→ 只留「音乐」
 *      MineMainFragment.T9() → String[]  tab 标题（t0 = {"音乐","AI作品","社区"}）
 *      MineMainFragment.B5() → AbsFrameworkFragment[]  tab 页（0=NavigationFragment,
 *                              1=MineAIFragment, 2=MineCommunityFragment）
 *      两处 hook 后裁到 1 项。
 * 2) 我的页头部卡片「福利与活动 / 会员中心」→ 隐藏
 *      res/z/af0.xml（被 res/z/abu.xml = kg_mine_main_fragment include）
 *      0x7f0a3379 userMainLayout_func_content_wrapper / 0x7f0a3378 userMainLayout_func_content
 * 3) v1.3.6：hook MineMainTabPagerDelegate.e(int) 之后做状态检查 + 兜底修复：
 *      若 adapter 的 i/j 列表不是 1 项（T9/B5 与内部逻辑尺寸不一致时 SwipeDelegate$ViewPageAdapter.C
 *      会直接 return 不写数据 → 我的页整块空白），用 host.B5()/T9() 重新 C(...) 一次；
 *      tab 视图子控件不是 1 个 → setTabArray 重设。日志写 /sdcard/Download/KuGouLiteModule.log。
 */
public final class MineTrim {

    private static final String TAG = MainHook.TAG;
    private static final String MINE = "com.kugou.android.app.home.mine.MineMainFragment";
    private static final String DELEGATE = "com.kugou.android.app.home.mine.MineMainTabPagerDelegate";

    /** res/z/af0.xml：福利与活动 / 会员中心 卡片外壳 */
    private static final int ID_FUNC_CONTENT_WRAPPER = 0x7f0a3379;
    /** res/z/af0.xml：福利与活动（左）| 会员中心（右）那一行 */
    private static final int ID_FUNC_CONTENT = 0x7f0a3378;

    private static XposedModule sXposed;
    private static volatile boolean sHiddenLogged = false;
    private static volatile int sT9Logs = 0;
    private static volatile int sB5Logs = 0;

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

        // 1) tab 标题数组裁到 1 项「音乐」
        try {
            Method t9 = mine.getDeclaredMethod("T9");
            xposed.hook(t9)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(chain -> {
                        Object r = chain.proceed();
                        Object out = trimArray(r, 1);
                        if (sT9Logs < 6) {
                            sT9Logs++;
                            flog("minetrim T9 " + lenStr(r) + " -> " + lenStr(out));
                        }
                        return out;
                    });
            n++;
        } catch (Throwable t) {
            flog("minetrim hook T9 failed: " + t);
        }

        // 2) tab 页面数组裁到 1 项（NavigationFragment）
        try {
            Method b5 = mine.getDeclaredMethod("B5");
            xposed.hook(b5)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(chain -> {
                        Object r = chain.proceed();
                        Object out = trimArray(r, 1);
                        if (sB5Logs < 6) {
                            sB5Logs++;
                            flog("minetrim B5 " + lenStr(r) + " -> " + lenStr(out) + " e0=" + firstStr(out));
                        }
                        return out;
                    });
            n++;
        } catch (Throwable t) {
            flog("minetrim hook B5 failed: " + t);
        }

        // 3) 隐藏 福利与活动 / 会员中心 卡片（onViewCreated 后）
        try {
            Method ovc = mine.getDeclaredMethod("onViewCreated", View.class, android.os.Bundle.class);
            xposed.hook(ovc)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(chain -> {
                        Object r = chain.proceed();
                        try {
                            hideCard(chain.getThisObject(), "onViewCreated");
                        } catch (Throwable t) {
                            flog("minetrim hide card failed: " + t);
                        }
                        return r;
                    });
            n++;
        } catch (Throwable t) {
            flog("minetrim hook onViewCreated failed: " + t);
        }

        // 4) 兜底：onResume / onFragmentResume 再隐藏一次
        for (String name : new String[]{"onResume", "onFragmentResume"}) {
            try {
                Method m = mine.getDeclaredMethod(name);
                xposed.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept(chain -> {
                            Object r = chain.proceed();
                            try {
                                hideCard(chain.getThisObject(), name);
                            } catch (Throwable t) {
                                flog("minetrim hide card failed: " + t);
                            }
                            return r;
                        });
                n++;
            } catch (Throwable t) {
                flog("minetrim hook " + name + " failed: " + t);
            }
        }

        // 5) 兜底：MineMainTabPagerDelegate.e(int) 之后检查 + 修复（防 adapter 尺寸不一致导致空白）
        try {
            Class<?> del = Class.forName(DELEGATE, false, cl);
            Method e = del.getDeclaredMethod("e", int.class);
            xposed.hook(e)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(chain -> {
                        Object r = chain.proceed();
                        try {
                            afterDelegateE(chain.getThisObject());
                        } catch (Throwable t) {
                            flog("minetrim afterE failed: " + t);
                        }
                        return r;
                    });
            n++;
        } catch (Throwable t) {
            flog("minetrim hook delegate.e failed: " + t);
        }

        flog("minetrim install done: hooks=" + n);
    }

    private static void afterDelegateE(Object del) throws Exception {
        Object tabView = field(del, "c");
        Object pager = field(del, "d");
        Object adapter = field(del, "e");
        Object host = field(del, "a");

        int ai = -1, aj = -1;
        if (adapter != null) {
            Object li = field(adapter, "i");
            Object lj = field(adapter, "j");
            if (li instanceof java.util.List) ai = ((java.util.List<?>) li).size();
            if (lj instanceof java.util.List) aj = ((java.util.List<?>) lj).size();
        }
        int tabChildren = -1;
        if (tabView != null) {
            Object h = field(tabView, "h");
            if (h instanceof android.view.ViewGroup) tabChildren = ((android.view.ViewGroup) h).getChildCount();
        }
        flog("minetrim afterE adapter i=" + ai + " j=" + aj + " tabChildren=" + tabChildren
                + " pager=" + (pager != null) + " tabView=" + (tabView != null));

        if (host == null) return;
        Object arr = invokeNoArg(host, "B5");
        Object names = invokeNoArg(host, "T9");
        int blen = arr != null ? Array.getLength(arr) : -1;
        int nlen = names != null ? Array.getLength(names) : -1;
        flog("minetrim afterE host B5=" + blen + " T9=" + nlen);

        // 修复 adapter（C 尺寸不一致时会静默 return → 列表为空 → 整页空白）
        if (adapter != null && (ai != 1 || aj != 1) && arr != null && names != null) {
            int len = Math.min(Array.getLength(arr), Array.getLength(names));
            if (len > 1) len = 1;
            if (len > 0) {
                ArrayList<Object> l1 = new ArrayList<Object>();
                ArrayList<Object> l2 = new ArrayList<Object>();
                for (int i = 0; i < len; i++) {
                    l1.add(Array.get(arr, i));
                    l2.add(Array.get(names, i));
                }
                Method c = adapter.getClass().getMethod("C", ArrayList.class, ArrayList.class, int.class);
                c.invoke(adapter, l1, l2, 0);
                flog("minetrim repair adapter C(" + len + ")");
            }
        }
        // 修复 tab 视图
        if (tabView != null && tabChildren != 1 && names != null && Array.getLength(names) > 0) {
            ArrayList<Object> l2 = new ArrayList<Object>();
            int len = Math.min(1, Array.getLength(names));
            for (int i = 0; i < len; i++) l2.add(Array.get(names, i));
            Method sta = tabView.getClass().getMethod("setTabArray", java.util.List.class);
            sta.invoke(tabView, l2);
            flog("minetrim repair tab setTabArray(" + l2.size() + ")");
        }
        // 修复 pager 的 adapter
        if (pager != null && adapter != null) {
            try {
                Object cur = invokeNoArg(pager, "getAdapter");
                if (cur == null) {
                    Method sa = null;
                    for (Method m : pager.getClass().getMethods()) {
                        if (m.getName().equals("setAdapter") && m.getParameterTypes().length == 1) {
                            sa = m;
                            break;
                        }
                    }
                    if (sa != null) {
                        sa.invoke(pager, adapter);
                        flog("minetrim repair pager.setAdapter");
                    }
                }
            } catch (Throwable t) {
                flog("minetrim pager adapter check failed: " + t);
            }
        }
    }

    /** 数组裁到 keep 项，其它类型原样返回 */
    private static Object trimArray(Object arr, int keep) {
        if (arr == null || !arr.getClass().isArray()) return arr;
        int len = Array.getLength(arr);
        if (len <= keep) return arr;
        Object out = Array.newInstance(arr.getClass().getComponentType(), keep);
        for (int i = 0; i < keep; i++) {
            Array.set(out, i, Array.get(arr, i));
        }
        return out;
    }

    private static String lenStr(Object arr) {
        if (arr == null) return "null";
        if (!arr.getClass().isArray()) return "notArray(" + arr.getClass().getName() + ")";
        return "len" + Array.getLength(arr);
    }

    private static String firstStr(Object arr) {
        if (arr == null || !arr.getClass().isArray() || Array.getLength(arr) == 0) return "null";
        Object o = Array.get(arr, 0);
        return o == null ? "null" : o.getClass().getSimpleName();
    }

    private static Object field(Object obj, String name) throws Exception {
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

    /** Fragment.getView()（反射取，模块不依赖 androidx）→ 隐藏卡片 */
    private static void hideCard(Object fragment, String from) {
        if (fragment == null) return;
        Object v = null;
        try {
            Method getView = fragment.getClass().getMethod("getView");
            v = getView.invoke(fragment);
        } catch (Throwable t) {
            flog("minetrim getView failed(" + from + "): " + t);
            return;
        }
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

    private static void flog(String msg) {
        try {
            if (sXposed != null) sXposed.log(Log.INFO, TAG, msg);
        } catch (Throwable ignored) {
        }
        try {
            Log.i(TAG, msg);
        } catch (Throwable ignored) {
        }
        try {
            FileOutputStream fos = new FileOutputStream("/sdcard/Download/KuGouLiteModule.log", true);
            fos.write((msg + "\n").getBytes("UTF-8"));
            fos.close();
        } catch (Throwable ignored) {
        }
    }
}
