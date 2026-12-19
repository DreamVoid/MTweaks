package me.dreamvoid.mtweaks.xposed.system;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import me.dreamvoid.mtweaks.R;

/**
 * 快捷设置自动调节亮度按钮的资源与颜色。
 */
final class AutoBrightnessButtonRenderer {

    static final float TOTAL_WIDTH_DP = 62f;
    static final float BUTTON_SIZE_DP = 52f;

    private final int primary;
    private final int onPrimary;
    private final int offBackground;
    private final int onSurface;
    private final Bitmap onBitmap;
    private final Bitmap offBitmap;
    private final String onDescription;
    private final String offDescription;

    AutoBrightnessButtonRenderer(Context context, Resources moduleResources, int[] colors) {
        primary = colors[0];
        onPrimary = colors[1];
        offBackground = colors[2];
        onSurface = colors[3];
        onBitmap = renderDrawable(moduleResources, R.drawable.ic_qs_brightness_auto_on);
        offBitmap = renderDrawable(moduleResources, R.drawable.ic_qs_brightness_auto_off);
        onDescription = loadString(moduleResources, R.string.qs_auto_brightness_accessibility_on, "自动调节亮度，已开启");
        offDescription = loadString(moduleResources, R.string.qs_auto_brightness_accessibility_off, "自动调节亮度，已关闭");
    }

    int getPrimary() {
        return primary;
    }

    int getOnPrimary() {
        return onPrimary;
    }

    int getOffBackground() {
        return offBackground;
    }

    int getOnSurface() {
        return onSurface;
    }

    Bitmap getOnBitmap() {
        return onBitmap;
    }

    Bitmap getOffBitmap() {
        return offBitmap;
    }

    String getDescription(boolean autoMode) {
        return autoMode ? onDescription : offDescription;
    }

    @SuppressLint("UseCompatLoadingForDrawables")
    private static Bitmap renderDrawable(Resources resources, int drawableId) {
        final int size = 96;
        Bitmap bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        try {
            Drawable drawable = resources.getDrawable(drawableId, null);
            if (drawable != null) {
                drawable = drawable.mutate();
                drawable.setTint(Color.WHITE);
                drawable.setBounds(0, 0, size, size);
                drawable.draw(new Canvas(bitmap));
            }
        } catch (Throwable ignored) {
        }
        return bitmap;
    }

    private static String loadString(Resources resources, int id, String fallback) {
        try {
            return resources.getString(id);
        } catch (Throwable ignored) {
            return fallback;
        }
    }
}
