package com.wurmonline.client.renderer.gui;

import java.awt.Font;
import java.awt.Rectangle;
import java.awt.font.FontRenderContext;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import org.chamomilo.wurm.ui.v1.UiDensity;
import org.chamomilo.wurm.ui.v1.UiTypography;

/** Baseline coordinates and visible-ink placement shared by the native and offline painters. */
final class CookTypography {
    static final int LEFT=0,CENTER=1,RIGHT=2;
    private static final FontRenderContext CONTEXT=new FontRenderContext(null,true,false);
    private static final Map<Integer,Font> FONTS=new HashMap<>();
    private static final Map<Integer,Rectangle> ENVELOPES=new HashMap<>();
    private static final Map<String,Rectangle> INK=new LinkedHashMap<String,Rectangle>(256,.75f,true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String,Rectangle> e){return size()>512;}
    };
    static Font font(int pixels,boolean bold,boolean caption) {
        int key=pixels+(bold?256:0)+(caption?512:0);
        return FONTS.computeIfAbsent(key,k->UiTypography.font(14,bold,caption?UiDensity.HIGH:UiDensity.LOW).deriveFont((float)pixels));
    }
    static Rectangle ink(String text,int pixels,boolean bold,boolean caption) {
        String key=pixels+":"+bold+":"+caption+":"+text;
        return INK.computeIfAbsent(key,k->font(pixels,bold,caption).createGlyphVector(CONTEXT,text).getPixelBounds(CONTEXT,0,0));
    }
    static int baseline(int height,int pixels,boolean caption) {
        int key=pixels+(caption?512:0);
        Rectangle box=ENVELOPES.computeIfAbsent(key,k->{
            String sample=caption?"H0123456789":"Hgjpqy0123456789";
            return ink(sample,pixels,false,caption).union(ink(sample,pixels,true,caption));
        });
        return Math.round((height-box.height)/2f-box.y);
    }
    static int textX(String text,int pixels,boolean bold,boolean caption,int width,int advance,int alignment) {
        Rectangle box=ink(text,pixels,bold,caption);
        int left=Math.min(0,box.x),right=Math.max(advance,box.x+box.width),extent=right-left;
        return (alignment==CENTER?Math.round((width-extent)/2f):alignment==RIGHT?width-extent:0)-left;
    }
}
