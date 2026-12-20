package com.eddyizm.tempus.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.JUnit4;

@RunWith(JUnit4.class)
public class ArtworkAccentTest {

    private static int argb(int a, int r, int g, int b) {
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    @Test
    public void solidColourComesBackUnchanged() {
        int[] pixels = new int[100];
        for (int i = 0; i < pixels.length; i++) pixels[i] = argb(255, 40, 90, 200);

        assertEquals(argb(255, 40, 90, 200), ArtworkAccent.fromPixels(pixels));
    }

    @Test
    public void saturatedColourBeatsLargerGreyArea() {
        int[] pixels = new int[80];
        for (int i = 0; i < 50; i++) pixels[i] = argb(255, 128, 128, 128);
        for (int i = 50; i < 80; i++) pixels[i] = argb(255, 200, 30, 30);

        int result = ArtworkAccent.fromPixels(pixels);
        assertTrue("expected a red accent, got " + Integer.toHexString(result),
                ((result >> 16) & 0xFF) > ((result >> 8) & 0xFF));
    }

    @Test
    public void ignoresTransparentBlackAndWhite() {
        int[] pixels = new int[90];
        for (int i = 0; i < 30; i++) pixels[i] = argb(0, 255, 0, 0);       // transparent
        for (int i = 30; i < 60; i++) pixels[i] = argb(255, 0, 0, 0);      // black
        for (int i = 60; i < 90; i++) pixels[i] = argb(255, 255, 255, 255); // white

        assertEquals(0xFF808080, ArtworkAccent.fromPixels(pixels));
    }

    // Regression (device-verified 2026-12-20, Gris-Gris cover): a concentrated
    // near-black smoke bucket must not beat vivid orange fragmented across
    // neighbouring buckets. Under the old count*(0.35+saturation) score the
    // dark bucket (400 * 0.77 = 308) beat every orange bucket (~200 * 1.21 max,
    // fragmented ones ~121), and the player seek bar came out near-black.
    @Test
    public void vividColourFragmentedAcrossBucketsBeatsConcentratedDarkBucket() {
        int[] pixels = new int[900];
        int i = 0;
        for (; i < 400; i++) pixels[i] = argb(255, 36, 24, 21);       // dark smoke, one bucket
        for (int j = 0; j < 200; j++) pixels[i++] = argb(255, 252, 85, 36);  // largest orange bucket
        for (int j = 0; j < 100; j++) pixels[i++] = argb(255, 248, 75, 34);
        for (int j = 0; j < 100; j++) pixels[i++] = argb(255, 230, 80, 20);
        for (int j = 0; j < 100; j++) pixels[i++] = argb(255, 235, 60, 15);

        assertEquals(argb(255, 252, 85, 36), ArtworkAccent.fromPixels(pixels));
    }

    // Tier 2: with no bright vivid bucket, a dark-but-vivid colour still beats
    // a larger neutral grey area (which would tint the backdrop grey).
    @Test
    public void darkVividColourBeatsLargerGreyArea() {
        int[] pixels = new int[140];
        for (int i = 0; i < 100; i++) pixels[i] = argb(255, 128, 128, 128);
        for (int i = 100; i < 140; i++) pixels[i] = argb(255, 8, 16, 60);

        assertEquals(argb(255, 8, 16, 60), ArtworkAccent.fromPixels(pixels));
    }

    @Test
    public void emptyInputFallsBackToGrey() {
        assertEquals(0xFF808080, ArtworkAccent.fromPixels(new int[0]));
        assertEquals(0xFF808080, ArtworkAccent.fromPixels(null));
    }
}
