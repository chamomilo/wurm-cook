package com.wurmonline.client.renderer.gui.text;

import java.util.Arrays;
import org.chamomilo.wurm.ui.v1.UiDensity;
import org.chamomilo.wurm.ui.v1.UiTypography;

/** Shared UI v1 may come from an older mod without ChamomiloUiV1Fonts.body. */
public final class WurmCookBodyFont extends SimpleTextFont {
    private static final int[] SHARED_SIZES = UiTypography.sizes();
    // Reading sizes 14..18, with small text two pixels below and emphasis two above.
    private static final int MIN = 12, MAX = 20;
    private static final TextFont[][] CACHE = new TextFont[MAX - MIN + 1][2];

    public static TextFont get(int pixels, boolean bold) {
        if (pixels < MIN || pixels > MAX) throw new IllegalArgumentException("Cook font size: " + pixels);
        TextFont[] pair = CACHE[pixels - MIN];
        int weight = bold ? 1 : 0;
        if (pair[weight] == null) {
            pair[weight] = Arrays.binarySearch(SHARED_SIZES, pixels) >= 0
                    ? ChamomiloUiV1Fonts.caption(pixels, bold, UiDensity.LOW)
                    : new WurmCookBodyFont(pixels, bold);
        }
        return pair[weight];
    }

    private WurmCookBodyFont(int pixels, boolean bold) {
        super(UiTypography.font(14, bold, UiDensity.LOW).deriveFont((float) pixels), true);
    }

    @Override public void moveTo(int x, int baseline) {
        // SimpleTextFont takes the bottom of the atlas cell, SDK fonts take a baseline.
        super.moveTo(x, baseline + getHeight() - getAscent());
    }
}
