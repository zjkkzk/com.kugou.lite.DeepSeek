package com.kugou.lite.DeepSeek;

/** 玻璃相关开关查询（Kotlin 的 FloatingTabBar 从这读） */
public final class GlassCfg {

    private GlassCfg() {
    }

    /** 液态玻璃材质开关（关掉 → 胶囊走实色兜底 / 透出背后内容） */
    public static boolean isLiquidGlass() {
        return ModConfig.isEnabled(ModConfig.KEY_LIQUID_GLASS);
    }
}
