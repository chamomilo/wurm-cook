package com.wurmonline.client.renderer.gui;

public final class CookLayoutProbe {
    public static void main(String[] args) {
        HeadsUpDisplay hud = new HeadsUpDisplay(null, null);
        WurmComponent.hud = hud;
        WurmComponent.SCREEN_WIDTH = 1920;
        WurmComponent.SCREEN_HEIGHT = 1080;
        RecipeListWindow book = new RecipeListWindow(null);
        book.setComponent(new FlexComponent("previous content", 0, 0, 360, 240) { });
        book.setLocation(0, 0, 360, 240);
        WurmCookWindow.prepare(book);
        FlexComponent image = book.getComponent();
        if (!(image instanceof WurmCookWindow) || image.width < 1100 || image.height != 619)
            throw new AssertionError("Kitchen size: " + image.width + "x" + image.height);
        WurmCookWindow.prepare(book);
        if (image != book.getComponent()) throw new AssertionError("Duplicate kitchen");
        HighResNativeWindow skin = HighResWindowIntegration.skin(book);
        if (!(skin instanceof WurmCookSkin)) throw new AssertionError("Missing Remastered controls");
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
        CookFeatureProbe.run(book,(WurmCookWindow)image);
        skin.close();
        if (hud.getWidth()!=123) throw new AssertionError("Not routed to Cookbook");
        System.out.println("PASS: kitchen " + image.width + "x" + image.height
                + ", native controls, maximize, collapse, restore, opacity and close.");
    }
}
