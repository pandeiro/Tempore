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

    @Test
    public void emptyInputFallsBackToGrey() {
        assertEquals(0xFF808080, ArtworkAccent.fromPixels(new int[0]));
        assertEquals(0xFF808080, ArtworkAccent.fromPixels(null));
    }
}
