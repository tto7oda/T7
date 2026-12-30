package com.exteragram.messenger.preferences;

import android.graphics.Canvas;
import android.graphics.RectF;
import android.graphics.drawable.Animatable;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.view.View;

import java.lang.ref.WeakReference;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.Consumer;

import org.telegram.messenger.AndroidUtilities;

/**
 * Shared profile-frame renderer for avatar-based list and message cells.
 * Each host view owns its drawable instance so recycled cells and animations
 * do not share Drawable callbacks.
 */
public final class T7AvatarFrameRenderer {
    private static final Map<View, Entry> ENTRIES = new WeakHashMap<>();

    private T7AvatarFrameRenderer() { }

    private static final class Entry {
        final long userId;
        Drawable drawable;
        boolean loading;

        Entry(long userId) {
            this.userId = userId;
        }
    }

    private static final class HostCallback implements Drawable.Callback {
        private final WeakReference<View> host;
        private final IdentityHashMap<Drawable, Runnable> scheduled = new IdentityHashMap<>();

        HostCallback(View view) {
            host = new WeakReference<>(view);
        }

        @Override
        public void invalidateDrawable(Drawable who) {
            View view = host.get();
            if (view != null) view.invalidate();
        }

        @Override
        public void scheduleDrawable(Drawable who, Runnable what, long when) {
            View view = host.get();
            if (view == null) return;
            Runnable previous = scheduled.put(who, what);
            if (previous != null) view.removeCallbacks(previous);
            view.postAtTime(what, when);
        }

        @Override
        public void unscheduleDrawable(Drawable who, Runnable what) {
            View view = host.get();
            if (view != null) view.removeCallbacks(what);
            scheduled.remove(who);
        }
    }

    public static void draw(Canvas canvas, View host, int account, long userId, RectF avatarBounds) {
        if (host == null || userId <= 0 || avatarBounds == null ||
                avatarBounds.width() <= 0 || avatarBounds.height() <= 0) return;

        Entry entry;
        boolean request = false;
        synchronized (ENTRIES) {
            entry = ENTRIES.get(host);
            if (entry == null || entry.userId != userId) {
                entry = new Entry(userId);
                ENTRIES.put(host, entry);
            }
            if (entry.drawable == null && !entry.loading) {
                entry.loading = true;
                request = true;
            }
        }

        if (request) {
            final Entry target = entry;
            T7ProfileCosmetics.loadFrameAnimation(host.getContext(), account, userId, new Consumer<Drawable>() {
                @Override
                public void accept(Drawable drawable) {
                    if (drawable != null) {
                        install(host, target, drawable);
                    } else {
                        T7ProfileCosmetics.loadFrame(host.getContext(), account, userId, bitmap -> {
                            if (bitmap != null && !bitmap.isRecycled()) {
                                install(host, target, new BitmapDrawable(host.getResources(), bitmap));
                            } else {
                                synchronized (ENTRIES) {
                                    if (ENTRIES.get(host) == target) target.loading = false;
                                }
                            }
                        });
                    }
                }
            });
        }

        Drawable drawable;
        synchronized (ENTRIES) {
            Entry current = ENTRIES.get(host);
            drawable = current == entry ? current.drawable : null;
        }
        if (drawable == null) return;

        float width = avatarBounds.width() * 1.34f;
        float height = avatarBounds.height() * 1.34f;
        float cx = avatarBounds.centerX();
        float cy = avatarBounds.centerY();
        int left = Math.round(cx - width * 0.5f);
        int top = Math.round(cy - height * 0.5f);
        int right = Math.round(cx + width * 0.5f);
        int bottom = Math.round(cy + height * 0.5f);
        drawable.setBounds(left, top, right, bottom);
        if (drawable instanceof Animatable && host.isAttachedToWindow()) {
            Animatable animatable = (Animatable) drawable;
            if (!animatable.isRunning()) animatable.start();
        }
        int save = canvas.save();
        drawable.draw(canvas);
        canvas.restoreToCount(save);
    }

    private static void install(View host, Entry target, Drawable drawable) {
        synchronized (ENTRIES) {
            if (ENTRIES.get(host) != target) return;
            target.drawable = drawable;
            target.loading = false;
        }
        drawable.setCallback(new HostCallback(host));
        host.invalidate();
    }

    public static void onDetached(View host) {
        synchronized (ENTRIES) {
            Entry entry = ENTRIES.get(host);
            if (entry != null && entry.drawable instanceof Animatable) {
                ((Animatable) entry.drawable).stop();
            }
        }
    }
}
