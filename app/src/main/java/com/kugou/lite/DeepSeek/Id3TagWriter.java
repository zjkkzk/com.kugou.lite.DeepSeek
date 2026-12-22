package com.kugou.lite.DeepSeek;

import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.net.HttpURLConnection;
import java.net.URL;

import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModule;

/**
 * 酷狗概念版 5.3.4 · 下载自动写入 ID3（封面 / 歌词 / 专辑 / 歌名 / 歌手）。
 *
 * 一、放开宿主自带的 ID3 写入链（v1.10.0）
 * 宿主本来就有这套能力，只是被三道「灰度 / 开关」闸门关着：
 *   ① com.kugou.common.filemanager.job.i.r([I,Boolean[]) —— 算「这条任务要不要写 ID3」：
 *        下载任务 + 非加密下载才置 true；结果写进 Boolean[0] 传给 i.n() → DownloadOption.c(boolean)。
 *   ② com.kugou.common.filemanager.job.ID3Getter.g()Z —— 按 UUID 百分比抽样的服务端灰度开关。
 *   ③ com.kugou.common.config.a.i(ConfigKey,boolean)Z —— 读 KGConfigKeys.Cu（写 ID3 总开关）。
 * i.n() 里：r25.c( r28[0] ) → DownloadOption.formatID3（native 读）。
 * 打开后 native 引擎（libjengine.so FileCopySlice）在下载完成时走：
 *   Engine.callbackFetchID3 → job.p$g.a → ID3Getter.d（拉 id3info JSON + 封面字节）
 *   → Engine.callbackFormatID3 → job.p$g.b → com.kugou.common.id3.ID3Formatter.formatID3
 *   （lib/arm64-v8a/libid3fmt.so，taglib：.mp3/.flac/.wav/.ogg）
 *
 * 二、id3info 缺歌词 / 缺封面时兜底补全（v1.11.0）
 * 实测官方 id3info 对部分曲目不返回 LYRICS / COVER（写进去的只有 TITLE/ARTIST/ALBUM/TRACK/DISC/
 * KGHASH/QUALITY/EXTEND）。在 ID3Getter.d 返回前把缺的补上：
 *   歌词：https://krcs.kugou.com/search?...&hash=<KGHASH> → candidates[0].id/accesskey
 *         → https://lyrics.kugou.com/download?...&id=&accesskey=&fmt=lrc&charset=utf8 → base64 解码
 *   封面：https://m.kugou.com/app/i/getSongInfo.php?cmd=playInfo&hash=<KGHASH>
 *         → album_img（{size}→400，http→https）→ 下载 JPEG/PNG 字节
 * 塞回 ID3Data 的 json（加 "LYRICS" 键）与 picData，后续仍由宿主的 ID3Formatter 写盘。
 *
 * 只放开闸门 + 补数据，不动其它逻辑；不强行改写 DownloadOption.c()（避免把试听/缓存任务也拉进来）。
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
                            if (res instanceof String) rememberTarget((String) res);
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

        // ④ ID3Getter.d(long,String) —— 返回前补歌词 / 封面（宿主 id3info 没给的话）
        try {
            Class<?> getter = Class.forName("com.kugou.common.filemanager.job.ID3Getter", false, cl);
            Method d = getter.getDeclaredMethod("d", long.class, String.class);
            xposed.hook(d)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(chain -> {
                        Object res = chain.proceed();
                        try {
                            if (res != null) {
                                Object[] args = chain.getArgs().toArray(new Object[0]);
                                String hash = args.length > 1 && args[1] instanceof String
                                        ? (String) args[1] : "";
                                enrich(res, hash);
                            }
                        } catch (Throwable t) {
                            log("id3 enrich failed: " + t);
                        }
                        return res;
                    });
            log("id3tag hook ID3Getter.d ok");
            n++;
        } catch (Throwable t) {
            log("id3tag hook ID3Getter.d failed: " + t);
        }

        // ⑤ job.p$g.b([String[],String,String,String,byte[])I —— ID3 写完后再落一个同名 .lrc（方便只看歌词文件的播放器）
        try {
            Class<?> pg = Class.forName("com.kugou.common.filemanager.job.p$g", false, cl);
            Method b = pg.getDeclaredMethod("b", String[].class, String.class, String.class,
                    String.class, byte[].class);
            xposed.hook(b)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(chain -> {
                        Object res = chain.proceed();
                        try {
                            Object[] args = chain.getArgs().toArray(new Object[0]);
                            String path = args.length > 1 && args[1] instanceof String ? (String) args[1] : null;
                            String json = args.length > 3 && args[3] instanceof String ? (String) args[3] : null;
                            if (path != null && json != null && json.contains("\"LYRICS\"")) {
                                String lrc = new JSONObject(json).optString("LYRICS", "");
                                if (lrc.length() > 0) {
                                    writeLrc(path, lrc);
                                    String title = "";
                                    try {
                                        title = new JSONObject(json).optString("TITLE", "");
                                    } catch (Throwable ignored) {
                                    }
                                    String target = pickTarget(title);
                                    if (target != null) scheduleMove(path, target);
                                }
                            }
                        } catch (Throwable t) {
                            log("id3 writeLrc failed: " + t);
                        }
                        return res;
                    });
            log("id3tag hook p$g.b ok");
            n++;
        } catch (Throwable t) {
            log("id3tag hook p$g.b failed: " + t);
        }

        // ⑥ downloadengine.b.n0(src,dst,int,String)Z —— 下载完成后 temp→target 的移动；
        //    把 p$g.b 阶段写在 temp 旁边的 .lrc 一起搬到最终音频旁边（v1.13.0）
        try {
            Class<?> b = Class.forName("com.kugou.common.filemanager.downloadengine.b", false, cl);
            Method n0 = b.getDeclaredMethod("n0", String.class, String.class, int.class, String.class);
            xposed.hook(n0)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(chain -> {
                        Object res = chain.proceed();
                        try {
                            Object[] args = chain.getArgs().toArray(new Object[0]);
                            if (args.length >= 2 && args[0] instanceof String
                                    && args[1] instanceof String
                                    && Boolean.TRUE.equals(res)) {
                                moveLrc((String) args[0], (String) args[1]);
                            }
                        } catch (Throwable t) {
                            log("id3 moveLrc err: " + t);
                        }
                        return res;
                    });
            log("id3tag hook b.n0 ok");
            n++;
        } catch (Throwable t) {
            log("id3tag hook b.n0 failed: " + t);
        }

        // ⑦ job.i.L1(String)V —— 异步移动/转码分支也会在这里把 target 路径设到 job 上；
        //    有 temp 旁的 .lrc 就把 .lrc 搬过去并嵌标签（v1.15.0，兜底 b.n0 没走到的路径）
        try {
            Class<?> jobI = Class.forName("com.kugou.common.filemanager.job.i", false, cl);
            Method l1 = jobI.getDeclaredMethod("L1", String.class);
            xposed.hook(l1)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(chain -> {
                        Object res = chain.proceed();
                        try {
                            Object[] args = chain.getArgs().toArray(new Object[0]);
                            Object self = chain.getThisObject();
                            if (self != null && args.length > 0 && args[0] instanceof String) {
                                String target = (String) args[0];
                                String temp = null;
                                try {
                                    temp = (String) self.getClass().getMethod("D0").invoke(self);
                                } catch (Throwable ignored) {
                                }
                                if (temp != null && target.length() > 0 && !temp.equals(target)) {
                                    scheduleMove(temp, target);
                                }
                            }
                        } catch (Throwable t) {
                            log("id3 L1 hook err: " + t);
                        }
                        return res;
                    });
            log("id3tag hook i.L1 ok");
            n++;
        } catch (Throwable t) {
            log("id3tag hook i.L1 failed: " + t);
        }

        log("id3tag install done: hooks=" + n);
    }

    /** job.i.r() 里拿到的最终目标路径（按时间排队，p$g.b 阶段按标题匹配） */
    private static final java.util.ArrayList<String> PENDING_TARGETS = new java.util.ArrayList<>();

    private static void rememberTarget(String path) {
        if (path == null) return;
        String lower = path.toLowerCase();
        if (!(lower.endsWith(".flac") || lower.endsWith(".mp3") || lower.endsWith(".m4a")
                || lower.endsWith(".ogg") || lower.endsWith(".wav") || lower.endsWith(".ape"))) {
            return;
        }
        synchronized (PENDING_TARGETS) {
            if (!PENDING_TARGETS.contains(path)) PENDING_TARGETS.add(path);
            while (PENDING_TARGETS.size() > 16) PENDING_TARGETS.remove(0);
        }
    }

    private static String pickTarget(String title) {
        synchronized (PENDING_TARGETS) {
            if (title != null && title.length() > 1) {
                for (int i = PENDING_TARGETS.size() - 1; i >= 0; i--) {
                    String p = PENDING_TARGETS.get(i);
                    if (p.contains(title)) return p;
                }
            }
            if (!PENDING_TARGETS.isEmpty()) return PENDING_TARGETS.get(PENDING_TARGETS.size() - 1);
        }
        return null;
    }

    private static void dropTarget(String path) {
        synchronized (PENDING_TARGETS) {
            PENDING_TARGETS.remove(path);
        }
    }

    private static boolean hasPendingLrc(String tempAudio) {
        try {
            if (new java.io.File(replaceExt(tempAudio, ".lrc")).exists()) return true;
            int slash = tempAudio.lastIndexOf('/');
            if (slash > 0) {
                return new java.io.File(tempAudio.substring(0, slash + 1) + ".kgtempd.lrc").exists();
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    /** 目标文件可能还没就位（异步移动），后台等一会儿再搬 .lrc + 嵌标签 */
    private static void scheduleMove(final String temp, final String target) {
        if (!hasPendingLrc(temp)) return;
        log("id3 scheduleMove: temp=" + temp + " -> target=" + target);
        Thread th = new Thread(() -> {
            try {
                for (int i = 0; i < 120; i++) {
                    java.io.File f = new java.io.File(target);
                    if (f.exists() && f.length() > 0) {
                        moveLrc(temp, target);
                        dropTarget(target);
                        return;
                    }
                    Thread.sleep(500);
                }
                log("id3 scheduleMove timeout: " + target);
            } catch (Throwable t) {
                log("id3 scheduleMove err: " + t);
            }
        }, "kg-id3-move");
        th.setDaemon(true);
        th.start();
    }

    /** 在音频文件旁写同名 .lrc（UTF-8） */
    private static void writeLrc(String audioPath, String lyrics) {
        try {
            int dot = audioPath.lastIndexOf('.');
            int slash = audioPath.lastIndexOf('/');
            String lrcPath = (dot > slash ? audioPath.substring(0, dot) : audioPath) + ".lrc";
            java.io.File f = new java.io.File(lrcPath);
            java.io.FileOutputStream fos = new java.io.FileOutputStream(f, false);
            fos.write(lyrics.getBytes("UTF-8"));
            fos.close();
            log("id3 lrc written: " + lrcPath + " (" + lyrics.length() + " chars)");
        } catch (Throwable t) {
            log("id3 writeLrc err: " + t);
        }
    }

    /** 把 temp 音频旁的 .lrc 搬到目标音频旁，并把歌词嵌进音频标签（v1.14.0） */
    private static void moveLrc(String srcAudio, String dstAudio) {
        String lyrics = null;
        try {
            String srcLrc = replaceExt(srcAudio, ".lrc");
            java.io.File src = new java.io.File(srcLrc);
            if (!src.exists()) {
                // 兜底：p$g.b 阶段写的是同目录 .kgtempd.lrc
                int slash = srcAudio.lastIndexOf('/');
                if (slash > 0) {
                    java.io.File alt = new java.io.File(srcAudio.substring(0, slash + 1) + ".kgtempd.lrc");
                    if (alt.exists()) src = alt;
                }
            }
            if (src.exists()) {
                byte[] data = readAll(src);
                if (data != null && data.length > 0) {
                    String dstLrc = replaceExt(dstAudio, ".lrc");
                    writeFile(dstLrc, data);
                    //noinspection ResultOfMethodCallIgnored
                    src.delete();
                    lyrics = new String(data, "UTF-8");
                    log("id3 lrc moved: " + dstLrc + " (" + data.length + " bytes)");
                }
            }
        } catch (Throwable t) {
            log("id3 moveLrc err: " + t);
        }
        if (lyrics == null || lyrics.length() == 0) return;
        // 歌词再嵌一份进音频标签（宿主 ID3Formatter 的白名单里没有 LYRICS，只能自己写）
        try {
            String lower = dstAudio.toLowerCase();
            if (lower.endsWith(".flac")) {
                embedFlac(dstAudio, lyrics);
            } else if (lower.endsWith(".mp3")) {
                embedMp3(dstAudio, lyrics);
            } else {
                log("id3 embed skip: " + dstAudio);
            }
        } catch (Throwable t) {
            log("id3 embed err: " + t);
        }
    }

    private static void writeFile(String path, byte[] data) throws Exception {
        java.io.FileOutputStream fos = new java.io.FileOutputStream(path, false);
        try {
            fos.write(data);
        } finally {
            fos.close();
        }
    }

    // ------------------------------------------------------------ FLAC 标签写入

    /** FLAC：改 VORBIS_COMMENT（加/替 LYRICS=），其余元数据块与音频流原样保留 */
    private static void embedFlac(String path, String lyrics) throws Exception {
        java.io.RandomAccessFile raf = new java.io.RandomAccessFile(path, "r");
        try {
            byte[] magic = new byte[4];
            raf.readFully(magic);
            if (magic[0] != 'f' || magic[1] != 'L' || magic[2] != 'a' || magic[3] != 'C') {
                log("id3 embedFlac: not flac");
                return;
            }
            java.util.ArrayList<Integer> types = new java.util.ArrayList<>();
            java.util.ArrayList<byte[]> blocks = new java.util.ArrayList<>();
            boolean last = false;
            while (!last) {
                int b0 = raf.read();
                if (b0 < 0) return;
                last = (b0 & 0x80) != 0;
                int type = b0 & 0x7f;
                int len = (raf.read() << 16) | (raf.read() << 8) | raf.read();
                if (len < 0) return;
                byte[] data = new byte[len];
                raf.readFully(data);
                types.add(type);
                blocks.add(data);
            }
            long audioStart = raf.getFilePointer();

            int vcIdx = -1;
            for (int i = 0; i < types.size(); i++) {
                if (types.get(i) == 4) {
                    vcIdx = i;
                    break;
                }
            }
            byte[] newVc = vcIdx >= 0
                    ? rebuildVorbisComment(blocks.get(vcIdx), lyrics)
                    : buildVorbisComment(lyrics);

            String tmp = path + ".id3tmp";
            java.io.FileOutputStream out = new java.io.FileOutputStream(tmp, false);
            try {
                out.write(new byte[]{'f', 'L', 'a', 'C'});
                int total = blocks.size() + (vcIdx >= 0 ? 0 : 1);
                int idx = 0;
                for (int i = 0; i < blocks.size(); i++) {
                    byte[] d = (i == vcIdx) ? newVc : blocks.get(i);
                    idx++;
                    writeBlock(out, types.get(i), d, idx == total);
                }
                if (vcIdx < 0) {
                    writeBlock(out, 4, newVc, true);
                }
                raf.seek(audioStart);
                byte[] buf = new byte[64 * 1024];
                int n;
                while ((n = raf.read(buf)) > 0) out.write(buf, 0, n);
                out.flush();
            } finally {
                out.close();
            }
            raf.close();
            java.io.File f = new java.io.File(path);
            java.io.File t = new java.io.File(tmp);
            if (!t.renameTo(f)) {
                writeFile(path, readAll(t));
                //noinspection ResultOfMethodCallIgnored
                t.delete();
            }
            log("id3 embedFlac ok: " + path + " (" + lyrics.length() + " chars)");
        } finally {
            try {
                raf.close();
            } catch (Throwable ignored) {
            }
        }
    }

    private static void writeBlock(java.io.OutputStream out, int type, byte[] data, boolean last)
            throws Exception {
        int len = data.length;
        out.write((last ? 0x80 : 0) | (type & 0x7f));
        out.write((len >> 16) & 0xff);
        out.write((len >> 8) & 0xff);
        out.write(len & 0xff);
        out.write(data);
    }

    private static byte[] rebuildVorbisComment(byte[] old, String lyrics) throws Exception {
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        int vendorLen = le32(old, 0);
        int p = 4;
        byte[] vendor = new byte[vendorLen];
        System.arraycopy(old, p, vendor, 0, vendorLen);
        p += vendorLen;
        int count = le32(old, p);
        p += 4;
        java.util.ArrayList<byte[]> entries = new java.util.ArrayList<>();
        boolean replaced = false;
        for (int i = 0; i < count; i++) {
            int l = le32(old, p);
            p += 4;
            byte[] e = new byte[l];
            System.arraycopy(old, p, e, 0, l);
            p += l;
            String s = new String(e, "UTF-8");
            if (s.startsWith("LYRICS=") || s.startsWith("lyrics=")) {
                entries.add(("LYRICS=" + lyrics).getBytes("UTF-8"));
                replaced = true;
            } else {
                entries.add(e);
            }
        }
        if (!replaced) entries.add(("LYRICS=" + lyrics).getBytes("UTF-8"));
        bo.write(intLE(vendor.length));
        bo.write(vendor);
        bo.write(intLE(entries.size()));
        for (byte[] e : entries) {
            bo.write(intLE(e.length));
            bo.write(e);
        }
        return bo.toByteArray();
    }

    private static byte[] buildVorbisComment(String lyrics) throws Exception {
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        byte[] vendor = "kugou-lite-DeepSeek".getBytes("UTF-8");
        byte[] e = ("LYRICS=" + lyrics).getBytes("UTF-8");
        bo.write(intLE(vendor.length));
        bo.write(vendor);
        bo.write(intLE(1));
        bo.write(intLE(e.length));
        bo.write(e);
        return bo.toByteArray();
    }

    private static int le32(byte[] b, int off) {
        return (b[off] & 0xff) | ((b[off + 1] & 0xff) << 8)
                | ((b[off + 2] & 0xff) << 16) | ((b[off + 3] & 0xff) << 24);
    }

    private static byte[] intLE(int v) {
        return new byte[]{(byte) (v & 0xff), (byte) ((v >> 8) & 0xff),
                (byte) ((v >> 16) & 0xff), (byte) ((v >> 24) & 0xff)};
    }

    // ------------------------------------------------------------ MP3 标签写入

    /** MP3：改 ID3v2（加/替 USLT 歌词帧），音频流原样保留 */
    private static void embedMp3(String path, String lyrics) throws Exception {
        java.io.RandomAccessFile raf = new java.io.RandomAccessFile(path, "r");
        try {
            byte[] head = new byte[10];
            int n = raf.read(head);
            int version = 3;
            long tagEnd = 0;
            java.util.ArrayList<byte[]> frames = new java.util.ArrayList<>();
            if (n >= 10 && head[0] == 'I' && head[1] == 'D' && head[2] == '3') {
                version = head[3] & 0xff;
                if (version < 2 || version > 4) version = 3;
                int size = ((head[6] & 0x7f) << 21) | ((head[7] & 0x7f) << 14)
                        | ((head[8] & 0x7f) << 7) | (head[9] & 0x7f);
                tagEnd = 10L + size;
                byte[] tag = new byte[size];
                raf.readFully(tag);
                int p = 0;
                while (p + 10 <= size) {
                    if (tag[p] == 0) break;
                    int fsz;
                    if (version == 4) {
                        fsz = ((tag[p + 4] & 0x7f) << 21) | ((tag[p + 5] & 0x7f) << 14)
                                | ((tag[p + 6] & 0x7f) << 7) | (tag[p + 7] & 0x7f);
                    } else {
                        fsz = ((tag[p + 4] & 0xff) << 24) | ((tag[p + 5] & 0xff) << 16)
                                | ((tag[p + 6] & 0xff) << 8) | (tag[p + 7] & 0xff);
                    }
                    if (fsz < 0 || p + 10 + fsz > size) break;
                    byte[] frame = new byte[10 + fsz];
                    System.arraycopy(tag, p, frame, 0, 10 + fsz);
                    String id = new String(tag, p, 4, "ISO-8859-1");
                    if (!"USLT".equals(id)) frames.add(frame);
                    p += 10 + fsz;
                }
            }
            frames.add(buildUsltFrame(lyrics, version));

            ByteArrayOutputStream tb = new ByteArrayOutputStream();
            for (byte[] fr : frames) tb.write(fr);
            byte[] body = tb.toByteArray();
            int tagSize = body.length;
            byte[] hdr = new byte[10];
            hdr[0] = 'I';
            hdr[1] = 'D';
            hdr[2] = '3';
            hdr[3] = (byte) version;
            hdr[4] = 0;
            hdr[5] = 0;
            hdr[6] = (byte) ((tagSize >> 21) & 0x7f);
            hdr[7] = (byte) ((tagSize >> 14) & 0x7f);
            hdr[8] = (byte) ((tagSize >> 7) & 0x7f);
            hdr[9] = (byte) (tagSize & 0x7f);

            String tmp = path + ".id3tmp";
            java.io.FileOutputStream out = new java.io.FileOutputStream(tmp, false);
            try {
                out.write(hdr);
                out.write(body);
                raf.seek(tagEnd);
                byte[] buf = new byte[64 * 1024];
                int r;
                while ((r = raf.read(buf)) > 0) out.write(buf, 0, r);
                out.flush();
            } finally {
                out.close();
            }
            raf.close();
            java.io.File f = new java.io.File(path);
            java.io.File t = new java.io.File(tmp);
            if (!t.renameTo(f)) {
                writeFile(path, readAll(t));
                //noinspection ResultOfMethodCallIgnored
                t.delete();
            }
            log("id3 embedMp3 ok: " + path + " (" + lyrics.length() + " chars)");
        } finally {
            try {
                raf.close();
            } catch (Throwable ignored) {
            }
        }
    }

    private static byte[] buildUsltFrame(String lyrics, int version) throws Exception {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        b.write(0x01);                 // encoding: UTF-16 with BOM
        b.write('c');
        b.write('h');
        b.write('i');
        b.write(0xFF);
        b.write(0xFE);                 // descriptor BOM
        b.write(0x00);
        b.write(0x00);                 // descriptor terminator
        b.write(0xFF);
        b.write(0xFE);                 // text BOM
        b.write(lyrics.getBytes("UTF-16LE"));
        byte[] body = b.toByteArray();

        ByteArrayOutputStream f = new ByteArrayOutputStream();
        f.write('U');
        f.write('S');
        f.write('L');
        f.write('T');
        int sz = body.length;
        if (version == 4) {
            f.write((sz >> 21) & 0x7f);
            f.write((sz >> 14) & 0x7f);
            f.write((sz >> 7) & 0x7f);
            f.write(sz & 0x7f);
        } else {
            f.write((sz >> 24) & 0xff);
            f.write((sz >> 16) & 0xff);
            f.write((sz >> 8) & 0xff);
            f.write(sz & 0xff);
        }
        f.write(0);
        f.write(0);
        f.write(body);
        return f.toByteArray();
    }

    private static String replaceExt(String path, String ext) {
        int dot = path.lastIndexOf('.');
        int slash = path.lastIndexOf('/');
        return (dot > slash ? path.substring(0, dot) : path) + ext;
    }

    private static byte[] readAll(java.io.File f) {
        java.io.FileInputStream in = null;
        try {
            in = new java.io.FileInputStream(f);
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
            return bo.toByteArray();
        } catch (Throwable t) {
            return null;
        } finally {
            if (in != null) {
                try {
                    in.close();
                } catch (Throwable ignored) {
                }
            }
        }
    }

    // ------------------------------------------------------------------ 兜底补全

    /** 给 ID3Data 补 LYRICS / 封面字节；缺哪个补哪个 */
    private static void enrich(Object id3Data, String hash) {
        String json = null;
        byte[] pic = null;
        try {
            json = (String) id3Data.getClass().getMethod("getID3FieldsJson").invoke(id3Data);
        } catch (Throwable ignored) {
        }
        try {
            pic = (byte[]) id3Data.getClass().getMethod("getPicData").invoke(id3Data);
        } catch (Throwable ignored) {
        }

        String h = hash == null ? "" : hash;
        if (h.length() == 0 && json != null) {
            try {
                h = new JSONObject(json).optString("KGHASH", "");
            } catch (Throwable ignored) {
            }
        }
        if (h.length() == 0) {
            log("id3 enrich: no hash, skip");
            return;
        }

        boolean needLyrics = json == null || !json.contains("\"LYRICS\"");
        boolean needPic = pic == null || pic.length == 0;
        if (!needLyrics && !needPic) return;

        JSONObject jo;
        try {
            jo = json != null ? new JSONObject(json) : new JSONObject();
        } catch (Throwable t) {
            log("id3 enrich: bad json: " + t);
            return;
        }

        JSONObject info = null;
        if (needPic || json == null) {
            info = fetchSongInfo(h);
        }
        if (needPic && info != null) {
            String img = info.optString("album_img", "");
            if (img.length() == 0) {
                JSONObject tp = info.optJSONObject("trans_param");
                if (tp != null) img = tp.optString("union_cover", "");
            }
            if (img.length() == 0) img = info.optString("imgUrl", "");
            if (img.length() > 0) {
                img = img.replace("{size}", "400").replace("http://", "https://");
                byte[] b = httpBytes(img, 10000);
                if (b != null && b.length > 1000) {
                    pic = b;
                }
            }
        }

        if (needLyrics) {
            String lrc = fetchLyrics(h);
            if (lrc != null && lrc.length() > 0) {
                try {
                    jo.put("LYRICS", lrc);
                } catch (Throwable ignored) {
                }
            }
        }

        if (json == null) {
            if (info == null) info = fetchSongInfo(h);
            if (info != null) {
                try {
                    String title = info.optString("songName", "");
                    JSONObject tp = info.optJSONObject("trans_param");
                    String suffix = tp != null ? tp.optString("songname_suffix", "") : "";
                    if (suffix != null && suffix.length() > 0 && !title.contains(suffix)) {
                        title = title + suffix;
                    }
                    if (title.length() > 0) jo.put("TITLE", title);
                    String artist = info.optString("author_name", "");
                    if (artist.length() > 0) jo.put("ARTIST", artist);
                } catch (Throwable ignored) {
                }
            }
            try {
                jo.put("KGHASH", h);
            } catch (Throwable ignored) {
            }
        }

        try {
            id3Data.getClass().getMethod("a", String.class).invoke(id3Data, jo.toString());
        } catch (Throwable t) {
            log("id3 enrich set json failed: " + t);
        }
        if (pic != null) {
            try {
                id3Data.getClass().getMethod("b", byte[].class).invoke(id3Data, (Object) pic);
            } catch (Throwable t) {
                log("id3 enrich set pic failed: " + t);
            }
        }
        log("id3 enrich: hash=" + h + " lyrics=" + (needLyrics ? "try" : "had")
                + " cover=" + (pic != null ? pic.length : 0));
    }

    private static String fetchLyrics(String hash) {
        try {
            String s = httpString("https://krcs.kugou.com/search?ver=1&man=yes&client=mobi&keyword=&duration=&hash="
                    + hash, 8000);
            if (s == null) return null;
            JSONObject o = new JSONObject(s);
            JSONArray arr = o.optJSONArray("candidates");
            if (arr == null || arr.length() == 0) return null;
            JSONObject c = arr.optJSONObject(0);
            if (c == null) return null;
            String id = c.optString("id", "");
            String key = c.optString("accesskey", "");
            if (id.length() == 0 || key.length() == 0) return null;
            String d = httpString("https://lyrics.kugou.com/download?ver=1&client=pc&id=" + id
                    + "&accesskey=" + key + "&fmt=lrc&charset=utf8", 8000);
            if (d == null) return null;
            JSONObject o2 = new JSONObject(d);
            String content = o2.optString("content", "");
            if (content.length() == 0) return null;
            byte[] raw = android.util.Base64.decode(content, android.util.Base64.DEFAULT);
            return new String(raw, "UTF-8");
        } catch (Throwable t) {
            log("id3 fetchLyrics failed: " + t);
            return null;
        }
    }

    private static JSONObject fetchSongInfo(String hash) {
        String s = httpString("https://m.kugou.com/app/i/getSongInfo.php?cmd=playInfo&hash=" + hash, 8000);
        if (s == null) return null;
        try {
            return new JSONObject(s);
        } catch (Throwable t) {
            return null;
        }
    }

    private static String httpString(String url, int timeoutMs) {
        byte[] b = httpBytes(url, timeoutMs);
        if (b == null) return null;
        try {
            return new String(b, "UTF-8");
        } catch (Throwable t) {
            return null;
        }
    }

    private static byte[] httpBytes(String url, int timeoutMs) {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setConnectTimeout(timeoutMs);
            c.setReadTimeout(timeoutMs);
            c.setInstanceFollowRedirects(true);
            c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 13)");
            if (c.getResponseCode() != 200) return null;
            InputStream in = c.getInputStream();
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) {
                bo.write(buf, 0, n);
                if (bo.size() > 8 * 1024 * 1024) break;
            }
            in.close();
            return bo.toByteArray();
        } catch (Throwable t) {
            return null;
        } finally {
            if (c != null) {
                try {
                    c.disconnect();
                } catch (Throwable ignored) {
                }
            }
        }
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
