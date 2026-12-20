package com.kugoulite.module;

import android.util.Log;
import android.view.View;
import android.view.ViewGroup;

import java.lang.reflect.Method;

import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModule;

/**
 * 酷狗概念版 5.3.4 我的页精简（v1.4.1）。
 *
 * 目标布局 res/z/af0.xml（资源名 aez，被 kg_mine_main_fragment=abu.xml include）：
 *
 * A. 「福利与活动 / 会员中心」卡片（v1.4.0）
 *    0x7f0a3378 userMainLayout_func_content（60dp 行）→ GONE
 *    0x7f0a3379 userMainLayout_func_content_wrapper（外壳，MineMainFragment 字段 K）：
 *      子 View（含 3 个 ViewStub）全部 GONE + height=0 + 清 margin，不置 GONE
 *
 * B. 「1年卡 邀好友送VIP」浮层（v1.4.1）
 *    0x7f0a33cf user_invite_friend_new_ui_container（浮层容器，字段 H）→ GONE
 *    0x7f0a33d0 user_invite_friend_win_vip（「邀请好友送VIP」行文字，字段 v）→ GONE
 *    0x7f0a33d1 user_invite_friend_win_vip_new（浮层里「一年卡…」文字）→ GONE
 *
 * C. 头像昵称区的白色卡片底框（v1.4.2，改回圆角卡）
 *    0x7f0a3377 userMainLayout_bg_wrapper（HomeCardConstraintLayout，字段 G）
 *      v1.4.1 直接 GONE 把整个圆角卡底弄没了（老板：不是圆的吗）。
 *      v1.4.2 恢复显示，只把 Ne() 里的 o(2)（img_homepage_cardbig_five_new_white，
 *      带右上内凹豁口的大卡）改参数为 o(0)（skin_mypage_cardbg_five，普通圆角卡）——
 *      同 5.3.1 第十四步 C 的修法。拦截点：HomeCardConstraintLayout.o(I)，
 *      仅对 sBgRef 这个对象、且传入 2 → proceed(new Object[]{0})。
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
    /** 头像昵称区的白色卡片底框（HomeCardConstraintLayout，字段 G） */
    private static final int ID_BG_WRAPPER = 0x7f0a3377;
    /** 「1年卡 邀好友送VIP」浮层容器（字段 H） */
    private static final int ID_INVITE_CONTAINER = 0x7f0a33cf;
    /** 「邀请好友送VIP」行文字（字段 v） */
    private static final int ID_INVITE_TEXT = 0x7f0a33d0;
    /** 浮层里「一年卡 邀好友送VIP」文字 */
    private static final int ID_INVITE_TEXT_NEW = 0x7f0a33d1;

    private static XposedModule sXposed;
    private static volatile boolean sHiddenLogged = false;
    /** 我的页头像卡片底框对象（供 o(I) hook 只对这一个对象改 2→0） */
    private static volatile View sBgRef;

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

        // 4) HomeCardConstraintLayout.o(I)：Ne() 会设 o(2)（带豁口白卡）→ 对 sBgRef 改成 0（普通圆角卡）
        try {
            Class<?> hc = Class.forName(
                    "com.kugou.android.app.home.mine.widget.HomeCardConstraintLayout", false, cl);
            Method o = hc.getDeclaredMethod("o", int.class);
            xposed.hook(o)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(chain -> {
                        Object self = chain.getThisObject();
                        Object arg0 = chain.getArg(0);
                        int val = arg0 instanceof Integer ? (Integer) arg0 : -1;
                        if (val == 2 && sBgRef != null && self == sBgRef) {
                            return chain.proceed(new Object[]{0});
                        }
                        return chain.proceed();
                    });
            n++;
        } catch (Throwable t) {
            log("minetrim hook HomeCard.o failed: " + t);
        }

        log("minetrim install done: hooks=" + n);
    }

    /** Fragment.getView()（反射取，模块不依赖 androidx）→ 隐藏卡片 / 浮层 / 卡底 */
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

        // A2) 外壳（不置 GONE）：子 View 全 GONE + height 0 + 清 margin
        View wrapper = root.findViewById(ID_FUNC_CONTENT_WRAPPER);
        if (wrapper != null) {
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
        }

        // B1) 头像昵称区白色卡片底框（HomeCardConstraintLayout，字段 G）→ 整块 GONE（老板定案A：不要白卡）
        View bg = root.findViewById(ID_BG_WRAPPER);
        if (bg != null) {
            sBgRef = bg;
            if (bg.getVisibility() != View.GONE) {
                bg.setVisibility(View.GONE);
                changed = true;
            }
            try {
                Method m = bg.getClass().getMethod("setCardBackgroundEnabled", boolean.class);
                m.invoke(bg, false);
            } catch (Throwable t) {
                // ignore
            }
        }

        // B2) 1年卡 邀好友送VIP 浮层 + 文字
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
            log("minetrim hidden(" + from + ") wrapper=" + ID_FUNC_CONTENT_WRAPPER + " bg=" + ID_BG_WRAPPER);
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
