package com.kugou.lite.DeepSeek;

import android.os.SystemClock;
import android.util.Log;

import io.github.libxposed.api.XposedModule;
import io.github.libxposed.api.XposedModuleInterface;

/**
 * 酷狗概念版模块 · 入口
 *
 * 作用域：com.kugou.android.lite（酷狗概念版 5.3.4，versionCode 11640）
 * 当前功能：过签（签名伪装 + 校验绕过）+ 各功能按 ModConfig 开关安装
 *
 * v1.17.0：除 SettingsEntry（设置页模块入口，常显，挂在 SettingsTrim 里）外，
 * 其余功能均在 onPackageLoaded 时读 litemod_switches.conf，开关关闭的直接不 install。
 * v1.18.6：过签（SignatureBypass）也加了开关 KEY_SIGNATURE（默认开；关掉 = 不装过签，重签包会闪退）。
 * v1.20.0：
 *   ① 冷启动优化 —— onPackageLoaded 只同步装「启动链必须最先到位」的几个（过签 / 去广告 /
 *      自动领取 / 启动加速 / 去引导 / 玻璃驱动 / DexKit 探针），其余 18 个功能交给
 *      {@link DeferredInit}：等 Application.onCreate 之后在后台线程逐个 install，不堵主线程。
 *   ② 接入统一 DexKit 预加载 —— {@link DexKitPreload}：首次启动（或宿主版本变化）弹进度弹窗，
 *      后台跑 DexKit 类名匹配 → 写缓存 → 重启宿主；之后启动直接读缓存。
 */
public class MainHook extends XposedModule {

    public static final String TAG = "[com.kugou.lite.DeepSeek]";
    private static final String TARGET = "com.kugou.android.lite";
    /** 当前进程名（onModuleLoaded 时写入） */
    public static volatile String PROCESS = "";

    private volatile boolean installed = false;

    @Override
    public void onModuleLoaded(XposedModuleInterface.ModuleLoadedParam param) {
        PROCESS = param.getProcessName();
        log(Log.INFO, TAG, "module loaded, process=" + param.getProcessName());
    }

    @Override
    public void onPackageLoaded(XposedModuleInterface.PackageLoadedParam param) {
        if (!TARGET.equals(param.getPackageName())) return;
        if (installed) return;
        installed = true;

        final long t0 = SystemClock.elapsedRealtime();
        final ClassLoader cl = param.getDefaultClassLoader();
        ModConfig.attach(this);
        ModConfig.load();
        int off = 0;
        for (String[] f : ModConfig.FEATURES) if (!ModConfig.isEnabled(f[0])) off++;
        log(Log.INFO, TAG, "config: disabled " + off + "/" + ModConfig.FEATURES.length);

        // ---- 同步阶段（v1.20.0 冷启动优化）：只装启动链上必须最先到位的 hook ----
        // 过签（v1.18.6 起有开关，默认开）
        install("SignatureBypass", cl, ModConfig.KEY_SIGNATURE, () -> SignatureBypass.install(this, cl));
        // 广告 SDK 的 init 在 Application.onCreate 里调 → 必须同步
        install("AdBlock", cl, ModConfig.KEY_AD_BLOCK, () -> AdBlock.install(this, cl));
        // hook Application.onCreate 领会员 → 必须同步
        install("VipAutoClaim", cl, ModConfig.KEY_VIP_AUTO, () -> VipAutoClaim.install(this, cl));
        // 启动页 / 500ms 延迟 / 启动广告配置 → 必须同步
        install("SpeedUp", cl, ModConfig.KEY_SPEEDUP, () -> SpeedUp.install(this, cl));
        // 主界面首次引导 → MediaActivity 很快创建，同步装
        install("GuideKill", cl, ModConfig.KEY_GUIDE, () -> GuideKill.install(this, cl));
        // 玻璃驱动：只挂 Activity.onResume（轻量钩子，真正工作在 handler tick 里）
        install("GlassBar", cl, null, () -> {
            if (ModConfig.isEnabled(ModConfig.KEY_FLOATING_BAR)
                    || ModConfig.isEnabled(ModConfig.KEY_GLOBAL_GLASS)) {
                GlassBar.install(this, cl);
            }
        });
        // DexKit 预加载：只挂 Activity.onResume 探针（缓存命中即跳过，不跑 DexKit）
        install("DexKitPreload", cl, ModConfig.KEY_DEXKIT, () -> DexKitPreload.install(this, cl));

        long syncMs = SystemClock.elapsedRealtime() - t0;
        log(Log.INFO, TAG, "sync phase done in " + syncMs + " ms -> deferred phase on background thread");

        // ---- 延迟阶段：其余 18 个功能在 Application.onCreate 之后的后台线程里装 ----
        DeferredInit.schedule(this, cl);
    }

    /**
     * 按开关安装单个功能。
     * key == null → 无条件安装；key 对应开关 false → 跳过。
     */
    private void install(String name, ClassLoader cl, String key, Runnable action) {
        if (key != null && !ModConfig.isEnabled(key)) {
            log(Log.INFO, TAG, name + " disabled by ModConfig, skip");
            return;
        }
        long t = SystemClock.elapsedRealtime();
        try {
            action.run();
        } catch (Throwable t2) {
            log(Log.ERROR, TAG, name + " install failed", t2);
        }
        long cost = SystemClock.elapsedRealtime() - t;
        if (cost >= 5) log(Log.INFO, TAG, name + " installed in " + cost + " ms");
    }
}
