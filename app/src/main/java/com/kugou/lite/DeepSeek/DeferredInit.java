package com.kugou.lite.DeepSeek;

import android.os.SystemClock;
import android.util.Log;

import java.lang.reflect.Method;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModule;

/**
 * 后台延迟装配（v1.20.0 冷启动优化）。
 *
 * onPackageLoaded 只同步装启动链必须最先到位的几个（过签 / 去广告 / 自动领取 / 启动加速 / 去引导 / 玻璃驱动 / DexKit 探针）；
 * 其余 18 个功能（每个都要 Class.forName 宿主类 + 反射找字段方法）全部放这里：
 *   · hook Application.onCreate 当「应用主路径已开始」信号；
 *   · 新线程等信号（最多 1.5s 超时兜底）→ 低优先级后台线程逐个 install；
 *   · 每个功能记录安装耗时，一眼看出哪个是耗时大户。
 * 这样冷启动主线程不再被 20+ 次宿主类加载堵住。
 */
final class DeferredInit {

    private static final String TAG = MainHook.TAG;
    private static final long WAIT_APP_CREATE_MS = 1500L;

    private static final CountDownLatch APP_CREATED = new CountDownLatch(1);
    private static volatile boolean sScheduled;

    private DeferredInit() {}

    static void schedule(final XposedModule xposed, final ClassLoader cl) {
        if (sScheduled) return;
        sScheduled = true;

        // 信号：Application.onCreate 完成（hook 不到也没关系，下面 await 有超时兜底）
        try {
            Class<?> app = Class.forName("android.app.Application", false, cl);
            Method onCreate = app.getDeclaredMethod("onCreate");
            xposed.hook(onCreate)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(chain -> {
                        Object r = chain.proceed();
                        try {
                            APP_CREATED.countDown();
                        } catch (Throwable ignored) {
                        }
                        return r;
                    });
        } catch (Throwable t) {
            log(xposed, "hook Application.onCreate failed: " + t);
        }

        Thread th = new Thread(() -> {
            try {
                boolean onTime = APP_CREATED.await(WAIT_APP_CREATE_MS, TimeUnit.MILLISECONDS);
                log(xposed, "deferred init start ("
                        + (onTime ? "after Application.onCreate" : ("timeout " + WAIT_APP_CREATE_MS + "ms"))
                        + ")");
                Thread.sleep(30);
            } catch (Throwable ignored) {
            }
            long t0 = SystemClock.elapsedRealtime();
            installAll(xposed, cl);
            log(xposed, "deferred init done: " + (SystemClock.elapsedRealtime() - t0) + " ms");
        }, "kgmod-deferred-init");
        th.setDaemon(true);
        th.setPriority(Thread.NORM_PRIORITY - 1);
        th.start();
    }

    private static void installAll(XposedModule xposed, ClassLoader cl) {
        install(xposed, "DownloadDecrypt", ModConfig.KEY_DOWNLOAD, () -> DownloadDecrypt.install(xposed, cl));
        install(xposed, "AiUnlock", ModConfig.KEY_AI, () -> AiUnlock.install(xposed, cl));
        install(xposed, "MineDynamicTab", ModConfig.KEY_MINE_DYNAMIC, () -> MineDynamicTab.install(xposed, cl));
        // key=null：设置页入口常显，settingstrim 关也只关精简、不关入口
        install(xposed, "SettingsTrim", null,
                () -> SettingsTrim.install(xposed, cl, ModConfig.isEnabled(ModConfig.KEY_SETTING_TRIM)));
        install(xposed, "MineTrim", ModConfig.KEY_MINE_TRIM, () -> MineTrim.install(xposed, cl));
        install(xposed, "NoFreeEntry", ModConfig.KEY_NO_FREE, () -> NoFreeEntry.install(xposed, cl));
        install(xposed, "NoSecondFloor", ModConfig.KEY_SECOND_FLOOR, () -> NoSecondFloor.install(xposed, cl));
        install(xposed, "NoFreeListenTab", ModConfig.KEY_FREE_TAB, () -> NoFreeListenTab.install(xposed, cl));
        install(xposed, "NoFloatingPlus", ModConfig.KEY_FLOAT_PLUS, () -> NoFloatingPlus.install(xposed, cl));
        install(xposed, "NoCards", ModConfig.KEY_NO_CARDS, () -> NoCards.install(xposed, cl));
        install(xposed, "SearchBannerTrim", ModConfig.KEY_SEARCH_BANNER, () -> SearchBannerTrim.install(xposed, cl));
        install(xposed, "WxShareBridge", ModConfig.KEY_WX_SHARE, () -> WxShareBridge.install(xposed, cl));
        install(xposed, "ShareTrim", ModConfig.KEY_SHARE_TRIM, () -> ShareTrim.install(xposed, cl));
        install(xposed, "EqUnlock", ModConfig.KEY_EQ, () -> EqUnlock.install(xposed, cl));
        install(xposed, "VipPageTrim", ModConfig.KEY_VIP_PAGE, () -> VipPageTrim.install(xposed, cl));
        install(xposed, "NoUpdate", ModConfig.KEY_NO_UPDATE, () -> NoUpdate.install(xposed, cl));
        install(xposed, "Id3TagWriter", ModConfig.KEY_ID3, () -> Id3TagWriter.install(xposed, cl));
        install(xposed, "GlobalGlass", ModConfig.KEY_GLOBAL_GLASS, () -> GlobalGlass.install(xposed, cl));
    }

    /** 与 MainHook.install 同一套开关判断 + 异常吞掉，额外记耗时 */
    private static void install(XposedModule xposed, String name, String key, Runnable action) {
        if (key != null && !ModConfig.isEnabled(key)) {
            log(xposed, "deferred " + name + " disabled by ModConfig, skip");
            return;
        }
        long t = SystemClock.elapsedRealtime();
        try {
            action.run();
        } catch (Throwable e) {
            log(xposed, "deferred " + name + " install failed: " + e);
        }
        long cost = SystemClock.elapsedRealtime() - t;
        if (cost >= 3) log(xposed, "deferred " + name + " installed in " + cost + " ms");
    }

    private static void log(XposedModule x, String msg) {
        try {
            if (x != null) x.log(Log.INFO, TAG, msg);
        } catch (Throwable ignored) {
        }
        try {
            Log.i(TAG, msg);
        } catch (Throwable ignored) {
        }
    }
}
