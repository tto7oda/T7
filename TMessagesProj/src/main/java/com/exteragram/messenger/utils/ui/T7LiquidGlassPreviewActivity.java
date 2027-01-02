package com.exteragram.messenger.utils.ui;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.TextView;

public final class T7LiquidGlassPreviewActivity extends Activity {
    private int dp(float value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(Color.rgb(5, 14, 17));
        getWindow().setNavigationBarColor(Color.rgb(5, 14, 17));
        getWindow().getDecorView().setSystemUiVisibility(0);

        FrameLayout root = new FrameLayout(this);
        SceneView scene = new SceneView();
        root.addView(scene, new FrameLayout.LayoutParams(-1, -1));

        TextView heading = new TextView(this);
        heading.setText("T7  /  LIQUID GLASS");
        heading.setTextColor(0xffe6f4ef);
        heading.setTextSize(12);
        heading.setLetterSpacing(0.16f);
        heading.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        FrameLayout.LayoutParams headingLp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        headingLp.topMargin = dp(54);
        root.addView(heading, headingLp);

        TextView subtitle = new TextView(this);
        subtitle.setText("Оптический тест поверхности");
        subtitle.setTextColor(0xff9ebbb3);
        subtitle.setTextSize(14);
        FrameLayout.LayoutParams subLp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        subLp.topMargin = dp(82);
        root.addView(subtitle, subLp);

        FrameLayout card = new FrameLayout(this);
        card.setClipChildren(false);
        card.setClipToPadding(false);
        T7LiquidGlassView glass = new T7LiquidGlassView(this);
        card.addView(glass, new FrameLayout.LayoutParams(-1, -1));

        TextView eyebrow = new TextView(this);
        eyebrow.setText("T7  •  MATERIAL STUDY");
        eyebrow.setTextColor(0xffc4e6dc);
        eyebrow.setTextSize(10);
        eyebrow.setLetterSpacing(0.14f);
        FrameLayout.LayoutParams eyeLp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.LEFT);
        eyeLp.leftMargin = dp(25);
        eyeLp.topMargin = dp(25);
        card.addView(eyebrow, eyeLp);

        TextView title = new TextView(this);
        title.setText("Liquid\nGlass");
        title.setTextColor(Color.WHITE);
        title.setTextSize(34);
        title.setLineSpacing(dp(-2), 1f);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        FrameLayout.LayoutParams titleLp = new FrameLayout.LayoutParams(-2, -2, Gravity.LEFT | Gravity.CENTER_VERTICAL);
        titleLp.leftMargin = dp(24);
        card.addView(title, titleLp);

        TextView detail = new TextView(this);
        detail.setText("REFRACTION  /  EMERALD RIM");
        detail.setTextColor(0xffd1e9e1);
        detail.setTextSize(9);
        detail.setLetterSpacing(0.09f);
        FrameLayout.LayoutParams detailLp = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.LEFT);
        detailLp.leftMargin = dp(25);
        detailLp.bottomMargin = dp(23);
        card.addView(detail, detailLp);

        FrameLayout.LayoutParams cardLp = new FrameLayout.LayoutParams(dp(310), dp(190), Gravity.CENTER);
        cardLp.topMargin = dp(20);
        root.addView(card, cardLp);
        setContentView(root);

        card.post(() -> {
            int width = card.getWidth();
            int height = card.getHeight();
            if (width <= 0 || height <= 0) return;
            Bitmap snapshot = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(snapshot);
            canvas.translate(-card.getLeft(), -card.getTop());
            scene.drawScene(canvas, root.getWidth(), root.getHeight());
            glass.setBackdrop(snapshot);
        });

        TextView footer = new TextView(this);
        footer.setText("Снимок фона фиксирован для проверки преломления");
        footer.setTextColor(0xff78968e);
        footer.setTextSize(11);
        FrameLayout.LayoutParams footerLp = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        footerLp.bottomMargin = dp(48);
        root.addView(footer, footerLp);
    }

    private final class SceneView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        SceneView() { super(T7LiquidGlassPreviewActivity.this); }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            drawScene(canvas, getWidth(), getHeight());
        }

        void drawScene(Canvas canvas, int width, int height) {
            canvas.drawColor(0xff071417);
            paint.setShader(new RadialGradient(width * 0.18f, height * 0.34f, width * 0.78f,
                    new int[]{0xff15594e, 0x99113b36, 0x00071417}, null, Shader.TileMode.CLAMP));
            canvas.drawRect(0, 0, width, height, paint);
            paint.setShader(new RadialGradient(width * 0.86f, height * 0.61f, width * 0.72f,
                    new int[]{0xff174b59, 0x99102e39, 0x00071417}, null, Shader.TileMode.CLAMP));
            canvas.drawRect(0, 0, width, height, paint);
            paint.setShader(null);
            paint.setColor(0x4478d9c0);
            paint.setStrokeWidth(dp(1));
            float step = dp(34);
            for (float x = step; x < width; x += step) canvas.drawLine(x, 0, x, height, paint);
            for (float y = step; y < height; y += step) canvas.drawLine(0, y, width, y, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(1.2f));
            paint.setColor(0x668ce9d2);
            canvas.drawCircle(width * 0.78f, height * 0.30f, dp(54), paint);
            canvas.drawCircle(width * 0.78f, height * 0.30f, dp(72), paint);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0x8879d7c1);
            canvas.drawCircle(width * 0.78f, height * 0.30f, dp(5), paint);
        }
    }
}