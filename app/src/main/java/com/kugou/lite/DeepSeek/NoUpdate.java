package com.kugou.lite.DeepSeek;

import android.util.Log;

import java.lang.reflect.Method;

import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModule;

/**
 * 酷狗概念版 5.3.4 彻底禁更新（v1.9.2）。
 *
 * 5.3.4 的 update 包结构与 5.3.21 一致（com.kugou.android.update.*）：
 *   a  — 自动检查（MediaActivity 广播）: checkUpdate()V + 弹窗 c(f)V（private）
 *   c  — 手动检查（设置/关于/消息）: checkUpdate()V + a(f)V 弹窗 + d(f)V tryShowUpdateDialog
 *   d  — c 的子类（override a/d/c）: a(f)V / c()V / d(f)V
 *   b  — KGUpdateManager: b(Activity,int)V 页面自动弹窗入口（onFragmentResume / onIdleAsync）、
 *        d()Z 弹窗频率判断（恒 false）、g(Activity,f,int)V 显示更新框、
 *        a(Context)V 更新检查上报、e(String,int)V
 *   AboutFragment.checkUpdate()V — 「关于」页的「检查更新」（res/z/a2.xml，文案 0x7f100a3f）
 *
 * 处理：以上全部空实现 / 恒 false。不动 update.b.c()（单例获取，空会 NPE）。
 */
public final class NoUpdate {

    private static final String TAG = MainHook.TAG;
    private static final String PKG = "com.kugou.android.update.";
    private static final String CLS_F = PKG + "f";

    private static XposedModule sXposed;

    private NoUpdate() {
    }

    public static void install(XposedModule xposed, ClassLoader cl) {
        sXposed = xposed;
        int n = 0;

        // 1) 自动检查 / 自动弹窗
        n += noop(xposed, cl, PKG + "a", "checkUpdate");
        n += noop(xposed, cl, PKG + "a", "c", CLS_F);

        // 2) 手动检查 / 手动弹窗
        n += noop(xposed, cl, PKG + "c", "checkUpdate");
        n += noop(xposed, cl, PKG + "c", "a", CLS_F);
        n += noop(xposed, cl, PKG + "c", "d", CLS_F);

        // 3) update.d（c 的子类）override 的三个
        n += noop(xposed, cl, PKG + "d", "a", CLS_F);
        n += noop(xposed, cl, PKG + "d", "c");
        n += noop(xposed, cl, PKG + "d", "d", CLS_F);

        // 4) KGUpdateManager（页面自动弹窗入口等）
        n += noop(xposed, cl, PKG + "b", "b", "android.app.Activity", "int");
        n += boolFalse(xposed, cl, PKG + "b", "d");
        n += noop(xposed, cl, PKG + "b", "g", "android.app.Activity", CLS_F, "int");
        n += noop(xposed, cl, PKG + "b", "a", "android.content.Context");
        n += noop(xposed, cl, PKG + "b", "e", "java.lang.String", "int");

        // 5) 「关于」页「检查更新」
        n += noop(xposed, cl, "com.kugou.android.app.about.AboutFragment", "checkUpdate");

        log("noupdate install done: hooks=" + n);
    }

    /** void 方法 → 直接不执行 */
    private static int noop(XposedModule xposed, ClassLoader cl, String cls, String method,
                            String... params) {
        try {
            Method m = findMethod(cl, cls, method, params);
            xposed.hook(m)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(chain -> null);
            log("noupdate hook " + cls + "." + method + " ok");
            return 1;
        } catch (Throwable t) {
            log("noupdate hook " + cls + "." + method + " failed: " + t);
            return 0;
        }
    }

    /** boolean 方法 → 恒 false */
    private static int boolFalse(XposedModule xposed, ClassLoader cl, String cls, String method) {
        try {
            Method m = findMethod(cl, cls, method);
            xposed.hook(m)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(chain -> Boolean.FALSE);
            log("noupdate hook " + cls + "." + method + " = false ok");
            return 1;
        } catch (Throwable t) {
            log("noupdate hook " + cls + "." + method + " failed: " + t);
            return 0;
        }
    }

    private static Method findMethod(ClassLoader cl, String cls, String method, String... params)
            throws Exception {
        Class<?> c = Class.forName(cls, false, cl);
        Class<?>[] pt = new Class<?>[params.length];
        for (int i = 0; i < params.length; i++) {
            pt[i] = Class.forName(params[i], false, cl);
        }
        return c.getDeclaredMethod(method, pt);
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
