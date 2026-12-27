package com.wurmonline.client.renderer.gui;

import com.wurmonline.client.comm.*;
import com.wurmonline.client.game.inventory.*;
import com.wurmonline.client.renderer.GroundItemData;
import com.wurmonline.client.renderer.cell.GroundItemCellRenderable;
import com.wurmonline.shared.constants.PlayerAction;
import com.wurmonline.shared.util.ItemTypeUtilites;
import java.nio.ByteBuffer;
import java.util.*;

/** Real client inventory manager, deferred rows and ground objects, with a recorded wire. */
public final class CookScanProbe {
    public static long clock;
    public static float x;
    public static int layer;
    public static final List<Long> shown=new ArrayList<>(),closed=new ArrayList<>();
    private static final List<Long> opens=new ArrayList<>();
    private static final List<String> nested=new ArrayList<>();
    private static Map<Long,GroundItemCellRenderable> ground;

    private static void check(boolean ok,String message) {
        if (!ok) throw new AssertionError(message+" open="+opens+" visible="+shown+" closed="+closed+" nested="+nested);
    }
    public static final ByteBuffer wire=ByteBuffer.allocate(64);
    private static long expectedTake;
    static void checkTake(HeadsUpDisplay hud,long target) {
        expectedTake=target;
        hud.sendPopupAction(PlayerAction.TAKE);
        check(expectedTake==0,"Take must send one action");
    }
    public static void sent() {
        wire.flip();
        check(wire.remaining()==21 && wire.get()==97 && wire.getShort()==1,"Single-target action");
        long source=wire.getLong(),id=wire.getLong();
        if (expectedTake!=0) {
            check(source==WurmComponent.hud.getSourceItemId() && id==expectedTake &&
                    wire.getShort()==PlayerAction.TAKE.getId(),"Take must target only the clicked dish");
            expectedTake=0;
            wire.clear();
            return;
        }
        check(source==WurmComponent.hud.getSourceItemId() && source==-1 && wire.getShort()==PlayerAction.OPEN.getId(),
                "Only native, tool-free OPEN, got source "+source);
        wire.clear();
        opens.add(id);
    }
    public static void expanded(long window,long item) {nested.add(window+"/"+item);}
    private static void reply(SimpleServerConnectionClass server,String name,ByteBuffer data) throws Exception {
        java.lang.reflect.Method method=SimpleServerConnectionClass.class.getDeclaredMethod("reallyHandleCmd"+name,ByteBuffer.class);
        method.setAccessible(true);
        data.flip();
        method.invoke(server,data);
        check(!data.hasRemaining(),"Unconsumed "+name+" payload");
    }
    private static void place(long id,float at,int layer,int icon,String model,String name) {
        place(id,at,0,0,layer,icon,model,name);
    }
    static void tub(ServerConnectionListenerClass listener,long id,float at,String name) {
        ground=CookRecipes.read(CookRecipes.field(ServerConnectionListenerClass.class,"groundItems"),listener);
        place(id,at,0,245,"model.container.barrel.huge.wood.pine.",name);
    }
    private static void place(long id,float at,float y,float height,int layer,int icon,String model,String name) {
        GroundItemData data=new GroundItemData(id,model,name,"",(byte)0,at,y,height,0,1,1,1,1,layer,"",
                (short)icon,1,(byte)0,-10,(byte)0,-10,0);
        ground.put(id,new GroundItemCellRenderable(data));
    }
    private static void row(InventoryMetaWindowControl window,long id,long owner,boolean bag,float quality) {
        short bits=ItemTypeUtilites.calcProfile(false,false,bag,false,false,false,false,false);
        window.addItem(id,owner,(short)(bag?241:355),bag?"backpack":"carrot","","",(byte)0,
                quality,0,1,0,(short)-1,1,1,1,bits,(byte)0,(byte)0,(byte)0);
    }

    public static void main(String[] args) throws Exception {
        clock=100000;
        HeadsUpDisplay hud=new HeadsUpDisplay(null,null);
        WurmComponent.hud=hud;
        WurmComponent.SCREEN_WIDTH=1920;
        WurmComponent.SCREEN_HEIGHT=1080;
        ServerConnectionListenerClass listener=new ServerConnectionListenerClass(null,hud.getWorld());
        SimpleServerConnectionClass server=new SimpleServerConnectionClass(listener);
        CookLayoutProbe.server=server;
        InventoryMetaWindowManager manager=hud.getWorld().getInventoryManager();
        manager.addWindowListener(hud);
        ground=CookRecipes.read(CookRecipes.field(ServerConnectionListenerClass.class,"groundItems"),listener);
        place(110,1.7f,0,-1,"model.container.storagebin.food.wood.pine.","Winter stores");
        place(120,2,0,469,"model.custom.bin.","Stone");
        place(130,1,0,244,"model.container.chest.large.wood.","Large chest");
        place(140,2,0,289,"model.fireplace.oven.","Oven");
        place(150,10,0,468,"model.container.storagebin.food.","Cellar");
        place(160,2,-1,468,"model.container.storagebin.food.","Underground");
        place(170,1,0,287,"model.container.hive.wild.","Hive");
        place(180,1,0,355,"model.food.carrot.","carrot");
        place(181,1,0,3,0,468,"model.container.storagebin.food.","Upstairs");
        place(182,1,0,-3,0,468,"model.container.storagebin.food.","Downstairs");
        place(183,-5,5,0,0,468,"model.container.storagebin.food.","Diagonal");
        manager.addWindow(140,"Oven");
        InventoryMetaWindowControl inv=manager.getWindow(-1);
        row(inv,101,-1,true,50);
        inv.addFakeItem(101);
        row(inv,102,-1,true,50);
        inv.addFakeItem(102);
        inv.addItem(103,-1,(short)40,"corpse of venerable pig","","",(byte)0,100,0,54,0,(short)-1,1,1,1,
                ItemTypeUtilites.calcProfile(false,false,true,false,false,false,false,false),(byte)0,(byte)0,(byte)0);
        inv.addFakeItem(103);
        server.sendOpenInventory(-1,102);
        nested.clear();
        RecipeListWindow book=new RecipeListWindow(null);
        CookRecipes.field(HeadsUpDisplay.class,"recipeListWindow").set(hud,book);
        book.setComponent(new FlexComponent("previous",0,0,360,240){});
        book.setLocation(0,0,360,240);
        Recipe recipe=new Recipe((short)955,"Carrot stew",(byte)0,(short)568,false,false,"","Cooking",
                new ArrayList<RecipeIngredient>(),new ArrayList<RecipeIngredient>());
        RecipeIngredientGroup group=new RecipeIngredientGroup("Carrot",(short)355);
        group.addIngredient("Carrot",(byte)0,(short)355,(short)-1,false,false,"");
        recipe.setTarget(group);
        Map<Short,Recipe> recipes=CookRecipes.read(CookRecipes.field(RecipeListWindow.class,"recipes"),book);
        recipes.put(recipe.getRecipeId(),recipe);
        book.addItemToRecipeList(new RecipeListItem(recipe.getRecipeId(),recipe.getName(),true,(byte)0,
                recipe.getIcon(),false,false,"",book));
        WurmCookWindow.openFromBuild(hud,null);
        WurmCookWindow body=(WurmCookWindow)book.getComponent();
        CookPanel p=body.panel;
        long untouched=p.targets.revision;
        WurmCookWindow.pending(hud);
        p.tick(true,true,CookPanel.now()+17000);
        CookFeatureProbe.Trace ui=new CookFeatureProbe.Trace(body);
        p.searchName("Carrot stew");ui.draw();ui.click("Carrot stew");
        check(p.targets.revision==untouched && p.targets.nearby.isEmpty() && opens.isEmpty() && nested.isEmpty(),
                "No inventory scan, OPEN or expansion while browsing or previewing a recipe");
        long start=CookPanel.now();
        ui.click("Select recipe");
        check(opens.equals(Arrays.asList(110L)) && p.targets.nodes.containsKey(181L) &&
                p.targets.nodes.containsKey(182L) && p.targets.nodes.containsKey(183L),
                "Only same-floor nearby objects auto-open, other objects remain available manually");
        check(p.station.item(0)==null,"No contents before server acceptance");
        manager.addWindow(110,"food storage bin [Winter stores]");
        p.tick(true,true,start+200);
        check(opens.equals(Arrays.asList(110L,120L)) && shown.equals(Arrays.asList(140L)),"Stock window stays hidden");
        InventoryMetaWindowControl fsb=manager.getWindow(110);
        row(fsb,111,110,false,65);
        p.tick(true,true,start+210);
        ui.draw();
        check(p.station.item(0).id==111 && p.targets.bulk(111) && p.targets.live(hud,p.targets.items.get(111L)),
                "Late FSB contents usable in open recipe");
        ui.clickHit("select.0.button");ui.clickHit("source.110");
        String slot=p.station.key(0);
        check(p.targets.choices.automatic(slot,110),"Player selected automatic picking within the FSB");
        manager.addWindow(120,"bulk storage bin");
        p.tick(true,true,start+400);
        check(opens.equals(Arrays.asList(110L,120L,130L)),"Chest follows bulk, no duplicate, distant or wrong-layer requests");
        manager.addWindow(130,"Large chest");
        InventoryMetaWindowControl chest=manager.getWindow(130);
        row(chest,131,130,true,80);
        chest.addFakeItem(131);
        row(chest,132,130,true,80);
        chest.addFakeItem(132);chest.removeFakeItem(132);
        for(int i=3;i<=7;i++)p.tick(true,true,start+i*200);
        check(nested.size()==3 && nested.contains("130/131") && nested.contains("-1/101") && nested.contains("-1/103"),
                "The carried corpse, bag and nested world placeholders expand once in their actual windows");
        row(chest,133,131,false,99);
        row(fsb,112,110,false,85);
        p.tick(true,true,start+1500);
        ui.draw();
        check(p.targets.inside(133,130) && p.station.sources(p.station.line(0)).size()==3 &&
                p.targets.choices.preferredItem(slot)==112,"Live nested inventory and best QL within selected source");
        fsb.updateItemData(111,95,0,1,(short)-1);
        p.tick(true,true,start+3000);
        check(opens.size()==3 && p.station.item(0).id==112,"Stationary polling does not reopen or reset selections");
        x=3;p.tick(true,true,start+3200);
        x=4.5f;p.tick(true,true,start+3600);
        p.tick(true,true,start+3600+CookScan.STOP_MS-1);
        check(opens.size()==3,"No scan while moving");
        p.tick(true,true,start+3600+CookScan.STOP_MS);
        check(opens.equals(Arrays.asList(110L,120L,130L,150L)) && p.recipes.current()==recipe &&
                p.targets.choices.preferredItem(slot)==111,"One rescan and fresh auto-pick after stopping");
        manager.addWindow(150,"food storage bin [Cellar]");
        row(manager.getWindow(150),151,150,false,100);
        p.tick(true,true,start+4300);
        check(p.station.item(0).id==111,"A higher QL elsewhere cannot change the chosen source");
        server.sendSingleAction(-1,130,PlayerAction.OPEN);
        manager.removeWindow(130);
        manager.addWindow(130,"Large chest");
        check(shown.equals(Arrays.asList(140L,130L)) && closed.equals(Arrays.asList(130L)),
                "Manual open takes over the hidden inventory");
        x=11;p.tick(true,true,start+4500);p.tick(true,true,start+5100);
        check(!p.targets.items.containsKey(111L) && !p.targets.items.containsKey(133L) && p.station.item(0)==null &&
                closed.contains(110L) && closed.contains(120L) && !closed.contains(140L),"Drop unreachable rows, preserve user windows");
        manager.removeWindow(110);manager.removeWindow(120);
        x=1;p.tick(true,true,start+5200);p.tick(true,true,start+5700);
        check(opens.get(opens.size()-1)==110L,"Returning restarts nearer bulk");
        manager.addWindow(110,"Winter stores");
        row(manager.getWindow(110),113,110,false,77);
        p.tick(true,true,start+5900);
        check(p.station.item(0).id==113 && opens.get(opens.size()-1)==120L,"Auto-pick survives a temporary absence");
        hud.hideComponent(book);
        WurmCookWindow.pending(hud);
        manager.addWindow(120,"Late reply");
        WurmCookWindow.pending(hud);
        check(shown.equals(Arrays.asList(140L,130L)) && Collections.frequency(closed,110L)==2 &&
                Collections.frequency(closed,120L)==2 && Collections.frequency(closed,130L)==1 &&
                !closed.contains(140L),"Only scan-owned windows released, including late replies");
        System.out.println("PASS: native nearby scan, 1.7 m FSB, BSB, chest, nested inventories, motion, recipe auto-pick and manual takeover.");
        manager.removeWindow(110);manager.removeWindow(120);manager.removeWindow(150);
        opens.clear();closed.clear();shown.clear();
        hud.openRecipeListWindowVisible();
        WurmCookWindow.onOpen(book);
        untouched=p.targets.revision;
        p.tick(true,true,start+6500);
        ui.draw();
        check(opens.equals(Arrays.asList(110L)) && p.targets.revision>untouched && p.recipes.current()==recipe &&
                ui.enabled("choose"),"Reopening resumes the recipe and refreshes nearby stock once");
        manager.addWindow(110,"Winter stores");
        row(manager.getWindow(110),113,110,false,77);
        p.tick(true,true,start+6600);
        check(p.station.item(0).id==113 && opens.equals(Arrays.asList(110L)),"Resume the recipe to start a new pass");
        p.targets.choices.chooseSupply(slot,110,p.station.item(0));
        server.sendAction(-1,new long[]{110},PlayerAction.OPEN);
        manager.removeWindow(110);
        manager.addWindow(110,"Winter stores");
        row(manager.getWindow(110),114,110,false,99);
        p.tick(true,true,start+7800);
        check(shown.equals(Arrays.asList(110L)) && closed.equals(Arrays.asList(110L)) && p.station.item(0)==null,
                "Manually open the FSB, never swap an explicit ingredient for a better one");
        row(manager.getWindow(110),113,110,false,77);
        p.tick(true,true,start+9000);
        check(p.station.item(0).id==113,"The same explicit item may return after the server reloads the window");
        int sentCount=opens.size();
        p.tick(true,true,start+20000);
        check(opens.size()==sentCount && opens.get(sentCount-1)==120L,"Unanswered request is not repeatedly sent while stationary");
        layer=-1;p.tick(true,true,start+21000);p.tick(true,true,start+21500);
        check(opens.get(opens.size()-1)==160L && !p.targets.nodes.containsKey(110L),"Layer change alone restarts discovery");
        server.sendSingleAction(-1,160,PlayerAction.OPEN);
        manager.addWindow(160,"Underground");
        hud.hideComponent(book);p.tick(false,true,start+22000);
        check(shown.equals(Arrays.asList(110L,160L)) && closed.equals(Arrays.asList(110L)),
                "Manual request takes precedence even while the scan reply is outstanding");
        System.out.println("PASS: idle catalogue and preview, floor and distance filters, reopen, manual FSB, layer switch, competing OPEN.");
        opens.clear();nested.clear();shown.clear();
        hud.openRecipeListWindowVisible();
        row(manager.getWindow(160),161,160,false,50);
        clock=start+23000;
        ui.draw();
        check(opens.isEmpty(),"No request for a manually opened underground bin");
        ui.clickHit("select.0.button");
        check(ui.hit("source.160")!=null && ui.hit("source.190")==null,"Existing selector before delayed FSB");
        place(190,2,-1,-1,"model.container.storagebin.food.wood.pine.","Winter stores");
        p.tick(true,true,start+24000);
        check(opens.equals(Arrays.asList(190L)),"Late discovery without moving or reopening Cooking");
        // Feed delayed replies into the real client decoders. In particular,
        // a top-level bulk row may arrive with parent 0 and a quantity suffix.
        reply(server,"OpenInventoryWindow",ByteBuffer.allocate(32).putLong(190).put((byte)3).put(new byte[]{'F','S','B'}));
        reply(server,"MoreItems",ByteBuffer.allocate(16).putLong(190).putLong(190));
        p.tick(true,true,start+24200);
        check(nested.equals(Arrays.asList("190/190")),"Deferred root contents requested after server OPEN");
        byte[] carrot="carrot (3x)".getBytes(java.nio.charset.StandardCharsets.UTF_8);
        reply(server,"AddToInventory",ByteBuffer.allocate(96).putLong(190).putLong(0).putLong(191).putShort((short)355)
                .put((byte)carrot.length).put(carrot).put((byte)0).put((byte)0)
                .putFloat(88).putFloat(0).putInt(900).put(new byte[3]).putShort((short)0).put(new byte[4]));
        p.tick(true,true,start+24400);
        ui.draw();
        check(ui.hit("source.160")!=null && ui.hit("source.190")!=null && ui.hit("item.191")!=null,
                "Visible ingredient list updates without reopening it");
        ui.clickHit("source.190");
        check(shown.isEmpty() && p.station.item(0).id==191,"Late FSB is selectable with no inventory UI");
        reply(server,"MoreItems",ByteBuffer.allocate(16).putLong(190).putLong(190));
        p.tick(true,true,start+26000);
        check(opens.size()==1 && nested.size()==1,"Already populated root is never expanded twice");
        System.out.println("PASS: native OPEN bytes, late discovery, deferred FSB root and live ingredient selector.");
        testChopScan(hud,book,ui,manager,server,recipes);
        testReopenDish(hud,book,ui,manager);
    }

    private static void ovenDishes(InventoryMetaWindowManager manager) {
        manager.addWindow(700,"Oven");
        short bits=ItemTypeUtilites.calcProfile(false,false,true,false,false,false,false,false);
        for (long id:new long[]{701,702})
            manager.getWindow(700).addItem(id,700,(short)511,"pie dish","","",(byte)0,75,0,1,0,
                    (short)-1,1,1,1,bits,(byte)0,(byte)0,(byte)0);
    }

    private static void testReopenDish(HeadsUpDisplay hud,RecipeListWindow book,CookFeatureProbe.Trace ui,
                                       InventoryMetaWindowManager manager) {
        CookPanel p=ui.body.panel;
        p.tick(false,true,clock+1000);
        x=200;
        opens.clear();closed.clear();
        place(700,202,-1,289,"model.fireplace.oven.","Oven");
        WurmCookWindow.onOpen(book);
        p.tick(true,true,clock+1000);
        check(opens.equals(Collections.singletonList(700L)),"Load the oven while searching for ingredients");
        ovenDishes(manager);
        manager.getWindow(-1).addItem(703,-1,(short)501,"pumpkin","","",(byte)0,
                75,0,1,0,(short)-1,1,1,1,(short)0,(byte)0,(byte)0,(byte)0);
        p.tick(true,true,clock+1100);ui.draw();
        ui.clickHit("receiver.button");ui.clickHit("expand700");ui.clickHit("dest702");
        ui.clickHit("select.1.button");ui.clickHit("item.703");
        check(p.station.receiving()==702 && p.station.item(1).id==703 && ui.enabled("receiver.button"),
                "Unpinned selection before close");
        hud.hideComponent(book);p.tick(false,true,clock+1000);
        check(closed.contains(700L),"Closing releases the scan-owned oven");
        manager.removeWindow(700);
        place(710,201,-1,468,"model.container.storagebin.food.","Unrelated food");
        WurmCookWindow.openFromBuild(hud,null);ui.draw();
        p.tick(true,true,clock+1000);
        check(opens.equals(Arrays.asList(700L,700L)) && p.station.receiving()==702 &&
                !p.targets.nodes.containsKey(702L),"Reopen only the containing oven while awaiting the dish");
        ovenDishes(manager);
        row(manager.getWindow(700),704,702,false,70);
        p.tick(true,true,clock+1100);ui.draw();
        check(p.station.receiving()==702 && p.output.destination==702 && p.station.item(1).id==703 &&
                ui.enabled("receiver.button") && ui.hit("inventory.item.receiver.inventory704")!=null &&
                opens.size()==2,"Restored exact dish and manual pumpkin without selecting a sibling or reopening other bins");
        System.out.println("PASS: kitchen reopen reloads the oven and restores an unpinned nested dish and manual ingredient.");
    }

    private static void testChopScan(HeadsUpDisplay hud,RecipeListWindow book,CookFeatureProbe.Trace ui,
            InventoryMetaWindowManager manager,SimpleServerConnectionClass server,Map<Short,Recipe> recipes) throws Exception {
        CookPanel p=ui.body.panel;
        p.tick(false,true,clock+1000);
        opens.clear();shown.clear();nested.clear();
        x=100;
        for(int i=0;i<39;i++)
            place(300+i,101+i*.1f,-1,468,"model.container.storagebin.food.","Food");
        Recipe chop=new Recipe((short)520,"chopped veg",(byte)0,(short)1158,false,false,"","Cooking",
                new ArrayList<RecipeIngredient>(),new ArrayList<RecipeIngredient>());
        RecipeIngredientGroup knife=new RecipeIngredientGroup("knife",(short)940);
        knife.addIngredient("knife",(byte)0,(short)940,(short)-1,false,false,"");
        RecipeIngredientGroup veg=new RecipeIngredientGroup("raw any veg",(short)1158);
        veg.addIngredient("raw any veg",(byte)0,(short)1158,(short)-1,false,false,"");
        chop.setActive(knife);chop.setTarget(veg);
        recipes.put(chop.getRecipeId(),chop);
        book.addItemToRecipeList(new RecipeListItem(chop.getRecipeId(),chop.getName(),true,(byte)0,
                chop.getIcon(),false,false,"",book));
        p.contents();
        p.searchName("chopped veg");ui.draw();ui.click("chopped veg");ui.click("Select recipe");
        p.tick(true,true,clock+700);
        check(opens.equals(Arrays.asList(300L)),"Wait for the first bin instead of a burst of OPENs");
        reply(server,"OpenInventoryWindow",ByteBuffer.allocate(32).putLong(300).put((byte)3).put(new byte[]{'F','S','B'}));
        reply(server,"MoreItems",ByteBuffer.allocate(16).putLong(300).putLong(300));
        p.tick(true,true,clock+200);
        check(nested.equals(Arrays.asList("300/300")) && opens.size()==1,"Load the first FSB before opening another");
        manager.getWindow(300).addItem(401,300,(short)501,"pumpkin (1167x)","","",(byte)0,
                75,0,1,0,(short)-1,1,1,1,(short)0,(byte)0,(byte)0,(byte)0);
        for(int i=0;i<50;i++)p.tick(true,true,clock+200);
        ui.draw();
        check(p.station.item(1).id==401 && opens.equals(Arrays.asList(300L)),
                "A usable pumpkin stops unsolicited OPENs to the other 38 bins");
        ui.clickHit("select.1.button");
        p.tick(true,true,clock+500);
        check(opens.equals(Arrays.asList(300L,301L)),"The picker still searches for more sources");
        long missed=clock;
        p.tick(true,true,missed+CookScan.REPLY_WAIT_MS);
        check(opens.equals(Arrays.asList(300L,301L,302L)),"A slow OPEN cannot block the picker for the entire timeout");
        manager.addWindow(302,"Food");
        ui.clickHit("source.300");
        p.tick(true,true,missed+CookScan.TIMEOUT_MS);
        check(opens.size()==3,"Choosing a source pauses discovery again");
        p.tick(false,true,clock+1000);
        manager.removeWindow(300);manager.removeWindow(302);
        for(int i=0;i<39;i++)if(i!=1)ground.remove(300L+i);
        place(500,105.51f,-1,468,"model.container.storagebin.food.","Near the limit");
        place(501,106f,-1,468,"model.container.storagebin.food.","At the limit");
        WurmCookWindow.onOpen(book);
        ui.draw();
        p.tick(true,true,clock+1000);
        check(opens.size()==3 && p.targets.nodes.containsKey(500L) && p.targets.nodes.containsKey(501L),
                "No retry from the same spot, and bins at 5.51 and 6 m are manual only");
        server.sendSingleAction(-1,501,PlayerAction.OPEN);manager.addWindow(501,"At the limit");
        check(shown.contains(501L),"Manual OPEN at 6 m still reaches the game");
        x+=.75f;p.tick(true,true,clock+1000);p.tick(true,true,clock+CookScan.STOP_MS);
        check(Collections.frequency(opens,301L)==2,"Approaching a missed bin allows a new OPEN");
        server.sendSingleAction(-1,301,PlayerAction.OPEN);manager.addWindow(301,"Food");
        check(shown.contains(301L),"Manual OPEN still wins");
        System.out.println("PASS: 39-bin Chop scan stops on pumpkin, resumes in picker, remembers missing replies and permits manual OPEN.");
    }
}
