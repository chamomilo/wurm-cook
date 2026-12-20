package org.chamomilo.wurmcook;

import java.util.logging.Logger;
import javassist.ClassClassPath;
import javassist.ClassPool;
import javassist.CtClass;
import javassist.CtMethod;
import org.gotti.wurmunlimited.modloader.classhooks.HookManager;
import org.gotti.wurmunlimited.modloader.interfaces.PreInitable;
import org.gotti.wurmunlimited.modloader.interfaces.WurmClientMod;

/** Replace only Cookbook's content. The client owns the window and its toggle state. */
public final class WurmCookMod implements WurmClientMod, PreInitable {
    private static final String GUI = "com.wurmonline.client.renderer.gui.";

    @Override public void preInit() {
        ClassPool pool = HookManager.getInstance().getClassPool();
        pool.appendClassPath(new ClassClassPath(WurmCookMod.class));
        try {
            CtClass book = pool.get(GUI + "RecipeListWindow");
            CtMethod render = book.getDeclaredMethod("renderComponent");
            if (render.getAttribute("WurmCookWindowV1") != null) return;
            // Prepare layout before the native scissor is set. A render can also
            // precede the first tick when a saved window reopens during login.
            book.getDeclaredMethod("gameTick").insertBefore(
                    "{ " + GUI + "WurmCookWindow.prepare(this); }");
            render.insertBefore("{ if (" + GUI + "WurmCookWindow.draw(this, $1)) return; }");
            // A transfer can still be awaiting acknowledgement after Cookbook closes.
            pool.get(GUI + "HeadsUpDisplay").getDeclaredMethod("gameTick").insertAfter(
                    "{ " + GUI + "WurmCookWindow.pending(this); }");
            render.setAttribute("WurmCookWindowV1", new byte[]{1});
            Logger.getLogger("wurm-cook").info("Cookbook window installed, version " + getVersion());
        } catch (Exception e) {
            throw new IllegalStateException("wurm-cook: unsupported Cookbook window", e);
        }
    }
}
