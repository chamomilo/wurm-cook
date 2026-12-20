package com.wurmonline.client.renderer.gui;

import com.wurmonline.client.renderer.backend.Queue;
import com.wurmonline.client.renderer.gui.text.TextFont;
import com.wurmonline.client.resources.textures.Texture;

/** Vanilla renderer. Layout and interaction are shared with the Remastered renderer. */
class CookPaint {
    static final int CREAM=0xf5ebd0, GOLD=0xf2cc81, HOVER=0xfff09a, GREEN=0xb6f79c, WARNING=0xffb184;
    final WurmCookWindow body;
    Queue q;
    CookPaint(WurmCookWindow body) { this.body=body; }
    void begin(Queue queue) { q=queue; }
    int size() { return 15; }
    String language() { return "en"; }
    TextFont font(boolean bold,boolean caption) { return bold || caption ? body.textBold : body.text; }
    int captionWidth(String text) { return font(true,true).getWidth(text); }
    int dataWidth(String text,boolean bold) { return font(bold,false).getWidth(text); }
    void hammer(int x,int y) { icon((short)742,x,y,16); }
    void pin(int x,int y,boolean checked,boolean hover) {
        fill(x+3,y+3,18,18,hover?HOVER:checked?0x94c780:0xa77b44);
        fill(x+4,y+4,16,16,checked?0x286223:0x211206);
        if (checked) {
            for (int i=0;i<4;i++) fill(x+6+i,y+11+i,2,2,GREEN);
            for (int i=0;i<8;i++) fill(x+10+i,y+14-i,2,2,GREEN);
        }
    }
    void fill(int x,int y,int w,int h,int rgb) {
        if (w>0 && h>0) body.fillRect(q,((rgb>>16)&255)/255f,((rgb>>8)&255)/255f,(rgb&255)/255f,1f,x,y,w,h);
    }
    void panel(int x,int y,int w,int h,boolean wood) {
        fill(x,y,w,h,0xa7834f);
        fill(x+2,y+2,w-4,h-4,wood?0x3e2919:0x211c17);
    }
    void action(String key,int x,int y,int w,int h,boolean hover,boolean pressed) {
        fill(x,y,w,h,hover?HOVER:0xb18951);
        fill(x+2,y+2,w-4,h-4,pressed?0x3a2918:0x654222);
    }
    void arrow(int x,int y,boolean open,int color) {
        for(int i=0;i<5;i++) {
            if (open) fill(x+i,y+3+i,9-2*i,1,color);
            else fill(x+2+i,y+i,1,9-2*i,color);
        }
    }
    void icon(short id,int x,int y,int side) {
        if (id<0 || side<1) return;
        Texture img=InventoryListComponent.getIcon(id);
        if (img!=null) Renderer.texturedQuadAlphaBlend(q,img,1f,1f,1f,1f,x,y,side,side,0f,0f,1f,1f);
    }
    void label(String s,int x,int y,int w,int h,int rgb,boolean bold,boolean center,boolean caption) {
        if (w<5 || s==null || s.isEmpty()) return;
        TextFont f=font(bold,caption);
        if (f.getWidth(s)>w) {
            int lo=0, hi=s.length();
            while (lo<hi) {
                int mid=(lo+hi+1)/2;
                if (f.getWidth(s.substring(0,mid)+"…")<=w) lo=mid;
                else hi=mid-1;
            }
            s=s.substring(0,lo)+"…";
        }
        f.moveTo(x+(center?(w-f.getWidth(s))/2:0),y+(h-f.getHeight())/2+f.getAscent());
        f.paint(q,s,((rgb>>16)&255)/255f,((rgb>>8)&255)/255f,(rgb&255)/255f,1f);
    }
}
