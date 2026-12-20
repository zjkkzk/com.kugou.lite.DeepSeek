package com.kugou.lite.DeepSeek;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;
import android.util.Log;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;

import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModule;

/**
 * 酷狗概念版 5.3.4 微信分享 → 系统分享（重签包通用解法，沿用 5.3.21 实机方案）。
 *
 * 重签后的酷狗分享到微信会弹「签名不对，请确认与微信开放平台一致」。
 * 做法：把「发往微信的 SDK 请求」整个劫持成 Android 原生 ACTION_SEND。
 *
 * 1) BaseWXApiImplV10.registerApp(String,long) → 只写 appId 字段并返回 true（不发 weixin://registerapp 广播）
 * 2) BaseWXApiImplV10.sendReq(BaseReq, SendReqCallback) → 仅拦 SendMessageToWX$Req，
 *    其它类型（支付 / 小程序 / 登录 / A8Key 等）原样放过
 * 3) bridge()：反射读 WXMediaMessage / mediaObject，按对象类型分流：
 *    - WXFileObject  → 文件分享（MediaStore.Downloads）
 *    - WXImageObject → 图片分享（MediaStore.Images）
 *    - 其他（网页 / 音乐 / 音乐视频 / 视频 / 小程序 / 文字）→ 拼 title\n description\n url 走文本分享
 *
 * URL 提取六种：WXWebpageObject.webpageUrl / WXMusicObject.musicUrl /
 * WXMusicVideoObject.musicUrl / WXVideoObject.videoUrl / WXMiniProgramObject.webpageUrl /
 * WXTextObject.text（少一种就变成只有标题没链接）。
 *
 * 文件 / 图片走 MediaStore 拿 content:// URI（酷狗 targetSdk 30，file:// 会 FileUriExposedException）。
 */
public final class WxShareBridge {

    private static final String TAG = MainHook.TAG;

    private static final String CLS_WXAPI = "com.tencent.mm.opensdk.openapi.BaseWXApiImplV10";
    private static final String CLS_SEND_TO_WX_REQ =
            "com.tencent.mm.opensdk.modelmsg.SendMessageToWX$Req";
    private static final String CLS_BASE_REQ = "com.tencent.mm.opensdk.modelbase.BaseReq";
    private static final String CLS_SEND_REQ_CALLBACK =
            "com.tencent.mm.opensdk.openapi.SendReqCallback";

    private static XposedModule sXposed;

    private WxShareBridge() {
    }

    public static void install(XposedModule xposed, ClassLoader cl) {
        sXposed = xposed;
        int n = 0;

        try {
            Class<?> api = Class.forName(CLS_WXAPI, false, cl);

            // 1) registerApp(String,long) → 写 appId + 返回 true（不广播）
            try {
                Method reg = api.getDeclaredMethod("registerApp", String.class, long.class);
                xposed.hook(reg)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept(chain -> {
                            try {
                                Object self = chain.getThisObject();
                                Object[] args = chain.getArgs().toArray(new Object[0]);
                                if (self != null && args.length > 0 && args[0] != null) {
                                    setField(self, "appId", args[0]);
                                }
                            } catch (Throwable t) {
                                log("registerApp field write failed: " + t);
                            }
                            return Boolean.TRUE;
                        });
                n++;
            } catch (Throwable t) {
                log("hook registerApp failed: " + t);
            }

            // 2) sendReq(BaseReq, SendReqCallback) → SendMessageToWX$Req 转系统分享
            try {
                Class<?> baseReq = Class.forName(CLS_BASE_REQ, false, cl);
                Class<?> cb = Class.forName(CLS_SEND_REQ_CALLBACK, false, cl);
                Method sr = api.getDeclaredMethod("sendReq", baseReq, cb);
                xposed.hook(sr)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept(chain -> {
                            Object[] args = chain.getArgs().toArray(new Object[0]);
                            Object req = args.length > 0 ? args[0] : null;
                            if (req != null
                                    && CLS_SEND_TO_WX_REQ.equals(req.getClass().getName())) {
                                boolean ok = false;
                                try {
                                    Object self = chain.getThisObject();
                                    Object ctxObj = self != null ? getField(self, "context") : null;
                                    if (ctxObj instanceof Context) {
                                        ok = bridge((Context) ctxObj, req);
                                    } else {
                                        log("sendReq: context missing (" + ctxObj + ")");
                                    }
                                } catch (Throwable t) {
                                    log("bridge failed: " + t);
                                }
                                log("wechat sendReq intercepted: systemShare=" + ok);
                                return Boolean.TRUE;
                            }
                            return chain.proceed();
                        });
                n++;
            } catch (Throwable t) {
                log("hook sendReq failed: " + t);
            }
        } catch (Throwable t) {
            log("wechat sdk classes missing: " + t);
        }

        log("wxsharebridge install done: hooks=" + n);
    }

    // ------------------------------------------------------------------ bridge

    private static boolean bridge(Context context, Object req) {
        Object msg = getField(req, "message");
        if (msg == null) return false;

        String title = str(getField(msg, "title"));
        String desc = str(getField(msg, "description"));
        Object media = getField(msg, "mediaObject");
        String type = media != null ? media.getClass().getName() : "";

        // WXFileObject → 文件
        if (type.endsWith("WXFileObject")) {
            String path = str(getField(media, "filePath"));
            byte[] data = (byte[]) getField(media, "fileData");
            if (path != null && path.length() > 0) {
                File f = new File(path);
                if (f.exists() && f.length() > 0) {
                    String mime = guessMime(f.getName(), "application/octet-stream");
                    Uri uri = putMediaStore(context, f, null, false, mime);
                    if (uri != null) {
                        log("shareFile path=" + path + " uri=" + uri);
                        return shareUri(context, uri, mime, title);
                    }
                }
            }
            if (data != null && data.length > 0) {
                String fname = sanitizeName(title, "share") + ".bin";
                Uri uri = putMediaStoreBytes(context, data, fname, false,
                        "application/octet-stream");
                if (uri != null) {
                    log("shareFile bytes=" + data.length + " uri=" + uri);
                    return shareUri(context, uri, "application/octet-stream", title);
                }
            }
        }

        // WXImageObject → 图片
        if (type.endsWith("WXImageObject")) {
            String path = str(getField(media, "imagePath"));
            byte[] data = (byte[]) getField(media, "imageData");
            if (path != null && path.length() > 0) {
                File f = new File(path);
                if (f.exists() && f.length() > 0) {
                    String mime = guessMime(f.getName(), "image/*");
                    Uri uri = putMediaStore(context, f, sanitizeName(title, "share") + "."
                            + guessExt(f.getName()), true, mime);
                    if (uri != null) {
                        log("shareImage path=" + path + " uri=" + uri);
                        return shareUri(context, uri, mime, title);
                    }
                }
            }
            if (data != null && data.length > 0) {
                String ext = sniffExt(data);
                String mime = "png".equals(ext) ? "image/png"
                        : ("gif".equals(ext) ? "image/gif" : "image/jpeg");
                String fname = sanitizeName(title, "share") + "." + ext;
                Uri uri = putMediaStoreBytes(context, data, fname, true, mime);
                if (uri != null) {
                    log("shareImage bytes=" + data.length + " uri=" + uri);
                    return shareUri(context, uri, mime, title);
                }
            }
        }

        // 其它（网页 / 音乐 / 音乐视频 / 视频 / 小程序 / 文字）→ 文本
        String url = extractUrl(media, type);
        String text = media != null ? str(getField(media, "text")) : null;

        StringBuilder sb = new StringBuilder();
        append(sb, title);
        append(sb, desc);
        append(sb, text);
        append(sb, url);
        if (sb.length() == 0) return false;

        log("shareText type=" + shortType(type) + " len=" + sb.length());
        return shareText(context, sb.toString(), title);
    }

    /** 六种 URL 提取，外加兜底字段扫描 */
    private static String extractUrl(Object media, String type) {
        if (media == null) return null;
        if (type.endsWith("WXWebpageObject")) return firstNonEmpty(
                str(getField(media, "webpageUrl")));
        if (type.endsWith("WXMusicObject")) return firstNonEmpty(
                str(getField(media, "musicUrl")),
                str(getField(media, "musicDataUrl")),
                str(getField(media, "musicLowBandUrl")));
        if (type.endsWith("WXMusicVideoObject")) return firstNonEmpty(
                str(getField(media, "musicUrl")),
                str(getField(media, "musicDataUrl")));
        if (type.endsWith("WXVideoObject")) return firstNonEmpty(
                str(getField(media, "videoUrl")),
                str(getField(media, "videoLowBandUrl")));
        if (type.endsWith("WXMiniProgramObject")) return firstNonEmpty(
                str(getField(media, "webpageUrl")),
                str(getField(media, "path")));
        // 兜底
        return firstNonEmpty(
                str(getField(media, "webpageUrl")),
                str(getField(media, "musicUrl")),
                str(getField(media, "videoUrl")),
                str(getField(media, "url")));
    }

    // ------------------------------------------------------------------ share

    private static boolean shareText(Context ctx, String text, String title) {
        try {
            Intent send = new Intent(Intent.ACTION_SEND);
            send.setType("text/plain");
            send.putExtra(Intent.EXTRA_TEXT, text);
            if (title != null && title.length() > 0) {
                send.putExtra(Intent.EXTRA_SUBJECT, title);
            }
            launch(ctx, send, false);
            return true;
        } catch (Throwable t) {
            log("shareText failed: " + t);
            return false;
        }
    }

    private static boolean shareUri(Context ctx, Uri uri, String mime, String title) {
        try {
            Intent send = new Intent(Intent.ACTION_SEND);
            send.setType(mime != null ? mime : "application/octet-stream");
            send.putExtra(Intent.EXTRA_STREAM, uri);
            send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            if (title != null && title.length() > 0) {
                send.putExtra(Intent.EXTRA_SUBJECT, title);
            }
            launch(ctx, send, true);
            return true;
        } catch (Throwable t) {
            log("shareUri failed: " + t);
            return false;
        }
    }

    private static void launch(Context ctx, Intent send, boolean grantRead) {
        Intent chooser = Intent.createChooser(send, "分享到");
        chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (grantRead) chooser.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        ctx.startActivity(chooser);
    }

    // ------------------------------------------------------------------ MediaStore

    /** 文件 / 图片写进 MediaStore（API 29+ 自己创建的媒体无需存储权限），拿到 content:// URI */
    private static Uri putMediaStore(Context ctx, File src, String displayName,
                                     boolean image, String mime) {
        if (Build.VERSION.SDK_INT < 29) {
            log("putMediaStore skipped: sdk " + Build.VERSION.SDK_INT);
            return null;
        }
        if (src == null || !src.exists() || src.length() == 0) return null;
        String display = (displayName != null && displayName.length() > 0)
                ? displayName : sanitizeName(src.getName(), "share.bin");
        try {
            ContentResolver cr = ctx.getContentResolver();
            ContentValues cv = new ContentValues();
            cv.put(MediaStore.MediaColumns.DISPLAY_NAME, display);
            cv.put(MediaStore.MediaColumns.MIME_TYPE, mime);
            cv.put(MediaStore.MediaColumns.RELATIVE_PATH, image
                    ? Environment.DIRECTORY_PICTURES + "/KuGouShare"
                    : Environment.DIRECTORY_DOWNLOADS + "/KuGouShare");
            Uri collection = image
                    ? MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                    : MediaStore.Downloads.EXTERNAL_CONTENT_URI;
            Uri uri = cr.insert(collection, cv);
            if (uri == null) {
                log("putMediaStore insert null");
                return null;
            }
            try (InputStream in = new FileInputStream(src);
                 OutputStream out = cr.openOutputStream(uri)) {
                if (out == null) return null;
                byte[] buf = new byte[8192];
                int len;
                while ((len = in.read(buf)) > 0) out.write(buf, 0, len);
                out.flush();
            }
            return uri;
        } catch (Throwable t) {
            log("putMediaStore failed: " + t);
            return null;
        }
    }

    private static Uri putMediaStoreBytes(Context ctx, byte[] data, String displayName,
                                          boolean image, String mime) {
        if (Build.VERSION.SDK_INT < 29) {
            log("putMediaStoreBytes skipped: sdk " + Build.VERSION.SDK_INT);
            return null;
        }
        if (data == null || data.length == 0) return null;
        String display = (displayName != null && displayName.length() > 0)
                ? displayName : sanitizeName(null, "share.bin");
        try {
            ContentResolver cr = ctx.getContentResolver();
            ContentValues cv = new ContentValues();
            cv.put(MediaStore.MediaColumns.DISPLAY_NAME, display);
            cv.put(MediaStore.MediaColumns.MIME_TYPE, mime);
            cv.put(MediaStore.MediaColumns.RELATIVE_PATH, image
                    ? Environment.DIRECTORY_PICTURES + "/KuGouShare"
                    : Environment.DIRECTORY_DOWNLOADS + "/KuGouShare");
            Uri collection = image
                    ? MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                    : MediaStore.Downloads.EXTERNAL_CONTENT_URI;
            Uri uri = cr.insert(collection, cv);
            if (uri == null) {
                log("putMediaStoreBytes insert null");
                return null;
            }
            try (InputStream in = new ByteArrayInputStream(data);
                 OutputStream out = cr.openOutputStream(uri)) {
                if (out == null) return null;
                byte[] buf = new byte[8192];
                int len;
                while ((len = in.read(buf)) > 0) out.write(buf, 0, len);
                out.flush();
            }
            return uri;
        } catch (Throwable t) {
            log("putMediaStoreBytes failed: " + t);
            return null;
        }
    }

    // ------------------------------------------------------------------ utils

    private static void append(StringBuilder sb, String s) {
        if (s == null || s.length() == 0) return;
        if (sb.length() > 0) sb.append('\n');
        sb.append(s);
    }

    private static String firstNonEmpty(String... vals) {
        if (vals == null) return null;
        for (String v : vals) {
            if (v != null && v.length() > 0) return v;
        }
        return null;
    }

    private static String str(Object o) {
        return o instanceof String ? (String) o : null;
    }

    private static String shortType(String type) {
        if (type == null || type.length() == 0) return "(null)";
        int i = type.lastIndexOf('.');
        return i >= 0 ? type.substring(i + 1) : type;
    }

    private static String sanitizeName(String s, String fallback) {
        if (s == null) return fallback;
        String t = s.replaceAll("[\\\\/:*?\"<>|\\r\\n]", "_").trim();
        if (t.length() == 0) return fallback;
        if (t.length() > 40) t = t.substring(0, 40);
        return t;
    }

    private static String guessExt(String name) {
        if (name != null) {
            int i = name.lastIndexOf('.');
            if (i > 0 && i < name.length() - 1) {
                String e = name.substring(i + 1).toLowerCase();
                if (e.length() <= 5) return e;
            }
        }
        return "jpg";
    }

    private static String sniffExt(byte[] d) {
        if (d.length >= 4 && (d[0] & 0xFF) == 0x89 && d[1] == 'P'
                && d[2] == 'N' && d[3] == 'G') return "png";
        if (d.length >= 3 && (d[0] & 0xFF) == 0xFF && (d[1] & 0xFF) == 0xD8) return "jpg";
        if (d.length >= 6 && d[0] == 'G' && d[1] == 'I' && d[2] == 'F') return "gif";
        return "jpg";
    }

    private static String guessMime(String name, String fallback) {
        if (name != null) {
            String l = name.toLowerCase();
            if (l.endsWith(".jpg") || l.endsWith(".jpeg")) return "image/jpeg";
            if (l.endsWith(".png")) return "image/png";
            if (l.endsWith(".gif")) return "image/gif";
            if (l.endsWith(".webp")) return "image/webp";
            if (l.endsWith(".bmp")) return "image/bmp";
            if (l.endsWith(".mp3")) return "audio/mpeg";
            if (l.endsWith(".flac")) return "audio/flac";
            if (l.endsWith(".m4a")) return "audio/mp4";
            if (l.endsWith(".wav")) return "audio/wav";
            if (l.endsWith(".mp4")) return "video/mp4";
            if (l.endsWith(".pdf")) return "application/pdf";
            if (l.endsWith(".txt")) return "text/plain";
        }
        return fallback != null ? fallback : "application/octet-stream";
    }

    private static Field findField(Object target, String name) {
        Class<?> c = target.getClass();
        while (c != null) {
            try {
                Field f = c.getDeclaredField(name);
                f.setAccessible(true);
                return f;
            } catch (NoSuchFieldException ignored) {
                c = c.getSuperclass();
            } catch (Throwable t) {
                return null;
            }
        }
        return null;
    }

    private static Object getField(Object target, String name) {
        if (target == null) return null;
        try {
            Field f = findField(target, name);
            return f == null ? null : f.get(target);
        } catch (Throwable t) {
            return null;
        }
    }

    private static void setField(Object target, String name, Object value) {
        if (target == null) return;
        try {
            Field f = findField(target, name);
            if (f != null) f.set(target, value);
        } catch (Throwable t) {
            log("setField " + name + " failed: " + t);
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
