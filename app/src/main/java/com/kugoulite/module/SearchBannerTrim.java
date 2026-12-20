package com.kugoulite.module;

import android.util.Log;
import android.view.View;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModule;

/**
 * 酷狗概念版 5.3.4 搜索页（激活页）去主 Banner（R.id.acr / channel_search_banner_cover 986x179 大图轮播）。
 *
 * 5.3.4 坐标：
 *  - com.kugou.android.netmusic.search.rec.controller.SearchBannerController
 *      构造 (DelegateFragment, View, controller/a)：
 *          search_main_banner_layout  0x7f0a28d1 → d（SkinRectFrameLayout，整块容器，布局初始 gone）
 *          search_main_banner_view_pager 0x7f0a28d2 → e（SlowSmoothViewPager，item 是 ImageView R.id.acr）
 *          search_main_banner_close   0x7f0a28cf → f
 *          search_main_banner_indicator 0x7f0a28d0 → g（IndicatorView，与 d 同级，在 d 外面）
 *      j()V   唯一显示入口：d.setVisibility(VISIBLE) + g 指示器 + setCurrentItem
 *      T()V   腾讯 GDT 原生广告请求（ad pos 9131218719204900，构造时必调）
 *      w(I)V  关闭按钮显隐
 *  - item 视图：SearchBannerAdapter.instantiateItem 用 ImageView setId(channel_search_banner_cover)
 *      = R.id.acr = 0x7f0a05dd，或 GDT 的 SearchGDTAdsView。
 *
 * 处理：
 *  1) j() 入口短路 → 容器 d / 指示器 g 永不显示（布局初始即 gone）
 *  2) T() 入口短路 → 不再发 GDT 广告请求
 *  3) 两个 hook 里顺手把 d/e/f/g 反射压 GONE 兜底
 */
public final class SearchBannerTrim {

    private static final String TAG = MainHook.TAG;
    private static final String CTRL =
            "com.kugou.android.netmusic.search.rec.controller.SearchBannerController";

    private static XposedModule sXposed;

    private SearchBannerTrim() {
    }

    public static void install(XposedModule xposed, ClassLoader cl) {
        sXposed = xposed;
        int n = 0;

        Class<?> ctrl = null;
        try {
            ctrl = Class.forName(CTRL, false, cl);
        } catch (Throwable t) {
            log("load SearchBannerController failed: " + t);
        }

        // 1) j()V 显示入口短路
        if (ctrl != null) {
            try {
                Method j = ctrl.getDeclaredMethod("j");
                xposed.hook(j)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept(chain -> {
                            hideAll(chain.getThisObject());
                            log("search banner show blocked (j)");
                            return null;
                        });
                n++;
            } catch (Throwable t) {
                log("hook SearchBannerController.j failed: " + t);
            }

            // 2) T()V GDT 广告请求入口短路（构造时必调，顺手压一次隐藏）
            try {
                Method t = ctrl.getDeclaredMethod("T");
                xposed.hook(t)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept(chain -> {
                            hideAll(chain.getThisObject());
                            log("search banner ad request blocked (T)");
                            return null;
                        });
                n++;
            } catch (Throwable t) {
                log("hook SearchBannerController.T failed: " + t);
            }
        }

        log("searchbannertrim install done: hooks=" + n);
    }

    /** 反射把 d(容器) / e(ViewPager) / f(关闭钮) / g(指示器) 压 GONE；字段名不符则扫全部 View 字段兜底 */
    private static void hideAll(Object self) {
        if (self == null) return;
        Class<?> c = self.getClass();
        boolean hit = false;
        for (String name : new String[]{"d", "e", "f", "g"}) {
            if (hideField(c, self, name)) hit = true;
        }
        if (!hit) {
            for (Field f : c.getDeclaredFields()) {
                if (View.class.isAssignableFrom(f.getType())) {
                    try {
                        f.setAccessible(true);
                        Object v = f.get(self);
                        if (v instanceof View) {
                            View view = (View) v;
                            if (view.getVisibility() != View.GONE) view.setVisibility(View.GONE);
                        }
                    } catch (Throwable ignored) {
                    }
                }
            }
        }
    }

    private static boolean hideField(Class<?> c, Object self, String name) {
        try {
            Field f = c.getDeclaredField(name);
            f.setAccessible(true);
            Object v = f.get(self);
            if (v instanceof View) {
                View view = (View) v;
                if (view.getVisibility() != View.GONE) view.setVisibility(View.GONE);
                return true;
            }
        } catch (Throwable ignored) {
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
