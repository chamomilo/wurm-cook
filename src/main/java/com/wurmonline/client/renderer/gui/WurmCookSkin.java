package com.wurmonline.client.renderer.gui;

import com.wurmonline.client.renderer.backend.Queue;

/** Compiled against Remastered. The provider owns the frame, controls and resizing. */
final class WurmCookSkin extends HighResNativeWindow {
    private WurmCookSkin(RecipeListWindow book) {
        super("wurm-cook", "Cookbook", book, book.getHud());
    }

    static void attachTo(RecipeListWindow book) {
        if (HighResWindowIntegration.skin(book) == null) {
            HighResWindowIntegration.attach(new WurmCookSkin(book));
        }
    }

    static boolean container(String model, int icon, String name) {
        return org.highreshud.client.craft.CraftCatalog.isWorldContainer(model, icon, name);
    }

    static void paint(RecipeListWindow book, Queue queue) {
        attachTo(book);
        HighResWindowIntegration.skin(book).render(queue);
    }

    @Override void close() { window.closePressed(); }
}
