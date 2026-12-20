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
        if (pool.get(gui + "RecipeListWindow").getDeclaredMethod("renderComponent")
                .getAttribute("WurmCookWindowV1") == null) throw new AssertionError("Hook missing");
        for (String name : new String[]{"HeadsUpDisplay", "RecipeListWindow", "WurmCookWindow",
                "CookPanel", "CookRules", "CookTargets", "CookRecipes", "CookOutput"}) {
            loader.loadClass(gui + name).getDeclaredMethods();
        }
        if (highRes) {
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
            if (image.getWidth() != 1100 || image.getHeight() != 619) {
                throw new AssertionError("Wrong artwork");
            }
        }
        Files.createFile(Paths.get("loader.ok"));
        System.out.println("PASS: client mod loader, HUD bytecode, window classes, packaged PNG.");
    }
}
