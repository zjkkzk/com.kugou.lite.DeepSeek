package com.kugou.lite.DeepSeek;

import android.util.Log;

import java.lang.reflect.Method;

import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModule;

/**
 * 酷狗概念版 5.3.4 启动 / 响应加速。
 *
 * 1) SplashActivity.checkInterceptInitialize()Z —— 原逻辑放行（返回 false）且已同意协议时，
 *    直接调 gotoMediaActivity() 并返回 true（= 官方 key_open_app_without_splash 旁路效果）。
 *    BaseSplashActivity.onCreate 里 checkInterceptInitialize()==true → mInterceptedInit=true; return
 *    跳过整个闪屏初始化，冷启动直落 MediaActivity。
 * 2) q4.h(Runnable,long) —— 只对 SplashActivity$b 这个 500ms 延迟回收成 0。
 * 3) SplashLiteGetAdConfigProtocol.l() —— 启动期广告配置请求，直接短路。
 * 4) j0.f0()Z —— !v0("disableThreadPoolOpt")，恒 true 锁死线程池优化分支。
 */
public final class SpeedUp {

    private static final String TAG = MainHook.TAG;
    private static XposedModule sXposed;
    private static ClassLoader sCl;

    private SpeedUp() {}

    public static void install(XposedModule xposed, ClassLoader cl) {
        sXposed = xposed;
        sCl = cl;
        int n = 0;

        // 1) 启动页直落 MediaActivity
        try {
            Class<?> cls = Class.forName(
                    DexKitPreload.cls("splash", "com.kugou.android.app.splash.SplashActivity"), false, cl);
            Method m = cls.getDeclaredMethod("checkInterceptInitialize");
            xposed.hook(m)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(chain -> {
                        Object r = chain.proceed();
                        if (Boolean.TRUE.equals(r)) return r;   // 原方法自己的拦截分支，保持
                        if (!privacyAgreed()) return Boolean.FALSE; // 未同意协议 → 走原流程
                        Object self = chain.getThisObject();
                        try {
                            self.getClass().getMethod("gotoMediaActivity").invoke(self);
                            return Boolean.TRUE;
                        } catch (Throwable t) {
                            log("gotoMediaActivity failed: " + t);
                            return Boolean.FALSE;
                        }
                    });
            n++;
        } catch (Throwable t) {
            log("hook SplashActivity.checkInterceptInitialize failed: " + t);
        }

        // 2) 启动页 500ms 硬延迟 → 0（只动 SplashActivity$b）
        try {
            Class<?> q4 = Class.forName("com.kugou.common.utils.q4", false, cl);
            Method h = q4.getDeclaredMethod("h", Runnable.class, long.class);
            xposed.hook(h)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(chain -> {
                        Object[] args = chain.getArgs().toArray(new Object[0]);
                        if (args[0] != null && args[0].getClass().getName()
                                .equals("com.kugou.android.app.splash.SplashActivity$b")) {
                            args[1] = 0L;
                        }
                        return chain.proceed(args);
                    });
            n++;
        } catch (Throwable t) {
            log("hook q4.h failed: " + t);
        }

        // 3) 启动期广告配置请求短路
        try {
            Class<?> cls = Class.forName(
                    "com.kugou.android.splash.protocol.SplashLiteGetAdConfigProtocol", false, cl);
            Method l = cls.getDeclaredMethod("l");
            xposed.hook(l)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(chain -> null);
            n++;
        } catch (Throwable t) {
            log("hook SplashLiteGetAdConfigProtocol.l failed: " + t);
        }

        // 4) 线程池优化分支恒 true
        try {
            Class<?> j0 = Class.forName("com.kugou.common.config.j0", false, cl);
            Method f0 = j0.getDeclaredMethod("f0");
            xposed.hook(f0)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(chain -> Boolean.TRUE);
            n++;
        } catch (Throwable t) {
            log("hook j0.f0 failed: " + t);
        }

        log("speedup install done: hooks=" + n);
    }

    /** com.kugou.common.privacy.g.e()Z —— 用户已同意协议 */
    private static boolean privacyAgreed() {
        try {
            Class<?> g = Class.forName("com.kugou.common.privacy.g", false, sCl);
            Object r = g.getMethod("e").invoke(null);
            return Boolean.TRUE.equals(r);
        } catch (Throwable t) {
            log("privacy check failed (stay original): " + t);
            return false;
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
