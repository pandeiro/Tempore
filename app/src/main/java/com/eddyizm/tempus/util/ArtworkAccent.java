package com.eddyizm.tempus.util;

/**
 * Picks an accent colour out of cover art without pulling in a palette library.
 *
 * <p>Pixels are bucketed at 4 bits per channel; transparent, near-black and
 * near-white pixels are ignored, and the winning bucket is biased towards
 * saturation so the result reads as a colour instead of a grey. Pure integer
 * math on purpose, so it is unit-testable on the JVM.</p>
 */
public final class ArtworkAccent {

    private static final int BUCKET_SHIFT = 4;
    private static final int BUCKETS = 1 << (3 * BUCKET_SHIFT);
    private static final int MIN_ALPHA = 128;
    private static final int DARK = 24;
    private static final int LIGHT = 232;
    private static final int FALLBACK = 0xFF808080;

    private ArtworkAccent() {
    }

    /**
     * @param pixels ARGB pixels, as returned by {@code Bitmap.getPixels}
     * @return an opaque accent colour, or grey when nothing usable is found
     */
    public static int fromPixels(int[] pixels) {
        if (pixels == null || pixels.length == 0) return FALLBACK;

        int[] count = new int[BUCKETS];
        long[] sumR = new long[BUCKETS];
        long[] sumG = new long[BUCKETS];
        long[] sumB = new long[BUCKETS];

        for (int px : pixels) {
            if (((px >>> 24) & 0xFF) < MIN_ALPHA) continue;

            int r = (px >> 16) & 0xFF;
            int g = (px >> 8) & 0xFF;
            int b = px & 0xFF;
            int max = Math.max(r, Math.max(g, b));
            int min = Math.min(r, Math.min(g, b));
            if (max < DARK || min > LIGHT) continue;

            int bucket = ((r >> BUCKET_SHIFT) << 8) | ((g >> BUCKET_SHIFT) << 4) | (b >> BUCKET_SHIFT);
            count[bucket]++;
            sumR[bucket] += r;
            sumG[bucket] += g;
            sumB[bucket] += b;
        }

        int best = -1;
        double bestScore = -1;
        for (int i = 0; i < BUCKETS; i++) {
            if (count[i] == 0) continue;

            int r = (int) (sumR[i] / count[i]);
            int g = (int) (sumG[i] / count[i]);
            int b = (int) (sumB[i] / count[i]);
            int max = Math.max(r, Math.max(g, b));
            int min = Math.min(r, Math.min(g, b));
            double saturation = max == 0 ? 0 : (double) (max - min) / max;

            double score = count[i] * (0.35 + saturation);
            if (score > bestScore) {
                bestScore = score;
                best = i;
            }
        }

        if (best == -1) return FALLBACK;
        return 0xFF000000
                | ((int) (sumR[best] / count[best]) << 16)
                | ((int) (sumG[best] / count[best]) << 8)
                | (int) (sumB[best] / count[best]);
    }
}
