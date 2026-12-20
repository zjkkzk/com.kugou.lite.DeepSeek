package com.kugou.lite.DeepSeek;

import android.util.Log;

import java.lang.reflect.Method;

import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModule;

/**
 * 酷狗概念版 5.3.4 去「免」字入口（v1.4.0，v1.3.5 原样恢复）。
 *
 * 5.3.4 的「免」入口（首页顶部 + 我的页顶部 + 我的页免费模式进度条）全部由
 * ListenFreeEntry 的 canShowEntry 系列开关控制：
 *   ListenFreeEntry.q()Z                                 static @JvmStatic 桥 → Companion.canShowEntry()
 *   ListenFreeEntry$Companion.canShowEntry()Z
 *   ListenFreeEntry$Companion.canShowEntry(Z)Z
 *   ListenFreeEntryV5HomePage$Companion.canShowEntry()Z   （首页 V5 卡片版，E()/r()/b(FF) 都先问它）
 *
 * 四个全部恒 false → 「免」图标不显示；我的页免模板进度条（mine.p0.g() / mine.b.b() 依赖 q()）也不显示。
 * 方法体头有 SwordSwitches 壳，Xposed 入口拦截直接返回 false，绕开壳。
 */
public final class NoFreeEntry {

    private static final String TAG = MainHook.TAG;
    private static final String ENTRY = "com.kugou.android.app.home.discovery.ListenFreeEntry";
    private static final String COMPANION = ENTRY + "$Companion";
    private static final String V5_COMPANION =
            "com.kugou.android.app.home.discovery.ListenFreeEntryV5HomePage$Companion";

    private static XposedModule sXposed;

    private NoFreeEntry() {
    }

    public static void install(XposedModule xposed, ClassLoader cl) {
        sXposed = xposed;
        int n = 0;

        // 1) ListenFreeEntry.q()Z（static 桥）
        try {
            Class<?> entry = Class.forName(ENTRY, false, cl);
            Method q = entry.getDeclaredMethod("q");
            xposed.hook(q)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(chain -> Boolean.FALSE);
            n++;
        } catch (Throwable t) {
            log("hook ListenFreeEntry.q failed: " + t);
        }

        // 2) ListenFreeEntry$Companion.canShowEntry()
        try {
            Class<?> comp = Class.forName(COMPANION, false, cl);
            Method noArg = comp.getDeclaredMethod("canShowEntry");
            xposed.hook(noArg)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(chain -> Boolean.FALSE);
            n++;
        } catch (Throwable t) {
            log("hook Companion.canShowEntry() failed: " + t);
        }

        // 2b) ListenFreeEntry$Companion.canShowEntry(boolean)
        try {
            Class<?> comp = Class.forName(COMPANION, false, cl);
            Method arg = comp.getDeclaredMethod("canShowEntry", boolean.class);
            xposed.hook(arg)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(chain -> Boolean.FALSE);
            n++;
        } catch (Throwable t) {
            log("hook Companion.canShowEntry(Z) failed: " + t);
        }

        // 3) ListenFreeEntryV5HomePage$Companion.canShowEntry()（首页 V5）
        try {
            Class<?> v5 = Class.forName(V5_COMPANION, false, cl);
            Method m = v5.getDeclaredMethod("canShowEntry");
            xposed.hook(m)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(chain -> Boolean.FALSE);
            n++;
        } catch (Throwable t) {
            log("hook V5Companion.canShowEntry failed: " + t);
        }

        log("nofreeentry install done: hooks=" + n);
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
