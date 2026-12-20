package com.kugou.lite.DeepSeek;

import android.util.Log;
import android.view.View;
import android.view.ViewGroup;

import java.lang.reflect.Method;

import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModule;

/**
 * 酷狗概念版 5.3.4 我的页精简（v1.5.0）。
 *
 * 目标布局 res/z/af0.xml（资源名 aez，被 kg_mine_main_fragment=abu.xml include）：
 *
 * A. 「福利与活动 / 会员中心」卡片（v1.4.0 起）
 *    0x7f0a3378 userMainLayout_func_content（60dp 行）→ GONE
 *    0x7f0a3379 userMainLayout_func_content_wrapper（外壳，字段 K）：
 *      只把它的子 View（3 个 ViewStub）全部 GONE，**不动它自己的 LayoutParams**
 *      （v1.4.0~v1.4.3 曾把 3379 height=0 + 清 margin，导致 3377 卡片底边被拉上来
 *       把头像底部裁平 —— 老板指出误伤。v1.5.0 恢复官方：3379 保留原 margin，
 *       wrap_content + 子 View 全 GONE → 高度自然 0，卡片底仍够深，头像底部圆的。）
 *
 * B. 「1年卡 邀好友送VIP」浮层（v1.4.1 起）
 *    0x7f0a33cf user_invite_friend_new_ui_container（浮层容器，字段 H）→ GONE
 *    0x7f0a33d0 user_invite_friend_win_vip（「邀请好友送VIP」行文字，字段 v）→ GONE
 *    0x7f0a33d1 user_invite_friend_win_vip_new（浮层里「一年卡…」文字）→ GONE
 *
 * C. 头像区白色卡片底框（0x7f0a3377 userMainLayout_bg_wrapper / HomeCardConstraintLayout 字段 G）
 *    v1.5.0 曾恢复官方不处理；v1.5.1 起 → setVisibility(GONE)（只藏这层背景，
 *    不再动 o(I)/cardBackgroundEnabled；3379 的 margin 保留，头像底部不会再被裁）。
 *
 * hook：MineMainFragment.onViewCreated / onResume / onFragmentResume / Ne() 之后执行（幂等）。
 * Ne() 是 5.3.4 的头部样式/显隐更新函数（F=getMyNewStyle() 决定 G 显隐、o(2)、H 显隐等），
 * 所以 Ne() 之后必须再盖一次。
 */
public final class MineTrim {

    private static final String TAG = MainHook.TAG;
    private static final String MINE = "com.kugou.android.app.home.mine.MineMainFragment";

    /** res/z/af0.xml：福利与活动 / 会员中心 卡片外壳（字段 K） */
    private static final int ID_FUNC_CONTENT_WRAPPER = 0x7f0a3379;
    /** res/z/af0.xml：福利与活动（左）| 会员中心（右）那一行 60dp */
    private static final int ID_FUNC_CONTENT = 0x7f0a3378;
    /** res/z/af0.xml：头像昵称区白色卡片底框（HomeCardConstraintLayout，字段 G） */
    private static final int ID_BG_WRAPPER = 0x7f0a3377;
    /** 「1年卡 邀好友送VIP」浮层容器（字段 H） */
    private static final int ID_INVITE_CONTAINER = 0x7f0a33cf;
    /** 「邀请好友送VIP」行文字（字段 v） */
    private static final int ID_INVITE_TEXT = 0x7f0a33d0;
    /** 浮层里「一年卡 邀好友送VIP」文字 */
    private static final int ID_INVITE_TEXT_NEW = 0x7f0a33d1;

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
                            hideAll(chain.getThisObject(), "onViewCreated");
                        } catch (Throwable t) {
                            log("minetrim hide failed: " + t);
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
                                hideAll(chain.getThisObject(), name);
                            } catch (Throwable t) {
                                log("minetrim hide failed: " + t);
                            }
                            return r;
                        });
                n++;
            } catch (Throwable t) {
                log("minetrim hook " + name + " failed: " + t);
            }
        }

        // 3) Ne()：头部样式/显隐刷新（G 显隐 + o(2)、H 显隐、v/I 文字等）→ 之后覆盖
        try {
            Method ne = mine.getDeclaredMethod("Ne");
            xposed.hook(ne)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(chain -> {
                        Object r = chain.proceed();
                        try {
                            hideAll(chain.getThisObject(), "Ne");
                        } catch (Throwable t) {
                            log("minetrim hide failed(Ne): " + t);
                        }
                        return r;
                    });
            n++;
        } catch (Throwable t) {
            log("minetrim hook Ne failed: " + t);
        }

        log("minetrim install done: hooks=" + n);
    }

    /** Fragment.getView()（反射取，模块不依赖 androidx）→ 隐藏福利行 / 一年卡 */
    private static void hideAll(Object fragment, String from) {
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

        boolean changed = false;

        // A1) 福利与活动 | 会员中心 一行
        View content = root.findViewById(ID_FUNC_CONTENT);
        if (content != null && content.getVisibility() != View.GONE) {
            content.setVisibility(View.GONE);
            changed = true;
        }

        // A2) 外壳 3379：只 GONE 它的子 ViewStub，不动 3379 自身与 LayoutParams（v1.5.0 恢复官方）
        View wrapper = root.findViewById(ID_FUNC_CONTENT_WRAPPER);
        if (wrapper instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) wrapper;
            for (int i = 0; i < vg.getChildCount(); i++) {
                View child = vg.getChildAt(i);
                if (child != null && child.getVisibility() != View.GONE) {
                    child.setVisibility(View.GONE);
                    changed = true;
                }
            }
        }

        // A3) 头像昵称区白色卡片底框（HomeCardConstraintLayout 字段 G）→ GONE（v1.5.1：只藏背景层，不动其它）
        View bg = root.findViewById(ID_BG_WRAPPER);
        if (bg != null && bg.getVisibility() != View.GONE) {
            bg.setVisibility(View.GONE);
            changed = true;
        }

        // B) 1年卡 邀好友送VIP 浮层 + 文字
        int[] inviteIds = {ID_INVITE_CONTAINER, ID_INVITE_TEXT, ID_INVITE_TEXT_NEW};
        for (int id : inviteIds) {
            View iv = root.findViewById(id);
            if (iv != null && iv.getVisibility() != View.GONE) {
                iv.setVisibility(View.GONE);
                changed = true;
            }
        }

        if (changed && !sHiddenLogged) {
            sHiddenLogged = true;
            log("minetrim hidden(" + from + ") wrapper=" + ID_FUNC_CONTENT_WRAPPER);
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
