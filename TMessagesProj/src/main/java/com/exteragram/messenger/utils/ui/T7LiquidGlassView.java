/*
 * T7 native Liquid Glass surface.
 *
 * The view deliberately accepts an explicit backdrop bitmap. Android Views do not
 * expose a reliable, inexpensive way to sample arbitrary siblings behind a view.
 * The owner is responsible for supplying and refreshing the backdrop snapshot.
 *
 * AGSL rendering is used on API 33+; API 24-32 use a restrained Canvas fallback.
 */
package com.exteragram.messenger.utils.ui;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.Build;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.Nullable;

public final class T7LiquidGlassView extends View {

    private static final float DEFAULT_RADIUS_DP = 24f;
    private static final float DEFAULT_REFRACTION_DP = 5f;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final RectF bounds = new RectF();
    private float radiusPx;
    private float refractionPx;
    private float rimWidthPx;
    private Bitmap backdrop;
    private BitmapShader backdropShader;
    @Nullable private Api33Renderer api33Renderer;

    public T7LiquidGlassView(Context context) {
        this(context, null);
    }

    public T7LiquidGlassView(Context context, @Nullable AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public T7LiquidGlassView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        float density = getResources().getDisplayMetrics().density;
        radiusPx = DEFAULT_RADIUS_DP * density;
        refractionPx = DEFAULT_REFRACTION_DP * density;
        rimWidthPx = 1.5f * density;
        setWillNotDraw(false);
        if (Build.VERSION.SDK_INT >= 33) {
            api33Renderer = new Api33Renderer();
        }
    }

    /**
     * Supplies a snapshot of the content behind this glass surface.
     * The bitmap is not recycled or retained outside this view.
     */
    public void setBackdrop(@Nullable Bitmap bitmap) {
        backdrop = bitmap;
        backdropShader = bitmap == null ? null
                : new BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        if (api33Renderer != null) {
            api33Renderer.setBackdrop(backdropShader);
        }
        invalidate();
    }

    public void setGlassRadius(float radiusPx) {
        this.radiusPx = Math.max(0f, radiusPx);
        invalidate();
    }

    public void setRefraction(float refractionPx) {
        this.refractionPx = Math.max(0f, refractionPx);
        invalidate();
    }

    @Override
    protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
        super.onSizeChanged(width, height, oldWidth, oldHeight);
        bounds.set(0f, 0f, width, height);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (bounds.isEmpty()) {
            return;
        }
        if (api33Renderer != null && backdropShader != null) {
            api33Renderer.draw(canvas, bounds, radiusPx, refractionPx, rimWidthPx);
        } else {
            drawFallback(canvas);
        }
    }

    private void drawFallback(Canvas canvas) {
        paint.setShader(null);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0x302a3b3a);
        canvas.drawRoundRect(bounds, radiusPx, radiusPx, paint);

        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(rimWidthPx);
        paint.setColor(0x557fe0c5);
        canvas.drawRoundRect(bounds, radiusPx, radiusPx, paint);

        paint.setStrokeWidth(1f);
        paint.setColor(0x33ffffff);
        RectF inner = new RectF(bounds);
        inner.inset(rimWidthPx * 1.5f, rimWidthPx * 1.5f);
        canvas.drawRoundRect(inner, Math.max(0f, radiusPx - rimWidthPx), Math.max(0f, radiusPx - rimWidthPx), paint);
        paint.setStyle(Paint.Style.FILL);
    }

    private static final class Api33Renderer {
        private static final String SOURCE =
                "uniform shader uBackdrop;\n" +
                "uniform float2 uResolution;\n" +
                "uniform float uRadius;\n" +
                "uniform float uRefraction;\n" +
                "uniform float uRimWidth;\n" +
                "half4 main(float2 p) {\n" +
                "  float2 halfSize = uResolution * 0.5;\n" +
                "  float2 q = abs(p - halfSize) - (halfSize - float2(uRadius));\n" +
                "  float d = length(max(q, float2(0.0))) + min(max(q.x, q.y), 0.0) - uRadius;\n" +
                "  float inside = 1.0 - smoothstep(-1.0, 0.75, d);\n" +
                "  float edge = 1.0 - smoothstep(-uRimWidth * 2.2, 0.0, d);\n" +
                "  float2 radial = normalize(p - halfSize + float2(0.001));\n" +
                "  float2 samplePoint = clamp(p + radial * edge * uRefraction, float2(0.0), uResolution);\n" +
                "  half4 scene = uBackdrop.eval(samplePoint);\n" +
                "  float frontRim = exp(-abs(d + uRimWidth * 0.35) / max(0.65, uRimWidth));\n" +
                "  float farRim = exp(-abs(d - uRimWidth * 0.75) / max(0.8, uRimWidth * 1.4));\n" +
                "  half3 tint = half3(0.48, 0.82, 0.72) * half(frontRim * 0.15);\n" +
                "  half3 light = half3(1.0) * half(frontRim * 0.28 + farRim * 0.08);\n" +
                "  return half4((scene.rgb * half3(0.94, 1.0, 0.98) + tint + light) * half(inside), half(inside));\n" +
                "}";

        private final android.graphics.RuntimeShader shader =
                new android.graphics.RuntimeShader(SOURCE);
        private final Paint shaderPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);

        void setBackdrop(@Nullable Shader backdrop) {
            if (backdrop != null) {
                shader.setInputShader("uBackdrop", backdrop);
            }
        }

        void draw(Canvas canvas, RectF bounds, float radius, float refraction, float rimWidth) {
            shader.setFloatUniform("uResolution", bounds.width(), bounds.height());
            shader.setFloatUniform("uRadius", radius);
            shader.setFloatUniform("uRefraction", refraction);
            shader.setFloatUniform("uRimWidth", rimWidth);
            shaderPaint.setShader(shader);
            canvas.drawRect(bounds, shaderPaint);
        }
    }
}
