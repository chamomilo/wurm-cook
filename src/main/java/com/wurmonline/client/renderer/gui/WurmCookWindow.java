package com.wurmonline.client.renderer.gui;

import com.wurmonline.client.renderer.backend.Queue;
import com.wurmonline.client.renderer.PickData;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.*;
import java.util.function.Consumer;

/** Native Cookbook body. It has no class dependency on the optional UI provider. */
public final class WurmCookWindow extends FlexComponent {
    private static final Logger LOG = Logger.getLogger("wurm-cook");
    private boolean remastered;
    final CookPanel panel;
    CookPaint painter;
    final ChamomiloUiV1TextField nameSearch,ingredientSearch;
    private boolean searchVisible;
    private final Map<String,ChamomiloUiV1TextField> tableSearch=new HashMap<>();
    private final Set<String> visibleTableSearch=new HashSet<>();

    private WurmCookWindow(RecipeListWindow book) {
        super("wurm-cook.kitchen", 0, 0, 1, 1);
        panel=new CookPanel(book);
        painter=new CookPaint(this);
        nameSearch=new ChamomiloUiV1TextField("cook.search.name",300,100,panel::searchName,s->panel.searchName(s));
        ingredientSearch=new ChamomiloUiV1TextField("cook.search.ingredient",300,100,panel::searchIngredient,s->panel.searchIngredient(s));
        nameSearch.parent=this;
        ingredientSearch.parent=this;
    }

    public static void prepare(RecipeListWindow book) {
        if (book.getComponent() instanceof WurmCookWindow) return;
        HeadsUpDisplay owner = book.getHud();
        if (owner == null || owner.getWidth() < 240 || owner.getHeight() < 120) return;
        WurmCookWindow body = new WurmCookWindow(book);
        book.setComponent(body);
        book.setTitle("Cooking");
        book.resizable = true;
        if (!book.minimized) {
            int screenW = owner.getWidth(), screenH = owner.getHeight();
            int imageW = Math.min(1280, Math.min(screenW * 9 / 10 - 10,
                    Math.round((screenH * 9 / 10 - 33) * 1280f/716)));
            int w = Math.max(230, imageW + 10);
            int h = Math.max(90, Math.round(imageW * 716f / 1280) + 33);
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
    public static void openContents(RecipeListWindow book) {
        if(book==null)return;
        prepare(book);
        if(book.getComponent() instanceof WurmCookWindow) {
            WurmCookWindow body=(WurmCookWindow)book.getComponent();body.panel.contents();body.clearSearch();
        }
    }
    public static boolean openFromBuild(HeadsUpDisplay owner,WWindow build) {
        RecipeListWindow book=owner.getRecipeListWindow();
        if(book==null)return false;
        if(book.minimized)book.toggleSize();
        owner.openRecipeListWindowVisible();
        openContents(book);
        if(build!=null)owner.hideComponent(build);
        return true;
    }

    @Override protected void renderComponent(Queue queue, float ignoredAlpha) {
        if (width <= 0 || height <= 0) return;
        painter.begin(queue);
        drawPanel(painter);
        nameSearch.setAvailable(searchVisible);ingredientSearch.setAvailable(searchVisible);
        for(Map.Entry<String,ChamomiloUiV1TextField> entry:tableSearch.entrySet())entry.getValue().setAvailable(visibleTableSearch.contains(entry.getKey()));
        if (searchVisible) { nameSearch.render(queue,1f); ingredientSearch.render(queue,1f); }
        for(String key:visibleTableSearch)tableSearch.get(key).render(queue,1f);
    }
    void drawPanel(CookPaint paint) {
        int w=Math.min(width,Math.round(height*1280f/716)),h=Math.min(height,Math.round(width*716f/1280));
        panel.draw(paint,remastered,x+(width-w)/2,y+(height-h)/2,w,h);
    }
    @Override public void gameTick() {
        if(searchVisible){nameSearch.gameTick();ingredientSearch.gameTick();}
        for(String key:visibleTableSearch)tableSearch.get(key).gameTick();
    }

    public static boolean stopCurrent(HeadsUpDisplay owner) {
        RecipeListWindow book=owner==null?null:owner.getRecipeListWindow();
        return book!=null && book.getComponent() instanceof WurmCookWindow &&
                ((WurmCookWindow)book.getComponent()).panel.stopCurrent();
    }

    public static void pending(HeadsUpDisplay owner) {
        RecipeListWindow book=owner.getRecipeListWindow();
        if (book==null || !(book.getComponent() instanceof WurmCookWindow)) return;
        WurmCookWindow body=(WurmCookWindow)book.getComponent();
        body.panel.tick(owner.isComponentEnabled(book),body.remastered,CookPanel.now());
    }

    @Override public void pick(PickData data,int px,int py) { panel.pick(data,px,py); }
    @Override public void leftPressed(int px,int py,int count) { panel.down(px,py);if(count>=2)panel.doubleClick(px,py); }
    @Override public void leftReleased(int px,int py) { panel.up(px,py); }
    @Override public void mouseMoved(int px,int py) { panel.move(px,py); }
    @Override public void mouseDraggedOver(int px,int py) { panel.move(px,py); }
    @Override public void mouseDragged(int px,int py) { panel.drag(px,py); }
    // HUD hit-tests with real coordinates, then calls mouseWheeled(0,0,delta).
    @Override public FlexComponent getComponentAt(int px,int py) {
        if (!contains(px,py)) return null;
        panel.move(px,py);
        if (searchVisible) {
            FlexComponent input=nameSearch.getComponentAt(px,py);
            if (input!=null) return input;
            input=ingredientSearch.getComponentAt(px,py);
            if (input!=null) return input;
        }
        for(String key:visibleTableSearch) {
            FlexComponent input=tableSearch.get(key).getComponentAt(px,py);
            if(input!=null)return input;
        }
        return this;
    }
    void hideSearch() { searchVisible=false;visibleTableSearch.clear(); }
    void tableSearch(String key,int x,int y,int w,Consumer<String> changed) {
        ChamomiloUiV1TextField field=tableSearch.get(key);
        if(field==null) {
            field=new ChamomiloUiV1TextField("cook.table."+key,w,100,changed,changed);
            field.parent=this;field.setPlaceholder("Filter");tableSearch.put(key,field);
        }
        if(field.width!=w||field.height!=24)field.resize(w,24);
        if(!visibleTableSearch.contains(key)) {field.setLocation(x,y,w,24);field.layout();}
        visibleTableSearch.add(key);
    }
    void showSearch(int x,int y,int w,int secondX) {
        searchVisible=true;
        nameSearch.setLocation(x,y,w,32); nameSearch.layout();
        ingredientSearch.setLocation(secondX,y,w,32); ingredientSearch.layout();
    }
    void clearSearch() {
        nameSearch.setText(""); ingredientSearch.setText("");
        panel.searchName(""); panel.searchIngredient("");
    }
    @Override public void mouseWheeled(int px,int py,int delta) { panel.wheel(delta); }
    @Override public void mouseExited() { panel.move(-1,-1); panel.pressed=null; }
    @Override public void itemDropped(int px,int py,DraggableComponent item) { panel.drop(px,py,item); }
}
