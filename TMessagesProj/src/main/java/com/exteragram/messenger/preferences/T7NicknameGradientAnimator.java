package com.exteragram.messenger.preferences;

import android.animation.ValueAnimator;
import android.app.ActivityManager;
import android.content.Context;
import android.database.ContentObserver;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Shader;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.View;
import android.view.ViewTreeObserver;
import android.view.animation.LinearInterpolator;

/**
 * Lifecycle-aware nickname gradient for the two profile header views only.
 * One shader is retained for the whole animation; frames only update its local matrix.
 */
public final class T7NicknameGradientAnimator implements View.OnAttachStateChangeListener,
        ViewTreeObserver.OnWindowFocusChangeListener, View.OnLayoutChangeListener {

    private final View view;
    private final Paint paint;
    private final boolean allowLegacyGlow;
    private final int originalLayerType;
    private final Shader originalShader;
    private final Matrix matrix = new Matrix();
    private final ContentObserver animatorScaleObserver;
    private ValueAnimator animator;
    private LinearGradientHolder animatedGradient;
    private long userId;
    private String presetId;
    private boolean dark;
    private boolean resumed = true;
    private int shaderWidth = -1;
    private boolean focusListenerAttached;

    private static final class LinearGradientHolder {
        final android.graphics.LinearGradient shader;
        final int width;
        LinearGradientHolder(android.graphics.LinearGradient shader, int width) {
            this.shader = shader;
            this.width = width;
        }
    }

    public T7NicknameGradientAnimator(View view, Paint paint, boolean allowLegacyGlow) {
        this.view = view;
        this.paint = paint;
        this.allowLegacyGlow = allowLegacyGlow;
        this.originalShader = paint.getShader();
        this.originalLayerType = view.getLayerType();
        this.animatorScaleObserver = new ContentObserver(new Handler(Looper.getMainLooper())) {
            @Override
            public void onChange(boolean selfChange) {
                sync();
            }
        };
        view.addOnAttachStateChangeListener(this);
        view.addOnLayoutChangeListener(this);
    }

    public void setDesign(long userId, String presetId, boolean dark) {
        if (this.userId == userId && java.util.Objects.equals(this.presetId, presetId) && this.dark == dark) {
            sync();
            return;
        }
        stop();
        this.userId = userId;
        this.presetId = presetId;
        this.dark = dark;
        this.shaderWidth = -1;
        this.animatedGradient = null;
        applyShader();
        sync();
    }

    public void setResumed(boolean resumed) {
        this.resumed = resumed;
        sync();
    }

    public void sync() {
        if (shouldAnimate()) {
            ensureAnimatedShader();
            start();
        } else {
            stop();
            if (isAnimatedPreset()) {
                applyStaticShader();
            }
        }
        applyGlow();
    }

    private boolean shouldAnimate() {
        if (!resumed || userId <= 0 || !T7NicknameGradient.isAnimatedPreset(presetId)) return false;
        if (!view.isAttachedToWindow() || !view.isShown() || view.getWindowVisibility() != View.VISIBLE) return false;
        if (!view.getRootView().hasWindowFocus()) return false;
        if (Build.VERSION.SDK_INT < 24) return false;
        // Respect Android's system animation scale. A disabled animator scale must
        // leave a stable gradient instead of running a private animation regardless.
        try {
            if (Settings.Global.getFloat(view.getContext().getContentResolver(),
                    Settings.Global.ANIMATOR_DURATION_SCALE, 1f) <= 0f) return false;
        } catch (Exception ignore) {
            // If the setting is unavailable, keep the normal animation behavior.
        }
        if (T7DesignSystem.INSTANCE.isLowRam(view.getContext())) return false;
        if (!T7DesignSystem.INSTANCE.motionEnabled(view.getContext())) return false;
        return true;
    }

    private boolean isAnimatedPreset() {
        return userId > 0 && T7NicknameGradient.isAnimatedPreset(presetId);
    }

    private void applyShader() {
        if (userId <= 0 || presetId == null) {
            paint.setShader(originalShader);
            clearGlow();
            view.invalidate();
            return;
        }
        if (isAnimatedPreset() && shouldAnimate()) {
            ensureAnimatedShader();
            if (animatedGradient != null) {
                paint.setShader(animatedGradient.shader);
            } else {
                applyStaticShader();
            }
        } else {
            applyStaticShader();
        }
        applyGlow();
        view.invalidate();
    }

    private void applyStaticShader() {
        int width = Math.max(1, view.getWidth());
        android.graphics.LinearGradient shader = T7NicknameGradient.get(userId, presetId, width, dark);
        paint.setShader(shader != null ? shader : originalShader);
        view.invalidate();
    }

    private int getNicknameGradientWidth() {
        // Text shaders are evaluated in the TextView's local canvas coordinates.
        // Using the whole header width makes the colors look almost static on a short
        // nickname, so size the moving color cycle to the actual rendered name.
        if (view instanceof android.widget.TextView) {
            android.widget.TextView textView = (android.widget.TextView) view;
            CharSequence text = textView.getText();
            if (text != null && text.length() > 0) {
                float measured = textView.getPaint().measureText(text, 0, text.length());
                if (measured > 1f) return Math.max(1, (int) Math.ceil(measured));
            }
        }
        return Math.max(1, view.getWidth());
    }

    private void ensureAnimatedShader() {
        int width = getNicknameGradientWidth();
        if (animatedGradient != null && shaderWidth == width) return;
        android.graphics.LinearGradient shader = T7NicknameGradient.createAnimated(presetId, width, dark);
        if (shader == null) return;
        animatedGradient = new LinearGradientHolder(shader, width);
        shaderWidth = width;
        paint.setShader(shader);
    }

    private void start() {
        if (animator != null && animator.isStarted()) return;
        ensureAnimatedShader();
        if (animatedGradient == null) return;
        paint.setShader(animatedGradient.shader);
        animator = ValueAnimator.ofFloat(0f, 1f);
        animator.setDuration(4200L);
        animator.setRepeatCount(ValueAnimator.INFINITE);
        animator.setRepeatMode(ValueAnimator.RESTART);
        animator.setInterpolator(new LinearInterpolator());
        animator.addUpdateListener(value -> {
            if (animatedGradient == null || !shouldAnimate()) {
                stop();
                return;
            }
            float fraction = (float) value.getAnimatedValue();
            float width = animatedGradient.width;
            // Move the complete multi-stop palette across the glyphs. One full tile
            // returns to the exact same colors, so the repeat loop has no visible jump.
            matrix.setTranslate(width * fraction, 0f);
            matrix.postRotate(55f, width * 0.5f, Math.max(1f, view.getHeight()) * 0.5f);
            animatedGradient.shader.setLocalMatrix(matrix);
            view.invalidate();
        });
        animator.start();
    }

    public void stop() {
        if (animator != null) {
            animator.removeAllUpdateListeners();
            animator.cancel();
            animator = null;
        }
    }

    private void applyGlow() {
        int glow = T7NicknameGradient.glowColor(presetId, dark);
        boolean enabled = glow != 0 && userId > 0 &&
                (Build.VERSION.SDK_INT >= 31 || allowLegacyGlow);
        if (enabled) {
            float radius = Math.max(2f, view.getResources().getDisplayMetrics().density * 5.5f);
            paint.setShadowLayer(radius, 0f, 0f, glow);
            if (Build.VERSION.SDK_INT < 31) {
                view.setLayerType(View.LAYER_TYPE_SOFTWARE, null);
            }
        } else {
            clearGlow();
        }
    }

    private void clearGlow() {
        paint.clearShadowLayer();
        if (view.getLayerType() != originalLayerType) {
            view.setLayerType(originalLayerType, null);
        }
    }

    @Override
    public void onViewAttachedToWindow(View v) {
        ViewTreeObserver observer = view.getViewTreeObserver();
        if (observer.isAlive()) {
            observer.addOnWindowFocusChangeListener(this);
            focusListenerAttached = true;
        }
        view.getContext().getContentResolver().registerContentObserver(
                Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE), false, animatorScaleObserver);
        applyShader();
        sync();
    }

    @Override
    public void onViewDetachedFromWindow(View v) {
        stop();
        if (focusListenerAttached) {
            ViewTreeObserver observer = view.getViewTreeObserver();
            if (observer.isAlive()) observer.removeOnWindowFocusChangeListener(this);
            focusListenerAttached = false;
        }
        try {
            view.getContext().getContentResolver().unregisterContentObserver(animatorScaleObserver);
        } catch (Exception ignore) {
        }
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        sync();
    }

    @Override
    public void onLayoutChange(View v, int left, int top, int right, int bottom,
                               int oldLeft, int oldTop, int oldRight, int oldBottom) {
        int newWidth = getNicknameGradientWidth();
        if (newWidth != shaderWidth) {
            shaderWidth = -1;
            animatedGradient = null;
            applyShader();
            sync();
        }
    }
}
