package com.kugou.lite.DeepSeek;

import android.util.Log;

import java.lang.reflect.Method;

import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModule;

/**
 * 酷狗概念版 5.3.4 去广告。
 *
 * 规则表 [类名, 方法名, 参数个数(-1=任意), 返回类型]：
 *   0 = 跳过（void / 返回 null）
 *   1 = 返回 true
 *   2 = 返回 false
 *
 * 覆盖 5.3.21 全去广告那套（ads.a 九开关 / 评论区 / 发现页两卡 / GDT / TME / TTA）的 5.3.4 坐标。
 */
public final class AdBlock {

    private static final String TAG = MainHook.TAG;

    private static final int SKIP = 0;
    private static final int TRUE = 1;
    private static final int FALSE = 2;

    private static final Object[][] RULES = {
            // ---- 核心九个广告位开关：true = 屏蔽该广告位 ----
            {"com.kugou.android.ads.a", "c", 0, TRUE},
            {"com.kugou.android.ads.a", "d", 0, TRUE},
            {"com.kugou.android.ads.a", "e", 0, TRUE},
            {"com.kugou.android.ads.a", "f", 0, TRUE},
            {"com.kugou.android.ads.a", "g", 0, TRUE},
            {"com.kugou.android.ads.a", "h", 0, TRUE},
            {"com.kugou.android.ads.a", "i", 0, TRUE},
            {"com.kugou.android.ads.a", "j", 0, TRUE},
            {"com.kugou.android.ads.a", "k", 0, TRUE},

            // ---- 评论区广告：og(CommentAdBean) 是广告 bean 进列表的唯一出口 ----
            {"com.kugou.android.app.player.comment.CommentADFragment", "og", 1, SKIP},

            // ---- 发现页两个独立广告位 ----
            {"com.kugou.android.app.home.ad.SelfRenderAdDelegate", "m", 1, SKIP},
            {"com.kugou.android.app.home.ad.DiscoveryFreeModeAdDelegate", "j", 0, SKIP},

            // ---- 优量汇 GDT ----
            {"com.qq.e.comm.managers.GDTADManager", "initWith", -1, FALSE},
            {"com.qq.e.comm.managers.GDTADManager", "isInitialized", 0, FALSE},

            // ---- 穿山甲 TT ----
            {"com.bytedance.sdk.openadsdk.TTAdSdk", "init", -1, FALSE},

            // ---- 酷狗 ads 管理器 ----
            {"com.kugou.android.ads.q", "init", 0, SKIP},
            {"com.kugou.android.ads.q", "e", 0, SKIP},
            {"com.kugou.android.ads.q", "f", 0, SKIP},
            {"com.kugou.android.ads.q", "g", 1, SKIP},
            {"com.kugou.android.ads.q", "l", 1, SKIP},
            {"com.kugou.android.ads.q", "m", 1, SKIP},
            {"com.kugou.android.ads.q", "n", 3, SKIP},
            {"com.kugou.android.ads.q", "onLogin", 0, SKIP},

            // ---- TME 广告 SDK ----
            {"com.tencentmusic.ad.TMEAds", "init", -1, SKIP},
            {"com.tencentmusic.ad.TMEAdsContentProvider", "onCreate", 0, TRUE},
            {"com.tencentmusic.ad.core.a", "a", 0, SKIP},
            {"com.tencentmusic.ad.core.a", "w", 0, FALSE},
            {"com.tencentmusic.ad.core.a", "x", 0, FALSE},

            // ---- 酷狗 TME 协议层 ----
            {"com.kugou.android.app.ads.tme.c", "a", 0, SKIP},
            {"com.kugou.android.app.ads.tme.TmeAdProtocolBase", "b", 0, SKIP},
            {"com.kugou.android.app.ads.tme.g", "g", 0, TRUE},
            {"com.kugou.android.app.ads.tme.mask.TmeMaskAdProtocol", "D", -1, SKIP},
            {"com.kugou.android.app.ads.tme.mask.TmeMaskAdProtocol", "M", -1, SKIP},
            {"com.kugou.android.app.ads.tme.mask.TmeMaskAdProtocol", "L", -1, SKIP},
            {"com.kugou.android.app.ads.tme.mask.TmeMaskAdProtocol", "j", -1, SKIP},
            {"com.kugou.android.app.ads.tme.mask.TmeMaskAdProtocol", "s", -1, SKIP},
            {"com.kugou.android.app.ads.tme.selfrender.TmeSelfRenderAdProtocol", "l", -1, SKIP},
            {"com.kugou.android.app.ads.tme.selfrender.TmeSelfRenderAdProtocol", "m", -1, SKIP},
            {"com.kugou.android.app.ads.tme.selfrender.TmeSelfRenderAdProtocol", "A", -1, SKIP},
            {"com.kugou.android.app.ads.tme.selfrender.TmeSelfRenderAdUtil$Companion", "startPreloadAd", 0, SKIP},

            // ---- TME 广告控件 ----
            {"com.tencentmusic.ad.integration.nativead.TMENativeAD", "loadAd", -1, SKIP},
            {"com.tencentmusic.ad.integration.rewardvideo.TMERewardVideoAD", "loadAD", 0, SKIP},
            {"com.tencentmusic.ad.integration.operationsplash.preload.TMEOperationSplashPreloader", "execute", 0, SKIP},
    };

    private static XposedModule sXposed;

    private AdBlock() {}

    public static void install(XposedModule xposed, ClassLoader cl) {
        sXposed = xposed;
        int ok = 0, miss = 0;
        for (Object[] r : RULES) {
            String clsName = (String) r[0];
            String method = (String) r[1];
            int argc = (Integer) r[2];
            int ret = (Integer) r[3];
            try {
                Class<?> cls = Class.forName(clsName, false, cl);
                int n = 0;
                for (Method m : cls.getDeclaredMethods()) {
                    if (!m.getName().equals(method)) continue;
                    if (argc >= 0 && m.getParameterCount() != argc) continue;
                    try {
                        xposed.hook(m)
                                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                                .intercept(chain -> {
                                    if (ret == TRUE) return Boolean.TRUE;
                                    if (ret == FALSE) return Boolean.FALSE;
                                    return null;
                                });
                        n++;
                    } catch (Throwable t) {
                        log("hook " + clsName + "." + method + " failed: " + t);
                    }
                }
                if (n > 0) ok += n;
                else {
                    miss++;
                    log("missing: " + clsName + "->" + method + "(" + argc + ")");
                }
            } catch (Throwable t) {
                miss++;
                log("class missing: " + clsName + " (" + t + ")");
            }
        }
        log("adblock install done: hooks=" + ok + " missed=" + miss);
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
