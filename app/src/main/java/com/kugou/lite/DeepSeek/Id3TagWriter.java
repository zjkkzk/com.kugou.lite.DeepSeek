package com.kugou.lite.DeepSeek;

import android.util.Log;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModule;

/**
 * 酷狗概念版 5.3.4 · 下载自动写入 ID3（封面 / 歌词 / 专辑 / 歌名 / 歌手）（v1.10.0）。
 *
 * 宿主本来就有这套能力，只是被三道「灰度 / 开关」闸门关着：
 *   ① com.kugou.common.filemanager.job.i.r([I,Boolean[]) —— 算「这条任务要不要写 ID3」：
 *        下载任务 + 非加密下载才置 true；结果写进 Boolean[0] 传给 i.n() → DownloadOption.c(boolean)。
 *   ② com.kugou.common.filemanager.job.ID3Getter.g()Z —— 按 UUID 百分比抽样的服务端灰度开关
 *        （KGConfigKeys.Du 是百分比，默认 100 但要看配置）。
 *   ③ com.kugou.common.config.a.i(ConfigKey,boolean)Z —— 读 KGConfigKeys.Cu（写 ID3 总开关）。
 *
 * i.n() 里最终是：
 *   r25.c( r28[0] )            → DownloadOption.formatID3（native 读）
 *   r28[0] 先由 ① 置 true，再被 ② ③ 两道与门削掉
 * 打开后 native 引擎（libjengine.so FileCopySlice）在下载完成时走：
 *   Engine.callbackFetchID3 → job.p$g.a → ID3Getter（拉 id3info JSON + COVER 封面字节）
 *   → Engine.callbackFormatID3 → job.p$g.b → com.kugou.common.id3.ID3Formatter.formatID3
 *   （lib/arm64-v8a/libid3fmt.so，taglib：.mp3/.flac/.wav/.ogg）
 * 写入：封面（APIC / FLAC PICTURE）、歌词（USLT / Vorbis LYRICS）、专辑（TALB / ALBUM）、
 *       歌名、歌手、track/disc 等。
 *
 * 只放开闸门，不动任何其它逻辑；DownloadOption.c() 不强行改写（避免把试听/缓存任务也拉进来）。
 */
public final class Id3TagWriter {

    private static final String TAG = MainHook.TAG;

    private static XposedModule sXposed;

    private Id3TagWriter() {
    }

    public static void install(XposedModule xposed, ClassLoader cl) {
        sXposed = xposed;
        int n = 0;

        // ① job.i.r([I,Boolean[]) —— proceed 之后把「写 ID3」标志位强制置 true
        try {
            Class<?> jobI = Class.forName("com.kugou.common.filemanager.job.i", false, cl);
            Method r = jobI.getDeclaredMethod("r", int[].class, Boolean[].class);
            xposed.hook(r)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(chain -> {
                        Object res = chain.proceed();
                        try {
                            Object[] args = chain.getArgs().toArray(new Object[0]);
                            if (args.length > 1 && args[1] instanceof Boolean[]) {
                                ((Boolean[]) args[1])[0] = Boolean.TRUE;
                            }
                            log("id3 flag forced: " + res);
                        } catch (Throwable t) {
                            log("id3 flag set failed: " + t);
                        }
                        return res;
                    });
            log("id3tag hook job.i.r ok");
            n++;
        } catch (Throwable t) {
            log("id3tag hook job.i.r failed: " + t);
        }

        // ② ID3Getter.g()Z —— UUID 抽样灰度开关，恒 true
        try {
            Class<?> getter = Class.forName("com.kugou.common.filemanager.job.ID3Getter", false, cl);
            Method g = getter.getDeclaredMethod("g");
            xposed.hook(g)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(chain -> Boolean.TRUE);
            log("id3tag hook ID3Getter.g ok");
            n++;
        } catch (Throwable t) {
            log("id3tag hook ID3Getter.g failed: " + t);
        }

        // ③ com.kugou.common.config.a.i(ConfigKey, boolean) —— 只把 KGConfigKeys.Cu 这一个 key 恒真
        try {
            String cuKey = resolveCuKeyName(cl);
            Class<?> cfgBase = Class.forName("com.kugou.common.config.a", false, cl);
            Class<?> keyCls = Class.forName("com.kugou.common.config.ConfigKey", false, cl);
            Method i = cfgBase.getDeclaredMethod("i", keyCls, boolean.class);
            final String cuName = cuKey;
            log("id3tag config key Cu = " + cuName);
            xposed.hook(i)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(chain -> {
                        try {
                            Object[] args = chain.getArgs().toArray(new Object[0]);
                            if (cuName != null && args.length > 0 && args[0] != null
                                    && cuName.equals(String.valueOf(args[0]))) {
                                return Boolean.TRUE;
                            }
                        } catch (Throwable ignored) {
                        }
                        return chain.proceed();
                    });
            log("id3tag hook config.a.i ok");
            n++;
        } catch (Throwable t) {
            log("id3tag hook config.a.i failed: " + t);
        }

        log("id3tag install done: hooks=" + n);
    }

    /** 读 KGConfigKeys.Cu 的 ConfigKey 名字（ConfigKey.toString() == 它的 b 字段） */
    private static String resolveCuKeyName(ClassLoader cl) {
        try {
            Class<?> keys = Class.forName("com.kugou.android.app.config.KGConfigKeys", false, cl);
            Field f = keys.getDeclaredField("Cu");
            f.setAccessible(true);
            Object cu = f.get(null);
            if (cu == null) return null;
            try {
                Field b = cu.getClass().getDeclaredField("b");
                b.setAccessible(true);
                Object v = b.get(cu);
                if (v instanceof String) return (String) v;
            } catch (Throwable ignored) {
            }
            return String.valueOf(cu);
        } catch (Throwable t) {
            log("resolve KGConfigKeys.Cu failed: " + t);
            return null;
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
        try {
            java.io.File f = new java.io.File("/sdcard/Download/com.kugou.lite.DeepSeek.log");
            java.io.FileOutputStream fos = new java.io.FileOutputStream(f, true);
            fos.write((msg + "\n").getBytes("UTF-8"));
            fos.close();
        } catch (Throwable ignored) {
        }
    }
}
