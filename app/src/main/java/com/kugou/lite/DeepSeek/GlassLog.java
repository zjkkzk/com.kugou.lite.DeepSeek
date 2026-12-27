package com.kugou.lite.DeepSeek;

import android.util.Log;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * 液态玻璃 / 悬浮底栏 专用日志：Xposed 日志 + /storage/emulated/0/Download/KuGouGlass.log。
 * 与 bldf1 版 KuGouLitePlus 的排查路径一致（那边是 /data/data 私有日志，这边直接落 Download 方便看）。
 */
public final class GlassLog {

    private static final String PATH = "/storage/emulated/0/Download/KuGouGlass.log";
    private static final long MAX = 256L * 1024L;

    private GlassLog() {
    }

    public static void log(String msg) {
        Log.i(MainHook.TAG, "悬浮底栏: " + msg);
        try {
            File f = new File(PATH);
            if (f.length() > MAX) f.delete();
            String ts = new SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.US).format(new Date());
            FileOutputStream fo = new FileOutputStream(f, true);
            try {
                fo.write((ts + " " + msg + "\n").getBytes(StandardCharsets.UTF_8));
            } finally {
                fo.close();
            }
        } catch (Throwable ignored) {
        }
    }
}
