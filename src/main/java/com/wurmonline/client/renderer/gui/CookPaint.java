package com.wurmonline.client.renderer.gui;

import com.wurmonline.client.renderer.backend.Queue;
import com.wurmonline.client.renderer.gui.text.TextFont;
import com.wurmonline.client.renderer.gui.text.ChamomiloUiV1Fonts;
import com.wurmonline.client.renderer.gui.text.WurmCookBodyFont;
import org.chamomilo.wurm.ui.v1.UiDensity;
import org.chamomilo.wurm.ui.v1.UiCanvas;
import org.chamomilo.wurm.ui.v1.UiButtonMotion;
import org.chamomilo.wurm.ui.v1.UiButtonSelectionStyle;
import org.chamomilo.wurm.ui.v1.UiColor;
import org.chamomilo.wurm.ui.v1.UiPainter;
import com.wurmonline.client.resources.textures.Texture;
import com.wurmonline.client.resources.textures.ResourceTexture;
import com.wurmonline.client.resources.textures.ResourceTextureLoader;
import com.wurmonline.client.resources.textures.TextureLoader;
import com.wurmonline.client.resources.WurmCookUrl;
import java.util.HashMap;
import java.util.Map;

/** Vanilla renderer. Layout and interaction are shared with the Remastered renderer. */
class CookPaint {
    private static final int HEADING_PIXELS=18;
    static final int CREAM=0xf5ebd0, GOLD=0xf2cc81, HOVER=0xfff09a, GREEN=0xb6f79c, WARNING=0xffb184, ERROR=0xff9991;
    final WurmCookWindow body;
    Queue q;
    private ChamomiloUiV1Canvas cells;
    private final Map<String,ResourceTexture> artwork=new HashMap<>();
    CookPaint(WurmCookWindow body) { this.body=body; }
    void begin(Queue queue) { q=queue; }
    int size() { return 16; }
    String language() { return "en"; }
    TextFont fontAt(int pixels,boolean bold,boolean caption) {
        return caption?ChamomiloUiV1Fonts.caption(pixels,bold,UiDensity.HIGH):WurmCookBodyFont.get(pixels,bold);
    }
    TextFont font(boolean bold,boolean caption) { return fontAt(caption?16:size(),bold,caption); }
    int captionWidth(String text) { return font(true,true).getWidth(text); }
    int dataWidth(String text,boolean bold) { return font(bold,false).getWidth(text); }
    void hammer(int x,int y) { icon((short)742,"hammer",x,y,16); }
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
    UiCanvas queueCanvas() {
        if (cells==null) cells=new ChamomiloUiV1Canvas(body);
        return cells.begin(q);
    }
    void queueCell(CookQueueBar bar,int index,int x,int y,boolean lit,boolean enabled) {
        UiCanvas canvas=queueCanvas();
        UiButtonMotion motion=bar.motion[index];
        UiPainter.button(canvas,motion.brightness(),motion.depth(),motion.hover(),bar.scale,1f,x,y,bar.cellW,bar.cellH);
        UiButtonSelectionStyle.GREEN.paint(canvas,lit,true,bar.scale,1f,x,y,bar.cellW,bar.cellH);
        UiColor color=UiButtonSelectionStyle.GREEN.captionColor(lit,enabled || lit,motion.hover());
        int rgb=(Math.round(color.red*255)<<16) | (Math.round(color.green*255)<<8) | Math.round(color.blue*255);
        styledLabel(bar.numbers[index],x,y+Math.round(motion.depth()*bar.scale.factor),bar.cellW,bar.cellH,rgb,
                lit,CookTypography.CENTER,true,bar.pixels);
    }
    void arrow(int x,int y,boolean open,int color) {
        for(int i=0;i<5;i++) {
            if (open) fill(x+i,y+3+i,9-2*i,1,color);
            else fill(x+2+i,y+3+i,1,9-2*i,color);
        }
    }
    void sortArrow(int x,int y,boolean down,int color) {
        for(int i=0;i<4;i++)fill(x+i,y+(down?i:3-i),7-2*i,1,color);
    }
    void star(int x,int y,boolean selected,boolean hover) {
        int[] px=new int[10],py=new int[10];int color=hover?HOVER:selected?GOLD:0x9a825d;
        for(int i=0;i<10;i++) {
            double angle=-Math.PI/2+i*Math.PI/5,r=i%2==0?7.5:3.2;
            px[i]=x+8+(int)Math.round(Math.cos(angle)*r);py[i]=y+8+(int)Math.round(Math.sin(angle)*r);
        }
        if(selected)for(int row=y;row<y+17;row++) {
            java.util.List<Integer> intersections=new java.util.ArrayList<>();
            for(int i=0,j=9;i<10;j=i++)if((py[i]>row)!=(py[j]>row))
                intersections.add(px[i]+(row-py[i])*(px[j]-px[i])/(py[j]-py[i]));
            java.util.Collections.sort(intersections);
            for(int i=0;i+1<intersections.size();i+=2)fill(intersections.get(i),row,intersections.get(i+1)-intersections.get(i)+1,1,color);
        }
        for(int i=0;i<10;i++) {
            int j=(i+1)%10,steps=Math.max(Math.abs(px[j]-px[i]),Math.abs(py[j]-py[i]));
            for(int k=0;k<=steps;k++)fill(px[i]+(px[j]-px[i])*k/Math.max(1,steps),py[i]+(py[j]-py[i])*k/Math.max(1,steps),1,1,color);
        }
    }
    void icon(short id,int x,int y,int side) {
        if (id<0 || side<1) return;
        drawIcon(InventoryListComponent.getIcon(id),x,y,side);
    }
    void drawIcon(Texture img,int x,int y,int side) {
        if (img!=null) Renderer.texturedQuadAlphaBlend(q,img,1f,1f,1f,1f,x,y,side,side,0f,0f,1f,1f);
    }
    void recipeIcon(Recipe recipe,int x,int y,int side) {
        if (recipe==CookWater.SALT) art("inv-sea-salt",x,y,side,side);
        else standardRecipeIcon(recipe,x,y,side);
    }
    void standardRecipeIcon(Recipe recipe,int x,int y,int side) {
        icon(recipe.getIcon(),recipe.getName(),x,y,side);
    }
    void icon(short id,String name,int x,int y,int side) {
        if(!CookArt.paint(this,name,x,y,side))icon(id,x,y,side);
    }
    Texture dragIcon(short id,String name) {
        // The HUD draws a whole texture. The kitchen also ships individual
        // icons for atlas cells such as gravy and stock (both WU icon 568).
        String key=CookArt.key(name);
        if (key!=null && new WurmCookUrl(CookArt.path("inv-"+key)).exists()) return artwork("inv-"+key);
        return id<0?null:InventoryListComponent.getIcon(id);
    }
    void art(String key,int x,int y,int w,int h) { art(key,x,y,w,h,0f,0f,1f,1f); }
    // The Wurm texture matrix takes an offset and scale, not two corners.
    void cell(String key,int x,int y,int side,int index,int columns) {
        float scale=1f/columns;
        art(key,x,y,side,side,(index%columns)*scale,(index/columns)*scale,scale,scale);
    }
    Texture artwork(String key) {
        return artwork.computeIfAbsent(key,k->ResourceTextureLoader.getInternalTexture(
                new WurmCookUrl(CookArt.path(k)),TextureLoader.Filter.LINEAR,false,false,false));
    }
    void art(String key,int x,int y,int w,int h,float u,float v,float du,float dv) {
        Renderer.texturedQuadAlphaBlend(q,artwork(key),1f,1f,1f,1f,x,y,w,h,u,v,du,dv);
    }
    void label(String s,int x,int y,int w,int h,int rgb,boolean bold,boolean center,boolean caption) {
        styledLabel(s,x,y,w,h,rgb,bold,center?CookTypography.CENTER:CookTypography.LEFT,caption,caption?16:size());
    }
    void small(String s,int x,int y,int w,int h,int rgb,boolean bold,boolean right) {
        styledLabel(s,x,y,w,h,rgb,bold,right?CookTypography.RIGHT:CookTypography.LEFT,false,Math.max(12,size()-2));
    }
    void emphasis(String s,int x,int y,int w,int h,int rgb,boolean right) {
        styledLabel(s,x,y,w,h,rgb,true,right?CookTypography.RIGHT:CookTypography.LEFT,false,size()+2);
    }
    void heading(String s,int x,int y,int w,int h,int rgb,boolean center) {
        styledLabel(s,x,y,w,h,rgb,true,center?CookTypography.CENTER:CookTypography.LEFT,true,HEADING_PIXELS);
    }
    void catalogHeading(String text,int x,int y,int w) {
        heading(text,x,y,w,28,GOLD,true);
        // Keep the translated title centered. Only the ornaments shrink or disappear.
        int advance=fontAt(HEADING_PIXELS,true,true).getWidth(text);
        java.awt.Rectangle ink=CookTypography.ink(text,HEADING_PIXELS,true,true);
        int extent=Math.max(advance,ink.x+ink.width)-Math.min(0,ink.x);
        int space=(w-extent)/2-10, width=Math.min(112,space);
        if (width<60) return;
        int height=Math.round(width*30f/112), top=y+(28-height)/2;
        art(CookArt.CATALOG_BOOK,x+space-width,top,width,height);
        art(CookArt.CATALOG_QUILL,x+w-space,top,width,height);
    }
    void number(String s,int x,int y,int w,int h,int rgb) {
        styledLabel(s,x,y,w,h,rgb,false,CookTypography.RIGHT,false,size());
    }
    void captionRight(String s,int x,int y,int w,int h,int rgb) {
        styledLabel(s,x,y,w,h,rgb,true,CookTypography.RIGHT,true,16);
    }
    void styledLabel(String s,int x,int y,int w,int h,int rgb,boolean bold,int alignment,boolean caption,int pixels) {
        if(w<5||h<1||s==null||s.isEmpty())return;
        TextFont f=fontAt(pixels,bold,caption);
        if(f.getWidth(s)>w) {
            int lo=0,hi=s.length();
            while(lo<hi) {
                int mid=(lo+hi+1)/2;
                if(f.getWidth(s.substring(0,mid)+"\u2026")<=w)lo=mid;else hi=mid-1;
            }
            if(lo>0&&Character.isHighSurrogate(s.charAt(lo-1)))lo--;
            s=s.substring(0,lo)+"\u2026";
            if(f.getWidth(s)>w)return;
        }
        f.moveTo(x+CookTypography.textX(s,pixels,bold,caption,w,f.getWidth(s),alignment),
                y+CookTypography.baseline(h,pixels,caption));
        f.paint(q,s,((rgb>>16)&255)/255f,((rgb>>8)&255)/255f,(rgb&255)/255f,1f);
    }
}
