package com.kugou.lite.DeepSeek;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.widget.FrameLayout;

/**
 * 液态玻璃底图（v1.18.5 起：功能开关页面；v1.19.0 起：全局玻璃底图也用这一块）。
 *
 * LiquidGlass 只负责「录下 target 的画面 → 模糊 / 折射 / 色散 / 染色」，
 * 它自己不会凭空造背景。所以在玻璃后面得有一块有内容的画布可折射：
 * 这里画 浅色线性渐变 + 4 团柔光斑（蓝 / 紫 / 青 / 暖橙），
 * 玻璃卡片 / 顶栏 / 底栏 / 搜索框 / 面板都把它当 target。
 *
 * 深色模式（v1.19.0）：同一套构图换深色底 + 低饱和光斑，避免夜里刺眼。
 *
 * 同时它是个 ViewGroup（extends FrameLayout），满足 LiquidGlass.init(target: ViewGroup) 的签名。
 */
public final class GlassBackdrop extends FrameLayout {

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

    public GlassBackdrop(Context context) {
        super(context);
        setWillNotDraw(false);
    }

    private boolean isDark() {
        try {
            return (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                    == Configuration.UI_MODE_NIGHT_YES;
        } catch (Throwable t) {
            return false;
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float w = getWidth();
        float h = getHeight();
        if (w <= 0 || h <= 0) return;

        if (isDark()) {
            // 深色：深蓝黑斜向渐变 + 低饱和光斑
            paint.setShader(new LinearGradient(0f, 0f, w, h,
                    new int[]{0xFF0B1220, 0xFF111A2E, 0xFF0E1A2B, 0xFF17132A},
                    new float[]{0f, 0.36f, 0.72f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawRect(0f, 0f, w, h, paint);

            blob(canvas, w * 0.16f, h * 0.10f, w * 0.62f, 0x663A5DA8);
            blob(canvas, w * 0.86f, h * 0.22f, w * 0.58f, 0x665B47A8);
            blob(canvas, w * 0.24f, h * 0.60f, w * 0.66f, 0x552B4E8C);
            blob(canvas, w * 0.88f, h * 0.86f, w * 0.60f, 0x557A4A28);
        } else {
            // 浅色：四段浅色斜向渐变
            paint.setShader(new LinearGradient(0f, 0f, w, h,
                    new int[]{0xFFE7F0FF, 0xFFF8FAFE, 0xFFE6F1FE, 0xFFF2EFFF},
                    new float[]{0f, 0.36f, 0.72f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawRect(0f, 0f, w, h, paint);

            // 柔光斑（中心有色 → 边缘全透明）
            blob(canvas, w * 0.16f, h * 0.10f, w * 0.62f, 0x8C8FBEFF);
            blob(canvas, w * 0.86f, h * 0.22f, w * 0.58f, 0x80C8B4FF);
            blob(canvas, w * 0.24f, h * 0.60f, w * 0.66f, 0x7086E3FF);
            blob(canvas, w * 0.88f, h * 0.86f, w * 0.60f, 0x78FFCFA8);
        }

        paint.setShader(null);
    }

    private void blob(Canvas canvas, float cx, float cy, float r, int color) {
        float rr = Math.max(1f, r);
        int edge = color & 0x00FFFFFF; // 透明边缘
        paint.setShader(new RadialGradient(cx, cy, rr,
                new int[]{color, edge}, new float[]{0f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawCircle(cx, cy, rr, paint);
    }
}
