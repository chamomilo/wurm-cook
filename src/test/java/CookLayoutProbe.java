package com.wurmonline.client.renderer.gui;

public final class CookLayoutProbe {
    public static final java.util.Set<String> painted=new java.util.HashSet<>();
    public static int bookToggles;
    public static HeadsUpDisplay keyHud;
    public static int stops,menus;
    public static com.wurmonline.client.comm.SimpleServerConnectionClass server;
    static final java.util.List<String> answers=new java.util.ArrayList<>();
    public static void captureAnswer(java.util.Map<String,String> values,String button) {
        answers.add(values.get("id")+"/"+values.get("items")+"/"+values.get("numstext")+"/"+button);
    }

    private static void checkQuickBar(WurmCookWindow body) {
        PlayerStateButtons bar=new PlayerStateButtons();
        bar.setPosition(20,980);
        PlayerStateButtons.StateButtonsProperties cooking=PlayerStateButtons.StateButtonsProperties.COOKING;
        int x=bar.x+cooking.getXPosition()+16,y=bar.y+cooking.getYPosition()+16;
        java.lang.reflect.Field last=CookRecipes.field(PlayerStateButtons.class,"lastPressedButton");
        bar.leftPressed(x,y,1);
        if(CookRecipes.read(last,bar)!=cooking)throw new AssertionError("Cookbook must animate on press");
        bar.leftReleased(x,y);
        if(bookToggles!=1 || CookRecipes.read(last,bar)!=null)throw new AssertionError("Stale button after opening");
        body.leftPressed(body.x+100,body.y+100,1);
        if(CookRecipes.read(last,bar)!=null)throw new AssertionError("Window click replays Cookbook gesture");
        body.leftReleased(body.x+100,body.y+100);
        bar.leftPressed(x,y,1);
        bar.leftReleased(body.x+100,body.y+100);
        if(bookToggles!=1 || CookRecipes.read(last,bar)!=null)throw new AssertionError("Cancelled Cookbook gesture");
        bar.leftPressed(x,y,1);bar.leftReleased(x,y);
        if(bookToggles!=2 || CookRecipes.read(last,bar)!=null)throw new AssertionError("Second real click");
        System.out.println("PASS: Quick Bar Cookbook press, release, unrelated window click, drag cancellation and reopening.");
    }

    private static void checkCatalog(WurmCookWindow body) {
        CookPaint paint=new CookPaint(body) {
            @Override int size() {return body.painter.size();}
            @Override void fill(int x,int y,int w,int h,int rgb) {}
            @Override void art(String key,int x,int y,int w,int h,float u0,float v0,float u1,float v1) {}
            @Override void icon(short id,int x,int y,int side) {}
        };
        painted.clear();
        body.drawPanel(paint);
        if(!painted.contains("Recipe name") || !painted.contains("Ingredient") || !painted.contains("Choose a chapter"))
            throw new AssertionError("Missing Cookbook labels: "+painted);
    }

    public static void main(String[] args) {
        HeadsUpDisplay hud = new HeadsUpDisplay(null, null);
        keyHud=hud;
        WurmComponent.hud = hud;
        WurmComponent.SCREEN_WIDTH = 1920;
        WurmComponent.SCREEN_HEIGHT = 1080;
        RecipeListWindow book = new RecipeListWindow(null);
        try {CookRecipes.field(HeadsUpDisplay.class,"recipeListWindow").set(hud,book);}
        catch(IllegalAccessException e){throw new AssertionError(e);}
        book.setComponent(new FlexComponent("previous content", 0, 0, 360, 240) { });
        book.setLocation(0, 0, 360, 240);
        WurmCookWindow.prepare(book);
        FlexComponent image = book.getComponent();
        if (!(image instanceof WurmCookWindow) || image.width < 1280 || image.height != 716)
            throw new AssertionError("Kitchen size: " + image.width + "x" + image.height);
        WurmCookWindow.prepare(book);
        if (image != book.getComponent()) throw new AssertionError("Duplicate kitchen");
        HighResNativeWindow skin = HighResWindowIntegration.skin(book);
        if (!(skin instanceof WurmCookSkin)) throw new AssertionError("Missing Remastered controls");
        if (!"WURM KITCHEN".equals(book.getTitle()) || !book.getTitle().equals(skin.caption()))
            throw new AssertionError("Inconsistent kitchen title");
        HighResNativeWindow.Header header = skin.header;
        for (FlexComponent element : new FlexComponent[]{header.decrease, header.increase, header.opacity,
                header.collapse, header.maximize, header.close}) {
            if (element.width < 20 || element.height < 20 ||
                    header.getComponentAt(element.x+10, element.y+10) != element)
                throw new AssertionError("Header button: " + element.name);
        }
        int width=book.width, height=book.height;
        skin.maximize();
        if (book.width <= width) throw new AssertionError("Maximize");
        skin.maximize();
        if (book.width!=width || book.height!=height) throw new AssertionError("Restore");
        skin.collapse();
        if (!book.minimized) throw new AssertionError("Collapse");
        skin.collapse();
        skin.opacityPercent(60);
        if (book.minimized || skin.opacityPercent()!=60) throw new AssertionError("Opacity/restore");
        skin.adjustDataFont(1);
        if (skin.dataFontOffset()!=1) throw new AssertionError("Increase reading size");
        skin.adjustDataFont(-1);
        if (skin.dataFontOffset()!=0) throw new AssertionError("Restore reading size");
        checkQuickBar((WurmCookWindow)image);
        CookFeatureProbe.run(book,(WurmCookWindow)image);
        CookInteractionProbe.run(book,(WurmCookWindow)image);
        WWindow build=new WWindow("Build menu"){};
        java.util.List<WurmComponent> components=CookRecipes.read(CookRecipes.field(HeadsUpDisplay.class,"components"),hud);
        components.add(build);
        if(!WurmCookWindow.openFromBuild(hud,build)||components.contains(build)||!components.contains(book))
            throw new AssertionError("Remastered Cooking must open Cookbook and hide Build menu");
        CookFeatureProbe.Trace route=new CookFeatureProbe.Trace((WurmCookWindow)image);route.draw();
        if(!route.seen.containsKey("Choose a chapter"))throw new AssertionError("Cooking opens recipe book contents");
        skin.maximize();
        route.draw();
        int[] banner=route.seen.get(CookArt.BOOK_BANNER);
        if (banner==null || banner[2]!=579 || banner[3]!=46)
            throw new AssertionError("Maximized banner: "+java.util.Arrays.toString(banner));
        System.out.println("PASS: maximized 1920x1080 kitchen uses the native 579x46 ornament size.");
        skin.maximize();
        for(int offset=-2;offset<=2;offset++) {
            skin.adjustDataFont(offset-skin.dataFontOffset());
            if(((WurmCookWindow)image).painter.size()!=16+offset)throw new AssertionError("Reading size "+offset);
            checkCatalog((WurmCookWindow)image);
        }
        skin.adjustDataFont(-2);
        WurmCookWindow.onOpen(book);
        checkCatalog((WurmCookWindow)image);
        System.out.println("PASS: Cookbook and Build > Cooking render with the legacy shared font API at 14-18 px.");
        System.out.println("PASS: Remastered Cooking resumes the current screen and hides the Build menu.");
        skin.close();
        if (hud.getWidth()!=123) throw new AssertionError("Not routed to Cookbook");
        System.out.println("PASS: kitchen " + image.width + "x" + image.height
                + ", native controls, maximize, collapse, restore, opacity and close.");
    }
}
