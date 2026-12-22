package com.wurmonline.client.renderer.gui;

import com.wurmonline.client.comm.SimpleServerConnectionClass;
import com.wurmonline.client.game.inventory.InventoryMetaItem;
import java.util.*;
import java.util.function.BiConsumer;

/** One outstanding native Removing items question, scoped to this Cookbook. */
public final class CookBulk {
    private final CookTargets targets;
    private boolean sending;
    private long row,owner,expires,ambiguousUntil;
    private long parent;
    private int units;
    private float weight;
    private InventoryMetaItem stock;
    private Runnable skip;
    private SimpleServerConnectionClass connection;

    CookBulk(CookTargets targets) {this.targets=targets;}

    private static final java.util.regex.Pattern COUNT=java.util.regex.Pattern.compile("(?:^|\\s\\()(\\d{1,9})x\\)?$",java.util.regex.Pattern.CASE_INSENSITIVE);
    static int count(InventoryMetaItem item) {
        for (String value:new String[]{item.getCustomName(),item.getBaseName()}) {
            if (value==null) continue;
            java.util.regex.Matcher m=COUNT.matcher(value);
            if (m.find()) return Integer.parseInt(m.group(1));
        }
        return -1;
    }

    private static CookBulk current(HeadsUpDisplay hud) {
        RecipeListWindow book=hud==null?null:hud.getRecipeListWindow();
        return book!=null && book.getComponent() instanceof WurmCookWindow?
                ((WurmCookWindow)book.getComponent()).panel.bulk:null;
    }

    // The server does not include the source ID in a quantity form. If a
    // second move or Take competes with ours, leave both to the native UI.
    public static void interrupt(SimpleServerConnectionClass sender) {
        CookBulk bulk=current(WurmComponent.hud);
        if (bulk!=null && !bulk.sending && bulk.connection==sender) bulk.cancel();
    }
    private void cancel() {
        if (stock!=null) ambiguousUntil=expires;
        clear();
    }
    private void clear() {stock=null;connection=null;skip=null;}
    void skipPending(long id,Runnable skipped) {
        if (stock!=null && row==id) skip=skipped;
    }

    void move(CookOutput.Transport transport,long destination,long id) {
        long now=CookPanel.now();
        if (stock!=null && (!unchanged() || now>=expires)) clear();
        if (stock!=null) cancel();
        if (!targets.bulk(id) || now<ambiguousUntil) {
            transport.move(destination,id);
            return;
        }
        row=id;
        owner=targets.parents.get(id);
        stock=targets.items.get(id);
        parent=stock.getParentId();
        weight=stock.getWeight();
        units=count(stock);
        expires=now+CookOutput.TIMEOUT;
        connection=WurmComponent.hud.getWorld().getServerConnection();
        sending=true;
        try {transport.move(destination,id);}
        catch (RuntimeException ex) {clear();throw ex;}
        finally {sending=false;}
    }

    private boolean unchanged() {
        CookTargets.Node node=targets.nodes.get(owner);
        return node!=null && !node.closed && targets.items.get(row)==stock &&
                stock.getParentId()==parent && stock.getWeight()==weight && count(stock)==units &&
                Objects.equals(targets.parents.get(row),owner);
    }

    // As in Remastered's HighResBulkTransfer, use the client's own parsed
    // fields and server question ID before the form is added to the HUD.
    public static boolean receive(HeadsUpDisplay hud,Object component) {
        if (!(component instanceof BmlWindowComponent) || WurmComponent.hud!=hud) return false;
        CookBulk bulk=current(hud);
        if (bulk==null || bulk.stock==null) return false;
        BmlWindowComponent form=(BmlWindowComponent)component;
        if (!"Removing items".equals(form.getTitle())) return false;
        SimpleServerConnectionClass connection=hud.getWorld().getServerConnection();
        if (connection==null || connection!=bulk.connection ||
                !bulk.targets.live(hud,bulk.stock)) {bulk.clear();return false;}
        Map<?,?> buttons=CookRecipes.read(CookRecipes.field(BmlWindowComponent.class,"buttons"),form);
        return bulk.answer(form.buildOutMap(),buttons.containsKey("submit"),CookPanel.now(),connection::sendBmlResponse);
    }

    boolean answer(Map<String,String> fields,boolean submit,long now,BiConsumer<Map<String,String>,String> send) {
        if (stock==null) return false;
        boolean valid=now<expires && unchanged();
        Runnable skipped=skip;
        clear();
        String question=fields.get("id");
        if (!valid || !submit || !Integer.toString(Integer.MAX_VALUE).equals(fields.get("items")) ||
                !"".equals(fields.get("numstext")) || question==null || !question.matches("[0-9]+")) return false;
        // The native quantity question has a "None" (0) choice. Do not
        // withdraw a unit if Escape preceded the arrival of the form.
        fields.put("items",skipped==null?"1":"0");
        fields.put("numstext",skipped==null?"1":"");
        send.accept(fields,"submit");
        if (skipped!=null) skipped.run();
        return true;
    }
}
