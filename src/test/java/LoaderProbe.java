import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.List;
import javax.imageio.ImageIO;
import javassist.ClassPool;
import org.gotti.wurmunlimited.modloader.ModLoader;
import org.gotti.wurmunlimited.modloader.classhooks.HookManager;
import org.gotti.wurmunlimited.modloader.interfaces.ModEntry;
import org.gotti.wurmunlimited.modloader.interfaces.WurmClientMod;

/** Run in an isolated launcher layout, with or without the UI provider. */
public final class LoaderProbe {
    public static void main(String[] args) throws Exception {
        HookManager hooks = HookManager.getInstance();
        javassist.Loader loader = hooks.getLoader();
        loader.delegateLoadingOf("javassist.");
        loader.delegateLoadingOf("org.gotti.wurmunlimited.modloader.");
        List<? extends ModEntry<WurmClientMod>> mods =
                new ModLoader().loadModsFromModDir(Paths.get("mods"));
        boolean highRes = "remastered".equals(args[1]);
        int cook = highRes ? 1 : 0;
        if (mods.size() != cook + 1 || !"wurm-cook".equals(mods.get(cook).getName())
                || !args[0].equals(mods.get(cook).getWurmMod().getVersion())) {
            throw new AssertionError("Wrong mod or version");
        }
        if (highRes && !mods.get(0).getName().equals("wurm-hud-remastered"))
            throw new AssertionError("Remastered must load first");
        String gui = "com.wurmonline.client.renderer.gui.";
        ClassPool pool = hooks.getClassPool();
        if (pool.get(gui+"HeadsUpDisplay").getDeclaredMethod("addInventoryWindow")
                .getAttribute("WurmCookScanV1")==null) throw new AssertionError("Inventory scan hook missing");
        String inventory="com.wurmonline.client.game.inventory.InventoryMetaWindow";
        String item="com.wurmonline.client.game.inventory.InventoryMetaItem";
        if (pool.get(item).getDeclaredMethod("updateDisplayName").getAttribute("WurmCookFoodNamesV1")==null)
            throw new AssertionError("Food display hook missing");
        if (highRes) Files.write(Paths.get("inventoryItem.class"),pool.get(item).toBytecode());
        loader.loadClass(item).getDeclaredMethods();
        loader.loadClass(gui+"CookFoodNames").getDeclaredMethods();
        if (highRes) Files.write(Paths.get("inventory.class"),pool.get(inventory).toBytecode());
        loader.loadClass(inventory).getDeclaredMethods();
        String connection="com.wurmonline.client.comm.SimpleServerConnectionClass";
        if (highRes) Files.write(Paths.get("connection.class"),pool.get(connection).toBytecode());
        loader.loadClass(connection).getDeclaredMethods();
        if (pool.get(gui+"HeadsUpDisplay").getMethod("textMessage","(Ljava/lang/String;FFFLjava/lang/String;)V")
                .getAttribute("WurmCookJugV1")==null) throw new AssertionError("Jug volume acknowledgement missing");
        if (pool.get(gui+"HeadsUpDisplay").getDeclaredMethod("addDynamicComponent")
                .getAttribute("WurmCookBulkV1")==null) throw new AssertionError("Bulk form hook missing");
        if (pool.get(gui + "RecipeListWindow").getDeclaredMethod("renderComponent")
                .getAttribute("WurmCookWindowV1") == null) throw new AssertionError("Hook missing");
        if (pool.get(gui+"PlayerStateButtons").getDeclaredMethod("leftReleased")
                .getAttribute("WurmCookQuickBarV1")==null) throw new AssertionError("Quick Bar release hook missing");
        // Run the real transformed input methods in the disposable GUI test JVM.
        if (highRes) Files.write(Paths.get("quickbar.class"),pool.get(gui+"PlayerStateButtons").toBytecode());
        javassist.CtClass player=pool.get("com.wurmonline.client.game.PlayerObj");
        if (player.getDeclaredMethod("toggleKey").getAttribute("WurmCookStopV1")==null)
            throw new AssertionError("Cooking queue stop hook missing");
        if (highRes) Files.write(Paths.get("player.class"),player.toBytecode());
        loader.loadClass(player.getName()).getDeclaredMethods();
        for (String name : new String[]{"HeadsUpDisplay", "RecipeListWindow", "WurmCookWindow",
                "CookPanel", "CookRules", "CookTargets", "CookScan", "CookRecipes", "CookOutput",
                "CookPair", "CookQueueBar", "CookPaint", "PlayerStateButtons"}) {
            loader.loadClass(gui + name).getDeclaredMethods();
        }
        if (highRes) {
            if(pool.get(gui+"HighResBuildWindow").getDeclaredMethod("selectCooking")
                    .getAttribute("WurmCookRoutingV1")==null)throw new AssertionError("Remastered Cooking button hook missing");
            Class<?> skin = loader.loadClass(gui + "WurmCookSkin");
            skin.getDeclaredMethods();
            if (skin.getSuperclass() != loader.loadClass(gui + "HighResNativeWindow"))
                throw new AssertionError("Missing link to Remastered");
            System.out.println("PASS: wurm-hud-remastered " + mods.get(0).getWurmMod().getVersion()
                    + " -> wurm-cook " + args[0]);
        }
        Class<?> url = loader.loadClass("com.wurmonline.client.resources.WurmCookUrl");
        try (InputStream stream = (InputStream) url.getMethod("outputRules").invoke(null)) {
            if (stream.read()<0) throw new AssertionError("Missing output flags");
        }
        Object asset = url.newInstance();
        if (!Boolean.TRUE.equals(url.getMethod("exists").invoke(asset))) throw new AssertionError("PNG missing");
        try (InputStream stream = (InputStream) url.getMethod("openStream").invoke(asset)) {
            BufferedImage image = ImageIO.read(stream);
            if (image.getWidth() != 427 || image.getHeight() != 716) {
                throw new AssertionError("Wrong artwork");
            }
        }
        for (String name : new String[]{"wurm-kitchen.png","book-of-recipes.png","catalog-book.png","catalog-quill.png"}) {
            boolean heading=name.startsWith("catalog-");
            Object banner=url.getConstructor(String.class).newInstance("org/chamomilo/wurmcook/art/"+name);
            try (InputStream stream=(InputStream)url.getMethod("openStream").invoke(banner)) {
                BufferedImage image=ImageIO.read(stream);
                if (image==null || image.getWidth()!=(heading?112:579) || image.getHeight()!=(heading?30:46)
                        || !image.getColorModel().hasAlpha())
                    throw new AssertionError("Invalid banner "+name);
                // The wood must show through the scrollwork as well as around its outline.
                int clear=0,ink=0;
                for(int y=0;y<image.getHeight();y++) for(int x=0;x<image.getWidth();x++) {
                    int alpha=image.getRGB(x,y)>>>24;
                    if (alpha<8) clear++;
                    if (alpha>200) ink++;
                }
                if (clear<image.getWidth()*image.getHeight()/3 || ink<image.getWidth()*image.getHeight()/6)
                    throw new AssertionError("Missing transparent cutouts or lettering in "+name);
            }
        }
        Files.createFile(Paths.get("loader.ok"));
        System.out.println("PASS: client mod loader, HUD bytecode, window classes and transparent kitchen ornaments.");
    }
}
