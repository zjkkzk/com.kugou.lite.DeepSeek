package com.kugou.lite.DeepSeek;

import android.util.Log;

import java.lang.reflect.Method;

import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModule;

/**
 * 酷狗概念版 5.3.4 蝰蛇音效「3D丽音Plus」解锁（v1.9.0）。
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
 * 处理（只放 3D丽音Plus 一条，其它 VIP 音效不动）：
 *  1) hook d.b0(JZI)Z：返回值 false 且 h0==-16 → 强制 true（过 VIP 闸门）
 *  2) hook com.kugou.android.app.eq.i.a()Z → 恒 true（过设备支持闸门）
 */
public final class EqUnlock {

    private static final String TAG = MainHook.TAG;
    private static final String CLS_PRESENTER = "com.kugou.android.app.eq.fragment.viper.d";
    private static final String CLS_EQ_I = "com.kugou.android.app.eq.i";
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
