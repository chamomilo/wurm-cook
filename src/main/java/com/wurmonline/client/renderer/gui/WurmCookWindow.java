package com.wurmonline.client.renderer.gui;

import com.wurmonline.client.renderer.backend.Queue;
import com.wurmonline.client.renderer.PickData;
import com.wurmonline.client.resources.WurmCookUrl;
import com.wurmonline.client.resources.textures.ResourceTexture;
import com.wurmonline.client.resources.textures.ResourceTextureLoader;
import com.wurmonline.client.resources.textures.TextureLoader;
import java.util.logging.Level;
import java.util.logging.Logger;

/** Native Cookbook body. It has no class dependency on the optional UI provider. */
public final class WurmCookWindow extends FlexComponent {
    private static final Logger LOG = Logger.getLogger("wurm-cook");
    private ResourceTexture texture;
    private boolean remastered;
    private boolean failed;
    final CookPanel panel;
    private CookPaint painter;

    private WurmCookWindow(RecipeListWindow book) {
        super("wurm-cook.kitchen", 0, 0, 1, 1);
        panel=new CookPanel(book);
        painter=new CookPaint(this);
    }

    public static void prepare(RecipeListWindow book) {
        if (book.getComponent() instanceof WurmCookWindow) return;
        HeadsUpDisplay owner = book.getHud();
        if (owner == null || owner.getWidth() < 240 || owner.getHeight() < 120) return;
        WurmCookWindow body = new WurmCookWindow(book);
        book.setComponent(body);
        book.setTitle("Cookbook");
        book.resizable = true;
        if (!book.minimized) {
            int screenW = owner.getWidth(), screenH = owner.getHeight();
            int imageW = Math.min(1100, Math.min(screenW * 9 / 10 - 10,
                    Math.round((screenH * 9 / 10 - 33) * 1100f/619)));
            int w = Math.max(230, imageW + 10);
            int h = Math.max(90, Math.round(imageW * 619f / 1100) + 33);
            book.setLocation(Math.max(0, (screenW - w) / 2), Math.max(0, (screenH - h) / 2), w, h);
        }
        try {
            Class.forName("com.wurmonline.client.renderer.gui.HighResNativeWindow",
                    false, WurmCookWindow.class.getClassLoader());
            WurmCookSkin.attachTo(book);
            body.painter=new CookHighResPaint(body,book);
            body.remastered = true;
            LOG.info("Using Wurm HUD Remastered window controls");
        } catch (ClassNotFoundException vanilla) {
            LOG.info("Using native Cookbook window controls");
        } catch (LinkageError incompatible) {
            LOG.log(Level.WARNING, "No compatible Remastered window API", incompatible);
        }
        book.layout();
    }

    public static boolean draw(RecipeListWindow book, Queue queue) {
        prepare(book);
        if (!(book.getComponent() instanceof WurmCookWindow)) return false;
        WurmCookWindow body = (WurmCookWindow) book.getComponent();
        if (!body.remastered) return false;
        // Remastered normally renders registered windows before this callback.
        // Cover the very first frame and a disabled global HUD renderer too.
        WurmCookSkin.paint(book, queue);
        return true;
    }

    @Override protected void renderComponent(Queue queue, float ignoredAlpha) {
        if (width <= 0 || height <= 0 || failed) return;
        if (texture == null) {
            try {
                texture = ResourceTextureLoader.getInternalTexture(new WurmCookUrl(),
                        TextureLoader.Filter.LINEAR, false, false, false);
            } catch (RuntimeException e) {
                failed = true;
                LOG.log(Level.SEVERE, "Could not load the kitchen background", e);
                return;
            }
        }
        int w = Math.min(width, Math.round(height * 1100f / 619));
        int h = Math.min(height, Math.round(width * 619f / 1100));
        int left=x+(width-w)/2, top=y+(height-h)/2;
        Renderer.texturedQuadAlphaBlend(queue, texture, 1f, 1f, 1f, 1f,
                left, top, w, h, 0f, 0f, 1f, 1f);
        painter.begin(queue);
        panel.draw(painter,remastered,left,top,w,h);
    }

    public static void pending(HeadsUpDisplay owner) {
        RecipeListWindow book=owner.getRecipeListWindow();
        if (book==null || !(book.getComponent() instanceof WurmCookWindow)) return;
        CookPanel panel=((WurmCookWindow)book.getComponent()).panel;
        if (panel.output.busy()) panel.poll(false);
    }

    @Override public void pick(PickData data,int px,int py) { panel.pick(data,px,py); }
    @Override public void leftPressed(int px,int py,int count) { panel.down(px,py); }
    @Override public void leftReleased(int px,int py) { panel.up(px,py); }
    @Override public void mouseMoved(int px,int py) { panel.move(px,py); }
    @Override public void mouseDraggedOver(int px,int py) { panel.move(px,py); }
    @Override public void mouseDragged(int px,int py) { panel.drag(px,py); }
    @Override public void mouseWheeled(int px,int py,int delta) { panel.wheel(px,py,delta); }
    @Override public void mouseExited() { panel.move(-1,-1); panel.pressed=null; }
    @Override public void itemDropped(int px,int py,DraggableComponent item) { panel.drop(px,py,item); }
}
