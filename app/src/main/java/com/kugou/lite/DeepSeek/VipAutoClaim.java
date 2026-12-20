package com.kugou.lite.DeepSeek;

import android.app.Application;
import android.content.Context;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.widget.Toast;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.lang.reflect.Method;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;

import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModule;

/**
 * 酷狗概念版 5.3.4 自动领取会员（模块版）。
 *
 * 流程（沿用 5.3.21 实机通过的「零判断 + 双通道升级」）：
 *   Application.onCreate 后起线程 → 等登录（y.d 里出现 userid）→
 *   POST receive_vip_listen_song（无本地判断，靠服务端 131001 判重）→
 *   status==1 或 error_code==131001 → POST upgrade_vip_reward(kugouid, ad_type=1) →
 *   Toast 提示。
 * 签名不手写：反射 com.kugou.common.network.y.d(Map,String) 注入公共参数并算 signature。
 */
public final class VipAutoClaim {

    private static final String TAG = MainHook.TAG;
    private static final String TARGET = "com.kugou.android.lite";
    private static final String BASE = "https://gateway.kugou.com";
    private static final String PATH_RECEIVE = "/youth/v1/recharge/receive_vip_listen_song";
    private static final String PATH_UPGRADE = "/youth/v1/listen_song/upgrade_vip_reward";
    private static final String PATH_REPORT = "/youth/v2/report/listen_song";
    private static final long MIX_SONG_ID = 666075191L;
    private static final int EC_ALREADY = 131001;
    private static final int EC_NO_RECORD = 130011;

    private static final String SP = "kg_litemod_claim";
    private static final String KEY_DATE = "last_claim_date";

    private static XposedModule sXposed;
    private static ClassLoader sCl;
    private static volatile boolean sStarted = false;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private VipAutoClaim() {}

    public static void install(XposedModule xposed, ClassLoader cl) {
        sXposed = xposed;
        sCl = cl;
        try {
            Method onCreate = Application.class.getDeclaredMethod("onCreate");
            xposed.hook(onCreate)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(chain -> {
                        Object r = chain.proceed();
                        try {
                            Object self = chain.getThisObject();
                            if (self instanceof Context) start((Context) self);
                        } catch (Throwable t) {
                            log("start failed: " + t);
                        }
                        return r;
                    });
        } catch (Throwable t) {
            log("hook Application.onCreate failed: " + t);
        }
    }

    private static void start(Context ctx) {
        if (!TARGET.equals(MainHook.PROCESS)) return;
        if (sStarted) return;
        sStarted = true;
        final Context app = ctx.getApplicationContext() != null ? ctx.getApplicationContext() : ctx;
        Thread t = new Thread(() -> run(app), "kg-vip-claim");
        t.setDaemon(true);
        t.start();
    }

    private static void run(Context ctx) {
        try {
            if (isClaimedToday(ctx)) {
                log("vip claim: local mark says claimed today, skip");
                return;
            }
            // 等登录（未登录时 y.d 不会塞 userid/token）
            LinkedHashMap<String, String> probe = new LinkedHashMap<>();
            for (int i = 0; i < 60; i++) {
                if (fillParams(probe, "")) {
                    String uid = probe.get("userid");
                    if (uid != null && !"0".equals(uid) && probe.get("token") != null
                            && !probe.get("token").isEmpty()) {
                        break;
                    }
                }
                Thread.sleep(5000);
            }
            String uid = probe.get("userid");
            if (uid == null || "0".equals(uid)) {
                log("vip claim: not logged in after wait, give up");
                return;
            }
            Thread.sleep(3000);

            // 1) 领取畅听 VIP
            JsonResult r = post(PATH_RECEIVE, new LinkedHashMap<>(), "");
            log("vip claim receive: " + r);
            boolean claimed = r.status == 1 || r.code == EC_ALREADY;

            if (!claimed && r.code == EC_NO_RECORD) {
                // 今日还没听歌记录：先上报一首，再领
                JsonResult rep = post(PATH_REPORT, new LinkedHashMap<>(),
                        "{\"mixsongid\":" + MIX_SONG_ID + "}");
                log("vip claim report listen: " + rep);
                Thread.sleep(2500);
                r = post(PATH_RECEIVE, new LinkedHashMap<>(), "");
                log("vip claim receive(2): " + r);
                claimed = r.status == 1 || r.code == EC_ALREADY;
            }
            if (!claimed) {
                log("vip claim: receive failed, give up: " + r);
                return;
            }

            // 2) 升级概念 VIP（领取成功或今日已领都试）
            LinkedHashMap<String, String> um = new LinkedHashMap<>();
            um.put("kugouid", uid);
            um.put("ad_type", "1");
            JsonResult up = post(PATH_UPGRADE, um, "");
            log("vip claim upgrade: " + up);

            markClaimed(ctx);
            toast(ctx, up.status == 1 ? "已领取今日会员 + 概念VIP升级" : "已领取今日会员");
        } catch (Throwable t) {
            log("vip claim thread error: " + t);
        }
    }

    // ---------------------------------------------------------------- params / http

    private static boolean fillParams(Map<String, String> map, String body) {
        try {
            Class<?> y = Class.forName("com.kugou.common.network.y", false, sCl);
            Method d = y.getDeclaredMethod("d", Map.class, String.class);
            d.invoke(null, map, body);
            return true;
        } catch (Throwable t) {
            log("vip claim fillParams failed: " + t);
            return false;
        }
    }

    private static JsonResult post(String path, LinkedHashMap<String, String> map, String body) {
        if (!fillParams(map, body)) return new JsonResult(0, -1, "params fail");
        StringBuilder q = new StringBuilder();
        for (Map.Entry<String, String> e : map.entrySet()) {
            if (q.length() > 0) q.append('&');
            q.append(enc(e.getKey())).append('=').append(enc(e.getValue() == null ? "" : e.getValue()));
        }
        String full = BASE + path + (q.length() > 0 ? "?" + q : "");
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(full).openConnection();
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(10000);
            conn.setReadTimeout(15000);
            String ua = "Android" + Build.VERSION.RELEASE.replace(".", "")
                    + "-" + map.get("clientver") + "-" + map.get("appid")
                    + "-0-ReportPlaySongToServerProtocol";
            conn.setRequestProperty("User-Agent", ua);
            String token = map.get("token");
            if (token != null && !token.isEmpty()) {
                conn.setRequestProperty("Cookie", "token=" + token
                        + "; userid=" + map.get("userid")
                        + "; dfid=" + map.get("dfid")
                        + "; KUGOU_API_MID=" + map.get("mid"));
            }
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            byte[] payload = (body == null ? "" : body).getBytes(StandardCharsets.UTF_8);
            try (OutputStream os = conn.getOutputStream()) {
                os.write(payload);
            }
            int code = conn.getResponseCode();
            InputStream is = (code >= 200 && code < 300) ? conn.getInputStream() : conn.getErrorStream();
            String resp = readAll(is);
            if (resp == null) resp = "";
            JSONObject j = new JSONObject(resp);
            return new JsonResult(j.optInt("status"), j.optInt("error_code"), j.optString("error_msg"));
        } catch (Throwable t) {
            log("vip claim http error(" + path + "): " + t);
            return new JsonResult(0, -1, "http error: " + t);
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private static String readAll(InputStream is) {
        if (is == null) return null;
        StringBuilder sb = new StringBuilder();
        try (BufferedReader br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
            String line;
            while ((line = br.readLine()) != null) sb.append(line);
        } catch (Throwable ignored) {
        }
        return sb.toString();
    }

    private static String enc(String s) {
        try {
            return URLEncoder.encode(s, "UTF-8");
        } catch (Throwable t) {
            return s;
        }
    }

    // ---------------------------------------------------------------- local mark / toast

    private static String today() {
        SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
        sdf.setTimeZone(TimeZone.getTimeZone("Asia/Shanghai"));
        return sdf.format(new Date());
    }

    private static boolean isClaimedToday(Context ctx) {
        try {
            return today().equals(ctx.getSharedPreferences(SP, Context.MODE_PRIVATE).getString(KEY_DATE, ""));
        } catch (Throwable t) {
            return false;
        }
    }

    private static void markClaimed(Context ctx) {
        try {
            ctx.getSharedPreferences(SP, Context.MODE_PRIVATE).edit().putString(KEY_DATE, today()).apply();
        } catch (Throwable ignored) {
        }
    }

    private static void toast(Context ctx, String msg) {
        try {
            MAIN.post(() -> {
                try {
                    Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show();
                } catch (Throwable ignored) {
                }
            });
        } catch (Throwable ignored) {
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

    private static final class JsonResult {
        final int status;
        final int code;
        final String msg;

        JsonResult(int status, int code, String msg) {
            this.status = status;
            this.code = code;
            this.msg = msg;
        }

        @Override
        public String toString() {
            return "status=" + status + " code=" + code + " msg=" + msg;
        }
    }
}
