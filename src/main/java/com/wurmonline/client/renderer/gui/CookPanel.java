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
    final CookRecipes recipes=new CookRecipes();
    final CookTargets targets=new CookTargets();
    final CookScan scan=new CookScan();
    final CookStation station=new CookStation(recipes,targets,()->receiverId());
    private CookContents composition;
    private CookRecipes.Line contentsLine;
    private long contentsRevision;
    private long draggedItem,draggedPot;
    private final Map<String,CookInventory> tables=new HashMap<>();
    private final Map<Short,Long> receivers=new HashMap<>();
    private CookLayout layout;
    private CookQueueBar bar;
    private CookTakeOut take;
    private boolean pickingSource;
    private long nextTake;
    private int cookQueueY;
    private long floating=Long.MIN_VALUE;
    private int floatX=-1,floatY=-1;
    private int bookHeight=-1,bookTop,bookMaximum;
    private int directIngredient=-1;
    final CookOutput output;
    private com.wurmonline.client.comm.SimpleServerConnectionClass queueConnection;
    final CookBulk bulk=new CookBulk(targets);
    CookOutput.Transport transfer;
    interface RecipeSender { void send(long source,long[] targets,PlayerAction action); }
    RecipeSender recipeSender;
    private static final int FILL=-1, POUR=-2, GROUND=-3, RETURN=-4;
    private static final int SOURCE_TO_POT=-5, POT_TO_SOURCE=-6, POT_TO_JUG=-7, JUG_TO_SOURCE=-8;
    private static final String SOURCE_ROW="source.inventory", JUG_ROW="jug.inventory", POT_ROW="pot.inventory";
    private int liquidIndex;
    private String measuring;
    private CookJug gesture;
    private boolean exact;
    private long exactReceiver;
    private CookExact dosing;
    private boolean dosing() { return dosing!=null && dosing.result==null; }
    void jugMessage(String message) { if (dosing()) dosing.event(message); }
    private String origin;
    private final List<Hit> hits=new ArrayList<>();
    private final Map<String,Integer> scroll=new HashMap<>();
    private Hit scrollDrag;
    private String nameQuery="", ingredientQuery="";
    private final Set<String> collapsed=new HashSet<>();
    private final Set<String> openedChapters=new HashSet<>();
    private final Set<String> openRequirements=new HashSet<>();
    private boolean chooser=true, dropdown, highRes, destinationChosen, limitSearch;
    private Short preview;
    private CookRecipes.Line supplyLine;
    private String supplySlot;
    private int sourceX,sourceY,sourceWidth;
    private final Set<Long> foldedSources=new HashSet<>();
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
    void down(int x,int y) {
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
        if (take!=null) return;
        gesture=measurement();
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
        if (Math.abs(downX-x)+Math.abs(downY-y)>6) pressed=null;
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
        if (take!=null && !fire) return;
        if (exact && fire && ("jug.go".equals(hit.key) || "jug.empty".equals(hit.key)) &&
                (drag==null || !drag.same(measurement()))) return;
        if (!exact && drag!=null && hit!=null && !fire && !chooser && !dropdown && supplyLine==null) {
            int operation=liquidDrop(drag,origin,potArea(hit.key)?POT_ROW:hit.key);
            if (operation!=0) { jugAction(drag,operation); hits.clear(); return; }
        }
        if (!fire && hit!=null && !chooser && !dropdown && supplyLine==null) {
            if(origin!=null && origin.startsWith("inventory.item.") && draggedItem!=0) {
                if(heaterArea(hit.key) && station.equip(CookRecipes.Zone.CONTAINER,draggedItem))
                    heat(draggedItem,station.heater(),false);
                else if(potArea(hit.key) && station.ingredient>=0)
                    addItem(station.key(station.ingredient),draggedItem,station.receiving());
                else if(hit.key.equals("select."+station.potIndex))station.equip(CookRecipes.Zone.CONTAINER,draggedItem);
                hits.clear();return;
            }
            if (("select."+station.ingredient).equals(origin) && station.ingredient>=0 &&
                    (potArea(hit.key) || hit.key.equals("select."+station.potIndex))) {
                if (station.vessel()==draggedPot) addItem(station.key(station.ingredient),draggedItem,station.receiving());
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
        while(recipes.path.size()>level+1)recipes.back();
        resetSteps();
    }
    private static boolean potArea(String key) {
        return POT_ROW.equals(key) || key.startsWith("pot.row.") || key.startsWith("remove.") ||
                key.startsWith("inventory.item."+POT_ROW) || key.startsWith("inventory.group."+POT_ROW);
    }
    private static boolean heaterArea(String key) {return key.equals("heater.inventory") || key.startsWith("inventory.item.heater.inventory") || key.startsWith("inventory.group.heater.inventory");}
    void drop(int x,int y,DraggableComponent item) {
        if (dosing()) return;
        Hit h=at(x,y);
        if (h==null || chooser || dropdown || supplyLine!=null) return;
        long id=CookTargets.dragged(item);
        if (take!=null) {
            if (!taking() && (h.key.startsWith("take.source") || h.key.startsWith("take.dest"))) {
                targets.refresh(hud,highRes);
                CookTargets.Node node=targets.nodes.get(id);
                if (node!=null) chooseTakeInventory(h.key.startsWith("take.source"),node);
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
            addItem(station.key(station.ingredient),id,station.receiving());
            return;
        }
        if (JUG_ROW.equals(h.key) || SOURCE_ROW.equals(h.key) || potArea(h.key)) {
            CookJug m=measurement();
            if (m!=null && id>0) {
                String from=id==m.source?SOURCE_ROW:id==m.contents?JUG_ROW:id==m.potLiquid?POT_ROW:null;
                int operation=liquidDrop(m,from,potArea(h.key)?POT_ROW:h.key);
                if (operation!=0) jugAction(m,operation);
            }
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
            receivers.put(id,node.playerInventory?CookTargets.MAIN:node.id);
            if ((recipes.paired() || recipes.singleTarget() || node.bin!=CookRules.Bin.OTHER) && node.closed && !targets.expanded.contains(node.id)) {
                targets.toggle(hud,node);
                nextItems=0;
            }
        }
        destinationChosen=true;
        output.select(node);
        output.arm(recipes.goal()!=null && !recipes.paired() && !recipes.singleTarget() && !output.busy(),targets);
    }
    private String receiverSlot() {return "receiver."+(recipes.current()==null?-1:recipes.current().getRecipeId());}
    private long receiverId() {
        if(recipes.current()==null)return targets.main.id;
        short recipe=recipes.current().getRecipeId();
        long id=targets.choices.pins.get(receiverSlot());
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
        highRes=remastered;
        if ((output.current()!=null || output.stopping() || taking()) && (hud.getWorld()==null || queueConnection!=hud.getWorld().getServerConnection()
                || queueConnection!=null && !queueConnection.isLoggedIn())) {
            if (taking()) take.stop(bulk);
            output.clearQueue();
            queueConnection=null;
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
        if (dosing() && (!working || !exact || take!=null || hud.getWorld()==null ||
                hud.getWorld().getServerConnection()!=dosing.connection || dosing.connection==null ||
                !dosing.connection.isLoggedIn())) stopCurrent();
        boolean transferring=output.busy() || station.pending() || taking() || dosing();
        if (scan.update(hud.getWorld(),visible,working,transferring,time) || output.changed) nextItems=0;
        if (take!=null) nextItems=Math.min(nextItems,take.nextCheck());
        if (time>=nextItems && (working || transferring)) {
            targets.refresh(hud,highRes);
            if (working) scan.snapshot(targets);
            if ((working && take==null) || station.pending()) station.sync();
            output.check(targets,time);
            if (output.readyAfterStop(targets,time,hud.progressDone())) output.observePair(targets,time);
            if (taking()) take.advance(targets,this::moveResult,time);
            if (dosing()) dosing.advance(hud,targets,measurement(),transfer,time);
            if (output.current()==null && !output.stopping() && !taking()) queueConnection=null;
            if (working && take==null) output.observe(targets,recipes,time);
            // Once a hand preparation has its ingredient there is no need to
            // open every other bin. The pickers still request alternatives.
            if (working) limitSearch=take!=null || recipes.toolAndIngredient() && (output.busy() || station.item(1)!=null);
            nextItems=time+(dosing()?120:output.busy()||output.armed||station.pending() ? 250 : dropdown?450:950);
        }
        if (working) {
            long focus=take==null?receiverId():take.source;
            scan.dispatch(time,targets,limitSearch && supplyLine==null && !dropdown?focus:0);
        }
    }

    private String tr(String key) { return strings.get(key,locale); }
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
        if(CookDanky.reference(recipe) || recipe==CookBread.SLICE)return;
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
        hits.clear();
        if (w<340 || h<270) {
            p.panel(x,y,w,h,false);
            title(tr("Enlarge window"),x,y,w,h);
            return;
        }
        // The first visible frame can precede the HUD tick on a restored window.
        tick(true,remastered,now());
        layout=new CookLayout(x,y,w,h);
        p.body.hideSearch();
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
                composition=new CookContents(recipes,targets,container,direct);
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
            masterVessel=CookJug.selected(recipes.goal(),i,line,targets);break;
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
        if(current!=null) {
            String key=CookArt.key(current.getName());
            food="stock".equals(key)?"stock-veg":"gravy".equals(key)?"gravy":"meat".equals(key)?"meat":"mash".equals(key)?"potato":"cornflour".equals(key)?"corn":"salt".equals(key)?"salt":"free";
            int visible=visibleIngredient();
            if (visible>=0 && "salt".equals(CookArt.key(station.line(visible).name))) food="salt";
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
        p.art("food-"+food,l.x+col,l.y+mid,col,l.h-mid);
        p.art("tool-"+tool,l.x+2*col,l.y+mid,l.w-2*col,l.h-mid);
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
            boolean hot=hit("path."+i,stepName,x,top,w,height,()->{
                if(active && level>0)recipes.back();
                else while(recipes.path.size()>level+1)recipes.back();
                resetSteps();
            });
            p.panel(x,top,w,height,true);
            if(active)p.fill(x+2,top+3,3,height-6,GOLD);
            p.recipeIcon(recipe,x+9+indent,top+(height-30)/2,30);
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
            long source=receiverId(),pot=station.vessel(),heater=station.heater();
            if (pot>0) source=pot;
            if (heater>0 && (pot<=0 || targets.inside(pot,heater) || CookSausage.recipe(recipes.current())))
                source=heater;
            take=new CookTakeOut(recipes,source,targets.main.id);
            output.arm(false,targets);
            scroll.remove("take.results");
        } else take=null;
        composition=null;
        nextItems=nextRecipes=0;
    }

    private void openTakePicker(boolean from) {
        pickingSource=from;
        dropdown=true;
        scroll.remove("destinations");
    }

    private void chooseTakeInventory(boolean from,CookTargets.Node node) {
        if (taking() || !node.storage) return;
        take.choose(from,node);
        if (node.closed && !targets.expanded.contains(node.id)) targets.toggle(hud,node);
        scroll.remove("take.results");
        nextItems=0;
    }

    private void moveResult(long destination,long item) {
        // Stop cancels future requests, but cannot undo the last one.
        nextTake=now()+CookTakeOut.INTERVAL;
        bulk.move(transfer,destination,item);
    }

    private void startTake(int count) {
        if (take==null || taking() || now()<nextTake || output.busy() || station.pending()) return;
        targets.refresh(hud,highRes);
        queueConnection=hud.getWorld().getServerConnection();
        take.start(targets,this::moveResult,count,now());
        nextItems=0;
    }

    private void takeScreen(CookLayout l) {
        take.refresh(targets,now());
        CookTargets.Node source=targets.nodes.get(take.source),dest=targets.nodes.get(take.destination);
        int col=l.w/3,mid=l.h/2;
        bookScene(l,"pie-dish");
        p.art("vessel-free",l.x+col,l.y,col,mid);
        String heat=source==null?null:CookArt.key(source.base);
        p.art("heat-"+("oven".equals(heat)?"oven":"fire".equals(heat)?"campfire":"free"),
                l.x+2*col,l.y,l.w-2*col,mid);
        inputScene(take.results.isEmpty()?0:take.results.get(0).getId(),l.x+col,l.y+mid,col,l.h-mid);
        p.art("tool-free",l.x+2*col,l.y+mid,l.w-2*col,l.h-mid);

        takePage(l,source);
        takeToggle(l);
        int x=l.potX,y=l.selectorY,w=l.zoneW;
        takeCard(false,dest,x,y,w);
        takeCard(true,source,x,l.bottom-58,w);
        if (bar==null || bar.count!=CookTakeOut.LIMIT || bar.width!=w) bar=new CookQueueBar(CookTakeOut.LIMIT,w);
        int bottom=Math.min(l.bottom-58-bar.height-12,Math.max(l.upperBottom,y+110));
        int stride=Math.max(21,p.size()+6),height=bottom-y-66;
        boolean table=height>=74+stride && w>=236 && dest!=null;
        if (table) {
            CookInventory state=tables.computeIfAbsent("take.inventory"+dest.id,k->new CookInventory());
            int rows=state.visible(targets,dest.id).size();
            height=74+Math.max(1,Math.min(rows,(height-74)/stride))*stride;
        } else height=40;
        int top=bottom-height;
        p.panel(x,top,w,height,false);
        if (table) inventoryTable("take.inventory",dest.id,x+4,top+3,w-8,height-46,dest.closed,true,null);
        long time=now();
        String issue=!taking() && time<nextTake?"Waiting for inventory":take.status(time);
        boolean ready=!taking() && time>=nextTake && take.count()>0;
        String status=taking()?tr(issue)+" · "+take.remaining():
                issue.isEmpty()?tr("Ready to move")+" · "+take.ready():tr(issue);
        String hint=take.name+"\n"+status;
        int bw=Math.min(150,Math.max(96,w/2));
        hit("take.status",hint,x+5,bottom-36,w-bw-10,32,null);
        label(status,x+9,bottom-36,Math.max(1,w-bw-18),32,taking()?GOLD:issue.isEmpty()?GREEN:WARNING,true);
        jugButton("take.action",tr("Take out"),hint,x+w-bw-5,bottom-36,bw,ready,()->startTake(1));
        drawQueue(x,bottom+6,ready?this::startTake:null,take.count());
        if (dropdown) {
            p.body.hideSearch();
            destinations(l.x,l.y,l.w,l.h,x,pickingSource?l.bottom-58:y+62,w);
        }
    }

    private void takeCard(boolean from,CookTargets.Node node,int x,int y,int w) {
        String key=from?"take.source":"take.dest",role=tr(from?"Source inventory":"Current Container");
        String name=node==null?tr("Unavailable"):node==targets.main?tr("Inventory"):node.name;
        String tip=role+" · "+name+(node==null?"":"  #"+node.id);
        Runnable open=()->openTakePicker(from);
        boolean hot=hit(key,tip,x,y,w,58,taking()?null:open);
        p.panel(x,y,w,58,true);
        int left=x+9;
        if (w>=228) {
            p.icon((short)(node==null?0:node.icon),node==null?"backpack":node.base,x+8,y+8,40);
            left=x+56;
        }
        int bx=x+w-126,end=w<228?x+w-7:bx-4;
        label(name,left,y+3,end-left,26,hot&&!taking()?HOVER:node==null?WARNING:CREAM,true);
        p.small(role,left,y+29,end-left,24,GOLD,false,false);
        if (w<228) return;
        if (!taking()) button(key+".button",tr("Select"),tip,bx,y+17,120,24,open);
        else {
            p.action(key+".button",bx,y+17,120,24,false,false);
            p.label(tr("Select"),bx+4,y+17,112,24,0x948778,false,true,true);
        }
    }

    private void takePage(CookLayout l,CookTargets.Node source) {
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
        y=Math.max(l.bookY,y+64);
        int n=take.results.size(),stride=Math.max(42,2*p.size()+12);
        int count=Math.min(Math.max(1,n),Math.max(1,(l.takeY()-y-48)/stride));
        int height=40+stride*count;
        p.panel(x,y,w,height,false);
        String header=tr("From")+" · "+(source==null?tr("Unavailable"):source==targets.main?tr("Inventory"):source.name);
        boolean hover=hit("take.source.link",header+"\n"+tr("Select a source"),x+5,y+4,w-10,30,
                taking()?null:()->openTakePicker(true));
        label(header,x+12,y+4,w-65,30,hover?HOVER:GOLD,true);
        p.small("× "+n,x+w-53,y+4,41,30,GOLD,true,true);
        y+=34;
        int first=start("take.results",n,x+6,y,w-12,stride*count,stride);
        if (n==0) label(tr(take.status(now())),x+12,y,w-24,stride,WARNING,false);
        for (int i=first;i<Math.min(n,first+count);i++) {
            InventoryMetaItem item=take.results.get(i);
            CookTargets.Node owner=targets.nodes.get(targets.parents.get(item.getId()));
            String place=owner==targets.main?tr("Inventory"):owner.name;
            int ry=y+(i-first)*stride,iw=w-(n>count?24:12);
            String name=item.getDisplayName(),ql=String.format(Locale.ROOT,"QL %.2f",item.getQuality());
            String reason=take.rejection(targets,item);
            String hint=name+" · "+ql+"\n"+place+"  #"+owner.id+(reason.isEmpty()?"":"\n"+tr(reason));
            hit("take.item."+item.getId(),hint,x+6,ry,iw,stride,null);
            p.fill(x+6,ry,iw,stride-1,i%2==0?0x29231b:0x211c17);
            p.icon(item.getType(),item.getBaseName(),x+12,ry+(stride-26)/2,26);
            label(name,x+44,ry+1,iw-46,stride/2,reason.isEmpty()?CREAM:WARNING,true);
            p.small(place,x+44,ry+stride/2,Math.max(1,iw-112),stride/2-1,GOLD,false,false);
            p.small(ql,x+iw-68,ry+stride/2,66,stride/2-1,CREAM,false,true);
        }
    }

    private void kitchen(CookLayout l) {
        int limit=queueLimit();
        if (bar==null || bar.count!=limit || bar.width!=l.zoneW) bar=new CookQueueBar(limit,l.zoneW);
        CookJug active=measurement();
        int reserve=active!=null?2*row+82:station.ingredient>=0?138:recipes.paired()?90:58;
        int top=l.selectorY,bottom=Math.min(l.upperBottom,l.bottom-reserve-bar.height-12);
        int available=bottom-top;
        cookQueueY=bottom+6;
        if(station.potIndex>=0) inventoryPanel(false,active,l.potX,bottom,l.zoneW,available);
        else receiver(l.potX,top,l.zoneW,bottom);
        if (recipes.paired()) {
            inputCard(0,l.potX,l.bottom,l.zoneW);
            inputCard(1,l.heatX,l.bottom,l.zoneW);
            return;
        }
        if(station.heaterIndex>=0) inventoryPanel(true,null,l.heatX,bottom,l.zoneW,available);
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
        for(int i=0,offset=0;i<recipes.currentLines.size();i++) {
            if(station.line(i).zone!=CookRecipes.Zone.TOOL)continue;
            choiceCard(i,station.line(i),l.heatX,l.bottom-58-offset,l.zoneW,58);
            offset+=62;
        }
    }

    private void drawQueue(int left,int top,IntConsumer action,int free) {
        int used=take==null?output.queued():take.remaining();
        String title=tr(take==null?"Cooking queue":"Take out queue")+" · "+used+" / "+bar.count;
        long now=System.nanoTime();
        for (int i=0;i<bar.count;i++) {
            int x=left+bar.left(i),y=top+bar.top(i);
            CookPair job=take==null?output.at(i):null;
            String tip=title;
            if (job!=null) tip+="\n"+(i==0?progress(job):tr("Queued")+" · "+job.recipe.getName());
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
            if (recipes.singleTarget() && source!=null)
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
        boolean hot=hit("receiver.select",full?name+" · "+tr("Output full"):name,x,y,w,58,locked?null:()->dropdown=true);
        p.panel(x,y,w,58,true);
        p.icon((short)(node==null?0:node.icon),node==null?"backpack":node.base,x+8,y+8,40);
        int bx=x+w-126,controlsY=y+17,rememberX=bx-28,textW=rememberX-x-62;
        label(name,x+56,y+3,Math.max(1,textW),26,hot?HOVER:CREAM,true);
        String detail=tr(recipes.paired()?"Output":"Current Container");
        if (full) {
            detail=tr("Full");
            if (node!=null && !node.closed && node.bin==CookRules.Bin.OTHER && distribution(id)==null)
                detail+=" · "+station.capacity(id)+"/100";
        }
        p.small(detail,x+56,y+29,Math.max(1,textW),24,full?ERROR:GOLD,full,false);
        short recipeId=recipes.current().getRecipeId();
        // The inventory header can acquire its real ID after login. Store
        // the logical inventory, independent of the current header ID.
        long choice=id==targets.main.id?CookTargets.MAIN:id;
        boolean over=hit("receiver.remember",tr(CookText.pinHint("container")),rememberX,controlsY,24,24,()->{
            receivers.put(recipeId,choice);
            targets.choices.pins.toggle(slot,choice);
        });
        p.pin(rememberX,controlsY,locked,over);
        if(locked) {
            p.action("receiver.button",bx,controlsY,120,24,false,false);
            p.label(tr("Select"),bx+4,controlsY,112,24,0x948778,false,true,true);
        }else button("receiver.button",tr("Select"),name,bx,controlsY,120,24,()->dropdown=true);
        int stride=Math.max(21,p.size()+6),available=bottom-y-68;
        boolean paired=recipes.paired();
        CookDistribution mode=distribution(id);
        CookInventory state=tables.computeIfAbsent("receiver.inventory"+id,k->new CookInventory());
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
        if (goal!=null) title=goal.getName();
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
                boolean hot=hit("recipe"+id,r.getName(),rx,ry,rw,stride,()->{
                    preview=id;
                    scroll.remove("details");
                });
                p.fill(rx,ry,rw,stride-1,chosen?0x285c35:hot?0x4c3a21:i%2==0?0x29231b:0x211c17);
                favoriteStar(r,rx+indent,ry+(stride-24)/2);
                p.recipeIcon(r,rx+27+indent,ry+(stride-22)/2,22);
                label(r.getName(),rx+55+indent,ry,Math.max(1,rw-59-indent),stride,hot?HOVER:CREAM,chosen);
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
        recipes.pin(recipes.forCooking(live));resetSteps();
        scroll.keySet().removeIf(k->!k.equals("catalog"));chooser=false;nextItems=0;
    }

    // Keep visual row positions independent of the recipe indices used by nested steps.
    private static final class BookRow {
        final int index;
        final String toggle, text, summary;
        BookRow(int index,String toggle,String text,String summary) {
            this.index=index; this.toggle=toggle; this.text=text; this.summary=summary;
        }
    }

    private void requirement(List<BookRow> rows,String key,List<CookRecipes.Line> lines,CookRecipes.Zone zone,int width) {
        List<String> types=CookRecipes.requirementTypes(lines,zone);
        if(types.isEmpty())return;
        String last=types.remove(types.size()-1);
        String value=tr("Any")+" "+(types.isEmpty()?"":String.join(", ",types)+" "+tr("or")+" ")+last;
        String label=tr(zone==CookRecipes.Zone.COOKER?"Heaters":"Containers").toUpperCase(Locale.ROOT)+": "+value;
        rows.add(new BookRow(-1,null,label,label));
    }
    private int page(String key,Recipe recipe,List<CookRecipes.Line> lines,int x,int y,int w,int h,boolean main) {
        boolean endMeasure=main && recipe==recipes.current() && (measuring!=null || station.ingredient>=0);
        hit("name"+key,endMeasure?tr("Back"):recipe.getName()+" · "+CookRecipes.skill(recipe),
                x+6,y+5,w-12,27,endMeasure?this::leaveAdd:null);
        boolean stacked=!main&&w<330;
        int top=y+(main?4:stacked?104:68);
        int inner=y+h-7-top;
        List<BookRow> rows=new ArrayList<>();
        String section=key+"/"+recipe.getRecipeId();
        requirement(rows,section,lines,CookRecipes.Zone.COOKER,w-54);
        requirement(rows,section,lines,CookRecipes.Zone.CONTAINER,w-54);
        if(!main)for(CookRecipes.Line line:lines)if(line.zone==CookRecipes.Zone.TOOL)
            rows.add(new BookRow(-1,null,tr("Tool")+" · "+line.name,line.name));
        List<BookRow> required=new ArrayList<>(),optional=new ArrayList<>();
        Set<Integer> groups=new HashSet<>();
        int requiredCount=0;
        for (int i=0;i<lines.size();i++) {
            CookRecipes.Line line=lines.get(i);
            BookRow entry=new BookRow(i,null,null,null);
            if (line.zone!=CookRecipes.Zone.INGREDIENT) continue;
            List<BookRow> sectionRows=line.optional()?optional:required;
            if (line.alternatives()) {
                if (groups.add(line.group)) {
                    String heading=line.choiceHeading!=null?line.choiceHeading:line.repeatable()?"One or more items of any type from below":line.role;
                    sectionRows.add(new BookRow(-2-line.group,null,tr(heading),line.role));
                    if (!line.optional()) requiredCount++;
                }
            } else if (!line.optional()) requiredCount++;
            sectionRows.add(entry);
        }
        if (!required.isEmpty()) {
            String toggle=section+"/Ingredients";
            rows.add(new BookRow(-1,toggle,tr("Ingredients"),Integer.toString(requiredCount)));
            if (!collapsed.contains(toggle)) rows.addAll(required);
        }
        if (!optional.isEmpty()) rows.add(new BookRow(-1,null,tr("Optional"),tr("Optional")));
        rows.addAll(optional);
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
            p.heading(recipe.getName(),textX,y+12,Math.max(1,textW),24,GOLD,false);
            p.small(CookRecipes.skill(recipe),textX,y+36,Math.max(1,textW),20,CREAM,false,false);
            if(CookDanky.reference(recipe) && required.isEmpty() && optional.isEmpty())
                label(tr("Incomplete recipe"),buttonX,y+(stacked?64:18),buttonW,32,WARNING,true);
            else button("preview.select",tr("Select recipe"),recipe.getName(),buttonX,y+(stacked?64:18),buttonW,32,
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
                if (entry.index<=-2) {
                    boolean met=main && composition!=null && composition.groupMet.contains(-2-entry.index);
                    boolean excess=main && composition!=null && composition.groupExcess.contains(-2-entry.index);
                    p.fill(ix,iy,iw,row-1,excess?0x632820:met?0x2a4926:0x362814);
                    hit(key+".group"+i,entry.text,ix,iy,iw,row,null);
                    label(entry.text,ix+5,iy,iw-10,row,excess?ERROR:met?GREEN:GOLD,true);
                } else if (entry.toggle==null) {
                    hit(key+".text"+i,entry.summary,ix,iy,iw,row,null);
                    boolean optionalHeading=entry.text.equals(tr("Optional"));
                    if(optionalHeading)p.fill(ix,iy,iw,row-1,0x362814);
                    if(optionalHeading)p.label(entry.text,ix+5,iy,iw-10,row,GOLD,true,false,true);
                    else p.small(entry.text,ix+5,iy,iw-10,row,GOLD,true,false);
                } else {
                    boolean ingredients=entry.toggle.endsWith("/Ingredients");
                    Set<String> state=ingredients?collapsed:openRequirements;
                    boolean open=ingredients!=state.contains(entry.toggle);
                    boolean hover=hit(entry.toggle,entry.summary,ix,iy,iw,row,()->{
                        if (!state.add(entry.toggle)) state.remove(entry.toggle);
                    });
                    p.fill(ix,iy,iw,row-1,hover?0x53432a:0x29231b);
                    p.arrow(ix+6,iy+(row-10)/2,open,hover?HOVER:CREAM);
                    int titleW=Math.min(p.dataWidth(entry.text,true)+6,iw-23);
                    label(entry.text,ix+20,iy,titleW,row,hover?HOVER:CREAM,true);
                    if ((!open || ingredients) && iw-30-titleW>25)
                        label(entry.summary,ix+25+titleW,iy,iw-30-titleW,row,GOLD,false);
                }
                continue;
            }
            final int idx=entry.index;
            CookRecipes.Line line=lines.get(idx);
            int iconSize=18;
            if (line.alternatives()) {ix+=iconSize;iw-=iconSize;}
            CookContents.Portion part=main && composition!=null?composition.portions.get(line):null;
            String bookName=line.name;
            if(line.pieces>1)bookName+=" ×"+line.pieces;
            if(line.ratio>0)bookName+=" · "+line.ratio+"%";
            if (part!=null && !part.range().isEmpty()) bookName+=" · "+part.range();
            boolean picked=main && (station.ingredient==idx || measuring!=null && liquidIndex==idx ||
                    station.potIndex<0 && recipes.selected==idx);
            String quantity=part==null || part.count==0?"":part.bulk?tr("1 unit"):part.amount();
            String hint=line.tip(bookName+(line.link==null?"":" → "+line.link.getName())+
                    (quantity.isEmpty()?"":" · "+quantity));
            boolean hot=hit(key+i,hint,ix,iy,iw,row,main?()->{
                if (line.link!=null) { recipes.chooseStep(idx);resetSteps(); }
                else if (part!=null || line.zone==CookRecipes.Zone.INGREDIENT) openIngredient(idx);
                else recipes.chooseStep(idx);
            }:null);
            boolean valid=part!=null && part.count>0 && !part.invalid;
            boolean wrong=part!=null && part.invalid;
            p.fill(ix,iy,iw,row-1,wrong?0x632820:valid?0x304624:hot?0x53432a:i%2==0?0x29231b:0x211c17);
            if (picked) p.fill(ix,iy,3,row-1,GOLD);
            int right=ix+iw-2;
            if (main && !recipes.paired()) {
                right-=48;
                boolean canAdd=!station.sources(line).isEmpty() && (station.potIndex<0 || part==null || !composition.finished &&
                        (!composition.occupied(line) || part.liquid || line.repeatable() || station.potIndex>=0 &&
                         !station.pinned(station.potIndex) && station.equipment(CookRecipes.Zone.CONTAINER).size()>1));
                CookDistribution stack=station.potIndex<0?distribution(composition.vessel):null;
                if (canAdd && stack!=null && line.zone==CookRecipes.Zone.INGREDIENT) {
                    CookChoices.Option chosen=station.item(idx);
                    if (chosen!=null && stack.forAdd(targets,targets.items.get(chosen.id)).isEmpty()) {
                        canAdd=false;
                        hint=tr("Distribution complete");
                    }
                }
                compactButton(key+".add"+idx,tr("Add"),hint,right,iy+(row-24)/2,46,canAdd,()->openIngredient(idx));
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
            if (line.link!=null) { right-=16; p.arrow(right+2,iy+(row-10)/2,false,GOLD); }
            p.icon(line.icon,line.name,ix+5,iy+(row-iconSize)/2,iconSize);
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
        if (recipes.paired()) {
            openSupply(station.line(index),station.key(index),index==0?layout.potX:layout.heatX,layout.bottom-58,layout.zoneW);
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

    private void resetSteps() {
        nextItems=0;
        scroll.keySet().removeIf(k->k.startsWith("zone") || k.startsWith("book") || k.startsWith("contents"));
        supplyLine=null;
        measuring=null; station.reset();
        output.arm(false,targets);
        directIngredient=-1;
        targets.choices.leaveStep();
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
        if (measuring==null || recipes.current()==null || liquidIndex>=recipes.currentLines.size()) return null;
        CookRecipes.Line line=recipes.currentLines.get(liquidIndex);
        if (!measuring.equals(CookJug.slot(recipes.current(),liquidIndex,line))) return null;
        return new CookJug(recipes,targets,liquidIndex,station.potIndex,exact?exactReceiver:-1);
    }

    private List<CookChoices.Option> options(CookRecipes.Line line) {
        if (recipes.paired()) return station.sources(line);
        if (line.zone==CookRecipes.Zone.INGREDIENT && CookJug.liquid(recipes.current(),line)) {
            int v=CookJug.vessel(recipes,targets,station.potIndex);
            long dest=v<0?0:CookJug.selected(recipes.current(),v,recipes.currentLines.get(v),targets);
            return CookJug.sources(targets,line,dest,exact?exactReceiver:-1);
        }
        if (line.zone==CookRecipes.Zone.INGREDIENT) return station.sources(line);
        return targets.choices.list(targets,line);
    }

    private static int liquidDrop(CookJug m,String from,String to) {
        if (m==null || from==null) return 0;
        boolean toJug=JUG_ROW.equals(to) || ("select."+CookJug.JUG).equals(to);
        boolean toPot=POT_ROW.equals(to) || ("select."+m.container).equals(to);
        if (SOURCE_ROW.equals(from) || ("select."+m.ingredient).equals(from)) {
            if (toJug && m.canFill) return FILL;
            if (toPot && m.canPourDirect) return SOURCE_TO_POT;
        } else if (JUG_ROW.equals(from) || ("select."+CookJug.JUG).equals(from)) {
            if (toPot && m.canPour) return POUR;
            if (SOURCE_ROW.equals(to) && m.jugToSource>0) return JUG_TO_SOURCE;
        } else if (POT_ROW.equals(from) && m.potLiquid>0) {
            if (toJug && m.canFillFromPot) return POT_TO_JUG;
            if (SOURCE_ROW.equals(to) && m.sourceTarget>0) return POT_TO_SOURCE;
        }
        return 0;
    }

    private String liquidPreview(CookJug m,String target) {
        if (exact) return "";
        int op=liquidDrop(gesture,origin,target);
        if (op==0 || !gesture.same(m)) return "";
        int amount=op==FILL || op==SOURCE_TO_POT?m.inSource:
                op==POT_TO_JUG || op==POT_TO_SOURCE?m.potRowGrams:m.inJug;
        String name;
        if (op==FILL || op==POT_TO_JUG) {
            amount=Math.min(amount,CookJug.GRAMS[m.setting]-m.inJug);
            name=CookJug.TOOL.name;
        } else if (op==POT_TO_SOURCE || op==JUG_TO_SOURCE) {
            CookTargets.Node node=targets.nodes.get(op==POT_TO_SOURCE?m.sourceTarget:m.jugToSource);
            if (node==null) return "";
            name=node.name;
        } else name=m.destName;
        return amount+" g → "+name;
    }

    private void jugAction(CookJug shown,int operation) {
        if (shown==null || chooser || dropdown || supplyLine!=null || dosing() || exact && operation!=GROUND) return;
        targets.refresh(hud,highRes);
        CookJug live=measurement();
        if (!shown.same(live)) return;
        if (operation==SOURCE_TO_POT && live.canPourDirect) {
            transfer.move(live.dest,live.source);
            targets.liquidSources.put(live.sourceKey,live.sourceOwner);
        } else if (operation==POT_TO_SOURCE && live.sourceTarget>0 && live.potLiquid>0) {
            transfer.move(live.sourceTarget,live.potLiquid);
        } else if (live.jug<=0) return;
        else if ((operation==FILL && live.canFill) || (operation==POT_TO_JUG && live.canFillFromPot)) {
            transfer.move(live.jug,operation==FILL?live.source:live.potLiquid);
            live.rememberFill(targets,operation==POT_TO_JUG);
            if (operation==FILL) targets.liquidSources.put(live.sourceKey,live.sourceOwner);
        } else if (operation==POUR && live.canPour) transfer.move(live.dest,live.contents);
        else if (operation==JUG_TO_SOURCE && live.jugToSource>0) transfer.move(live.jugToSource,live.contents);
        else if (operation==RETURN && live.returnTo>0) transfer.move(live.returnTo,live.contents);
        else if (operation==GROUND && live.canDiscard) {
            // WU's "Pour / On ground" targets only the contained liquid, never the jug.
            hud.sendAction(com.wurmonline.shared.constants.PlayerAction.DROP,live.contents);
        } else if (operation>=0 && operation<CookJug.GRAMS.length && live.empty) {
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
        int left=x+6,side=Math.min(62,w/6),weightW=Math.min(76,w/5),weightX=x+w-5-weightW;
        int damageX=weightX-side,qlX=damageX-side;
        p.fill(x+3,y+3,w-6,middle-y-3,0x211810);
        int lineH=h-h/2-3;
        String preview=hover?liquidPreview(m,key):"";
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
            jugButton(keys[i],titles[i],tip,x,y,width,enabled[i],()->jugAction(m,command));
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
        });
    }

    private String exactProblem(CookJug m,long dest,int amount) {
        if (output.busy() || station.pending() || taking()) return "Waiting for inventory";
        return CookExact.problem(targets,m,dest,amount);
    }
    private void startExact(CookJug shown,long dest,int amount) {
        if (!exact || dosing() || chooser || dropdown || supplyLine!=null || amount!=p.body.volume.sync()) return;
        refreshStation();
        CookJug m=measurement();
        if (!shown.same(m) || exactTarget(m)!=dest || !exactProblem(m,dest,amount).isEmpty()) return;
        dosing=new CookExact(hud,targets,m,dest,amount);
        if (dosing.connection==null || !dosing.connection.isLoggedIn()) {
            dosing.result="No server confirmation";return;
        }
        dosing.adjust(hud,m,now());
    }

    private void exactControls(CookJug m,int x,int y,int w) {
        long dest=exactTarget(m);
        int amount=p.body.volume.sync();
        boolean busy=dosing();
        if (!busy && dosing!=null && (dosing.total!=amount || dosing.dest!=dest || dosing.start.jug!=m.jug)) dosing=null;
        String receiver=receiverLabel(dest);
        boolean over=hit("jug.destination",receiver,x,y,w,32,busy?null:()->chooseExactReceiver(m,x,y,w)) && !busy;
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
                if (!exact) hit(JUG_ROW,tr("Drop liquid here"),ax,ay,artSize,artSize,null);
            }
        }
        if (inventory>0) liquidInventory(m,tools,x,y-inventory,w,inventory-5);
        p.panel(x,y,w,height,false);
        x+=6; y+=6; w-=12;
        choiceCard(tools?CookJug.JUG:m.ingredient,tools?CookJug.TOOL:m.line,x,y,w,58);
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
        foldedSources.clear();
        scroll.remove("sources");
    }

    private CookChoices.Option selectedSupply(String slot,List<CookChoices.Option> rows) {
        if (exact && slot.equals(measuring)) return CookJug.pick(targets,targets.choices.jugSlot(slot),station.line(liquidIndex),rows);
        return recipes.paired()?targets.choices.picked(slot,rows,targets):targets.choices.ingredient(slot,rows,targets);
    }

    private void choiceCard(int index,CookRecipes.Line line,int x,int y,int w,int h) {
        CookChoices choices=targets.choices;
        String slot=CookJug.slot(recipes.current(),index,line);
        boolean equipment=line.zone==CookRecipes.Zone.CONTAINER || line.zone==CookRecipes.Zone.COOKER;
        List<CookChoices.Option> options=equipment?station.equipment(line.zone):options(line);
        boolean ingredient=line.zone==CookRecipes.Zone.INGREDIENT;
        CookChoices.Option item=ingredient?selectedSupply(slot,options):choices.current(slot,equipment?choices.list(targets,line):options);
        boolean autoPick=ingredient && item!=null && choices.automatic(exact && slot.equals(measuring)?choices.jugSlot(slot):slot,
                targets.parents.getOrDefault(item.id,targets.main.id));
        String main=tr("Inventory");
        boolean filletTool=line.zone==CookRecipes.Zone.TOOL && CookPreparations.local(recipes.current());
        String name=(equipment || filletTool) && item!=null?item.name:line.name;
        if (equipment && item!=null && (!item.external || !targets.nodes.get(item.id).closed)) {
            String counted=name+" "+station.capacity(item.id)+"/100";
            if (p.dataWidth(counted,true)<=w-215) name=counted;
        }
        String key="select."+index;
        boolean remember=!ingredient;
        long pin=remember?choices.pins.get(slot):0;
        boolean locked=pin>0;
        int half=h/2;
        String info=item==null?tr(locked || options.isEmpty()?"Unavailable":"Select a source"):item.details(strings,locale);
        String autoLabel="(AUTO-PICK)";
        int autoWidth=autoPick?p.dataWidth(autoLabel,true):0;
        String tip=line.tip(options.isEmpty()?tr(line.zone==CookRecipes.Zone.COOKER?"No heater in reach":"No required item in your inventory"):
                (autoPick?autoLabel+" ":"")+(item==null?name:item.name)+" · "+info);
        Runnable open=()->{
            if (locked) return;
            if (ingredient) {
                if (!recipes.paired()) openIngredient(index);
                openSupply(line,slot,x,y,w);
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
        p.panel(x,y,w,h,true);
        if (measuring!=null && line.zone==CookRecipes.Zone.CONTAINER && index==CookJug.vessel(recipes,targets,station.potIndex))
            p.fill(x+1,y+1,3,h-2,GOLD);
        boolean compact=h<54 || w<190+autoWidth;
        int left=x+7,right=x+w-6;
        if (!compact && w>=290) {
            int side=Math.min(40,h-10);
            p.icon(ingredient && item!=null?item.icon:line.icon,item==null?line.name:ingredient?targets.items.get(item.id).getBaseName():line.name,x+6,y+(h-side)/2,side);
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
            boolean over=hit("remember."+index+"."+id,tr(CookText.pinHint(type)),end-24,by,24,24,()->{
                choices.remember(slot,id);
                if (line.zone==CookRecipes.Zone.CONTAINER) station.distribute=false;
            });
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
        p.small(info,left,y+half-1,Math.max(1,infoW),half,options.isEmpty()?0xb7aa94:0xead4ae,false,false);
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

    private void addItem(String slot,long source,long receiver) {
        refreshStation();
        int i=station.ingredient;
        if (output.busy() || i<0 || !station.key(i).equals(slot) || station.receiving()!=receiver) return;
        long destination=addDestination(receiver,source);
        if (!station.blocker(source,destination).isEmpty()) return;
        CookRecipes.Line line=station.line(i);
        if (CookJug.liquid(recipes.current(),line)) return;
        for (CookChoices.Option option:station.sources(line)) if (option.id==source) {
            long owner=targets.parents.get(source);
            if (!targets.choices.automatic(slot,owner)) targets.choices.chooseSupply(slot,owner,option);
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
        if (output.stopping()) return tr("Queued")+" · "+pair.recipe.getName();
        return tr(pair.progress())+pair.ingredient()+" · "+pair.recipe.getName();
    }

    private CookPair.Space space(CookContents live,long tool) {
        if (!recipes.paired() && !recipes.singleTarget() && !targets.bulk(live.targetItem)) return null;
        return new CookPair.Space(targets,recipes.current(),live.vessel,distribution(live.vessel),
                recipes.paired(),tool,live.targetItem);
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
            cookButton(recipe,owner,target,tool,ready?recipe.getName():reason,x+w-bw,y,bw,ready);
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
                label(tr("Delivered")+" · "+recipe.getName(),x+4,y,w-8,32,GREEN,true);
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
                !composition.problems.isEmpty()?composition.problems.get(0):tool<0?tr("Tool")+" · "+tr("Unavailable"):
                space==null && target>0 && !targets.carried(target)?tr("Move to inventory"):tr("Unavailable");
        String hint=composition.problems.isEmpty()?status:String.join("\n",composition.problems);
        int bw=Math.min(150,w/2);
        hit("contents.status",hint,x,y,w-bw,32,null);
        label(status,x+4,y,w-bw-7,32,ready?GREEN:WARNING,true);
        cookButton(recipe,owner,target,tool,ready?recipe.getName():hint,x+w-bw,y,bw,ready);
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
                !paired && tool>0 && !targets.carried(tool) || station.pending() || station.heaterIndex>=0) return false;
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
        boolean multi=station.potIndex>=0 && !station.pinned(station.potIndex) &&
                targets.choices.list(targets,station.line(station.potIndex)).size()>1;
        int height=110+(multi?28:0),y=bottom-height;
        p.panel(x,y,w,height,false);
        x+=6;y+=6;w-=12;
        choiceCard(i,line,x,y,w,58);
        y+=62;
        if (multi) {
            String hint=tr("Distribute evenly")+" · "+station.availableCount();
            boolean hot=hit("add.distribute",hint,x,y,w,26,()->station.distribute=!station.distribute);
            p.pin(x,y+1,station.distribute,hot);
            label(hint,x+30,y,w-32,26,hot?HOVER:CREAM,false);
            y+=28;
        }
        long receiver=station.receiving(),dest=addDestination(receiver,source);
        String reason=tr(output.busy()?"Waiting for inventory":source>0 && dest==0 && addStack(receiver)!=null?
                "Distribution complete":station.blocker(source,dest));
        InventoryMetaItem real=targets.items.get(source);
        boolean pile=real!=null && CookIngredientFilter.pile(real.getBaseName());
        String amount=real==null?"":targets.bulk(source)?tr("1 unit"):(pile?tr("Whole pile")+" · ":"")+CookJug.grams(real)+" g";
        String info=reason.isEmpty()?amount:reason;
        int bw=Math.min(155,w/2);
        label(info,x+4,y,w-bw-8,32,pile?GOLD:CREAM,false);
        String label=tr(station.potIndex<0?"Add ingredient":"Add");
        CookTargets.Node node=targets.nodes.get(dest);
        if (station.potIndex>=0 && node!=null) label+=" → "+node.base;
        String tip=info+(node==null?"":" → "+node.label());
        jugButton("add.item",label,tip,x+w-bw,y,bw,reason.isEmpty(),()->addItem(slot,source,receiver));
    }

    private void inventoryPanel(boolean heater,CookJug active,int x,int bottom,int w,int available) {
        int index=heater?station.heaterIndex:station.potIndex;
        if(index<0)return;
        long id=station.selected(index);
        CookTargets.Node node=targets.nodes.get(id);
        int top=bottom-available;
        choiceCard(index,station.line(index),x,top,w,58);
        if(id<=0||available<150)return;
        String key=heater?"heater.inventory":POT_ROW;
        int stride=Math.max(21,p.size()+6);
        CookInventory state=tables.computeIfAbsent(key+id,k->new CookInventory());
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
        boolean closed=heater && node!=null && node.closed;
        inventoryTable(key,id,innerX,y+3,innerW,count*stride+29,closed,heater,active);
        y+=count*stride+32;
        if(!heater)vesselFooter(innerX,y,innerW);
        else {
            String text=node==null?"":node.lit==null?node.name:tr(node.lit?"Lit":"Not Lit");
            label(text,innerX+4,y,innerW/2-5,32,node!=null&&Boolean.TRUE.equals(node.lit)?GREEN:CREAM,true);
            if(closed)button("heater.open",tr("Open inventory"),text,innerX+innerW/2,y,innerW-innerW/2,32,()->hud.sendAction(PlayerAction.OPEN,id));
            else if(node!=null&&Boolean.FALSE.equals(node.lit))button("heater.light",tr("Light fire"),node.name,
                    innerX+innerW/2,y,innerW-innerW/2,32,()->hud.popupRequested(mouseX,mouseY,node.name,id));
            else {
                int products=CookSausage.inHeater(recipes,targets,id);
                String caption=products>0?recipes.current().getName()+" × "+products:tr("Drop container here");
                label(caption,innerX+innerW/2,y,innerW-innerW/2,32,products>0?GREEN:GOLD,false);
            }
        }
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
            if(j==0)p.label(labels[j],columns[j]+2,y,captionW,header,hot?HOVER:GOLD,true,false,true);
            else p.captionRight(labels[j],columns[j]+2,y,captionW,header,hot?HOVER:GOLD);
            int ax=columns[j+1]-10;
            if(state.sort==j)p.sortArrow(ax,y+12,state.descending,GOLD);
            else {p.sortArrow(ax,y+8,false,0x8e795d);p.sortArrow(ax,y+16,true,0x8e795d);}
        }
        if(qx-x>116)p.body.tableSearch(key+id,x+47,y+2,Math.min(80,qx-x-64),q->{state.query=q;scroll.remove(key+".rows"+id);});
        y+=header;
        hit(key,closed?tr("Open inventory"):tr("Inventory"),x,y,w,count*stride,
                closed?()->hud.sendAction(PlayerAction.OPEN,id):null);
        int first=start(key+".rows"+id,rows.size(),x,y,w,count*stride,stride);
        if(rows.isEmpty())label(tr(closed?"Open inventory":"Empty"),x+4,y,w-8,stride,CREAM,false);
        for(int i=first;i<Math.min(rows.size(),first+count);i++) {
            CookInventory.Row row=rows.get(i);InventoryMetaItem item=row.item;
            int ry=y+(i-first)*stride,indent=Math.min(row.depth*16,Math.max(0,qx-x-90));
            long itemId=item==null?0:item.getId();
            boolean liquid=active!=null && itemId==active.potLiquid;
            boolean wrong=!heater && composition!=null && item!=null && composition.invalid(itemId) &&
                    Objects.equals(targets.parents.get(itemId),id);
            boolean selected=item!=null && state.selected==itemId;
            boolean sausage=key.equals("heater.inventory") && item!=null && CookSausage.recipe(recipes.current())
                    && recipes.matchesResult(item) && Objects.equals(targets.parents.get(itemId),id);
            boolean used=!heater || sausage || key.equals("receiver.inventory") &&
                    (itemId>0 && (itemId==composition.activeItem || itemId==composition.targetItem));
            int color=wrong?WARNING:used?GREEN:CREAM;
            p.fill(x,ry,right-x,stride-1,selected?0x594025:wrong?0x632820:used?0x2d4123:0x29231b);
            String rowKey=liquid?key:item==null?"inventory.group."+key+row.key:"inventory.item."+key+itemId;
            String tip=row.name+(item==null?"":" / "+CookJug.grams(item)+" g");
            hit(rowKey,tip,x,ry,right-x,stride,()->{if(item!=null)state.selected=itemId;else state.toggle(row.key);});
            Hit target=hits.get(hits.size()-1);target.itemId=itemId;
            if(item!=null)target.activate=()->{
                if (take!=null) {
                    CookTargets.Node node=targets.nodes.get(itemId);
                    if (node!=null) chooseTakeInventory(false,node);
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
            int nameWidth=Math.max(1,qx-nameX-(remove?22:3));
            if(!liquid && item!=null && !CookMeat.species(item).isEmpty() && p.dataWidth(name,false)>nameWidth)
                name=CookMeat.shortName(item,name);
            label(name,nameX,ry,nameWidth,stride,color,false);
            if(remove) {
                boolean hot=hit("remove."+itemId,tr("Return"),qx-21,ry,21,stride,()->takeOut(id,itemId));
                p.label("×",qx-21,ry,21,stride,hot?HOVER:GOLD,true,true,false);
            }
            if(item==null) {
                if (key.equals("receiver.inventory") && (recipes.paired() || recipes.singleTarget())
                        && CookRules.storage(row.icon,row.base))
                    distributionToggle(id,row,qx,ry,right-qx,stride);
                continue;
            }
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
        CookTargets.Node node=targets.nodes.get(floating);
        String name=node==null?tr("Inventory"):node.name;
        hit("floating.header",name,floatX,floatY,width-32,30,null);
        label(name,floatX+8,floatY+2,width-46,26,GOLD,true);
        button("floating.close","×",tr("Close"),floatX+width-30,floatY+3,26,24,()->floating=Long.MIN_VALUE);
        inventoryTable("floating",floating,floatX+5,floatY+34,width-10,height-40,false,true,null);
    }
    private void vesselFooter(int x,int y,int w) {
        long pot=station.vessel(),heater=station.heater();
        boolean inside=heater>0 && targets.inside(pot,heater);
        boolean ready=composition.problems.isEmpty() && !composition.finished;
        boolean manual=ready && station.heaterIndex<0 && CookDanky.reference(recipes.current());
        String status=composition.finished?recipes.current().getName():manual?tr("Finish in game to learn"):ready?tr("Ingredients ready"):
                tr("Issues")+" · "+composition.problems.size();
        int statusColor=composition.problems.isEmpty()?GREEN:0xffb18a;
        if (station.heaterIndex<0 && !manual) {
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

    private static final class SupplyRow {
        final CookTargets.Node owner;
        final CookChoices.Option item;
        final int count;
        SupplyRow(CookTargets.Node owner,CookChoices.Option item,int count) {
            this.owner=owner;
            this.item=item;
            this.count=count;
        }
    }

    /** The disclosure glyph only changes visibility. The adjacent row selects the source. */
    private void ingredients(int x,int y,int w,int h) {
        CookChoices choices=targets.choices;
        List<CookChoices.Option> options=options(supplyLine);
        CookChoices.Option selected=selectedSupply(supplySlot,options);
        Map<Long,List<CookChoices.Option>> groups=new LinkedHashMap<>();
        for (CookChoices.Option item:options) {
            Long owner=targets.parents.get(item.id);
            if (owner!=null && targets.nodes.containsKey(owner))
                groups.computeIfAbsent(owner,k->new ArrayList<>()).add(item);
        }
        List<SupplyRow> entries=new ArrayList<>();
        for (Map.Entry<Long,List<CookChoices.Option>> group:groups.entrySet()) {
            CookTargets.Node owner=targets.nodes.get(group.getKey());
            entries.add(new SupplyRow(owner,null,group.getValue().size()));
            if (!foldedSources.contains(owner.id))
                for (CookChoices.Option item:group.getValue()) entries.add(new SupplyRow(owner,item,0));
        }
        if (entries.isEmpty()) { supplyLine=null; return; }
        hits.clear();
        hit("dismissSources","",x,y,w,h,()->supplyLine=null);
        int width=Math.min(w-16,Math.max(400,sourceWidth));
        int left=Math.max(x+8,Math.min(sourceX,x+w-width-8)),stride=row+6;
        int count=Math.min(entries.size(),Math.min(12,Math.max(1,(sourceY-y-12)/stride)));
        int height=count*stride+10,top=Math.max(y+4,sourceY-height-2);
        p.panel(left,top,width,height,true);
        hit("sources","",left,top,width,height,null);
        int first=start("sources",entries.size(),left+4,top+5,width-8,count*stride,stride);
        for (int j=0;j<count;j++) {
            SupplyRow entry=entries.get(first+j);
            CookTargets.Node owner=entry.owner;
            CookChoices.Option item=entry.item;
            boolean folder=item==null;
            int ix=left+5,iy=top+5+j*stride,iw=width-(entries.size()>count?24:10);
            String ownerName=owner==targets.main?tr("Inventory"):CookChoices.sourceName(owner);
            if (exact && supplySlot.equals(measuring) && owner.distance>0) ownerName=owner.label();
            String text=folder?ownerName:item.name;
            String value=folder?"×"+entry.count:item.stats;
            String mass=folder?"":" · "+Math.round(item.weight*1000f)+" g";
            String hint=folder?ownerName+" · "+tr("Use highest Ql from this source"):item.label(tr("Inventory"))+mass;
            int indent=folder?25:44;
            boolean chosen=folder?choices.automatic(exact && supplySlot.equals(measuring)?choices.jugSlot(supplySlot):supplySlot,owner.id):item==selected;
            boolean hover=hit(folder?"source."+owner.id:"item."+item.id,hint,
                    ix+(folder?25:0),iy,iw-(folder?25:0),stride,()->{
                targets.refresh(hud,highRes);
                List<CookChoices.Option> live=options(supplyLine);
                for (CookChoices.Option candidate:live) {
                    if (!Objects.equals(targets.parents.get(candidate.id),owner.id)) continue;
                    if (!folder && candidate.id!=item.id) continue;
                    if (supplySlot.equals(measuring)) {
                        boolean tubOnly=exact && !supplyLine.matches(targets.items.get(candidate.id));
                        choices.chooseJugSupply(supplySlot,owner.id,folder?null:candidate,tubOnly);
                        dosing=null;
                    } else choices.chooseSupply(supplySlot,owner.id,folder?null:candidate);
                    selectedSupply(supplySlot,live);
                    break;
                }
                supplyLine=null;
            });
            p.fill(ix,iy,iw,stride-1,chosen?0x285c35:hover?0x53432a:folder?0x413222:0x211c17);
            if (folder) {
                boolean over=hit("foldSource."+owner.id,tr("Expand"),ix,iy,25,stride,()->{
                    if (!foldedSources.add(owner.id)) foldedSources.remove(owner.id);
                });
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
        List<CookTargets.Entry> entries=targets.visible();
        int rw=Math.min(w-22,Math.max(408,side+105));
        int stride=row+4;
        left=Math.max(x+10,Math.min(left,x+w-rw-10));
        int count=Math.max(1,Math.min(entries.size(),Math.min(10,(h-70)/stride)));
        int height=count*stride+49, ry=Math.max(y+8,Math.min(top,y+h-height-8));
        p.panel(left,ry,rw,height,true);
        hit("pane","",left,ry,rw,height,null);
        String caption=take==null?(recipes.paired()?"Output":"Current Container"):
                pickingSource?"Source inventory":"Current Container";
        title(tr(caption),left+10,ry+8,rw-122,28);
        button("closeOutput",tr("Close"),"",left+rw-104,ry+8,94,26,()->dropdown=false);
        int first=start("destinations",entries.size(),left+7,ry+40,rw-14,count*stride,stride);
        for (int j=0;j<count;j++) {
            CookTargets.Entry entry=entries.get(j+first);
            CookTargets.Node node=entry.node;
            int ix=left+8, iy=ry+40+j*stride, iw=rw-28;
            int indent=Math.min(iw/3,entry.depth*18);
            boolean folder=node.closed || node.children.stream().anyMatch(child->child.storage || !child.children.isEmpty());
            boolean expanded=targets.expanded.contains(node.id);
            boolean picked=(take==null?output.destination:pickingSource?take.source:take.destination)==node.id;
            Recipe result=take!=null?(pickingSource?null:take.recipe):
                    recipes.paired() || recipes.singleTarget()?recipes.current():recipes.goal();
            String reason=result==null ? "" : CookRules.rejection(result.getIcon(),result.getName(),0,0,node);
            if (take==null && output.full(node.id)) reason="Full";
            String name=node==targets.main ? tr("Inventory") : node.label();
            String tip=name+"  #"+node.id+(reason.isEmpty()?"":" · "+tr(reason)+(take!=null || recipes.paired() || recipes.singleTarget()?"":" → "+tr("Inventory")));
            int lx=ix+indent+25;
            boolean hover=hit("dest"+node.id,tip,lx,iy,ix+iw-lx,stride,()->{
                if (take!=null) chooseTakeInventory(pickingSource,node);
                else chooseDestination(node);
                dropdown=false;
            });
            p.fill(ix,iy,iw,stride-1,picked?0x285c35:hover?0x53432a:j%2==0?0x29231b:0x211c17);
            if (folder) {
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
