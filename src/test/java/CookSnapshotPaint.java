package com.wurmonline.client.renderer.gui;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.util.*;
import javax.imageio.ImageIO;
import com.wurmonline.client.resources.textures.ImageTexture;
import com.wurmonline.client.resources.textures.Texture;
import org.chamomilo.wurm.ui.v1.*;

/** Offline rasterization of the production layout and assets; never a separate mockup. */
public final class CookSnapshotPaint extends CookHighResPaint implements UiCanvas {
    private static final Map<Texture,BufferedImage> uploaded=new IdentityHashMap<>();
    static BufferedImage pixels(Texture texture) {return uploaded.get(texture);}
    public static ImageTexture upload(BufferedImage image) {
        ImageTexture texture=new ImageTexture(uploaded.size()+1,null);
        texture.setNeedReinit(true); // deferred upload, just like the off-GL client path
        uploaded.put(texture,image);
        return texture;
    }
    private Texture drawn;
    final Map<Integer,Texture> recipeIcons=new HashMap<>();
    final Map<String,Texture> itemIcons=new HashMap<>();
    @Override void recipeIcon(Recipe recipe,int x,int y,int side) {
        drawn=null;
        super.recipeIcon(recipe,x,y,side);
        recipeIcons.put(side,drawn);
    }
    @Override void icon(short id,String name,int x,int y,int side) {
        drawn=null;
        super.icon(id,name,x,y,side);
        itemIcons.put(name,drawn);
    }
    @Override void drawIcon(Texture texture,int x,int y,int side) {
        drawn=texture;
        BufferedImage image=uploaded.get(texture);
        if(image!=null)g.drawImage(image,x,y,side,side,null);
        else icon((short)0,x,y,side);
    }
    final BufferedImage output;
    private final Graphics2D g;
    private final Map<String,BufferedImage> images=new HashMap<>();
    private final Font regular,bold,caption;
    CookSnapshotPaint(WurmCookWindow body) {
        super(body,null);
        output=new BufferedImage(body.width,body.height,BufferedImage.TYPE_INT_ARGB);
        g=output.createGraphics();g.translate(-body.x,-body.y);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        regular=font("AlegreyaSans-Regular.ttf",16);bold=font("AlegreyaSans-Bold.ttf",16);
        caption=font("AlegreyaSansSC-Bold.ttf",16);
    }
    private Font font(String name,int size) {
        try(InputStream in=getClass().getResourceAsStream("/org/chamomilo/wurm/ui/v1/fonts/"+name)) {
            return Font.createFont(Font.TRUETYPE_FONT,in).deriveFont((float)size);
        }catch(Exception e){throw new AssertionError(e);}
    }
    private BufferedImage image(String path) {
        return images.computeIfAbsent(path,p->{
            try(InputStream in=getClass().getResourceAsStream(p)) {
                if(in==null)throw new AssertionError("Missing "+p);
                return ImageIO.read(in);
            }catch(IOException e){throw new AssertionError(e);}
        });
    }
    @Override int size() {return 16;}
    @Override String language() {return "en";}
    @Override void arrow(int x,int y,boolean open,int color) {
        (open?UiIcon.CHEVRON_DOWN:UiIcon.CHEVRON_RIGHT).paint(this,UiColor.rgb(color),1f,x-2,y-2,14);
    }
    @Override int dataWidth(String text,boolean heavy) {return g.getFontMetrics(heavy?bold:regular).stringWidth(text);}
    @Override int captionWidth(String text) {return g.getFontMetrics(caption).stringWidth(text);}
    @Override void fill(int x,int y,int w,int h,int rgb) {g.setColor(new Color(rgb));g.fillRect(x,y,w,h);}
    @Override public void fill(UiColor c,float alpha,int x,int y,int w,int h) {
        g.setComposite(AlphaComposite.SrcOver.derive(alpha));g.setColor(new Color(c.red,c.green,c.blue));g.fillRect(x,y,w,h);g.setComposite(AlphaComposite.SrcOver);
    }
    @Override public boolean texture(UiAsset asset,float tint,float alpha,int x,int y,int w,int h,float u0,float v0,float u1,float v1) {
        draw(image(asset.path()),x,y,w,h,u0,v0,u1,v1);return true;
    }
    private void draw(BufferedImage image,int x,int y,int w,int h,float u0,float v0,float u1,float v1) {
        int iw=image.getWidth(),ih=image.getHeight();
        g.drawImage(image,x,y,x+w,y+h,Math.round(u0*iw),Math.round(v0*ih),Math.round(u1*iw),Math.round(v1*ih),null);
    }
    @Override void art(String key,int x,int y,int w,int h,float u,float v,float du,float dv) {
        draw(image("/"+CookArt.path(key)),x,y,w,h,u,v,u+du,v+dv);
    }
    @Override void panel(int x,int y,int w,int h,boolean wood) {
        UiPainter.background(this,wood?UiBackground.WALNUT:UiBackground.LEATHER,1f,x,y,w,h);
        UiPainter.frame(this,wood?5:3,1f,x,y,w,h);
    }
    @Override void action(String key,int x,int y,int w,int h,boolean hot,boolean pressed) {
        UiPainter.button(this,hot?1.12f:1f,pressed?1f:0f,hot?1f:0f,UiScale.BASE,1f,x,y,w,h);
    }
    @Override UiCanvas queueCanvas() { return this; }
    @Override void icon(short id,int x,int y,int side) {fill(x,y,side,side,0x443423);}
    @Override void styledLabel(String text,int x,int y,int w,int h,int rgb,boolean heavy,int alignment,boolean cap,int pixels) {
        if(w<=0||h<=0)return;
        g.setFont(CookTypography.font(pixels,heavy,cap));FontMetrics fm=g.getFontMetrics();
        if(fm.stringWidth(text)>w) {
            String source=text;int end=source.length();
            while(end>0&&fm.stringWidth(source.substring(0,end)+"\u2026")>w)end--;
            text=source.substring(0,end)+"\u2026";
        }
        g.setColor(new Color(rgb));g.drawString(text,
                x+CookTypography.textX(text,pixels,heavy,cap,w,fm.stringWidth(text),alignment),
                y+CookTypography.baseline(h,pixels,cap));
    }
    void save(String path) {
        body.drawPanel(this);
        if(CookRecipes.<Boolean>read(CookRecipes.field(WurmCookWindow.class,"searchVisible"),body)) {
            editor(body.nameSearch,"");editor(body.ingredientSearch,"");
        }
        Map<String,ChamomiloUiV1TextField> fields=CookRecipes.read(CookRecipes.field(WurmCookWindow.class,"tableSearch"),body);
        Set<String> visible=CookRecipes.read(CookRecipes.field(WurmCookWindow.class,"visibleTableSearch"),body);
        for(String key:visible)editor(fields.get(key),body.panel.tr("Filter"));
        if(body.volume.visible)editor(body.volume.field,"");
        write(path,output);
    }
    void saveItemList(String path,WurmDropdownPopup popup,CookItemList list,long elapsedMs) {
        body.drawPanel(this);
        UiPainter.background(this,UiBackground.LEATHER,1f,popup.x,popup.y,popup.width,popup.height);
        list.draw(this,elapsedMs);
        if (list.filter!=null) editor(list.filter,body.panel.tr("Filter"));
        UiPainter.frame(this,3,1f,popup.x,popup.y,popup.width,popup.height);
        int left=Math.max(0,popup.x-body.x-12),top=Math.max(0,popup.y-body.y-160);
        write(path,output.getSubimage(left,top,Math.min(popup.width+24,output.getWidth()-left),
                  Math.min(Math.max(300,popup.y+popup.height-body.y-top+12),output.getHeight()-top)));
    }
    private void write(String path,BufferedImage image) {
        g.dispose();
        try {ImageIO.write(image,"png",new File(path));}catch(IOException e){throw new AssertionError(e);}
    }
    private void editor(ChamomiloUiV1TextField field,String placeholder) {
        UiPainter.background(this,UiBackground.SOLID,1f,field.x,field.y,field.width,field.height);
        label(field.value().isEmpty()?placeholder:field.value(),field.x+7,field.y,field.width-14,field.height,
                field.value().isEmpty()?0x9a825d:CREAM,false,false,false);
        UiPainter.frame(this,3,1f,field.x,field.y,field.width,field.height);
    }
}
