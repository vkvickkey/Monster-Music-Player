package com.madmax.player;

import org.junit.Test;

import androidx.core.graphics.ColorUtils;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/**
 * Checks the LAB to XYZ step used when building tonal colours. It sticks to
 * {@link ColorUtils#LABToXYZ}, which is plain math: {@code LABToColor} ends in
 * {@code android.graphics.Color}, which does not exist in a JVM unit test.
 */
public class ColorTest {
    @Test
    public void testColors() {
        double tone = 6.0;
        double chroma = 4.0;
        double hue = 120.0; // Greenish
        double hueRad = Math.toRadians(hue);
        double a = chroma * Math.cos(hueRad);
        double b = chroma * Math.sin(hueRad);

        double[] xyz = new double[3];
        ColorUtils.LABToXYZ(tone, a, b, xyz);

        // Below L* = 8 the CIE curve is linear: Y = L* / 903.3 (on a 0-100 scale).
        assertEquals(tone / 903.3 * 100.0, xyz[1], 1e-6);
        for (double v : xyz) {
            assertTrue("XYZ component out of range: " + v, v >= 0.0 && v < 100.0);
        }

        // Pure grey (a = b = 0) at the same tone must land on the D65 white point ratios.
        double[] grey = new double[3];
        ColorUtils.LABToXYZ(tone, 0.0, 0.0, grey);
        assertEquals(95.047 / 100.0, grey[0] / grey[1], 1e-3);
        assertEquals(108.883 / 100.0, grey[2] / grey[1], 1e-3);
    }
}
