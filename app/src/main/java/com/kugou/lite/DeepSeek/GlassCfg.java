package com.kugou.lite.DeepSeek;

/** 玻璃相关开关查询（Kotlin 的 FloatingTabBar / 全局玻璃从这读） */
public final class GlassCfg {

    private GlassCfg() {
    }

    /** 液态玻璃材质开关（关掉 → 胶囊走实色兜底 / 透出背后内容） */
    public static boolean isLiquidGlass() {
        return ModConfig.isEnabled(ModConfig.KEY_LIQUID_GLASS);
    }

    /** 全局液态玻璃风格开关（v1.19.0：底图 + 顶栏 / 搜索框 / 面板 全站玻璃化） */
    public static boolean isGlobalGlass() {
        return ModConfig.isEnabled(ModConfig.KEY_GLOBAL_GLASS);
    }
}
