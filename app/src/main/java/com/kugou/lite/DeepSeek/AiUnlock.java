package com.kugou.lite.DeepSeek;

import android.util.Log;

import java.lang.reflect.Method;

import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModule;

/**
 * 酷狗概念版 5.3.4 AI 歌曲下载解除（沿用 5.3.21 实机通过的四处补丁）。
 *
 * 判断中心 Lua0.b：
 *   j(ISong)Z        = 是不是 AI 歌曲总开关（= i() || f()）
 *   a(I, ISong)Z     = AI 歌曲的右键菜单黑名单（返回 false = 禁止该项）
 * queue/action/a：
 *   c(I, KGMusicWrapper)Boolean = 菜单项黑名单（返回 FALSE = 禁止）
 *   d(I, KGMusicWrapper)Boolean = 另一组菜单项黑名单（返回 FALSE = 禁止）
 *
 * 5.3.21 的坑：这些方法体第一段是 SwordSwitches + SwordProxy.proxyNArg 代理，
 * 本地 smali 改了无效；Xposed 在方法入口拦截，直接 return 绕壳。
 */
public final class AiUnlock {

    private static final String TAG = MainHook.TAG;

    private static XposedModule sXposed;
    private static ClassLoader sCl;

    private AiUnlock() {}

    public static void install(XposedModule xposed, ClassLoader cl) {
        sXposed = xposed;
        sCl = cl;
        int n = 0;

        Class<?> iSong;
        Class<?> wrapper;
        try {
            iSong = Class.forName("com.kugou.android.common.entity.ISong", false, cl);
        } catch (Throwable t) {
            log("ISong class missing: " + t);
            return;
        }
        try {
            wrapper = Class.forName("com.kugou.framework.service.entity.KGMusicWrapper", false, cl);
        } catch (Throwable t) {
            log("KGMusicWrapper class missing: " + t);
            return;
        }

        // 1) Lua0.b.j(ISong)Z → 恒 false（不是 AI 歌曲）
        if (hook(xposed, "Lua0.b", "j", new Class[]{iSong}, Boolean.FALSE)) n++;
        // 2) Lua0.b.a(I, ISong)Z → 恒 true（菜单项全部放行）
        if (hook(xposed, "Lua0.b", "a", new Class[]{int.class, iSong}, Boolean.TRUE)) n++;
        // 3) queue.action.a.c(I, KGMusicWrapper)Boolean → Boolean.TRUE
        if (hook(xposed, "com.kugou.android.app.player.domain.queue.action.a", "c",
                new Class[]{int.class, wrapper}, Boolean.TRUE)) n++;
        // 4) queue.action.a.d(I, KGMusicWrapper)Boolean → Boolean.TRUE
        if (hook(xposed, "com.kugou.android.app.player.domain.queue.action.a", "d",
                new Class[]{int.class, wrapper}, Boolean.TRUE)) n++;

        log("aiunlock install done: hooks=" + n);
    }

    private static boolean hook(XposedModule xposed, String clsName, String method,
                                Class<?>[] sig, Object ret) {
        try {
            Class<?> cls = Class.forName(clsName, false, sCl);
            Method m = cls.getDeclaredMethod(method, sig);
            xposed.hook(m)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(chain -> ret);
            return true;
        } catch (Throwable t) {
            log("hook " + clsName + "." + method + " failed: " + t);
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
