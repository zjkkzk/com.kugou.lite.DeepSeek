package com.kugou.lite.DeepSeek;

import android.app.Activity;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.View;

import com.kugou.lite.DeepSeek.glass.FloatingTabBar;

import java.lang.ref.WeakReference;

import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModule;

/**
 * 液态玻璃悬浮底栏（5.3.4 适配）驱动。
 *
 * KuGouLiteModule 原本没有 UiCleaner 扫描循环，这里补一个最小驱动：
 * - hook Activity.onResume 记下当前 Activity；
 * - 主线程 Handler 每 500ms 轮询：未改造 → FloatingTabBar.ensure(activity, decor)；
 *   已改造 → 每 4s FloatingTabBar.verify()（自愈）；开关关闭 → restore()。
 * 具体改造（fm2 底板内缩 16dp、62dp 半高胶囊、隐藏 fm1/fm3 实心底、LiquidGlass 挂 fm2、
 * 显隐目标 fx4）都在 FloatingTabBar.applyTo534 里，与 KuGouLitePlus-bldf1 v1.3.14 同款。
 */
public final class GlassBar {

    private static final String TAG = MainHook.TAG;

    private static volatile boolean installed;
    private static volatile WeakReference<Activity> curAct = new WeakReference<>(null);
    private static Handler handler;
    private static long lastTick;
    private static int failStreak;

    private GlassBar() {
    }

    public static void install(XposedModule xposed, ClassLoader cl) {
        if (installed) return;
        installed = true;
        try {
            Class<?> act = Class.forName("android.app.Activity", false, cl);
            xposed.hook(act.getDeclaredMethod("onResume"))
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(chain -> {
                        Object r = chain.proceed();
                        try {
                            Object self = chain.getThisObject();
                            if (self instanceof Activity) {
                                curAct = new WeakReference<>((Activity) self);
                                start();
                            }
                        } catch (Throwable ignored) {
                        }
                        return r;
                    });
            GlassLog.log("GlassBar: hook Activity.onResume 已安装");
        } catch (Throwable t) {
            GlassLog.log("GlassBar: hook 失败 " + t);
        }
    }

    private static void start() {
        if (handler != null) return;
        handler = new Handler(Looper.getMainLooper());
        handler.postDelayed(GlassBar::tick, 300L);
    }

    private static void tick() {
        Handler h = handler;
        if (h == null) return;
        try {
            Activity act = curAct.get();
            if (act != null && !act.isFinishing() && !act.isDestroyed()) {
                View decor = act.getWindow().getDecorView();
                long now = SystemClock.uptimeMillis();
                boolean applied = FloatingTabBar.INSTANCE.isApplied();
                long gap = applied ? 4000L : 500L;
                if (now - lastTick >= gap) {
                    lastTick = now;
                    if (ModConfig.isEnabled(ModConfig.KEY_FLOATING_BAR)) {
                        if (applied) FloatingTabBar.INSTANCE.verify();
                        else FloatingTabBar.INSTANCE.ensure(act, decor);
                    } else if (applied) {
                        FloatingTabBar.INSTANCE.restore();
                    }
                }
            }
            failStreak = 0;
        } catch (Throwable t) {
            if (failStreak++ < 3) GlassLog.log("GlassBar tick 异常: " + t);
        }
        h.postDelayed(GlassBar::tick, 500L);
    }
}
