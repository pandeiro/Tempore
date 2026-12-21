package com.eddyizm.tempus.util;

import android.app.Activity;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;

import com.bumptech.glide.Glide;
import com.bumptech.glide.request.target.CustomTarget;
import com.bumptech.glide.request.transition.Transition;
import com.eddyizm.tempus.glide.CustomGlideRequest;
import com.eddyizm.tempus.helper.ThemeHelper;

import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Shared album-art accent application (spec §11, seam U6): loads a small
 * bitmap of the artwork, extracts its accent with {@link ArtworkAccent}, and
 * builds the blends/gradients the player, miniplayer header, album page,
 * artist page and playlist page paint with. The window decor tint is what
 * carries the colour through the (transparent) system bars: fragment roots
 * are opaque, so the decor background only shows in the status/nav strips.
 *
 * <p>Every apply must be paired with the matching restore (usually in
 * {@code onDestroyView}) so no tint leaks onto unrelated screens.
 */
public final class AlbumArtAccentApplier {

    public interface Listener {
        void onAccent(@NonNull Bitmap bitmap, int accentColor);

        /** Load failed or produced no usable bitmap; clear any tint. */
        void onCleared();
    }

    private static final Map<Activity, Drawable> SAVED_DECOR_BACKGROUNDS =
            Collections.synchronizedMap(new WeakHashMap<>());

    private AlbumArtAccentApplier() {
    }

    /** Loads the 96px cover bitmap by cover id (player/album/playlist path). */
    public static void loadByCoverId(@NonNull Context context, @NonNull String coverArtId,
                                     @NonNull Listener listener) {
        CustomGlideRequest.loadAlbumArtBitmap(
                context.getApplicationContext(), coverArtId, 96, targetFor(listener));
    }

    /** Loads via a caller-built cover-art URL (artist backdrop, by artist id). */
    public static void loadByUrl(@NonNull Context context, @NonNull String url,
                                 @NonNull Listener listener) {
        var builder = Glide.with(context.getApplicationContext()).asBitmap().load(url);
        if (Preferences.isDataSavingMode()) {
            builder = builder.onlyRetrieveFromCache(true);
        }
        builder.into(targetFor(listener));
    }

    private static CustomTarget<Bitmap> targetFor(@NonNull Listener listener) {
        return new CustomTarget<Bitmap>() {
            @Override
            public void onResourceReady(@NonNull Bitmap resource,
                                        @Nullable Transition<? super Bitmap> transition) {
                listener.onAccent(resource, accentFromBitmap(resource));
            }

            @Override
            public void onLoadCleared(@Nullable Drawable placeholder) {
                listener.onCleared();
            }
        };
    }

    public static int accentFromBitmap(@NonNull Bitmap bitmap) {
        int[] pixels = new int[bitmap.getWidth() * bitmap.getHeight()];
        bitmap.getPixels(pixels, 0, bitmap.getWidth(), 0, 0, bitmap.getWidth(), bitmap.getHeight());
        return ArtworkAccent.fromPixels(pixels);
    }

    public static int surfaceColor(@NonNull Context context) {
        return ThemeHelper.themeColor(context, com.google.android.material.R.attr.colorSurface);
    }

    /** 30% accent over surface (blendARGB's ratio is the second colour's share). */
    public static int topBlend(int accentColor, int surface) {
        return ColorUtils.blendARGB(accentColor, surface, 0.70f);
    }

    /** 15% accent over surface. */
    public static int midBlend(int accentColor, int surface) {
        return ColorUtils.blendARGB(accentColor, surface, 0.85f);
    }

    /** Player scrim: translucent gradient for over the dimmed cover image. */
    public static GradientDrawable scrimGradient(int accentColor, int surface) {
        int top = ColorUtils.setAlphaComponent(topBlend(accentColor, surface), 0xB3);
        int middle = ColorUtils.setAlphaComponent(midBlend(accentColor, surface), 0xD9);
        return new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{top, middle, surface});
    }

    /**
     * Artist-hero scrim (spec §11 follow-up): the accent tint is concentrated
     * at the top (status-strip continuity), the middle is transparent so the
     * photo stays fully visible, and only the bottom title zone fades toward
     * surface. The player's fade-to-opaque scrim washed artist photos out.
     */
    public static GradientDrawable artistHeroScrimGradient(int accentColor, int surface) {
        int top = ColorUtils.setAlphaComponent(topBlend(accentColor, surface), 0x99);
        int upperMid = ColorUtils.setAlphaComponent(midBlend(accentColor, surface), 0x40);
        int fadeStart = 0x00000000;
        int bottom = ColorUtils.setAlphaComponent(surface, 0xA6);
        return new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{top, upperMid, fadeStart, bottom});
    }

    /** Opaque gradient for header sectors and the window decor. */
    public static GradientDrawable headerGradient(int accentColor, int surface) {
        return new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{topBlend(accentColor, surface), midBlend(accentColor, surface), surface});
    }

    /**
     * Tints the window decor background so the transparent status/nav strips
     * carry the accent. The original background is saved on first apply;
     * pair with {@link #restoreDecorTint(Activity)}.
     */
    public static void applyDecorTint(@Nullable Activity activity, int accentColor) {
        if (activity == null || activity.getWindow() == null) return;
        View decor = activity.getWindow().getDecorView();
        synchronized (SAVED_DECOR_BACKGROUNDS) {
            if (!SAVED_DECOR_BACKGROUNDS.containsKey(activity)) {
                SAVED_DECOR_BACKGROUNDS.put(activity, decor.getBackground());
            }
        }
        decor.setBackground(headerGradient(accentColor, surfaceColor(activity)));
    }

    public static void restoreDecorTint(@Nullable Activity activity) {
        if (activity == null || activity.getWindow() == null) return;
        Drawable saved;
        synchronized (SAVED_DECOR_BACKGROUNDS) {
            saved = SAVED_DECOR_BACKGROUNDS.remove(activity);
        }
        activity.getWindow().getDecorView().setBackground(saved);
    }
}
