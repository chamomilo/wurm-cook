package org.chamomilo.wurmcook;

import java.util.logging.Logger;
import javassist.ClassClassPath;
import javassist.ClassPool;
import javassist.CtClass;
import javassist.CtMethod;
import org.gotti.wurmunlimited.modloader.classhooks.HookManager;
import org.gotti.wurmunlimited.modloader.interfaces.PreInitable;
import org.gotti.wurmunlimited.modloader.interfaces.WurmClientMod;

/** The client owns the Cookbook window, inventory items and their groups. */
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
            CtClass connection=pool.get("com.wurmonline.client.comm.SimpleServerConnectionClass");
            CtMethod event=pool.get(GUI+"HeadsUpDisplay").getMethod("textMessage","(Ljava/lang/String;FFFLjava/lang/String;)V");
            event.insertBefore("{"+GUI+"WurmCookWindow.eventMessage(this,$1,$5);}");
            event.setAttribute("WurmCookJugV1",new byte[]{1});
            String scan=GUI+"CookScan.";
            CtMethod inventory=pool.get(GUI+"HeadsUpDisplay").getDeclaredMethod("addInventoryWindow");
            inventory.insertBefore("{if("+scan+"opened(this,$1))return;}");
            inventory.setAttribute("WurmCookScanV1",new byte[]{1});
            CtClass view=pool.get("com.wurmonline.client.game.inventory.InventoryMetaWindow");
            // Preserve Wurm's material and rarity rules for groups and individual rows.
            CtMethod display=pool.get("com.wurmonline.client.game.inventory.InventoryMetaItem")
                    .getDeclaredMethod("updateDisplayName");
            display.insertAfter("{this.groupName="+GUI+"CookFoodNames.group(this,this.groupName);"
                    +"this.displayName="+GUI+"CookFoodNames.display(this,this.displayName);}");
            display.setAttribute("WurmCookFoodNamesV1",new byte[]{1});
            view.getDeclaredMethod("addFakeItem").insertBefore(scan+"more(this,$1,true);");
            view.getDeclaredMethod("removeFakeItem").insertBefore(scan+"more(this,$1,false);");
            connection.getDeclaredMethod("sendOpenInventory").insertBefore(scan+"expanding(this,$1,$2);");
            connection.getDeclaredMethod("sendAction").insertBefore(scan+"manual(this,$2,$3);");
            connection.getDeclaredMethod("sendSingleAction").insertBefore(scan+"manual(this,new long[]{$2},$3);");
            String bulk=GUI+"CookBulk.";
            connection.getDeclaredMethod("sendMoveSomeItems").insertBefore(bulk+"interrupt(this);");
            for (String action:new String[]{"sendAction","sendSingleAction"})
                connection.getDeclaredMethod(action).insertBefore("{if($3!=null && $3.getId()=="
                        +"com.wurmonline.shared.constants.PlayerAction.TAKE.getId())"+bulk+"interrupt(this);}");
            CtMethod add=pool.get(GUI+"HeadsUpDisplay").getDeclaredMethod("addDynamicComponent");
            add.insertBefore("{if("+bulk+"receive(this,(Object)$1)) return;}");
            add.setAttribute("WurmCookBulkV1",new byte[]{1});
            // Handle the bound command, after the native input fields and popups
            // have had their chance to consume Escape. Key-up stays native.
            CtMethod key=pool.get("com.wurmonline.client.game.PlayerObj").getDeclaredMethod("toggleKey");
            String command="com.wurmonline.client.console.ActionClass.";
            key.insertBefore("{ if ($2 && ($1=="+command+"STOP_OR_MAIN_MENU || $1=="+command+"STOP) && "+
                    GUI+"WurmCookWindow.stopCurrent(this.worldused.getHud())) return; }");
            key.setAttribute("WurmCookStopV1",new byte[]{1});
            // A transfer can still be awaiting acknowledgement after Cookbook closes.
            pool.get(GUI + "HeadsUpDisplay").getDeclaredMethod("gameTick").insertAfter(
                    "{ " + GUI + "WurmCookWindow.pending(this); }");
            pool.get(GUI + "HeadsUpDisplay").getDeclaredMethod("toggleRecipeListWindowVisible").insertAfter(
                    "{ if ($_ ) " + GUI + "WurmCookWindow.onOpen(this.getRecipeListWindow()); }");
            pool.get(GUI + "HeadsUpDisplay").getDeclaredMethod("openRecipeListWindowVisible").insertAfter(
                    "{ " + GUI + "WurmCookWindow.onOpen(this.getRecipeListWindow()); }");
            // The HUD reads lastPressedButton on every global mouse-down. End
            // this gesture after the native release has checked its hit target.
            CtMethod release=pool.get(GUI+"PlayerStateButtons").getDeclaredMethod("leftReleased");
            release.insertAfter("{ if (this.lastPressedButton == "+GUI+
                    "PlayerStateButtons$StateButtonsProperties.COOKING) this.lastPressedButton = null; }");
            release.setAttribute("WurmCookQuickBarV1",new byte[]{1});
            try {
                CtMethod cooking=pool.get(GUI+"HighResBuildWindow").getDeclaredMethod("selectCooking");
                cooking.insertBefore("{ if ("+GUI+"WurmCookWindow.openFromBuild(this.owner,this.window)) return; }");
                cooking.setAttribute("WurmCookRoutingV1",new byte[]{1});
            } catch(javassist.NotFoundException vanilla) {
                // The optional provider owns this button; vanilla has no such class.
            }
            render.setAttribute("WurmCookWindowV1", new byte[]{1});
            Logger.getLogger("wurm-cook").info("WURM KITCHEN window installed, version " + getVersion());
        } catch (Exception e) {
            throw new IllegalStateException("wurm-cook: unsupported Cookbook window", e);
        }
    }
}
