package com.wurmonline.client.renderer.gui;

import com.wurmonline.client.renderer.PickData;
import com.wurmonline.client.game.inventory.InventoryMetaItem;
import com.wurmonline.shared.constants.PlayerAction;
import java.util.*;
import java.util.function.IntConsumer;
import org.chamomilo.wurm.ui.v1.UiButtonMotion;
import org.chamomilo.wurm.ui.v1.UiScrollModel;
import static com.wurmonline.client.renderer.gui.CookPaint.*;

/** All bounds are in Wurm screen coordinates, shared by rendering, picking and dropping. */
final class CookPanel {
    private static final java.lang.reflect.Field MIND_LOGIC=CookRecipes.field(HeadsUpDisplay.class,"mindLogicCalculator");
    private final RecipeListWindow book;
    private final HeadsUpDisplay hud;
    final CookRecipes recipes=new CookRecipes(this::forgetRecipe);
    final CookTargets targets=new CookTargets();
    final CookScan scan=new CookScan();
    final CookStation station=new CookStation(recipes,targets,()->receiverId());
    private CookContents composition;
    private CookRecipes.Line contentsLine;
    private long contentsRevision;
    private long draggedItem,draggedPot;
    private final Map<String,CookInventory> tables=new HashMap<>();
    private final Map<Short,Long> receivers=new HashMap<>();
    private final Map<Long,Long> inventoryRoots=new HashMap<>();
    private CookLayout layout;
    private CookQueueBar bar;
    private CookTakeOut take;
    private long nextTake;
    private int cookQueueY,ingredientBottom;
    private long floating=Long.MIN_VALUE;
    private int floatX=-1,floatY=-1;
    private int bookHeight=-1,bookTop,bookMaximum;
    private int directIngredient=-1;
    final CookOutput output;
    private com.wurmonline.client.comm.SimpleServerConnectionClass queueConnection;
    private com.wurmonline.client.comm.SimpleServerConnectionClass sessionConnection;
    final CookBulk bulk=new CookBulk(targets);
    CookOutput.Transport transfer;
    interface RecipeSender { void send(long source,long[] targets,PlayerAction action); }
    RecipeSender recipeSender;
    private static final int FILL=-1, POUR=-2, GROUND=-3, RETURN=-4;
    private static final String SOURCE_ROW="source.inventory", JUG_ROW="jug.inventory", POT_ROW="pot.inventory";
    private static final String VESSELS="pot.vessels";
    private static final int ADD_PANEL_HEIGHT=110;
    private static final int READY_ROW=0x304624;
    static final int POUR_ROW=0x276346;
    private int liquidIndex;
    private String measuring;
    private CookJug gesture;
    private CookLiquidDrag liquidDrag;
    private CookPour pour;
    private long highlightedPot;
    private boolean exact;
    private long exactReceiver;
    private CookExact dosing;
    private boolean dosing() { return dosing!=null && dosing.result==null; }
    void eventMessage(String message) {
        if (!message.startsWith("You carefully adjust the ")) {
            if (output.current()!=null && hud.getWorld()!=null && queueConnection==hud.getWorld().getServerConnection()
                    && output.reject(targets,message,now())) {
                composition=null;
                nextItems=0;
            }
            return;
        }
        int setting=CookJug.confirmation(message);
        if (setting<0) return;
        long time=now();
        CookJug.Dial pending=null;
        for (CookJug.Dial dial:targets.jugDials.values())
            if (dial.requested==setting && time<dial.deadline && (pending==null || dial.deadline<pending.deadline))
                pending=dial;
        if (pending!=null) pending.confirm(setting);
        else if (dosing()) dosing.event(setting);
    }
    private String origin;
    private final List<Hit> hits=new ArrayList<>();
    private final Map<String,Integer> scroll=new HashMap<>();
    private Hit scrollDrag;
    private String nameQuery="", ingredientQuery="";
    private final Set<String> collapsed=new HashSet<>();
    private final Map<String,GroupState> groupOverrides=new HashMap<>();
    private final Set<String> openedChapters=new HashSet<>();
    private boolean chooser=true, dropdown, highRes, destinationChosen, limitSearch;
    private Short preview;
    private CookRecipes.Line supplyLine;
    private String supplySlot;
    private int sourceX,sourceY,sourceWidth;
    private final Set<Long> foldedSources=new HashSet<>();
    private int sourceRows,destinationRows;
    private final Set<String> expandedProducts=new HashSet<>();
    private int mouseX=-1,mouseY=-1,downX,downY;
    String pressed;
    private long nextRecipes, nextItems;
    private CookPaint p;
    private int row;
    private String locale="en";
    private final CookText strings=new CookText();

    CookPanel(RecipeListWindow book) {
        this.book=book;
        hud=book.getHud();
        transfer=(dest,id) -> hud.getWorld().getServerConnection().sendMoveSomeItems(dest,new long[]{id});
        recipeSender=(source,items,action)->hud.getWorld().getServerConnection().sendAction(source,items,action);
        output=new CookOutput((where,id)->bulk.move(transfer,where,id));
        targets.choices.reserved=id->output.reserved(targets,id);
    }

    int queueLimit() {
        MindLogicCalculator calculator=CookRecipes.read(MIND_LOGIC,hud);
        return calculator==null?1:Math.max(1,calculator.getMaxNumberOfActions());
    }

    interface ItemMenu { void open(int x,int y); }
    private static final class Hit {
        final String key,tip;
        final int x,y,w,h;
        final Runnable click;
        String wheel;
        int max;
        UiScrollModel bar;
        UiButtonMotion motion;
        String scrollKey;
        long itemId;
        // A row, its disclosure arrow and the group checkbox share one drop target.
        // Negative means a different group or a row that cannot hold this recipe.
        long liquidPot;
        ItemMenu menu;
        Runnable activate;
        Hit(String key,String tip,int x,int y,int w,int h,Runnable click) {
            this.key=key; this.tip=tip; this.x=x; this.y=y; this.w=w; this.h=h; this.click=click;
        }
        boolean contains(int px,int py) { return px>=x && px<x+w && py>=y && py<y+h; }
    }

    private Hit at(int x,int y) {
        for (int i=hits.size()-1;i>=0;i--) {
            Hit hit=hits.get(i);
            if (hit.contains(x,y) && hit.wheel==null) return hit;
        }
        return null;
    }
    void move(int x,int y) { mouseX=x; mouseY=y; }
    void contextMenu(int x,int y) {
        Hit hit=at(x,y);
        if (hit!=null && hit.menu!=null && !dosing()) hit.menu.open(x,y);
    }
    // Both inline rows and detached pickers must keep the original ID and
    // parent even if the table is resorted or the inventory changes.
    ItemMenu menuFor(long id) {
        if (id<=0 || id==targets.main.id) return null;
        Long parent=targets.parents.get(id);
        return (x,y)->{
            if (dosing()) return;
            targets.refresh(hud,highRes);
            if (!Objects.equals(targets.parents.get(id),parent)) return;
            InventoryMetaItem item=targets.items.get(id);
            CookTargets.Node node=targets.nodes.get(id);
            if (item!=null) hud.popupRequested(x,y,item.getDisplayName(),id);
            else if (node!=null && !node.playerInventory) hud.popupRequested(x,y,node.name,id);
        };
    }
    private void itemTarget(long id) { hits.get(hits.size()-1).menu=menuFor(id); }
    private void groupMenu(int x,int y,String name,long parent,long[] ids,java.util.function.Predicate<InventoryMetaItem> member) {
        // A group header represents exactly the rows shown when clicked. Never
        // substitute new arrivals or turn an outdated group into a partial move.
        if (ids.length==0) return;
        targets.refresh(hud,highRes);
        for (long id:ids) {
            InventoryMetaItem item=targets.items.get(id);
            if (id<=0 || item==null || !Objects.equals(targets.parents.get(id),parent) || !member.test(item)) return;
        }
        hud.popupRequested(x,y,name,ids[0],ids);
    }
    void down(int x,int y) {
        cancelLiquidDrag();
        move(x,y);
        downX=x; downY=y;
        Hit hit=at(x,y);
        scrollDrag=null;
        if (dosing() && (hit==null || !"jug.stop".equals(hit.key))) {
            pressed=origin=null;
            gesture=null;
            return;
        }
        if (hit!=null && hit.bar!=null) {
            hit.bar.press(y-hit.y);
            if (hit.bar.dragging()) scrollDrag=hit;
        }
        pressed=hit==null ? null : hit.key;
        if (hit!=null && hit.motion!=null) {
            if (hit.click==null) pressed=null;
            else hit.motion.pointerPressed(System.nanoTime());
        }
        origin=pressed;
        gesture=measurement();
        if (gesture!=null && origin!=null && manualLiquid()) {
            String area=liquidArea(gesture,origin);
            long id=SOURCE_ROW.equals(area)?gesture.source:JUG_ROW.equals(area)?gesture.contents:
                    POT_ROW.equals(area)?hit.itemId:0;
            liquidDrag=CookLiquidDrag.begin(targets,gesture,id,p);
        }
        if (take!=null) return;
        draggedPot=station.vessel();
        CookChoices.Option item=station.item(station.ingredient);
        draggedItem=item==null?0:item.id;
        if(hit!=null && hit.itemId!=0)draggedItem=hit.itemId;
    }
    void drag(int x,int y) {
        move(x,y);
        if("book.grip".equals(origin)) {bookHeight=Math.max(70,Math.min(bookMaximum,y-bookTop));pressed=null;return;}
        if("floating.header".equals(origin)) {floatX+=x-downX;floatY+=y-downY;downX=x;downY=y;pressed=null;return;}
        if (scrollDrag!=null) {
            scrollDrag.bar.drag(y-scrollDrag.y);
            scroll.put(scrollDrag.scrollKey,scrollDrag.bar.value());
            pressed=null;
            return;
        }
        if (Math.abs(downX-x)+Math.abs(downY-y)>6) {
            pressed=null;
            if (liquidDrag!=null && hud.getDraggedItem()==null && manualLiquid()) hud.startDrag(liquidDrag);
        }
    }
    void doubleClick(int x,int y) {
        if (dosing()) return;
        Hit hit=at(x,y);
        if(hit==null)return;
        if("book.grip".equals(hit.key)){bookHeight=-1;return;}
        if(hit.activate!=null){hit.activate.run();pressed=null;}
    }
    void up(int x,int y) {
        move(x,y);
        if (liquidDrag!=null && hud.getDraggedItem()==liquidDrag) {
            drop(x,y,liquidDrag);
            return;
        }
        if (scrollDrag!=null) {
            drag(x,y);
            scrollDrag.bar.release();
            scrollDrag=null;
            pressed=null; gesture=null; origin=null;
            return;
        }
        Hit hit=at(x,y);
        boolean fire=hit!=null && hit.key.equals(pressed);
        pressed=null;
        if (dosing() && (!fire || !"jug.stop".equals(hit.key))) return;
        CookJug drag=gesture;
        gesture=null;
        boolean liquid=liquidDrag!=null;
        liquidDrag=null;
        if (!fire && (take!=null || liquid)) return;
        if (exact && fire && ("jug.go".equals(hit.key) || "jug.empty".equals(hit.key)) &&
                (drag==null || !drag.same(measurement()))) return;
        if (!fire && hit!=null && !chooser && !dropdown && supplyLine==null) {
            if(origin!=null && origin.startsWith("inventory.item.") && draggedItem!=0) {
                if(heaterArea(hit.key) && station.equip(CookRecipes.Zone.CONTAINER,draggedItem))
                    heat(draggedItem,station.heater(),false);
                else if(potArea(hit.key) && station.ingredient>=0)
                    addItem(station.key(station.ingredient),draggedItem,station.receiving(),false);
                else if(hit.key.equals("select."+station.potIndex))station.equip(CookRecipes.Zone.CONTAINER,draggedItem);
                hits.clear();return;
            }
            if (("select."+station.ingredient).equals(origin) && station.ingredient>=0 &&
                    (potArea(hit.key) || hit.key.equals("select."+station.potIndex))) {
                if (station.vessel()==draggedPot) addItem(station.key(station.ingredient),draggedItem,station.receiving(),true);
                hits.clear(); return;
            }
            if (station.potIndex>=0 && ("select."+station.potIndex).equals(origin) &&
                    (heaterArea(hit.key) || hit.key.equals("select."+station.heaterIndex))) {
                heat(draggedPot,station.heater(),false); hits.clear(); return;
            }
        }
        if (fire && hit.click!=null) {
            hit.click.run();
            hits.clear();
        }
    }
    void pick(PickData data,int x,int y) {
        Hit h=at(x,y);
        if (h!=null && h.tip!=null && !h.tip.isEmpty()) data.addText(h.tip);
    }
    void wheel(int delta) {
        for (int i=hits.size()-1;i>=0;i--) {
            Hit hit=hits.get(i);
            if (hit.wheel!=null && hit.contains(mouseX,mouseY)) {
                int n=scroll.getOrDefault(hit.wheel,0)+Integer.signum(delta)*(hit.max>15?3:1);
                scroll.put(hit.wheel,Math.max(0,Math.min(hit.max,n)));
                pressed=null;
                return;
            }
        }
    }
    void searchName(String text) { nameQuery=text; scroll.remove("catalog"); }
    void searchIngredient(String text) { ingredientQuery=text; scroll.remove("catalog"); }
    void onOpen() {
        // Keep the page, input fields and selections. A drag cannot span
        // closing the window, and the world may have changed while hidden.
        cancelLiquidDrag();
        pressed=origin=null;
        gesture=null;
        scrollDrag=null;
        draggedItem=draggedPot=0;
        hits.clear();
        nextRecipes=nextItems=0;
    }
    void contents() {
        if (taking() || dosing()) return;
        take=null;
        chooser=true;switchBook(false);
        supplyLine=null;dropdown=false;floating=Long.MIN_VALUE;
        nameQuery="";ingredientQuery="";scroll.remove("catalog");scroll.remove("details");nextRecipes=0;
    }
    void navigate(int level) {
        if(take!=null || dosing() || level<0 || level>=recipes.path.size())return;
        long container=station.vessel();
        while(recipes.path.size()>level+1) {
            container=recipes.parentContainer();
            recipes.back();
        }
        resetSteps(container);
    }

    private void openStep(int index,Recipe method) {
        int depth=recipes.path.size();
        long container=station.potIndex>=0?station.vessel():receiverId();
        CookTargets.Node node=targets.nodes.get(container);
        // The ordinary Inventory fallback must not replace a child's own destination.
        if (node==null || !node.storage || node.playerInventory) container=0;
        recipes.chooseStep(index,container,method);
        if (recipes.path.size()>depth) resetSteps(container);
    }
    private boolean manualLiquid() {
        return !dosing() && pour==null && !taking() && !chooser && !dropdown && supplyLine==null;
    }

    private void cancelLiquidDrag() {
        if (liquidDrag!=null && hud.getDraggedItem()==liquidDrag) hud.resetDrag();
        liquidDrag=null;
    }

    private static String liquidArea(CookJug m,String key) {
        if (key.endsWith(".button")) key=key.substring(0,key.length()-7);
        if (key.equals(SOURCE_ROW) || key.equals("take.source") || key.equals("select."+m.ingredient)) return SOURCE_ROW;
        if (key.equals(JUG_ROW) || key.equals("jug.art") || key.equals("select."+CookJug.JUG)) return JUG_ROW;
        if (potArea(key) || key.startsWith("inventory.item."+VESSELS) || key.equals("take.dest") ||
                key.equals("take.inventory") || key.startsWith("inventory.item.take.inventory") ||
                key.startsWith("inventory.group.take.inventory") || m.container>=0 && key.equals("select."+m.container))
            return POT_ROW;
        return null;
    }

    private static long liquidTarget(CookJug m,Hit hit) {
        if (hit.liquidPot!=0) return hit.liquidPot;
        String area=liquidArea(m,hit.key);
        return SOURCE_ROW.equals(area)?m.sourceTarget:JUG_ROW.equals(area)?m.jug:POT_ROW.equals(area)?m.dest:0;
    }

    private void transferLiquid(CookLiquidDrag drag,Hit hit) {
        if (!manualLiquid()) return;
        long to=liquidTarget(drag.start,hit);
        if (to<=0) return;
        refreshStation();
        CookJug live=measurement();
        int amount=liquidAmount(drag,live,to);
        if (amount<=0) return;
        if (needsJug(drag,live,to,amount)) {
            runExact(live,to,amount);
        } else {
            drag.deliver(targets,live,to,this::moveLiquid);
        }
        hits.clear();
    }

    private void showPour(long dest,boolean received) {
        long[] roots={station.inventoryId,station.heater(),floating};
        String[] keys={VESSELS,"heater.inventory","floating"};
        for (int i=0;i<roots.length;i++) {
            CookInventory table=tables.get(keys[i]+roots[i]);
            if (table!=null) table.showPour(targets,roots[i],dest,received);
        }
    }
    private void moveLiquid(long to,long id) {
        InventoryMetaItem item=targets.items.get(id);
        if (take==null && item!=null && (targets.inside(to,station.inventoryId) || targets.inside(to,station.heater()) ||
                targets.inside(to,floating)) &&
                station.equipment(CookRecipes.Zone.CONTAINER).stream().anyMatch(o->o.id==to)) {
            pour=new CookPour(targets,to,item,now());
            showPour(to,false);
        }
        transfer.move(to,id);
        nextItems=0;
    }
    private void observePour(long time) {
        if (pour==null) return;
        if (!pour.received && pour.arrived(targets)) {
            pour.received=true;
            showPour(pour.dest,true);
        }
        if (time>=pour.deadline || pour.received && pour.debited(targets)) pour=null;
    }

    private static boolean potArea(String key) {
        return POT_ROW.equals(key) || VESSELS.equals(key) || key.startsWith("pot.row.") || key.startsWith("remove.") ||
                key.startsWith("inventory.item."+POT_ROW) || key.startsWith("inventory.group."+POT_ROW);
    }
    private static boolean heaterArea(String key) {return key.equals("heater.inventory") || key.startsWith("inventory.item.heater.inventory") || key.startsWith("inventory.group.heater.inventory");}
    void drop(int x,int y,DraggableComponent item) {
        if (item instanceof CookLiquidDrag) {
            if (item!=liquidDrag || hud.getDraggedItem()!=liquidDrag) return;
            cancelLiquidDrag();
            pressed=origin=null;
            gesture=null;
            Hit target=at(x,y);
            if (target!=null) transferLiquid((CookLiquidDrag)item,target);
            return;
        }
        if (dosing()) return;
        Hit h=at(x,y);
        if (h==null || chooser || dropdown || supplyLine!=null) return;
        long id=CookTargets.dragged(item);
        if (id>0 && CookStation.liquidInContainer(targets,id)) {
            CookJug m=measurement();
            CookLiquidDrag drag=CookLiquidDrag.begin(targets,m,id,p);
            if (drag!=null && (h.liquidPot!=0 || liquidArea(m,h.key)!=null)) {
                transferLiquid(drag,h);
                return;
            }
        }
        if (take!=null) {
            if (!taking() && (h.key.startsWith("take.source") || h.key.startsWith("take.dest"))) {
                targets.refresh(hud,highRes);
                CookTargets.Node node=targets.nodes.get(id);
                if (h.key.startsWith("take.source")) {
                    for (CookChoices.Option option:take.sources(targets)) {
                        if (option.id!=id && !targets.inside(option.id,id)) continue;
                        targets.choices.chooseSupply(CookTakeOut.SLOT,option.id==id?targets.parents.get(id):id,
                                option.id==id?option:null);
                        take.changed();
                        break;
                    }
                } else if (node!=null) chooseTakeInventory(node);
                hud.resetDrag();
                pressed=null;
            }
            return;
        }
        if (id>0 && station.potIndex>=0 && h.key.equals("select."+station.potIndex)) {
            targets.refresh(hud,highRes);
            station.equip(CookRecipes.Zone.CONTAINER,id);
            return;
        }
        if (id>0 && heaterArea(h.key) && id==station.vessel()) {
            heat(id,station.heater(),false);
            return;
        }
        if (potArea(h.key) && id>0 && station.ingredient>=0) {
            addItem(station.key(station.ingredient),id,station.receiving(),false);
            return;
        }
        if (!"receiver.select".equals(h.key) && !"result".equals(h.key)) return;
        targets.refresh(hud,highRes);
        if ("receiver.select".equals(h.key)) {
            CookTargets.Node node=targets.nodes.get(id);
            if (node!=null) chooseDestination(node);
            else output.status="Choose a reachable container";
        } else {
            output.arm(false,targets);
            output.route(targets,id,now());
        }
        hud.resetDrag();
        pressed=null;
    }

    private void chooseDestination(CookTargets.Node node) {
        if(!node.storage || receiverLocked())return;
        if(recipes.current()!=null) {
            short id=recipes.current().getRecipeId();
            if (node.id!=receiverId()) recipes.distributeTo.remove(id);
            chooseReceiver(node.playerInventory?CookTargets.MAIN:node.id);
            if ((recipes.paired() || recipes.singleTarget() || node.bin!=CookRules.Bin.OTHER) && node.closed && !targets.expanded.contains(node.id)) {
                targets.toggle(hud,node);
                nextItems=0;
            }
        }
        destinationChosen=true;
        output.select(node);
        output.arm(recipes.goal()!=null && !recipes.paired() && !recipes.singleTarget() && !output.busy(),targets);
    }
    private void chooseReceiver(long id) {
        if (recipes.parentContainer()!=0) recipes.chooseReceiver(id);
        else receivers.put(recipes.current().getRecipeId(),id);
    }

    // Closing the kitchen releases scan-owned inventories. A nested dish
    // disappears from the next snapshot until its oven has been opened again.
    // Remember the root only for discovery. Moves still require the live dish.
    private long scanRoot(long id) {
        if (!targets.nodes.containsKey(id)) return inventoryRoots.getOrDefault(id,id);
        long root=id;
        for (int i=0;i<targets.parents.size();i++) {
            Long parent=targets.parents.get(root);
            if (parent==null) break;
            root=parent;
        }
        if (root!=id && root>0 && root!=targets.main.id) inventoryRoots.put(id,root);
        else inventoryRoots.remove(id);
        return root;
    }
    private String receiverSlot() {return "receiver."+(recipes.current()==null?-1:recipes.current().getRecipeId());}
    private long receiverId() {
        if(recipes.current()==null)return targets.main.id;
        short recipe=recipes.current().getRecipeId();
        long id=targets.choices.pins.get(receiverSlot());
        if (id==0) id=recipes.stepReceiver();
        if (id==0) id=receivers.getOrDefault(recipe,CookTargets.MAIN);
        CookTargets.Node node=targets.nodes.get(id);
        // A selected external output can briefly disappear while the inventory reloads.
        if (id==CookTargets.MAIN || node!=null && !node.storage) return targets.main.id;
        return id;
    }
    private boolean receiverLocked() {return targets.choices.pins.get(receiverSlot())!=0;}

    static long now() { return System.nanoTime()/1000000; }
    private boolean taking() {return take!=null && take.busy();}
    String takeTitle() {return take==null?null:tr("Take out")+" · "+take.name;}
    boolean stopCurrent() {
        if (dosing()) {
            dosing.result="Stopped";
            nextItems=0;
            return true;
        }
        if (taking()) {
            take.stop(bulk);
            nextItems=0;
            return true;
        }
        if (output.current()==null || hud.getWorld()==null ||
                queueConnection!=hud.getWorld().getServerConnection()) return false;
        boolean stop=output.stopCurrent(bulk,now());
        nextItems=0;
        composition=null;
        if (stop) hud.getWorld().sendLocalAction(PlayerAction.STOP);
        return true;
    }
    void tick(boolean visible,boolean remastered,long time) {
        if (!visible) cancelLiquidDrag();
        highRes=remastered;
        com.wurmonline.client.comm.SimpleServerConnectionClass connection=hud.getWorld()==null?null:hud.getWorld().getServerConnection();
        if (connection!=null && !connection.isLoggedIn()) connection=null;
        boolean disconnected=sessionConnection!=null && connection!=sessionConnection;
        sessionConnection=connection;
        if ((output.current()!=null || output.stopping() || taking()) && (hud.getWorld()==null || queueConnection!=hud.getWorld().getServerConnection()
                || queueConnection!=null && !queueConnection.isLoggedIn())) {
            if (taking()) take.stop(bulk);
            output.clearQueue();
            queueConnection=null;
        }
        if (disconnected) {
            pour=null;
            targets.jugDials.clear();
            output.results=new CookTakeOut.History();
            recipes.pin(null);
            take=null;
            chooser=true;
            nextRecipes=nextItems=0;
        }
        if (visible && take==null && time>=nextRecipes) {
            recipes.refresh(book);
            if (!chooser && recipes.current()==null) contents();
            if (recipes.goal()==null && output.armed) output.arm(false,targets);
            nextRecipes=time+750;
        }
        // A preview or the old recipe behind the catalogue is not an active
        // kitchen. Only outstanding transfers still need inventory receipts.
        boolean working=visible && !chooser && recipes.current()!=null;
        if (dosing() && (!working || hud.getWorld()==null ||
                hud.getWorld().getServerConnection()!=dosing.connection || dosing.connection==null ||
                !dosing.connection.isLoggedIn())) stopCurrent();
        boolean transferring=output.busy() || station.pending() || taking() || dosing() || pour!=null;
        if (scan.update(hud.getWorld(),visible,working,transferring,time) || output.changed) nextItems=0;
        if (take!=null) nextItems=Math.min(nextItems,take.nextCheck());
        if (time>=nextItems && (working || transferring)) {
            targets.refresh(hud,highRes);
            observePour(time);
            if (working) scan.snapshot(targets);
            if ((working && take==null) || station.pending()) station.sync();
            output.check(targets,time);
            if (output.readyAfterStop(targets,time,hud.progressDone())) output.observePair(targets,time);
            if (taking()) take.advance(targets,this::moveResult,time);
            if (dosing()) dosing.advance(hud,targets,measurement(),this::moveLiquid,time);
            if (output.current()==null && !output.stopping() && !taking()) queueConnection=null;
            if (working && take==null) {
                output.observe(targets,recipes,time);
                output.results.observe(recipes,targets,station.vessel());
            }
            // Once a hand preparation has its ingredient there is no need to
            // open every other bin. The pickers still request alternatives.
            if (working) limitSearch=take==null && recipes.toolAndIngredient() && (output.busy() || station.item(1)!=null);
            nextItems=time+(dosing() || pour!=null?120:output.busy()||output.armed||station.pending() ? 250 : dropdown?450:950);
        }
        if (working) {
            long focus=scanRoot(take==null?receiverId():take.destination);
            scan.dispatch(time,targets,limitSearch && supplyLine==null && !dropdown?focus:0);
        }
    }

    String tr(String key) { return strings.get(key,locale); }
    private boolean hit(String key,String tip,int x,int y,int w,int h,Runnable run) {
        Hit r=new Hit(key,tip,x,y,w,h,run);
        hits.add(r);
        return r.contains(mouseX,mouseY);
    }
    private void label(String text,int x,int y,int w,int h,int color,boolean bold) {
        p.label(text,x,y,w,h,color,bold,false,false);
    }
    private void title(String text,int x,int y,int w,int h) {
        p.heading(text,x,y,w,h,GOLD,true);
    }
    private void button(String key,String text,String tip,int x,int y,int w,int h,Runnable run) {
        boolean hot=hit(key,tip,x,y,w,h,run);
        boolean down=hot && key.equals(pressed);
        p.action(key,x,y,w,h,hot,down);
        p.label(text,x+5,y+(down?1:0),w-10,h,hot?HOVER:CREAM,hot,true,true);
    }
    private void compactButton(String key,String text,String tip,int x,int y,int w,boolean enabled,Runnable run) {
        boolean hot=hit(key,tip,x,y,w,24,enabled?run:null)&&enabled;
        boolean down=hot&&key.equals(pressed);
        p.action(key,x,y,w,24,hot,down);
        if(enabled)p.fill(x+4,y+21,w-8,1,GREEN);
        p.label(text,x+4,y+(down?1:0),w-8,24,!enabled?0x948778:hot?HOVER:GREEN,true,true,true);
    }
    private void favoriteStar(Recipe recipe,int x,int y) {
        if(CookDanky.reference(recipe) || recipe==CookBread.SLICE || recipe==CookWater.SALT)return;
        short id=recipe.getRecipeId();boolean favorite=recipe.isFavourite();
        boolean hot=hit("favorite."+id,tr(favorite?"Remove favorite":"Add favorite"),x,y,24,24,()->{
            Recipe live=recipes.known.get(id);
            if(live!=null){
                if(CookPreparations.local(live))CookPreparations.favorite(live,!live.isFavourite());
                else book.sendRecipeFavourite(id,!live.isFavourite());
                nextRecipes=0;
            }
        });
        p.star(x+4,y+4,favorite,hot);
    }

    /** Visible rows are the only ones with hit rectangles. Track clicks jump to a position. */
    private int start(String key,int size,int x,int y,int w,int h,int stride) {
        int count=h/stride, max=Math.max(0,size-count);
        int start=Math.min(scroll.getOrDefault(key,0),max);
        scroll.put(key,start);
        if (max>0 && count>0) {
            Hit view=new Hit(key,"",x,y,w,h,null);
            view.wheel=key;
            view.max=max;
            hits.add(view);
            int track=count*stride;
            UiScrollModel model=new UiScrollModel();
            model.range(size,count);
            model.geometry(track,0,10);
            model.setValue(start);
            int thumb=model.thumbSize();
            p.fill(x+w-9,y,8,track,0x15120f);
            boolean hot=hit("bar"+key,"",x+w-11,y,12,track,()->scroll.put(key,
                    Math.min(max,Math.max(0,(mouseY-y-thumb/2)*max/Math.max(1,track-thumb)))));
            Hit bar=hits.get(hits.size()-1);
            bar.bar=model; bar.scrollKey=key;
            p.fill(x+w-8,y+model.thumbStart(),6,thumb,hot?HOVER:0xb38a51);
        }
        return start;
    }

    void draw(CookPaint paint,boolean remastered,int x,int y,int w,int h) {
        p=paint;
        highRes=remastered;
        row=Math.max(28,p.size()+18);
        locale=p.language();
        Hit hover=liquidDrag!=null && hud.getDraggedItem()==liquidDrag?at(mouseX,mouseY):null;
        hits.clear();
        p.body.hideSearch();
        if (w<340 || h<270) {
            p.panel(x,y,w,h,false);
            title(tr("Enlarge window"),x,y,w,h);
            return;
        }
        // The first visible frame can precede the HUD tick on a restored window.
        tick(true,remastered,now());
        highlightedPot=pour!=null && !pour.received?pour.dest:dosing()?dosing.dest:0;
        if (hover!=null && liquidDrag!=null && manualLiquid()) {
            long to=liquidTarget(liquidDrag.start,hover);
            if (liquidAmount(liquidDrag,measurement(),to)>0) highlightedPot=to;
        }
        layout=new CookLayout(x,y,w,h);
        if (take!=null) {
            takeScreen(layout);
            return;
        }
        station.sync();
        if (measurement()==null) { measuring=null;exactReceiver=0;dosing=null; }
        if (recipes.current()==null) composition=null;
        else {
            boolean direct=station.potIndex<0;
            long container=direct?receiverId():station.vessel();
            CookRecipes.Line first=recipes.currentLines.isEmpty()?null:station.line(0);
            if (composition==null || contentsRevision!=targets.revision ||
                    first!=contentsLine || composition.vessel!=container) {
                composition=direct?new CookContents(recipes,targets,container,true):targets.batch(recipes,container);
                contentsLine=first;
                contentsRevision=targets.revision;
            }
        }
        scene(layout);
        if (chooser) {catalog(layout);return;}
        recipeCard(layout.bookX,layout.selectorY,layout.bookW,58);
        if (recipes.goal()!=null) {
            int top=recipePath(layout.bookX,layout.bookY,layout.bookW);
            bookTop=top;bookMaximum=Math.max(0,layout.takeY()-6-top);
            int height=bookHeight<0?bookMaximum:Math.min(bookHeight,bookMaximum);
            height=page("book",recipes.current(),recipes.currentLines,layout.bookX,top,layout.bookW,
                    height,true);
            int gripY=top+height-13;
            p.panel(layout.bookX,gripY,layout.bookW,13,true);
            hit("book.grip",tr("Recipe height"),layout.bookX,gripY,layout.bookW,13,null);
            p.fill(layout.bookX+layout.bookW/2-24,gripY+4,48,1,GOLD);
            p.fill(layout.bookX+layout.bookW/2-24,gripY+8,48,1,GOLD);
            kitchen(layout);
            takeToggle(layout);
        }
        if (supplyLine!=null) {p.body.hideSearch();ingredients(x,y,w,h);}
        if(dropdown) {p.body.hideSearch();destinations(x,y,w,h,layout.potX,layout.selectorY+62,layout.zoneW);}
        if(floating!=Long.MIN_VALUE) {
            p.body.volume.visible=false;
            floatingInventory(x,y,w,h);
        }
    }

    private void bookScene(CookLayout l,String art) {
        p.art("book-"+art,l.x,l.y,l.w/3,l.h);
        if (l.bannerH>0) p.art(chooser?CookArt.BOOK_BANNER:CookArt.KITCHEN_BANNER,
                l.bookX,l.bannerY,l.bookW,l.bannerH);
    }

    private void scene(CookLayout l) {
        String bookArt="pie-dish";
        if (recipes.goal()!=null && recipes.goal().getName().toLowerCase(Locale.ROOT).contains("cake")) bookArt="baking-stone";
        long masterVessel=0;
        for(int i=0;i<recipes.lines.size();i++)if(recipes.lines.get(i).zone==CookRecipes.Zone.CONTAINER) {
            CookRecipes.Line line=recipes.lines.get(i);
            masterVessel=recipes.current()==recipes.goal()?station.vessel():CookJug.selected(recipes.goal(),i,line,targets);break;
        }
        for (InventoryMetaItem item:targets.inventory(masterVessel)) {
            String key=CookArt.key(item.getBaseName());
            if ("pie".equals(key)) {bookArt="cottage-pie";break;}
            if ("gravy".equals(key)) bookArt="pie-filling";
            else if ("mash".equals(key) && bookArt.equals("pie-dish")) bookArt="mashed-potato";
        }
        String vessel="free",heat="free",food="free",tool="free";
        InventoryMetaItem pot=targets.items.get(station.vessel());
        if (pot!=null) {
            String key=CookArt.key(pot.getBaseName());
            vessel="pot".equals(key)?"cauldron":"pan".equals(key)?"sauce-pan":"dish".equals(key)?"cupboard":"bowl".equals(key)?"pottery-bowl":"free";
        }
        CookTargets.Node heater=targets.nodes.get(station.heater());
        if (heater!=null) heat="fire".equals(CookArt.key(heater.base))?"campfire":"oven";
        Recipe current=recipes.current();
        boolean milk=false;
        if(current!=null) {
            String key=CookArt.key(current.getName());
            food="stock".equals(key)?"stock-veg":"gravy".equals(key)?"gravy":"meat".equals(key)?"meat":"mash".equals(key)?"potato":"cornflour".equals(key)?"corn":"salt".equals(key)?"salt":"free";
            int visible=measuring==null?visibleIngredient():liquidIndex;
            milk=visible>=0 && station.line(visible).milk;
            if (visible>=0 && "salt".equals(CookArt.key(station.line(visible).name))) food="salt";
            if (measuring==null && CookRecipes.usesHand(current)) tool="hand";
            // Add ingredient occupies the left card only. The tool card on
            // the right still displays the selected knife, fork or grindstone.
            if (measuring==null) for(int i=0;i<recipes.currentLines.size();i++) {
                CookRecipes.Line line=station.line(i);
                if(line.zone!=CookRecipes.Zone.TOOL)continue;
                InventoryMetaItem selected=targets.items.get(station.selected(i));
                if(selected==null)continue;
                key=CookArt.key(selected.getBaseName());
                if(key==null)key=CookArt.key(line.name);
                tool=CookPreparations.butcheringKnife(selected)?"butchering-knife":
                        "knife".equals(key)?"knife":"fork".equals(key)?"fork":"stone".equals(key)?"grindstone":"free";
                if(!"free".equals(tool))break;
            }
        }
        int col=l.w/3,mid=l.h/2;
        bookScene(l,bookArt);
        p.art("vessel-"+vessel,l.x+col,l.y,col,mid);
        p.art("heat-"+heat,l.x+2*col,l.y,l.w-2*col,mid);
        if (recipes.paired()) {
            inputScene(composition.activeItem,l.x+col,l.y+mid,col,l.h-mid);
            inputScene(composition.targetItem,l.x+2*col,l.y+mid,l.w-2*col,l.h-mid);
            return;
        }
        if (current==CookWater.SALT) {
            p.art("food-free",l.x+col,l.y+mid,col,l.h-mid);
            int size=Math.min(l.sx(235),l.h-mid);
            p.art("food-sea-salt",l.x+col+(col-size)/2,l.y+mid,size,size);
        } else p.art(milk?"food-free":"food-"+food,l.x+col,l.y+mid,col,l.h-mid);
        p.art("tool-"+tool,l.x+2*col,l.y+mid,l.w-2*col,l.h-mid);
        if (milk) return;
        for(int i=0;i<recipes.currentLines.size();i++) {
            CookRecipes.Line line=recipes.currentLines.get(i);
            if(line.filter==null || !line.name.toLowerCase(Locale.ROOT).contains("cereal"))continue;
            CookChoices.Option chosen=station.item(i);
            if(chosen==null)break;
            String grain=CookArt.key(targets.items.get(chosen.id).getBaseName());
            int cell="wheat".equals(grain)?0:"barley".equals(grain)?1:"rye".equals(grain)?2:"oat".equals(grain)?3:-1;
            if(cell>=0) {
                int size=Math.min(l.sx(274),l.h-mid),gx=l.x+col+(col-size)/2;
                p.art("food-free",l.x+col,l.y+mid,col,l.h-mid);
                p.cell("cereals",gx,l.y+mid,size,cell,2);
            }
            break;
        }
    }

    private void inputScene(long id,int x,int y,int w,int h) {
        InventoryMetaItem item=targets.items.get(id);
        String key=item==null?null:CookArt.key(item.getBaseName());
        String art="salt".equals(key)?"salt":"meat".equals(key) || "raw".equals(key)?"meat":
                "corn".equals(key) || "cornflour".equals(key)?"corn":
                "mash".equals(key) || "potato".equals(key)?"potato":
                "tomato".equals(key)?"tomato":"gravy".equals(key)?"gravy":"stock".equals(key)?"stock-veg":"free";
        p.art("food-"+art,x,y,w,h);
    }

    private int recipePath(int x,int y,int w) {
        int count=recipes.path.size(),height=count>=3?44:49;
        for(int i=0;i<count;i++) {
            final int level=i;
            Recipe recipe=recipes.path.get(i);
            String stepName=recipes.stepName(i);
            boolean active=i==count-1;
            int top=y+i*(height+6),indent=Math.min(i*22,w/3);
            boolean hot=hit("path."+i,stepName,x,top,w,height,()->navigate(active && level>0?level-1:level));
            p.panel(x,top,w,height,true);
            if(active)p.fill(x+2,top+3,3,height-6,GOLD);
            CookIngredientFilter filter=recipes.stepFilter(i);
            if (filter==null) p.recipeIcon(recipe,x+9+indent,top+(height-30)/2,30);
            else p.icon(CookRules.icon(filter.food),filter.food,x+9+indent,top+(height-30)/2,30);
            String role=i==0?tr("Master recipe"):tr("Level")+" "+(i+1)+" / "+tr(active?"Selected recipe":"Parent recipe");
            String skill=CookRecipes.skill(recipe);
            int sw=p.dataWidth(skill,false)+6;
            p.small(role,x+46+indent,top+3,Math.max(1,w-54-indent-(sw<w/2?sw+8:0)),18,GOLD,false,false);
            p.emphasis(stepName,x+46+indent,top+20,w-54-indent,height-22,hot?HOVER:CREAM,false);
            if(sw<w/2)p.small(skill,x+w-sw-6,top+3,sw,18,CREAM,false,true);
        }
        return y+count*(height+6);
    }

    private int visibleIngredient() {
        if (station.ingredient>=0) return station.ingredient;
        if (station.potIndex>=0 || recipes.paired()) return -1;
        if (directIngredient>=0 && directIngredient<recipes.currentLines.size() &&
                station.line(directIngredient).zone==CookRecipes.Zone.INGREDIENT) return directIngredient;
        for(int i=0;i<recipes.currentLines.size();i++)
            if(station.line(i).zone==CookRecipes.Zone.INGREDIENT)return i;
        return -1;
    }

    // take.mode and take.action are separate 32 px HIGH actions. The two
    // take.select cards share the 120 x 24 caption and cook.queue.counts
    // supplies the common baseline for all eight numbered buttons.
    private void takeToggle(CookLayout l) {
        int x=l.x+l.sx(48),w=l.sx(272);
        String text=tr(taking()?"Stop":take==null?"Take out":"Back");
        boolean enabled=take!=null || !output.busy() && !station.pending() && !dosing();
        String hint=enabled?text+" · "+recipes.stepName(recipes.path.size()-1):tr("Waiting for inventory");
        if (!enabled) {
            hit("take.mode",hint,x,l.takeY(),w,32,null);
            p.action("take.mode",x,l.takeY(),w,32,false,false);
            p.label(text,x+5,l.takeY(),w-10,32,0x948778,false,true,true);
        } else button("take.mode",text,hint,x,l.takeY(),w,32,this::toggleTake);
    }

    private void toggleTake() {
        if (taking()) {stopCurrent();return;}
        if (take==null) {
            if (recipes.current()==null || output.busy() || station.pending()) return;
            refreshStation();
            long vessel=station.vessel(),dest=recipes.parentContainer();
            long recent=output.results.observe(recipes,targets,vessel);
            take=new CookTakeOut(recipes,vessel>0?vessel:receiverId(),dest!=0?dest:targets.main.id);
            take.open(targets,recent);
            output.arm(false,targets);
        } else take=null;
        supplyLine=null;dropdown=false;dosing=null;exactReceiver=0;
        composition=null;
        nextItems=nextRecipes=0;
    }

    private void openDestinations() {
        p.body.clearFilter("destinations");
        destinationRows=0;
        dropdown=true;
        scroll.remove("destinations");
    }

    private void chooseTakeInventory(CookTargets.Node node) {
        if (taking() || dosing() || !node.storage) return;
        take.choose(node);
        dosing=null;
        if (node.closed && !targets.expanded.contains(node.id)) targets.toggle(hud,node);
        nextItems=0;
    }

    private void moveResult(long destination,long item) {
        // Stop cancels future requests, but cannot undo the last one.
        nextTake=now()+CookTakeOut.INTERVAL;
        bulk.move(transfer,destination,item);
    }

    private void startTake(int count) {
        if (take==null || take.liquid || taking() || now()<nextTake || output.busy() || station.pending()) return;
        targets.refresh(hud,highRes);
        queueConnection=hud.getWorld().getServerConnection();
        take.start(targets,this::moveResult,count,now());
        nextItems=0;
    }

    private void takeScreen(CookLayout l) {
        take.refresh(targets,now());
        CookJug m=measurement();
        CookTargets.Node dest=targets.nodes.get(take.destination);
        int col=l.w/3,mid=l.h/2;
        bookScene(l,"pie-dish");
        p.art("vessel-free",l.x+col,l.y,col,mid);
        p.art("heat-free",l.x+2*col,l.y,l.w-2*col,mid);
        inputScene(take.selected==null?0:take.selected.id,l.x+col,l.y+mid,col,l.h-mid);
        p.art("tool-free",l.x+2*col,l.y+mid,l.w-2*col,l.h-mid);
        takePage(l);
        takeToggle(l);
        int x=l.potX,y=l.selectorY,w=l.zoneW;
        takeCard(false,x,y,w);
        if (m==null) {
            takeCard(true,x,l.bottom-58,w);
            if (bar==null || bar.count!=CookTakeOut.LIMIT || bar.width!=w) bar=new CookQueueBar(CookTakeOut.LIMIT,w);
        } else {
            measurePanel(m,false,x,l.bottom,w,l.lowerHeight());
            measurePanel(m,true,l.heatX,l.bottom,w,l.lowerHeight());
        }
        int reserve=m==null?58+bar.height+12:2*row+90;
        int bottom=Math.min(l.bottom-reserve,Math.max(l.upperBottom,y+110));
        int stride=Math.max(21,p.size()+6),height=bottom-y-66;
        boolean table=height>=74+stride && w>=236 && dest!=null;
        if (table) {
            CookInventory state=tables.computeIfAbsent("take.inventory"+dest.id,k->new CookInventory(2));
            state.keepGroup=take.group==null?null:take.group.key;
            int rows=state.visible(targets,dest.id).size();
            height=74+Math.max(1,Math.min(rows,(height-74)/stride))*stride;
        } else height=40;
        int top=bottom-height;
        p.panel(x,top,w,height,false);
        if (table) inventoryTable("take.inventory",dest.id,x+4,top+3,w-8,height-46,dest.closed,true,null);
        long time=now();
        String issue=!taking() && time<nextTake && m==null?"Waiting for inventory":take.status(time);
        String status;
        if (m!=null) {
            if (m.dest==0 || !issue.isEmpty() && m.inJug==0) status=tr(issue);
            else if (CookExact.capacity(targets.nodes.get(m.dest))==0) status=tr("Liquid needs a vessel");
            else status=take.name+" · "+m.inPot+" g"+(m.range.isEmpty()?"":" / "+m.range);
            label(status,x+9,bottom-36,w-18,32,m.dest>0 && issue.isEmpty()?GOLD:WARNING,true);
        } else {
            boolean ready=!taking() && time>=nextTake && take.count()>0;
            status=taking()?tr(issue)+" · "+take.remaining():
                    issue.isEmpty()?tr("Ready to move")+" · "+take.ready():tr(issue);
            String hint=take.name+"\n"+status;
            int bw=Math.min(150,Math.max(96,w/2));
            hit("take.status",hint,x+5,bottom-36,w-bw-10,32,null);
            label(status,x+9,bottom-36,Math.max(1,w-bw-18),32,taking()?GOLD:issue.isEmpty()?GREEN:WARNING,true);
            jugButton("take.action",tr("Take out"),hint,x+w-bw-5,bottom-36,bw,ready,()->startTake(1));
            drawQueue(x,bottom+6,ready?this::startTake:null,take.count());
        }
        if (dropdown) {
            p.body.hideSearch();
            destinations(l.x,l.y,l.w,l.h,x,y+62,w);
        } else if (supplyLine!=null) {
            p.body.hideSearch();
            ingredients(l.x,l.y,l.w,l.h);
        }
    }

    private void takeCard(boolean from,int x,int y,int w) {
        String key=from?"take.source":"take.dest",role=tr(from?"Source inventory":"Destination");
        CookChoices.Option item=take.selected;
        CookTargets.Node node=targets.nodes.get(take.destination);
        String name=from?(item==null?take.name:item.name):
                node==null?tr("Unavailable"):node==targets.main?tr("Inventory"):node.name;
        String info=role;
        if (from) info=item==null?tr("Select a source"):item.details(strings,locale);
        else if (take.group!=null) {
            CookTargets.Node next=targets.nodes.get(take.receiving);
            info=next==null?tr("Distribution complete"):tr("To")+" "+next.label();
        }
        long id=from?(item==null?0:item.id):take.destination;
        String tip=name+" · "+info+(id>0?"  #"+id:"");
        Runnable open=from?()->openSupply(take.product,CookTakeOut.SLOT,x,y,w):this::openDestinations;
        boolean enabled=!taking() && !dosing();
        boolean hot=hit(key,tip,x,y,w,58,enabled?open:null);
        if (id>0) itemTarget(id);
        p.panel(x,y,w,58,true);
        int left=x+9;
        if (w>=228) {
            if (from && item==null) p.recipeIcon(take.recipe,x+8,y+8,40);
            else if (from) p.icon(item.icon,targets.items.get(id).getBaseName(),x+8,y+8,40);
            else p.icon((short)(node==null?0:node.icon),node==null?"backpack":node.base,x+8,y+8,40);
            left=x+56;
        }
        int bx=x+w-126,end=w<228?x+w-7:bx-4;
        label(name,left,y+3,end-left,26,hot&&enabled?HOVER:id==0?WARNING:CREAM,true);
        p.small(info,left,y+29,end-left,24,GOLD,false,false);
        if (w<228) return;
        if (enabled) button(key+".button",tr("Select"),tip,bx,y+17,120,24,open);
        else {
            p.action(key+".button",bx,y+17,120,24,false,false);
            p.label(tr("Select"),bx+4,y+17,112,24,0x948778,false,true,true);
        }
    }

    private void takePage(CookLayout l) {
        int x=l.bookX,w=l.bookW,y=l.selectorY;
        p.panel(x,y,w,58,true);
        int left=x+9;
        if (w>=220) {
            p.recipeIcon(take.recipe,left,y+11,36);
            left+=44;
        }
        int end=x+w-8;
        if (w>=250 && !taking()) {
            end=x+w-130;
            button("take.choose",tr("Press to select"),tr("Choose recipe"),end+4,y+17,120,24,()->{
                contents();p.body.clearSearch();
            });
        }
        p.emphasis(tr("Take out"),left,y+4,end-left,25,GOLD,false);
        label(take.name,left,y+29,end-left,24,CREAM,true);
    }

    private void kitchen(CookLayout l) {
        int limit=queueLimit();
        if (bar==null || bar.count!=limit || bar.width!=l.zoneW) bar=new CookQueueBar(limit,l.zoneW);
        CookJug active=measurement();
        int reserve=active!=null?2*row+82:station.ingredient>=0?ADD_PANEL_HEIGHT:recipes.paired()?90:58;
        ingredientBottom=l.bottom-reserve;
        int top=l.selectorY,bottom=Math.min(l.upperBottom,ingredientBottom-bar.height-12);
        int available=bottom-top;
        cookQueueY=bottom+6;
        if(station.potIndex>=0) inventoryPanel(false,active,l.potX,bottom,l.zoneW,available);
        else receiver(l.potX,top,l.zoneW,bottom);
        if (recipes.paired()) {
            inputCard(0,l.potX,l.bottom,l.zoneW);
            inputCard(1,l.heatX,l.bottom,l.zoneW);
            return;
        }
        if(station.heaterIndex>=0) inventoryPanel(true,active,l.heatX,bottom,l.zoneW,available);
        if(active!=null) {
            measurePanel(active,false,l.potX,l.bottom,l.zoneW,l.lowerHeight());
            measurePanel(active,true,l.heatX,l.bottom,l.zoneW,l.lowerHeight());
            return;
        }
        if(station.ingredient>=0) addPanel(l.potX,l.bottom,l.zoneW);
        else if(station.potIndex<0) {
            int index=visibleIngredient();
            if(index>=0) choiceCard(index,station.line(index),l.potX,l.bottom-58,l.zoneW,58);
        }
        if (CookRecipes.usesHand(recipes.current())) {
            handCard(l);
            return;
        }
        for(int i=0,offset=0;i<recipes.currentLines.size();i++) {
            if(station.line(i).zone!=CookRecipes.Zone.TOOL)continue;
            choiceCard(i,station.line(i),l.heatX,l.bottom-58-offset,l.zoneW,58);
            offset+=62;
        }
    }

    // The only permitted tool is always pinned. Leave the cuff at the near
    // edge of the counter visible and keep body IDs out of saved item pins.
    private void handCard(CookLayout l) {
        boolean available=targets.handId>0;
        String title=tr("Chef's hand");
        String hint=available?tr("Selected automatically"):tr("Hand unavailable");
        int w=Math.min(l.zoneW,Math.max(p.dataWidth(title,true),p.dataWidth(title,false))+48);
        int x=l.heatX+l.zoneW-w,y=l.y+l.h/2+l.sy(20),h=38;
        hit("tool.hand",title+" · "+hint,x,y,w,h,null);
        p.panel(x,y,w,h,true);
        p.pin(x+7,y+7,true,false);
        label(title,x+35,y,w-44,h,available?GREEN:WARNING,true);
    }

    private void drawQueue(int left,int top,IntConsumer action,int free) {
        int used=take==null?output.queued():take.remaining();
        String title=tr(take==null?"Cooking queue":"Take out queue")+" · "+used+" / "+bar.count;
        long now=System.nanoTime();
        for (int i=0;i<bar.count;i++) {
            int x=left+bar.left(i),y=top+bar.top(i);
            CookPair job=take==null?output.at(i):null;
            String tip=title;
            if (job!=null) tip+="\n"+(i==0?progress(job):tr("Queued")+" · "+job.name);
            if (take!=null) tip+="\n"+take.name;
            int count=Math.min(i+1,free);
            boolean enabled=action!=null && count>0;
            if (enabled) tip+="\n"+tr("Add to queue")+" · "+tr(take==null?"Cook":"Take out")+" × "+count;
            Hit cell=new Hit((take==null?"cook.queue.":"take.queue.")+i,tip,x,y,bar.cellW,bar.cellH,
                    enabled?()->action.accept(count):null);
            hits.add(cell);
            boolean hot=enabled && cell.contains(mouseX,mouseY);
            cell.motion=bar.motion[i];
            cell.motion.update(enabled || i<used,hot,hot && cell.key.equals(pressed),now);
            p.queueCell(bar,i,x,y,i<used,enabled);
        }
    }

    private void inputCard(int index,int x,int bottom,int w) {
        CookRecipes.Line line=station.line(index);
        boolean chosen=composition.portions.get(line).count>0;
        p.panel(x,bottom-90,w,32,false);
        label(tr("Ingredient")+" "+(index+1)+" · "+line.name,x+9,bottom-89,w-18,30,chosen?GREEN:GOLD,true);
        choiceCard(index,line,x,bottom-58,w,58);
    }

    private CookDistribution distribution(long id) {
        return recipes.distribution(id);
    }

    private void distributionToggle(long owner,CookInventory.Row group,int x,int y,int w,int h) {
        CookDistribution old=distribution(owner);
        boolean checked=old!=null && (group==null || group.key.equals(old.key));
        CookDistribution mode=checked?old:new CookDistribution(owner,group,recipes);
        InventoryMetaItem source=targets.items.get(composition.targetItem);
        int free=mode.forCook(targets,source).size();
        String text=tr("Distribute evenly")+" · "+free;
        String tip=text;
        if (group!=null) {
            tip=group.name+"\n"+tr("Distribute evenly")+" · QL ↓";
            if (recipes.singleTarget() && !recipes.toolOnLiquid() && source!=null)
                tip+="\n"+tr("Add")+" · "+source.getDisplayName()+" · "+mode.forAdd(targets,source).size();
            tip+="\n"+tr(CookPreparations.actionName(recipes.current()))+" · "+free;
        }
        short recipeId=recipes.current().getRecipeId();
        String key=group==null?"output.distribute":"output.distribute."+group.key;
        boolean hover=hit(key,tip,x,y,w,h,output.busy() || station.pending()?null:()->{
            if (checked) recipes.distributeTo.remove(recipeId);
            else recipes.distributeTo.put(recipeId,mode);
            composition=null;
            nextItems=0;
        });
        p.pin(x,y+(h-24)/2,checked,hover);
        int color=checked && (free==0 || output.full(owner))?ERROR:hover?HOVER:checked?GREEN:CREAM;
        if (group==null) label(text,x+28,y,w-30,h,color,false);
        else {
            int pixels=Math.max(12,p.size()-2);
            if (!fitsStackLabel(tr("Distribute evenly"),pixels,w-28)) text=tr("Distribute")+" · "+free;
            if (!fitsStackLabel(tr("Distribute"),pixels,w-28)) text=tr("Distribute");
            p.small(text,x+24,y,w-26,h,color,false,false);
        }
    }

    private static boolean fitsStackLabel(String caption,int pixels,int width) {
        String sample=caption+" · 100";
        return CookTypography.ink(sample,pixels,false,false).width<=width &&
                CookTypography.ink(sample,pixels,true,false).width<=width;
    }

    private void receiver(int x,int y,int w,int bottom) {
        long id=receiverId();String slot=receiverSlot();boolean locked=receiverLocked();
        CookTargets.Node node=targets.nodes.get(id);
        if(node!=null&&output.destination!=id)output.select(node);
        String name=node==null?tr("Unavailable"):node==targets.main?tr("Inventory"):node.name;
        CookPair.Space space=space(composition,activeTool(composition));
        boolean full=output.full(id) || space!=null && space.outputFree<space.results;
        boolean hot=hit("receiver.select",full?name+" · "+tr("Output full"):name,x,y,w,58,locked?null:this::openDestinations);
        if (node!=null) itemTarget(node.id);
        p.panel(x,y,w,58,true);
        p.icon((short)(node==null?0:node.icon),node==null?"backpack":node.base,x+8,y+8,40);
        int bx=x+w-126,controlsY=y+17,rememberX=bx-28,textW=rememberX-x-62;
        label(name,x+56,y+3,Math.max(1,textW),26,hot?HOVER:CREAM,true);
        String detail=tr(recipes.paired() || recipes.toolOnLiquid()?"Output":"Current Container");
        if (full) {
            detail=tr("Full");
            if (node!=null && !node.closed && node.bin==CookRules.Bin.OTHER && distribution(id)==null)
                detail+=" · "+station.capacity(id)+"/100";
        }
        p.small(detail,x+56,y+29,Math.max(1,textW),24,full?ERROR:GOLD,full,false);
        // The inventory header can acquire its real ID after login. Store
        // the logical inventory, independent of the current header ID.
        long choice=id==targets.main.id?CookTargets.MAIN:id;
        boolean over=hit("receiver.remember",tr(CookText.pinHint("container")),rememberX,controlsY,24,24,()->{
            chooseReceiver(choice);
            targets.choices.pins.toggle(slot,choice);
        });
        p.pin(rememberX,controlsY,locked,over);
        if(locked) {
            p.action("receiver.button",bx,controlsY,120,24,false,false);
            p.label(tr("Select"),bx+4,controlsY,112,24,0x948778,false,true,true);
        }else button("receiver.button",tr("Select"),name,bx,controlsY,120,24,this::openDestinations);
        int stride=Math.max(21,p.size()+6),available=bottom-y-68;
        boolean paired=recipes.paired();
        CookDistribution mode=distribution(id);
        CookInventory state=tables.computeIfAbsent("receiver.inventory"+id,k->new CookInventory(2));
        List<CookInventory.Row> rows=state.visible(targets,id);
        // Keep the original control for individually named pans. A selected
        // stack that is filtered out or shrinks must still be switchable off.
        boolean separate=mode!=null?mode.key==null || rows.stream().noneMatch(r->r.key.equals(mode.key)):
                paired && targets.inventory(id).stream().anyMatch(CookDistribution::pan) &&
                rows.stream().noneMatch(r->r.item==null && r.groupParent==id && r.icon==784);
        if (separate) {
            p.panel(x,y+59,w,30,false);
            distributionToggle(id,null,x+5,y+59,w-10,30);
            available-=31;
        }
        int footer=station.heaterIndex<0 && (full || !paired || mode!=null || output.busy() || output.delivered(recipes.current()) ||
                composition.activeItem>0 && composition.targetItem>0)?40:0;
        String failure=output.failure(recipes.current());
        if (!failure.isEmpty()) footer=68;
        if(available>=34+stride+footer && node!=null) {
            int chrome=28+2*3; // Table header plus the two panel insets.
            int count=Math.max(1,Math.min(rows.size(),(available-chrome-footer)/stride));
            int height=chrome+count*stride,top=bottom-height-footer;
            p.panel(x,top,w,height+footer,false);
            inventoryTable("receiver.inventory",id,x+4,top+3,w-8,height-6,node.closed,true,null);
        }
        if(footer>0 && available>=footer) {
            if(node==null || available<34+stride+footer)p.panel(x,bottom-footer,w,footer,false);
            if (!failure.isEmpty()) label(tr(failure),x+8,bottom-footer+3,w-16,28,WARNING,true);
            receiverFooter(x+4,bottom-footer+3+(failure.isEmpty()?0:28),w-8,space,full);
        }
    }
    private void recipeCard(int x,int y,int w,int h) {
        Runnable open=()->{
            contents();p.body.clearSearch();
        };
        String title=tr("Choose recipe");
        Recipe goal=recipes.goal();
        if (goal!=null) title=CookRecipes.title(goal);
        String detail=goal==null?tr("Known recipes"):CookRecipes.skill(goal);
        if (h<48 || w<200) {
            button("choose",title,detail,x+14,y+(h-32)/2,w-28,32,open);
            return;
        }
        int top=y+(h-54)/2;
        boolean hover=hit("choose",detail,x,top,w,54,open);
        p.panel(x,top,w,54,true);
        int left=x+8;
        if (goal!=null && w>=300) {
            p.recipeIcon(goal,left,top+9,36);
            left+=42;
        }
        int buttonX=x+w-126,end=buttonX;
        if(goal!=null){favoriteStar(goal,end-25,top+15);end-=26;}
        p.emphasis(title,left,top+3,end-left-5,24,hover?HOVER:CREAM,false);
        p.small(detail,left,top+27,end-left-5,24,CREAM,false,false);
        button("choose.button",tr("Press to select"),detail,buttonX,top+15,120,24,open);
    }

    private void switchBook(boolean danky) {
        recipes.catalog(danky);
        openedChapters.clear();
        preview=null;
        scroll.remove("catalog");
        scroll.remove("details");
    }
    String playerBook(String name) {
        return CookTargets.blank(name)?tr("My recipe book"):name.trim()+" "+tr("book of recipes");
    }
    private void bookPicker(int x,int y,int width) {
        com.wurmonline.client.game.World world=hud.getWorld();
        String player=world==null || world.getPlayer()==null?null:world.getPlayer().getPlayerName();
        String[] books={playerBook(player),tr("Danky's cook book")};
        int current=recipes.danky?1:0;
        String key="catalog.book";
        boolean hot=hit(key,books[current],x,y,width,28,()->
                CookChoices.openLabels(hud,key,books,current,x,y,width,28,p.size(),i->switchBook(i==1)));
        p.action(key,x,y,width,28,hot,hot && key.equals(pressed));
        p.label(books[current],x+9,y,width-32,28,hot?HOVER:CREAM,true,false,false);
        p.arrow(x+width-19,y+9,true,GOLD);
    }
    private void catalog(CookLayout l) {
        int width=Math.min(920,l.w-24),height=Math.min(540,l.h-24-l.bannerH);
        int left=l.x+(l.w-width)/2, top=Math.min(l.y+(l.h-height)/2,l.bannerY-height-4);
        p.panel(left,top,width,height,true);
        int buttonW=Math.min(116,width/5),beforeButtons=width-2*buttonW-28;
        int pickerW=Math.min(246,beforeButtons-(width>=620?160:12));
        int pickerX=left+beforeButtons-pickerW;
        if(width>=620)p.catalogHeading(tr(recipes.danky?"Recipes":"Known recipes"),left+14,top+9,pickerX-left-25);
        bookPicker(pickerX,top+9,pickerW);
        button("cancel",tr("Close"),"",left+width-12-buttonW,top+9,buttonW,28,()->{
            if(recipes.goal()==null)book.closePressed();else {chooser=false;nextItems=0;}
        });
        int fieldW=(width-34)/2;
        p.small(tr("Recipe name"),left+11,top+43,fieldW,20,GOLD,true,false);
        p.small(tr("Ingredient"),left+23+fieldW,top+43,fieldW,20,GOLD,true,false);
        p.body.showSearch(left+11,top+65,fieldW,left+23+fieldW);
        button("search.clear",tr("Clear"),"",left+width-20-2*buttonW,top+9,buttonW,28,()->p.body.clearSearch());
        int listW=(width-32)*46/100, listX=left+11, listY=top+106, listH=height-118;
        p.panel(listX,listY,listW,listH,false);
        List<CookChapters.Row> rows=CookChapters.rows(recipes,nameQuery,ingredientQuery,openedChapters);
        boolean searching=!nameQuery.trim().isEmpty()||!ingredientQuery.trim().isEmpty();
        int stride=Math.max(36,p.size()+20);
        int first=start("catalog",rows.size(),listX+6,listY+6,listW-12,listH-12,stride);
        if (rows.isEmpty()) title(tr(recipes.sorted.isEmpty()?"No known recipes":"No matching recipes"),listX,listY+8,listW,32);
        for (int i=first;i<Math.min(rows.size(),first+(listH-12)/stride);i++) {
            int rx=listX+6,ry=listY+6+(i-first)*stride,rw=listW-24;
            CookChapters.Row entry=rows.get(i);
            int indent=entry.depth*18;
            if (entry.recipe==null) {
                String skill=entry.key;
                boolean hot=hit("group"+skill,skill,rx,ry,rw,stride,()->{
                    boolean was=openedChapters.contains(skill);
                    if(entry.depth==0)openedChapters.clear();
                    if(!was)openedChapters.add(skill);else openedChapters.remove(skill);
                    scroll.remove("catalog");
                });
                p.fill(rx,ry,rw,stride-1,hot?0x57442a:entry.depth==0?0x413222:0x30291f);
                p.arrow(rx+8+indent,ry+(stride-10)/2,openedChapters.contains(skill)||searching,GOLD);
                if(entry.depth==0)p.emphasis(tr(entry.title),rx+28+indent,ry,rw-74-indent,stride,hot?HOVER:GOLD,false);
                else label(tr(entry.title),rx+28+indent,ry,rw-74-indent,stride,hot?HOVER:GOLD,true);
                p.small(Integer.toString(entry.count),rx+rw-42,ry,30,stride,GOLD,false,true);
            } else {
                Recipe r=entry.recipe;
                short id=r.getRecipeId();
                boolean chosen=preview!=null && preview==id;
                boolean hot=hit("recipe"+id,entry.title,rx,ry,rw,stride,()->{
                    preview=id;
                    scroll.remove("details");
                });
                p.fill(rx,ry,rw,stride-1,chosen?0x285c35:hot?0x4c3a21:i%2==0?0x29231b:0x211c17);
                favoriteStar(r,rx+indent,ry+(stride-24)/2);
                p.recipeIcon(r,rx+27+indent,ry+(stride-22)/2,22);
                label(entry.title,rx+55+indent,ry,Math.max(1,rw-59-indent),stride,hot?HOVER:CREAM,chosen);
            }
        }
        int dx=listX+listW+9,dw=left+width-11-dx;
        Recipe recipe=recipes.lookup(preview);
        if (recipe!=null) page("details",recipe,recipes.describe(recipe),dx,listY,dw,listH,false);
        else {
            p.panel(dx,listY,dw,listH,false);
            title(tr(openedChapters.isEmpty()&&!searching?"Choose a chapter":"Choose recipe"),dx,listY+listH/2-16,dw,32);
        }
    }

    private void selectRecipe(short id) {
        Recipe live=recipes.lookup(id);if(live==null)return;
        recipes.pin(recipes.forCooking(live));resetSteps(0);
        scroll.keySet().removeIf(k->!k.equals("catalog"));chooser=false;nextItems=0;
    }

    // Keep visual row positions independent of the recipe indices used by nested steps.
    private static class BookRow {
        final int index;
        final String toggle, text, summary;
        final boolean ready;
        final Recipe method;
        final CookRecipes.Line option;
        BookRow(int index,Recipe method) {
            this(index,method,null);
        }
        BookRow(int index,Recipe method,CookRecipes.Line option) {
            this.index=index;this.method=method;
            this.option=option;
            toggle=text=summary=null;
            ready=false;
        }
        BookRow(int index,String toggle,String text,String summary) {
            this(index,toggle,text,summary,false);
        }
        BookRow(int index,String toggle,String text,String summary,boolean ready) {
            this.index=index; this.toggle=toggle; this.text=text; this.summary=summary;
            this.ready=ready;
            this.method=null;
            this.option=null;
        }
    }

    private enum GroupState { MISSING, READY, INVALID }

    private final class BookGroup extends BookRow {
        final GroupState state;
        final boolean open;
        final String compact;
        final int indent;

        BookGroup(String key,String heading,String compact,String summary,GroupState state,int indent) {
            super(-1,key,heading,summary);
            this.state=state;
            this.compact=compact;
            this.indent=indent;
            // A manual toggle survives redraws and recipe refreshes until the status changes.
            GroupState manual=groupOverrides.get(key);
            boolean defaultOpen=state!=GroupState.READY;
            open=manual==state ? !defaultOpen : defaultOpen;
            if (manual!=null && manual!=state) groupOverrides.remove(key);
        }

        void draw(int x,int y,int w) {
            x+=indent;
            w-=indent;
            String hint=summary.isEmpty()?text:text+(text.endsWith(":")?" ":" · ")+summary;
            boolean hot=hit(toggle,hint,x,y,w,row,()->{
                if (groupOverrides.remove(toggle)==null) groupOverrides.put(toggle,state);
            });
            boolean wrong=state==GroupState.INVALID,met=state==GroupState.READY;
            int color=wrong?ERROR:met?GREEN:GOLD;
            p.fill(x,y,w,row-1,wrong?0x632820:met?0x2a4926:0x362814);
            p.arrow(x+6,y+(row-10)/2,open,hot?HOVER:color);
            int space=w-25;
            // Salt methods share one amount. Other expanded rows show their own portions.
            int info=summary.isEmpty() || open && compact!=null ? 0 : p.dataWidth(summary,false);
            String title=text;
            if (compact!=null && p.dataWidth(text,true)+info+8>space) title=compact;
            info=Math.min(info,Math.max(space/2,space-p.dataWidth(title,true)-8));
            label(title,x+20,y,space-(info>0?info+6:0),row,hot?HOVER:color,true);
            if (info>0) p.number(summary,x+w-info-5,y,info,row,color);
        }
    }

    private BookGroup alternatives(String section,CookRecipes.Line line,CookContents contents) {
        String heading=line.choiceName!=null && !line.optional()?"1 item of any:":
                line.repeatable()?"One or more items of any type from below":line.role;
        GroupState state=GroupState.MISSING;
        StringJoiner present=new StringJoiner(", ");
        if (contents!=null) {
            if (contents.groupMet.contains(line.group)) state=GroupState.READY;
            for (CookContents.Portion part:contents.groups.get(line.group)) {
                // A valid number of alternatives can still contain an invalid portion.
                if (part.invalid) state=GroupState.INVALID;
                if (part.count>0) present.add(part.line.name+" "+part.amount());
            }
        }
        String summary=present.toString();
        if (summary.isEmpty() && line.choiceName!=null) summary=line.choiceName;
        return new BookGroup(section+"/group/"+line.group,tr(heading),tr(line.role),summary,state,0);
    }

    private BookGroup saltMethods(String section,int index,CookRecipes.Line line,CookContents contents) {
        String heading="Salt";
        if (!line.alternatives()) heading+=" · "+tr(line.optional()?"Zero or one":"One item from group");
        CookContents.Portion part=contents==null?null:contents.portions.get(line);
        boolean met=part!=null && part.count>0;
        GroupState state=!met?GroupState.MISSING:part.invalid?GroupState.INVALID:GroupState.READY;
        return new BookGroup(section+"/salt/"+index,heading,null,met?part.amount():"",state,line.alternatives()?18:0);
    }

    private BookGroup preparationMethods(String section,int index,CookRecipes.Line line,CookContents contents) {
        CookRecipes.Line selected=contents==null?null:line.matchingPreparation(targets.items.get(contents.targetItem));
        String summary=selected==null?line.name:selected.name+" "+contents.portions.get(line).amount();
        return new BookGroup(section+"/target/"+index,tr("1 item of any:"),tr("One of"),summary,
                selected==null?GroupState.MISSING:GroupState.READY,0);
    }

    private String pinnedLabel(CookChoices.Option item) {
        if (item.external) {
            String name=CookRecipes.equipmentTitle(item.name);
            if (item.lit!=null && CookRules.heatSuffix(name).isEmpty()) name+=" ("+tr(item.lit?"Lit":"Not Lit")+")";
            return tr("Heater")+": "+name+(item.quality>0?String.format(Locale.ROOT," Ql %.2f",item.quality):"");
        }
        String source=item.origin.isEmpty()?tr("Inventory"):item.origin;
        String heat=CookRules.heatSuffix(source);
        if (!heat.isEmpty()) source=source.substring(0,source.length()-heat.length());
        CookTargets.Node owner=targets.nodes.get(targets.parents.get(item.id));
        if (owner!=null && CookTargets.blank(owner.alias) && owner.bin==CookRules.Bin.OTHER)
            source=CookRecipes.equipmentTitle(source);
        // The game can insert the temperature before the material. Show it once, after the dish.
        String base=targets.items.get(item.id).getBaseName();
        String plain=CookRules.vesselName(item.icon,base);
        String name=item.name;
        int at=name.indexOf(base);
        if (at>=0) {
            name=name.substring(0,at)+CookRecipes.equipmentTitle(plain)+name.substring(at+base.length());
            if (!plain.equalsIgnoreCase(base))
                heat=base.regionMatches(true,0,"glowing ",0,8)?" (glowing)":CookRules.heatSuffix(base);
        }
        return tr("Container")+": "+source+" - "+name+heat+" "+item.stats;
    }

    private void requirement(List<BookRow> rows,List<CookRecipes.Line> lines,CookRecipes.Zone zone,boolean main) {
        List<String> types=CookRecipes.requirementTypes(lines,zone);
        if(types.isEmpty())return;
        CookChoices.Option item=main?station.pinnedEquipment(zone):null;
        if (item!=null) {
            String label=pinnedLabel(item);
            rows.add(new BookRow(-1,null,label,label,true));
            return;
        }
        String last=types.remove(types.size()-1);
        String value=tr("Any")+" "+(types.isEmpty()?"":String.join(", ",types)+" "+tr("or")+" ")+last;
        String label=tr(zone==CookRecipes.Zone.COOKER?"Heaters":"Containers").toUpperCase(Locale.ROOT)+": "+value;
        rows.add(new BookRow(-1,null,label,label));
    }
    private int page(String key,Recipe recipe,List<CookRecipes.Line> lines,int x,int y,int w,int h,boolean main) {
        boolean endMeasure=main && recipe==recipes.current() && (measuring!=null || station.ingredient>=0);
        hit("name"+key,endMeasure?tr("Back"):(main?recipes.currentName():CookRecipes.title(recipe))+" · "+CookRecipes.skill(recipe),
                x+6,y+5,w-12,27,endMeasure?this::leaveAdd:null);
        boolean stacked=!main&&w<330;
        int top=y+(main?4:stacked?104:68);
        int inner=y+h-7-top;
        List<BookRow> rows=new ArrayList<>();
        String section=key+"/"+recipe.getRecipeId();
        requirement(rows,lines,CookRecipes.Zone.COOKER,main);
        requirement(rows,lines,CookRecipes.Zone.CONTAINER,main);
        if(!main)for(CookRecipes.Line line:lines)if(line.zone==CookRecipes.Zone.TOOL)
            rows.add(new BookRow(-1,null,tr("Tool")+" · "+line.name,line.name));
        List<BookRow> required=new ArrayList<>(),optional=new ArrayList<>();
        Map<Integer,BookGroup> groups=new HashMap<>();
        CookContents contents=main?composition:null;
        int requiredCount=0;
        for (int i=0;i<lines.size();i++) {
            CookRecipes.Line line=lines.get(i);
            if (line.zone!=CookRecipes.Zone.INGREDIENT) continue;
            List<BookRow> sectionRows=line.optional()?optional:required;
            BookGroup parent=null;
            if (line.alternatives()) {
                parent=groups.get(line.group);
                if (parent==null) {
                    parent=alternatives(section,line,contents);
                    groups.put(line.group,parent);
                    sectionRows.add(parent);
                    if (!line.optional()) requiredCount++;
                }
            } else if (!line.optional()) requiredCount++;
            // Update nested folds even under a closed parent. Both salt methods share one slot.
            BookGroup salt=line.saltMethods()?saltMethods(section,i,line,contents):null;
            if (parent!=null && !parent.open) continue;
            if (!line.preparations.isEmpty()) {
                BookGroup methods=preparationMethods(section,i,line,contents);
                sectionRows.add(methods);
                if (methods.open) for (CookRecipes.Line option:line.preparations)
                    sectionRows.add(new BookRow(i,null,option));
            } else if (salt==null) sectionRows.add(new BookRow(i,null));
            else {
                sectionRows.add(salt);
                if (!salt.open) continue;
                sectionRows.add(new BookRow(i,recipes.saltMill(line)));
                sectionRows.add(new BookRow(i,CookWater.SALT));
            }
        }
        if (!required.isEmpty()) {
            String toggle=section+"/Ingredients";
            rows.add(new BookRow(-1,toggle,tr("Ingredients"),Integer.toString(requiredCount)));
            if (!collapsed.contains(toggle)) rows.addAll(required);
        }
        if (!optional.isEmpty()) {
            String toggle=section+"/Optional";
            rows.add(new BookRow(-1,toggle,tr("Optional"),""));
            if (!collapsed.contains(toggle)) rows.addAll(optional);
        }
        int n=rows.size();
        String notes=recipe.getNotes();
        boolean showNote=!CookTargets.blank(notes);
        if(main && bookHeight<0)h=Math.min(h,top-y+(n+(showNote?1:0))*row+19);
        inner=y+h-(main?17:7)-top;
        p.panel(x,y,w,h,false);
        if(!main) {
            int buttonW=stacked?w-20:148,buttonX=x+w-buttonW-10;
            int textX=x+62,textW=stacked?w-74:buttonX-textX-10;
            p.recipeIcon(recipe,x+12,y+14,40);
            p.heading(CookRecipes.title(recipe),textX,y+12,Math.max(1,textW),24,GOLD,false);
            String subtitle=CookRecipes.skill(recipe);
            if (CookRecipes.usesHand(recipe)) subtitle+=" · "+tr("Chef's hand");
            p.small(subtitle,textX,y+36,Math.max(1,textW),20,CREAM,false,false);
            if(CookDanky.reference(recipe) && required.isEmpty() && optional.isEmpty())
                label(tr("Incomplete recipe"),buttonX,y+(stacked?64:18),buttonW,32,WARNING,true);
            else button("preview.select",tr("Select recipe"),CookRecipes.title(recipe),buttonX,y+(stacked?64:18),buttonW,32,
                        ()->selectRecipe(recipe.getRecipeId()));
        }
        int first=start(key,n+(showNote?1:0),x+6,top,w-12,inner,row);
        for (int i=first;i<Math.min(n+(showNote?1:0),first+inner/row);i++) {
            int ix=x+6,iy=top+(i-first)*row,iw=w-24;
            if (i==n) {
                hit("notes"+key,notes,ix,iy,iw,row,null);
                label(notes,ix+5,iy,iw-10,row,GOLD,false);
                continue;
            }
            BookRow entry=rows.get(i);
            if (entry.index<0) {
                if (entry instanceof BookGroup) {
                    ((BookGroup)entry).draw(ix,iy,iw);
                } else if (entry.toggle==null) {
                    hit(key+".text"+i,entry.summary,ix,iy,iw,row,null);
                    if(entry.ready)p.fill(ix,iy,iw,row-1,READY_ROW);
                    p.small(entry.text,ix+5,iy,iw-10,row,entry.ready?GREEN:GOLD,true,false);
                } else {
                    boolean open=!collapsed.contains(entry.toggle);
                    boolean hover=hit(entry.toggle,entry.text,ix,iy,iw,row,()->{
                        if (!collapsed.add(entry.toggle)) collapsed.remove(entry.toggle);
                    });
                    p.fill(ix,iy,iw,row-1,hover?0x53432a:0x29231b);
                    p.arrow(ix+6,iy+(row-10)/2,open,hover?HOVER:CREAM);
                    int titleW=Math.min(p.dataWidth(entry.text,true)+6,iw-23);
                    label(entry.text,ix+20,iy,titleW,row,hover?HOVER:CREAM,true);
                    if (!entry.summary.isEmpty() && iw-30-titleW>25)
                        label(entry.summary,ix+25+titleW,iy,iw-30-titleW,row,GOLD,false);
                }
                continue;
            }
            final int idx=entry.index;
            CookRecipes.Line slot=lines.get(idx);
            CookRecipes.Line line=entry.option==null?slot:entry.option;
            int iconSize=18;
            if (line.alternatives() || entry.option!=null) {ix+=iconSize;iw-=iconSize;}
            boolean applies=entry.option==null || contents!=null &&
                    slot.matchingPreparation(targets.items.get(contents.targetItem))==entry.option;
            CookContents.Portion part=applies && contents!=null?contents.portions.get(slot):null;
            boolean method=entry.method!=null;
            Recipe link=method?entry.method:line.link;
            if (method) {ix+=iconSize;iw-=iconSize;}
            String bookName=method?CookRecipes.title(link):line.name;
            if(line.pieces>1)bookName+=" ×"+line.pieces;
            if(line.ratio>0)bookName+=" · "+line.ratio+"%";
            String range=part==null?"":part.range();
            boolean milkAmount=line.milk && line.minimumGrams>0;
            if (!range.isEmpty()) bookName+=" · "+range;
            else if(line.minimumGrams>0 && !milkAmount)bookName+=" · "+gramsText(line.minimumGrams)+"+";
            boolean picked=main && applies && (station.ingredient==idx || measuring!=null && liquidIndex==idx ||
                    station.potIndex<0 && recipes.selected==idx);
            String quantity=method || part==null || part.count==0?"":part.bulk?tr("1 unit"):part.amount();
            if (milkAmount) {
                String have=part==null || part.count==0?"":tr("Have")+" "+gramsText(part.grams)+" · ";
                quantity=have+tr("Need")+" "+gramsText(line.minimumGrams);
            }
            String linkedName=method || link==null?"":line.filter!=null && line.filter.food!=null?
                    line.filter.preparationTitle():CookRecipes.title(link);
            String hint=line.tip(bookName+(linkedName.isEmpty() || line.name.equalsIgnoreCase(linkedName)?"":" → "+linkedName)+
                    (quantity.isEmpty()?"":" · "+quantity));
            if (part!=null && part.shortOfSpace) hint+="\n"+tr("Not enough space");
            // The inventory can fold a group between mouse press and release.
            String suffix=entry.option!=null?"."+link.getRecipeId():entry.method==CookWater.SALT?".water":"";
            String lineKey=key+".line"+idx+suffix;
            boolean hot=hit(lineKey,hint,ix,iy,iw,row,main?()->{
                if (link!=null) openStep(idx,link);
                else if (part!=null || line.zone==CookRecipes.Zone.INGREDIENT) openIngredient(idx);
                else recipes.chooseStep(idx);
            }:null);
            boolean valid=!method && part!=null && part.count>0 && !part.invalid;
            boolean wrong=!method && part!=null && (part.invalid || part.shortOfSpace);
            p.fill(ix,iy,iw,row-1,wrong?0x632820:valid?READY_ROW:hot?0x53432a:i%2==0?0x29231b:0x211c17);
            if (picked) p.fill(ix,iy,3,row-1,GOLD);
            int right=ix+iw-2;
            if (main && entry.option!=null) {
                int width=Math.max(66,p.dataWidth(tr("Select"),true)+16);
                right-=width;
                CookChoices.Option candidate=station.sources(line).stream()
                        .filter(o->!targets.choices.reserved.test(o.id)).findFirst().orElse(null);
                compactButton(key+".select"+idx+suffix,tr("Select"),hint,right,iy+(row-24)/2,width,
                        candidate!=null && !applies,()->{
                    refreshStation();
                    if (idx>=recipes.currentLines.size() || station.line(idx)!=slot) return;
                    for (CookChoices.Option live:station.sources(line)) {
                        if (live.id!=candidate.id || targets.choices.reserved.test(live.id)) continue;
                        targets.choices.chooseSupply(station.key(idx),targets.parents.get(live.id),live);
                        composition=null;
                        break;
                    }
                });
            } else if (main && recipes.toolOnLiquid()) {
                int width=Math.max(66,p.dataWidth(tr("Select"),true)+16);
                right-=width;
                compactButton(key+".select"+idx,tr("Select"),tr(line.milk?"Select milk":"Select liquid"),right,iy+(row-24)/2,width,
                        !station.sources(line).isEmpty(),()->openIngredient(idx));
            } else if (main && !recipes.paired()) {
                right-=48;
                boolean canAdd=!station.sources(line).isEmpty() && (station.potIndex<0 || part==null || !composition.finished &&
                        (!composition.occupied(line) || part.liquid || line.repeatable() || station.potIndex>=0 &&
                         !station.pinned(station.potIndex) && station.equipment(CookRecipes.Zone.CONTAINER).size()>1));
                if (station.inventoryId!=0 && station.vessel()==0) canAdd=false;
                CookDistribution stack=station.potIndex<0?distribution(composition.vessel):null;
                if (canAdd && (stack!=null || recipes.toolAndIngredient() && recipes.path.size()>1)) {
                    CookChoices.Option chosen=station.item(idx);
                    if (chosen!=null) {
                        long dest=addDestination(composition.vessel,chosen.id);
                        String issue=dest==0 && stack!=null?"Distribution complete":station.preparationIssue(chosen.id,dest);
                        if (!issue.isEmpty()) { canAdd=false;hint=tr(issue); }
                    }
                }
                String addKey=key+".add"+idx+suffix;
                compactButton(addKey,tr("Add"),method?line.name:hint,right,iy+(row-24)/2,46,canAdd,()->openIngredient(idx));
                if (!quantity.isEmpty() && !part.liquid) {
                    int qw=Math.max(1,Math.min(iw-(line.link==null?116:132),p.dataWidth(quantity,false)+6));
                    // Keep the species visible on narrow pages. The full amount
                    // remains in the row hint when the two labels cannot fit.
                    if(station.potIndex>=0 || right-ix-qw-(line.link==null?29:45)>=p.dataWidth(bookName,picked)) {
                        right-=qw;
                        label(quantity,right,iy,qw,row,wrong?ERROR:GREEN,false);
                    }
                }
            }
            if (link!=null) { right-=16; p.arrow(right+2,iy+(row-10)/2,false,GOLD); }
            if (milkAmount) {
                int room=right-ix-11-iconSize;
                if (p.dataWidth(bookName,picked)+p.dataWidth(quantity,false)+12>room && part!=null && part.count>0)
                    quantity=CookVolumeField.formatted(part.grams)+" / "+gramsText(line.minimumGrams);
                int width=Math.min(p.dataWidth(quantity,false)+6,room-24);
                if (width>0) {
                    right-=width+6;
                    p.number(quantity,right,iy,width,row,wrong?ERROR:valid?GREEN:GOLD);
                }
            }
            if (method) p.recipeIcon(link,ix+5,iy+(row-iconSize)/2,iconSize);
            else p.icon(line.icon,line.iconName(),ix+5,iy+(row-iconSize)/2,iconSize);
            label(bookName,ix+10+iconSize,iy,Math.max(1,right-ix-11-iconSize),row,
                    wrong?ERROR:valid?GREEN:hot?HOVER:CREAM,picked);
        }
        return h;
    }

    private void leaveAdd() {
        measuring=null;
        station.clearIngredient();
    }
    private void openIngredient(int index) {
        if (recipes.paired() || recipes.toolOnLiquid()) {
            openSupply(station.line(index),station.key(index),recipes.paired() && index==1?layout.heatX:layout.potX,layout.bottom-58,layout.zoneW);
            return;
        }
        if (station.potIndex<0) {
            directIngredient=index;measuring=null;
            if (!CookJug.liquid(recipes.current(),station.line(index))) station.focus(index);
            return;
        }
        if (CookJug.liquid(recipes.current(),station.line(index))) measure(index);
        else { measuring=null;station.focus(index); }
    }

    private void forgetRecipe() {
        targets.choices.forgetRecipe();
        station.forgetRecipe();
        receivers.clear();
        inventoryRoots.clear();
        targets.liquidSources.clear();
        targets.jugSources.clear();
        expandedProducts.clear();
        groupOverrides.clear();
        composition=null;
        supplyLine=null;
        measuring=null;
        exactReceiver=0;
        directIngredient=-1;
        dropdown=false;
        floating=Long.MIN_VALUE;
        output.arm(false,targets);
        output.select(targets.main);
    }

    private void resetSteps(long container) {
        nextItems=0;
        scroll.keySet().removeIf(k->k.startsWith("zone") || k.startsWith("book") || k.startsWith("contents"));
        supplyLine=null;
        measuring=null; station.reset();
        output.arm(false,targets);
        directIngredient=-1;
        if (container>0) {
            station.sync();
            station.preferVessel(container);
        }
    }

    private void repairButton(String key,CookChoices.Option item,int x,int y,Runnable repair) {
        String id="repair."+key+"."+item.id;
        boolean hover=hit(id,tr("Repair")+" "+item.name,x,y,24,24,repair);
        boolean down=hover && id.equals(pressed);
        p.action("repair."+key,x,y,24,24,hover,down);
        p.hammer(x+4+(down?1:0),y+4+(down?1:0));
    }

    private void repair(long id) {
        com.wurmonline.client.game.inventory.InventoryMetaItem item=targets.items.get(id);
        CookTargets.Node world=targets.nodes.get(id);
        if (item!=null?item.getDamage()>0:world!=null && world.damage>0) {
            hud.sendAction(com.wurmonline.shared.constants.PlayerAction.REPAIR,id);
            nextItems=0;
        }
    }

    private void measure(int index) {
        Recipe r=recipes.current();
        if (r==null || index<0 || index>=recipes.currentLines.size()) return;
        CookRecipes.Line line=recipes.currentLines.get(index);
        if (!CookJug.liquid(r,line) || recipes.currentLines.stream().noneMatch(l->l.zone==CookRecipes.Zone.CONTAINER)) return;
        String slot=CookJug.slot(r,index,line);
        if (!slot.equals(measuring)) { exactReceiver=0;dosing=null; }
        measuring=slot;
        station.clearIngredient();
        liquidIndex=index;
    }

    private CookJug measurement() {
        if (take!=null) {
            if (!take.liquid) return null;
            take.refresh(targets,now());
            return new CookJug(recipes,targets,take,dosing()?dosing.start.dest:take.receiving);
        }
        if (measuring==null || recipes.current()==null || liquidIndex>=recipes.currentLines.size()) return null;
        CookRecipes.Line line=recipes.currentLines.get(liquidIndex);
        if (!measuring.equals(CookJug.slot(recipes.current(),liquidIndex,line))) return null;
        int amount=station.group!=null && exact && exactReceiver==0?p.body.volume.sync():0;
        return new CookJug(recipes,targets,liquidIndex,station,exact?exactReceiver:-1,amount,
                dosing() && dosing.start.group!=null?dosing.vessel:0);
    }

    private List<CookChoices.Option> options(CookRecipes.Line line) {
        if (take!=null) return line==take.product?take.sources(targets):targets.choices.list(targets,line);
        if (recipes.paired() || recipes.toolOnLiquid() && line.zone==CookRecipes.Zone.INGREDIENT) return station.sources(line);
        if (line.zone==CookRecipes.Zone.INGREDIENT && CookJug.liquid(recipes.current(),line)) {
            int v=CookJug.vessel(recipes,targets,station.potIndex);
            long dest=station.inventoryId!=0?station.vessel():v<0?0:CookJug.selected(recipes.current(),v,recipes.currentLines.get(v),targets);
            return CookJug.sources(targets,line,dest,exact?exactReceiver:-1,station.group);
        }
        if (line.zone==CookRecipes.Zone.INGREDIENT) return station.sources(line);
        return targets.choices.list(targets,line);
    }

    String liquidHover(CookLiquidDrag drag) {
        Hit hit=at(mouseX,mouseY);
        if (drag==liquidDrag && hit!=null && (hit.liquidPot!=0 || liquidArea(drag.start,hit.key)!=null))
            return liquidPreview(drag,measurement(),liquidTarget(drag.start,hit));
        return gramsText(drag.grams);
    }

    // sendMoveSomeItems cannot specify a weight. Limit a large barrel to
    // one measured portion when distributing it among the selected vessels.
    private boolean needsJug(CookLiquidDrag drag,CookJug m,long to,int amount) {
        return m.group!=null && drag.id==m.source && to!=m.jug && to!=m.sourceTarget && amount<drag.grams &&
                (CookExact.capacity(targets.nodes.get(to))==0 || amount<CookExact.free(targets,to));
    }

    private int liquidAmount(CookLiquidDrag drag,CookJug m,long to) {
        if (to<=0 || !manualLiquid() || m==null) return 0;
        if (to!=m.jug && to!=m.dest && to!=m.sourceTarget &&
                station.equipment(CookRecipes.Zone.CONTAINER).stream().noneMatch(o->o.id==to)) return 0;
        int amount=drag.amount(targets,m,to);
        if (amount<=0 || m.group==null || to==m.jug || to==m.sourceTarget) return amount;
        int remaining=station.remaining(to);
        if (remaining<=0 || !m.line.matches(targets.items.get(drag.id))) return 0;
        if (drag.id==m.contents) return drag.grams<=remaining?amount:0;
        amount=Math.min(amount,remaining);
        if (m.dose>0) amount=Math.min(amount,m.dose);
        if (needsJug(drag,m,to,amount) && !exactProblem(m,to,amount).isEmpty()) return 0;
        return amount;
    }

    private String liquidPreview(CookLiquidDrag drag,CookJug m,long to) {
        CookTargets.Node node=targets.nodes.get(to);
        if (m!=null && m.group!=null && to==0 && m.dest==0) return "0 g · "+tr("Distribution complete");
        if (node==null || !manualLiquid()) return "0 g · "+tr("Unavailable");
        int amount=liquidAmount(drag,m,to);
        if (amount==0 && m!=null && m.group!=null && m.group.contains(targets,to)) {
            if (!CookWater.compatible(targets.items.get(drag.id),targets.inventory(to)))
                return "0 g · "+tr("Incompatible contents");
            if (station.remaining(to)==0) return "0 g · "+tr("Already added");
            if (drag.id==m.contents && drag.grams>station.remaining(to))
                return "0 g · "+tr("Not enough space");
            String reason=exactProblem(m,to,Math.min(drag.grams,station.remaining(to)));
            if (!reason.isEmpty()) return "0 g · "+tr(reason);
        }
        boolean upperBound=amount>0 && to!=drag.start.jug && CookExact.capacity(node)==0;
        return (upperBound?tr("Up to")+" ":"")+gramsText(amount)+" → "+node.name;
    }

    private void jugAction(CookJug shown,int operation) {
        if (shown==null || chooser || dropdown || supplyLine!=null || dosing() || pour!=null || exact && operation!=GROUND) return;
        refreshStation();
        CookJug live=measurement();
        if (!shown.same(live) || live.jug<=0) return;
        if (operation==FILL && live.canFill) {
            transfer.move(live.jug,live.source);
            live.rememberFill(targets,live.sourceOwner,live.sourceName);
            targets.liquidSources.put(live.sourceKey,live.sourceOwner);
        } else if (operation==POUR && live.canPour) moveLiquid(live.dest,live.contents);
        else if (operation==RETURN && live.returnTo>0) transfer.move(live.returnTo,live.contents);
        else if (operation==GROUND && live.canDiscard) {
            // WU's "Pour / On ground" targets only the contained liquid, never the jug.
            hud.sendAction(com.wurmonline.shared.constants.PlayerAction.DROP,live.contents);
        } else if (operation>=0 && operation<CookJug.GRAMS.length && live.empty) {
            live.dial.request(operation,now());
            CookJug.setVolume(hud,live.jug,operation);
        } else return;
        nextItems=0;
    }

    private void liquidInventory(CookJug m,boolean tools,int x,int y,int w,int h) {
        p.panel(x,y,w,h,false);
        int middle=y+h/2;
        com.wurmonline.client.game.inventory.InventoryMetaItem liquid=targets.items.get(tools?m.contents:m.source);
        String blank=tr(tools && m.empty?"Drop liquid here":"Unavailable");
        int grams=liquid==null?0:CookJug.grams(liquid);
        String tip=liquid==null?blank:liquid.getBaseName()+" · "+grams+" g";
        String key=tools?JUG_ROW:SOURCE_ROW;
        boolean hover=hit(key,tip,x,y,w,h,null);
        if (liquid!=null) itemTarget(liquid.getId());
        int left=x+6,side=Math.min(62,w/6),weightW=Math.min(76,w/5),weightX=x+w-5-weightW;
        int damageX=weightX-side,qlX=damageX-side;
        p.fill(x+3,y+3,w-6,middle-y-3,0x211810);
        int lineH=h-h/2-3;
        String preview=hover && liquidDrag!=null && hud.getDraggedItem()==liquidDrag?
                liquidPreview(liquidDrag,m,tools?m.jug:m.sourceTarget):"";
        if (!preview.isEmpty()) {
            p.label(preview,left,y+3,w-12,middle-y-3,GOLD,true,true,false);
            p.fill(x+3,middle,w-6,lineH,0x53432a);
        } else {
            p.label(tr("Name"),left,y+3,qlX-left,middle-y-3,GOLD,true,false,true);
            p.captionRight("QL",qlX,y+3,side-6,middle-y-3,GOLD);
            p.captionRight("DMG",damageX,y+3,side-6,middle-y-3,GOLD);
            p.captionRight(tr("Weight"),weightX,y+3,weightW-6,middle-y-3,GOLD);
        }
        if (liquid==null) {
            label(blank,left,middle,w-12,lineH,CREAM,false);
            return;
        }
        p.icon(liquid.getType(),liquid.getBaseName(),left,middle+(lineH-18)/2,18);
        label(liquid.getBaseName(),left+24,middle,qlX-left-25,lineH,CREAM,false);
        p.number(String.format(Locale.ROOT,"%.2f",liquid.getQuality()),qlX,middle,side-6,lineH,CREAM);
        p.number(String.format(Locale.ROOT,"%.2f",liquid.getDamage()),damageX,middle,side-6,lineH,CREAM);
        String weight=String.format(Locale.ROOT,grams%10==0?"%.2f":"%.3f",liquid.getWeight());
        p.number(weight,weightX,middle,weightW-6,lineH,CREAM);
    }

    private void jugButton(String key,String title,String tip,int x,int y,int w,boolean enabled,Runnable onClick) {
        int height=32;
        boolean hot=hit(key,tip,x,y,w,height,enabled?onClick:null) && enabled;
        p.action(key,x,y,w,height,hot,hot && key.equals(pressed));
        int color=!enabled?0x948778:hot?HOVER:("jug.ground".equals(key)||"jug.return".equals(key))?CREAM:GREEN;
        int split=title.indexOf(' ');
        if (split>0 && p.captionWidth(title)>w-9) {
            p.label(title.substring(0,split),x+4,y,w-8,16,color,true,true,true);
            p.label(title.substring(split+1),x+4,y+15,w-8,16,color,true,true,true);
        } else p.label(title,x+4,y,w-8,height,color,true,true,true);
    }

    private void jugActions(CookJug m,int x,int y,int w) {
        if (dosing()) {
            label(tr("Moving…")+" "+gramsText(dosing.total),x+4,y,w/2-8,32,GOLD,true);
            jugButton("jug.stop",tr("Stop"),tr("Stop"),x+w/2,y,w-w/2,true,this::stopCurrent);
            return;
        }
        String[] titles={tr("Fill")+" "+m.sourceName,tr("To")+" "+(m.dest>0?m.destName:tr("Container")),
                tr("Return"),tr("On ground")};
        String[] keys={"jug.fill","jug.pour","jug.return","jug.ground"};
        int[] commands={FILL,POUR,RETURN,GROUND};
        boolean[] enabled={m.canFill,m.canPour,m.returnTo>0,m.canDiscard};
        int[] widths=new int[4];
        int total=0,usable=w-9;
        for (int i=0;i<4;i++) {
            titles[i]=titles[i].toUpperCase(Locale.ROOT);
            widths[i]=p.captionWidth(titles[i])+12;
            total+=widths[i];
        }
        // Wrap longer captions before shrinking the short, single-word Return button.
        if (total>usable) for (int i=0;i<4;i++) {
            int split=titles[i].indexOf(' ');
            if (split<0) continue;
            total-=widths[i];
            widths[i]=Math.max(p.captionWidth(titles[i].substring(0,split)),
                    p.captionWidth(titles[i].substring(split+1)))+12;
            total+=widths[i];
        }
        for (int i=0;i<4;i++) {
            final int command=commands[i];
            int width=usable>=total?widths[i]+(usable-total)/(4-i):widths[i]*usable/total;
            String tip=titles[i];
            if (command==RETURN) tip=m.returnTo>0?tip+" → "+targets.nodes.get(m.returnTo).name:tr("Original source unavailable");
            if (m.group!=null && (command==FILL || command==POUR)) {
                if (m.dest==0) tip=tr("Distribution complete");
                else if (m.remaining<m.dose) tip=tr("To")+" "+gramsText(m.remaining);
            }
            jugButton(keys[i],titles[i],tip,x,y,width,enabled[i] && pour==null,()->jugAction(m,command));
            x+=width+3;
            usable-=width;
            total-=widths[i];
        }
    }

    private CookJugButtons jugButtons;

    private void jugControl(String key,String text,String hint,int x,int y,int w,int pixels,boolean lit,Runnable click) {
        boolean hot=hit(key,hint,x,y,w,32,click) && click!=null;
        boolean down=hot && key.equals(pressed);
        p.action(key,x,y,w,32,hot,down);
        if (lit) p.fill(x+5,y+28,w-10,2,GREEN);
        int color=hot?HOVER:lit?GREEN:click==null?0x948778:CREAM;
        p.styledLabel(text,x+4,y+(down?1:0),w-8,32,color,hot||lit,CookTypography.CENTER,true,pixels);
    }

    private void jugModes(int x,int y,int w) {
        if (jugButtons==null || jugButtons.width!=w || !jugButtons.locale.equals(locale))
            jugButtons=new CookJugButtons(w,strings,locale);
        int half=(w-4)/2;
        jugControl("jug.vanilla","Vanilla",tr("Select volume"),x,y,half,jugButtons.modes,!exact,
                !exact || dosing()?null:()->{exact=false;dosing=null;exactReceiver=0;});
        jugControl("jug.exact","Exact",tr("Specify required volume"),x+half+4,y,w-half-4,jugButtons.modes,exact,
                exact?null:()->exact=true);
    }

    private long exactTarget(CookJug m) { return exactReceiver==0?m.dest:exactReceiver; }
    private static String gramsText(int value) { return CookVolumeField.formatted(value)+" g"; }

    private String receiverLabel(long id) {
        CookTargets.Node node=targets.nodes.get(id);
        if (id<=0 || node==null) return tr("Choose a reachable container");
        return node.label()+" · "+tr("Free")+" "+gramsText(CookExact.free(targets,id));
    }

    private void chooseExactReceiver(CookJug shown,int x,int y,int w) {
        if (dosing()) return;
        List<Long> ids=new ArrayList<>();
        ids.add(shown.dest);
        for (CookTargets.Node n:targets.nodes.values()) {
            if (n.id>0 && n.id!=shown.dest && n.id!=shown.sourceOwner && n.id!=shown.jug &&
                    (shown.group==null || !shown.group.contains(targets,n.id)) &&
                    CookExact.capacity(n)>0 && !CookScan.unloaded(targets,n.id)) ids.add(n.id);
        }
        int index=ids.indexOf(exactTarget(shown));
        if (index<0) {index=ids.size();ids.add(exactTarget(shown));}
        String[] labels=new String[ids.size()];
        for (int i=0;i<ids.size();i++) labels[i]=receiverLabel(ids.get(i));
        String context=measuring;
        CookChoices.openItems(hud,"jug.destination",labels,index,x,y,w,32,p,i->{
            if (!exact || dosing() || !Objects.equals(context,measuring)) return;
            refreshStation();
            CookJug live=measurement();
            long id=ids.get(i);
            if (live==null || i==0 && live.dest!=id || i!=0 && CookExact.capacity(targets.nodes.get(id))==0) return;
            exactReceiver=i==0?0:id;
            dosing=null;
        },null,ids::get);
    }

    private String exactProblem(CookJug m,long dest,int amount) {
        if (output.busy() || station.pending() || taking() || pour!=null) return "Waiting for inventory";
        if (m.group!=null && dest==m.dest && (dest==0 || amount>m.remaining))
            return dest==0?"Distribution complete":"Not enough space";
        return CookExact.problem(targets,m,dest,amount);
    }
    private void startExact(CookJug shown,long dest,int amount) {
        if (!exact || dosing() || chooser || dropdown || supplyLine!=null || amount!=p.body.volume.sync()) return;
        refreshStation();
        CookJug m=measurement();
        if (!shown.same(m) || exactTarget(m)!=dest || !exactProblem(m,dest,amount).isEmpty()) return;
        runExact(m,dest,amount);
    }
    private void runExact(CookJug m,long dest,int amount) {
        dosing=new CookExact(hud,targets,m,dest,amount);
        if (dosing.connection==null || !dosing.connection.isLoggedIn()) {
            dosing.result="No server confirmation";return;
        }
        if (m.group!=null) showPour(dest,false);
        dosing.adjust(hud,m,now());
    }

    private void exactControls(CookJug m,int x,int y,int w) {
        long dest=exactTarget(m);
        int amount=p.body.volume.sync();
        boolean busy=dosing();
        if (!busy && dosing!=null && (dosing.total!=amount || dosing.dest!=dest || dosing.start.jug!=m.jug)) dosing=null;
        String receiver=receiverLabel(dest);
        boolean over=hit("jug.destination",receiver,x,y,w,32,busy?null:
                take!=null?this::openDestinations:()->chooseExactReceiver(m,x,y,w)) && !busy;
        p.panel(x,y,w,32,false);
        p.arrow(x+w-20,y+11,true,over?HOVER:GOLD);
        String name=targets.nodes.containsKey(dest)?targets.nodes.get(dest).name:tr("Choose a reachable container");
        String free=dest>0 && targets.nodes.containsKey(dest)?tr("Free")+" "+gramsText(CookExact.free(targets,dest)):"";
        int fw=free.isEmpty()?0:Math.min(w*3/5,p.dataWidth(free,false)+6);
        label(tr("To")+" "+name,x+8,y,w-34-fw,32,over?HOVER:CREAM,true);
        if (fw>0) p.small(free,x+w-fw-26,y,fw,32,GOLD,false,true);
        String prompt=tr("Specify required volume")+"   1 g … "+gramsText(CookExact.MAX);
        hit("jug.prompt",prompt,x,y+34,w,26,null);
        p.styledLabel(prompt,x+2,y+34,w-4,26,GOLD,true,CookTypography.CENTER,false,
                Math.min(p.size(),p.dataWidth(prompt,true)>w-4?14:16));
        p.body.volume.show(x,y+61,!busy);
        String issue=busy?"":exactProblem(m,dest,amount);
        boolean ready=!busy && issue.isEmpty();
        String status;
        int color=CREAM;
        if (dosing!=null) {
            status=busy?CookVolumeField.formatted(dosing.delivered)+" / "+gramsText(dosing.total):
                    tr(dosing.result)+" · "+gramsText(dosing.delivered);
            color=busy?GOLD:"Transferred".equals(dosing.result)?GREEN:WARNING;
        } else if (ready) {
            status=tr("Pours")+" · "+CookExact.pours(amount);
            color=GREEN;
        } else if (m.canDiscard) {
            status=m.liquidName+" · "+gramsText(m.inJug);
        } else if ("Specify required volume".equals(issue)) {
            if (p.body.volume.field.value().isEmpty()) status=m.sourceName+" · "+gramsText(m.inSource);
            else { status="1 g … "+gramsText(CookExact.MAX);color=WARNING; }
        } else { status=tr(issue);color=WARNING; }
        hit("jug.status",status,x+112,y+61,w-112,32,null);
        p.label(status,x+116,y+61,w-120,32,color,true,true,false);
        CookJugButtons b=jugButtons;
        String tip=ready?b.pour+" · "+gramsText(amount)+" → "+receiver:tr(issue);
        jugControl(busy?"jug.stop":"jug.go",busy?b.stop:b.pour,busy?b.stop:tip,x,y+97,b.left,b.actions,ready,
                busy?this::stopCurrent:ready?()->startExact(m,dest,amount):null);
        boolean discard=!busy && m.canDiscard;
        jugControl("jug.empty",b.empty,tr("Pour on ground")+" · "+m.liquidName+" "+gramsText(m.inJug),
                x+b.left+4,y+97,b.right,b.actions,discard,discard?()->{dosing=null;jugAction(m,GROUND);}:null);
    }

    private void measurePanel(CookJug m,boolean tools,int x,int bottom,int w,int available) {
        int inventory=tools && exact?0:2*row+12;
        int step=Math.max(20,Math.min(30,(available-inventory-142)/2));
        int height=tools?(exact?237:142+2*step):70;
        if (height+inventory>available || w<210) {
            if (tools && w>=210 && available>=70) jugModes(x+6,bottom-row-42,w-12);
            p.panel(x,bottom-row-6,w,row+6,false);
            label(tr("Enlarge window"),x+5,bottom-row-4,w-10,row,GOLD,true);
            return;
        }
        int y=bottom-height;
        if(tools) {
            int artSize=Math.max(0,Math.min(105,available-height-inventory-5));
            if(artSize>=24) {
                String kind=m.empty?"":m.liquidName.toLowerCase(Locale.ROOT);
                int cell=m.empty?0:kind.contains("water")?1:kind.contains("vinegar")?3:2;
                int ax=x+(w-artSize)/2,ay=y-inventory-artSize;
                p.cell("jug-art",ax,ay,artSize,cell,2);
                hit("jug.art",tr("Drop liquid here"),ax,ay,artSize,artSize,null);
            }
        }
        if (inventory>0) liquidInventory(m,tools,x,y-inventory,w,inventory-5);
        p.panel(x,y,w,height,false);
        x+=6; y+=6; w-=12;
        if (take!=null && !tools) takeCard(true,x,y,w);
        else choiceCard(tools?CookJug.JUG:m.ingredient,tools?CookJug.TOOL:m.line,x,y,w,58);
        y+=60;
        if (tools) {
            jugModes(x,y,w);
            y+=36;
            if (exact) { exactControls(m,x,y,w);return; }
            for (int i=0;i<CookJug.GRAMS.length;i++) {
                final int setting=i;
                int left=x+i%7*w/7,top=y+i/7*step,width=x+(i==12?7:i%7+1)*w/7-left-2;
                boolean hot=hit("dose."+i,tr(m.empty?"Select volume":"Empty jug first"),left,top,width,step-2,
                        m.empty?()->jugAction(m,setting):null);
                boolean chosen=m.setting==i;
                p.fill(left,top,width,step-2,chosen?0x285c35:hot&&m.empty?0x53432a:0x29231b);
                p.label(CookJug.volume(i),left+1,top,width-2,step-2,chosen?GREEN:m.empty?CREAM:0x998876,chosen,true,false);
            }
            y+=step*2;
            jugActions(m,x,y,w);
        }
    }

    private void openSupply(CookRecipes.Line line,String slot,int x,int y,int w) {
        supplyLine=line;
        supplySlot=slot;
        sourceX=x;sourceY=y;sourceWidth=w;
        p.body.clearFilter("sources");
        sourceRows=0;
        foldedSources.clear();
        scroll.remove("sources");
    }

    private CookChoices.Option selectedSupply(String slot,CookRecipes.Line line,List<CookChoices.Option> rows) {
        if (take!=null && line==take.product) {
            take.refresh(targets,now());
            return take.selected;
        }
        if (exact && slot.equals(measuring)) return CookJug.pick(targets,targets.choices.jugSlot(slot),station.line(liquidIndex),rows);
        if (recipes.chooseLiquid(line)) return targets.choices.liquid(slot,rows,targets);
        return recipes.paired()?targets.choices.picked(slot,rows,targets):targets.choices.ingredient(slot,rows,targets);
    }

    private CookContents.Portion addedSolid(CookRecipes.Line line) {
        if (station.potIndex<0 || station.group!=null || composition==null || line.repeatable()) return null;
        CookContents.Portion part=composition.portions.get(line);
        return part!=null && !part.liquid && !part.invalid && part.count>=line.pieces?part:null;
    }

    private void choiceCard(int index,CookRecipes.Line line,int x,int y,int w,int h) {
        CookChoices choices=targets.choices;
        String slot=CookJug.slot(recipes.current(),index,line);
        boolean equipment=line.zone==CookRecipes.Zone.CONTAINER || line.zone==CookRecipes.Zone.COOKER;
        boolean browsing=line.zone==CookRecipes.Zone.CONTAINER && station.inventoryId!=0;
        CookTargets.Node viewed=browsing?targets.nodes.get(station.inventoryId):null;
        List<CookChoices.Option> options=equipment?station.equipment(line.zone):options(line);
        boolean ingredient=line.zone==CookRecipes.Zone.INGREDIENT;
        CookChoices.Option item=browsing?null:ingredient?selectedSupply(slot,line,options):choices.current(slot,equipment?choices.list(targets,line):options);
        // Use the live selection for this card. Exact transfers can also offer unrelated liquids.
        if (line.milk && item!=null && "milk".equals(CookArt.key(targets.items.get(item.id).getBaseName()))) {
            int top=Math.max(layout.y+layout.h/2,cookQueueY+bar.height);
            int room=ingredientBottom-top,side=Math.min(layout.sx(235),room-12);
            if (side>0) p.art("food-milk",x+(w-side)/2,top+(room-side)/2,side,side);
        }
        boolean autoPick=ingredient && item!=null && choices.hasAutoPick(exact && slot.equals(measuring)?choices.jugSlot(slot):slot);
        String main=tr("Inventory");
        boolean filletTool=line.zone==CookRecipes.Zone.TOOL && CookPreparations.local(recipes.current());
        boolean water=ingredient && CookWater.water(CookWater.identity(line.name));
        String name=(equipment || filletTool || water) && item!=null?item.name:line.name;
        if (browsing) name=viewed==null?tr("Unavailable"):viewed==targets.main?main:viewed.name;
        if (equipment && item!=null && (!item.external || !targets.nodes.get(item.id).closed)) {
            String counted=name+" "+station.capacity(item.id)+"/100";
            if (p.dataWidth(counted,true)<=w-215) name=counted;
        }
        String key="select."+index;
        boolean remember=!ingredient && !browsing;
        long pin=remember?choices.pins.get(slot):0;
        boolean locked=pin>0;
        int half=h/2;
        String prompt=line.milk?"Select milk":recipes.toolOnLiquid()?"Select liquid":"Select a source";
        boolean added=ingredient && item==null && addedSolid(line)!=null;
        String info=item!=null?item.details(strings,locale):added?tr("Already added"):
                tr(locked || options.isEmpty()?"Unavailable":prompt);
        if (browsing) {
            InventoryMetaItem pot=targets.items.get(station.vessel());
            info=pot!=null?String.format(Locale.ROOT,"QL %.2f · %s",pot.getQuality(),pot.getDisplayName()):
                    viewed==null || station.group!=null?tr("Unavailable"):tr("Current Container");
        }
        String autoLabel="(AUTO-PICK)";
        int autoWidth=autoPick?p.dataWidth(autoLabel,true):0;
        String missing=line.zone==CookRecipes.Zone.COOKER?"No heater in reach":
                line.zone==CookRecipes.Zone.CONTAINER?"No matching vessel in your inventory or nearby":"No required item in your inventory";
        String tip=line.tip(options.isEmpty() && !added?tr(missing):
                (autoPick?autoLabel+" ":"")+(item==null?name:item.name)+" · "+info);
        Runnable open=()->{
            if (locked) return;
            if (ingredient) {
                if (!recipes.paired() && !recipes.toolOnLiquid()) openIngredient(index);
                openSupply(line,slot,x,y,w);
                return;
            }
            if (line.zone==CookRecipes.Zone.CONTAINER) {
                CookChoices.openVessels(hud,key,targets,options,station.inventoryId,item,main,x,y,w,h,p,row->{
                    refreshStation();
                    if (recipes.current()==null || index>=recipes.currentLines.size() || !slot.equals(station.key(index))) return;
                    if (row.item==null) station.browse(row.owner.id);
                    else if (Objects.equals(targets.parents.get(row.item.id),row.owner.id))
                        station.equip(line.zone,row.item.id);
                });
                return;
            }
            CookChoices.open(hud,key,options,item,main,x,y,w,h,p,picked->{
                targets.refresh(hud,highRes);
                station.sync();
                if (recipes.current()==null || index>=recipes.currentLines.size() ||
                        !slot.equals(CookJug.slot(recipes.current(),index,index<0?CookJug.TOOL:station.line(index)))) return;
                if (equipment) { station.equip(line.zone,picked); return; }
                if (choices.pins.get(slot)>0) return;
                for (CookChoices.Option candidate:choices.list(targets,line))
                    if (candidate.id==picked) { choices.choose(slot,picked); break; }
            });
        };
        boolean enabled=!options.isEmpty() && !locked;
        boolean hot=hit(key,tip,x,y,w,h,enabled?open:null);
        if (item!=null) itemTarget(item.id);
        else if (viewed!=null) itemTarget(viewed.id);
        p.panel(x,y,w,h,true);
        if (line.zone==CookRecipes.Zone.CONTAINER && item!=null && item.id==highlightedPot)
            p.fill(x+5,y+5,w-10,h-10,POUR_ROW);
        if (measuring!=null && line.zone==CookRecipes.Zone.CONTAINER && index==CookJug.vessel(recipes,targets,station.potIndex))
            p.fill(x+1,y+1,3,h-2,GOLD);
        boolean compact=h<54 || w<190+autoWidth;
        int left=x+7,right=x+w-6;
        if (!compact && w>=290) {
            int side=Math.min(40,h-10);
            if (viewed!=null) p.icon(viewed.icon,viewed.base,x+6,y+(h-side)/2,side);
            else p.icon(ingredient && item!=null?item.icon:line.icon,ingredient && item!=null?targets.items.get(item.id).getBaseName():line.iconName(),x+6,y+(h-side)/2,side);
            left=x+side+13;
        }
        int end=right;
        if (!compact) {
            int bx=right-120, by=y+(h-24)/2;
            if (!enabled) {
                p.action(key+".button",bx,by,120,24,false,false);
                p.label(tr("Press to select"),bx+5,by,110,24,0x938776,false,true,true);
            } else button(key+".button",tr("Press to select"),tip,bx,by,120,24,open);
            end=bx-4;
        }
        if (remember && (item!=null || locked)) {
            int by=y+(h-24)/2;
            String type=line.zone==CookRecipes.Zone.TOOL?"tool":line.zone==CookRecipes.Zone.COOKER?"heater":"container";
            long id=item==null?pin:item.id;
            boolean over=hit("remember."+index+"."+id,tr(CookText.pinHint(type)),end-24,by,24,24,
                    ()->choices.remember(slot,id));
            p.pin(end-24,by,locked,over);
            end-=28;
        }
        int titleX=left,titleH=compact?h-2:half;
        String title=ingredient && item!=null?item.name:name;
        if (autoPick && line.cut!=null && autoWidth+5+p.dataWidth(title,true)>end-titleX) {
            autoLabel="(AUTO)";
            autoWidth=p.dataWidth(autoLabel,true);
        }
        if (autoPick && end-titleX>=autoWidth+25) {
            label(autoLabel,titleX,y+1,autoWidth,titleH,GREEN,true);
            titleX+=autoWidth+5;
        }
        if (line.cut instanceof CookMeat && item!=null && p.dataWidth(title,true)>end-titleX)
            title=CookMeat.shortName(targets.items.get(item.id),title);
        label(title,titleX,y+1,end-titleX,titleH,hot && enabled?HOVER:CREAM,true);
        if (compact) return;
        boolean worn=remember && item!=null && item.damage>0;
        int infoW=end-left-(worn?30:0);
        p.small(info,left,y+half-1,Math.max(1,infoW),half,added || browsing && station.vessel()>0?GREEN:options.isEmpty()?0xb7aa94:0xead4ae,false,false);
        if (worn) {
            int hx=left+Math.min(infoW,p.dataWidth(info,false))+6;
            repairButton(key,item,hx,y+half+(half-24)/2-1,()->{
                targets.refresh(hud,highRes);
                CookChoices.Option live=choices.current(slot,choices.list(targets,line));
                if (live!=null && live.id==item.id) repair(live.id);
            });
        }
    }

    private void refreshStation() {
        targets.refresh(hud,highRes);
        station.sync();
        nextItems=0;
    }

    private CookDistribution addStack(long owner) {
        return station.potIndex<0?distribution(owner):null;
    }

    private long addDestination(long owner,long source) {
        CookDistribution stack=addStack(owner);
        if (stack==null) return owner;
        List<Long> free=stack.forAdd(targets,targets.items.get(source));
        return free.isEmpty()?0:free.get(0);
    }

    private void addItem(String slot,long source,long receiver,boolean fromCard) {
        refreshStation();
        int i=station.ingredient;
        if (output.busy() || i<0 || !station.key(i).equals(slot) || station.receiving()!=receiver) return;
        long destination=addDestination(receiver,source);
        if (!station.blocker(source,destination).isEmpty()) return;
        CookRecipes.Line line=station.line(i);
        if (CookJug.liquid(recipes.current(),line)) return;
        for (CookChoices.Option option:station.sources(line)) if (option.id==source) {
            // Adding the card's suggestion must not pin it to its old parent.
            // Only a direct inventory drag supplies a new choice for a pot.
            if (fromCard && station.potIndex>=0) {
                CookChoices.Option current=station.item(i);
                if (current==null || current.id!=source) return;
            } else if (!targets.choices.hasAutoPick(slot) || targets.choices.preferredItem(slot)!=source)
                targets.choices.chooseSupply(slot,targets.parents.get(source),option);
            bulk.move(transfer,destination,source);
            CookDistribution stack=addStack(receiver);
            if (stack!=null) stack.added(destination,targets.items.get(source),now());
            station.moved(source);
            // Remain in Add. Re-evaluate the selection only on the next inventory snapshot.
            return;
        }
    }

    private void takeOut(long pot,long id) {
        refreshStation();
        InventoryMetaItem item=targets.items.get(id);
        if (station.pending() || station.vessel()!=pot || item==null || !Objects.equals(targets.parents.get(id),pot)) return;
        if (CookRules.liquid(item.getType(),item.getBaseName())) return;
        transfer.move(targets.main.id,id);
        station.moved(id);
    }

    private boolean containerTable(String table,long root) {
        if (take!=null) return table.equals("take.inventory") && root==take.destination;
        if (table.equals("receiver.inventory")) return station.potIndex<0 && root==receiverId();
        if (table.equals(VESSELS)) return root==station.inventoryId;
        return table.equals(POT_ROW) && station.inventoryId==0 && root==station.vessel();
    }

    // Include the portion in the press/release key. The table can redraw between
    // mouse events, and the same item ID can gain liquid or move to another pot.
    private String groundKey(InventoryMetaItem item) {
        return "ground."+item.getId()+"."+targets.parents.get(item.getId())+"."+CookJug.grams(item)+"."+CookChoices.productKey(item);
    }

    private boolean liquidRow(long id) {
        return id>0 && !targets.nodes.containsKey(id) && CookStation.liquidInContainer(targets,id)
                && !targets.items.get(id).isUnfinished() && CookJug.grams(targets.items.get(id))>0;
    }

    private boolean canEmptyRow(long id) {
        return manualLiquid() && !output.busy() && !station.pending() && !CookScan.unloaded(targets,targets.parents.get(id));
    }

    private void pourOnGround(String table,long root,long id,String shown) {
        refreshStation();
        InventoryMetaItem item=targets.items.get(id);
        if (!containerTable(table,root) || !targets.inside(id,root) || !liquidRow(id)
                || !canEmptyRow(id) || !shown.equals(groundKey(item))) return;
        hud.sendAction(PlayerAction.DROP,id);
        station.moved(id);
    }

    private void heat(long pot,long heater,boolean returning) {
        refreshStation();
        if (pot<=0 || heater<=0 || pot!=station.vessel() || heater!=station.heater() || station.pending()) return;
        CookTargets.Node oven=targets.nodes.get(heater);
        if (oven==null || returning!=targets.inside(pot,heater)) return;
        if (returning) {
            transfer.move(station.home(pot),pot);
        } else {
            CookContents live=new CookContents(recipes,targets,pot);
            if (!live.problems.isEmpty() || live.finished || Boolean.FALSE.equals(oven.lit) ||
                    station.capacity(heater)>=100) return;
            if (oven.closed) { hud.sendAction(PlayerAction.OPEN,heater); return; }
            station.recordHome(pot);
            targets.choices.choose(station.key(station.potIndex),pot);
            transfer.move(heater,pot);
        }
        station.moved(pot);
    }

    private String progress(CookPair pair) {
        if (output.stopping()) return tr("Queued")+" · "+pair.name;
        return tr(pair.progress())+pair.ingredient()+" · "+pair.name;
    }

    private CookPair.Space space(CookContents live,long tool) {
        if (!recipes.paired() && !recipes.singleTarget() && !targets.bulk(live.targetItem)) return null;
        return new CookPair.Space(targets,recipes.current(),live.vessel,distribution(live.vessel),
                recipes.paired(),recipes.toolOnLiquid(),tool,live.targetItem);
    }

    private String spaceHint(CookPair.Space space) {
        List<String> issues=new ArrayList<>();
        if (space.free<space.needed)
            issues.add(tr("Main inventory")+" · "+tr("Free slots")+" "+space.free+" · "+tr("Slots needed")+" "+space.needed);
        if (space.outputFree<space.results)
            issues.add(tr("Output")+" · "+space.node.name+" · "+tr("Free slots")+" "+space.outputFree+
                    " · "+tr("Slots needed")+" "+space.results);
        return issues.isEmpty()?tr(space.issue):String.join("\n",issues);
    }

    private void receiverFooter(int x,int y,int w,CookPair.Space space,boolean full) {
        Recipe recipe=recipes.current();
        if(CookDanky.reference(recipe)) {
            label(tr("Finish in game to learn"),x+4,y,w-8,32,GOLD,true);
            return;
        }
        long owner=composition.vessel,target=composition.targetItem,tool=activeTool(composition);
        boolean local=CookPreparations.local(recipe);
        CookPair current=output.current();
        if (current!=null) {
            String stage=progress(current);
            boolean ready=directReady(composition,tool,space);
            boolean filled=output.queued()>=queueLimit();
            String reason=filled?tr("Cooking queue full"):stage;
            int bw=Math.min(150,w/2);
            hit("contents.status",stage,x,y,w-bw,32,null);
            label(reason,x+4,y,w-bw-7,32,filled?WARNING:GOLD,true);
            cookButton(recipe,owner,target,tool,ready?recipes.currentName():reason,x+w-bw,y,bw,ready);
            return;
        }
        if (full) {
            int bw=Math.min(150,w/2);
            CookTargets.Node dest=targets.nodes.get(owner);
            String hint=tr("Output full")+" · "+(dest==null?output.destinationName:dest.name);
            if (space!=null && (space.outputFree<space.results || space.free<space.needed)) hint+="\n"+spaceHint(space);
            hit("contents.status",hint,x,y,w-bw,32,null);
            label(tr("Output full"),x+4,y,w-bw-8,32,ERROR,true);
            cookButton(recipe,owner,target,tool,hint,x+w-bw,y,bw,false);
            return;
        }
        if (space!=null) {
            CookDistribution mode=distribution(owner);
            boolean stacked=mode!=null && mode.key!=null;
            if (!local && !stacked && output.delivered(recipe) && (target<=0 || tool<=0)) {
                label(tr("Delivered")+" · "+recipes.currentName(),x+4,y,w-8,32,GREEN,true);
                return;
            }
            String reason=output.busy()?"Waiting for inventory":space.issue;
            if (!reason.isEmpty()) {
                String detail="Free inventory slots".equals(reason)?" · "+space.free+" / "+space.needed:"";
                String hint=output.busy()?tr(reason):spaceHint(space);
                boolean show=local || stacked;
                int bw=show?Math.min(150,w/2):0;
                hit("contents.status",hint,x,y,w-bw,32,null);
                label(tr(reason)+detail,x+4,y,w-bw-8,32,output.busy()?GOLD:WARNING,true);
                if (show) cookButton(recipe,owner,target,tool,hint,x+w-bw,y,bw,false);
                return;
            }
        }
        boolean ready=directReady(composition,tool,space);
        CookTargets.Node node=targets.nodes.get(owner);
        String status=node==null?tr("Out of reach"):node.closed?tr("Open inventory"):
                ready?tr(output.delivered(recipe)?"Delivered":targets.bulk(target)?"1 unit":"Ingredients ready"):station.pending()?tr("Waiting for inventory"):
                !composition.problems.isEmpty()?tr(composition.problems.get(0)):tool<0 && CookRecipes.usesHand(recipe)?tr("Hand unavailable"):
                tool<0?tr("Tool")+" · "+tr("Unavailable"):
                space==null && target>0 && !targets.carried(target)?tr("Move to inventory"):tr("Unavailable");
        boolean shortage=ready && "Insufficient materials".equals(output.failure(recipe));
        if (shortage) status=tr("Check ingredient amounts");
        String hint=composition.problems.size()<2?status:String.join("\n",composition.problems);
        int bw=Math.min(150,w/2);
        hit("contents.status",hint,x,y,w-bw,32,null);
        label(status,x+4,y,w-bw-7,32,ready && !shortage?GREEN:WARNING,true);
        cookButton(recipe,owner,target,tool,ready?recipes.currentName():hint,x+w-bw,y,bw,ready);
    }

    private void cookButton(Recipe recipe,long owner,long target,long tool,String tip,int x,int y,int w,boolean ready) {
        boolean local=CookPreparations.local(recipe);
        IntConsumer action=count->prepare(recipe.getRecipeId(),owner,target,tool,count);
        jugButton(local?"cook.tool":"cook.prepare",tr(CookPreparations.actionName(recipe)),tip,x,y,w,ready,()->action.accept(1));
        if (!local) drawQueue(layout.potX,cookQueueY,ready?action:null,bar.count-output.queued());
    }

    private boolean directReady(CookContents live,long tool,CookPair.Space space) {
        long target=live.targetItem;
        boolean paired=recipes.paired();
        if (!output.canQueue(queueLimit()) || targets.bulk(target) && output.reserved(targets,target) ||
                paired && targets.bulk(tool) && output.reserved(targets,tool) ||
                output.full(live.vessel) || !live.problems.isEmpty() || target<=0 || tool<0 || tool==target ||
                !paired && tool>0 && tool!=targets.handId && !targets.carried(tool) || station.pending() || station.heaterIndex>=0) return false;
        if (space!=null) {
            if (!space.issue.isEmpty() || (paired || recipes.toolAndIngredient()) && tool==0) return false;
            return CookPreparations.local(recipes.current()) ?
                    CookPreparations.suitable(recipes.current(),targets,station.line(1),target,tool) : CookPreparations.actionId(recipes.current())>=0;
        }
        return targets.carried(target) && CookPreparations.actionId(recipes.current())>=0;
    }

    private void prepare(short recipeId,long owner,long dest,long tool,int count) {
        int limit=queueLimit();
        if (!output.canQueue(limit)) return;
        recipes.refresh(book);
        refreshStation();
        Recipe recipe=recipes.current();
        if (recipe==null || recipe.getRecipeId()!=recipeId || recipes.lookup(recipeId)!=recipe ||
                !targets.items.containsKey(dest) || station.pending() || station.heaterIndex>=0) return;
        boolean direct=station.potIndex<0;
        if (owner!=(direct?receiverId():station.vessel())) return;
        if (!CookPreparations.local(recipe) && CookPreparations.actionId(recipe)<0) return;
        for (int i=0;i<count && output.canQueue(limit);i++) {
            // Each reservation changes AUTO-PICK, including the first input of a paired recipe.
            CookContents live=new CookContents(recipes,targets,owner,direct);
            long active=activeTool(live);
            if (active<0 || live.finished || !live.problems.isEmpty()) break;
            if ((i==0 || !recipes.paired()) && tool!=active) break;
            if (direct) {
                if (i==0 && live.targetItem!=dest) break;
                if (!directReady(live,active,space(live,active))) break;
            } else if (owner!=dest || output.reserved(targets,owner)) break;
            CookPair job=new CookPair(targets,recipes,live,active,distribution(owner),
                    (source,target)->sendRecipe(recipe,source,target));
            if (output.current()==null) queueConnection=hud.getWorld().getServerConnection();
            if (!output.enqueue(targets,job,limit,now()) || !direct) break;
        }
        composition=null;
        nextItems=0;
    }

    private void sendRecipe(Recipe recipe,long tool,long dest) {
        if (recipe==CookBread.SLICE) {
            recipeSender.send(tool,new long[]{dest},new PlayerAction(CookBread.ACTION,PlayerAction.INVENTORY_ITEM,"Slice up",false));
            return;
        }
        if (CookPreparations.local(recipe)) {
            hud.setActiveToolItem(targets.items.get(tool));
            hud.sendAction(PlayerAction.FILET,dest);
            return;
        }
        PlayerAction command=new PlayerAction((short)CookPreparations.actionId(recipe),PlayerAction.INVENTORY_ITEM,recipe.getName(),false);
        recipeSender.send(tool==0?-1:tool,new long[]{dest},command);
    }

    private long activeTool(CookContents live) {
        if (CookRecipes.usesHand(recipes.current())) return targets.handId>0?targets.handId:-1;
        for (int i=0;i<recipes.currentLines.size();i++) if (station.line(i).zone==CookRecipes.Zone.TOOL) {
            long id=station.selected(i);
            return id>0?id:-1;
        }
        for(int i=0;i<recipes.currentLines.size();i++)if(station.line(i).zone==CookRecipes.Zone.INGREDIENT && station.line(i).role.equals("Active")) {
            if (station.potIndex<0) return live.activeItem>0?live.activeItem:-1;
            CookChoices.Option item=station.item(i);return item==null?-1:item.id;
        }
        return 0;
    }

    private void addPanel(int x,int bottom,int w) {
        int i=station.ingredient;
        CookRecipes.Line line=station.line(i);
        CookChoices.Option current=station.item(i);
        long source=current==null?0:current.id;
        String slot=station.key(i);
        int y=bottom-ADD_PANEL_HEIGHT;
        p.panel(x,y,w,ADD_PANEL_HEIGHT,false);
        x+=6;y+=6;w-=12;
        choiceCard(i,line,x,y,w,58);
        y+=62;
        long receiver=station.receiving(),dest=addDestination(receiver,source);
        String reason=tr(output.busy()?"Waiting for inventory":source>0 && dest==0 && addStack(receiver)!=null?
                "Distribution complete":station.blocker(source,dest));
        InventoryMetaItem real=targets.items.get(source);
        boolean pile=real!=null && CookIngredientFilter.pile(real.getBaseName());
        String amount=real==null?"":targets.bulk(source)?tr("1 unit"):(pile?tr("Whole pile")+" · ":"")+CookJug.grams(real)+" g";
        CookContents.Portion added=current==null && !station.pending() && !output.busy()?addedSolid(line):null;
        String info=added!=null?added.amount():reason.isEmpty()?amount:reason;
        int bw=Math.min(155,w/2);
        label(info,x+4,y,w-bw-8,32,pile?GOLD:CREAM,false);
        String label=tr(station.potIndex<0?"Add ingredient":"Add");
        CookTargets.Node node=targets.nodes.get(dest);
        if (station.potIndex>=0 && node!=null) label+=" → "+node.base;
        String tip=info+(node==null?"":" → "+node.label());
        jugButton("add.item",label,tip,x+w-bw,y,bw,reason.isEmpty(),()->addItem(slot,source,receiver,true));
    }

    private void inventoryPanel(boolean heater,CookJug active,int x,int bottom,int w,int available) {
        int index=heater?station.heaterIndex:station.potIndex;
        if(index<0)return;
        boolean browsing=!heater && station.inventoryId!=0;
        long id=browsing?station.inventoryId:station.selected(index);
        CookTargets.Node node=targets.nodes.get(id);
        int top=bottom-available;
        choiceCard(index,station.line(index),x,top,w,58);
        if((browsing?node==null:id<=0)||available<150)return;
        String key=heater?"heater.inventory":browsing?VESSELS:POT_ROW;
        int stride=Math.max(21,p.size()+6);
        CookInventory state=tables.computeIfAbsent(key+id,k->new CookInventory(browsing?2:3));
        if (browsing) state.keepGroup=station.group==null?null:station.group.key;
        int rows=state.visible(targets,id).size();
        int count=Math.max(1,Math.min(Math.max(1,rows),(available-58-12-36-(heater?28:0)-32)/stride));
        int height=32+count*stride+40+(heater?28:0),y=bottom-height;
        p.panel(x,y,w,height,false);
        int innerX=x+4,innerW=w-8;
        if(heater) {
            label(node==null?station.line(index).name:node.name,innerX+4,y+2,innerW-106,26,GOLD,true);
            button("heater.browse",tr("Inventory")+" >",node==null?"":node.name,innerX+innerW-102,y+2,100,24,
                    ()->floating=id);
            y+=28;
        }
        boolean closed=(heater || browsing) && node!=null && node.closed;
        inventoryTable(key,id,innerX,y+3,innerW,count*stride+29,closed,heater || browsing,active);
        y+=count*stride+32;
        if (browsing && station.vessel()==0) {
            String text=tr(station.group!=null?"Unavailable":"Select a vessel or group");
            label(text,innerX+4,y,innerW-8,32,GOLD,false);
        } else if (browsing && active!=null && active.group!=null && active.dest==0)
            label(tr("Distribution complete"),innerX+4,y,innerW-8,32,GREEN,true);
        else if(!heater)vesselFooter(innerX,y,innerW);
        else {
            String text=node==null?"":node.lit==null?node.name:tr(node.lit?"Lit":"Not Lit");
            label(text,innerX+4,y,innerW/2-5,32,node!=null&&Boolean.TRUE.equals(node.lit)?GREEN:CREAM,true);
            if(closed)button("heater.open",tr("Open inventory"),text,innerX+innerW/2,y,innerW-innerW/2,32,()->hud.sendAction(PlayerAction.OPEN,id));
            else if(node!=null&&Boolean.FALSE.equals(node.lit))button("heater.light",tr("Light fire"),node.name,
                    innerX+innerW/2,y,innerW-innerW/2,32,()->hud.popupRequested(mouseX,mouseY,node.name,id));
            else {
                int products=CookSausage.inHeater(recipes,targets,id);
                String caption=products>0?recipes.currentName()+" × "+products:tr("Drop container here");
                label(caption,innerX+innerW/2,y,innerW-innerW/2,32,products>0?GREEN:GOLD,false);
            }
        }
    }

    private void vesselGroup(long owner,CookInventory.Row row,int x,int y,int w,int h) {
        boolean checked=take==null?station.matchesGroup(row):take.checked(row);
        String hint=row.name+"\n"+tr("Distribute evenly")+" · QL ↓";
        String key=take==null?"vessels.group.":"take.distribute.";
        boolean hot=hit(key+row.key,hint,x,y,w,h,station.pending() || output.busy() || taking() || dosing() || pour!=null?null:()->{
            refreshStation();
            if (take!=null) {
                if (take.destination==owner) take.toggle(row,recipes);
            } else if (station.inventoryId==owner) station.toggleGroup(row);
        });
        p.pin(x,y+(h-24)/2,checked,hot);
        String text=tr("Distribute evenly");
        if (Math.max(p.dataWidth(text,true),p.dataWidth(text,false))>w-30) text=tr("Distribute");
        p.small(text,x+26,y,w-28,h,hot?HOVER:checked?GREEN:CREAM,checked,false);
    }

    private void inventoryTable(String key,long id,int x,int y,int w,int h,boolean closed,boolean heater,CookJug active) {
        CookInventory state=tables.computeIfAbsent(key+id,k->new CookInventory());
        List<CookInventory.Row> rows=state.visible(targets,id);
        int stride=Math.max(21,p.size()+6),header=28,count=Math.max(1,(h-header)/stride);
        int side=Math.max(36,w/7),mass=Math.max(60,w/5);
        int right=x+w-12,wx=right-mass,dx=wx-side,qx=dx-side;
        int[] columns={x,qx,dx,wx,right};
        String[] labels={tr("Name"),"QL","DMG",tr("Weight")};
        p.fill(x,y,w,header,0x211810);
        for(int j=0;j<4;j++) {
            final int column=j;int width=columns[j+1]-columns[j];
            boolean hot=hit(key+".sort"+j,labels[j],columns[j],y,width,header,()->state.sort(column));
            int captionW=j==0?44:width-18;
            if(j==0) {
                if(width>116)p.label(labels[j],columns[j]+2,y,captionW,header,hot?HOVER:GOLD,true,false,true);
            }
            else p.captionRight(labels[j],columns[j]+2,y,captionW,header,hot?HOVER:GOLD);
            int ax=columns[j+1]-10;
            if(state.sort==j)p.sortArrow(ax,y+12,state.descending,GOLD);
            else {p.sortArrow(ax,y+8,false,0x8e795d);p.sortArrow(ax,y+16,true,0x8e795d);}
        }
        int offset=qx-x>116?47:2;
        if(qx-x>50)p.body.tableSearch(key+id,x+offset,y+2,Math.min(80,qx-x-offset-17),q->{state.query=q;scroll.remove(key+".rows"+id);});
        y+=header;
        hit(key,closed?tr("Open inventory"):tr("Inventory"),x,y,w,count*stride,
                closed?()->hud.sendAction(PlayerAction.OPEN,id):null);
        String scrollKey=key+".rows"+id;
        scroll.put(scrollKey,state.revealStart(rows,scroll.getOrDefault(scrollKey,0),count));
        int first=start(scrollKey,rows.size(),x,y,w,count*stride,stride);
        boolean browsing=VESSELS.equals(key);
        boolean containers=containerTable(key,id);
        boolean dropTable=active!=null && (browsing || key.equals("heater.inventory") || key.equals("floating"));
        Set<Long> vessels=browsing || dropTable?new HashSet<>():Collections.emptySet();
        Set<String> groups=browsing?new HashSet<>():Collections.emptySet();
        if (browsing || dropTable) for (CookChoices.Option option:station.equipment(CookRecipes.Zone.CONTAINER)) {
            if (!targets.inside(option.id,id)) continue;
            vessels.add(option.id);
            if (browsing) groups.add(targets.parents.get(option.id)+":"+CookInventory.groupKey(targets.items.get(option.id)));
        }
        if(rows.isEmpty())label(tr(closed?"Open inventory":"Empty"),x+4,y,w-8,stride,CREAM,false);
        for(int i=first;i<Math.min(rows.size(),first+count);i++) {
            CookInventory.Row row=rows.get(i);InventoryMetaItem item=row.item;
            int ry=y+(i-first)*stride,indent=Math.min(row.depth*16,Math.max(0,qx-x-90));
            long itemId=item==null?0:item.getId();
            boolean liquid=!heater && active!=null && itemId==active.potLiquid;
            boolean wrong=!heater && composition!=null && item!=null && composition.invalid(itemId) &&
                    Objects.equals(targets.parents.get(itemId),id);
            boolean vessel=browsing && vessels.contains(itemId);
            boolean selected=browsing?(item!=null?itemId==station.vessel():station.matchesGroup(row)):
                    item!=null && state.selected==itemId;
            boolean sausage=key.equals("heater.inventory") && item!=null && CookSausage.recipe(recipes.current())
                    && recipes.matchesResult(item) && Objects.equals(targets.parents.get(itemId),id);
            boolean used=!heater || sausage || key.equals("receiver.inventory") &&
                    (itemId>0 && (itemId==composition.activeItem || itemId==composition.targetItem));
            int color=wrong?WARNING:used?GREEN:CREAM;
            boolean pouring=highlightedPot>0 && (itemId==highlightedPot || item==null && !state.expanded.contains(row.key)
                    && row.members.stream().anyMatch(member->member.getId()==highlightedPot));
            p.fill(x,ry,right-x,stride-1,pouring?POUR_ROW:selected?0x594025:wrong?0x632820:used?0x2d4123:0x29231b);
            int rowHits=hits.size();
            String rowKey=item==null?"inventory.group."+key+row.key:"inventory.item."+key+itemId;
            String tip=row.name+(item==null?"":" / "+CookJug.grams(item)+" g");
            hit(rowKey,tip,x,ry,right-x,stride,()->{
                if (vessel) {
                    refreshStation();
                    if (station.inventoryId==id && targets.inside(itemId,id)) station.equip(CookRecipes.Zone.CONTAINER,itemId);
                } else if (item==null || browsing && row.children) state.toggle(row.key);
                else state.selected=itemId;
            });
            Hit target=hits.get(hits.size()-1);
            target.itemId=itemId;
            if (item!=null) target.menu=menuFor(itemId);
            else target.menu=(mx,my)->groupMenu(mx,my,row.name,row.groupParent,
                    row.members.stream().mapToLong(InventoryMetaItem::getId).toArray(),
                    live->row.key.equals(row.groupParent+":"+CookInventory.groupKey(live)));
            if(item!=null)target.activate=()->{
                if (take!=null) {
                    CookTargets.Node node=targets.nodes.get(itemId);
                    if (node!=null) chooseTakeInventory(node);
                    return;
                }
                if(key.equals("receiver.inventory")&&targets.nodes.containsKey(itemId)) {chooseDestination(targets.nodes.get(itemId));return;}
                if(station.equip(CookRecipes.Zone.CONTAINER,itemId)) {floating=Long.MIN_VALUE;return;}
                if(targets.nodes.containsKey(itemId))floating=itemId;
            };
            if(row.children) {
                boolean hot=hit(rowKey+".expand",row.name,x+indent,ry,14,stride,()->state.toggle(row.key));
                p.arrow(x+indent+2,ry+(stride-10)/2,state.expanded.contains(row.key)||!state.query.isEmpty(),hot?HOVER:GOLD);
            }
            int iconX=x+indent+(row.children?16:2);
            p.icon(row.icon,row.base,iconX,ry+(stride-18)/2,18);
            int nameX=iconX+22;
            String name=liquid?active.line.name+" "+active.inPot+" g":row.name;
            boolean remove=!heater && item!=null && !liquid && !CookRules.liquid(item.getType(),item.getBaseName()) &&
                    Objects.equals(targets.parents.get(itemId),station.vessel());
            boolean ground=containers && liquidRow(itemId);
            int nameWidth=Math.max(1,qx-nameX-(remove || ground?22:3));
            if(!liquid && item!=null && !CookMeat.species(item).isEmpty() && p.dataWidth(name,false)>nameWidth)
                name=CookMeat.shortName(item,name);
            label(name,nameX,ry,nameWidth,stride,color,false);
            if (ground) {
                String action=groundKey(item);
                boolean ready=canEmptyRow(itemId);
                String hint=tr("Pour on ground")+" · "+row.name+" "+gramsText(CookJug.grams(item));
                boolean hot=hit(ready?action:action+".busy",hint,qx-21,ry,21,stride,ready?()->pourOnGround(key,id,itemId,action):null);
                p.label("×",qx-21,ry,21,stride,!ready?0x938776:hot?HOVER:WARNING,true,true,false);
            } else if(remove) {
                boolean hot=hit("remove."+itemId,tr("Return"),qx-21,ry,21,stride,()->takeOut(id,itemId));
                p.label("×",qx-21,ry,21,stride,hot?HOVER:GOLD,true,true,false);
            }
            if(item==null) {
                if (browsing && (groups.contains(row.key) || station.matchesGroup(row)) ||
                        key.equals("take.inventory") && CookRules.storage(row.icon,row.base))
                    vesselGroup(id,row,qx,ry,right-qx,stride);
                if (key.equals("receiver.inventory") && (recipes.paired() || recipes.singleTarget())
                        && CookRules.storage(row.icon,row.base))
                    distributionToggle(id,row,qx,ry,right-qx,stride);
            }
            if (dropTable) {
                long pot=item==null?row.groupParent:itemId;
                if (item!=null && !vessels.contains(pot)) pot=targets.parents.getOrDefault(pot,0L);
                if (item==null && row.members.stream().anyMatch(member->member.getId()==active.dest)) pot=active.dest;
                if (!vessels.contains(pot) || active.group!=null && !active.group.contains(targets,pot)) pot=-1;
                for (int j=rowHits;j<hits.size();j++) hits.get(j).liquidPot=pot;
            }
            if (item==null) continue;
            p.number(String.format(Locale.ROOT,"%.2f",item.getQuality()),qx,ry,side-6,stride,color);
            p.number(String.format(Locale.ROOT,"%.2f",item.getDamage()),dx,ry,side-6,stride,color);
            p.number(String.format(Locale.ROOT,CookJug.grams(item)%10==0?"%.2f":"%.3f",item.getWeight()),wx,ry,mass-6,stride,color);
        }
    }

    private void floatingInventory(int x,int y,int w,int h) {
        int width=Math.min(584,w-20),height=Math.min(442,h-20);
        if(floatX<0)floatX=x+w-width-12;
        if(floatY<0)floatY=y+32;
        floatX=Math.max(x,Math.min(floatX,x+w-width));floatY=Math.max(y,Math.min(floatY,y+h-height));
        p.panel(floatX,floatY,width,height,false);
        hit("floating.panel","",floatX,floatY,width,height,null);
        CookTargets.Node node=targets.nodes.get(floating);
        String name=node==null?tr("Inventory"):node.name;
        hit("floating.header",name,floatX,floatY,width-32,30,null);
        label(name,floatX+8,floatY+2,width-46,26,GOLD,true);
        button("floating.close","×",tr("Close"),floatX+width-30,floatY+3,26,24,()->floating=Long.MIN_VALUE);
        inventoryTable("floating",floating,floatX+5,floatY+34,width-10,height-40,false,true,measurement());
    }
    private void vesselFooter(int x,int y,int w) {
        long pot=station.vessel(),heater=station.heater();
        boolean inside=heater>0 && targets.inside(pot,heater);
        boolean ready=composition.problems.isEmpty() && !composition.finished;
        boolean manual=ready && station.heaterIndex<0 && CookDanky.reference(recipes.current());
        String status=composition.finished?recipes.currentName():manual?tr("Finish in game to learn"):ready?tr("Ingredients ready"):
                tr("Issues")+" · "+composition.problems.size();
        int statusColor=composition.problems.isEmpty()?GREEN:0xffb18a;
        if (station.heaterIndex<0 && !manual) {
            if (ready && CookRecipes.usesHand(recipes.current()) && targets.handId==0) {
                status=tr("Hand unavailable");
                statusColor=WARNING;
            }
            String issue=output.failure(recipes.current());
            if (!issue.isEmpty()) { status=tr(issue); statusColor=WARNING; }
            if (output.current()!=null) {
                boolean filled=output.queued()>=queueLimit();
                status=filled?tr("Cooking queue full"):progress(output.current());
                statusColor=filled?WARNING:GOLD;
            }
        }
        if(manual) {label(status,x+4,y,w-8,32,GOLD,true);return;}
        String hint=String.join("\n",composition.problems);
        int bw=Math.min(162,w/2);
        hit("contents.status",hint.isEmpty()?status:hint,x,y,w-bw,32,null);
        label(status,x+4,y,w-bw-7,32,statusColor,true);
        if (dosing() || !ready && !inside) return;
        int bx=x+w-bw;
        if (station.heaterIndex>=0) {
            CookTargets.Node node=targets.nodes.get(heater);
            String name=inside?tr("Return"):tr("Put to")+" "+(node==null?station.line(station.heaterIndex).name:node.base);
            String reason=node==null?tr("No heater in reach"):inside?"":Boolean.FALSE.equals(node.lit)?tr("Not Lit"):
                    station.capacity(heater)>=100?tr("Container full"):node.closed?tr("Open inventory"):"";
            jugButton("cook.heat",name,reason,bx,y,bw,node!=null && !station.pending() &&
                    (inside || !Boolean.FALSE.equals(node.lit) && station.capacity(heater)<100),()->heat(pot,heater,inside));
        } else {
            long tool=activeTool(composition);
            cookButton(recipes.current(),pot,pot,tool,status,bx,y,bw,
                    tool>=0 && !station.pending() && output.canQueue(queueLimit()) && !output.reserved(targets,pot)
                            && CookPreparations.actionId(recipes.current())>=0);
        }
    }

    private void ingredientGroup(CookChoiceTree.Row entry,int x,int y,int w,int h) {
        CookChoices choices=targets.choices;
        InventoryMetaItem first=targets.items.get(entry.item.id);
        String base=CookFoodNames.ingredientGroup(first);
        String name=CookMeat.shortName(first,base)+" ("+entry.count+")";
        String text=tr("Select for auto-pick");
        int bw=Math.min(w-100,34+Math.max(p.dataWidth(text,false),p.dataWidth(text,true)));
        int bx=x+w-bw;
        boolean checked=choices.productSelected(supplySlot,entry.owner.id,entry.item.product);
        boolean open=expandedProducts.contains(entry.group);
        boolean fold=hit("foldProduct."+entry.group,name,x,y,w-bw,h,()->{
            if (!expandedProducts.add(entry.group)) expandedProducts.remove(entry.group);
        });
        hits.get(hits.size()-1).menu=(mx,my)->groupMenu(mx,my,name,entry.owner.id,entry.memberIds(),
                live->entry.item.product.equals(CookChoices.productKey(live)));
        boolean hot=hit("pickProduct."+entry.group,name+"\n"+text+" · QL ↓",bx,y,bw,h,()->{
            refreshStation();
            List<CookChoices.Option> live=options(supplyLine);
            if (!checked && live.stream().noneMatch(o->entry.item.product.equals(o.product) &&
                    Objects.equals(targets.parents.get(o.id),entry.owner.id))) return;
            choices.toggleProduct(supplySlot,entry.owner.id,entry.item.product);
            if (take!=null) take.changed();
            selectedSupply(supplySlot,supplyLine,live);
            composition=null;
            if (!checked) supplyLine=null;
        });
        p.fill(x,y,w,h-1,checked?0x285c35:fold || hot?0x53432a:0x362814);
        p.arrow(x+7,y+(h-10)/2,open,fold?HOVER:GOLD);
        p.icon(entry.item.icon,base,x+25,y+(h-20)/2,20);
        label(name,x+51,y,w-bw-55,h,fold?HOVER:checked?GREEN:CREAM,true);
        p.pin(bx,y+(h-24)/2,checked,hot);
        p.small(text,bx+26,y,bw-28,h,hot?HOVER:checked?GREEN:CREAM,checked,false);
    }

    /** The disclosure glyph only changes visibility. The adjacent row selects the source. */
    private void ingredients(int x,int y,int w,int h) {
        CookChoices choices=targets.choices;
        List<CookChoices.Option> options=options(supplyLine);
        CookChoices.Option selected=selectedSupply(supplySlot,supplyLine,options);
        if (options.isEmpty() && take==null) { supplyLine=null; return; }
        String query=p.body.filterText("sources");
        if (!query.isEmpty()) {
            List<CookChoices.Option> matches=new ArrayList<>();
            for (CookChoices.Option item:options) {
                boolean match=item.label(tr("Inventory")).toLowerCase(Locale.ROOT).contains(query);
                int depth=0;
                for (Long id=targets.parents.get(item.id);!match && id!=null && depth++<targets.nodes.size();id=targets.parents.get(id)) {
                    CookTargets.Node node=targets.nodes.get(id);
                    match=node!=null && (node.label()+" "+CookChoices.sourceName(node)).toLowerCase(Locale.ROOT).contains(query);
                }
                if (match) matches.add(item);
            }
            options=matches;
        }
        boolean chooseLiquid=take==null && recipes.chooseLiquid(supplyLine);
        List<CookChoiceTree.Row> entries=CookChoiceTree.rows(targets,options,foldedSources,
                chooseLiquid || supplySlot.equals(measuring)?null:expandedProducts,choices.selectedGroup(supplySlot));
        hits.clear();
        hit("dismissSources","",x,y,w,h,()->supplyLine=null);
        int width=Math.min(w-16,Math.max(400,sourceWidth));
        int left=Math.max(x+8,Math.min(sourceX,x+w-width-8)),stride=row+6;
        if (query.isEmpty() || entries.size()>sourceRows) sourceRows=entries.size();
        int count=Math.max(1,Math.min(sourceRows,Math.min(12,(sourceY-y-42)/stride)));
        int height=count*stride+40,top=Math.max(y+4,sourceY-height-2);
        p.panel(left,top,width,height,true);
        hit("sources","",left,top,width,height,null);
        p.body.tableSearch("sources",left+8,top+6,115,q->{scroll.remove("sources");foldedSources.clear();});
        title(tr("Source inventory")+(take==null?"":" · "+take.name),left+130,top+5,width-140,26);
        top+=30;
        int first=start("sources",entries.size(),left+4,top+5,width-8,count*stride,stride);
        if (entries.isEmpty()) label(tr("No match"),left+12,top+5,width-24,stride,WARNING,false);
        for (int j=0;j<count && first+j<entries.size();j++) {
            CookChoiceTree.Row entry=entries.get(first+j);
            CookTargets.Node owner=entry.owner;
            CookChoices.Option item=entry.item;
            boolean folder=item==null;
            int ix=left+5,iy=top+5+j*stride,iw=width-(entries.size()>count?24:10);
            int offset=Math.min(iw/4,Math.max(0,entry.depth-(folder || entry.group!=null?0:1))*19);
            ix+=offset;
            iw-=offset;
            if (entry.group!=null) {
                ingredientGroup(entry,ix,iy,iw,stride);
                continue;
            }
            String ownerName=owner==targets.main?tr("Inventory"):CookChoices.sourceName(owner);
            if (exact && supplySlot.equals(measuring) && owner.distance>0) ownerName=owner.label();
            String text=folder?ownerName:item.name;
            String value=folder?"×"+entry.count:item.stats;
            String mass=folder?"":" · "+Math.round(item.weight*1000f)+" g";
            String hint=folder?ownerName+" · "+tr(chooseLiquid?"Expand":"Use highest Ql from this source"):item.label(tr("Inventory"))+mass;
            int indent=folder?25:44;
            boolean chosen=folder?choices.automatic(exact && supplySlot.equals(measuring)?choices.jugSlot(supplySlot):supplySlot,owner.id):item==selected;
            Runnable toggle=()->{ if (!foldedSources.add(owner.id)) foldedSources.remove(owner.id); };
            boolean hover=hit(folder?"source."+owner.id:"item."+item.id,hint,
                    ix+(folder?25:0),iy,iw-(folder?25:0),stride,folder && chooseLiquid?toggle:()->{
                refreshStation();
                List<CookChoices.Option> live=options(supplyLine);
                for (CookChoices.Option candidate:live) {
                    if (folder) {
                        if (!targets.inside(candidate.id,owner.id)) continue;
                    } else if (candidate.id!=item.id || !Objects.equals(targets.parents.get(candidate.id),owner.id)) continue;
                    if (take==null && supplySlot.equals(measuring)) {
                        boolean tubOnly=exact && !supplyLine.matches(targets.items.get(candidate.id));
                        choices.chooseJugSupply(supplySlot,owner.id,folder?null:candidate,tubOnly);
                        dosing=null;
                    } else choices.chooseSupply(supplySlot,owner.id,folder?null:candidate);
                    if (take!=null) take.changed();
                    selectedSupply(supplySlot,supplyLine,live);
                    composition=null;
                    break;
                }
                supplyLine=null;
            });
            itemTarget(folder?owner.id:item.id);
            p.fill(ix,iy,iw,stride-1,chosen?0x285c35:hover?0x53432a:folder?0x413222:0x211c17);
            if (folder) {
                boolean over=hit("foldSource."+owner.id,tr("Expand"),ix,iy,25,stride,toggle);
                p.arrow(ix+7,iy+(stride-10)/2,!foldedSources.contains(owner.id),over?HOVER:GOLD);
            }
            int sw=Math.min(iw/2,p.dataWidth(value,false)+2);
            p.icon(folder?owner.icon:item.icon,folder?owner.base:targets.items.get(item.id).getBaseName(),ix+indent,iy+(stride-20)/2,20);
            int nameLeft=ix+indent+26,space=iw-indent-36-sw;
            int color=hover?HOVER:folder?GOLD:CREAM;
            // Keep the weight visible if a long custom name needs truncation.
            int massW=folder?0:p.dataWidth(mass,false)+2;
            if (massW>0 && p.dataWidth(text+mass,false)>space && space>massW+12) {
                label(text,nameLeft,iy,space-massW,stride,color,false);
                label(mass,nameLeft+space-massW,iy,massW,stride,color,false);
            } else label(text+mass,nameLeft,iy,space,stride,color,folder);
            label(value,ix+iw-sw-6,iy,sw,stride,GOLD,false);
        }
    }

    private void destinations(int x,int y,int w,int h,int left,int top,int side) {
        hits.clear();
        hit("dismiss","",x,y,w,h,()->dropdown=false);
        String query=p.body.filterText("destinations");
        List<CookTargets.Entry> entries=targets.visible(query,tr("Inventory"));
        int rw=Math.min(w-22,Math.max(408,side+105));
        int stride=row+4;
        left=Math.max(x+10,Math.min(left,x+w-rw-10));
        if (query.isEmpty() || entries.size()>destinationRows) destinationRows=entries.size();
        int count=Math.max(1,Math.min(destinationRows,Math.min(10,(h-70)/stride)));
        int height=count*stride+49, ry=Math.max(y+8,Math.min(top,y+h-height-8));
        p.panel(left,ry,rw,height,true);
        hit("pane","",left,ry,rw,height,null);
        String caption=take==null?(recipes.paired() || recipes.toolOnLiquid()?"Output":"Current Container"):
                "Destination";
        int fw=Math.min(110,rw/4);
        p.body.tableSearch("destinations",left+10,ry+9,fw,q->scroll.remove("destinations"));
        title(tr(caption),left+fw+16,ry+8,rw-128-fw,28);
        button("closeOutput",tr("Close"),"",left+rw-104,ry+8,94,26,()->dropdown=false);
        int first=start("destinations",entries.size(),left+7,ry+40,rw-14,count*stride,stride);
        if (entries.isEmpty()) label(tr("No match"),left+12,ry+40,rw-24,stride,WARNING,false);
        for (int j=0;j<count && j+first<entries.size();j++) {
            CookTargets.Entry entry=entries.get(j+first);
            CookTargets.Node node=entry.node;
            int ix=left+8, iy=ry+40+j*stride, iw=rw-28;
            int indent=Math.min(iw/3,entry.depth*18);
            boolean folder=node.closed || node.children.stream().anyMatch(child->child.storage || !child.children.isEmpty());
            boolean expanded=!query.isEmpty() || targets.expanded.contains(node.id);
            boolean picked=(take==null?output.destination:take.destination)==node.id;
            Recipe result=take!=null?take.recipe:
                    recipes.paired() || recipes.singleTarget()?recipes.current():recipes.goal();
            String reason=result==null ? "" : CookRules.rejection(result.getIcon(),result.getName(),0,0,node);
            if (take==null && output.full(node.id)) reason="Full";
            String name=node==targets.main ? tr("Inventory") : node.label();
            String tip=name+"  #"+node.id+(reason.isEmpty()?"":" · "+tr(reason)+(take!=null || recipes.paired() || recipes.singleTarget()?"":" → "+tr("Inventory")));
            int lx=ix+indent+25;
            boolean hover=hit("dest"+node.id,tip,lx,iy,ix+iw-lx,stride,()->{
                if (take!=null) chooseTakeInventory(node);
                else chooseDestination(node);
                dropdown=false;
            });
            itemTarget(node.id);
            p.fill(ix,iy,iw,stride-1,picked?0x285c35:hover?0x53432a:j%2==0?0x29231b:0x211c17);
            if (folder && (query.isEmpty() || node.closed)) {
                boolean over=hit("expand"+node.id,tr(node.closed?"Open inventory":"Expand"),ix+indent,iy,25,stride,()->{
                    targets.toggle(hud,node);
                    nextItems=0;
                });
                p.arrow(lx-18,iy+(stride-10)/2,expanded,over?HOVER:GOLD);
            }
            p.icon((short)node.icon,node.base,lx+1,iy+(stride-20)/2,20);
            int reserve=reason.isEmpty()?0:96;
            label(name,lx+26,iy,ix+iw-lx-31-reserve,stride,hover?HOVER:reason.isEmpty()?CREAM:WARNING,picked);
            if (!reason.isEmpty()) label(tr(reason),ix+iw-reserve,iy,reserve-2,stride,output.full(node.id)?ERROR:WARNING,false);
        }
    }
}
