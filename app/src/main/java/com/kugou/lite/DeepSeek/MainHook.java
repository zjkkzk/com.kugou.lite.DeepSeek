package com.kugou.lite.DeepSeek;

import android.util.Log;

import io.github.libxposed.api.XposedModule;
import io.github.libxposed.api.XposedModuleInterface;

/**
 * 酷狗概念版模块 · 入口
 *
 * 作用域：com.kugou.android.lite（酷狗概念版 5.3.4，versionCode 11640）
 * 当前功能：过签（签名伪装 + 校验绕过）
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
        try {
            SignatureBypass.install(this, cl);
        } catch (Throwable t) {
            log(Log.ERROR, TAG, "SignatureBypass install failed", t);
        }
        try {
            AdBlock.install(this, cl);
        } catch (Throwable t) {
            log(Log.ERROR, TAG, "AdBlock install failed", t);
        }
        try {
            VipAutoClaim.install(this, cl);
        } catch (Throwable t) {
            log(Log.ERROR, TAG, "VipAutoClaim install failed", t);
        }
        try {
            DownloadDecrypt.install(this, cl);
        } catch (Throwable t) {
            log(Log.ERROR, TAG, "DownloadDecrypt install failed", t);
        }
        try {
            AiUnlock.install(this, cl);
        } catch (Throwable t) {
            log(Log.ERROR, TAG, "AiUnlock install failed", t);
        }
        try {
            MineDynamicTab.install(this, cl);
        } catch (Throwable t) {
            log(Log.ERROR, TAG, "MineDynamicTab install failed", t);
        }
        try {
            SpeedUp.install(this, cl);
        } catch (Throwable t) {
            log(Log.ERROR, TAG, "SpeedUp install failed", t);
        }
        try {
            GuideKill.install(this, cl);
        } catch (Throwable t) {
            log(Log.ERROR, TAG, "GuideKill install failed", t);
        }
        try {
            SettingsTrim.install(this, cl);
        } catch (Throwable t) {
            log(Log.ERROR, TAG, "SettingsTrim install failed", t);
        }
        try {
            MineTrim.install(this, cl);
        } catch (Throwable t) {
            log(Log.ERROR, TAG, "MineTrim install failed", t);
        }
        try {
            NoFreeEntry.install(this, cl);
        } catch (Throwable t) {
            log(Log.ERROR, TAG, "NoFreeEntry install failed", t);
        }
        try {
            NoSecondFloor.install(this, cl);
        } catch (Throwable t) {
            log(Log.ERROR, TAG, "NoSecondFloor install failed", t);
        }
        try {
            NoFreeListenTab.install(this, cl);
        } catch (Throwable t) {
            log(Log.ERROR, TAG, "NoFreeListenTab install failed", t);
        }
        try {
            NoFloatingPlus.install(this, cl);
        } catch (Throwable t) {
            log(Log.ERROR, TAG, "NoFloatingPlus install failed", t);
        }
        try {
            NoCards.install(this, cl);
        } catch (Throwable t) {
            log(Log.ERROR, TAG, "NoCards install failed", t);
        }
        try {
            SearchBannerTrim.install(this, cl);
        } catch (Throwable t) {
            log(Log.ERROR, TAG, "SearchBannerTrim install failed", t);
        }
        try {
            WxShareBridge.install(this, cl);
        } catch (Throwable t) {
            log(Log.ERROR, TAG, "WxShareBridge install failed", t);
        }
        try {
            ShareTrim.install(this, cl);
        } catch (Throwable t) {
            log(Log.ERROR, TAG, "ShareTrim install failed", t);
        }
        try {
            EqUnlock.install(this, cl);
        } catch (Throwable t) {
            log(Log.ERROR, TAG, "EqUnlock install failed", t);
        }
        try {
            VipPageTrim.install(this, cl);
        } catch (Throwable t) {
            log(Log.ERROR, TAG, "VipPageTrim install failed", t);
        }
        try {
            NoUpdate.install(this, cl);
        } catch (Throwable t) {
            log(Log.ERROR, TAG, "NoUpdate install failed", t);
        }
        try {
            Id3TagWriter.install(this, cl);
        } catch (Throwable t) {
            log(Log.ERROR, TAG, "Id3TagWriter install failed", t);
        }
    }
}
