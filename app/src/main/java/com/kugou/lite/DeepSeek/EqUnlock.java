package com.kugou.lite.DeepSeek;

import android.content.Context;
import android.util.Log;

import java.lang.reflect.Method;

import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModule;

/**
 * 酷狗概念版 5.3.4 蝰蛇音效「3D丽音Plus」解锁（v1.9.0 起，v1.9.1 补全）。
 *
 * 3D丽音Plus = 官方音效 id "A18"（f0() == "A18"），h0() == -16（EQFunctionUtil.s(-16) 生成）。
 *
 * 点击「使用」→ ViperOfficialHorizonAdapter$b → ViperMainFragment$c.b(View,int)
 *   → com.kugou.android.app.eq.fragment.viper.d.s(String, ViperCurrAttribute)
 *   ├ state==2 → q0()==1（VIP 音效）→ h0==-16 → 走 b0(-16, !TextUtils.isEmpty(from), c)
 *   │   b0(JZI)Z：h0==-16 时要求 n90.f.q().u()==true（杜比特权）或
 *   │     com.kugou.android.app.eq.utils.a.a(2)==10（有特权），
 *   │     否则弹 FeeEqDialog 并 return false（选不上）
 *   └ 之后 com.kugou.android.app.eq.i.a()==false 会 toast「当前版本不支持该音效」并 return
 *     （3D丽音Plus 设备支持：策略 + AB 开关 Support3DPlus）
 *
 * v1.9.1 补全（解锁成功后仍会弹「开会员享官方和歌手专属音效」H5）：
 *   - 该 H5 = 丽音「试听结束」弹窗：liyintrial.d.c() → d.e()（sourceId）→
 *     FeeFrontInterceptDialogUtils.h(ctx, "https://activity.kugou.com/prepay/v-bb9de25f/privilege.html?action=effect", id, 1)
 *   - d.e() 里 com.kugou.android.app.eq.utils.a.d()==true（即 utils.a.a(2)==10）→ return 0 → 不弹
 *   ⇒ hook eq.utils.a.a(int) / b(int) → 恒 10（音效特权全开）
 *   ⇒ 另堵 FeeFrontInterceptDialogUtils.h()：URL 含 privilege.html 直接不弹
 */
public final class EqUnlock {

    private static final String TAG = MainHook.TAG;
    private static final String CLS_PRESENTER = "com.kugou.android.app.eq.fragment.viper.d";
    private static final String CLS_EQ_I = "com.kugou.android.app.eq.i";
    private static final String CLS_EQ_UTILS_A = "com.kugou.android.app.eq.utils.a";
    private static final String CLS_FEE_INTERCEPT =
            "com.kugou.framework.musicfees.feefront.FeeFrontInterceptDialogUtils";
    /** v1.18.2：3D丽音Plus 在「官方音效」列表里出不出现，由这个 AB 开关决定 */
    private static final String CLS_SIMPLE_CFG_COMPANION =
            "com.kugou.android.tmeab.SimpleConfigHandler$Companion";
    /** 3D丽音Plus 的音效 id（"A18"，d.C() 里映射到 -0x10） */
    private static final long EFFECT_ID_3D_LIYIN_PLUS = -16L;

    private static XposedModule sXposed;

    private EqUnlock() {
    }

    public static void install(XposedModule xposed, ClassLoader cl) {
        sXposed = xposed;
        int n = 0;

        // 1) d.b0(long h0, boolean fromOfficial, int c) → VIP 特权闸门（只放 h0==-16）
        try {
            Class<?> d = Class.forName(CLS_PRESENTER, false, cl);
            Method b0 = d.getDeclaredMethod("b0", long.class, boolean.class, int.class);
            xposed.hook(b0)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(chain -> {
                        Object[] args = chain.getArgs().toArray(new Object[0]);
                        Object r = chain.proceed();
                        if (Boolean.FALSE.equals(r) && args.length >= 1
                                && args[0] instanceof Long
                                && ((Long) args[0]).longValue() == EFFECT_ID_3D_LIYIN_PLUS) {
                            log("equnlock gate open: 3D丽音Plus h0=-16");
                            return Boolean.TRUE;
                        }
                        return r;
                    });
            n++;
        } catch (Throwable t) {
            log("hook d.b0 failed: " + t);
        }

        // 2) com.kugou.android.app.eq.i.a()Z → 3D丽音Plus 设备支持判断，恒 true
        try {
            Class<?> eqi = Class.forName(CLS_EQ_I, false, cl);
            Method a = eqi.getDeclaredMethod("a");
            xposed.hook(a)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(chain -> Boolean.TRUE);
            n++;
        } catch (Throwable t) {
            log("hook eq.i.a failed: " + t);
        }

        // 3) com.kugou.android.app.eq.utils.a.a(int) → 恒 10（有特权）
        try {
            Class<?> ua = Class.forName(CLS_EQ_UTILS_A, false, cl);
            Method a = ua.getDeclaredMethod("a", int.class);
            xposed.hook(a)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(chain -> 10);
            n++;
        } catch (Throwable t) {
            log("hook eq.utils.a.a failed: " + t);
        }

        // 4) com.kugou.android.app.eq.utils.a.b(int) → 恒 10（有特权）
        try {
            Class<?> ua = Class.forName(CLS_EQ_UTILS_A, false, cl);
            Method b = ua.getDeclaredMethod("b", int.class);
            xposed.hook(b)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(chain -> 10);
            n++;
        } catch (Throwable t) {
            log("hook eq.utils.a.b failed: " + t);
        }

        // 5) FeeFrontInterceptDialogUtils.h(Context, String, int, int)
        //    丽音试听结束 H5：URL 含 privilege.html → 不弹
        try {
            Class<?> fi = Class.forName(CLS_FEE_INTERCEPT, false, cl);
            Method h = fi.getDeclaredMethod("h", Context.class, String.class, int.class, int.class);
            xposed.hook(h)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(chain -> {
                        Object[] args = chain.getArgs().toArray(new Object[0]);
                        String url = (args.length >= 2 && args[1] instanceof String)
                                ? (String) args[1] : null;
                        if (url != null && url.contains("privilege.html")) {
                            log("equnlock skip liyin trial h5: " + url);
                            return null;
                        }
                        return chain.proceed();
                    });
            n++;
        } catch (Throwable t) {
            log("hook FeeFrontInterceptDialogUtils.h failed: " + t);
        }

        // 6) com.kugou.android.tmeab.SimpleConfigHandler$Companion.isShow3DLiyinPlus()Z → 恒 true
        //    官方音效列表 EQFunctionUtil.B() 里过滤 h0==-16（A18 3D丽音Plus）的三道闸之一：
        //      isShow3DLiyinPlus()（AB 开关 TME3Dliyinplusshiyong 的 is_show_first，默认 0）
        //      && eq.i.a()（已 hook 恒 true）
        //    is_show_first==0 的设备（另一台手机换个账号/换机型）列表里直接没有 3D丽音Plus 这一项
        try {
            Class<?> companion = Class.forName(CLS_SIMPLE_CFG_COMPANION, false, cl);
            Method isShow = companion.getDeclaredMethod("isShow3DLiyinPlus");
            xposed.hook(isShow)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(chain -> Boolean.TRUE);
            n++;
        } catch (Throwable t) {
            log("hook SimpleConfigHandler.isShow3DLiyinPlus failed: " + t);
        }

        log("equnlock install done: hooks=" + n);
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
