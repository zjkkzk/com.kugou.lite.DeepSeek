package com.kugoulite.module;

import android.util.Log;
import android.view.View;
import android.view.ViewGroup;

import java.lang.reflect.Method;

import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModule;

/**
 * 酷狗概念版 5.3.4 我的页 · 去「福利与活动 / 会员中心」卡片（v1.4.0）。
 *
 * 目标布局 res/z/af0.xml（我的页头部）：
 *   0x7f0a3379 HomeCardConstraintLayout  卡片外壳（MineMainFragment 字段 K；wrap_content）
 *   0x7f0a3378 ConstraintLayout 60dp     「福利与活动」（左）/「会员中心」（右）那一行
 *   3379 里另有 3 个 ViewStub：0x7f0a0d92 / 0x7f0a2035(visible,30dp,aya.xml) / 0x7f0a2038
 *
 * 做法（不把 3379 本体置 GONE，避免影响持它的字段 K 的代码）：
 *   1) 3378 setVisibility(GONE)
 *   2) 3379 的每个直接子 View（含 ViewStub）全部 setVisibility(GONE) → 3379 wrap_content 自然塌到 0
 *   3) 3379 的 LayoutParams height 置 0，并清掉上下 margin（10dp / 14.5dp）
 * hook MineMainFragment 的 onViewCreated / onResume / onFragmentResume 之后执行（幂等）。
 */
public final class MineTrim {

    private static final String TAG = MainHook.TAG;
    private static final String MINE = "com.kugou.android.app.home.mine.MineMainFragment";

    /** res/z/af0.xml：福利与活动 / 会员中心 卡片外壳 */
    private static final int ID_FUNC_CONTENT_WRAPPER = 0x7f0a3379;
    /** res/z/af0.xml：福利与活动（左）| 会员中心（右）那一行 60dp */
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
            log("minetrim load class failed: " + t);
            return;
        }

        // 1) onViewCreated
        try {
            Method ovc = mine.getDeclaredMethod("onViewCreated", View.class, android.os.Bundle.class);
            xposed.hook(ovc)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(chain -> {
                        Object r = chain.proceed();
                        try {
                            hideCard(chain.getThisObject(), "onViewCreated");
                        } catch (Throwable t) {
                            log("minetrim hide card failed: " + t);
                        }
                        return r;
                    });
            n++;
        } catch (Throwable t) {
            log("minetrim hook onViewCreated failed: " + t);
        }

        // 2) 兜底：onResume / onFragmentResume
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
                                log("minetrim hide card failed: " + t);
                            }
                            return r;
                        });
                n++;
            } catch (Throwable t) {
                log("minetrim hook " + name + " failed: " + t);
            }
        }

        log("minetrim install done: hooks=" + n);
    }

    /** Fragment.getView()（反射取，模块不依赖 androidx）→ 隐藏卡片 */
    private static void hideCard(Object fragment, String from) {
        if (fragment == null) return;
        Object v;
        try {
            Method getView = fragment.getClass().getMethod("getView");
            v = getView.invoke(fragment);
        } catch (Throwable t) {
            log("minetrim getView failed(" + from + "): " + t);
            return;
        }
        if (!(v instanceof View)) return;
        View root = (View) v;

        View content = root.findViewById(ID_FUNC_CONTENT);
        if (content != null && content.getVisibility() != View.GONE) {
            content.setVisibility(View.GONE);
        }

        View wrapper = root.findViewById(ID_FUNC_CONTENT_WRAPPER);
        if (wrapper != null) {
            // 子 View（含 3 个 ViewStub）全部 GONE → wrapper（wrap_content）塌到 0
            if (wrapper instanceof ViewGroup) {
                ViewGroup vg = (ViewGroup) wrapper;
                for (int i = 0; i < vg.getChildCount(); i++) {
                    View child = vg.getChildAt(i);
                    if (child != null && child.getVisibility() != View.GONE) {
                        child.setVisibility(View.GONE);
                    }
                }
            }
            // 高度 0 + 清 margin
            try {
                ViewGroup.LayoutParams lp = wrapper.getLayoutParams();
                if (lp != null) {
                    boolean dirty = false;
                    if (lp.height != 0) {
                        lp.height = 0;
                        dirty = true;
                    }
                    if (lp instanceof ViewGroup.MarginLayoutParams) {
                        ViewGroup.MarginLayoutParams mlp = (ViewGroup.MarginLayoutParams) lp;
                        if (mlp.topMargin != 0 || mlp.bottomMargin != 0) {
                            mlp.topMargin = 0;
                            mlp.bottomMargin = 0;
                            dirty = true;
                        }
                    }
                    if (dirty) wrapper.setLayoutParams(lp);
                }
            } catch (Throwable t) {
                log("minetrim lp fix failed: " + t);
            }
            if (!sHiddenLogged) {
                sHiddenLogged = true;
                log("minetrim card hidden(" + from + ") wrapper=" + ID_FUNC_CONTENT_WRAPPER);
            }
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
