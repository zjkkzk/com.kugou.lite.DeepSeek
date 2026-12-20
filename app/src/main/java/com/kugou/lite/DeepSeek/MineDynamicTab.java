package com.kugou.lite.DeepSeek;

import android.os.Bundle;
import android.util.Log;

import java.lang.reflect.Method;

import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModule;

/**
 * 酷狗概念版 5.3.4 我的页：第二个 tab「赚钱」入口 → 改为「动态」入口。
 *
 * 5.3.4 坐标：
 *  - com.kugou.android.app.home.mine.MineFragment
 *      E4(Bundle)  → 我的主 fragment（MineMainFragment，tag "mine_main_fragment"）
 *      t6(Bundle)  → 第二个 tab 的 fragment，5.3.4 写死 new KGFelxoWebFragment()（赚钱 H5）
 *      Xd()V       → 赚钱 tab 引导动画（保持短路）
 *  - com.kugou.android.app.home.mine.MineFragmentTabPagerDelegate
 *      k = {"mine_main_fragment", "dynamic_fragment"}（第二个 tag 本来就叫 dynamic_fragment）
 *      l(Z)I       → 第二 tab 图标资源：true/false 对应 selected/unselected
 *          0x7f0807d5 / 0x7f0807d6 = 赚钱（img_nav_title_earning_*_five）
 *          0x7f0807dd / 0x7f0807de = 动态（img_nav_title_state*_five）
 *      q(Bundle)   → 建两个 tab，g.h(l(true)...) 设第二 tab 图标；ViewPageAdapter.C 挂 tag
 *      滑块/适配器保持两项不动（不再收缩）
 *  - 第二个 tab 内容：com.kugou.android.app.home.discovery.ContributionDynamicFragment
 *      （5.3.21 在 getEarningAbOpen=false 时同样返回它；5.3.4 已删 getEarningAbOpen）
 *
 * 处理（无 androidx.fragment 依赖，全部反射，模块只 compileOnly libxposed）：
 *  1. hook MineFragment.t6(Bundle)：返回 ContributionDynamicFragment
 *     （Bundle 非空时先 getChildFragmentManager().findFragmentByTag("dynamic_fragment")）
 *  2. hook MineFragmentTabPagerDelegate.l(Z)I：返回动态图标资源 0x7f0807dd / 0x7f0807de
 *  3. hook MineFragment.Xd()V：短路（不弹赚钱 tab 引导动画）
 */
public final class MineDynamicTab {

    private static final String TAG = MainHook.TAG;
    private static final String MINE = "com.kugou.android.app.home.mine.MineFragment";
    private static final String DELEGATE =
            "com.kugou.android.app.home.mine.MineFragmentTabPagerDelegate";
    private static final String DYNAMIC_FRG =
            "com.kugou.android.app.home.discovery.ContributionDynamicFragment";

    private static final int ICON_STATE_SELECTED = 0x7f0807dd;
    private static final int ICON_STATE_UNSELECTED = 0x7f0807de;

    private static XposedModule sXposed;

    private MineDynamicTab() {
    }

    public static void install(XposedModule xposed, ClassLoader cl) {
        sXposed = xposed;
        int n = 0;

        // 1) MineFragment.t6(Bundle) → 第二个 tab 用 ContributionDynamicFragment（动态）
        try {
            Class<?> mine = Class.forName(MINE, false, cl);
            Method t6 = mine.getDeclaredMethod("t6", Bundle.class);
            xposed.hook(t6)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(chain -> {
                        try {
                            Object[] args = chain.getArgs().toArray(new Object[0]);
                            Bundle saved = (args.length > 0 && args[0] instanceof Bundle)
                                    ? (Bundle) args[0] : null;
                            Object self = chain.getThisObject();
                            Object fr = null;
                            if (saved != null && self != null) {
                                // getChildFragmentManager().findFragmentByTag("dynamic_fragment")
                                Method gcfm = self.getClass().getMethod("getChildFragmentManager");
                                Object fm = gcfm.invoke(self);
                                if (fm != null) {
                                    Method fft = fm.getClass().getMethod(
                                            "findFragmentByTag", String.class);
                                    fr = fft.invoke(fm, "dynamic_fragment");
                                }
                            }
                            if (fr == null) {
                                Class<?> dc = Class.forName(DYNAMIC_FRG, false, cl);
                                fr = dc.getDeclaredConstructor().newInstance();
                                Method setArgs = fr.getClass().getMethod(
                                        "setArguments", Bundle.class);
                                setArgs.invoke(fr, new Bundle());
                            }
                            log("mine tab2 -> ContributionDynamicFragment");
                            return fr;
                        } catch (Throwable t) {
                            log("t6 replace failed: " + t);
                            return chain.proceed();
                        }
                    });
            n++;
        } catch (Throwable t) {
            log("hook MineFragment.t6 failed: " + t);
        }

        // 2) MineFragmentTabPagerDelegate.l(Z)I → 动态图标
        try {
            Class<?> del = Class.forName(DELEGATE, false, cl);
            Method l = del.getDeclaredMethod("l", boolean.class);
            xposed.hook(l)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(chain -> {
                        Object[] args = chain.getArgs().toArray(new Object[0]);
                        boolean selected = args.length > 0 && Boolean.TRUE.equals(args[0]);
                        return selected ? ICON_STATE_SELECTED : ICON_STATE_UNSELECTED;
                    });
            n++;
        } catch (Throwable t) {
            log("hook MineFragmentTabPagerDelegate.l failed: " + t);
        }

        // 3) 赚钱 tab 引导动画短路
        try {
            Class<?> mine = Class.forName(MINE, false, cl);
            Method xd = mine.getDeclaredMethod("Xd");
            xposed.hook(xd)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(chain -> null);
            n++;
        } catch (Throwable t) {
            log("hook MineFragment.Xd failed: " + t);
        }

        log("minedynamictab install done: hooks=" + n);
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
