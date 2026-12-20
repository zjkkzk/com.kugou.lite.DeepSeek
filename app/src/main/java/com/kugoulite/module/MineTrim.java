package com.kugoulite.module;

import android.util.Log;
import android.view.View;

import java.lang.reflect.Array;
import java.lang.reflect.Method;

import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModule;

/**
 * 酷狗概念版 5.3.4 我的页精简（v1.3.5）。
 *
 * 目标：
 *   1) 我的页二级 tab「音乐 / AI作品 / 社区」→ 只留「音乐」
 *      MineMainFragment.T9()[String  = tab 标题（static t0 = {"音乐","AI作品","社区"}）
 *      MineMainFragment.B5()[AbsFrameworkFragment = tab 页面（wf(i) 里 0=NavigationFragment,
 *                                                          1=MineAIFragment, 2=MineCommunityFragment）
 *      两处 hook 后把返回数组裁到 1 项 → MineMainTabPagerDelegate.e(int) 建出来的
 *      SwipeDelegate$ViewPageAdapter / MineSpecialTabView 都只剩「音乐」。
 *   2) 我的页头部卡片「福利与活动 / 会员中心」→ 隐藏
 *      布局 res/z/af0.xml（被 res/z/abu.xml = kg_mine_main_fragment include）：
 *        @7f0a3379 userMainLayout_func_content_wrapper（整块卡片外壳）
 *        @7f0a3378 userMainLayout_func_content（60dp 那一行：左「福利与活动」/ 右「会员中心」）
 *      代码不设这两者 visibility（3379 只在 kf 里赋给字段 K、p0.s() 取引用、MineFreeGiftBarDelegate 挂礼物条），
 *      hook onViewCreated / onResume / onFragmentResume 之后直接 setVisibility(GONE)。
 */
public final class MineTrim {

    private static final String TAG = MainHook.TAG;
    private static final String MINE = "com.kugou.android.app.home.mine.MineMainFragment";

    /** res/z/af0.xml：福利与活动 / 会员中心 卡片外壳 */
    private static final int ID_FUNC_CONTENT_WRAPPER = 0x7f0a3379;
    /** res/z/af0.xml：福利与活动（左）| 会员中心（右）那一行 */
    private static final int ID_FUNC_CONTENT = 0x7f0a3378;

    private static XposedModule sXposed;
    private static volatile boolean sHiddenLogged = false;

    private MineTrim() {
    }

    public static void install(XposedModule xposed, ClassLoader cl) {
        sXposed = xposed;
        int n = 0;

        Class<?> mine;
        try {
            mine = Class.forName(MINE, false, cl);
        } catch (Throwable t) {
            log("MineTrim load class failed: " + t);
            return;
        }

        // 1) tab 标题数组裁到 1 项「音乐」
        try {
            Method t9 = mine.getDeclaredMethod("T9");
            xposed.hook(t9)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(chain -> trimArray(chain.proceed(), 1));
            n++;
        } catch (Throwable t) {
            log("hook T9 failed: " + t);
        }

        // 2) tab 页面数组裁到 1 项（NavigationFragment）
        try {
            Method b5 = mine.getDeclaredMethod("B5");
            xposed.hook(b5)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(chain -> trimArray(chain.proceed(), 1));
            n++;
        } catch (Throwable t) {
            log("hook B5 failed: " + t);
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
                            log("hide card failed: " + t);
                        }
                        return r;
                    });
            n++;
        } catch (Throwable t) {
            log("hook onViewCreated failed: " + t);
        }

        // 4) 兜底：onResume / onFragmentResume 再隐藏一次（防被重新显示）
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
                                log("hide card failed: " + t);
                            }
                            return r;
                        });
                n++;
            } catch (Throwable t) {
                log("hook " + name + " failed: " + t);
            }
        }

        log("minetrim install done: hooks=" + n);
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

    /** Fragment.getView()（反射取，模块不依赖 androidx）→ 隐藏卡片 */
    private static void hideCard(Object fragment, String from) {
        if (fragment == null) return;
        Object v = null;
        try {
            Method getView = fragment.getClass().getMethod("getView");
            v = getView.invoke(fragment);
        } catch (Throwable t) {
            log("getView failed(" + from + "): " + t);
            return;
        }
        if (!(v instanceof View)) return;
        View root = (View) v;
        View wrapper = root.findViewById(ID_FUNC_CONTENT_WRAPPER);
        if (wrapper != null && wrapper.getVisibility() != View.GONE) {
            wrapper.setVisibility(View.GONE);
            if (!sHiddenLogged) {
                sHiddenLogged = true;
                log("mine card hidden(" + from + ") wrapper=" + ID_FUNC_CONTENT_WRAPPER);
            }
        }
        View content = root.findViewById(ID_FUNC_CONTENT);
        if (content != null && content.getVisibility() != View.GONE) {
            content.setVisibility(View.GONE);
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
