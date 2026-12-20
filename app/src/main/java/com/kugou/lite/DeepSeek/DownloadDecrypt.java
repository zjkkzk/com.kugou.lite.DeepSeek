package com.kugou.lite.DeepSeek;

import android.util.Log;

import java.lang.reflect.Method;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModule;

/**
 * 酷狗概念版 5.3.4 下载解密（模块版，沿用 5.3.21 实机通过的两点）。
 *
 * ① DownloadOption.h(String, int, boolean) —— 全 APK 唯一给 cryptType 字段赋值的入口，
 *    把第 2 个参数（@TargetCryptType，0=KEEP 1=DECRYPT 2=ENCRYPT）强制改成 1，
 *    native Engine 拿到的就是 DECRYPT，下载文件头由 KGM 密文变成 fLaC 明文。
 * ② KGDirectoryManager 命名出口 c() / k() —— 返回的路径把密文后缀段去掉：
 *    xxx_SQ.kgm.flac → xxx_SQ.flac（.kgg/.kggs/.kgm/.kgms/.kgma/.kgv 同族都处理）。
 *
 * 不动 GlobalEnv 常量：.kgg/.kgm 在检测侧被大量引用，改常量会把明文当密文拦。
 */
public final class DownloadDecrypt {

    private static final String TAG = MainHook.TAG;

    /** 密文后缀 + 明文后缀：.kgm.flac / .kgg.mp3 等，保留明文后缀 */
    private static final Pattern ENC_WITH_PLAIN = Pattern.compile(
            "\\.(?:kgg|kggs|kgm|kgms|kgma|kgv)\\.(flac|mp3|m4a|ogg|wav|ape)$",
            Pattern.CASE_INSENSITIVE);

    /** 裸密文后缀：.kgm / .kgg 等，换成 .flac */
    private static final Pattern ENC_ONLY = Pattern.compile(
            "\\.(?:kgg|kggs|kgm|kgms|kgma|kgv)$",
            Pattern.CASE_INSENSITIVE);

    private static XposedModule sXposed;

    private DownloadDecrypt() {}

    public static void install(XposedModule xposed, ClassLoader cl) {
        sXposed = xposed;
        int n = 0;

        // ① DownloadOption.h(String,int,boolean) → cryptType 强制 1 (DECRYPT)
        try {
            Class<?> opt = Class.forName(
                    "com.kugou.common.filemanager.downloadengine.DownloadOption", false, cl);
            Method h = opt.getDeclaredMethod("h", String.class, int.class, boolean.class);
            xposed.hook(h)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(chain -> {
                        Object[] args = chain.getArgs().toArray(new Object[0]);
                        args[1] = 1;
                        return chain.proceed(args);
                    });
            n++;
        } catch (Throwable t) {
            log("hook DownloadOption.h failed: " + t);
        }

        // ② KGDirectoryManager 命名出口 c() / k() → 返回路径去密文后缀
        if (hookPath(xposed, cl, "c", String.class, String.class, String.class,
                String.class, String.class, int.class, int.class, boolean.class)) n++;
        if (hookPath(xposed, cl, "k", String.class, String.class, String.class,
                String.class, int.class, int.class, boolean.class)) n++;

        log("downloaddecrypt install done: hooks=" + n);
    }

    private static boolean hookPath(XposedModule xposed, ClassLoader cl, String name,
                                    Class<?>... sig) {
        try {
            Class<?> cls = Class.forName(
                    "com.kugou.common.filemanager.KGDirectoryManager", false, cl);
            Method m = cls.getDeclaredMethod(name, sig);
            xposed.hook(m)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(chain -> {
                        Object r = chain.proceed();
                        if (r instanceof String) {
                            String fixed = fixSuffix((String) r);
                            if (fixed != null && !fixed.equals(r)) {
                                log("path suffix fixed: " + r + " -> " + fixed);
                            }
                            return fixed;
                        }
                        return r;
                    });
            return true;
        } catch (Throwable t) {
            log("hook KGDirectoryManager." + name + " failed: " + t);
            return false;
        }
    }

    /** 去掉路径里的密文后缀段：.kgm.flac → .flac；.kgm → .flac */
    static String fixSuffix(String path) {
        if (path == null) return null;
        Matcher m = ENC_WITH_PLAIN.matcher(path);
        if (m.find()) return m.replaceFirst(".$1");
        Matcher m2 = ENC_ONLY.matcher(path);
        if (m2.find()) return m2.replaceFirst(".flac");
        return path;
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
