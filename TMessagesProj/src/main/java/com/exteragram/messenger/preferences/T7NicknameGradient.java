package com.exteragram.messenger.preferences;

import android.graphics.LinearGradient;
import android.graphics.Shader;

import java.util.concurrent.ConcurrentHashMap;

/** Cached, static per-profile nickname gradients. No animation or per-frame allocation. */
public final class T7NicknameGradient {
    private static final ConcurrentHashMap<String, LinearGradient> CACHE = new ConcurrentHashMap<>();

    private T7NicknameGradient() {}

    public static LinearGradient get(long userId, String presetId, int width, boolean dark) {
        if (userId <= 0 || width <= 0 || presetId == null) return null;
        final int[] colors = colors(presetId, dark);
        if (colors == null) return null;
        final String key = userId + ":" + presetId + ":" + width + ":" + dark;
        LinearGradient cached = CACHE.get(key);
        if (cached != null) return cached;
        // A 45-degree diagonal gradient. The shader is reused by all subsequent draws
        // for this profile/preset/width combination.
        LinearGradient created = new LinearGradient(
                0f, 0f, width, width,
                colors, null, Shader.TileMode.CLAMP
        );
        LinearGradient previous = CACHE.putIfAbsent(key, created);
        return previous != null ? previous : created;
    }

    private static int[] colors(String id, boolean dark) {
        switch (id) {
            case "iris":
                return dark ? new int[]{0xFFB8A0E8, 0xFFF0C8E8} : new int[]{0xFF7B2CBF, 0xFFE0A0FF};
            case "depth":
                return dark ? new int[]{0xFF9CC4E8, 0xFFA8E0D8} : new int[]{0xFF0B3D91, 0xFF00A3A3};
            case "sunset":
                return dark ? new int[]{0xFFE0A0A8, 0xFFF0B890} : new int[]{0xFF8B1A3A, 0xFFC75000};
            case "neon":
                return dark ? new int[]{0xFFD8A0B8, 0xFFFFB0D0} : new int[]{0xFFC2185B, 0xFFFF4D9D};
            case "aurora":
                return dark ? new int[]{0xFFC0A8E8, 0xFFA8E0D8, 0xFFF0B0C8} : new int[]{0xFF5B2C9E, 0xFF00B3A3, 0xFFC2185B};
            case "platinum":
                return dark ? new int[]{0xFFC8C8C8, 0xFFF0F0F0} : new int[]{0xFF3A3A3A, 0xFFC8C8C8};
            default:
                return null;
        }
    }

    public static boolean isAnimatedPreset(String id) {
        return "depth".equals(id) || "sunset".equals(id) || "neon".equals(id) || "aurora".equals(id);
    }

    public static LinearGradient createAnimated(String id, int width, boolean dark) {
        if (width <= 0) return null;
        int[] base = colors(id, dark);
        if (base == null || !isAnimatedPreset(id)) return null;
        int[] loop = new int[base.length + 1];
        System.arraycopy(base, 0, loop, 0, base.length);
        loop[loop.length - 1] = base[0];
        return new LinearGradient(0f, 0f, width, 0f, loop, null, Shader.TileMode.REPEAT);
    }

    public static int glowColor(String id, boolean dark) {
        if (!"neon".equals(id)) return 0;
        return dark ? 0xFFFFB0D0 : 0xFFFF4D9D;
    }

    public static void clearCache() {
        CACHE.clear();
    }
}
