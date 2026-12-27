package com.wurmonline.client.renderer.gui;

import com.wurmonline.client.renderer.backend.Queue;
import com.wurmonline.client.resources.textures.Texture;
import org.wurmhighres.client.NativeItemIcons;
import org.chamomilo.remastered.ui.kc8a90a7abec53cc6.*;
import org.highreshud.client.i18n.HudMessages;
import java.util.HashMap;
import java.util.Map;

/** Resolve the same private SDK as the Remastered window. Never included in the vanilla path. */
class CookHighResPaint extends CookPaint {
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
    @Override int size() { return HighResWindowIntegration.dataFontPixels(book,16); }
    @Override String language() { return HudMessages.language(); }
    private boolean cookbookAvailable=true, namesAvailable=true;
    @Override void standardRecipeIcon(Recipe recipe,int x,int y,int side) {
        Texture texture=recipeTexture(recipe,side);
        if(texture!=null)drawIcon(texture,x,y,side);
        else super.icon(recipe.getIcon(),recipe.getName(),x,y,side);
    }
    Texture recipeTexture(Recipe recipe,int side) {
        short id=recipe.getRecipeId();
        // Only WU references encode a stock ID. SK cards and local actions use the exact name.
        if(CookDanky.reference(recipe) && id>-10000)id=(short)-id;
        return catalogTexture(id,recipe.getIcon(),recipe.getName(),side);
    }
    @Override void icon(short id,String name,int x,int y,int side) {
        Texture texture=catalogTexture((short)-1,id,name,side);
        if(texture!=null)drawIcon(texture,x,y,side);
        else super.icon(id,name,x,y,side);
    }
    @Override Texture dragIcon(short id,String name) {
        Texture texture=catalogTexture((short)-1,id,name,16);
        return texture!=null?texture:super.dragIcon(id,name);
    }
    Texture catalogTexture(short recipe,short icon,String name,int side) {
        // The original atlas index (including zero), case and preparation state identify the artwork.
        if(recipe>=0 && cookbookAvailable)try {
            Texture dish=NativeItemIcons.overrideCookbook(recipe,icon,name,null,side);
            // Some Danky aliases are indexed with an unspecified icon. Keep
            // the actual product icon for inventory matching and vanilla.
            if (dish==null && icon!=0) dish=NativeItemIcons.overrideCookbook(recipe,(short)0,name,null,side);
            if(dish!=null)return dish;
        } catch(LinkageError missingCookbook) {
            // Some HUD versions provide only the item catalogue.
            cookbookAvailable=false;
        }
        if(namesAvailable)try {
            Texture item=NativeItemIcons.overrideByName(icon,name,null,side);
            if (item==null && icon!=0) item=NativeItemIcons.overrideByName((short)0,name,null,side);
            if (item==null && name!=null && name.regionMatches(true,0,"Any ",0,4)
                    && CookDairy.find(name.substring(4))!=null)
                item=NativeItemIcons.overrideByName(icon,name.substring(4),null,side);
            if(item!=null)return item;
            CookFish fish=CookFish.parse(name);
            if(fish!=null)return NativeItemIcons.overrideByName(
                    fish.fillet?CookFish.FILLET:CookFish.WHOLE,fish.iconName(),null,side);
        } catch(LinkageError missingIcons) {
            namesAvailable=false;
        }
        return null;
    }
    @Override void hammer(int x,int y) {
        super.hammer(x,y);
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
