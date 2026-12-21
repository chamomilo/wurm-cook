package com.wurmonline.client.renderer.gui;

import com.wurmonline.client.renderer.backend.Queue;
import com.wurmonline.client.resources.textures.Texture;
import org.wurmhighres.client.NativeItemIcons;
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
    @Override int size() { return HighResWindowIntegration.dataFontPixels(book,16); }
    @Override String language() { return HudMessages.language(); }
    private boolean iconsAvailable=true;
    @Override void recipeIcon(Recipe recipe,int x,int y,int side) {
        if(CookArt.paint(this,recipe.getName(),x,y,side))return;
        Texture texture=recipeTexture(recipe,side);
        if(texture!=null)drawIcon(texture,x,y,side);
        else icon(recipe.getIcon(),x,y,side);
    }
    Texture recipeTexture(Recipe recipe,int side) {
        short id=recipe.getRecipeId();
        // Only WU reference cards encode a stock recipe as a negative ID.
        if(CookDanky.reference(recipe) && id>-10000)id=(short)-id;
        return catalogTexture(id,recipe.getIcon(),recipe.getName(),side);
    }
    @Override void icon(short id,String name,int x,int y,int side) {
        if(CookArt.paint(this,name,x,y,side))return;
        Texture texture=catalogTexture((short)-1,id,name,side);
        if(texture!=null)drawIcon(texture,x,y,side);
        else icon(id,x,y,side);
    }
    Texture catalogTexture(short recipe,short icon,String name,int side) {
        CookFish fish=CookFish.parse(name);
        if(fish!=null)icon=fish.fillet?CookFish.FILLET:CookFish.WHOLE;
        Texture texture=null;
        if(iconsAvailable)try {
            if(recipe>=0)texture=NativeItemIcons.overrideCookbook(recipe,icon,name,null,side);
            if(texture==null)texture=NativeItemIcons.overrideByName(icon,fish==null?name:fish.iconName(),null,side);
        } catch(LinkageError missingIcons) {
            // Older HUD versions can ship the window controls without the icon module.
            iconsAvailable=false;
        }
        return texture;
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
