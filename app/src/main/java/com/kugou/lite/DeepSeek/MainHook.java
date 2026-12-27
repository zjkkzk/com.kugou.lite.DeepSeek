package com.kugou.lite.DeepSeek;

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

        ClassLoader cl = param.getDefaultClassLoader();
        ModConfig.attach(this);
        ModConfig.load();
        int off = 0;
        for (String[] f : ModConfig.FEATURES) if (!ModConfig.isEnabled(f[0])) off++;
        log(Log.INFO, TAG, "config: disabled " + off + "/" + ModConfig.FEATURES.length);

        // 过签（v1.18.6 起有开关，默认开）
        install("SignatureBypass", cl, ModConfig.KEY_SIGNATURE, () -> SignatureBypass.install(this, cl));

        install("AdBlock", cl, ModConfig.KEY_AD_BLOCK, () -> AdBlock.install(this, cl));
        install("VipAutoClaim", cl, ModConfig.KEY_VIP_AUTO, () -> VipAutoClaim.install(this, cl));
        install("DownloadDecrypt", cl, ModConfig.KEY_DOWNLOAD, () -> DownloadDecrypt.install(this, cl));
        install("AiUnlock", cl, ModConfig.KEY_AI, () -> AiUnlock.install(this, cl));
        install("MineDynamicTab", cl, ModConfig.KEY_MINE_DYNAMIC, () -> MineDynamicTab.install(this, cl));
        install("SpeedUp", cl, ModConfig.KEY_SPEEDUP, () -> SpeedUp.install(this, cl));
        install("GuideKill", cl, ModConfig.KEY_GUIDE, () -> GuideKill.install(this, cl));
        install("SettingsTrim", cl, null, () -> SettingsTrim.install(this, cl, ModConfig.isEnabled(ModConfig.KEY_SETTING_TRIM)));
        install("MineTrim", cl, ModConfig.KEY_MINE_TRIM, () -> MineTrim.install(this, cl));
        install("NoFreeEntry", cl, ModConfig.KEY_NO_FREE, () -> NoFreeEntry.install(this, cl));
        install("NoSecondFloor", cl, ModConfig.KEY_SECOND_FLOOR, () -> NoSecondFloor.install(this, cl));
        install("NoFreeListenTab", cl, ModConfig.KEY_FREE_TAB, () -> NoFreeListenTab.install(this, cl));
        install("NoFloatingPlus", cl, ModConfig.KEY_FLOAT_PLUS, () -> NoFloatingPlus.install(this, cl));
        install("NoCards", cl, ModConfig.KEY_NO_CARDS, () -> NoCards.install(this, cl));
        install("SearchBannerTrim", cl, ModConfig.KEY_SEARCH_BANNER, () -> SearchBannerTrim.install(this, cl));
        install("WxShareBridge", cl, ModConfig.KEY_WX_SHARE, () -> WxShareBridge.install(this, cl));
        install("ShareTrim", cl, ModConfig.KEY_SHARE_TRIM, () -> ShareTrim.install(this, cl));
        install("EqUnlock", cl, ModConfig.KEY_EQ, () -> EqUnlock.install(this, cl));
        install("VipPageTrim", cl, ModConfig.KEY_VIP_PAGE, () -> VipPageTrim.install(this, cl));
        install("NoUpdate", cl, ModConfig.KEY_NO_UPDATE, () -> NoUpdate.install(this, cl));
        install("Id3TagWriter", cl, ModConfig.KEY_ID3, () -> Id3TagWriter.install(this, cl));
        install("GlassBar", cl, null, () -> {
            // 悬浮底栏 / 全局液态玻璃 任一开启 → 都要装 Activity.onResume 驱动
            if (ModConfig.isEnabled(ModConfig.KEY_FLOATING_BAR)
                    || ModConfig.isEnabled(ModConfig.KEY_GLOBAL_GLASS)) {
                GlassBar.install(this, cl);
            }
        });
        install("GlobalGlass", cl, ModConfig.KEY_GLOBAL_GLASS, () -> GlobalGlass.install(this, cl));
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
        try {
            action.run();
        } catch (Throwable t) {
            log(Log.ERROR, TAG, name + " install failed", t);
        }
    }
}
