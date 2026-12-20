package com.wurmonline.client.renderer.gui;

import com.wurmonline.client.renderer.backend.Queue;
import com.wurmonline.client.renderer.gui.text.HudTextFonts;
import com.wurmonline.client.renderer.gui.text.RemasteredUi_c8a90a7abec53cc6_Fonts;
import com.wurmonline.client.renderer.gui.text.TextFont;
import org.chamomilo.remastered.ui.kc8a90a7abec53cc6.*;
import org.highreshud.client.i18n.HudMessages;
import java.util.HashMap;
import java.util.Map;

/** Resolve the same private SDK as the Remastered window. Never included in the vanilla path. */
final class CookHighResPaint extends CookPaint {
    private final RemasteredUi_c8a90a7abec53cc6_Canvas canvas;
    private final Map<String,UiButtonMotion> motion = new HashMap<>();
    private final RecipeListWindow book;
    private String down="";
    CookHighResPaint(WurmCookWindow body,RecipeListWindow book) {
        super(body);
        this.book=book;
        canvas=new RemasteredUi_c8a90a7abec53cc6_Canvas(body);
    }
    @Override void begin(Queue queue) {
        super.begin(queue);
        canvas.begin(q);
        if (body.panel.pressed==null) down="";
    }
    @Override int size() { return HighResWindowIntegration.dataFontPixels(book,15); }
    @Override String language() { return HudMessages.language(); }
    @Override void hammer(int x,int y) {
        try {
            if (HighResCraftRepairButton.paintHammer(q,x,y,16,1f)) return;
        } catch (LinkageError olderProvider) {
            // Earlier Remastered builds lack the Build menu helper.
        }
        super.hammer(x,y);
    }
    @Override TextFont font(boolean bold,boolean caption) {
        return caption ? RemasteredUi_c8a90a7abec53cc6_Fonts.caption(16,bold,UiDensity.HIGH)
                       : HudTextFonts.body(size(),bold);
    }
    @Override void panel(int x,int y,int w,int h,boolean wood) {
        UiPainter.background(canvas,wood?UiBackground.WALNUT:UiBackground.LEATHER,UiScale.BASE,1f,x,y,w,h);
        UiPainter.frame(canvas,wood?5:3,1f,x,y,w,h);
    }
    @Override void action(String key,int x,int y,int w,int h,boolean hover,boolean pressed) {
        UiButtonMotion m=motion.computeIfAbsent(key,k->new UiButtonMotion());
        long now=System.nanoTime();
        if (pressed && !key.equals(down)) { down=key; m.pointerPressed(now); }
        m.update(true,hover,pressed,now);
        UiPainter.button(canvas,m.brightness(),m.depth(),m.hover(),UiScale.BASE,1f,x,y,w,h);
    }
    @Override void arrow(int x,int y,boolean open,int color) {
        (open?UiIcon.CHEVRON_DOWN:UiIcon.CHEVRON_RIGHT).paint(canvas,UiColor.rgb(color),1f,x-2,y-2,14);
    }
}
