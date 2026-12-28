package com.kugou.lite.DeepSeek;

import android.util.Log;

import java.lang.reflect.Method;

import io.github.libxposed.api.XposedInterface;

import io.github.libxposed.api.XposedModule;

/**
 * 酷狗概念版 5.3.4 去首次启动引导页。
 *
 * MediaActivity.showGuideActivity(Z)V 是 GuideActivity 唯一拉起入口
 * （MediaActivity$r 也只在它里面被 new）。整个方法短路即永不进引导页。
 */
public final class GuideKill {

    private static final String TAG = MainHook.TAG;
    private static XposedModule sXposed;

    private GuideKill() {}

    public static void install(XposedModule xposed, ClassLoader cl) {
        sXposed = xposed;
        int n = 0;
        try {
            Class<?> cls = Class.forName(
                    DexKitPreload.cls("media", "com.kugou.android.app.MediaActivity"), false, cl);
            Method m = cls.getDeclaredMethod("showGuideActivity", boolean.class);
            xposed.hook(m)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(chain -> null);
            n++;
        } catch (Throwable t) {
            log("hook MediaActivity.showGuideActivity failed: " + t);
        }
        log("guidekill install done: hooks=" + n);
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
