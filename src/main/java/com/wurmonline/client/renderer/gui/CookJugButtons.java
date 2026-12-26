package com.wurmonline.client.renderer.gui;

import org.chamomilo.wurm.ui.v1.UiButtonLayout;
import org.chamomilo.wurm.ui.v1.UiDensity;
import org.chamomilo.wurm.ui.v1.UiScale;

/** jug.modes (equal widths) and jug.exact.actions (60/40): 32 px HIGH,
 * one line of Alegreya Sans SC. Both states share each row's measured size
 * and CookTypography baseline. Full captions are available in the hints. */
final class CookJugButtons {
    final int width,left,right,modes,actions;
    final String locale,pour,empty,stop;
    CookJugButtons(int width,CookText strings,String locale) {
        this.width=width;
        this.locale=locale;
        left=(width-4)*3/5;
        right=width-left-4;
        pour=strings.get("To container",locale).toUpperCase(java.util.Locale.ROOT);
        empty=strings.get("EMPTY",locale);
        stop=strings.get("Stop",locale).toUpperCase(java.util.Locale.ROOT);
        modes=Math.min(fit("Vanilla",(width-4)/2),fit("Exact",(width-4)/2));
        actions=Math.min(fit(empty,right),Math.min(fit(pour,left),fit(stop,left)));
    }
    private static int fit(String caption,int width) {
        UiButtonLayout layout=UiButtonLayout.fit(new String[]{caption},width,32,UiDensity.HIGH,UiScale.BASE,true);
        return Math.min(18,layout.fontPixels);
    }
}
