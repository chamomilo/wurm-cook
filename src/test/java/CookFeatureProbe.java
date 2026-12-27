package com.wurmonline.client.renderer.gui;

import com.wurmonline.client.game.inventory.*;
import com.wurmonline.shared.util.ItemTypeUtilites;
import static com.wurmonline.shared.constants.ItemMaterials.*;
import java.util.*;

final class CookFeatureProbe {
    static final List<Integer> volumes=new ArrayList<>();
    static final List<Long> dropped=new ArrayList<>();
    static final List<Long> repairs=new ArrayList<>();
    static final List<Long> fillets=new ArrayList<>();
    static long activeTool,menuTarget;
    private static void check(boolean ok,String message) {
        if (!ok) throw new AssertionError(message);
    }

    private static Recipe recipe(int id,String name,String skill,int icon) {
        return new Recipe((short)id,name,(byte)0,(short)icon,false,false,"",skill,
                new ArrayList<RecipeIngredient>(),new ArrayList<RecipeIngredient>());
    }
    private static RecipeIngredientGroup ingredient(String label,String link,int id,boolean known,int icon) {
        RecipeIngredientGroup group=new RecipeIngredientGroup(label,(short)icon);
        group.addIngredient(link,(byte)0,(short)icon,(short)id,known,false,"");
        return group;
    }
    private static void register(RecipeListWindow book,Recipe r,boolean known) {
        Map<Short,Recipe> recipes=CookRecipes.read(CookRecipes.field(RecipeListWindow.class,"recipes"),book);
        recipes.put(r.getRecipeId(),r);
        book.addItemToRecipeList(new RecipeListItem(r.getRecipeId(),r.getName(),known,(byte)0,
                r.getIcon(),false,false,"",book));
    }

    static class Trace extends CookPaint {
        final Map<String,int[]> seen=new LinkedHashMap<>();
        final Map<String,Integer> colors=new HashMap<>();
        final Map<String,Integer> bookColors=new HashMap<>(),bookLeft=new HashMap<>();
        final Set<Integer> objectCards=new HashSet<>();
        final Set<String> scenes=new HashSet<>();
        final List<Boolean> queueLights=new ArrayList<>();
        @Override void queueCell(CookQueueBar bar,int index,int x,int y,boolean lit,boolean enabled) {
            check(queueLights.size()==index && x>=body.x && y>=body.y && x+bar.cellW<=body.x+body.width &&
                    y+bar.cellH<=body.y+body.height,"Queue cell bounds and order");
            queueLights.add(lit);
        }
        Trace(WurmCookWindow body) { super(body); }
        String draggedIcon;
        @Override com.wurmonline.client.resources.textures.Texture dragIcon(short id,String name) {
            draggedIcon=id+"/"+name;
            return null;
        }
        private final java.awt.Font boldFont=loadBold();
        private final java.awt.font.FontRenderContext metrics=new java.awt.font.FontRenderContext(null,true,true);
        private static java.awt.Font loadBold() {
            try (java.io.InputStream in=Trace.class.getResourceAsStream(
                    "/org/chamomilo/wurm/ui/v1/fonts/AlegreyaSans-Bold.ttf")) {
                return java.awt.Font.createFont(java.awt.Font.TRUETYPE_FONT,in);
            } catch (Exception e) { throw new AssertionError(e); }
        }
        @Override int captionWidth(String text) { return text.length()*7; }
        @Override int dataWidth(String text,boolean bold) {
            return (int)Math.ceil(boldFont.deriveFont((float)size()).getStringBounds(text,metrics).getWidth());
        }
        final Set<Integer> pourRows=new HashSet<>();
        @Override void fill(int x,int y,int w,int h,int rgb) {
            if (rgb==CookPanel.POUR_ROW) pourRows.add(y);
        }
        @Override void panel(int x,int y,int w,int h,boolean wood) {
            List<?> hits=CookRecipes.read(CookRecipes.field(CookPanel.class,"hits"),body.panel);
            boolean modal=false,content=false;
            for(Object hit:hits) {
                String key=CookRecipes.read(CookRecipes.field(hit.getClass(),"key"),hit);
                modal|=key.equals("dismissSources")||key.equals("dismiss");
                content|=key.equals("sources")||key.equals("pane");
            }
            if(modal&&!content)seen.clear();
            super.panel(x,y,w,h,wood);
        }
        @Override void art(String key,int x,int y,int w,int h,float u,float v,float du,float dv) {
            if (key.startsWith("food-") || key.startsWith("tool-")) scenes.add(key);
            check(Trace.class.getResource("/"+CookArt.path(key))!=null,"Missing approved artwork "+key);
            if (CookArt.KITCHEN_BANNER.equals(key) || CookArt.BOOK_BANNER.equals(key) ||
                    CookArt.CATALOG_BOOK.equals(key) || CookArt.CATALOG_QUILL.equals(key))
                seen.put(key,new int[]{x,y,w,h});
            if(key.equals("objects") && w==40) {
                check(du==.25f && dv==.25f && u+du<=1 && v+dv<=1,"Select one complete object, without neighbours");
                objectCards.add(Math.round(4*u)+4*Math.round(4*v));
            }
        }
        @Override void icon(short id,String name,int x,int y,int side) {
            icon(id,x,y,side);
            if(side==40)CookArt.paint(this,name,x,y,side);
        }
        @Override void pin(int x,int y,boolean checked,boolean hover) {
            seen.put(checked?"unpin":"pin",new int[]{x+12,y+12});
        }
        @Override void hammer(int x,int y) { seen.put("hammer",new int[]{x+8,y+8}); }
        @Override void icon(short id,int x,int y,int side) {
            if (side==40) seen.put("icon."+id,new int[]{x+side/2,y+side/2});
            if (side>40) seen.put("slot",new int[]{x+side/2,y+side/2});
        }
        @Override void arrow(int x,int y,boolean open,int color) {
            if (!open) seen.put("expand",new int[]{x+4,y+4});
            else seen.putIfAbsent(x>body.x+320?"collapse":"bookCollapse",new int[]{x+4,y+4});
        }
        @Override void label(String s,int x,int y,int w,int h,int rgb,boolean bold,boolean center,boolean caption) {
            colors.put(s,rgb);
            if (x<body.x+body.width/3) {bookColors.put(s,rgb);bookLeft.put(s,x);}
            if (s.equals("(AUTO-PICK)")) check(rgb==GREEN && w>=dataWidth(s,true),"Full green auto-pick label");
            check(w>0 && h>0 && x>=body.x && y>=body.y && x+w<=body.x+body.width && y+h<=body.y+body.height,
                    "Bounds "+s+" "+x+" "+y+" "+w+" "+h);
            // Prefer the dropdown over the field and the tool row over the recipe page.
            if (s.equals("Stock") && y>body.y+70 || s.equals("Inventory") || s.equals("Grindstone") || s.equals("Press to select") && x>body.x+320) seen.put(s,new int[]{x+w/2,y+h/2});
            else seen.putIfAbsent(s,new int[]{x+w/2,y+h/2});
        }
        @Override void styledLabel(String s,int x,int y,int w,int h,int rgb,boolean bold,int alignment,boolean caption,int pixels) {
            label(s,x,y,w,h,rgb,bold,alignment==CookTypography.CENTER,caption);
        }
        void draw() {
            seen.clear();
            pourRows.clear();
            queueLights.clear();
            objectCards.clear();
            scenes.clear();
            colors.clear();
            bookColors.clear();bookLeft.clear();
            body.drawPanel(this);
            List<?> hits=CookRecipes.read(CookRecipes.field(CookPanel.class,"hits"),body.panel);
            for(Object h:hits) {
                String key=CookRecipes.read(CookRecipes.field(h.getClass(),"key"),h);
                if(!key.equals("jug.fill")&&!key.equals("jug.pour"))continue;
                String tip=CookRecipes.read(CookRecipes.field(h.getClass(),"tip"),h);
                int x=CookRecipes.read(CookRecipes.field(h.getClass(),"x"),h),y=CookRecipes.read(CookRecipes.field(h.getClass(),"y"),h);
                int w=CookRecipes.read(CookRecipes.field(h.getClass(),"w"),h),height=CookRecipes.read(CookRecipes.field(h.getClass(),"h"),h);
                seen.put(tip,new int[]{x+w/2,y+height/2});
            }
        }
        void click(String s) {
            int[] pt=seen.get(s);
            check(pt!=null,"Missing "+s+" in "+seen.keySet());
            body.leftPressed(pt[0],pt[1],1);
            body.leftReleased(pt[0],pt[1]);
            draw();
        }
        Object hit(String key) {
            List<?> hits=CookRecipes.read(CookRecipes.field(CookPanel.class,"hits"),body.panel);
            for(Object h:hits)if(key.equals(CookRecipes.read(CookRecipes.field(h.getClass(),"key"),h)))return h;
            return null;
        }
        void checkCatalogHeading(String title) {
            int[] book=seen.get(CookArt.CATALOG_BOOK),quill=seen.get(CookArt.CATALOG_QUILL);
            int[] center=seen.get(title),picker=CookInteractionProbe.hit(body.panel,"catalog.book");
            int half=CookTypography.ink(title,18,true,true).width/2;
            check(book!=null && quill!=null && center!=null &&
                    book[0]>=body.x && book[0]+book[2]+8<=center[0]-half &&
                    quill[0]>=center[0]+half+8 && quill[0]+quill[2]<picker[0] &&
                    book[1]==quill[1] && book[2]==quill[2] && book[3]==quill[3] &&
                    book[1]+book[3]<body.nameSearch.y,"Ornaments fit around "+title);
        }
        void checkBannerBelow(String art,String control) {
            int[] banner=seen.get(art),above=CookInteractionProbe.hit(body.panel,control);
            check(banner!=null && banner[0]>=body.x && banner[0]+banner[2]<=body.x+body.width/3 &&
                    banner[1]>=above[1]+above[3]+4 && banner[1]+banner[3]==body.y+body.height-4,
                    "Kitchen banner must fit below "+control);
        }
        boolean enabled(String key) {
            Object h=hit(key);return h!=null&&CookRecipes.read(CookRecipes.field(h.getClass(),"click"),h)!=null;
        }
        String ground(long id) {
            List<?> hits=CookRecipes.read(CookRecipes.field(CookPanel.class,"hits"),body.panel);
            for (Object h:hits) {
                String key=CookRecipes.read(CookRecipes.field(h.getClass(),"key"),h);
                if (key.startsWith("ground."+id+".")) return key;
            }
            return null;
        }
        String product(long id) {
            CookTargets t=body.panel.targets;
            return t.parents.get(id)+":"+CookChoices.productKey(t.items.get(id));
        }
        void clickHit(String key) {
            Object h=hit(key);check(h!=null,"Missing hit "+key);
            int x=CookRecipes.read(CookRecipes.field(h.getClass(),"x"),h),y=CookRecipes.read(CookRecipes.field(h.getClass(),"y"),h);
            int w=CookRecipes.read(CookRecipes.field(h.getClass(),"w"),h),height=CookRecipes.read(CookRecipes.field(h.getClass(),"h"),h);
            body.leftPressed(x+w/2,y+height/2,1);body.leftReleased(x+w/2,y+height/2);draw();
        }
        void rightClick(String key,long... expected) {
            int[] box=CookInteractionProbe.hit(body.panel,key);
            int x=box[0]+Math.min(75,box[2]/2),y=box[1]+box[3]*3/4;
            WurmComponent component=body.getComponentAt(x,y);
            menuTarget=0;
            component.rightPressed(x,y,1);
            component.rightReleased(x,y);
            long[] ids=CookRecipes.read(CookRecipes.field(HeadsUpDisplay.class,"popupTargets"),WurmComponent.hud);
            check(expected.length==0?menuTarget==0:menuTarget==expected[0] && Arrays.equals(expected,ids),
                    "Native context menu for "+key+" got "+menuTarget+" "+Arrays.toString(ids));
        }
        void expectLiquidHover(String expected,long receiver) {
            com.wurmonline.client.renderer.PickData data=new com.wurmonline.client.renderer.PickData(WurmComponent.hud);
            WurmComponent.hud.getDraggedItem().getHoverDescription(data);
            if (receiver>0) expected+=" → "+body.panel.targets.nodes.get(receiver).name;
            check(data.getText().equals(Collections.singletonList(expected)),
                    "Liquid cursor expected "+expected+", got "+data.getText());
        }
        void dragLiquid(String from,String to,String icon,Runnable beforeRelease) {
            int[] a=CookInteractionProbe.hit(body.panel,from),b=CookInteractionProbe.hit(body.panel,to);
            int x=a[0]+8,y=a[1]+a[3]/2,tx=b[0]+8,ty=b[1]+b[3]/2;
            body.leftPressed(x,y,1);
            body.mouseDragged(x+2,y);
            check(WurmComponent.hud.getDraggedItem()==null,"Click jitter must not start a pour");
            body.mouseDragged(tx,ty);
            DraggableComponent parcel=WurmComponent.hud.getDraggedItem();
            check(parcel instanceof CookLiquidDrag && parcel.getIconSize()==16,"Native liquid cursor from "+from);
            draggedIcon=null;
            parcel.getIcon();
            check(icon.equals(draggedIcon),"Actual liquid icon "+icon+" got "+draggedIcon);
            if (beforeRelease!=null) beforeRelease.run();
            // While dragging, WU sends itemDropped instead of leftReleased.
            body.itemDropped(tx,ty,parcel);
            check(WurmComponent.hud.getDraggedItem()==null,"Clear the cursor at release");
            body.itemDropped(tx,ty,parcel);
            draw();
        }
        void drag(String source,String target) {
            int[] a=seen.get(source),b=seen.get(target);
            check(a!=null && b!=null,"Missing drag endpoint "+source+" → "+target+" in "+seen.keySet());
            body.leftPressed(a[0],a[1],1);
            body.mouseDragged(b[0],b[1]);
            body.leftReleased(b[0],b[1]);
            draw();
        }
    }

    static void run(RecipeListWindow book,WurmCookWindow body) {
        Recipe pie=recipe(941,"Cottage pie","Baking",668);
        Recipe gravy=recipe(942,"Gravy","Hot food cooking",568);
        Recipe stock=recipe(943,"Stock","Hot food cooking",568);
        Recipe diced=recipe(510,"Diced meat","Butchering",503);
        Recipe unknown=recipe(511,"Secret","Butchering",503);
        RecipeGroup required=pie.addGroup((byte)1,RecipeGroup.INGREDIENT_GROUP_MANDATORY);
        required.add(ingredient("Gravy","Gravy",942,true,568));
        required.add(ingredient("Sauce","Secret",511,false,568));
        gravy.setTarget(ingredient("Stock","Stock",943,true,568));
        stock.setTarget(ingredient("Gravy","Gravy",942,true,568));
        diced.setTarget(ingredient("Meat","Meat",-1,false,503));
        RecipeIngredientGroup knife=ingredient("Knife","Knife",-1,false,81);
        knife.setIsTool(true);
        diced.setActive(knife);
        for (Recipe r:Arrays.asList(stock,gravy,diced,pie)) register(book,r,true);
        register(book,unknown,false);
        Trace ui=new Trace(body);
        ui.draw();
        CookRecipes recipes=body.panel.recipes;
        List<Recipe> serverRecipes=new ArrayList<>(recipes.sorted);
        serverRecipes.removeIf(r->CookPreparations.local(r) || r==CookWater.SALT);
        check(serverRecipes.equals(Arrays.asList(pie,diced,gravy,stock)),"Skill order and visibility");
        check(ui.seen.containsKey("Baking")&&ui.seen.containsKey("Cooking")&&!ui.seen.containsKey("Cottage pie"),"Book opens at collapsed chapter contents");
        int[] pt=ui.seen.get("Known recipes");
        check(book.getComponentAt(pt[0],pt[1])==body,"Body must receive native pointer events");
        ui.click("Baking");
        ui.click("Pies & pastries");
        ui.click("Cottage pie");
        check(recipes.goal()==null && ui.seen.containsKey("Sauce") && !ui.seen.containsKey("Secret"),"Separate preview and privacy");
        ui.click("Select recipe");
        ui.click("Gravy");
        check(recipes.goal()==pie && recipes.current()==gravy,"Goal remains pinned");
        testHeader(book,ui);
        ui.clickHit("book.line0");
        check(recipes.current()==stock && recipes.goal()==pie,"Nested link");
        reopen(book,ui);
        check(recipes.path.equals(Arrays.asList(pie,gravy,stock)) && ui.enabled("choose") && ui.hit("catalog.book")==null,
                "Reopen at the same nested recipe without returning to the catalogue");
        recipes.chooseStep(0);
        check(recipes.path.size()==3,"Cycle guard");
        ui.click("Stock");
        check(recipes.current()==gravy,"Back");
        ui.click("Cottage pie");
        ui.click("Cooking");
        ui.click("Prep items");
        ui.click("Diced meat");
        ui.click("Select recipe");
        check(!ui.seen.containsKey("Remember for this recipe") && ui.seen.containsKey("Knife")
              && ui.seen.containsKey("Meat"),"Two-line selectors: "+ui.seen.keySet());
        check(!ui.seen.containsKey("Output") && !ui.seen.containsKey("Active") && !ui.seen.containsKey("Target"),
                "Approved layout must not expose legacy Output/Active/Target controls");
        testDrag(book,ui);
        System.out.println("PASS: native hits, known-only selection, skill order, details, nested steps and zone switching.");
        testOutput(recipes);
        testToolStats(book,ui);
        testIngredients(book,ui);
        testAny(book,ui);
        testBookEquipment(book,ui);
        testJug(book,ui);
        testAdd(book,ui);
        testPileRecipe(book,ui);
        testPlayerInventoryAndDirectAdd(book,ui);
        testBarleyFlour(book,ui);
        testProductVariants(book.getHud());
        testMeatFillet(book,ui);
        testFishFillet(book,ui);
        testCookAction(book,ui);
        testNearbyBin(book,ui,diced);
        testButter(book,ui);
        testVegetables(book,ui);
        testPreparationChoices(book,ui);
        testCornflour(book,ui);
        testBulkForm(book.getHud(),body.panel);
        previewApprovedStates(book,body);
        testCookbooks(book,ui);
        testSausageSteps(book,ui);
        testVesselPicker(book,ui);
        testPieDishInOven(book,ui);
        testDairy(book,ui);
        testToolOnLiquid(book,ui);
        testWater(book,ui);
        testTakeProducts(book,ui);
        testGroupPours(book,ui);
    }

    private static void testGroupPours(RecipeListWindow book,Trace ui) {
        CookPanel p=ui.body.panel;
        Recipe previousRecipe=p.recipes.goal();
        HeadsUpDisplay hud=book.getHud();
        CookTargets t=p.targets;
        CookStation station=p.station;
        InventoryMetaWindowControl inv=(InventoryMetaWindowControl)hud.getWorld().getInventoryManager().getPlayerInventory();
        CookOutput.Transport previous=p.transfer;
        List<String> moves=new ArrayList<>();
        p.transfer=(dest,id)->moves.add(id+":"+dest);
        CookScanProbe.clock=CookPanel.now()+2000;
        CookLayoutProbe.server=new com.wurmonline.client.comm.SimpleServerConnectionClass(
                new com.wurmonline.client.comm.ServerConnectionListenerClass(null,hud.getWorld()));
        p.recipes.pin(CookWater.SALT);
        oven=new CookTargets.Node(61000,289,"oven","oven");
        oven.distance=2;oven.lit=true;
        ovenInventory=new InventoryMetaWindowManager().getPlayerInventory();
        InventoryMetaWindowControl hot=(InventoryMetaWindowControl)ovenInventory;
        for (int i=1;i<=7;i++) {
            add(hot,61000+i,-1,804,"cauldron","",true,0);
            hot.updateItemData(61000+i,90-i,0,5.5f,(short)-1);
        }
        add(hot,61101,61001,540,"salty water","",false,0);
        hot.updateItemData(61101,100,0,60,(short)-1);
        add(inv,61200,t.main.id,246,"large barrel","",true,0);
        add(inv,61201,61200,540,"salty water","",false,0);
        inv.updateItemData(61201,100,0,186.625f,(short)-1);
        short bits=ItemTypeUtilites.calcProfile(false,false,true,false,false,false,false,false);
        inv.addItem(61202,t.main.id,(short)314,"measuring jug","","",(byte)0,75,0,1,0,(short)-1,
                1,1,1,bits,(byte)0,(byte)0,(byte)4); // Inventory row stays at 500 g.
        add(inv,61203,t.main.id,314,"measuring jug","",true,0);
        t.refresh(hud,true);station.sync();
        station.equip(CookRecipes.Zone.COOKER,61000);
        station.browse(61000);
        String tool=CookJug.slot(CookWater.SALT,CookJug.JUG,CookJug.TOOL);
        t.choices.choose(tool,61202);
        int index=p.recipes.currentLines.size()-1;
        t.choices.chooseSupply(station.key(index),61200,new CookChoices.Option(t.items.get(61201L),"barrel",true));
        ui.draw();
        String group="61000:group:804:cauldron",header="inventory.group.pot.vessels"+group;
        String row="inventory.item.pot.vessels";
        ui.clickHit("vessels.group."+group);
        ui.clickHit("book.add"+index);
        if (ui.enabled("jug.vanilla")) ui.clickHit("jug.vanilla");
        String event="You carefully adjust the measuring jug volume by utilising a small wheel on the bottom and set it to ";
        check(ui.colors.get("500 g")==CookPaint.GREEN,"Initial volume comes from the inventory");
        ui.clickHit("dose.10");
        t.choices.choose(tool,61203);ui.draw();
        WurmCookWindow.eventMessage(hud,":Event",event+"2kg.");
        ui.draw();
        check(ui.colors.get("10 kg")==CookPaint.GREEN,"An acknowledgement belongs to the clicked jug");
        t.choices.choose(tool,61202);ui.draw();
        check(ui.colors.get("2 kg")==CookPaint.GREEN,"Switching back restores the confirmed mark");
        ui.clickHit("dose.9");ui.clickHit("dose.12");
        WurmCookWindow.eventMessage(hud,":Event",event+"1kg.");
        ui.draw();
        check(ui.colors.get("10 kg")==CookPaint.GREEN && ui.colors.get("500 g")!=CookPaint.GREEN,
                "The latest click wins while an earlier receipt is in flight");
        WurmCookWindow.eventMessage(hud,":Event",event+"10kg. (x2)");
        CookScanProbe.clock+=CookExact.TIMEOUT+1;
        t.refresh(hud,true);ui.draw();
        check(ui.colors.get("10 kg")==CookPaint.GREEN && station.receiving()==61002 && ui.enabled("jug.fill"),
                "A 60 kg pot must be skipped when distributing salt water: "+ui.seen.keySet());
        ui.clickHit("select."+index+".button");
        check(ui.hit("item.61101")==null,"Do not drain a previously filled cauldron");
        ui.clickHit("item.61201");
        int left=186625;
        for (int i:new int[]{2,4,3,5,6,7}) {
            long dest=61000+i,portion=61100+i;
            boolean drag=i==3 || i==4;
            moves.clear();volumes.clear();
            if (drag) {
                if (i==3) ui.clickHit(header+".expand");
                String target=i==4?row+dest:header;
                ui.dragLiquid("source.inventory",target,"540/salty water",()->{
                    ui.draw();
                    ui.expectLiquidHover("salty water · 10 000 g",dest);
                    check(ui.pourRows.contains(CookInteractionProbe.hit(p,target)[1]),"Highlight the hovered row");
                });
                check(moves.isEmpty() && volumes.equals(Collections.singletonList(737)) && ui.enabled("jug.stop"),
                        "A large barrel drag measures one dose, never a full cauldron "+moves);
                WurmCookWindow.eventMessage(hud,":Event",event+"10kg.");exactTick(p);
            } else {
                check(station.receiving()==dest && ui.enabled("jug.fill"),"Next free cauldron "+dest);
                ui.clickHit("jug.fill");
            }
            check(moves.equals(Collections.singletonList("61201:61202")),"Fill from locked barrel "+moves);
            left-=10000;
            inv.updateItemData(61201,100,0,left/1000f,(short)-1);
            add(inv,portion,61202,540,"salty water","",false,0);
            inv.updateItemData(portion,100,0,10,(short)-1);
            exactTick(p);t.refresh(hud,true);ui.draw();
            if (!drag) ui.clickHit("jug.pour");
            check(moves.equals(Arrays.asList("61201:61202",portion+":"+dest)) &&
                    ui.pourRows.contains(CookInteractionProbe.hit(p,row+dest)[1]),"Only highlight the real destination "+moves);
            if (!drag) {
                ui.clickHit("jug.pour");
                check(moves.size()==2,"Block duplicate pour before debit");
            }
            String out=System.getProperty("cook.preview.dir");
            if (out!=null && i==2) new CookSnapshotPaint(ui.body).save(out+"/cook-runtime-pour-pending.png");
            inv.removeItem(portion);
            exactTick(p);ui.draw();
            check(!ui.enabled("jug.fill") && ui.hit(row+portion)==null,"Wait for the pot credit, not only the jug debit");
            add(hot,portion,dest,540,"salty water","",false,0);
            hot.updateItemData(portion,100,0,10,(short)-1);
            exactTick(p);ui.draw();
            check(ui.hit(row+portion)!=null && ui.pourRows.isEmpty(),"Reveal confirmed water under pot "+dest);
            if (out!=null && i==2) new CookSnapshotPaint(ui.body).save(out+"/cook-runtime-pour-received.png");
            if (i==2) {
                ui.draw();
                ui.dragLiquid("source.inventory",row+dest,"540/salty water",()->ui.expectLiquidHover("salty water · 0 g · Already added",0));
                check(moves.size()==2 && volumes.isEmpty(),"No redirection from an already full pot");
            }
        }
        check(station.receiving()==0 && ui.seen.containsKey("Distribution complete") && !ui.enabled("jug.fill") &&
                !ui.enabled("jug.pour") && CookJug.grams(t.items.get(61101L))==60000,"No eighth pour or fallback");
        for (long id=61102;id<=61107;id++) check(CookJug.grams(t.items.get(id))==10000,"One portion per member");
        hot.updateItemData(61106,100,0,5,(short)-1);t.refresh(hud,true);ui.draw();
        check(station.receiving()==61006 && !ui.enabled("jug.fill"),"Do not add 10 kg where only 5 kg are missing");
        ui.clickHit("dose.11");ui.draw();
        check(ui.enabled("jug.fill"),"A smaller setting can complete a partial cauldron");
        WurmCookWindow.eventMessage(hud,"Local",event+"5kg.");
        CookScanProbe.clock+=CookExact.TIMEOUT+1;
        ui.draw();
        check(ui.colors.get("10 kg")==CookPaint.GREEN,"Unconfirmed requests expire back to the last receipt");
        ui.clickHit("jug.exact");ui.body.volume.field.setText("5000");ui.draw();
        check(ui.enabled("jug.go"),"Exactly the missing amount is allowed");
        ui.clickHit("jug.go");
        WurmCookWindow.eventMessage(hud,":Event",event+"5kg.");
        exactTick(p);
        inv.updateItemData(61201,100,0,(left-5000)/1000f,(short)-1);
        add(inv,61300,61202,540,"salty water","",false,0);
        inv.updateItemData(61300,100,0,5,(short)-1);
        exactTick(p);
        check(moves.get(moves.size()-1).equals("61300:61006"),"Exact uses the only incomplete pot");
        hot.updateItemData(61106,100,0,10,(short)-1);exactTick(p);
        inv.removeItem(61300);exactTick(p);ui.draw();
        check(station.receiving()==0 && !ui.enabled("jug.go") && ui.enabled("jug.vanilla"),
                "A merged credit before the debit must complete on its original vessel");
        ui.clickHit("jug.vanilla");
        check(ui.colors.get("5 kg")==CookPaint.GREEN && !ui.enabled("jug.fill"),"Exact receipts update Vanilla");
        p.transfer=previous;oven=null;ovenInventory=null;
        inv.removeItem(61200);inv.removeItem(61202);inv.removeItem(61203);volumes.clear();
        CookLayoutProbe.server=null;CookScanProbe.clock=0;
        t.refresh(hud,true);ui.draw();
        check(t.jugDials.isEmpty(),"Disconnect clears per-jug settings");
        p.recipes.pin(previousRecipe);ui.draw();ui.clickHit("cancel");
        System.out.println("PASS: seven cauldrons, 60 kg skipped, jug and barrel drops, late credit, target background, expand and stop.");
    }

    private static void testTakeProducts(RecipeListWindow book,Trace ui) {
        HeadsUpDisplay hud=book.getHud();
        CookPanel p=ui.body.panel;
        CookTargets t=p.targets;
        CookRecipes recipes=p.recipes;
        InventoryMetaWindowControl inv=(InventoryMetaWindowControl)hud.getWorld().getInventoryManager().getPlayerInventory();
        CookOutput.Transport previous=p.transfer;
        List<String> moves=new ArrayList<>();
        p.transfer=(owner,id)->moves.add(id+":"+owner);
        t.refresh(hud,true);
        long main=t.main.id;
        add(inv,59000,main,241,"backpack","Stores",true,0);
        add(inv,59001,59000,241,"backpack","Inner bag",true,0);
        add(inv,59002,59001,804,"cauldron","",true,0);
        add(inv,59003,59002,568,"stock","",false,0);
        inv.updateItemData(59003,99,0,2,(short)-1);
        add(inv,59004,59002,568,"gravy","stock",false,0);
        add(inv,59005,main,314,"measuring jug","",true,0);
        add(inv,59006,main,804,"cauldron","",true,0);
        add(inv,59010,main,241,"backpack","Pots",true,0);
        add(inv,59011,59010,804,"cauldron","",true,0);
        add(inv,59012,59010,804,"cauldron","",true,0);
        inv.updateItemData(59012,91,0,1,(short)-1);
        add(inv,59013,59011,642,"cornflour","",false,0);
        inv.updateItemData(59013,80,0,.1f,(short)-1);
        recipes.catalog(true);
        recipes.pin(recipes.lookup((short)-826));
        int stock=0;
        while (!recipes.currentLines.get(stock).name.equalsIgnoreCase("Stock")) stock++;
        recipes.chooseStep(stock,59011);
        p.station.reset();p.onOpen();ui.draw();
        check(recipes.current().getName().equalsIgnoreCase("Stock"),"Gravy -> Stock");
        t.choices.choose(CookJug.slot(recipes.current(),CookJug.JUG,CookJug.TOOL),59005);
        add(inv,59007,59006,568,"stock","",false,0);
        inv.updateItemData(59007,30,0,1,(short)-1);
        ui.clickHit("take.mode");
        CookTakeOut take=CookRecipes.read(CookRecipes.field(CookPanel.class,"take"),p);
        check(take.liquid && take.destination==59011 && take.selected!=null && take.selected.id==59007 &&
                ui.hit("take.action")==null && ui.hit("take.queue.0")==null &&
                ui.seen.keySet().stream().anyMatch(s->s.contains("80-120 g")),
                "New stock before older QL 99 stock, Gravy's cauldron and ratio, jug only: "+ui.seen.keySet());
        // The receiving cauldron already contains 50 units of cornflour by volume.
        add(inv,59014,59011,540,"water (glowing)","",false,0);
        inv.updateItemData(59014,90,0,63.85f,(short)-1);
        t.refresh(hud,true);ui.draw();
        check(CookExact.free(t,59011)==100 && ui.seen.keySet().stream().anyMatch(s->s.contains("80-100 g")),
                "Take out caps Stock according to the receiving Gravy cauldron: "+ui.seen.keySet());
        if (ui.enabled("jug.exact")) ui.clickHit("jug.exact");
        dropped.clear();
        String ground=ui.ground(59014);
        check(ground!=null && ui.enabled(ground) && ui.ground(59013)==null && ui.ground(59007)==null,
                "Only the liquid in the destination has a Pour on ground cross");
        Object cross=ui.hit(ground);
        String hint=CookRecipes.read(CookRecipes.field(cross.getClass(),"tip"),cross);
        check(hint.contains("Pour on ground") && hint.contains("water (glowing)") && hint.contains("63 850 g"),hint);
        String preview=System.getProperty("cook.preview.dir");
        if(preview!=null)new CookSnapshotPaint(ui.body).save(preview+"/cook-runtime-pour-ground.png");
        int[] box=CookInteractionProbe.hit(p,ground);
        int cx=box[0]+box[2]/2,cy=box[1]+box[3]/2;
        ui.body.leftPressed(cx,cy,1);
        ui.body.mouseDragged(cx-35,cy);
        ui.body.leftReleased(cx,cy);
        check(dropped.isEmpty() && moves.isEmpty(),"A drag from the cross cancels the pour");
        ui.body.leftPressed(cx,cy,1);
        inv.updateItemData(59014,90,0,63.30f,(short)-1);
        t.refresh(hud,true);ui.draw();
        ui.body.leftReleased(cx,cy);
        check(dropped.isEmpty(),"A redraw with a new amount cancels the old click");
        inv.removeItem(59014);
        add(inv,59014,59006,540,"water (glowing)","",false,0);
        inv.updateItemData(59014,90,0,63.30f,(short)-1);
        ui.clickHit(ui.ground(59014));
        check(dropped.isEmpty(),"Never discard a row that moved to another pot before release");
        inv.removeItem(59014);
        add(inv,59014,59011,540,"water (glowing)","",false,0);
        inv.updateItemData(59014,90,0,63.30f,(short)-1);
        t.refresh(hud,true);ui.draw();
        ui.clickHit(ui.ground(59014));
        ui.clickHit(ui.ground(59014));
        check(dropped.equals(Collections.singletonList(59014L)) && moves.isEmpty() && take.selected.id==59007,
                "Pour on ground targets the displayed water exactly once, never the source, jug or destination");
        dropped.clear();
        inv.removeItem(59014);
        t.refresh(hud,true);p.station.sync();ui.draw();
        check(ui.ground(59014)==null && !p.station.pending(),"Water disappearance releases the pending action");
        System.out.println("PASS: Take out Pour on ground, wrong liquid, changed mass and owner, cancelled drag and duplicate clicks.");
        check(ui.seen.keySet().stream().anyMatch(s->s.contains("80-120 g")),"Take out recalculates after freeing room");
        ui.clickHit("take.source.button");
        check(ui.enabled("source.59000") && ui.enabled("source.59001") && ui.enabled("source.59002") &&
                ui.enabled("item.59003") && ui.enabled("item.59007") && ui.hit("item.59004")==null,
                "Stock picker has all inventory ancestors and no renamed gravy: "+ui.seen.keySet());
        String out=System.getProperty("cook.preview.dir");
        if(out!=null)new CookSnapshotPaint(ui.body).save(out+"/cook-runtime-take-stock-picker.png");
        filter(ui,"sources","Stores");
        check(ui.enabled("item.59003") && ui.hit("item.59007")==null,"Find stock by a distant ancestor");
        filter(ui,"sources","");
        ui.clickHit("item.59003");
        if (ui.enabled("jug.vanilla")) ui.clickHit("jug.vanilla");
        check(take.selected.id==59003 && ui.enabled("jug.fill") && !ui.enabled("jug.pour"),"Choose another stock portion");
        if(out!=null)new CookSnapshotPaint(ui.body).save(out+"/cook-runtime-take-stock.png");
        ui.draw();
        ui.dragLiquid("take.source","take.dest","568/stock",()->ui.expectLiquidHover("stock · 2 000 g",59011));
        add(inv,59015,59011,568,"stock","",false,0);
        t.refresh(hud,true);ui.draw();
        ui.dragLiquid("inventory.item.take.inventory59015","take.source","568/stock",null);
        ui.dragLiquid("inventory.item.take.inventory59015","select.-2","568/stock",null);
        check(moves.equals(Arrays.asList("59003:59011","59015:59002","59015:59005")),
                "Take out liquid can move in both directions and into the jug "+moves);
        inv.removeItem(59015);t.refresh(hud,true);ui.draw();moves.clear();
        ui.clickHit("jug.fill");
        check(moves.equals(Collections.singletonList("59003:59005")),"Measure the selected liquid before delivery "+moves);
        add(inv,59008,59005,568,"stock","",false,0);
        inv.updateItemData(59008,99,0,.1f,(short)-1);
        t.refresh(hud,true);ui.draw();ui.clickHit("jug.pour");
        check(moves.equals(Arrays.asList("59003:59005","59008:59011")),"Pour only jug contents into the parent");
        inv.removeItem(59008);t.refresh(hud,true);ui.draw();
        ui.clickHit("jug.exact");ui.body.volume.field.setText("100");ui.draw();
        check(ui.enabled("jug.go") && ui.body.volume.visible && take.destination==59011,"Exact uses the same receiver");
        ui.clickHit("jug.vanilla");
        t.expanded.add(main);
        ui.clickHit("take.dest.button");filter(ui,"destinations","Pots");ui.clickHit("dest59010");
        ui.clickHit("take.distribute.59010:group:804:cauldron");
        check(take.receiving==59012,"Take out chooses the highest QL empty cauldron");
        add(inv,59009,59012,568,"stock","",false,0);
        t.refresh(hud,true);ui.draw();
        check(take.receiving==59011 && take.selected.id==59003,"Advance within the group and preserve the selected liquid");
        ui.clickHit("take.mode");
        recipes.pin(recipes.lookup((short)-505));p.station.reset();
        add(inv,59020,59001,642,"cornflour","",false,0);
        add(inv,59021,59000,642,"cornflour","",false,0);
        inv.updateItemData(59020,99,0,.1f,(short)-1);
        t.refresh(hud,true);ui.draw();ui.clickHit("take.mode");
        take=CookRecipes.read(CookRecipes.field(CookPanel.class,"take"),p);
        ui.clickHit("take.source.button");ui.clickHit("item.59021");
        check(!take.liquid && take.selected.id==59021 && take.count()==1 && ui.hit("jug.fill")==null,
                "Manual solid selection restricts the batch to one exact item");
        ui.clickHit("take.source.button");ui.clickHit("source.59000");
        ui.clickHit("take.dest.button");filter(ui,"destinations","Pots");ui.clickHit("dest59010");
        inv.removeItem(59013);t.refresh(hud,true);ui.draw();
        ui.clickHit("take.distribute.59010:group:804:cauldron");
        check(take.count()==2 && take.receiving==59012,"Two solid portions, two distinct group members");
        // Earlier Take out tests advance a simulated clock. Do not rely on
        // preview generation taking longer than the previous cooldown.
        long cooldown=CookRecipes.read(CookRecipes.field(CookPanel.class,"nextTake"),p);
        CookScanProbe.clock=Math.max(CookPanel.now(),cooldown);
        ui.draw();moves.clear();ui.clickHit("take.queue.1");
        long now=CookPanel.now();
        take.advance(t,p.transfer,now+201);
        check(moves.equals(Arrays.asList("59020:59012","59021:59011")),"One solid per pot by QL "+moves);
        take.advance(t,p.transfer,now+402);
        ui.draw();ui.clickHit("take.mode");
        for (long id:new long[]{59000,59005,59006,59010}) inv.removeItem(id);
        CookScanProbe.clock=0;
        p.transfer=previous;t.refresh(hud,true);
        System.out.println("PASS: Take out latest result, nested Stock picker, parent Gravy ratio, jug, Exact, solid and liquid groups.");
    }

    private static void testSausageSteps(RecipeListWindow book,Trace ui) {
        CookPanel p=ui.body.panel;
        HeadsUpDisplay hud=book.getHud();
        CookRecipes r=p.recipes;
        CookTargets t=p.targets;
        CookStation station=p.station;
        InventoryMetaWindowView inventory=hud.getWorld().getInventoryManager().getPlayerInventory();
        InventoryMetaWindowControl inv=(InventoryMetaWindowControl)inventory;
        oven=new CookTargets.Node(41000,289,"Oven","oven");
        oven.distance=2f;oven.lit=true;
        ovenInventory=new InventoryMetaWindowManager().getPlayerInventory();
        InventoryMetaWindowControl hot=(InventoryMetaWindowControl)ovenInventory;
        r.catalog(true);
        r.pin(r.lookup((short)-546));
        check(r.toolAndIngredient() && r.currentLines.get(0).name.equals("Knife") &&
                r.currentLines.get(1).name.equals("Bladder"),"Skin preparation must not require another skin");
        r.pin(r.lookup((short)-785));
        check(r.currentLines.get(1).zone==CookRecipes.Zone.CONTAINER && r.currentLines.get(1).name.equals("Sausage Skin"),
                "The heat recipe does require a skin");
        CookRecipes.Line mince=r.currentLines.get(2);
        check(mince.link==r.lookup((short)-515),"Minced meat preparation link");
        r.chooseStep(2);
        CookRecipes.Line dice=r.currentLines.get(1);
        check(dice.link==r.lookup((short)-510),"Diced meat preparation link");
        add(hot,41001,-1,695,"sausage skin","",true,0);
        add(hot,41002,41001,503,"minced meat","",false,0);
        ovenInventory.getItem(41002).setMaterialId(MATERIAL_MEAT_PORK);
        add(hot,41003,41001,498,"fat","",false,0);
        add(hot,41004,41001,538,"breadcrumbs","",false,0);
        add(hot,41005,-1,503,"diced meat","",false,0);
        add(hot,41006,-1,503,"fried minced meat","",false,0);
        check(dice.matches(ovenInventory.getItem(41005)) && !dice.matches(ovenInventory.getItem(41002)) &&
                mince.matches(ovenInventory.getItem(41002)) && !mince.matches(ovenInventory.getItem(41005)) &&
                !mince.matches(ovenInventory.getItem(41006)), "Physical preparation and raw state");
        CookMeat nativeMinced=CookMeat.parse("raw+minced any meat (x1)");
        check(nativeMinced.matches((short)503,"meat",MATERIAL_MEAT_PORK,(byte)32) &&
                nativeMinced.matches((short)503,"minced pork meat",MATERIAL_MEAT_PORK,(byte)0) &&
                !nativeMinced.matches((short)503,"minced meat",MATERIAL_MEAT_PORK,(byte)33) &&
                !nativeMinced.matches((short)503,"meat",MATERIAL_MEAT_PORK,(byte)16) &&
                !CookMeat.parse("Any raw meat").matches((short)503,"meat",MATERIAL_MEAT_PORK,(byte)32),
                "Raw minced state from the native Cookbook and physical bits");
        r.back();t.refresh(hud,true);station.sync();ui.draw();
        check(station.vessel()==41001 && new CookContents(r,t,41001).problems.isEmpty() && !r.matchesResult(t.items.get(41001L)),
                "Filling belongs inside the sausage skin");
        for(long id:new long[]{41002,41003,41004,41001})hot.removeItem(id);
        add(hot,41007,-1,695,"pork sausage","",false,0);
        add(hot,41008,-1,695,"onion sausage","",false,0);
        add(hot,41009,-1,695,"tall tail sausage","",false,0);
        t.refresh(hud,true);station.sync();ui.draw();
        check(CookSausage.inHeater(r,t,41000)==1 && r.matchesResult(t.items.get(41007L)) &&
                !r.matchesResult(t.items.get(41008L)) && ui.seen.containsKey("Meat Sausage × 1"),
                "Server inserts meat sausage into the oven after consuming the skin "+ui.seen.keySet());
        r.pin(r.lookup((short)-786));
        check(CookSausage.inHeater(r,t,41000)==1 && r.matchesResult(t.items.get(41008L)) &&
                !r.matchesResult(t.items.get(41007L)), "Vegetable sausage is a distinct product");
        CookRecipes.Line sausage=new CookRecipes.Line("Mandatory","Any sausage",CookRecipes.Zone.INGREDIENT,(short)695,null);
        check(sausage.matches(t.items.get(41007L)) && sausage.matches(t.items.get(41008L)) &&
                !sausage.matches(t.items.get(41005L)),"Named sausages work as ingredients in the next recipe");
        System.out.println("PASS: WU 510/515 meat states, 546 needs no skin, 785/786 count named sausages in the parent oven.");

        r.pin(r.lookup((short)-574));
        CookRecipes.Line raw=r.currentLines.get(1);
        check(raw.link==CookBread.SLICE && r.matches(raw.link,"sliced bread","bread") &&
                !r.known.containsValue(raw.link),"Slice of Bread is searchable in Danky only");
        r.chooseStep(1);r.chooseStep(1);
        check(r.current().getName().equalsIgnoreCase("Bread") && r.currentLines.get(3).link==r.lookup((short)-507),
                "Breadcrumbs -> Slice of Bread -> Bread -> Dough");
        r.refresh(book);
        check(r.path.size()==3,"Slicing survives a native book refresh");
        add(hot,41010,-1,285,"baking stone","",true,0);
        add(hot,41011,-1,285,"glowing baking stone","",true,0);
        add(hot,41012,-1,285,"glowing glowing baking stone","",true,0);
        add(hot,41013,-1,784,"glowing baking stone","",true,0);
        add(hot,41014,-1,285,"glowing baking stone extra","",true,0);
        add(hot,41015,-1,285,"baking stone","",true,0);
        t.refresh(hud,true);station.sync();
        check(station.equip(CookRecipes.Zone.CONTAINER,41010),"Select a cold stone in a nearby oven");
        String stoneKey=CookInventory.groupKey(t.items.get(41010L));
        hot.updateItemName(41010,"Glowing baking stone");
        t.refresh(hud,true);station.sync();station.focus(3);
        check(station.vessel()==41010 && station.receiving()==41010 &&
                stoneKey.equals(CookInventory.groupKey(t.items.get(41010L))) &&
                t.items.get(41010L).getBaseName().equalsIgnoreCase("glowing baking stone"),
                "Only the two allowed names and matching type qualify, preserving the selected ID and stack");
        station.browse(41000);ui.draw();
        ui.clickHit("vessels.group.41000:"+stoneKey);
        check(station.group!=null && station.receiving()==41010,"Use the selected baking stone group");
        add(hot,41016,41010,525,"dough","",false,0);
        t.refresh(hud,true);station.sync();
        check(station.receiving()==41011 &&
                new CookContents(r,t,41010).problems.isEmpty(),"Distribute to the next empty hot stone outside inventory");
        System.out.println("PASS: Bread links, hot and cold stones, exact aliases, selection and distribution in a nearby oven.");

        long main=t.main.id;
        add(inv,41020,main,940,"knife","",false,0);
        add(inv,41021,main,505,"slice of bread","",false,0);
        add(inv,41022,main,505,"fried slice of bread","",false,0);
        add(inv,41023,main,505,"sliced bread","",false,0);
        inv.addItem(41027,main,(short)505,"slice of bread","","",(byte)0,75,0,.1f,0,(short)-1,
                1,1,1,(short)0,(byte)0,(byte)0,(byte)1);
        add(hot,41024,-1,505,"bread","",false,0);
        hot.updateItemData(41024,75f,0f,.15f,(short)-1);
        check(raw.matches(inventory.getItem(41021)) && raw.matches(inventory.getItem(41023)) &&
                !raw.matches(inventory.getItem(41022)) && !raw.matches(inventory.getItem(41027)) &&
                !raw.matches(ovenInventory.getItem(41024)) &&
                !CookBread.loaf(inventory.getItem(41021)) && CookBread.portions(600)==6 && CookBread.portions(150)==2,
                "Raw slices are distinct from fried slices and loaves sharing icon 505");
        Recipe crumbs=recipe(574,"Breadcrumbs","Milling",538);
        crumbs.setActive(ingredient("Mortar and pestle","Mortar and pestle",-1,false,756));
        crumbs.setTarget(ingredient("Raw slice of bread","Slice of bread",-1,false,505));
        register(book,crumbs,true);r.refresh(book);
        check(r.describe(crumbs).get(1).link==CookBread.SLICE && r.describe(crumbs).get(1).matches(inventory.getItem(41021)),
                "Known Breadcrumbs accepts an ordinary slice");
        CookPanel.RecipeSender old=p.recipeSender;CookOutput.Transport transport=p.transfer;
        List<String> moves=new ArrayList<>(),sent=new ArrayList<>();
        p.recipeSender=(a,b,c)->sent.add(c.getId()+"/"+a+"/"+b[0]);p.transfer=(a,b)->moves.add(b+":"+a);
        p.contents();r.catalog(true);p.searchName("sliced bread");p.searchIngredient("");ui.draw();
        ui.click("Slice of Bread");ui.clickHit("preview.select");
        ui.clickHit("receiver.button");ui.clickHit("dest41000");
        check(ui.enabled("cook.tool") && ui.seen.containsKey("Slice up"),"Slicing action ready "+ui.seen.keySet());
        noCookControls(ui);
        CookTargets.Node saved=oven;oven=null;t.refresh(hud,true);ui.draw();
        check(p.station.receiving()==41000 && !ui.enabled("cook.tool") && moves.isEmpty() && sent.isEmpty(),
                "A missing external destination cannot switch to the player inventory");
        oven=saved;t.refresh(hud,true);ui.draw();
        ui.clickHit("cook.tool");
        check(moves.equals(Collections.singletonList("41024:"+main)) && sent.isEmpty(),"Stage the external loaf first "+moves);
        hot.removeItem(41024);add(inv,41024,main,505,"bread","",false,0);
        inv.updateItemData(41024,75f,0f,.15f,(short)-1);
        observePair(p,hud);
        check(sent.equals(Collections.singletonList("225/41020/41024")),"Slice up sends the knife and loaf IDs "+sent);
        inv.removeItem(41024);
        add(inv,41025,main,505,"slice of bread","",false,0); observePair(p,hud);
        check(moves.size()==1,"Wait for all new slices");
        add(inv,41026,main,505,"slice of bread","",false,0); observePair(p,hud);
        for(int i=1;i<=2;i++) {
            check(moves.size()==1+i && moves.get(i).endsWith(":41000"),"Deliver new slices to the external output "+moves);
            long id=Long.parseLong(moves.get(i).split(":")[0]);
            check(id==41025 || id==41026,"Never move an older slice");
            inv.removeItem(id);add(hot,id,-1,505,"slice of bread","",false,0);observePair(p,hud);
        }
        check(!p.output.busy() && inventory.getItem(41021)!=null && sent.size()==1,"Slice delivery is complete");
        Recipe skin=recipe(546,"Sausage skin","Cooking",695);
        skin.setActive(ingredient("Knife","Knife",-1,false,940));
        skin.setTarget(ingredient("Bladder","Bladder",-1,false,515));
        register(book,skin,true);r.refresh(book);
        r.pin(r.forCooking(r.lookup((short)-546)));station.reset();
        add(inv,41030,main,515,"bladder","",false,0);t.refresh(hud,true);ui.draw();
        ui.clickHit("receiver.button");ui.clickHit("dest41000");
        check(ui.enabled("cook.prepare") && r.current()==skin,"Learned skin recipe needs no existing skin");
        ui.clickHit("cook.prepare");
        check(sent.size()==2 && sent.get(1).equals("8546/41020/41030"),"Use knife on bladder "+sent);
        inv.removeItem(41030);add(inv,41031,main,695,"sausage skin","",true,0);observePair(p,hud);
        check(moves.size()==4 && moves.get(3).equals("41031:41000"),"A new casing is itself a deliverable container");
        inv.removeItem(41031);add(hot,41031,-1,695,"sausage skin","",true,0);observePair(p,hud);
        check(!p.output.busy() && !sausage.matches(t.items.get(41031L)),"Skin delivery confirmed, not a sausage");
        System.out.println("PASS: Missing external output stays selected, WU 546 stages and delivers a new casing.");
        Recipe hand=recipe(991,"Single hand action","Cooking",538);
        hand.setTarget(ingredient("Bladder","Bladder",-1,false,515));
        register(book,hand,true);r.refresh(book);r.pin(hand);station.reset();
        add(hot,41032,-1,515,"bladder","",false,0);t.refresh(hud,true);ui.draw();
        ui.clickHit("receiver.button");ui.clickHit("dest41000");ui.clickHit("cook.prepare");
        check(moves.size()==5 && moves.get(4).equals("41032:"+main) && sent.size()==2,
                "A one-target hand action also waits for the main inventory");
        hot.removeItem(41032);add(inv,41032,main,515,"bladder","",false,0);observePair(p,hud);
        check(sent.size()==3 && sent.get(2).equals("8991/-1/41032"),"Hand action sends no active tool");
        inv.removeItem(41032);add(inv,41033,main,538,"single hand action","",false,0);observePair(p,hud);
        check(moves.size()==6 && moves.get(5).equals("41033:41000"),"Deliver the hand action result to the original output");
        inv.removeItem(41033);observePair(p,hud);
        check(!p.output.busy(),"Single-target output confirmed");
        inv.removeItem(41027);
        System.out.println("PASS: Hand action with one target uses main inventory then external output.");
        p.recipeSender=old;p.transfer=transport;oven=null;ovenInventory=null;
        for(long id=41020;id<41024;id++)inv.removeItem(id);
        t.refresh(hud,true);r.catalog(false);
        System.out.println("PASS: Danky Slice up 225, confirmed staging, two new slices to external output and raw Breadcrumbs.");
    }

    private static void testCookbooks(RecipeListWindow book,Trace ui) {
        CookPanel p=ui.body.panel;
        CookRecipes recipes=p.recipes;
        p.contents();
        ui.draw();
        check(p.playerBook("Wolfbane").equals("Wolfbane book of recipes"),"Book starts with character name");
        check(!recipes.danky && ui.enabled("catalog.book"),"Personal book is the default");
        Map<Short,Recipe> before=new HashMap<>(recipes.known);
        p.searchName("Full House Pizza");
        ui.draw();
        check(!ui.seen.containsKey("Full House Pizza"),"No reference entries in personal search");
        List<WurmDropdownPopup> menus=CookRecipes.read(CookRecipes.field(HeadsUpDisplay.class,"dropdownPopups"),book.getHud());
        ui.clickHit("catalog.book");
        ChamomiloUiV1DropDown picker=(ChamomiloUiV1DropDown)menus.get(menus.size()-1).dropDown;
        for(float alpha:new float[]{0f,.45f,1f}) picker.renderComponent(null,alpha);
        picker.selectIndex(1);
        ui.draw();
        check(recipes.danky && recipes.sorted.size()==698 && ui.seen.containsKey("Danky's cook book"),"Reference book");
        ui.checkCatalogHeading("Recipes");
        check(recipes.sorted.stream().allMatch(r->CookPreparations.actionId(r)<0),"No reference action IDs");
        check(recipes.sorted.stream().filter(r->recipes.describe(r).isEmpty()).count()==10,"Unfilled cards stay incomplete");
        checkReferenceChoices(recipes);
        Recipe referenceFish=recipes.lookup((short)-524);
        check(CookPreparations.fish(recipes.describe(referenceFish).get(1).link),"Danky's raw fish fillet links to Fillet");
        CookIconProbe.checkPreview(ui);
        p.searchName("Dagwood");ui.draw();ui.clickHit("recipe-668");
        String toppings="details/-668/group/0",meat="details/-668/group/1";
        ui.clickHit(toppings);
        check(ui.hit("details.line3")==null && ui.enabled(meat) && ui.seen.containsKey("Any Cooked Meat"),
                "Folding repeatable ingredients reveals the optional alternatives in the reference preview");
        ui.clickHit(meat);
        check(!ui.seen.containsKey("Any Cooked Meat") && ui.seen.containsKey("Any Butter"),
                "Zero-or-one alternatives fold without hiding unrelated optional items");
        ui.clickHit("details/-668/Optional");
        check(ui.hit(meat)==null && !ui.seen.containsKey("Any Butter"),"Optional section folds independently");
        ui.clickHit("details/-668/Optional");ui.clickHit(toppings);
        int[] view=CookInteractionProbe.hit(p,"details");
        p.move(view[0]+5,view[1]+5);
        for (int i=0;i<32;i++) p.wheel(1);
        ui.draw();
        check(ui.seen.containsKey("Salt (Rock Salt)") && ui.seen.containsKey("Salt (Salty Water)"),
                "Both salt methods appear inside a scrolled alternatives group");
        ui.clickHit("details/-668/salt/22");
        check(!ui.seen.containsKey("Salt (Rock Salt)") && !ui.seen.containsKey("Salt (Salty Water)") &&
                ui.seen.containsKey("Mayonnaise") && ui.enabled(meat) && ui.seen.containsKey("Any Butter"),
                "Nested salt folds independently and scroll stays within the shortened list");
        p.searchName("Full House Pizza");
        for(short id:new short[]{-1355,-1356,-1357}) {
            Recipe card=recipes.lookup(id);
            check(card.getIcon()==562 && ((CookHighResPaint)ui.body.painter).recipeTexture(card,36)==
                    org.wurmhighres.client.NativeItemIcons.overrideByName((short)562,"meal",null,36),"Meal variant uses the same item-0347");
        }
        p.searchIngredient("passata");
        ui.draw();
        ui.click("Full House Pizza");
        check(ui.seen.containsKey("Dough") && ui.seen.containsKey("Passata · 20%") &&
                ui.hit("favorite.-1013")==null,"Pizza preview without native favorite");
        String out=System.getProperty("cook.preview.dir");
        if(out!=null)new CookSnapshotPaint(ui.body).save(out+"/cook-runtime-books.png");
        ui.clickHit("preview.select");
        Recipe pizza=recipes.current();
        check(pizza.getRecipeId()==-1013 && before.equals(recipes.known),"Selection does not teach a recipe");
        check(recipes.lines.stream().anyMatch(l->l.icon==285 && l.zone==CookRecipes.Zone.CONTAINER) &&
                recipes.lines.stream().anyMatch(l->l.icon==289 && l.zone==CookRecipes.Zone.COOKER) &&
                recipes.lines.stream().anyMatch(l->l.ratio==20 && l.icon==582 && l.link!=null) &&
                recipes.lines.stream().filter(l->l.repeatable()).count()==12,"Pizza vessel, oven, ratio and alternatives");
        InventoryMetaWindowControl inv=(InventoryMetaWindowControl)book.getHud().getWorld().getInventoryManager().getPlayerInventory();
        add(inv,39100,-1,285,"baking stone","",true,0);
        add(inv,39101,39100,525,"dough","",false,0);
        add(inv,39102,39100,582,"passata","",false,0);
        add(inv,39103,39100,695,"sausage","",false,0);
        inv.updateItemData(39101,75f,0f,.6f,(short)-1);
        inv.updateItemData(39102,75f,0f,.24f,(short)-1);
        inv.updateItemData(39103,75f,0f,.6f,(short)-1);
        oven=new CookTargets.Node(39104,289,"Oven","oven");
        oven.lit=true;oven.closed=false;oven.distance=2f;
        ovenInventory=null;
        p.targets.refresh(book.getHud(),true);p.station.sync();
        p.station.equip(CookRecipes.Zone.CONTAINER,39100);
        p.station.equip(CookRecipes.Zone.COOKER,39104);
        ui.draw();
        check(ui.enabled("cook.heat"),"Danky pizza ready for real oven action "+ui.seen.keySet());
        noCookControls(ui);
        int pot=p.station.potIndex,heater=p.station.heaterIndex;
        ui.clickHit("remember."+pot+".39100");
        ui.clickHit("remember."+heater+".39104");
        CookPanel fresh=new CookPanel(book);
        fresh.recipes.refresh(book);fresh.recipes.catalog(true);fresh.recipes.pin(fresh.recipes.lookup(pizza.getRecipeId()));
        fresh.targets.refresh(book.getHud(),true);fresh.station.sync();
        check(fresh.station.vessel()==39100 && fresh.station.heater()==39104 &&
                !fresh.station.pinned(pot) && !fresh.station.pinned(heater),"Fresh panel auto-selects available equipment without locks");
        CookPins other=new CookPins();other.use("Test world","Other");
        check(other.get(p.station.key(pot))==0 && other.get(p.station.key(heater))==0,"Kitchen pins are personal");
        oven=new CookTargets.Node(39105,289,"Other oven","oven");
        p.targets.refresh(book.getHud(),true);ui.draw();
        check(p.station.heater()==0 && ui.enabled("remember."+heater+".39104") && !ui.enabled("cook.heat"),
                "A missing pinned oven must not silently switch to another oven");
        ui.clickHit("remember."+heater+".39104");
        ui.clickHit("remember."+pot+".39100");
        other.use("Test world","CookTester");
        check(other.get(p.station.key(pot))==0 && other.get(p.station.key(heater))==0 && p.station.heater()==39105,
                "Unpinning while unavailable persists and permits a replacement");
        System.out.println("PASS: Cookware and oven locks are temporary, unavailable equipment can be unlocked.");
        oven=null;
        ui.clickHit("choose");
        check(!recipes.danky && recipes.sorted.size()==before.size() && recipes.current()==pizza,"Reopen at personal book");
        ui.clickHit("cancel");
        check(recipes.current()==pizza,"Cancel preserves selected reference");
        Recipe learned=recipe(1013,"full house pizza","Hot Food Cooking",678);
        learned.setTarget(ingredient("Native detail","Native detail",-1,false,525));
        register(book,learned,true);
        recipes.refresh(book);
        check(recipes.current()==pizza && recipes.sorted.contains(learned) && !recipes.sorted.contains(pizza),
                "Only the game adds the recipe, without replacing the open card");
        p.contents();
        p.searchName("full house pizza");
        ui.draw();
        ui.clickHit("recipe1013");
        check(ui.seen.containsKey("Native detail"),"Server recipe remains independent");
        ui.clickHit("catalog.book");
        picker=(ChamomiloUiV1DropDown)menus.get(menus.size()-1).dropDown;
        picker.selectIndex(1);
        p.searchName("fire whisky");
        ui.draw();
        ui.click("fire whisky");
        check(ui.seen.containsKey("Incomplete recipe") && !ui.enabled("preview.select"),"No blank recipe selection");
        ui.clickHit("catalog.book");
        ((ChamomiloUiV1DropDown)menus.get(menus.size()-1).dropDown).selectIndex(0);
        ui.draw();
        check(!recipes.danky && !ui.seen.containsKey("fire whisky"),"Return to personal book");
        ui.clickHit("cancel");
        System.out.println("PASS: Two independent cookbooks, 698 Danky cards, search, pizza, game discovery and reopen.");
    }

    private static void checkReferenceChoices(CookRecipes recipes) {
        int cards=0,pairs=0,optional=0;
        for (Recipe r:recipes.sorted) {
            Map<Integer,List<CookRecipes.Line>> choices=new HashMap<>();
            for (CookRecipes.Line line:recipes.describe(r)) {
                if (!line.preparations.isEmpty()) {
                    check("Target".equals(line.role) && "Corn".equals(line.name) && recipes.describe(r).size()==2 &&
                            recipes.matches(r,"","mashed corn"),"One physical target for "+r.getName());
                    choices.put(-1,line.preparations);
                } else if (line.choiceName!=null) choices.computeIfAbsent(line.group,k->new ArrayList<>()).add(line);
            }
            if (!choices.isEmpty()) cards++;
            for (List<CookRecipes.Line> pair:choices.values()) {
                CookRecipes.Line first=pair.get(0);
                String food=first.filter.food==null?"Veg":CookRecipes.equipmentTitle(first.filter.food);
                check(pair.size()==2 && first.name.equals("Chopped "+food) && pair.get(1).name.equals("Mashed "+food) &&
                        first.link.getRecipeId()==-520 && pair.get(1).link.getRecipeId()==-521 &&
                        first.optional()==pair.get(1).optional(),"Incorrect vegetable preparation in "+r.getName());
                if (first.optional()) optional++;
                pairs++;
            }
        }
        check(cards==23 && pairs==30 && optional==6,"Reference preparation coverage "+cards+"/"+pairs+"/"+optional);
        Recipe stock=recipes.lookup((short)-728);
        check(recipes.matches(stock,"","chopped carrot") && recipes.matches(stock,"","mashed onion") &&
                !recipes.matches(stock,"","mashed potato"),"Search uses the concrete prepared vegetable");
        for (short id:new short[]{-788,-888,-867,-868,-912,-913})
            check(recipes.describe(recipes.lookup(id)).stream().noneMatch(l->l.choiceName!=null),
                    "Preserve exact preparation or whole ingredient "+id);
        System.out.println("PASS: "+cards+" reference recipes, "+pairs+" vegetable pairs, "+optional+" optional, exact ingredient search.");
    }

    private static void testHeader(RecipeListWindow book,Trace ui) {
        HighResNativeWindow.Header header=HighResWindowIntegration.skin(book).header;
        int x=book.x,y=book.y,py=header.y+10,px=header.x+160;
        FlexComponent drag=header.getComponentAt(px,py);
        check(drag==header,"Unused header space belongs to the window");
        drag.leftPressed(px,py,1);drag.mouseDragged(px+21,py+13);drag.leftReleased(px+21,py+13);
        check(book.x==x+21 && book.y==y+13,"Header drag moves Cooking");
        book.setPosition(x,y);
        while (px<header.decrease.x && header.getComponentAt(px,py)==header) px++;
        check(px<header.decrease.x,"Parent recipe link remains clickable");
        FlexComponent link=header.getComponentAt(px,py);
        link.leftPressed(px,py,1);link.mouseDragged(px+13,py+24);link.leftReleased(px+13,py+24);
        check(book.x==x+13 && book.y==y+24 && ui.body.panel.recipes.path.size()==2,"Dragging a link does not navigate");
        book.setPosition(x,y);ui.draw();
        System.out.println("PASS: Native drag from header and parent recipe link without accidental navigation.");
    }

    private static void testNearbyBin(RecipeListWindow book,Trace ui,Recipe diced) {
        CookPanel p=ui.body.panel;
        HeadsUpDisplay hud=book.getHud();
        InventoryMetaWindowView contents=hud.getWorld().getInventoryManager().getPlayerInventory();
        InventoryMetaWindowControl inv=(InventoryMetaWindowControl)contents;
        add(inv,26000,-1,20,"inventory","",true,0);
        add(inv,26001,26000,241,"backpack","",true,0);
        contents.getItem(26001).setMaterialId(MATERIAL_LEATHER);
        add(inv,26002,26001,81,"knife","W97C91",false,0);
        contents.getItem(26002).setMaterialId(MATERIAL_IRON);
        inv.updateItemData(26002,81.25f,0f,.3f,(short)-1);
        add(inv,26003,26000,503,"meat","",false,0);
        oven=new CookTargets.Node(26010,468,"food storage bin","food storage bin");
        oven.distance=1.7f;
        ovenInventory=new InventoryMetaWindowManager().getPlayerInventory();
        InventoryMetaWindowControl fsb=(InventoryMetaWindowControl)ovenInventory;
        add(fsb,26011,-1,503,"meat","18x",false,0);
        ovenInventory.getItem(26011).setMaterialId(MATERIAL_MEAT_INSECT);
        for(int i=0;i<101;i++)add(fsb,26100+i,-1,357,"carrot","2x",false,0);
        CookPanel.RecipeSender old=p.recipeSender;CookOutput.Transport transport=p.transfer;
        List<String> moves=new ArrayList<>(),sent=new ArrayList<>();
        p.recipeSender=(a,b,c)->sent.add(c.getId()+"/"+a+"/"+b[0]);p.transfer=(a,b)->moves.add(b+":"+a);
        p.recipes.pin(diced);p.targets.refresh(hud,true);ui.draw();
        ui.clickHit("receiver.button");ui.clickHit("dest26010");
        check(ui.enabled("cook.prepare") && !ui.seen.containsKey("Out of reach"),"Reachable 1.7m FSB: "+ui.seen.keySet());
        check(p.station.blocker(26003,26010).isEmpty(),"Bulk storage is not a 100-slot bag");
        CookChoices.Option knife=p.targets.choices.list(p.targets,p.recipes.currentLines.get(0)).get(0);
        check(knife.label("Inventory").equals("knife, iron (W97C91) · backpack, leather · Ql 81.25 Dam 0.00"),knife.label("Inventory"));
        check(new CookInventory().visible(p.targets,26010).stream().anyMatch(r->r.name.equals("meat, insect (18x)")),"Native count suffix");
        String out=System.getProperty("cook.preview.dir");
        if(out!=null)new CookSnapshotPaint(ui.body).save(out+"/cook-runtime-diced-fsb.png");
        ui.clickHit("cook.prepare");
        check(moves.equals(Collections.singletonList("26011:26000")) && sent.isEmpty(),"Withdraw before dicing");
        answerOne(p);
        fsb.removeItem(26011);add(fsb,26011,-1,503,"meat","17x",false,0);
        ovenInventory.getItem(26011).setMaterialId(MATERIAL_MEAT_INSECT);
        observePair(p,hud);check(sent.isEmpty(),"Do not use the unrelated carried meat");
        add(inv,26012,26000,503,"meat","",false,0);contents.getItem(26012).setMaterialId(MATERIAL_MEAT_INSECT);
        observePair(p,hud);observePair(p,hud);
        check(sent.equals(Collections.singletonList("8510/26002/26012")),"Dicing uses the knife and new meat only: "+sent);
        inv.removeItem(26012);add(inv,26013,26000,503,"diced meat","",false,0);observePair(p,hud);
        check(moves.size()==2 && moves.get(1).equals("26013:26010"),"Move result to the chosen FSB");
        inv.removeItem(26013);observePair(p,hud);
        check(!p.output.busy(),"Confirm diced meat before the merged FSB row arrives");
        testCookingQueue(ui,hud,inv,fsb,moves,sent);
        oven=null;ovenInventory=null;
        for(long id=26003;id>=26000;id--)inv.removeItem(id);
        p.recipeSender=old;p.transfer=transport;p.targets.refresh(hud,true);
        System.out.println("PASS: Nearby 1.7 m FSB with 102 rows, native knife name, one withdrawal, Diced meat and delivery.");
    }

    private static void queueLimit(HeadsUpDisplay hud,int limit) {
        try {
            MindLogicCalculator calculator=new MindLogicCalculator(hud);
            CookRecipes.field(MindLogicCalculator.class,"maxNumberOfActions").setInt(calculator,limit);
            CookRecipes.field(HeadsUpDisplay.class,"mindLogicCalculator").set(hud,limit==0?null:calculator);
        } catch (IllegalAccessException e) {throw new AssertionError(e);}
    }

    private static void noCookControls(Trace ui) {
        check(ui.hit("cook.prepare")==null && ui.queueLights.isEmpty() && ui.hit("cook.queue.0")==null,
                "No Cook button, queue numbers or click targets expected");
    }

    private static void lights(Trace ui,int used,int limit) {
        check(ui.body.panel.output.queued()==used && ui.body.panel.queueLimit()==limit,"Actual queue usage and capacity");
        if (used==0 && ui.hit("cook.prepare")==null) {
            noCookControls(ui);
            return;
        }
        check(ui.queueLights.size()==limit && ui.hit("cook.prepare")!=null,"Cook and visible capacity "+ui.queueLights);
        for(int i=0;i<limit;i++)check(ui.queueLights.get(i)==(i<used),"Light order "+ui.queueLights);
    }

    private static void testCookingQueue(Trace ui,HeadsUpDisplay hud,InventoryMetaWindowControl inv,
            InventoryMetaWindowControl fsb,List<String> moves,List<String> sent) {
        CookPanel p=ui.body.panel;
        for(int width:new int[]{140,220,262,372,500}) for(int limit=1;limit<=11;limit++) {
            CookQueueBar bar=new CookQueueBar(limit,width);
            for(int i=0;i<limit;i++) {
                check(bar.left(i)>=0 && bar.left(i)+bar.cellW<=width && bar.top(i)+bar.cellH<=bar.height,"Queue fits the inventory");
                for(boolean bold:new boolean[]{false,true}) {
                    java.awt.Rectangle ink=CookTypography.ink(bar.numbers[i],bar.pixels,bold,true);
                    int base=CookTypography.baseline(bar.cellH,bar.pixels,true);
                    check(ink.width<=bar.cellW-4 && base+ink.y>=0 && base+ink.y+ink.height<=bar.cellH,"Queue numeral fits");
                }
            }
        }
        moves.clear();sent.clear();
        queueLimit(hud,3);ui.draw();lights(ui,0,3);
        ui.clickHit("select.1.button");ui.clickHit("item.26011");
        ui.clickHit("cook.prepare");lights(ui,1,3);
        ui.clickHit("cook.prepare");lights(ui,2,3);
        Object button=ui.hit("cook.prepare");
        Runnable stale=CookRecipes.read(CookRecipes.field(button.getClass(),"click"),button);
        ui.clickHit("cook.prepare");lights(ui,3,3);
        check(!ui.enabled("cook.prepare") && ui.seen.containsKey("Cooking queue full"),"Disable Cook at the player limit");
        ui.clickHit("cook.prepare");stale.run();ui.draw();lights(ui,3,3);
        check(moves.equals(Collections.singletonList("26011:26000")) && sent.isEmpty(),"No native batch, even on stale release");
        WurmCookWindow.eventMessage(hud,":Event","Insufficient materials to make Diced meat.");
        check(p.output.queued()==3,"An Event during withdrawal cannot reject an unsent job");
        reopen(hud.getRecipeListWindow(),ui);
        lights(ui,3,3);
        check(moves.size()==1 && sent.isEmpty() && p.station.receiving()==26010 && p.station.item(1).id==26011,
                "Opening the active queue preserves bulk, receiver and jobs without a second request");
        queueLimit(hud,10);ui.draw();lights(ui,3,10);
        check(ui.enabled("cook.prepare"),"Re-evaluate live Mind Logic capacity");
        int[] first=CookInteractionProbe.hit(p,"cook.queue.0"),last=CookInteractionProbe.hit(p,"cook.queue.9");
        int[] cook=CookInteractionProbe.hit(p,"cook.prepare");
        check(first[2]==33 && first[3]==32 && last[0]-first[0]==9*37 && last[1]==first[1] &&
                first[1]>cook[1]+cook[3] && first[1]<cook[1]+cook[3]+20,"One Build menu row below the footer");
        String out=System.getProperty("cook.preview.dir");
        if(out!=null)new CookSnapshotPaint(ui.body).save(out+"/cook-runtime-queue.png");
        queueLimit(hud,3);ui.draw();
        ui.clickHit("receiver.button");ui.clickHit("dest26000");
        for(int i=0;i<3;i++) {
            check(moves.size()==2*i+1 && moves.get(i*2).equals("26011:26000"),"One withdrawal per job "+moves);
            answerOne(p);
            long piece=26020+i*2;
            fsb.removeItem(26011);add(fsb,26011,-1,503,"meat",(16-i)+"x",false,0);
            ovenInventory.getItem(26011).setMaterialId(MATERIAL_MEAT_INSECT);
            observePair(p,hud);ui.draw();lights(ui,3-i,3);
            check(sent.size()==i,"Wait for the physical unit");
            add(inv,piece,26000,503,"meat","",false,0);
            hud.getWorld().getInventoryManager().getPlayerInventory().getItem(piece).setMaterialId(MATERIAL_MEAT_INSECT);
            observePair(p,hud);ui.draw();lights(ui,3-i,3);
            check(sent.size()==i+1 && sent.get(i).equals("8510/26002/"+piece),"Actual unit, saved knife "+sent);
            inv.removeItem(piece);add(inv,piece+1,26000,503,"diced meat","",false,0);
            observePair(p,hud);ui.draw();lights(ui,3-i,3);
            check(moves.size()==2*i+2 && moves.get(i*2+1).equals((piece+1)+":26010"),"Original output before next job");
            inv.removeItem(piece+1);observePair(p,hud);ui.draw();lights(ui,2-i,3);
        }
        check(moves.size()==6 && sent.size()==3,"Exactly three compound jobs");
        System.out.println("PASS: Local FIFO, live player capacity, stale release, one withdrawal/action/delivery per click, saved output.");

        moves.clear();sent.clear();
        for(int i=0;i<3;i++) {
            add(inv,26040+i,26000,503,"meat","",false,0);
            inv.updateItemData(26040+i,70-i*10,0,.3f,(short)-1);
        }
        observePair(p,hud);ui.draw();
        ui.clickHit("select.1.button");ui.clickHit("foldProduct."+ui.product(26003));ui.clickHit("item.26003");
        for(int i=0;i<3;i++)ui.clickHit("cook.prepare");
        lights(ui,3,3);
        inv.removeItem(26003);add(inv,26050,26000,503,"diced meat","",false,0);
        observePair(p,hud);ui.draw();lights(ui,0,3);
        check(sent.equals(Collections.singletonList("8510/26002/26003")) && moves.isEmpty() &&
                ui.seen.containsKey("Selected ingredient used. Queue cleared"),"Manual depletion clears every repeat without substitution");
        inv.removeItem(26050);
        ui.clickHit("select.1.button");ui.clickHit("source.26000");
        sent.clear();
        for(int i=0;i<3;i++)ui.clickHit("cook.prepare");
        lights(ui,3,3);
        inv.removeItem(26041); // A queued AUTO-PICK has to recheck the selected source.
        add(inv,26043,26000,503,"meat","",false,0);
        inv.updateItemData(26043,68,0,.3f,(short)-1);
        for(int i=0;i<3;i++) {
            long selected=i==1?26043:26040+i;
            check(sent.size()==i+1 && sent.get(i).equals("8510/26002/"+selected),"Automatic source in QL order "+sent);
            inv.removeItem(selected);
            add(inv,26051+i,26000,503,"diced meat","",false,0);
            p.tick(false,true,CookPanel.now()+1000*(i+1));ui.draw();lights(ui,2-i,3);
        }
        check(moves.isEmpty(),"No extra transfers in main inventory");
        for(int i=0;i<3;i++)inv.removeItem(26051+i);
        testQueueStop(ui,hud,inv,fsb,moves,sent);
        for(int i=0;i<2;i++)add(inv,26060+i,26000,503,"meat","",false,0);
        observePair(p,hud);ui.draw();sent.clear();
        ui.clickHit("cook.prepare");ui.clickHit("cook.prepare");lights(ui,2,3);
        p.output.observePair(p.targets,CookPanel.now()+31000);ui.draw();lights(ui,0,3);
        check(sent.size()==1 && ui.seen.containsKey("Cooking unconfirmed"),"No repeat or follow-up after an unconfirmed action");
        inv.removeItem(26060);inv.removeItem(26061);
        queueLimit(hud,0);
        System.out.println("PASS: Whole queue cleared after manual consumption, AUTO-PICK by QL, hidden-window ticks, direct inventory receipts.");
    }

    private static void escape(HeadsUpDisplay hud) {
        com.wurmonline.client.console.ActionClass key=com.wurmonline.client.console.ActionClass.STOP_OR_MAIN_MENU;
        hud.getWorld().getPlayer().toggleKey(key,true);
        hud.getWorld().getPlayer().toggleKey(key,false);
    }

    private static void nativeProgress(HeadsUpDisplay hud,String action) {
        try {CookRecipes.field(HeadsUpDisplay.class,"actionString").set(hud,action);}
        catch (IllegalAccessException e) {throw new AssertionError(e);}
    }

    private static void testQueueStop(Trace ui,HeadsUpDisplay hud,InventoryMetaWindowControl inv,
            InventoryMetaWindowControl fsb,List<String> moves,List<String> sent) {
        CookPanel p=ui.body.panel;
        for(int i=0;i<3;i++)add(inv,26070+i,26000,503,"meat","",false,0);
        observePair(p,hud);ui.draw();sent.clear();moves.clear();
        for(int i=0;i<3;i++)ui.clickHit("cook.prepare");
        lights(ui,3,3);
        nativeProgress(hud,"Dicing");escape(hud);ui.draw();lights(ui,2,3);
        check(CookLayoutProbe.stops==1 && CookLayoutProbe.menus==0 && sent.size()==1,"Esc key-down cancels exactly one job");
        p.tick(false,true,CookPanel.now()+600);
        check(sent.size()==1,"No next action before native STOP completes");
        nativeProgress(hud,null);
        p.tick(false,true,CookPanel.now()+1100);
        check(sent.equals(Arrays.asList("8510/26002/26070","8510/26002/26071")),"Next queued item after cancellation "+sent);
        inv.removeItem(26071);add(inv,26074,26000,503,"diced meat","",false,0);
        observePair(p,hud);ui.draw();lights(ui,1,3);
        check(sent.get(2).equals("8510/26002/26072"),"Preserved last job");
        inv.removeItem(26072);add(inv,26075,26000,503,"diced meat","",false,0);
        observePair(p,hud);ui.draw();lights(ui,0,3);
        escape(hud);
        check(CookLayoutProbe.menus==1 && CookLayoutProbe.stops==1,"Empty queue leaves the normal main menu intact");
        inv.removeItem(26070);inv.removeItem(26074);inv.removeItem(26075);

        for(int i=0;i<3;i++)add(inv,26080+i,26000,503,"meat","",false,0);
        sent.clear();observePair(p,hud);ui.draw();
        ui.clickHit("receiver.button");ui.clickHit("dest26010");
        for(int i=0;i<3;i++)ui.clickHit("cook.prepare");
        inv.removeItem(26080);add(inv,26083,26000,503,"diced meat","",false,0);
        observePair(p,hud);ui.draw();lights(ui,3,3);
        check(moves.equals(Collections.singletonList("26083:26010")),"One result in transit");
        escape(hud);ui.draw();lights(ui,2,3);
        escape(hud);ui.draw();lights(ui,1,3);
        p.tick(false,true,CookPanel.now()+500);
        check(sent.size()==1 && moves.size()==1,"Repeated Escape preserves the delivery wait");
        inv.removeItem(26083);p.tick(false,true,CookPanel.now()+1000);
        check(sent.equals(Arrays.asList("8510/26002/26080","8510/26002/26082")),"Only the last job should start");
        inv.removeItem(26082);add(inv,26084,26000,503,"diced meat","",false,0);
        observePair(p,hud);inv.removeItem(26084);observePair(p,hud);ui.draw();lights(ui,0,3);
        check(moves.equals(Arrays.asList("26083:26010","26084:26010")) && CookLayoutProbe.stops==1,
                "No duplicate delivery or STOP during delivery");
        inv.removeItem(26081);moves.clear();
        ui.clickHit("receiver.button");ui.clickHit("dest26000");
        System.out.println("PASS: Two Esc presses during delivery drop two jobs and keep the last job.");

        sent.clear();observePair(p,hud);ui.draw();
        ui.clickHit("select.1.button");ui.clickHit("item.26011");
        ui.clickHit("cook.prepare");ui.clickHit("cook.prepare");ui.clickHit("cook.prepare");
        escape(hud);ui.draw();lights(ui,2,3);
        Map<String,String> form=new HashMap<>();
        form.put("items","2147483647");form.put("numstext","");form.put("id","9182");
        check(p.bulk.answer(form,true,CookPanel.now(),(fields,action)->check("0".equals(fields.get("items")),"Cancel native bulk form")),
                "Late quantity prompt cannot take a unit");
        p.tick(false,true,CookPanel.now()+500);
        check(moves.size()==2 && sent.isEmpty(),"New bulk request only after the previous question was dismissed");
        answerOne(p);
        escape(hud);ui.draw();lights(ui,1,3);
        check(moves.size()==2,"Wait for the move that is already on the wire");
        fsb.removeItem(26011);add(fsb,26011,-1,503,"meat","13x",false,0);
        ovenInventory.getItem(26011).setMaterialId(MATERIAL_MEAT_INSECT);
        add(inv,26076,26000,503,"meat","",false,0);
        hud.getWorld().getInventoryManager().getPlayerInventory().getItem(26076).setMaterialId(MATERIAL_MEAT_INSECT);
        p.tick(false,true,CookPanel.now()+1000);
        check(moves.size()==3 && sent.isEmpty(),"Discard the cancelled withdrawal receipt, no recipe sent");
        answerOne(p);escape(hud);ui.draw();lights(ui,0,3);
        p.tick(false,true,CookPanel.now()+6000);
        check(!p.output.busy() && CookLayoutProbe.menus==1 && CookLayoutProbe.stops==1,"Transfers never send STOP or open the menu");
        nativeProgress(hud,"Mining");escape(hud);nativeProgress(hud,null);
        check(CookLayoutProbe.stops==2 && CookLayoutProbe.menus==1,"Native Escape still stops unrelated work when Cook is idle");
        inv.removeItem(26076);
        add(inv,26077,26000,503,"meat","",false,0);
        observePair(p,hud);ui.draw();ui.clickHit("select.1.button");ui.clickHit("source.26000");
        inv.removeItem(26077);observePair(p,hud);
        System.out.println("PASS: Real Esc binding, one native STOP, next job after idle, empty menu, delayed bulk question and move.");
    }

    private static void testBulkForm(HeadsUpDisplay hud,CookPanel p) {
        InventoryMetaWindowManager manager=hud.getWorld().getInventoryManager();
        manager.addWindow(26500L,"food storage bin");
        InventoryMetaWindowControl fsb=manager.getWindow(26500L);
        add(fsb,26501,0,643,"salt (5x)","",false,0);
        oven=new CookTargets.Node(26500,468,"food storage bin","food storage bin");
        ovenInventory=(InventoryMetaWindowView)fsb;
        p.targets.refresh(hud,true);
        check(p.targets.bulk(26501) && new CookRecipes.Line("Active","Salt",CookRecipes.Zone.INGREDIENT,(short)643,null)
                .matches(p.targets.items.get(26501L)),"Count suffix on a storage row");
        CookLayoutProbe.server=new com.wurmonline.client.comm.SimpleServerConnectionClass(null);
        String bml="border{null;null;scroll{vertical='true';horizontal='false';varray{rescale='true';"
                +"passthrough{id='id';text='625'};text{text='How many items do you wish to remove?'};"
                +"input{text='';id='numstext';maxlength='2'};radio{group='items';id='2147483647';selected='true';text='As many as I can carry'};"
                +"radio{group='items';id='0';text='None'};radio{group='items';id='1';text='1'};button{text='Send';id='submit'}}};null;null;}";
        BmlWindowComponent form=new BmlWindowComponent("Removing items",bml,null);
        check(!CookBulk.receive(hud,form),"Ordinary inventory move stays manual");
        p.bulk.move((a,b)->CookBulk.interrupt(CookLayoutProbe.server),p.targets.main.id,26501);
        check(CookBulk.receive(hud,form) && CookLayoutProbe.answers.equals(Collections.singletonList("625/1/1/submit")),
                "Only Cook answers one native request: "+form.buildOutMap());
        check(!CookBulk.receive(hud,form),"Single use only");
        p.bulk.move((a,b)->{},p.targets.main.id,26501);
        CookBulk.interrupt(CookLayoutProbe.server);
        check(!CookBulk.receive(hud,form) && CookLayoutProbe.answers.size()==1,"Unrelated manual move cancels automation");
        CookLayoutProbe.server=null;
        oven=null;ovenInventory=null;p.targets.refresh(hud,true);
        System.out.println("PASS: Real client BML form, one unit, no manual, repeated or competing answers.");
    }

    private static void answerOne(CookPanel p) {
        Map<String,String> form=new HashMap<>();
        form.put("items","2147483647");form.put("numstext","");form.put("id","9181");
        List<String> replies=new ArrayList<>();
        check(p.bulk.answer(form,true,CookPanel.now(),(fields,action)->replies.add(
                action+"/"+fields.get("id")+"/"+fields.get("items")+"/"+fields.get("numstext"))),"Answer bulk question");
        check(replies.equals(Collections.singletonList("submit/9181/1/1")),"Submit exactly one");
        form.put("items","2147483647");form.put("numstext","");
        check(!p.bulk.answer(form,true,CookPanel.now(),(a,b)->{throw new AssertionError();}),"Never take over a second form");
    }

    private static void bodyHand(InventoryMetaWindowControl equipment,long id,int slot) {
        short body=ItemTypeUtilites.calcProfile(false,true,false,false,false,false,false,false);
        equipment.addItem(id,-2,(short)4,"hand","","",(byte)0,50,0,1,0,(short)-1,1,1,1,body,(byte)0,(byte)0,(byte)slot);
    }

    private static void testCookAction(RecipeListWindow book,Trace ui) {
        CookPanel p=ui.body.panel;
        HeadsUpDisplay hud=book.getHud();
        InventoryMetaWindowView contents=hud.getWorld().getInventoryManager().getPlayerInventory();
        InventoryMetaWindowControl inv=(InventoryMetaWindowControl)contents;
        Recipe bacon=recipe(518,"bacon","cooking",663);
        bacon.setActive(ingredient("Salt","Salt",-1,false,643));
        bacon.setTarget(ingredient("Raw meat fillet (pork)","Raw meat fillet (pork)",-1,false,503));
        register(book,bacon,true);
        p.recipes.refresh(book);p.recipes.pin(bacon);
        CookPanel.RecipeSender previous=p.recipeSender;
        List<String> sent=new ArrayList<>();
        p.recipeSender=(source,ids,action)->sent.add(action.getId()+"/"+source+"/"+Arrays.toString(ids));
        add(inv,24500,-1,20,"inventory","",true,0);
        add(inv,24501,24500,643,"salt","",false,0);
        add(inv,24502,24500,663,"raw bacon","",false,0);
        add(inv,24503,24500,503,"fillet of meat","",false,0);
        contents.getItem(24503).setMaterialId(MATERIAL_MEAT_BEEF);
        add(inv,24504,24500,241,"backpack","Reserve",true,0);
        add(inv,24505,24504,643,"salt","",false,0);
        add(inv,24506,24504,503,"fillet of meat","",false,0);
        contents.getItem(24506).setMaterialId(MATERIAL_MEAT_PORK);
        inv.updateItemData(24501,10.87f,0f,.001f,(short)-1);
        inv.updateItemData(24502,41.34f,0f,.301f,(short)-1);
        queueLimit(hud,8);
        p.targets.refresh(hud,true);p.move(-1,-1);ui.draw();
        noCookControls(ui);
        String out=System.getProperty("cook.preview.dir");
        if(out!=null)new CookSnapshotPaint(ui.body).save(out+"/cook-runtime-bacon-unselected.png");
        check(p.recipes.paired() && ui.hit("book.add0")==null && ui.hit("book.add1")==null &&
                ui.hit("add.item")==null && ui.hit("cook.prepare")==null && ui.seen.containsKey("Output"),
                "No implicit ingredients or Add buttons for a pair");
        CookOutput.Transport previousMove=p.transfer;
        List<String> moves=new ArrayList<>();
        p.transfer=(where,id)->moves.add(id+":"+where);
        add(inv,24507,24500,503,"fillet of meat","",false,0);
        contents.getItem(24507).setMaterialId(MATERIAL_MEAT_PORK);
        inv.updateItemData(24507,38.50f,0f,.3f,(short)-1);
        add(inv,24508,24500,643,"salt","",false,0);
        inv.updateItemData(24508,8f,0f,.001f,(short)-1);
        p.targets.refresh(hud,true);ui.draw();
        ui.clickHit("select.0.button");ui.clickHit("foldProduct."+ui.product(24501));ui.clickHit("item.24501");
        check(ui.colors.get("Salt")==CookPaint.GREEN && ui.hit("cook.prepare")==null,"Only salt is selected");
        noCookControls(ui);
        ui.clickHit("select.1.button");
        check(ui.hit("item.24503")==null && ui.hit("item.24502")==null,"Reject beef and pre-existing bacon");
        ui.clickHit("source.24504");
        p.move(-1,-1);ui.draw();
        check(ui.colors.get("Salt")==CookPaint.GREEN && ui.colors.get("Raw meat fillet (pork)")==CookPaint.GREEN
                && ui.enabled("cook.prepare") && moves.isEmpty(),"Two independent sources without any Add transfer");
        check(ui.hit("cook.tool")==null && ui.hit("book.cook1")==null,"Only a footer Cook");
        lights(ui,0,8);
        check(ui.enabled("cook.queue.7"),"All eight buttons appear with Cook");
        checkCookLayout(ui);
        if(out!=null)new CookSnapshotPaint(ui.body).save(out+"/cook-runtime-bacon-ready.png");
        menuTarget=0;
        ui.clickHit("select.0.button");ui.clickHit("item.24508");
        inv.removeItem(24508);ui.clickHit("cook.prepare");
        check(sent.isEmpty() && ui.hit("cook.prepare")==null,"Do not replace an explicitly selected salt on release");
        noCookControls(ui);
        queueLimit(hud,0);
        ui.clickHit("select.0.button");ui.clickHit("item.24501");
        contents.getItem(24506).setMaterialId(MATERIAL_MEAT_BEEF);
        ui.clickHit("cook.prepare");
        check(sent.isEmpty() && ui.hit("cook.prepare")==null,"Recheck species at dispatch");
        contents.getItem(24506).setMaterialId(MATERIAL_MEAT_PORK);
        p.targets.refresh(hud,true);ui.draw();
        ui.clickHit("select.1.button");ui.clickHit("source.24504");
        ui.click("Cook");
        check(moves.equals(Collections.singletonList("24506:24500")) && sent.isEmpty(),
                "Only the pork is missing from main inventory");
        inv.removeItem(24506);observePair(p,hud);
        check(sent.isEmpty(),"Waiting for the selected pork to arrive");
        add(inv,24506,24500,503,"fillet of meat","",false,0);
        contents.getItem(24506).setMaterialId(MATERIAL_MEAT_PORK);
        observePair(p,hud);
        check(sent.equals(Collections.singletonList("8518/24501/[24506]")) && menuTarget==0 &&
                p.output.busy() && !ui.enabled("cook.prepare"),"Use the selected IDs in main inventory: "+sent);
        ui.clickHit("receiver.button");ui.clickHit("dest24504");
        add(inv,24509,24500,663,"raw bacon","",false,0);
        observePair(p,hud);
        check(p.output.busy() && moves.size()==1,"A fresh item alone is insufficient");
        inv.removeItem(24506);inv.removeItem(24501);observePair(p,hud);observePair(p,hud);
        check(!p.output.busy() && moves.size()==1,"Keep the original main destination even if the UI changed");
        moves.clear();
        testOvenOutput(ui,hud,inv,contents,sent,moves);
        testBulkPair(ui,hud,inv,sent,moves);
        testPairFailure(ui,hud,inv,sent,moves);
        testChestPair(ui,hud,inv,sent,moves);
        p.transfer=previousMove;
        sent.clear();
        for(long id:new long[]{24509,24507,24505,24504,24503,24502,24500})inv.removeItem(id);
        Recipe pastry=recipe(605,"pastry","baking",568);
        pastry.setActive(ingredient("Hand","hand",-1,false,1));
        pastry.getContainers().add(new RecipeIngredient("Pottery bowl",(byte)0,(short)347,(short)-1,false,false,""));
        pastry.addGroup((byte)1,RecipeGroup.INGREDIENT_GROUP_MANDATORY).add(ingredient("Salt","Salt",-1,false,643));
        register(book,pastry,true);p.recipes.refresh(book);p.recipes.pin(pastry);
        add(inv,24510,-1,347,"pottery bowl","",true,0);
        add(inv,24511,24510,643,"salt","",false,0);
        p.targets.refresh(hud,true);p.station.sync();
        check(p.station.equip(CookRecipes.Zone.CONTAINER,24510),"Select the test bowl");
        InventoryMetaWindowControl equipment=(InventoryMetaWindowControl)hud.getWorld().getInventoryManager().getPlayerEquipment();
        bodyHand(equipment,24514,7);
        add(inv,24515,-1,4,"hand","",false,0);
        p.targets.refresh(hud,true);ui.draw();
        check(ui.seen.containsKey("Hand unavailable") && !ui.enabled("cook.prepare") && sent.isEmpty(),
                "A left hand or ordinary inventory item is not the native working hand");
        bodyHand(equipment,24516,8);
        p.targets.refresh(hud,true);ui.draw();
        check(p.targets.handId==24516 && !p.targets.items.containsKey(24516L) && ui.enabled("cook.prepare") &&
                ui.scenes.contains("tool-hand") && ui.colors.get("Chef's hand")==CookPaint.GREEN &&
                ui.seen.containsKey("unpin") && !ui.enabled("tool.hand"),"Working hand is fixed outside inventory");
        CookPair stale=new CookPair(p.targets,p.recipes,new CookContents(p.recipes,p.targets,24510),
                24516,null,(a,b)->{throw new AssertionError("Sent a stale hand");});
        equipment.removeItem(24516);bodyHand(equipment,24517,8);
        ui.clickHit("cook.prepare");
        check(sent.isEmpty() && !p.output.busy(),"Revalidate hand on click");
        stale.advance(p.targets,p.transfer,CookPanel.now());
        check("Hand unavailable".equals(stale.error),"Queued preparation cannot reuse a stale hand");
        ui.clickHit("cook.prepare");
        check(sent.equals(Collections.singletonList("8605/24517/[24510]")) && menuTarget==0,
                "Use the current character's working hand on the selected bowl: "+sent);
        add(inv,24512,24510,643,"salt","",false,0);
        ui.clickHit("cook.prepare");
        check(sent.size()==1 && !ui.enabled("cook.prepare"),"A vessel still rejects excess ingredients");
        inv.removeItem(24512);inv.removeItem(24511);observePair(p,hud);
        check(p.output.queued()==1,"Do not release the bowl until its result arrives");
        add(inv,24513,24510,568,"pastry","",false,0);observePair(p,hud);
        check(!p.output.busy(),"Direct vessel result releases one slot");
        inv.removeItem(24513);inv.removeItem(24510);
        inv.removeItem(24515);equipment.removeItem(24514);equipment.removeItem(24517);
        p.recipeSender=previous;
        check(CookPreparations.actionId(recipe(2000,"invalid","Cooking",1))<0,"Do not send non-recipe IDs");
        System.out.println("PASS: Bacon readiness, scoped and selected IDs, footer and direct Cook, stale inputs, hand recipes and strict bowls.");
    }

    private static void testDairy(RecipeListWindow book,Trace ui) {
        CookPanel p=ui.body.panel;
        HeadsUpDisplay hud=book.getHud();
        InventoryMetaWindowView inventory=hud.getWorld().getInventoryManager().getPlayerInventory();
        InventoryMetaWindowControl inv=(InventoryMetaWindowControl)inventory;
        CookRecipes r=p.recipes;
        CookTargets t=p.targets;
        t.refresh(hud,true);
        long main=t.main.id;
        add(inv,49000,main,511,"pie dish (glowing)","",true,0);
        add(inv,49001,main,266,"cheese drill","",false,0);
        add(inv,49002,main,246,"small barrel","",true,0);
        add(inv,49003,49002,541,"Brown cow milk","",false,0);
        inv.updateItemData(49003,80,0,3f,(short)-1);
        add(inv,49004,main,347,"pottery bowl","",true,0);
        add(inv,49005,49004,541,"milk, cow","",false,0);
        add(inv,49006,49004,501,"carrot","Brown cow milk",false,0);
        add(inv,49007,49004,541,"chocolate milk","cow milk",false,0);
        add(inv,49008,49004,541,"sheep milk (warm)","",false,0);
        add(inv,49009,49004,541,"buffalo milk","",false,0);
        for (long id:new long[]{49003,49005,49007,49008,49009}) inventory.getItem(id).setMaterialId(MATERIAL_DAIRY);
        t.refresh(hud,true);
        CookRecipes reference=new CookRecipes();
        reference.catalog(true);
        Recipe card=reference.lookup((short)-941);
        CookRecipes.Line cheese=reference.describe(card).stream().filter(l->"Cow Cheese".equals(l.name)).findFirst().get();
        check(cheese.link==reference.lookup((short)-566) && reference.matches(card,"","cow cheese") &&
                reference.matches(cheese.link,"cow cheese","cow milk"),"Reference link and searches use the same title");
        long[] milks={49003,49008,49009};
        String[] milkTitles={"Cow Milk","Sheep Milk","Bison Milk"};
        String[] groups={"Any Cheese","Any Butter","Any Cream","Any Whipped Cream","Any Clotted Cream"};
        int[][] ids={{566,567,568},{578,579,580},{577,581,583},{582,584,585},{1078,1079,1080}};
        String[][] results={{"cheese","feta cheese","buffalo cheese"},{"cow butter","sheep butter","bison butter"},
                {"cream","sheep cream","bison cream"},{"whipped cream","whipped sheep cream","whipped bison cream"},
                {"clotted cream","clotted sheep cream","clotted bison cream"}};
        CookIngredientFilter any=CookIngredientFilter.forName("Any Milk");
        check(!any.matches("chocolate milk") && !any.matches("cream") && !any.matches("goat milk") &&
                any.matches("milk") && any.matches("Bison milk") && any.matches("Milk (cow)") &&
                any.matches("Brown cow milk (glowing)"),"Only the three milk families qualify");
        for (int group=0;group<ids.length;group++) {
            CookIngredientFilter all=CookIngredientFilter.forName(groups[group]);
            for (int i=0;i<3;i++) {
                Recipe product=reference.lookup((short)-ids[group][i]);
                check(product.getIcon()==(group==0?561:group==1?609:541),"Dairy icon for "+product.getName());
                CookRecipes.Line input=reference.describe(product).stream().filter(l->l.zone==CookRecipes.Zone.INGREDIENT).findFirst().get();
                check(input.minimumGrams==(group==1?1000:0),"Only butter has a required milk amount in the reference book");
                if (group<3) {
                    check(input.milk && milkTitles[i].equals(input.name),"Milk title for "+product.getName());
                    for (int j=0;j<3;j++) check(input.matches(t.items.get(milks[j]))==(i==j) &&
                            any.matches(t.items.get(milks[j]).getBaseName()),"Milk source for "+product.getName());
                } else check(input.link==reference.lookup((short)-ids[2][i]),"Use the matching cream for "+product.getName());
                for (int j=0;j<3;j++) {
                    String base=results[group][j];
                    add(inv,49010,main,product.getIcon(),base,"",false,0);
                    InventoryMetaItem actual=inventory.getItem(49010);
                    check(all.matches(base) && CookPair.matches(product,null,actual)==(i==j) &&
                            CookProducts.ingredient(CookRecipes.title(product),actual)==(i==j),
                            groups[group]+" / "+product.getName()+" / "+base);
                    inv.removeItem(49010);
                }
                if (group<4) {
                    Recipe actual=recipe(ids[group][i],product.getName(),"dairy food making",product.getIcon());
                    String tool=group==0?"cheese drill":group==2?"spoon":"fork",raw=group==3?"cream":"milk";
                    actual.setActive(ingredient(tool,tool,-1,false,CookRules.icon(tool)));
                    actual.setTarget(ingredient(raw,raw,-1,false,541));
                    CookRecipes nativeBook=new CookRecipes();
                    nativeBook.known.put(actual.getRecipeId(),actual);
                    nativeBook.pin(actual);
                    CookRecipes.Line required=nativeBook.currentLines.get(1);
                    check(required.name.equals(input.name) && required.minimumGrams==input.minimumGrams,
                            "Native and reference milk requirements for "+product.getName());
                    add(inv,49030,main,CookRules.icon(tool),tool,"",false,0);
                    add(inv,49031,49004,541,group==3?results[2][i]:inventory.getItem(milks[i]).getBaseName(),"",false,0);
                    t.refresh(hud,true);
                    t.choices.chooseSupply(CookJug.slot(actual,1,required),49004,new CookChoices.Option(t.items.get(49031L),"",true));
                    CookContents live=new CookContents(nativeBook,t,main,true);
                    check(live.targetItem==49031 && live.problems.isEmpty(),"Use the chosen portion of "+input.name);
                    if (group==1) {
                        CookPair queued=new CookPair(t,nativeBook,live,49030,null,(a,b)->{throw new AssertionError("Sent underweight milk");});
                        inv.updateItemData(49031,80,0,.999f,(short)-1);
                        t.refresh(hud,true);
                        check(!queued.advance(t,(a,b)->{throw new AssertionError("Moved milk");},90) &&
                                "Insufficient materials".equals(queued.error),"Recheck "+input.name+" before dispatch");
                        inv.updateItemData(49031,80,0,1f,(short)-1);
                        t.refresh(hud,true);
                    }
                    List<String> wire=new ArrayList<>();
                    CookPair job=new CookPair(t,nativeBook,live,49030,null,(a,b)->wire.add(a+"/"+b));
                    CookOutput.Transport move=(to,id)->wire.add(id+":"+to);
                    job.advance(t,move,100);
                    check(wire.equals(Collections.singletonList("49030/49031")),"Direct tool action for "+actual.getName());
                    inv.removeItem(49031);
                    add(inv,49032,group<2?main:49004,product.getIcon(),results[group][i],"",false,0);
                    t.refresh(hud,true);
                    check(job.advance(t,move,200) && !job.failed() && wire.size()==1,"Result location for "+actual.getName());
                    inv.removeItem(49032);inv.removeItem(49030);
                }
            }
        }
        Recipe pie=recipe(941,"cottage pie","Baking",668),cow=recipe(566,"cheese (cow)","Dairy food making",561);
        pie.getContainers().add(new RecipeIngredient("pie dish",(byte)0,(short)511,(short)-1,false,false,""));
        pie.addGroup((byte)1,RecipeGroup.INGREDIENT_GROUP_OPTIONAL).add(ingredient("cheese","cheese",566,true,561));
        cow.setActive(ingredient("cheese drill","cheese drill",-1,false,266));
        cow.setTarget(ingredient("milk","milk",-1,false,541));
        register(book,cow,true);register(book,pie,true);
        r.catalog(false);r.refresh(book);r.pin(pie);p.station.reset();p.move(-1,-1);ui.draw();
        check(ui.bookColors.containsKey("Cow Cheese") && r.matches(pie,"","cow cheese") &&
                r.matches(cow,"Cow Cheese","cow milk") && r.matches(cow,"cheese (cow)",""),"Native and legacy dairy names");
        ui.click("Cow Cheese");
        check(r.current()==cow && r.currentName().equals("Cow Cheese") && ui.bookColors.containsKey("Cow Milk") &&
                ui.enabled("select.1.button") && !ui.enabled("cook.prepare"),"Explicit selection before drilling "+ui.seen.keySet());
        check(ui.enabled("book.select1") && ui.hit("book.add1")==null && ui.seen.containsKey("Select milk"),"Select milk in place");
        ui.click("Cow Milk");
        check(ui.hit("item.49003")!=null && ui.hit("item.49005")!=null && ui.hit("item.49006")==null &&
                ui.hit("item.49007")==null && ui.hit("item.49008")==null && ui.hit("item.49009")==null,"Only cow milk in both vessels");
        ui.clickHit("source.49004");
        check(ui.hit("item.49005")==null && ui.hit("item.49003")!=null && p.station.item(1)==null,"Container folds without auto-pick");
        ui.clickHit("item.49003");
        check(p.station.item(1).id==49003 && ui.enabled("cook.prepare") && !ui.seen.containsKey("(AUTO-PICK)"),
                "Choose the actual Brown cow milk row "+ui.seen.keySet());
        String out=System.getProperty("cook.preview.dir");
        check(ui.scenes.contains("food-milk"),"Show the selected milk for cheese too");
        if(out!=null)new CookSnapshotPaint(ui.body).save(out+"/cook-runtime-cow-cheese.png");
        CookPanel.RecipeSender previous=p.recipeSender;
        CookOutput.Transport transport=p.transfer;
        List<String> sent=new ArrayList<>(),moves=new ArrayList<>();
        p.recipeSender=(a,b,c)->sent.add(c.getId()+"/"+a+"/"+b[0]);p.transfer=(a,b)->moves.add(b+":"+a);
        ui.clickHit("cook.prepare");
        check(sent.equals(Collections.singletonList("8566/49001/49003")) && moves.isEmpty(),"Use the drill directly in the barrel "+sent+" "+moves);
        inv.updateItemData(49003,80,0,2f,(short)-1);
        add(inv,49011,main,561,"feta cheese","Cow Cheese",false,0);observePair(p,hud);
        check(p.output.busy() && moves.isEmpty(),"Feta is not cow cheese");
        add(inv,49012,main,561,"cheese","",false,0);observePair(p,hud);
        check(moves.equals(Collections.singletonList("49012:49000")),"Send only the new cow cheese to the pie "+moves);
        WurmCookWindow.eventMessage(hud,":Event","Insufficient materials to make cheese (cow).");
        check(p.output.queued()==1,"An Event cannot cancel delivery of an existing result");
        inv.removeItem(49012);add(inv,49012,49000,561,"cheese","",false,0);observePair(p,hud);
        check(!p.output.busy(),"Confirm delivery to the pie");
        inv.removeItem(49003);add(inv,49013,49002,541,"Brown cow milk","",false,0);
        t.refresh(hud,true);ui.draw();
        check(!ui.enabled("cook.prepare") && p.station.item(1)==null && !ui.scenes.contains("food-milk"),
                "Do not replace missing milk or leave its bucket on the table");
        p.navigate(0);ui.draw();
        check(ui.bookColors.get("Cow Cheese")==CookPaint.GREEN && !r.currentLines.get(1).matches(t.items.get(49011L)),
                "Cottage pie accepts only cow cheese");
        p.recipeSender=previous;p.transfer=transport;
        for(long id:new long[]{49013,49012,49011,49009,49008,49007,49006,49005,49004,49002,49001,49000})inv.removeItem(id);
        t.refresh(hud,true);
        System.out.println("PASS: Cow Cheese in both books, three milks, fifteen dairy products, exact row, drill in place, pie delivery.");
    }

    // Synthetic server recipe with unrelated names and IDs. A tool + liquid
    // action must not rely on the dairy catalogue or a particular vessel.
    private static void testToolOnLiquid(RecipeListWindow book,Trace ui) {
        CookPanel p=ui.body.panel;
        HeadsUpDisplay hud=book.getHud();
        InventoryMetaWindowControl inv=(InventoryMetaWindowControl)hud.getWorld().getInventoryManager().getPlayerInventory();
        CookTargets t=p.targets;
        long main=t.main.id;
        Recipe previousGoal=p.recipes.goal();
        Recipe salt=recipe(1907,"salt","Cooking",643);
        salt.setActive(ingredient("spoon","spoon",-1,false,CookRules.icon("spoon")));
        salt.setTarget(ingredient("water","water",-1,false,540));
        register(book,salt,true);p.recipes.refresh(book);p.recipes.pin(salt);
        add(inv,49100,main,347,"pottery bowl","",true,0);
        add(inv,49101,49100,540,"water (warm)","",false,0);
        add(inv,49102,49100,501,"carrot","water",false,0);
        add(inv,49103,main,CookRules.icon("spoon"),"spoon","",false,0);
        add(inv,49104,main,241,"backpack","Dry goods",true,0);
        t.refresh(hud,true);ui.draw();
        check(p.recipes.toolOnLiquid() && ui.seen.containsKey("Output") && ui.enabled("book.select1") &&
                ui.hit("book.add1")==null && !ui.enabled("cook.prepare"),"Tool + liquid has explicit input and separate output");
        ui.clickHit("receiver.button");
        check(ui.seen.containsKey("Output"),"The destination picker labels the result container");
        ui.clickHit("dest49104");
        ui.clickHit("book.select1");
        check(ui.hit("item.49101")!=null && ui.hit("item.49102")==null,"Only liquid in a mixed bowl");
        ui.clickHit("item.49101");
        int spare=t.mainSlots();
        for(int i=0;i<spare;i++)add(inv,49200+i,main,357,"carrot","",false,0);
        t.refresh(hud,true);ui.draw();
        check(!ui.enabled("cook.prepare") && ui.seen.containsKey("Free inventory slots · 0 / 1"),"Reserve one intermediate slot");
        inv.removeItem(49200);t.refresh(hud,true);ui.draw();
        check(t.mainSlots()==1 && ui.enabled("cook.prepare"),"Exactly one free main slot is sufficient");
        CookPanel.RecipeSender previous=p.recipeSender;
        CookOutput.Transport transport=p.transfer;
        List<String> sent=new ArrayList<>(),moves=new ArrayList<>();
        p.recipeSender=(a,b,c)->sent.add(c.getId()+"/"+a+"/"+b[0]);p.transfer=(a,b)->moves.add(b+":"+a);
        add(inv,49200,main,357,"carrot","",false,0);
        ui.clickHit("cook.prepare");
        check(sent.isEmpty() && moves.isEmpty(),"Recheck the last slot at click time");
        inv.removeItem(49200);t.refresh(hud,true);ui.draw();
        ui.clickHit("cook.prepare");
        check(sent.equals(Collections.singletonList("9907/49103/49101")) && moves.isEmpty(),"Direct action on water, no staging");
        add(inv,49105,main,643,"salt","",false,0);observePair(p,hud);
        check(t.mainSlots()==0 && moves.isEmpty(),"Wait for liquid consumption");
        inv.updateItemData(49101,75f,0f,.5f,(short)-1);observePair(p,hud);
        check(moves.equals(Collections.singletonList("49105:49104")) && t.parents.get(49101L)==49100 &&
                t.parents.get(49102L)==49100,"Only the solid result leaves inventory");
        inv.removeItem(49105);add(inv,49105,49104,643,"salt","",false,0);observePair(p,hud);
        check(t.mainSlots()==1 && !p.output.busy(),"Intermediate slot released after delivery");
        p.recipeSender=previous;p.transfer=transport;
        for(int i=1;i<spare;i++)inv.removeItem(49200+i);
        for(long id:new long[]{49105,49104,49103,49102,49101,49100})inv.removeItem(id);
        p.recipes.pin(previousGoal);
        t.refresh(hud,true);
        System.out.println("PASS: tool on liquid, explicit output, unmoved mixed contents, zero/one slot boundary, recheck and delivery.");
    }

    private static void testWater(RecipeListWindow book,Trace ui) {
        CookPanel p=ui.body.panel;
        HeadsUpDisplay hud=book.getHud();
        InventoryMetaWindowControl inv=(InventoryMetaWindowControl)hud.getWorld().getInventoryManager().getPlayerInventory();
        CookTargets t=p.targets;
        long main=t.main.id;
        Recipe previous=p.recipes.goal();
        add(inv,49400,main,246,"small barrel","",true,0);
        add(inv,49401,49400,540,"salty water","",false,0);
        inv.updateItemData(49401,100,0,11.6f,(short)-1);
        add(inv,49402,49400,540,"water marker","salty water",false,0);
        add(inv,49403,main,314,"measuring jug","",true,0);
        add(inv,49404,main,511,"pottery bowl","",true,0);
        add(inv,49405,49404,642,"flour, rye","",false,0);
        add(inv,49406,49404,643,"salt","",false,0);
        add(inv,49407,49404,609,"butter","",false,0);
        inv.updateItemData(49405,90,0,.300f,(short)-1);
        inv.updateItemData(49406,90,0,.001f,(short)-1);
        inv.updateItemData(49407,90,0,.250f,(short)-1);
        add(inv,49408,main,804,"cauldron","",true,0);
        t.refresh(hud,true);
        CookRecipes ref=new CookRecipes();
        ref.catalog(true);
        check(ref.sorted.contains(CookWater.SALT) && p.recipes.known.containsValue(CookWater.SALT) &&
                ref.matches(CookWater.SALT,"salt","salted water") && ref.matches(CookWater.SALT,"salty water","") &&
                ref.lookup((short)-575)!=CookWater.SALT && ref.matches(ref.lookup((short)-575),"salt","rock salt"),
                "Both salt methods remain searchable");
        int checked=0;
        for (Recipe r:ref.sorted) for (CookRecipes.Line line:ref.describe(r)) {
            if (!"Water".equalsIgnoreCase(line.name)) continue;
            check(CookJug.liquid(r,line) && line.matches(t.items.get(49401L)) && !line.matches(t.items.get(49402L)),
                    "Salty water, never renamed water marker: "+r.getName());
            checked++;
        }
        check(checked==88,"Every Water input in the reference book: "+checked);
        ref.pin(ref.lookup((short)-605));
        check(CookRecipes.usesHand(ref.current()) && ref.sorted.stream().filter(CookRecipes::usesHand).count()==67,
                "Reference cards retain every Hand marker");
        CookRecipes.Line water=ref.currentLines.stream().filter(l->"Water".equals(l.name)).findFirst().get();
        int index=ref.currentLines.indexOf(water);
        t.choices.choose(CookJug.slot(ref.current(),CookJug.JUG,CookJug.TOOL),49403);
        String key=CookJug.slot(ref.current(),index,water);
        t.choices.chooseSupply(key,49400,CookJug.sources(t,water,49404).stream().filter(o->o.id==49401).findFirst().get());
        CookJug m=new CookJug(ref,t,index,0,-1,49404);
        check(m.source==49401 && m.inSource==11600 && m.canFill && m.canPourDirect &&
                "440-661 g".equals(m.range) && CookExact.problem(t,m,49404,500).isEmpty(),
                "Pastry from barrel in Vanilla and Exact: "+m.range+" / "+CookExact.problem(t,m,49404,500));
        m.rememberFill(t,m.sourceOwner,m.sourceName);
        add(inv,49409,49403,540,"salted water (boiling)","",false,0);
        inv.updateItemData(49409,100,0,.5f,(short)-1);
        t.refresh(hud,true);
        m=new CookJug(ref,t,index,0,-1,49404);
        check(m.canPour && m.canDiscard && m.returnTo==49400 && "water".equals(CookArt.key(m.liquidName)),
                "A measured portion retains its barrel and can go into pastry");
        inv.removeItem(49409);
        add(inv,49410,49404,540,"boiling salty water","",false,0);
        inv.updateItemData(49410,100,0,.5f,(short)-1);
        t.refresh(hud,true);
        CookContents pastry=new CookContents(ref,t,49404);
        check(pastry.problems.isEmpty() && pastry.portions.get(water).grams==500,"Ready pastry: "+pastry.problems);
        inv.updateItemName(49410,"water (boiling)");t.refresh(hud,true);
        m=new CookJug(ref,t,index,0,-1,49404);
        check(!m.canPourDirect && "Incompatible contents".equals(CookExact.problem(t,m,49404,50)) &&
                new CookContents(ref,t,49404).problems.isEmpty(),"Both kinds are usable, merging them is forbidden");
        Recipe limited=recipe(1940,"Test","Cooking",643);
        limited.setTarget(ingredient("Salted Water","Water",-1,false,540));
        CookRecipes.Line onlySalted=ref.describe(limited).get(0);
        check(onlySalted.matches(t.items.get(49401L)) && !onlySalted.matches(t.items.get(49410L)) &&
                !CookProducts.ingredient("Boiling water",t.items.get(49401L)) &&
                CookProducts.ingredient("Boiling water",t.items.get(49410L)),"Explicit water constraints survive native groups");
        p.recipes.pin(CookWater.SALT);
        oven=new CookTargets.Node(49415,289,"Oven","oven");
        oven.lit=true;oven.closed=false;oven.distance=2f;
        ovenInventory=null;
        t.refresh(hud,true);
        p.station.sync();
        check(p.station.equip(CookRecipes.Zone.CONTAINER,49408) && p.station.equip(CookRecipes.Zone.COOKER,49415) &&
                CookPreparations.actionId(CookWater.SALT)<0,"Salt uses a heating vessel, never a fake action");
        add(inv,49411,49408,540,"salty water","",false,0);
        inv.updateItemData(49411,90,0,9.999f,(short)-1);t.refresh(hud,true);ui.draw();
        check(!new CookContents(p.recipes,t,49408).problems.isEmpty() && !ui.enabled("cook.heat") &&
                ui.seen.containsKey("Salty Water · "+CookVolumeField.formatted(10000)+" g+"),"Show salt minimum: "+ui.seen.keySet());
        inv.updateItemData(49411,90,0,10f,(short)-1);
        t.refresh(hud,true);ui.draw();
        check(new CookContents(p.recipes,t,49408).problems.isEmpty() && ui.seen.containsKey("Ingredients ready") && ui.enabled("cook.heat"),
                "Exactly ten kilos ready: "+ui.seen.keySet());
        check(ui.scenes.contains("food-sea-salt"),"Salt from water has its own illustration");
        String out=System.getProperty("cook.preview.dir");
        if (out!=null) new CookSnapshotPaint(ui.body).save(out+"/cook-runtime-sea-salt.png");
        CookOutput.Transport transport=p.transfer;
        List<String> moves=new ArrayList<>();
        p.transfer=(dest,id)->moves.add(id+":"+dest);
        ui.clickHit("cook.heat");
        p.transfer=transport;
        check(moves.equals(Collections.singletonList("49408:49415")),"Heat the whole cauldron: "+moves);
        add(inv,49412,49408,357,"carrot","",false,0);t.refresh(hud,true);
        check(!new CookContents(p.recipes,t,49408).problems.isEmpty(),"Salt requires just one stack in cauldron");
        inv.removeItem(49412);
        inv.updateItemName(49411,"water (boiling)");t.refresh(hud,true);
        check(!new CookContents(p.recipes,t,49408).problems.isEmpty(),"Fresh boiling water produces no salt");
        add(inv,49413,49408,643,"salt (hot)","",false,0);
        add(inv,49414,49408,643,"salt","",false,0);t.refresh(hud,true);
        CookTakeOut take=new CookTakeOut(p.recipes,49408,main);
        t.choices.chooseSupply(CookTakeOut.SLOT,49408,null);
        take.refresh(t,0);
        t.choices.clearSupply(CookTakeOut.SLOT);
        check(new CookContents(p.recipes,t,49408).finished && take.results.size()==2 &&
                take.results.stream().allMatch(i->i.getType()==643),"Take only salt, leave fresh water");
        for (int id=49414;id>=49400;id--) if (t.items.containsKey((long)id)) inv.removeItem(id);
        oven=null;
        p.recipes.pin(previous);
        t.refresh(hud,true);
        System.out.println("PASS: 88 Water inputs, salty/boiling Pastry, jug, Exact, no mixing, cauldron minimum and salt recovery.");
    }

    private static void testSaltChoices(RecipeListWindow book,Trace ui,InventoryMetaWindowControl inv) {
        CookPanel p=ui.body.panel;
        CookRecipes recipes=p.recipes;
        Recipe pastry=recipes.current();
        CookTargets t=p.targets;
        HeadsUpDisplay hud=book.getHud();
        Recipe mill=recipe(575,"salt","Milling",643);
        mill.setActive(ingredient("Grindstone","Grindstone",-1,false,CookRules.icon("grindstone")));
        mill.setTarget(ingredient("Rock Salt","Rock Salt",-1,false,610));
        register(book,mill,true);
        Recipe pie=recipe(1941,"Cottage pie","Baking",668);
        pie.getContainers().add(new RecipeIngredient("Pie dish",(byte)0,(short)511,(short)-1,false,false,""));
        pie.addGroup((byte)1,RecipeGroup.INGREDIENT_GROUP_OPTIONAL).add(ingredient("Pastry","Pastry",605,true,568));
        register(book,pie,true);
        recipes.refresh(book);recipes.pin(pie);ui.draw();
        ui.click("Pastry");
        check(recipes.current()==pastry && p.station.equip(CookRecipes.Zone.CONTAINER,24800),"Cottage Pie to Pastry");
        add(inv,24807,t.main.id,610,"rock salt","",false,0);
        add(inv,24808,t.main.id,804,"cauldron","",true,0);
        add(inv,24809,24808,540,"salty water","",false,0);
        inv.updateItemData(24809,90,0,10f,(short)-1);
        inv.removeItem(24801);
        t.refresh(hud,true);ui.draw();
        String header="Salt · One item from group",rock="Salt (Rock Salt)",water="Salt (Salty Water)";
        check(ui.seen.containsKey(header) && ui.seen.containsKey(rock) && ui.seen.containsKey(water) &&
                ui.seen.containsKey("4") && !ui.enabled("book.add1") && !ui.enabled("book.add1.water"),
                "Only ready salt should light both Add buttons: "+ui.seen.keySet());
        int[] saltRow=CookInteractionProbe.hit(p,"book/605/salt/1");
        int sx=saltRow[0]+10,sy=saltRow[1]+saltRow[3]/2;
        ui.body.leftPressed(sx,sy,1);ui.body.leftReleased(sx,sy);ui.draw();
        check(!ui.seen.containsKey(rock) && !ui.seen.containsKey(water) && ui.hit("book.add1")==null &&
                ui.hit("book.add1.water")==null && ui.seen.containsKey("4") && ui.seen.containsKey("Cow Butter"),
                "The salt arrow hides both methods and their hit areas without folding butter");
        ui.click(header);
        add(inv,24801,t.main.id,643,"salt","",false,0);
        inv.updateItemData(24801,100,0,.001f,(short)-1);
        t.refresh(hud,true);ui.draw();
        check(ui.enabled("book.add1") && ui.enabled("book.add1.water"),"The same salt enables both Add buttons");
        String out=System.getProperty("cook.preview.dir");
        if (out!=null) new CookSnapshotPaint(ui.body).save(out+"/cook-runtime-salt-choices.png");
        for (String add:new String[]{"book.add1","book.add1.water"}) {
            ui.clickHit(add);
            check(recipes.current()==pastry && p.station.ingredient==1 && p.station.item(1).id==24801 &&
                    p.station.receiving()==24800 && ui.enabled("add.item"),"Both buttons select the same ready salt and bowl");
        }
        ui.click(rock);
        check(recipes.current()==mill && recipes.toolAndIngredient() && recipes.currentName().equals(rock) &&
                recipes.currentLines.get(1).matches(t.items.get(24807L)) && p.station.receiving()==24800,
                "Grindstone on rock salt delivers to pastry bowl");
        recipes.refresh(book);ui.draw();
        check(recipes.current()==mill && recipes.parentContainer()==24800,"Refresh retains mill");
        ui.clickHit("path.1");
        ui.click(water);
        check(recipes.current()==CookWater.SALT && p.station.equip(CookRecipes.Zone.CONTAINER,24808),
                "Choose the cauldron containing the salty water");
        recipes.refresh(book);ui.draw();
        check(recipes.current()==CookWater.SALT && recipes.currentName().equals(water) &&
                p.station.heaterIndex>=0 && p.station.vessel()==24808 && recipes.parentContainer()==24800,
                "Refresh retains water route and its cauldron: "+recipes.currentName()+" "+p.station.vessel()+" "+recipes.parentContainer());
        ui.clickHit("path.1");
        check(recipes.current()==pastry && p.station.vessel()==24800,"Back to the original bowl");
        inv.removeItem(24801);add(inv,24801,24800,643,"salt","",false,0);
        inv.updateItemData(24801,100,0,.001f,(short)-1);
        t.refresh(hud,true);ui.draw();
        check(ui.bookColors.get(header)==CookPaint.GREEN && new CookContents(recipes,t,24800).byId.size()==3 &&
                !ui.seen.containsKey(rock) && !ui.seen.containsKey(water) && ui.seen.containsKey("×1 · 1 g"),
                "Salt folds automatically and keeps the portion visible");
        ui.click(header);
        recipes.refresh(book);t.refresh(hud,true);ui.draw();
        check(ui.seen.containsKey(rock) && ui.seen.containsKey(water) && ui.hit("book.add1")!=null &&
                ui.hit("book.add1.water")!=null,"A reopened green group survives recipe and inventory refresh");
        ui.click(header);
        inv.removeItem(24801);t.refresh(hud,true);ui.draw();
        check(ui.seen.containsKey(rock) && ui.seen.containsKey(water),"Taking salt out reopens both choices");
        int[] press=ui.seen.get(rock);
        ui.body.leftPressed(press[0],press[1],1);
        add(inv,24801,24800,643,"salt","",false,0);
        inv.updateItemData(24801,100,0,.001f,(short)-1);
        t.refresh(hud,true);ui.draw();
        ui.body.leftReleased(press[0],press[1]);ui.draw();
        check(!ui.seen.containsKey(rock) && ui.hit("book.add1.water")==null && recipes.current()==pastry &&
                p.station.ingredient<0,"Auto-fold during mouse press must not activate the ingredient that moved up");
        for(long id:new long[]{24809,24808,24807})inv.removeItem(id);
        recipes.pin(pastry);t.refresh(hud,true);p.station.sync();p.station.equip(CookRecipes.Zone.CONTAINER,24800);
        p.move(-1,-1);ui.draw();
        CookRecipes ref=new CookRecipes();ref.catalog(true);ref.pin(ref.lookup((short)-605));
        int index=0;
        while (!ref.currentLines.get(index).saltMethods()) index++;
        CookRecipes.Line salt=ref.currentLines.get(index);
        check(ref.saltMill(salt)==ref.lookup((short)-575),"Danky milled salt keeps its recipe");
        ref.chooseStep(index,24800,CookWater.SALT);
        check(ref.current()==CookWater.SALT,"Danky salt from water");
        ref.back();ref.chooseStep(index,24800,ref.saltMill(salt));
        check(ref.current()==ref.lookup((short)-575),"Danky salt from rock");
        System.out.println("PASS: Two salt methods, both Add buttons, one ready portion, mill, cauldron, refresh, original pastry bowl and both books.");
    }

    private static void checkHandCard(Trace ui) {
        WurmCookWindow body=ui.body;
        int width=body.width,height=body.height;
        for (int w:new int[]{900,1280}) {
            body.setLocation(body.x,body.y,w,Math.round(w*716f/1280));
            for (String locale:new String[]{"en","ru","pt-BR","de"}) for (int pixels:new int[]{14,16,18}) {
                Trace view=new Trace(body) {
                    @Override String language() { return locale; }
                    @Override int size() { return pixels; }
                };
                view.draw();
                String label=new CookText().get("Chef's hand",locale);
                int[] card=CookInteractionProbe.hit(body.panel,"tool.hand");
                check(view.seen.containsKey(label) && !view.enabled("tool.hand") &&
                        card[1]+card[3]<body.y+body.height*3/4,"Hand label leaves cuff visible "+locale);
                for (boolean bold:new boolean[]{false,true}) {
                    java.awt.Font f=CookTypography.font(pixels,bold,false);
                    java.awt.Rectangle ink=CookTypography.ink(label,pixels,bold,false);
                    double advance=f.getStringBounds(label,ui.metrics).getWidth();
                    check(f.canDisplayUpTo(label)<0 && Math.max(advance,ink.x+ink.width)-Math.min(0,ink.x)<=card[2]-44,
                            "Hand label fits "+locale+" "+w+" "+pixels);
                }
            }
        }
        body.setLocation(body.x,body.y,width,height);ui.draw();
    }

    private static void testMilkBucket(RecipeListWindow book,Trace ui,InventoryMetaWindowControl inv) {
        CookPanel p=ui.body.panel;
        HeadsUpDisplay hud=book.getHud();
        CookPanel.RecipeSender sender=p.recipeSender;
        List<Long> sent=new ArrayList<>();
        p.recipeSender=(a,b,c)->sent.add(b[0]);
        queueLimit(hud,8);
        add(inv,24891,p.targets.main.id,755,"fork","",false,0);
        add(inv,24892,p.targets.main.id,246,"small barrel","",true,0);
        add(inv,24893,24892,541,"Brown cow milk","",false,0);
        inv.updateItemData(24893,100,0,.999f,(short)-1);
        add(inv,24894,p.targets.main.id,246,"small barrel","",true,0);
        add(inv,24895,24894,541,"Brown cow milk","",false,0);
        inv.updateItemData(24895,80,0,3.125f,(short)-1);
        p.targets.refresh(hud,true);
        p.recipes.pin(book.getRecipe((short)1941));ui.draw();
        ui.click("Pastry");
        check(p.station.equip(CookRecipes.Zone.CONTAINER,24800),"Use the bowl with flour for the butter");
        ui.draw();ui.click("Cow Butter");
        check(!ui.scenes.contains("food-milk") && ui.bookColors.containsKey("Need 1 000 g") &&
                !ui.enabled("cook.prepare"),"Show the requirement before milk is selected");
        ui.click("Cow Milk");ui.clickHit("item.24893");
        String out=System.getProperty("cook.preview.dir");
        check(ui.bookColors.get("Have 999 g · Need 1 000 g")==CookPaint.ERROR && ui.scenes.contains("food-milk") &&
                ui.hit("cook.prepare")!=null && !ui.enabled("cook.prepare") && !ui.enabled("cook.queue.0") &&
                ui.seen.containsKey("Insufficient materials"),"999 g in this barrel is insufficient even with another barrel");
        ui.clickHit("cook.prepare");ui.clickHit("cook.queue.0");lights(ui,0,8);
        check(sent.isEmpty(),"Disabled Cook and queue cells cannot send a butter action");
        if (out!=null) new CookSnapshotPaint(ui.body).save(out+"/cook-runtime-butter-short.png");
        ui.click("Cow Milk");ui.clickHit("item.24895");
        check(ui.bookColors.get("Have 3 125 g · Need 1 000 g")==CookPaint.GREEN && ui.enabled("cook.prepare"),
                "Only the newly selected barrel is shown");
        ui.click("Cow Milk");ui.clickHit("item.24893");
        inv.updateItemData(24893,100,0,1f,(short)-1);
        p.targets.refresh(hud,true);ui.draw();
        check(ui.bookColors.get("Have 1 000 g · Need 1 000 g")==CookPaint.GREEN && ui.enabled("cook.prepare"),
                "Exactly one portion enables butter");
        inv.updateItemData(24893,100,0,.999f,(short)-1);
        ui.clickHit("cook.prepare");
        check(sent.isEmpty() && !ui.enabled("cook.prepare") && !p.output.busy(),"Recheck a previously enabled Cook click");
        inv.updateItemData(24893,100,0,2f,(short)-1);
        p.targets.refresh(hud,true);ui.draw();
        check(ui.enabled("cook.prepare") && ui.scenes.contains("food-milk") && ui.scenes.contains("tool-fork"),
                "Cottage pie > Pastry > Cow Butter shows a milk bucket beside the fork");
        if (out!=null) new CookSnapshotPaint(ui.body).save(out+"/cook-runtime-cow-butter.png");
        int stops=CookLayoutProbe.stops;
        ui.clickHit("cook.queue.1");lights(ui,2,8);
        String refusal="Insufficient materials to make butter (cow).";
        WurmCookWindow.eventMessage(hud,"Local",refusal);
        WurmCookWindow.eventMessage(hud,":Event","Insufficient materials to make sheep butter.");
        WurmCookWindow.eventMessage(hud,":Event","You start to work with the fork on the milk.");
        check(p.output.queued()==2 && sent.size()==1,"Ignore chat, other recipes and ordinary progress");
        WurmCookWindow.eventMessage(hud,":Event",refusal);
        WurmCookWindow.eventMessage(hud,":Event",refusal);
        check(p.output.queued()==1 && sent.size()==1,"Only the submitted job can be refused, no send from Event");
        p.tick(false,true,CookPanel.now());ui.draw();lights(ui,1,8);
        check(sent.equals(Arrays.asList(24893L,24893L)),"Start the remaining job on the next HUD tick");
        WurmCookWindow.eventMessage(hud,":Event",refusal+" (x2)");
        ui.draw();lights(ui,0,8);
        check(!p.output.busy() && ui.enabled("cook.prepare") && ui.seen.containsKey("Insufficient materials") &&
                !ui.seen.containsKey("Ingredients ready") && sent.size()==2 && CookLayoutProbe.stops==stops,
                "Release both refused actions without a timeout, retry or STOP");
        if (out!=null) new CookSnapshotPaint(ui.body).save(out+"/cook-runtime-butter-refused.png");
        inv.updateItemData(24893,100,0,3f,(short)-1);
        ui.clickHit("cook.prepare");lights(ui,1,8);
        check(sent.size()==3 && !ui.seen.containsKey("Insufficient materials"),"A fresh click clears the warning");
        WurmCookWindow.eventMessage(hud,":Event","Not enough of Brown cow milk to make Cow Butter.");
        ui.draw();lights(ui,0,8);
        ui.clickHit("path.1");
        check(!ui.scenes.contains("food-milk"),"Milk must not stay on Pastry");
        p.recipeSender=sender;queueLimit(hud,0);
        for (long id:new long[]{24895,24894,24893,24892,24891}) inv.removeItem(id);
        p.targets.refresh(hud,true);
        p.recipes.pin(book.getRecipe((short)605));p.station.sync();
        check(p.station.equip(CookRecipes.Zone.CONTAINER,24800),"Restore the Pastry bowl");
        p.move(-1,-1);ui.draw();
        System.out.println("PASS: Milk bucket, fork, matched Event failures, next job, immediate retry and cleared selection.");
    }

    private static void testButter(RecipeListWindow book,Trace ui) {
        CookPanel p=ui.body.panel;
        HeadsUpDisplay hud=book.getHud();
        InventoryMetaWindowControl equipment=(InventoryMetaWindowControl)hud.getWorld().getInventoryManager().getPlayerEquipment();
        bodyHand(equipment,24877,8);
        InventoryMetaWindowControl inv=(InventoryMetaWindowControl)hud.getWorld().getInventoryManager().getPlayerInventory();
        Recipe pastry=book.getRecipe((short)605);
        RecipeIngredientGroup butter=new RecipeIngredientGroup("Any butter",(short)609);
        for (String name:new String[]{"bison butter","butter (cow)","sheep butter"}) {
            int id=name.startsWith("bison")?580:name.startsWith("sheep")?579:578;
            Recipe link=recipe(id,name,"dairy food making",609);
            link.setActive(ingredient("fork","fork",-1,false,755));
            link.setTarget(ingredient("milk","milk",-1,false,541));
            register(book,link,true);
            butter.addIngredient("Any butter",(byte)0,(short)609,(short)id,true,false,"");
        }
        RecipeGroup required=pastry.addGroup((byte)2,RecipeGroup.INGREDIENT_GROUP_MANDATORY);
        required.add(ingredient("Flour","Flour",-1,false,642));
        required.add(ingredient("Water","Water",-1,false,540));
        required.add(butter);
        p.recipes.refresh(book);p.recipes.pin(pastry);
        add(inv,24800,-1,347,"pottery bowl","",true,0);
        add(inv,24801,24800,643,"salt","",false,0);
        add(inv,24802,24800,642,"flour","",false,0);
        add(inv,24803,24800,540,"salty water","",false,0);
        inv.updateItemData(24802,75f,0f,.300f,(short)-1);
        inv.updateItemData(24803,61f,0f,.300f,(short)-1);
        p.targets.refresh(hud,true);p.station.sync();
        check(p.station.equip(CookRecipes.Zone.CONTAINER,24800),"Pastry bowl");
        p.move(-1,-1);ui.draw();
        testSaltChoices(book,ui,inv);
        testMilkBucket(book,ui,inv);
        String header="1 item of any:";
        check(ui.bookLeft.get("Bison Butter")-ui.bookLeft.get("Flour")==18 &&
                ui.bookLeft.get("Sheep Butter").equals(ui.bookLeft.get("Bison Butter")),"Indent options by one icon");
        check(ui.colors.get(header)==CookPaint.GOLD && ui.seen.containsKey("4") && !ui.enabled("cook.prepare"),
                "Pastry requires one butter in addition to flour, salt and water: "+ui.seen.keySet());
        add(inv,24804,24800,609,"butter","",false,0);
        inv.updateItemData(24804,75f,0f,.250f,(short)-1);
        inv.updateItemData(24803,61f,0f,.500f,(short)-1);
        p.targets.refresh(hud,true);ui.draw();
        check(ui.bookColors.get(header)==CookPaint.GREEN && ui.seen.containsKey("Cow Butter ×1 · 250 g") &&
                ui.seen.containsKey("Water · 440-661 g") && ui.scenes.contains("tool-hand") &&
                !ui.seen.containsKey("Cow Butter") && !ui.seen.containsKey("Bison Butter") &&
                !ui.seen.containsKey("Sheep Butter") && ui.enabled("cook.prepare"),
                "Valid butter folds to its green heading with the selected portion: "+ui.colors);
        String out=System.getProperty("cook.preview.dir");
        if(out!=null)new CookSnapshotPaint(ui.body).save(out+"/cook-runtime-pastry-one.png");
        ui.click(header);
        check(ui.bookColors.get("Cow Butter")==CookPaint.GREEN && ui.bookColors.get("Sheep Butter")==CookPaint.CREAM &&
                ui.bookColors.get("Bison Butter")==CookPaint.CREAM && !ui.seen.containsKey("Salt (Rock Salt)"),
                "Reopened butter keeps the chosen variety green and leaves salt folded");
        ui.click(header);
        p.move(-1,-1);
        add(inv,24805,24800,609,"bison butter","",false,0);
        inv.updateItemData(24805,75f,0f,.250f,(short)-1);
        p.targets.refresh(hud,true);ui.draw();
        if(out!=null)new CookSnapshotPaint(ui.body).save(out+"/cook-runtime-pastry-extra.png");
        check(ui.bookColors.get(header)==CookPaint.ERROR && ui.bookColors.get("Cow Butter")==CookPaint.ERROR &&
                ui.bookColors.get("Bison Butter")==CookPaint.ERROR && ui.bookColors.get("Sheep Butter")==CookPaint.CREAM &&
                !ui.enabled("cook.prepare"),"Mark both present varieties red: "+ui.bookColors);
        inv.removeItem(24804);add(inv,24806,24800,609,"bison butter","",false,0);
        inv.updateItemData(24806,75f,0f,.250f,(short)-1);
        p.targets.refresh(hud,true);ui.draw();
        check(ui.bookColors.get(header)==CookPaint.ERROR && ui.bookColors.get("Bison Butter")==CookPaint.ERROR &&
                ui.bookColors.get("Cow Butter")==CookPaint.CREAM && !ui.enabled("cook.prepare"),"Two of the same kind are also excess");
        inv.removeItem(24806);p.targets.refresh(hud,true);ui.draw();
        check(ui.colors.get(header)==CookPaint.GREEN && !ui.seen.containsKey("Bison Butter") &&
                ui.enabled("cook.prepare"),"The group folds again after removing the excess");
        int index=0;
        while (!p.station.line(index).name.equals("Bison Butter")) index++;
        check(p.station.line(index).link.getRecipeId()==580,"Butter preparation link retained");
        checkHandCard(ui);
        CookPanel.RecipeSender sender=p.recipeSender;
        List<String> sent=new ArrayList<>();
        p.recipeSender=(a,b,c)->sent.add(c.getId()+"/"+a+"/"+b[0]);
        ui.clickHit("cook.prepare");
        check(sent.equals(Collections.singletonList("8605/24877/24800")) && !ui.enabled("cook.prepare"),
                "Only one hand action on the bowl with flour, salt, water and butter: "+sent);
        for(long id:new long[]{24805,24803,24802,24801})inv.removeItem(id);
        add(inv,24878,p.targets.main.id,568,"rye pastry","",false,0);
        observePair(p,hud);
        check(!p.output.busy() && p.output.failure(pastry).isEmpty(),"Pastry received in main inventory");
        p.recipeSender=sender;
        inv.removeItem(24878);inv.removeItem(24800);
        equipment.removeItem(24877);
        System.out.println("PASS: Pinned working hand, four locales, 440-661 g of water and one Pastry action on the bowl.");
        System.out.println("PASS: One butter group, exact cow/bison/sheep rows, same and mixed duplicates, recovery and links.");
    }

    private static void testVegetables(RecipeListWindow book,Trace ui) {
        CookPanel p=ui.body.panel;
        HeadsUpDisplay hud=book.getHud();
        InventoryMetaWindowControl inv=(InventoryMetaWindowControl)hud.getWorld().getInventoryManager().getPlayerInventory();
        Recipe meal=recipe(1355,"meal (meat)","hot food cooking",562);
        Recipe fried=recipe(735,"fried veg","hot food cooking",1158);
        Recipe chopped=recipe(520,"chopped veg","cooking",1158),mashed=recipe(521,"mashed veg","cooking",1158);
        chopped.setActive(ingredient("knife","knife",-1,false,940));
        chopped.setTarget(ingredient("raw any veg","raw any veg",-1,false,1158));
        mashed.setActive(ingredient("fork","fork",-1,false,755));
        mashed.setTarget(ingredient("raw any veg","raw any veg",-1,false,1158));
        for (Recipe r:Arrays.asList(meal,fried)) {
            r.getContainers().add(new RecipeIngredient("Frying pan",(byte)0,(short)784,(short)-1,false,false,""));
            r.getCookers().add(new RecipeIngredient("Oven",(byte)0,(short)289,(short)-1,false,false,""));
        }
        meal.addGroup((byte)1,RecipeGroup.INGREDIENT_GROUP_MANDATORY).add(ingredient("Any meat","Any meat",-1,false,503));
        RecipeGroup many=meal.addGroup((byte)2,RecipeGroup.INGREDIENT_GROUP_ONE_OR_MORE);
        many.add(ingredient("Raw any veg","Raw any veg",-1,false,1158));
        many.add(ingredient("Any veg","chopped veg",520,true,1158));
        many.add(ingredient("Any veg","fried veg",735,true,1158));
        many.add(ingredient("Any veg","mashed veg",521,true,1158));
        RecipeIngredientGroup choices=ingredient("Any raw any veg","chopped veg",520,true,1158);
        choices.addIngredient("mashed veg",(byte)0,(short)1158,(short)521,true,false,"");
        fried.addGroup((byte)1,RecipeGroup.INGREDIENT_GROUP_MANDATORY).add(choices);
        for (Recipe r:Arrays.asList(meal,fried,chopped,mashed)) register(book,r,true);
        add(inv,24810,-1,784,"frying pan","",true,0);
        p.recipes.refresh(book);p.recipes.pin(meal);
        p.targets.refresh(hud,true);p.station.sync();ui.draw();
        CookSnapshotPaint snapshot=new CookSnapshotPaint(ui.body);
        String preview=System.getProperty("cook.preview.dir");
        if(preview!=null)snapshot.save(preview+"/cook-runtime-meal.png");
        else ui.body.drawPanel(snapshot);
        for(int size:new int[]{36,30}) {
            Object texture=org.wurmhighres.client.NativeItemIcons.overrideByName((short)562,"meal",null,size);
            check(texture!=null && texture==snapshot.recipeIcons.get(size),"Both Meal cards use the inventory texture at "+size+" px");
        }
        System.out.println("PASS: Meal (meat) title and master recipe share the Remastered inventory texture.");
        String repeated="One or more items of any type from below";
        check(ui.seen.containsKey(repeated) && ui.bookLeft.get("Raw any veg")-ui.bookLeft.get("Any meat")==18 &&
                ui.bookLeft.get("Fried Veg").equals(ui.bookLeft.get("Raw any veg")),
                "The repeatable group in Meal uses a one-icon indent: "+ui.bookLeft);
        add(inv,24815,-1,784,"frying pan","",true,0);
        inv.updateItemData(24815,99f,0f,1f,(short)-1);
        p.targets.refresh(hud,true);p.station.sync();
        check(p.station.equip(CookRecipes.Zone.CONTAINER,24810),"Choose the lower-quality pan in Meal");
        ui.draw();ui.click("Fried Veg");
        check(p.recipes.current()==fried && p.station.vessel()==24810 && !p.station.pinned(p.station.potIndex),
                "A compatible subrecipe inherits the actual pan, without pinning it");
        check(p.station.equip(CookRecipes.Zone.CONTAINER,24815),"Choose a different pan for Fried veg");
        ui.draw();ui.clickHit("remember.0.24815");ui.clickHit("path.0");
        check(p.station.vessel()==24810,"Back restores the parent's unpinned vessel");
        ui.click("Fried Veg");
        check(p.station.vessel()==24815 && p.station.pinned(p.station.potIndex),"Child pan pin wins over the parent");
        ui.clickHit("remember.0.24815");ui.clickHit("path.0");ui.click("Fried Veg");
        check(p.station.vessel()==24810,"Unpinning restores inheritance on the next visit");
        inv.removeItem(24815);p.targets.refresh(hud,true);
        String header="1 item of any:";
        p.move(-1,-1);ui.draw();
        check(ui.bookColors.get(header)==CookPaint.GOLD && ui.seen.containsKey("1") &&
                new CookContents(p.recipes,p.targets,24810).problems.size()==1,"Exactly one missing vegetable");
        add(inv,24811,24810,357,"chopped carrot","",false,0);
        p.targets.refresh(hud,true);ui.draw();
        check(ui.bookColors.get(header)==CookPaint.GREEN && !ui.seen.containsKey("Chopped Veg") &&
                !ui.seen.containsKey("Mashed Veg"),"The vegetable choices fold independently of Meal");
        ui.click(header);
        check(ui.bookColors.get("Chopped Veg")==CookPaint.GREEN &&
                ui.bookColors.get("Mashed Veg")==CookPaint.CREAM && new CookContents(p.recipes,p.targets,24810).problems.isEmpty(),
                "Chopped carrot satisfies only the chopped choice: "+ui.bookColors);
        String out=System.getProperty("cook.preview.dir");
        if(out!=null)new CookSnapshotPaint(ui.body).save(out+"/cook-runtime-fried-veg.png");
        p.move(-1,-1);
        add(inv,24812,24810,358,"mashed potato","",false,0);p.targets.refresh(hud,true);ui.draw();
        check(ui.bookColors.get(header)==CookPaint.ERROR && ui.bookColors.get("Chopped Veg")==CookPaint.ERROR &&
                ui.bookColors.get("Mashed Veg")==CookPaint.ERROR,"Two different vegetables are excess");
        inv.removeItem(24811);add(inv,24813,24810,357,"mashed carrot","",false,0);
        p.targets.refresh(hud,true);ui.draw();
        check(ui.bookColors.get(header)==CookPaint.ERROR && ui.bookColors.get("Chopped Veg")==CookPaint.CREAM &&
                ui.bookColors.get("Mashed Veg")==CookPaint.ERROR,"Two mashed vegetables are excess");
        inv.removeItem(24813);p.targets.refresh(hud,true);ui.draw();
        check(ui.bookColors.get(header)==CookPaint.GREEN && !ui.seen.containsKey("Mashed Veg"),
                "One mashed potato is valid and closes the choices");
        ui.click(header);
        check(ui.bookColors.get("Mashed Veg")==CookPaint.GREEN,"Reopening shows the new valid choice");
        ui.click("Chopped Veg");check(p.recipes.current()==chopped && p.station.receiving()==24810,
                "Chopped preparation receives into the pan at the previous level");
        p.recipes.back();p.recipes.back();
        add(inv,24814,24810,357,"chopped carrot","",false,0);p.targets.refresh(hud,true);
        CookContents parent=new CookContents(p.recipes,p.targets,24810);
        check(parent.groupMet.size()==1 && parent.groupExcess.isEmpty(),"The parent meal still accepts several vegetables");
        for(long id:new long[]{24812,24814,24810})inv.removeItem(id);
        System.out.println("PASS: Meal > Fried veg, one-of-two preparation states, duplicates, recovery and one-icon indentation.");
        testChopQueue(ui,hud,inv,chopped);
    }

    private static void testCornflour(RecipeListWindow book,Trace ui) {
        CookPanel p=ui.body.panel;
        CookRecipes r=p.recipes;
        HeadsUpDisplay hud=book.getHud();
        InventoryMetaWindowControl inv=(InventoryMetaWindowControl)hud.getWorld().getInventoryManager().getPlayerInventory();
        Recipe flour=book.getRecipe((short)505);
        flour.setTarget(stockVeg("raw corn"));
        Recipe gravy=recipe(1709,"gravy","hot food cooking",568);
        gravy.getContainers().add(new RecipeIngredient("cauldron",(byte)0,(short)804,(short)-1,false,false,""));
        gravy.addGroup((byte)1,RecipeGroup.INGREDIENT_GROUP_MANDATORY).add(ingredient("cornflour","cornflour",505,true,642));
        register(book,gravy,true);
        Recipe pie=recipe(1710,"cottage pie","baking",568);
        pie.addGroup((byte)1,RecipeGroup.INGREDIENT_GROUP_MANDATORY).add(ingredient("gravy","gravy",1709,true,568));
        register(book,pie,true);
        int corn=CookRules.icon("corn");
        add(inv,43100,-1,20,"inventory","",true,0);
        add(inv,43101,43100,804,"cauldron","",true,0);
        add(inv,43102,43100,800,"grindstone","",false,0);
        add(inv,43103,43100,corn,"corn","",false,0);
        add(inv,43104,43100,714,"mashed carrot","",false,0);
        r.refresh(book);r.pin(pie);r.chooseStep(0);r.chooseStep(1,43101);
        p.targets.refresh(hud,true);p.station.sync();p.move(-1,-1);ui.draw();
        String header="book/505/target/1",heading="1 item of any:";
        check(r.toolAndIngredient() && r.current()==flour && p.station.receiving()==43101 &&
                ui.enabled(header) && ui.seen.containsKey("1") && ui.seen.containsKey("Chopped Corn") &&
                ui.seen.containsKey("Mashed Corn") && !ui.enabled("cook.prepare") && p.station.item(1)==null,
                "One empty Cornflour target, no substitutions: "+ui.seen.keySet());
        String out=System.getProperty("cook.preview.dir");
        if(out!=null)new CookSnapshotPaint(ui.body).save(out+"/cook-runtime-cornflour-choices.png");
        for (String method:new String[]{"Chopped Corn","Mashed Corn"}) {
            ui.click(method);
            r.refresh(book);p.station.sync();ui.draw();
            check(r.currentName().equals(method) && ui.seen.containsKey("raw corn") && p.station.item(1).id==43103,
                    "Preparation keeps its corn filter after refresh: "+ui.seen.keySet());
            ui.clickHit("path.2");
        }
        for (String method:new String[]{"chopped corn","mashed corn"}) {
            add(inv,43105,43101,corn,method,"",false,0);
            inv.updateItemData(43105,100,0,.1f,(short)-1);
            p.targets.refresh(hud,true);ui.draw();
            check(ui.enabled("cook.prepare") && ui.bookColors.get(heading)==CookPaint.GREEN &&
                    !ui.seen.containsKey("Chopped Corn") && !ui.seen.containsKey("Mashed Corn") &&
                    p.station.item(1).id==43105,"Either preparation alone enables milling: "+ui.seen.keySet());
            if (method.startsWith("mashed")) break;
            inv.removeItem(43105);p.targets.refresh(hud,true);ui.draw();
            check(ui.seen.containsKey("Chopped Corn") && !ui.enabled("cook.prepare"),"Reopen after removing corn");
        }
        if(out!=null)new CookSnapshotPaint(ui.body).save(out+"/cook-runtime-cornflour-ready.png");
        add(inv,43106,43101,corn,"chopped corn","",false,0);
        p.targets.refresh(hud,true);ui.draw();ui.clickHit(header);
        check(ui.enabled("cook.prepare") && (ui.bookColors.get("Chopped Corn")==CookPaint.GREEN ^
                ui.bookColors.get("Mashed Corn")==CookPaint.GREEN),"Only the chosen preparation is highlighted");
        boolean chooseMash=p.station.item(1).id==43106;
        ui.clickHit("book.select1."+(chooseMash?521:520));
        long id=chooseMash?43105:43106;
        check(p.station.item(1).id==id && ui.enabled("cook.prepare") &&
                ui.bookColors.get(chooseMash?"Mashed Corn":"Chopped Corn")==CookPaint.GREEN,
                "Choose the other available preparation");
        if(out!=null)new CookSnapshotPaint(ui.body).save(out+"/cook-runtime-cornflour-selected.png");
        List<String> moves=new ArrayList<>(),sent=new ArrayList<>();
        CookPanel.RecipeSender sender=p.recipeSender;
        CookOutput.Transport transfer=p.transfer;
        p.recipeSender=(a,b,c)->sent.add(c.getId()+"/"+a+"/"+Arrays.toString(b));
        p.transfer=(owner,item)->moves.add(item+":"+owner);
        long tool=p.station.selected(0);
        ui.clickHit("cook.prepare");
        check(moves.equals(Collections.singletonList(id+":43100")) && sent.isEmpty(),"Withdraw one portion: "+moves);
        inv.removeItem(id);add(inv,id,43100,corn,chooseMash?"mashed corn":"chopped corn","",false,0);
        observePair(p,hud);
        check(sent.equals(Collections.singletonList("8505/"+tool+"/["+id+"]")),"One grindstone action on one ID: "+sent);
        inv.removeItem(id);add(inv,43107,43100,642,"cornflour","",false,0);observePair(p,hud);
        check(moves.size()==2 && moves.get(1).equals("43107:43101"),"Return flour to Gravy: "+moves);
        inv.removeItem(43107);add(inv,43107,43101,642,"cornflour","",false,0);observePair(p,hud);ui.draw();
        check(!p.output.busy() && p.targets.items.containsKey(chooseMash?43106L:43105L),"Keep the unused corn");
        p.recipeSender=sender;p.transfer=transfer;
        // The inventory root is a node and never appears in targets.items.
        for (long i=43107;i>=43100;i--)
            if (hud.getWorld().getInventoryManager().getPlayerInventory().getItem(i)!=null) inv.removeItem(i);
        r.pin(null);p.targets.refresh(hud,true);p.station.reset();
        check(p.targets.main.id!=43100,"Remove the temporary inventory root after milling");
        System.out.println("PASS: Cornflour uses either corn preparation, one tool action, return flour to Gravy.");
    }

    private static RecipeIngredientGroup stockVeg(String name) {
        RecipeIngredientGroup options=ingredient("any "+name,"chopped veg",520,true,714);
        options.addIngredient("mashed veg",(byte)0,(short)714,(short)521,true,false,"");
        return options;
    }

    private static void testPreparationChoices(RecipeListWindow book,Trace ui) {
        CookPanel p=ui.body.panel;
        CookRecipes r=p.recipes;
        HeadsUpDisplay hud=book.getHud();
        InventoryMetaWindowControl inv=(InventoryMetaWindowControl)hud.getWorld().getInventoryManager().getPlayerInventory();
        Recipe stock=recipe(1728,"stock","hot food cooking",568);
        stock.getContainers().add(new RecipeIngredient("cauldron",(byte)0,(short)804,(short)-1,false,false,""));
        RecipeGroup required=stock.addGroup((byte)1,RecipeGroup.INGREDIENT_GROUP_MANDATORY);
        required.add(ingredient("water","water",-1,false,540));
        required.add(stockVeg("onion"));
        required.add(stockVeg("carrot"));
        RecipeGroup extra=stock.addGroup((byte)2,RecipeGroup.INGREDIENT_GROUP_ONE_OR_MORE);
        extra.add(ingredient("heart","heart",-1,false,516));
        extra.add(ingredient("eye","eye",-1,false,378));
        register(book,stock,true);
        // Earlier inventory fixtures also include onions in equipment and bags.
        for (long id:new long[]{73,921,953,24114})
            if (p.targets.items.containsKey(id)) inv.removeItem(id);
        add(inv,43000,-1,20,"inventory","",true,0);
        add(inv,43001,43000,804,"cauldron","",true,0);
        add(inv,43002,43001,540,"water","",false,0);
        add(inv,43003,43000,501,"pumpkin","onion",false,0);
        inv.updateItemData(43003,99f,0f,1f,(short)-1);
        add(inv,43004,43000,714,"carrot","",false,0);
        add(inv,43005,43000,940,"knife","",false,0);
        add(inv,43006,43000,755,"fork","",false,0);
        r.refresh(book);r.pin(stock);
        p.targets.refresh(hud,true);p.station.sync();
        check(p.station.equip(CookRecipes.Zone.CONTAINER,43001),"Select Stock pot");
        p.move(-1,-1);ui.draw();
        ui.clickHit("remember.0.43001");
        CookRecipes.Line onion=r.currentLines.get(2),mash=r.currentLines.get(3),carrot=r.currentLines.get(4);
        String onionKey="book/1728/group/"+onion.group,carrotKey="book/1728/group/"+carrot.group;
        check(onion.name.equals("Chopped Onion") && mash.name.equals("Mashed Onion") &&
                carrot.name.equals("Chopped Carrot") && r.currentLines.get(5).name.equals("Mashed Carrot") &&
                r.matches(stock,"stock","mashed carrot"),"Each named vegetable has two readable, searchable preparations");
        String choicesPreview=System.getProperty("cook.preview.dir");
        if (choicesPreview!=null) new CookSnapshotPaint(ui.body).save(choicesPreview+"/cook-runtime-stock-choices.png");
        check(ui.seen.containsKey("4") && ui.seen.containsKey("1 item of any:") &&
                ui.enabled(onionKey) && ui.enabled(carrotKey) &&
                onion.group==mash.group && onion.group!=carrot.group && onion.icon==482 && carrot.icon==714 &&
                new CookContents(r,p.targets,43001).problems.size()==3,"Water alone leaves three missing groups: "+ui.seen.keySet());
        ui.clickHit(onionKey);ui.clickHit(carrotKey);ui.clickHit(onionKey);
        check(ui.seen.containsKey(onion.name) && !ui.seen.containsKey(carrot.name) && ui.seen.containsKey("4"),
                "Identical group captions keep independent state when earlier rows move");
        ui.click("Ingredients");ui.click("Ingredients");
        check(!ui.seen.containsKey(carrot.name) && ui.seen.containsKey(onion.name),"Parent preserves child folds");
        ui.clickHit(carrotKey);
        check(!onion.filter.matches("chopped carrot") && !onion.filter.matches("mashed onion") &&
                onion.filter.matches("raw+chopped pile of onion") && !carrot.filter.matches("chopped pumpkin"),
                "Both state and actual vegetable are required");
        ui.click(onion.name);
        check(r.currentName().equals("Chopped Onion") && ui.seen.containsKey("raw onion") &&
                p.station.item(1)==null && !ui.enabled("cook.prepare"),"Never substitute a pumpkin or carrot for a missing onion: "+
                ui.seen.keySet()+" selected="+(p.station.item(1)==null?0:p.station.item(1).id));
        add(inv,43007,43000,482,"onion","",false,0);
        r.refresh(book);p.targets.refresh(hud,true);p.station.sync();ui.draw();
        check(p.station.item(1).id==43007 && p.station.sources(p.station.line(1)).size()==1 &&
                ui.enabled("cook.prepare") && r.currentName().equals("Chopped Onion"),"Refresh keeps the selected onion step");
        ui.clickHit("path.0");
        ui.click(carrot.name);
        check(ui.seen.containsKey("Chopped Carrot") && ui.seen.containsKey("raw carrot") && p.station.item(1).id==43004,
                "Same preparation ID, different required vegetable: "+ui.seen.keySet()+" selected="+p.station.item(1).id);
        String out=System.getProperty("cook.preview.dir");
        if(out!=null)new CookSnapshotPaint(ui.body).save(out+"/cook-runtime-chopped-carrot.png");
        ui.clickHit("path.0");
        ui.click(mash.name);
        check(ui.seen.containsKey("Mashed Onion") && p.station.item(1).id==43007,"Mash inherits the same restriction");
        add(inv,43008,43001,482,"mashed onion","",false,0);
        add(inv,43009,43001,714,"mashed carrot","",false,0);
        p.targets.refresh(hud,true);
        CookTakeOut take=new CookTakeOut(r,43001,43000);
        take.refresh(p.targets,CookPanel.now());
        check(take.count()==1 && take.results.get(0).getId()==43008 &&
                r.matchesResult(p.targets.items.get(43008L)) && !r.matchesResult(p.targets.items.get(43009L)),
                "Take out only the selected vegetable and preparation");
        ui.clickHit("path.0");
        inv.removeItem(43009);
        add(inv,43009,43001,714,"chopped carrot","",false,0);
        add(inv,43010,43001,516,"heart","",false,0);
        add(inv,43011,43001,378,"eye","",false,0);
        add(inv,43012,43000,482,"chopped onion","",false,0);
        p.targets.refresh(hud,true);p.station.sync();ui.draw();
        CookContents good=new CookContents(r,p.targets,43001);
        check(!ui.seen.containsKey(mash.name) && !ui.seen.containsKey(carrot.name) && ui.hit("book.add2")==null &&
                ui.hit("book.add6")==null && ui.hit("book.add7")==null,"All three completed Stock groups fold independently");
        ui.clickHit(onionKey);ui.clickHit(carrotKey);
        check(p.station.vessel()==43001 && good.problems.isEmpty() && good.groupMet.size()==3 && good.occupied(r.currentLines.get(2)) &&
                !ui.enabled("book.add2") && ui.bookColors.get(mash.name)==CookPaint.GREEN &&
                ui.bookColors.get(carrot.name)==CookPaint.GREEN,"One of each vegetable and both repeatable ingredients in the pinned pot");
        ui.clickHit("remember.0.43001");
        p.station.focus(2);
        check(p.station.blocker(43012,43001).equals("Already added"),"A second preparation cannot be added to the same pot");
        inv.removeItem(43009);
        add(inv,43009,43001,482,"chopped onion","",false,0);
        p.targets.refresh(hud,true);
        CookContents wrong=new CookContents(r,p.targets,43001);
        check(wrong.problems.size()==2 && wrong.groupExcess.contains(onion.group) && !wrong.groupMet.contains(carrot.group)
                && wrong.invalid(43008) && wrong.invalid(43009),"Two onion preparations cannot supply one carrot");
        r.pin(book.getRecipe((short)520));
        check(r.currentName().equals("chopped veg") && r.currentLines.get(1).matches(p.targets.items.get(43003L)),
                "Standalone chopped veg still offers pumpkin");
        Recipe meat=recipe(1715,"meat dish","cooking",568);
        Recipe mince=recipe(515,"minced meat","butchering",503);
        RecipeIngredientGroup cuts=ingredient("any raw pork meat","diced meat",510,true,503);
        cuts.addIngredient("minced meat",(byte)0,(short)503,(short)515,true,false,"");
        meat.addGroup((byte)1,RecipeGroup.INGREDIENT_GROUP_MANDATORY).add(cuts);
        mince.setTarget(ingredient("any diced meat","any diced meat",510,true,503));
        r.known.put((short)515,mince);r.known.put((short)1715,meat);r.pin(meat);
        add(inv,43013,43001,503,"minced meat","",false,0);
        hud.getWorld().getInventoryManager().getPlayerInventory().getItem(43013).setMaterialId(MATERIAL_MEAT_PORK);
        p.targets.refresh(hud,true);
        check(r.currentLines.size()==2 && r.currentLines.get(0).choiceName!=null &&
                r.currentLines.get(0).group==r.currentLines.get(1).group && r.currentLines.get(1).link==mince &&
                r.currentLines.get(1).matches(p.targets.items.get(43013L)) && !r.currentLines.get(0).matches(p.targets.items.get(43013L)),
                "Diced and minced share one raw meat slot, keeping different physical states");
        r.chooseStep(1);
        check(r.currentName().equalsIgnoreCase("raw minced meat (pork)") &&
                r.currentLines.get(0).name.equalsIgnoreCase("raw diced meat (pork)"),"Minced pork requires diced pork");
        r.chooseStep(0);
        check(r.currentName().equalsIgnoreCase("raw diced meat (pork)") &&
                r.currentLines.get(1).name.equalsIgnoreCase("raw meat (pork)"),"Diced pork requires whole pork");
        for(long id=43013;id>=43000;id--)inv.removeItem(id);
        r.pin(null);r.refresh(book);p.targets.refresh(hud,true);p.station.reset();
        System.out.println("PASS: Stock groups, exact vegetables, recipe path refresh, nested auto-pick, Take out and raw meat choices.");
    }

    private static void checkProductLabels(Trace ui,String pick,String fold) {
        WurmCookWindow body=ui.body;
        int width=body.width,height=body.height;
        CookText text=new CookText();
        for (int w:new int[]{900,1280}) {
            body.setLocation(body.x,body.y,w,Math.round(w*716f/1280));
            ui.draw();
            ui.clickHit("select.1.button");
            for (String locale:new String[]{"en","pt-BR","de","ru"}) for (int pixels:new int[]{14,16,18}) {
                Trace view=new Trace(body) {
                    @Override String language() {return locale;}
                    @Override int size() {return pixels;}
                };
                view.draw();
                int[] box=CookInteractionProbe.hit(body.panel,pick),group=CookInteractionProbe.hit(body.panel,fold);
                check(view.seen.containsKey(text.get("Select for auto-pick",locale)) && group[0]+group[2]<=box[0],
                        "Separate checkbox and expansion areas "+locale+" "+w);
                for (String key:new String[]{"Select for auto-pick","1 item of any:"}) {
                    String s=text.get(key,locale);
                    boolean picker=key.startsWith("Select");
                    int size=picker?pixels-2:pixels;
                    int available=picker?box[2]-28:new CookLayout(0,0,w,body.height).bookW-49;
                    for (boolean bold:new boolean[]{false,true}) {
                        java.awt.Font f=CookTypography.font(size,bold,false);
                        java.awt.Rectangle ink=CookTypography.ink(s,size,bold,false);
                        double advance=f.getStringBounds(s,ui.metrics).getWidth();
                        check(f.canDisplayUpTo(s)<0 && Math.max(advance,ink.x+ink.width)-Math.min(0,ink.x)<=available,
                                "Localized label fits "+s+" "+pixels+" "+available);
                    }
                }
            }
            body.leftPressed(body.x+2,body.y+2,1);body.leftReleased(body.x+2,body.y+2);
        }
        body.setLocation(body.x,body.y,width,height);ui.draw();
        System.out.println("PASS: Ingredient headings and auto-pick in four locales at two widths and three reading sizes.");
    }

    private static void checkLastPumpkin(Trace ui,HeadsUpDisplay hud,InventoryMetaWindowControl inv,String pick,String fold) {
        CookPanel p=ui.body.panel;
        String carrots="pickProduct."+ui.product(42011);
        String preview=System.getProperty("cook.preview.dir");
        ui.clickHit("select.1.button");
        for (int n=2;n>=1;n--) {
            inv.removeItem(42006-n);
            p.targets.refresh(hud,true);p.station.sync();ui.draw();
            int[] box=CookInteractionProbe.hit(p,pick),tick=ui.seen.get("unpin");
            check(ui.enabled(pick) && ui.enabled(fold) && ui.seen.containsKey("pumpkin ("+n+")") &&
                    tick!=null && tick[0]==box[0]+12 && tick[1]==box[1]+box[3]/2 &&
                    ui.seen.containsKey("Select for auto-pick") && p.station.item(1).id==42007-n &&
                    ui.enabled("item.42013") && ui.hit("item.42006")==null,
                    "Keep only the selected product grouped and checked as it shrinks to "+n);
        }
        if(preview!=null)new CookSnapshotPaint(ui.body).save(preview+"/cook-runtime-last-selected.png");
        ui.clickHit(fold);
        check(ui.enabled("item.42006") && ui.enabled(pick),"The selected last item can be expanded");
        ui.clickHit(fold);ui.clickHit(pick);
        check(ui.hit(pick)==null && ui.hit(fold)==null && ui.enabled("item.42006") &&
                !p.targets.choices.hasAutoPick(p.station.key(1)),"Unchecking the last pumpkin restores its item row");
        if(preview!=null)new CookSnapshotPaint(ui.body).save(preview+"/cook-runtime-last-unchecked.png");

        add(inv,42005,42003,501,"pumpkin","",false,0);
        p.targets.refresh(hud,true);p.station.sync();ui.draw();ui.clickHit(pick);
        inv.removeItem(42005);
        p.targets.refresh(hud,true);p.station.sync();ui.draw();ui.clickHit("select.1.button");
        check(ui.enabled(pick) && ui.seen.containsKey("pumpkin (1)"),"Reopening preserves the selected singleton");
        ui.clickHit(carrots);ui.clickHit("select.1.button");
        check(ui.hit(pick)==null && ui.hit(fold)==null && ui.enabled("item.42006") &&
                ui.enabled(carrots) && p.station.item(1).id==42011,"Switching to carrots releases the last pumpkin");
        if(preview!=null)new CookSnapshotPaint(ui.body).save(preview+"/cook-runtime-last-switched.png");
        add(inv,42005,42003,501,"pumpkin","",false,0);
        add(inv,42004,42003,501,"pumpkin","",false,0);
        inv.updateItemData(42004,90f,0f,1f,(short)-1);
        p.targets.refresh(hud,true);p.station.sync();ui.draw();ui.clickHit(pick);
        System.out.println("PASS: Last pumpkin keeps the checked group until unchecking or switching to carrots.");
    }

    private static void testChopQueue(Trace ui,HeadsUpDisplay hud,InventoryMetaWindowControl inv,Recipe chopped) {
        CookPanel p=ui.body.panel;
        add(inv,42000,-1,20,"inventory","",true,0);
        add(inv,42001,42000,241,"backpack","",true,0);
        add(inv,42002,42001,940,"knife","",false,0);
        add(inv,42003,42000,241,"backpack","vegetables",true,0);
        for(int i=0;i<3;i++)add(inv,42004+i,42003,501,"pumpkin","",false,0);
        add(inv,42007,42000,501,"chopped pumpkin","",false,0);
        add(inv,42011,42003,714,"carrot","",false,0);
        add(inv,42012,42003,714,"carrot","",false,0);
        add(inv,42013,42001,501,"pumpkin","",false,0);
        inv.updateItemData(42011,99.9f,0f,.5f,(short)-1);
        inv.updateItemData(42013,99f,0f,1f,(short)-1);
        inv.updateItemData(42004,90f,0f,1f,(short)-1);
        inv.updateItemName(42004,"pumpkin (glowing)");
        List<String> moves=new ArrayList<>(),sent=new ArrayList<>();
        CookPanel.RecipeSender sender=p.recipeSender;
        CookOutput.Transport transfer=p.transfer;
        p.recipeSender=(a,b,c)->sent.add(c.getId()+"/"+a+"/"+b[0]);
        p.transfer=(a,b)->moves.add(b+":"+a);
        queueLimit(hud,8);
        p.recipes.pin(chopped);p.targets.refresh(hud,true);p.station.sync();ui.draw();
        ui.clickHit("remember.0.42002");
        String pumpkins=ui.product(42004),pick="pickProduct."+pumpkins,fold="foldProduct."+pumpkins;
        ui.clickHit("select.1.button");
        check(ui.enabled(pick) && ui.enabled("pickProduct."+ui.product(42011)) && ui.hit("item.42004")==null &&
                ui.seen.containsKey("pumpkin (3)") && ui.seen.containsKey("carrot (2)") && ui.hit("item.42013")!=null,
                "Only direct siblings of the same product form a group: "+ui.seen.keySet());
        ui.rightClick(fold,42004,42005,42006);
        ui.clickHit(fold);
        check(ui.hit("item.42004")!=null && ui.hit("item.42011")==null &&
                ui.seen.keySet().stream().anyMatch(label->label.startsWith("pumpkin (glowing)")),
                "Only pumpkins are expanded and individual heat labels remain visible: "+ui.seen.keySet());
        inv.updateItemName(42004,"pumpkin");
        p.targets.refresh(hud,true);ui.draw();
        check(ui.hit("item.42004")!=null && ui.hit(fold)!=null,"The same group remains expanded after cooling");
        ui.clickHit("item.42005");
        check(p.station.item(1).id==42005 && !p.targets.choices.hasAutoPick(p.station.key(1)),"Manual item within a group");
        ui.clickHit("select.1.button");ui.clickHit(fold);ui.clickHit(pick);
        check(p.station.item(1).id==42004 && ui.seen.containsKey("(AUTO-PICK)"),"Best pumpkin in this bag only");
        checkLastPumpkin(ui,hud,inv,pick,fold);
        checkProductLabels(ui,pick,fold);
        ui.clickHit("select.1.button");
        String preview=System.getProperty("cook.preview.dir");
        if(preview!=null)new CookSnapshotPaint(ui.body).save(preview+"/cook-runtime-ingredient-groups.png");
        ui.clickHit(pick);
        check(p.station.item(1)==null && !p.targets.choices.hasAutoPick(p.station.key(1)),
                "Unchecking leaves selection open without silently switching product");
        ui.clickHit(pick);
        CookContents chosen=new CookContents(p.recipes,p.targets,42000,true);
        CookPair stale=new CookPair(p.targets,p.recipes,chosen,42002,null,(a,b)->{throw new AssertionError("Wrong queued product");});
        for(int i=0;i<3;i++)ui.clickHit("cook.prepare");
        lights(ui,3,8);
        for(int i=0;i<3;i++) {
            long id=42004+i;
            check(moves.size()==i+1 && moves.get(i).equals(id+":42000") && sent.size()==i,
                    "Withdraw one pumpkin at a time "+moves);
            inv.removeItem(id);add(inv,id,42000,501,"pumpkin","",false,0);
            observePair(p,hud);
            check(sent.size()==i+1 && sent.get(i).equals("8520/42002/"+id),"Saved knife on this pumpkin "+sent);
            if(i==0) {
                inv.removeItem(id);
                add(inv,42008,42000,714,"chopped carrot","",false,0);
                observePair(p,hud);
                check(moves.size()==1 && p.output.queued()==3,"Neither old pumpkin nor unrelated chop confirms this job");
                add(inv,42009,42000,501,"chopped pumpkin","",false,0);
            } else if(i==1) {
                inv.removeItem(id);add(inv,id,42000,501,"raw chopped pumpkin","",false,0);
            } else {
                add(inv,42010,42000,501,"raw+chopped pumpkin","",false,0);
                observePair(p,hud);
                check(p.output.queued()==1,"Wait for consumption after early result");
                inv.removeItem(id);
            }
            observePair(p,hud);ui.draw();lights(ui,2-i,8);
        }
        check(moves.size()==3 && sent.size()==3 && p.output.delivered(chopped),"Exactly three confirmed chops");
        check(p.station.item(1)==null && !ui.enabled("cook.prepare"),"Stop at the last pumpkin even with carrots and another bag");
        ui.clickHit("select.1.button");
        check(ui.hit(pick)==null && ui.hit(fold)==null && ui.hit("item.42006")==null &&
                ui.enabled("pickProduct."+ui.product(42011)) && ui.enabled("item.42013"),
                "The empty group disappears without switching source");
        ui.body.leftPressed(ui.body.x+2,ui.body.y+2,1);ui.body.leftReleased(ui.body.x+2,ui.body.y+2);ui.draw();
        stale.refreshSources(p.targets);
        stale.advance(p.targets,(a,b)->{throw new AssertionError("Never substitute a carrot after refresh");},CookPanel.now());
        check(stale.failed(),"Queued product scope survives source depletion");
        inv.removeItem(42011);inv.removeItem(42012);inv.removeItem(42013);
        System.out.println("PASS: Product folding, direct pick, scoped pumpkin auto-pick, checkbox off, depletion and queued source refresh.");
        check(p.recipes.matchesResult(p.targets.items.get(42009L)) &&
                CookIngredientFilter.prepared("Chopped herb","oleander").matches("chopped oleander") &&
                CookIngredientFilter.prepared("Chopped mushroom","black mushroom").matches("chopped black mushroom") &&
                CookIngredientFilter.prepared("chopped veg","raw pile of garlic").matches("chopped pile of garlic") &&
                !CookIngredientFilter.prepared("chopped veg","pumpkin").matches("mashed pumpkin"),
                "Concrete group products preserve preparation and ingredient");

        for (int count:new int[]{1,4,8}) {
            moves.clear();sent.clear();
            noCookControls(ui);
            check(p.output.queued()==0,"No jobs after the ingredient runs out");
            for (int i=0;i<8;i++) add(inv,42100+i,42003,501,"pumpkin","",false,0);
            observePair(p,hud);ui.draw();
            String key="cook.queue."+(count-1);
            check(ui.enabled("cook.prepare") && ui.enabled(key),"Cook and number ready for "+count);
            ui.clickHit(key);lights(ui,count,8);
            check(moves.size()==1 && sent.isEmpty(),"A batch starts only its first move");
            String out=System.getProperty("cook.preview.dir");
            if (out!=null && count==4) new CookSnapshotPaint(ui.body).save(out+"/cook-runtime-queue-four.png");
            if (count==8) {
                check(!ui.enabled("cook.queue.0") && !ui.enabled(key),"Full queue disables numbers");
                ui.clickHit(key);lights(ui,8,8);
            }
            for (int i=0;i<count;i++) {
                long id=42100+i;
                check(moves.size()==i+1 && moves.get(i).equals(id+":42000"),"Separate AUTO-PICK reservations "+moves);
                inv.removeItem(id);add(inv,id,42000,501,"pumpkin","",false,0);
                observePair(p,hud);
                check(sent.size()==i+1 && sent.get(i).equals("8520/42002/"+id),"Batch chop "+sent);
                inv.removeItem(id);add(inv,id+20,42000,501,"chopped pumpkin","",false,0);
                observePair(p,hud);ui.draw();lights(ui,count-1-i,8);
            }
            check(moves.size()==count && sent.size()==count && p.output.delivered(chopped),"Exact batch "+count);
            for (int i=0;i<8;i++) inv.removeItem(42100+i+(i<count?20:0));
            observePair(p,hud);ui.draw();
            System.out.println("PASS: One click on "+count+" queued and completed "+count+" AUTO-PICK chops in sequence.");
        }

        oven=new CookTargets.Node(42020,468,"food storage bin","food storage bin");
        ovenInventory=new InventoryMetaWindowManager().getPlayerInventory();
        InventoryMetaWindowControl fsb=(InventoryMetaWindowControl)ovenInventory;
        add(fsb,42021,-1,501,"pumpkin (1167x)","",false,0);
        moves.clear();sent.clear();observePair(p,hud);ui.draw();
        ui.clickHit("select.1.button");ui.clickHit("item.42021");
        ui.clickHit("cook.queue.3");lights(ui,4,8);
        ui.clickHit("cook.queue.0");lights(ui,5,8);
        ui.clickHit("cook.queue.7");lights(ui,8,8);
        for(int i=0;i<8;i++) {
            long piece=42030+i;
            answerOne(p);
            fsb.removeItem(42021);add(fsb,42021,-1,501,"pumpkin ("+(1166-i)+"x)","",false,0);
            add(inv,piece,42000,501,"pumpkin","",false,0);
            observePair(p,hud);
            check(sent.size()==i+1 && sent.get(i).equals("8520/42002/"+piece),"Chop the withdrawn unit "+sent);
            inv.removeItem(piece);add(inv,piece+10,42000,501,"chopped pumpkin","",false,0);
            observePair(p,hud);ui.draw();lights(ui,7-i,8);
        }
        check(moves.equals(Collections.nCopies(8,"42021:42000")) && p.output.delivered(chopped),
                "One withdrawal per confirmed FSB chop");
        for(int i=0;i<8;i++) inv.removeItem(42040+i);
        oven=null;ovenInventory=null;
        ui.clickHit("remember.0.42002");
        for(long id:new long[]{42010,42009,42008,42007,42005,42003,42002,42001,42000})inv.removeItem(id);
        p.recipeSender=sender;p.transfer=transfer;queueLimit(hud,0);p.targets.refresh(hud,true);
        System.out.println("PASS: Chopped veg queue, 4 + 1 + 8 capped at eight FSB jobs, pinned knife, new and reused IDs, both receipt orders.");
    }

    private static void observePair(CookPanel p,HeadsUpDisplay hud) {
        p.targets.refresh(hud,true);
        p.output.observePair(p.targets,CookPanel.now());
    }

    private static void testOvenOutput(Trace ui,HeadsUpDisplay hud,InventoryMetaWindowControl inv,
            InventoryMetaWindowView contents,List<String> sent,List<String> moves) {
        CookPanel p=ui.body.panel;
        oven=new CookTargets.Node(24600,289,"Oven","oven");
        ovenInventory=new InventoryMetaWindowManager().getPlayerInventory();
        InventoryMetaWindowControl c=(InventoryMetaWindowControl)ovenInventory;
        add(c,24601,-1,784,"frying pan","Busy",true,0);
        add(c,24602,24601,663,"raw bacon","",false,0);
        add(c,24603,-1,784,"frying pan","Pan A",true,0);
        add(c,24604,-1,784,"frying pan","Pan B",true,0);
        add(c,24605,-1,241,"backpack","",true,0);
        add(inv,24606,24504,643,"salt","",false,0);
        inv.updateItemData(24606,15f,0f,.001f,(short)-1);
        add(inv,24607,24500,503,"fillet of meat","",false,0);
        contents.getItem(24607).setMaterialId(MATERIAL_MEAT_PORK);
        inv.updateItemData(24607,14f,0f,.3f,(short)-1);
        p.targets.refresh(hud,true);ui.draw();
        ui.clickHit("select.0.button");ui.clickHit("source.24504");
        ui.clickHit("select.1.button");ui.clickHit("source.24500");
        ui.clickHit("receiver.button");ui.clickHit("dest24600");
        for (long id=24630;id<24633;id++) {
            add(c,id,-1,804,"cauldron","",true,0);
            add(c,id+10,id,663,"raw bacon","",false,0);
        }
        observePair(p,hud);ui.draw();
        String group="output.distribute.24600:group:804:cauldron";
        ui.clickHit(group);
        check(ui.hit("cook.prepare")!=null && !ui.enabled("cook.prepare") && ui.seen.containsKey("Distribution complete"),
                "Cook is grey when all selected cauldrons already have the result");
        lights(ui,0,p.queueLimit());
        check(!ui.enabled("cook.queue.0"),"Grey Cook keeps the numbers visible and disabled");
        c.removeItem(24641);add(c,24641,24631,357,"carrot","",false,0);observePair(p,hud);ui.draw();
        check(ui.enabled("cook.prepare"),"Another ingredient does not block the bacon result");
        ui.clickHit(group);
        for (long id=24630;id<24633;id++) {c.removeItem(id+10);c.removeItem(id);}
        observePair(p,hud);ui.draw();ui.clickHit("output.distribute");
        check(ui.seen.containsKey("Distribute evenly · 2") && ui.enabled("cook.prepare"),"Only empty pans count");
        String out=System.getProperty("cook.preview.dir");
        if(out!=null)new CookSnapshotPaint(ui.body).save(out+"/cook-runtime-bacon-oven.png");
        ui.clickHit("cook.prepare");
        check(moves.equals(Collections.singletonList("24505:24500")) && sent.size()==1,
                "Stage salt from the selected backpack, not the next QL row");
        inv.removeItem(24505);add(inv,24505,24500,643,"salt","",false,0);
        observePair(p,hud);
        check(sent.size()==2 && sent.get(1).equals("8518/24505/[24507]"),"Two sources choose best eligible items: "+sent);
        inv.removeItem(24507);inv.removeItem(24505);observePair(p,hud);ui.draw();
        check(!ui.enabled("cook.prepare") && p.output.busy(),"Next parts cannot start before the result");
        add(inv,24608,24500,663,"raw bacon","",false,0);observePair(p,hud);ui.draw();
        check(moves.size()==2 && moves.get(1).equals("24608:24603") && !ui.enabled("cook.prepare"),
                "Only the new result moves into the first empty pan: "+moves);
        p.output.observePair(p.targets,CookPanel.now()+6000);ui.draw();
        check(!p.output.busy() && ui.hit("cook.resolve")==null && !ui.enabled("cook.prepare") && moves.size()==2 &&
                ui.colors.get("Output full")==CookPaint.ERROR,"Failed delivery blocks this oven without retry");
        ui.clickHit("cook.prepare");
        check(moves.size()==2 && sent.size()==2 && p.output.full(24600),"Disabled Cook never resends");
        inv.removeItem(24608);add(c,24608,24603,663,"raw bacon","",false,0);
        add(c,24609,24604,663,"raw bacon","",false,0);observePair(p,hud);ui.draw();
        check(!p.output.busy() && ui.hit("cook.prepare")==null && ui.seen.containsKey("No empty pans"),
                "Both automatic sources advance, but a full oven cannot accept a new batch: "+ui.seen.keySet());
        c.removeItem(24609);observePair(p,hud);ui.draw();
        check(ui.enabled("cook.prepare") && p.station.item(0).id==24606 && p.station.item(1).id==24607,
                "Next pair ready only after confirmed delivery and an available pan");
        ui.clickHit("receiver.button");ui.clickHit("dest24500");
        inv.removeItem(24606);inv.removeItem(24607);
        oven=null;ovenInventory=null;
        System.out.println("PASS: Two bag sources, oven distribution, late receipt, blocked full oven without retry.");
    }

    private static void testChestPair(Trace ui,HeadsUpDisplay hud,InventoryMetaWindowControl inv,
            List<String> sent,List<String> moves) {
        CookPanel p=ui.body.panel;
        sent.clear();moves.clear();
        oven=new CookTargets.Node(28200,244,"Chest","large chest");
        ovenInventory=new InventoryMetaWindowManager().getPlayerInventory();
        InventoryMetaWindowControl chest=(InventoryMetaWindowControl)ovenInventory;
        add(chest,28201,-1,643,"salt","",false,0);
        add(inv,28202,24504,503,"fillet of meat","",false,0);
        hud.getWorld().getInventoryManager().getPlayerInventory().getItem(28202).setMaterialId(MATERIAL_MEAT_PORK);
        observePair(p,hud);ui.draw();
        ui.clickHit("select.0.button");ui.clickHit("item.28201");
        ui.clickHit("select.1.button");ui.clickHit("item.28202");
        ui.clickHit("receiver.button");ui.clickHit("dest24504");
        ui.clickHit("cook.prepare");
        check(moves.equals(Collections.singletonList("28201:24500")) && sent.isEmpty(),"Salt from physical chest first");
        chest.removeItem(28201);add(inv,28201,24500,643,"salt","",false,0);ui.draw();
        check(moves.equals(Arrays.asList("28201:24500","28202:24500")) && sent.isEmpty(),
                "Second ingredient leaves output bag for main inventory");
        inv.updateItemParent(28202,24500);ui.draw();
        check(sent.equals(Collections.singletonList("8518/28201/[28202]")),"Both staged, one cook action");
        inv.removeItem(28201);inv.removeItem(28202);add(inv,28203,24500,663,"raw bacon","",false,0);ui.draw();
        check(moves.size()==3 && moves.get(2).equals("28203:24504") && !ui.enabled("cook.prepare"),"Return to chosen bag");
        inv.updateItemParent(28203,24504);ui.draw();
        check(!p.output.busy() && sent.size()==1,"Bag receipt confirmed");
        inv.removeItem(28203);oven=null;ovenInventory=null;
        System.out.println("PASS: Two physical ingredients from chest and output bag, both staged before cooking.");
    }

    private static void testBulkPair(Trace ui,HeadsUpDisplay hud,InventoryMetaWindowControl inv,
            List<String> sent,List<String> moves) {
        CookPanel p=ui.body.panel;
        oven=new CookTargets.Node(24700,468,"Cold room","food storage bin");
        ovenInventory=new InventoryMetaWindowManager().getPlayerInventory();
        InventoryMetaWindowControl fsb=(InventoryMetaWindowControl)ovenInventory;
        add(fsb,24701,-1,643,"salt","5x",false,0);
        add(fsb,24702,-1,503,"fillet of meat","",false,0);
        ovenInventory.getItem(24702).setMaterialId(MATERIAL_MEAT_PORK);
        add(inv,24703,24500,643,"salt","",false,0);
        add(inv,24704,24500,570,"coin","",false,0);
        add(inv,24705,24500,641,"sleep powder","",false,0);
        add(inv,24706,24504,357,"carrot","",false,0);
        observePair(p,hud);ui.draw();
        int spare=p.targets.mainSlots();
        check(spare==95,"Coins, sleep powder and bag contents do not take up main slots: "+spare);
        ui.clickHit("select.0.button");ui.clickHit("item.24701");
        check(ui.scenes.contains("food-salt") && ui.seen.containsKey("salt (5x)"),"Selected FSB salt scene and native name");
        ui.clickHit("select.1.button");ui.clickHit("source.24700");
        ui.clickHit("receiver.button");ui.clickHit("dest24504");
        for (int i=0;i<spare-2;i++)add(inv,25000+i,24500,357,"carrot","",false,0);
        observePair(p,hud);ui.draw();
        check(ui.hit("cook.prepare")==null && ui.seen.containsKey("Free inventory slots · 2 / 3") &&
                moves.size()==2 && sent.size()==2,"Need two withdrawal slots plus a result slot");
        ui.clickHit("select.0.button");ui.clickHit("item.24703");
        check(ui.enabled("cook.prepare"),"One bulk input needs only two slots");
        ui.clickHit("select.0.button");ui.clickHit("item.24701");
        inv.removeItem(25000);observePair(p,hud);ui.draw();ui.clickHit("cook.prepare");
        check(moves.size()==3 && moves.get(2).equals("24701:24500") && sent.size()==2,"Withdraw salt to main first");
        answerOne(p);
        observePair(p,hud);
        check(moves.size()==3 && sent.size()==2 && !ui.enabled("cook.prepare"),"Do not use the pre-existing salt");
        add(inv,24711,24500,643,"salt","",false,0);
        observePair(p,hud);
        check(moves.size()==3 && sent.size()==2,"Wait for the five-unit stack to decrease");
        fsb.removeItem(24701);add(fsb,24701,-1,643,"salt","4x",false,0);
        observePair(p,hud);
        check(moves.size()==4 && moves.get(3).equals("24702:24500") && sent.size()==2,"Withdraw pork to main second");
        answerOne(p);
        fsb.removeItem(24702);add(inv,24712,24500,503,"fillet of meat","",false,0);
        hud.getWorld().getInventoryManager().getPlayerInventory().getItem(24712).setMaterialId(MATERIAL_MEAT_PORK);
        observePair(p,hud);observePair(p,hud);
        check(sent.size()==3 && sent.get(2).equals("8518/24711/[24712]"),"Cook only the two confirmed physical IDs");
        inv.removeItem(24711);inv.removeItem(24712);add(inv,24713,24500,663,"raw bacon","",false,0);
        observePair(p,hud);ui.draw();
        check(moves.size()==5 && moves.get(4).equals("24713:24504") && p.output.busy(),"Send result to the chosen bag");
        inv.removeItem(24713);add(inv,24713,24504,663,"raw bacon","",false,0);observePair(p,hud);
        check(!p.output.busy(),"Completed after bag receipt");
        for (int i=1;i<spare-2;i++)inv.removeItem(25000+i);
        for(long id:new long[]{24703,24704,24705,24706,24713})inv.removeItem(id);
        testQueuedPairs(ui,hud,inv,fsb,sent,moves);
        oven=null;ovenInventory=null;
        System.out.println("PASS: Free slot budget, two bulk withdrawals, physical recipe IDs, confirmed output.");
    }

    private static void testQueuedPairs(Trace ui,HeadsUpDisplay hud,InventoryMetaWindowControl inv,
            InventoryMetaWindowControl fsb,List<String> sent,List<String> moves) {
        CookPanel p=ui.body.panel;
        moves.clear();sent.clear();
        queueLimit(hud,4);
        add(fsb,24702,-1,503,"fillet of meat","2x",false,0);
        ovenInventory.getItem(24702).setMaterialId(MATERIAL_MEAT_PORK);
        observePair(p,hud);ui.draw();
        ui.clickHit("select.0.button");ui.clickHit("item.24701");
        ui.clickHit("select.1.button");ui.clickHit("item.24702");
        ui.clickHit("cook.queue.3");
        lights(ui,2,4);
        check(!ui.enabled("cook.prepare") && !ui.enabled("cook.queue.0"),"Two remaining fillets limit a four-slot queue");
        for (int i=0;i<2;i++) {
            long salt=24720+3*i,pork=salt+1,result=pork+1;
            check(moves.size()==3*i+1 && moves.get(3*i).equals("24701:24500"),"Start only the first withdrawal "+moves);
            answerOne(p);
            fsb.removeItem(24701);add(fsb,24701,-1,643,"salt",(3-i)+"x",false,0);
            add(inv,salt,24500,643,"salt","",false,0);
            observePair(p,hud);ui.draw();lights(ui,2-i,4);
            check(moves.size()==3*i+2 && moves.get(3*i+1).equals("24702:24500") && sent.size()==i,"Second withdrawal stays in the same slot");
            answerOne(p);fsb.removeItem(24702);
            if(i==0) {
                add(fsb,24702,-1,503,"fillet of meat","1x",false,0);
                ovenInventory.getItem(24702).setMaterialId(MATERIAL_MEAT_PORK);
            }
            add(inv,pork,24500,503,"fillet of meat","",false,0);
            hud.getWorld().getInventoryManager().getPlayerInventory().getItem(pork).setMaterialId(MATERIAL_MEAT_PORK);
            observePair(p,hud);ui.draw();lights(ui,2-i,4);
            check(sent.size()==i+1 && sent.get(i).equals("8518/"+salt+"/["+pork+"]"),"One Cook for both physical IDs");
            inv.removeItem(salt);inv.removeItem(pork);
            add(inv,result,24500,663,"raw bacon","",false,0);
            observePair(p,hud);ui.draw();lights(ui,2-i,4);
            check(moves.size()==3*i+3 && moves.get(3*i+2).equals(result+":24504"),"Wait until the backpack receives this result");
            inv.updateItemParent(result,24504);observePair(p,hud);ui.draw();lights(ui,1-i,4);
            inv.removeItem(result);
        }
        queueLimit(hud,0);
        check(moves.size()==6 && sent.size()==2,"Exactly two complete jobs");
        System.out.println("PASS: Two queued Bacon batches from two bulk rows, one slot per four-step job, release only after backpack receipt.");
    }

    private static void testPairFailure(Trace ui,HeadsUpDisplay hud,InventoryMetaWindowControl inv,
            List<String> sent,List<String> moves) {
        CookPanel p=ui.body.panel;
        sent.clear();moves.clear();
        oven=new CookTargets.Node(24900,468,"Cold room","food storage bin");
        ovenInventory=new InventoryMetaWindowManager().getPlayerInventory();
        InventoryMetaWindowControl fsb=(InventoryMetaWindowControl)ovenInventory;
        add(fsb,24901,-1,643,"salt","",false,0);
        add(inv,24902,24500,503,"fillet of meat","",false,0);
        hud.getWorld().getInventoryManager().getPlayerInventory().getItem(24902).setMaterialId(MATERIAL_MEAT_PORK);
        observePair(p,hud);ui.draw();
        ui.clickHit("select.0.button");ui.clickHit("item.24901");
        ui.clickHit("select.1.button");ui.clickHit("item.24902");
        int spare=p.targets.mainSlots();
        for (int i=0;i<spare-2;i++)add(inv,25000+i,24500,357,"carrot","",false,0);
        ui.clickHit("cook.prepare");
        check(moves.equals(Collections.singletonList("24901:24500")),"One bulk ingredient");
        Map<String,String> stale=new HashMap<>();
        stale.put("id","100");stale.put("items","2147483647");stale.put("numstext","");
        check(!p.bulk.answer(stale,true,CookPanel.now()+31000,(m,a)->{throw new AssertionError();}),"Expired question must stay manual");
        p.output.observePair(p.targets,CookPanel.now()+31000);ui.draw();
        check(ui.enabled("cook.prepare") && ui.hit("cook.resolve")==null && ui.seen.containsKey("Transfer unconfirmed") && sent.isEmpty(),
                "A failed withdrawal never starts the action");
        ui.clickHit("cook.prepare");
        answerOne(p);
        fsb.removeItem(24901);add(inv,24903,24500,643,"salt","",false,0);
        add(inv,24904,24500,357,"carrot","",false,0);observePair(p,hud);ui.draw();
        check(!p.output.busy() && ui.hit("cook.resolve")==null && ui.seen.containsKey("Not enough slots") && sent.isEmpty(),"Recheck space after staging");
        check(ui.hit("cook.prepare")==null && ui.seen.containsKey("Free inventory slots · 0 / 1"),
                "Checking cannot bypass a full inventory");
        inv.removeItem(24904);observePair(p,hud);ui.draw();ui.clickHit("cook.prepare");
        check(sent.equals(Collections.singletonList("8518/24903/[24902]")) && moves.size()==2,
                "Reuse the confirmed withdrawal without requesting another");
        p.output.observePair(p.targets,CookPanel.now()+31000);ui.draw();
        check(ui.enabled("cook.prepare") && ui.hit("cook.resolve")==null && ui.seen.containsKey("Cooking unconfirmed") && moves.size()==2,
                "Stalled action releases Cook without repeating the action or moving existing food");
        for(int i=0;i<100;i++)add(inv,25200+i,24504,357,"carrot","",false,0);
        ui.clickHit("cook.prepare");
        check(sent.size()==1 && !ui.enabled("cook.prepare") && ui.seen.containsKey("Output full"),"Recheck output on release");
        inv.removeItem(25200);observePair(p,hud);ui.draw();ui.clickHit("cook.prepare");
        inv.removeItem(24903);inv.removeItem(24902);add(inv,24905,24500,663,"raw bacon","",false,0);
        add(inv,25200,24504,357,"carrot","",false,0);observePair(p,hud);ui.draw();
        check(ui.colors.get("Full · 100/100")==CookPaint.ERROR && ui.hit("cook.resolve")==null && !p.output.busy() &&
                !ui.enabled("cook.prepare") && p.output.full(24504) &&
                moves.size()==2 && sent.size()==2,"Full destination after cooking prevents delivery");
        inv.removeItem(25200);observePair(p,hud);ui.draw();
        check(!p.output.full(24504) && moves.size()==2 && sent.size()==2,"Space restored without resending the previous result");
        inv.removeItem(24905);add(inv,24905,24504,663,"raw bacon","",false,0);observePair(p,hud);
        check(!p.output.busy(),"Specific result received");
        for (int i=0;i<spare-2;i++) inv.removeItem(25000+i);
        for (int i=1;i<100;i++) inv.removeItem(25200+i);
        inv.removeItem(24905);
        oven=null;ovenInventory=null;
        System.out.println("PASS: Interrupted bulk move and craft, red full destination, release without resending.");
    }

    private static void checkCookLayout(Trace ui) {
        WurmCookWindow body=ui.body;
        int width=body.width,height=body.height;
        CookText text=new CookText();
        for (String locale:new String[]{"en","ru","pt-BR","de"}) {
            for (int pixels:new int[]{14,16,18}) for (int w:new int[]{900,1280}) {
                body.setLocation(body.x,body.y,w,Math.round(w*716f/1280));
                String caption=text.get("Cook",locale);
                Trace view=new Trace(body) {
                    int count;
                    @Override String language(){return locale;}
                    @Override int size(){return pixels;}
                    @Override void label(String s,int x,int y,int width,int h,int rgb,boolean bold,boolean center,boolean heading) {
                        super.label(s,x,y,width,h,rgb,bold,center,heading);
                        if (!s.equals(caption))return;
                        check(++count==1,"Duplicate Cook action");
                        for(boolean heavy:new boolean[]{false,true}) {
                            java.awt.Rectangle ink=CookTypography.ink(s,16,heavy,true);
                            int base=CookTypography.baseline(h,16,true);
                            check(ink.width<=width && base+ink.y>=0 && base+ink.y+ink.height<=h,"Cook caption fit "+locale);
                        }
                    }
                };
                view.draw();
                int[] table=CookInteractionProbe.hit(body.panel,"receiver.inventory");
                int[] button=CookInteractionProbe.hit(body.panel,"cook.prepare");
                check(view.seen.containsKey(caption) && button[1]>=table[1]+table[3] &&
                        button[0]>=table[0] && button[0]+button[2]<=table[0]+table[2],
                        "Cook belongs below the selected inventory "+locale+" "+w+" "+pixels);
            }
        }
        body.setLocation(body.x,body.y,width,height);ui.draw();
        System.out.println("PASS: One Cook footer in four languages, two widths and three reading sizes.");
    }

    private static void previewApprovedStates(RecipeListWindow book,WurmCookWindow body) {
        String out=System.getProperty("cook.preview.dir");if(out==null)return;
        Recipe pie=recipe(941,"Cottage pie","Baking",668),gravy=recipe(826,"Gravy","Hot food cooking",568),stock=recipe(728,"Stock","Hot food cooking",568);
        pie.getContainers().add(new RecipeIngredient("Pie dish",(byte)0,(short)351,(short)-1,false,false,""));
        pie.setTarget(ingredient("Gravy","Gravy",826,true,568));
        gravy.setTarget(ingredient("Stock","Stock",728,true,568));
        stock.getContainers().add(new RecipeIngredient("Cauldron",(byte)0,(short)350,(short)-1,false,false,""));
        stock.getCookers().add(new RecipeIngredient("Oven",(byte)0,(short)289,(short)-1,false,false,""));
        stock.setTarget(ingredient("Water","Water",-1,false,540));
        RecipeGroup required=stock.addGroup((byte)1,RecipeGroup.INGREDIENT_GROUP_MANDATORY);
        required.add(stockVeg("onion"));required.add(stockVeg("carrot"));
        RecipeGroup group=stock.addGroup((byte)2,RecipeGroup.INGREDIENT_GROUP_ONE_OR_MORE);
        group.add(ingredient("Heart","Heart",-1,false,516));group.add(ingredient("Eye","Eye",-1,false,378));group.add(ingredient("Gland","Gland",-1,false,379));
        RecipeGroup optional=stock.addGroup((byte)3,RecipeGroup.INGREDIENT_GROUP_OPTIONAL);
        optional.add(ingredient("Thyme","Thyme",-1,false,818));optional.add(ingredient("Salt","Salt",-1,false,349));
        for(Recipe r:Arrays.asList(pie,gravy,stock))register(book,r,true);
        InventoryMetaWindowControl c=(InventoryMetaWindowControl)book.getHud().getWorld().getInventoryManager().getPlayerInventory();
        add(c,22000,-1,350,"cauldron","",true,0);
        add(c,22001,22000,540,"water","",false,0);c.updateItemData(22001,99f,0f,1f,(short)-1);
        add(c,22002,22000,482,"chopped onion","",false,0);c.updateItemData(22002,66.75f,0f,.08f,(short)-1);
        add(c,22003,22000,714,"mashed carrot","",false,0);c.updateItemData(22003,71.5f,0f,.1f,(short)-1);
        add(c,22004,22000,516,"heart","",false,0);c.updateItemData(22004,62.04f,0f,.07f,(short)-1);
        add(c,22010,-1,314,"measuring jug","",true,0);
        add(c,22011,-1,803,"water barrel","",true,0);
        add(c,22012,22011,540,"water","",false,0);c.updateItemData(22012,95f,0f,2f,(short)-1);
        add(c,22020,-1,351,"pie dish","",true,0);
        CookPanel panel=body.panel;panel.recipes.refresh(book);panel.recipes.pin(pie);
        for(int step=0;step<2;step++)for(int i=0;i<panel.recipes.currentLines.size();i++)if(panel.recipes.currentLines.get(i).link!=null){panel.recipes.chooseStep(i);break;}
        oven=new CookTargets.Node(22040,289,"Oven no 2","oven");oven.lit=true;oven.closed=false;oven.distance=3.2f;oven.quality=60f;
        ovenInventory=null;
        panel.targets.refresh(book.getHud(),true);panel.station.sync();
        panel.station.equip(CookRecipes.Zone.CONTAINER,22000);panel.station.equip(CookRecipes.Zone.COOKER,22040);
        int oldW=body.width,oldH=body.height;
        body.setLocation(body.x,body.y,1280,716);
        CookSnapshotPaint snapshot=new CookSnapshotPaint(body);
        Trace groups=new Trace(body);
        groups.draw();
        new CookSnapshotPaint(body).save(out+"/cook-runtime-stock-folded.png");
        groups.clickHit("book/728/group/1");groups.clickHit("book/728/group/2");
        panel.move(-1,-1);
        snapshot.save(out+"/cook-runtime-stock.png");
        for(String vegetable:new String[]{"onion","carrot"}) {
            short icon=CookRules.icon(vegetable);
            check(snapshot.itemIcons.get(vegetable)!=null && snapshot.itemIcons.get(vegetable)==
                    org.wurmhighres.client.NativeItemIcons.overrideByName(icon,vegetable,null,18),
                    "Stock uses the real "+vegetable+" icon");
        }
        check(snapshot.itemIcons.get("onion")!=snapshot.itemIcons.get("carrot"),"Distinct vegetable textures");
        try {
            int water=0;for(int i=0;i<panel.recipes.currentLines.size();i++)if(panel.recipes.currentLines.get(i).name.equals("Water")){water=i;break;}
            java.lang.reflect.Method measure=CookPanel.class.getDeclaredMethod("measure",int.class);measure.setAccessible(true);measure.invoke(panel,water);
        }catch(ReflectiveOperationException e){throw new AssertionError(e);}
        new CookSnapshotPaint(body).save(out+"/cook-runtime-jug.png");
        panel.navigate(0);body.setLocation(body.x,body.y,oldW,oldH);
        oven=null;
    }

    private static void testPlayerInventoryAndDirectAdd(RecipeListWindow book,Trace ui) {
        CookPanel p=ui.body.panel;CookTargets t=p.targets;
        InventoryMetaWindowManager manager=book.getHud().getWorld().getInventoryManager();
        InventoryMetaWindowControl inv=(InventoryMetaWindowControl)manager.getPlayerInventory();
        InventoryMetaWindowControl equip=(InventoryMetaWindowControl)manager.getPlayerEquipment();
        short body=ItemTypeUtilites.calcProfile(false,true,false,false,false,false,false,false);
        equip.addItem(24100,-2,(short)0,"back","","",(byte)0,50,0,1,0,(short)-1,1,1,1,body,(byte)0,(byte)0,(byte)0);
        add(equip,24101,24100,241,"backpack","Equipped pack",true,0);
        add(equip,24102,24101,81,"knife","",false,0);
        add(inv,24103,-1,241,"backpack","Cooking pack",true,0);
        t.refresh(book.getHud(),true);
        check(t.inventory(CookTargets.MAIN).stream().anyMatch(i->i.getId()==24103),"Inventory reads playerInventory");
        check(t.inventory(CookTargets.MAIN).stream().noneMatch(i->i.getId()==24100||i.getId()==24101||i.getId()==24102),
                "Equipment slots and worn items do not leak into player inventory");
        check(!t.items.containsKey(24100L)&&t.carried(24102)&&t.nodes.containsKey(24101L),
                "Ignore body slots while retaining real equipped bags and tools as reachable items");
        Recipe bacon=recipe(988,"Bacon","Cooking",568);
        bacon.setActive(ingredient("Salt","Salt",-1,false,349));
        bacon.setTarget(ingredient("Raw meat fillet (pork)","Raw meat fillet (pork)",-1,false,503));
        register(book,bacon,true);
        Recipe single=recipe(987,"Single preparation","Cooking",568);
        single.setTarget(ingredient("Salt","Salt",-1,false,349));
        register(book,single,true);p.recipes.refresh(book);p.recipes.pin(single);
        oven=new CookTargets.Node(24000,468,"food storage bin","food storage bin");
        ovenInventory=new InventoryMetaWindowManager().getPlayerInventory();
        InventoryMetaWindowControl fsb=(InventoryMetaWindowControl)ovenInventory;
        add(fsb,24002,-1,349,"salt","",false,0);fsb.updateItemData(24002,97.10f,0f,.125f,(short)-1);
        List<String> moves=new ArrayList<>();p.transfer=(dest,id)->moves.add(id+":"+dest);
        t.refresh(book.getHud(),true);ui.draw();
        ui.click("From FSB. Ql 97.10");ui.clickHit("item.24002");
        check(p.station.potIndex<0&&p.station.ingredient==0&&p.station.receiving()==CookTargets.MAIN,
                "Selecting salt from FSB focuses Add into the character inventory without recipe pottery");
        check(ui.hit("cook.tool")==null&&ui.colors.get("Add ingredient")==CookPaint.GREEN,"Green Add ingredient replaces disabled Cook");
        check(ui.scenes.contains("food-salt"),"Salt artwork in Add ingredient");
        String out=System.getProperty("cook.preview.dir");
        if(out!=null)new CookSnapshotPaint(ui.body).save(out+"/cook-runtime-fsb-add.png");
        ui.click("Add ingredient");ui.click("Add ingredient");
        check(moves.equals(Collections.singletonList("24002:-1")),"One salt move request to actual player inventory, not equipment");
        answerOne(p);
        fsb.removeItem(24002);add(inv,24002,-1,349,"salt","",false,0);
        t.refresh(book.getHud(),true);ui.draw();
        check(!p.station.pending()&&t.inventory(CookTargets.MAIN).stream().anyMatch(i->i.getId()==24002),"Confirmed salt appears in the player inventory table");
        check(ui.colors.get("Add ingredient")!=CookPaint.GREEN,"Consumed source cannot repeat its transfer");
        ui.clickHit("receiver.button");ui.clickHit("dest24103");ui.clickHit("receiver.remember");
        ui.click("Select");check(ui.hit("dest-1")==null,"Remember disables receiver selection");
        reopen(book,ui);
        check(p.station.receiving()==24103 && !ui.enabled("receiver.button"),"Reopening the current recipe keeps the receiver");
        Recipe other=recipe(989,"Other preparation","Cooking",568);register(book,other,true);
        p.recipes.refresh(book);p.recipes.pin(other);ui.draw();
        check(p.station.receiving()==CookTargets.MAIN && t.choices.pins.get("receiver.989")==0,"Receiver and Remember belong to their recipe");
        p.recipes.pin(single);ui.draw();
        check(p.station.receiving()==CookTargets.MAIN && t.choices.pins.get("receiver.987")==0 && ui.enabled("receiver.button"),
                "Switching the master recipe forgets the previous result container");
        ui.clickHit("receiver.button");ui.clickHit("dest24103");ui.clickHit("receiver.remember");
        CookPanel fresh=new CookPanel(book);
        fresh.recipes.refresh(book);
        check(fresh.recipes.current()==null && fresh.output.queued()==0 && fresh.takeTitle()==null,
                "New session starts without a recipe, transfers or queue");
        fresh.recipes.pin(single);fresh.targets.refresh(book.getHud(),true);fresh.station.sync();
        check(fresh.station.receiving()==CookTargets.MAIN && fresh.targets.choices.pins.get("receiver.987")==0,
                "A fresh session ignores the previous result bag");
        ui.clickHit("receiver.remember");ui.clickHit("receiver.button");ui.clickHit("dest-1");
        ui.clickHit("receiver.remember");
        check(!ui.enabled("receiver.button"),"Pin the logical player inventory before the header arrives");
        // Moving out of a nested carried bag into the character inventory is a valid Add.
        add(inv,24004,50,349,"salt","",false,0);t.refresh(book.getHud(),true);ui.draw();
        ui.clickHit("select.0.button");ui.clickHit("item.24004");ui.click("Add ingredient");
        check(moves.get(moves.size()-1).equals("24004:-1"),"Nested bag to player inventory is permitted");
        inv.removeItem(24004);t.refresh(book.getHud(),true);ui.draw();
        fsb.addItem(24005,-1,(short)349,"salt","","",(byte)0,75,0,1,0,(short)-1,1,1,1,(short)0,(byte)0,(byte)0,(byte)0);
        t.refresh(book.getHud(),true);ui.draw();ui.clickHit("select.0.button");ui.clickHit("item.24005");
        int before=moves.size();fsb.removeItem(24005);ui.click("Add ingredient");
        check(moves.size()==before,"A stale source is revalidated before sending a move");
        // The live player window has an Inventory container alongside worn gear.
        add(inv,24110,-1,20,"inventory","",true,0);
        add(inv,24111,24110,244,"bags and barrels","",true,0);
        add(inv,24112,24110,503,"fillet of meat","",false,0);
        add(inv,24113,-1,345,"human skull pauldron","",false,0);
        add(inv,24114,24103,355,"onion","",false,0);
        add(fsb,24006,-1,349,"salt","",false,0);
        t.refresh(book.getHud(),true);ui.draw();
        check(p.station.receiving()==24110 && ui.seen.containsKey("Inventory") && !ui.seen.containsKey("Main Inventory"),
                "Inventory defaults to the real container after it appears");
        fresh=new CookPanel(book);
        fresh.recipes.refresh(book);fresh.recipes.pin(single);fresh.targets.refresh(book.getHud(),true);fresh.station.sync();
        check(fresh.station.receiving()==24110 && fresh.targets.choices.pins.get("receiver.987")==0
                && t.choices.pins.get("receiver.987")==CookTargets.MAIN && !ui.enabled("receiver.button"),
                "The logical Inventory pin follows a changing header only in the current preparation");
        ui.clickHit("receiver.remember");
        check(t.inventory(24110).size()==2 && ui.seen.containsKey("fillet of meat") && ui.seen.containsKey("bags and barrels")
                && !ui.seen.containsKey("human skull pauldron") && !ui.seen.containsKey("onion"),
                "Inventory rows: "+t.inventory(24110).size()+" / "+ui.seen.keySet());
        check(t.carried(24112) && t.carried(24114) && t.roots.stream().filter(n->n.id==24103).count()==1,
                "Existing backpack remains separately reachable exactly once");
        ui.clickHit("receiver.button");
        check(ui.hit("dest-1")==null && ui.hit("dest24110")!=null && ui.hit("dest-2")==null,
                "Only the native Inventory is selectable, with no synthetic wrapper");
        ui.clickHit("dest24110");
        ui.clickHit("select.0.button");ui.clickHit("item.24006");ui.click("Add ingredient");
        check(moves.size()==before+1 && moves.get(before).equals("24006:24110"),"FSB Add uses the native inventory ID");
        fsb.removeItem(24006);add(inv,24006,24110,349,"salt","",false,0);
        t.refresh(book.getHud(),true);ui.draw();
        check(!p.station.pending() && ui.hit("inventory.item.receiver.inventory24006")!=null,
                "Server-confirmed salt is shown immediately inside Inventory");
        ui.rightClick("inventory.item.receiver.inventory24006",24006);
        for(long id:new long[]{24006,24111,24112,24113,24114,24110}) inv.removeItem(id);
        System.out.println("PASS: native Inventory instead of the player window, separate existing backpack and direct FSB Add.");
        oven=null;ovenInventory=null;equip.removeItem(24101);equip.removeItem(24100);inv.removeItem(24002);inv.removeItem(24103);
        System.out.println("PASS: separate player inventory/equipment, FSB salt Add without pottery, real destination -1, duplicate/stale guards and per-recipe Remember.");
    }

    private static void testBarleyFlour(RecipeListWindow book,Trace ui) {
        CookPanel p=ui.body.panel;
        InventoryMetaWindowControl inv=(InventoryMetaWindowControl)book.getHud().getWorld().getInventoryManager().getPlayerInventory();
        add(inv,24200,-1,201,"flour","",false,0);
        InventoryMetaItem barley=book.getHud().getWorld().getInventoryManager().getPlayerInventory().getItem(24200);
        barley.setMaterialId(com.wurmonline.shared.constants.ItemMaterials.MATERIAL_BARLEY);
        CookRecipes.Line line=new CookRecipes.Line("Mandatory","Barley flour",CookRecipes.Zone.INGREDIENT,(short)201,null);
        check(line.matches(barley),"Barley flour uses native grain material, independent of prefix/suffix display option");
        check(CookIngredientFilter.materialName(barley).equals("barley flour"),"Native flour material name");
        add(inv,24201,-1,201,"flour, barley","",false,0);
        add(inv,24202,-1,201,"barley flour","",false,0);
        add(inv,24203,-1,201,"flour","Barley flour",false,0);
        InventoryMetaItem wheat=book.getHud().getWorld().getInventoryManager().getPlayerInventory().getItem(24203);
        wheat.setMaterialId(com.wurmonline.shared.constants.ItemMaterials.MATERIAL_WHEAT);
        p.targets.refresh(book.getHud(),true);
        List<CookChoices.Option> options=p.targets.choices.list(p.targets,line);
        check(options.stream().anyMatch(o->o.id==24200)&&options.stream().anyMatch(o->o.id==24201)&&options.stream().anyMatch(o->o.id==24202)
                &&options.stream().noneMatch(o->o.id==24203),"Match both flour name orders and real barley material; never a renamed wheat flour");
        CookRecipes.Line linked=new CookRecipes.Line("Mandatory","Barley flour / Flour",CookRecipes.Zone.INGREDIENT,(short)201,recipe(2900,"Flour","Milling",201));
        check(linked.matches(barley)&&!linked.matches(wheat),"A generic Flour preparation link must not erase the required barley material");
        oven=new CookTargets.Node(24210,468,"food storage bin","food storage bin");
        ovenInventory=new InventoryMetaWindowManager().getPlayerInventory();add((InventoryMetaWindowControl)ovenInventory,24211,-1,201,"flour","",false,0);
        ovenInventory.getItem(24211).setMaterialId(com.wurmonline.shared.constants.ItemMaterials.MATERIAL_BARLEY);
        p.targets.refresh(book.getHud(),true);
        check(p.targets.choices.list(p.targets,line).stream().anyMatch(o->o.id==24211),"Barley flour is recognized inside a reachable FSB");
        for(long id:new long[]{24200,24201,24202,24203})inv.removeItem(id);
        oven=null;ovenInventory=null;
        System.out.println("PASS: material-qualified barley flour and flour, barley in inventory/FSB, with wheat and custom-name rejection.");
    }

    private static void testProductVariants(HeadsUpDisplay hud) {
        InventoryMetaWindowView inventory=hud.getWorld().getInventoryManager().getPlayerInventory();
        InventoryMetaWindowControl inv=(InventoryMetaWindowControl)inventory;
        CookTargets t=new CookTargets();
        t.refresh(hud,true);
        long main=t.main.id;
        add(inv,48000,main,241,"backpack","",true,0);
        add(inv,48001,48000,511,"pottery bowl","",true,0);
        add(inv,48002,48000,800,"grindstone","",false,0);
        add(inv,48003,main,642,"rye flour","",false,0);
        CookRecipes r=new CookRecipes();
        Recipe flour=recipe(504,"flour","Milling",642);
        flour.setActive(ingredient("grindstone","grindstone",-1,false,800));
        flour.setTarget(ingredient("any cereal","any cereal",-1,false,480));
        Recipe pastry=recipe(605,"pastry","Baking",664);
        pastry.addGroup((byte)1,RecipeGroup.INGREDIENT_GROUP_MANDATORY).add(ingredient("Flour","flour",504,true,642));
        r.known.put((short)504,flour);
        r.known.put((short)605,pastry);
        String[] grains={"rye","oat","wheat","barley"};
        byte[] mats={MATERIAL_RYE,MATERIAL_OAT,MATERIAL_WHEAT,MATERIAL_BARLEY};
        for (int i=0;i<grains.length;i++) {
            String grain=grains[i],other=grains[(i+1)%4];
            r.pin(pastry);
            r.chooseStep(0,48001);
            add(inv,48004,main,480,grain,"",false,0);
            t.refresh(hud,true);
            CookRecipes.Line cereal=r.currentLines.get(1);
            t.choices.chooseSupply(CookJug.slot(flour,1,cereal),main,new CookChoices.Option(t.items.get(48004L),"Inventory",false));
            CookContents live=new CookContents(r,t,48001,true);
            check(live.targetItem==48004 && r.current()==flour,"Manual cereal selection "+grain);
            List<String> calls=new ArrayList<>();
            CookPair action=new CookPair(t,r,live,48002,null,(a,b)->calls.add(a+"/"+b));
            CookOutput.Transport wire=(dest,item)->calls.add(item+":"+dest);
            action.advance(t,wire,1000);
            check(calls.equals(Arrays.asList("48002/48004")),"Mill "+grain+" with selected stone "+action.error);
            r.back(); // the selected step may change before either inventory event
            inv.removeItem(48004);
            add(inv,48005,main,642,other+" flour",grain+" flour",false,0);
            add(inv,48006,main,642,"cornflour",grain+" flour",false,0);
            t.refresh(hud,true);action.advance(t,wire,1200);
            check(calls.size()==1 && !action.failed(),"Do not take old, renamed or different flour");
            long result=i==1?48004:48007;
            String base=i==2?"flour (glowing), "+grain:i==3?"flour (hot)":i==1?"glowing "+grain+" flour":grain+" flour";
            add(inv,result,main,642,base,"",false,0);
            t.refresh(hud,true);
            if(i==3) {
                action.advance(t,wire,1300);
                check(calls.size()==1,"Wait for the material of plain flour");
                inventory.getItem(result).setMaterialId(mats[i]);
            }
            action.advance(t,wire,1400);
            check(calls.equals(Arrays.asList("48002/48004",result+":48001")),"Deliver only "+grain+" flour "+calls);
            inv.removeItem(result);
            add(inv,result,48001,642,grain+" flour","",false,0);
            inventory.getItem(result).setMaterialId(mats[i]);
            t.refresh(hud,true);
            check(action.advance(t,wire,1500) && !action.failed(),"Confirm nested bowl delivery");
            CookContents contents=new CookContents(r,t,48001);
            check(contents.byId.containsKey(result) && contents.problems.isEmpty() &&
                    !r.currentLines.get(0).matches(t.items.get(48006L)),"Pastry accepts "+grain+" but not cornflour");
            CookRecipes.Line exact=new CookRecipes.Line("Mandatory",grain+" flour / flour",CookRecipes.Zone.INGREDIENT,(short)642,flour);
            check(exact.matches(t.items.get(result)) && !exact.matches(t.items.get(48005L)),"Specific flour must keep its grain");
            String key=CookChoices.productKey(t.items.get(result));
            for (String temperature:Arrays.asList("warm","very warm","HOT","searing hot","boiling","glowing","frozen")) {
                inv.updateItemName(result,grain+" flour ("+temperature+")");
                t.refresh(hud,true);
                InventoryMetaItem heated=t.items.get(result);
                check(r.currentLines.get(0).matches(heated) && exact.matches(heated) &&
                        CookPair.matches(flour,null,heated) && key.equals(CookChoices.productKey(heated)) &&
                        new CookContents(r,t,48001).problems.isEmpty(),"Pastry and milling agree on "+heated.getBaseName());
            }
            r.chooseStep(0);
            CookTakeOut take=new CookTakeOut(r,48000,main);
            t.choices.chooseSupply(CookTakeOut.SLOT,48000,null);
            take.refresh(t,1600);
            t.choices.clearSupply(CookTakeOut.SLOT);
            check(take.results.size()==1 && take.results.get(0).getId()==result,"Take out "+grain+" flour");
            inv.removeItem(result);inv.removeItem(48005);inv.removeItem(48006);
        }
        Recipe specific=recipe(1604,"specific pastry","Baking",664);
        specific.setTarget(ingredient("barley flour","flour",504,true,642));
        r.known.put((short)1604,specific);r.pin(specific);r.chooseStep(0);
        add(inv,48010,main,480,"barley","",false,0);add(inv,48011,main,480,"rye","",false,0);
        t.refresh(hud,true);
        check(r.currentLines.get(1).matches(t.items.get(48010L)) && !r.currentLines.get(1).matches(t.items.get(48011L)) &&
                !r.matchesResult(t.items.get(48003L)),"Barley flour narrows the linked cereal and result");
        r.pin(flour);
        check(r.currentLines.get(1).matches(t.items.get(48011L)),"Standalone flour forgets the previous grain");
        add(inv,48015,main,642,"rye flour","",false,0);
        inventory.getItem(48015).setMaterialId(MATERIAL_BARLEY);
        check(!r.matchesResult(inventory.getItem(48015)),"Conflicting grain and material are not evidence of delivery");
        inv.removeItem(48015);
        add(inv,48015,main,642,"flour, rye (12x)","",false,0);
        check(r.matchesResult(inventory.getItem(48015)),"Counted stock retains its grain");
        inv.updateItemName(48015,"flour (rye) (12x) (warm)");
        check(CookProducts.ingredient("rye flour",inventory.getItem(48015)) &&
                !CookProducts.ingredient("barley flour",inventory.getItem(48015)),"Heat and count preserve the grain");
        for (String base:Arrays.asList("flour (glowing), rye","glowing rye flour","flour, rye (glowing)",
                "flour (glowing) (rye)","rye flour (glowing) (12x)","flour (rye) (frozen)")) {
            inv.updateItemName(48015,base);
            check(CookProducts.ingredient("rye flour",inventory.getItem(48015)) &&
                    !CookProducts.ingredient("barley flour",inventory.getItem(48015)) &&
                    r.matchesResult(inventory.getItem(48015)),"Grain retained in "+base);
        }
        for (String dish:Arrays.asList("Hot Dog","hot chocolate","hot cross bun"))
            check(CookRules.withoutHeat(dish+" (hot)").equals(dish),"Keep the recipe name "+dish);
        check(!CookRules.sameBaseName("boiled water (hot)","water") &&
                CookRules.sameBaseName("water (boiling)","water (frozen)"),"Temperature is independent of preparation");
        System.out.println("PASS: temperature tags, prefixes, grain suffixes, milling results, Pastry and Take out for four grains.");
        inv.removeItem(48015);
        // Two plausible results may appear in the same bowl before the input is removed.
        Recipe mix=recipe(609,"biscuit mix","Baking",525);
        mix.getContainers().add(new RecipeIngredient("pottery bowl",(byte)0,(short)511,(short)-1,false,false,""));
        mix.addGroup((byte)1,RecipeGroup.INGREDIENT_GROUP_MANDATORY).add(ingredient("flour","flour",504,true,642));
        r.known.put((short)609,mix);r.pin(mix);
        add(inv,48016,48001,642,"rye flour","",false,0);
        t.refresh(hud,true);
        List<Long> moved=new ArrayList<>();
        CookOutput watch=new CookOutput((dest,id)->moved.add(id));
        watch.select(t.main);watch.arm(true,t);
        add(inv,48017,48001,525,"barley biscuit mix","",false,0);
        add(inv,48018,48001,525,"rye biscuit mix","",false,0);
        t.refresh(hud,true);watch.observe(t,r,2000);
        check(moved.isEmpty(),"A result arriving first cannot trigger a transfer");
        inv.removeItem(48016);t.refresh(hud,true);watch.observe(t,r,2200);
        check(moved.equals(Collections.singletonList(48018L)),"Only the mix made from the consumed flour can move "+moved);
        inv.removeItem(48017);inv.removeItem(48018);
        String[][] cases={
            {"dough","rye flour","rye dough","wheat dough","525"},
            {"biscuit mix","flour, oat","oat biscuit mix","barley biscuit mix","525"},
            {"fish soup","fillet of salmon","salmon soup","carp soup","531"},
            {"veg maki","raw chopped carrot","carrot maki","onion maki","1441"},
            {"meat soup","diced meat, pork","pork soup","beef soup","531"},
            {"berry jam","raw strawberries","strawberry jam","blueberry jam","540"},
            {"fruit pie","green apple","green apple pie","orange pie","668"},
            {"fruit-ade","apple juice","green appleade","orangeade","601"},
            {"herb tea","chopped mint","mint tea","sage tea","540"}
        };
        for(String[] example:cases) {
            int icon=Integer.parseInt(example[4]);
            Recipe recipe=recipe(1800,example[0],"Cooking",icon);
            CookProducts.Expected expected=new CookProducts.Expected(recipe);
            expected.include(example[1],(byte)0);
            add(inv,48012,main,icon,example[2],"",false,0);
            add(inv,48013,main,icon,example[3],"",false,0);
            add(inv,48014,main,icon,"unrelated",example[2],false,0);
            InventoryMetaItem actual=inventory.getItem(48012);
            check(CookPair.matches(recipe,null,actual) && expected.accepts(actual) &&
                    !expected.accepts(inventory.getItem(48013)) && !CookPair.matches(recipe,null,inventory.getItem(48014)),
                    "Bind result to input for "+example[0]);
            inv.updateItemName(48012,example[2]+" (glowing)");
            inv.updateItemName(48013,example[3]+" (glowing)");
            CookProducts.Expected heated=new CookProducts.Expected(recipe);
            heated.include(example[1]+" (warm)",(byte)0);
            check(CookPair.matches(recipe,null,actual) && heated.accepts(actual) &&
                    !heated.accepts(inventory.getItem(48013)),"Preserve input and output types when heated: "+example[0]);
            if (example[0].equals("berry jam")) check(CookIngredientFilter.sameProduct("Jam",actual) &&
                    !CookIngredientFilter.sameProduct("Fruit jam",actual),"Jam ingredient, distinct fruit and berry recipes");
            for(long id:new long[]{48012,48013,48014}) inv.removeItem(id);
        }
        add(inv,48019,main,540,"raspberries jam","",false,0);
        check(CookIngredientFilter.sameProduct("Raspberry jam",inventory.getItem(48019)) &&
                !CookIngredientFilter.sameProduct("Strawberry jam",inventory.getItem(48019)),"Named jam uses the fruit template");
        inv.removeItem(48019);
        add(inv,48019,main,531,"any veg stew","",false,0);
        check(CookProducts.result("veg stew",inventory.getItem(48019)),"Literal WU 853 real template");
        inv.removeItem(48019);
        for(long id:new long[]{48011,48010,48003,48002,48001,48000}) inv.removeItem(id);
        System.out.println("PASS: four cereals, nested bowl, Pastry, Take out, specific grain, late material and ingredient-dependent results.");
    }

    private static void testFishFillet(RecipeListWindow book,Trace ui) {
        CookPanel p=ui.body.panel;
        HeadsUpDisplay hud=book.getHud();
        InventoryMetaWindowView inventory=hud.getWorld().getInventoryManager().getPlayerInventory();
        InventoryMetaWindowControl inv=(InventoryMetaWindowControl)inventory;
        CookRecipes recipes=p.recipes;
        Recipe chop=recipe(524,"chopped fish fillet","cooking",524);
        chop.setActive(ingredient("knife","knife",-1,false,940));
        chop.setTarget(ingredient("raw fish fillet","fish fillet",-1,false,524));
        register(book,chop,true);
        recipes.refresh(book);recipes.pin(chop);
        Recipe fish=recipes.currentLines.get(1).link;
        Recipe meat=CookPreparations.ingredient("Meat fillet",recipes.known);
        check(CookPreparations.fish(fish) && !CookDanky.reference(fish) && CookPreparations.actionId(fish)<0 &&
                CookChapters.chapter(fish).equals("Cooking") && CookChapters.section(fish).equals("Prep items"),
                "Fish fillet in Prep items with a local ID");
        check(CookPreparations.portions(fish,299)==0 && CookPreparations.portions(fish,300)==1 &&
                CookPreparations.portions(fish,600)==1 && CookPreparations.portions(fish,630)==2 &&
                CookPreparations.portions(fish,960)==3 && CookPreparations.portions(meat,600)==2,"WU filetFish weight thresholds");
        CookPreparations.favorite(fish,true);CookPreparations.favorite(meat,true);CookPreparations.favorite(meat,false);
        try(java.io.Reader in=java.nio.file.Files.newBufferedReader(java.nio.file.Paths.get("mods","wurm-cook","preparations.properties"))) {
            Properties saved=new Properties();saved.load(in);
            check("true".equals(saved.getProperty("fish-fillet.favorite")) && "false".equals(saved.getProperty("meat-fillet.favorite")),
                    "Native favorite settings are independent");
        }catch(java.io.IOException e){throw new AssertionError(e);}
        CookPreparations.favorite(fish,false);
        CookCut raw=recipes.currentLines.get(1).cut;
        for(String species:CookIngredientFilter.fishNames()) {
            check(raw.matches((short)524,"fillet of "+species,(byte)0,(byte)0) &&
                    raw.matches((short)524,species+" fillet (2x)",(byte)0,(byte)0) &&
                    raw.matches((short)524,"raw "+species+" fish fillet",(byte)0,(byte)0),"Species aliases "+species);
        }
        check(!raw.matches((short)504,"salmon",(byte)0,(byte)0) &&
                raw.matches((short)524,"fillet of tuna (hot) (2x)",(byte)0,(byte)0) &&
                !raw.matches((short)524,"fried fillet of tuna (hot)",(byte)0,(byte)0) &&
                !raw.matches((short)524,"chopped fillet of tuna",(byte)0,(byte)0) &&
                !raw.matches((short)524,"fillet of tuna",(byte)0,(byte)16) &&
                !raw.matches((short)524,"fillet of tuna",(byte)0,(byte)2) &&
                !raw.matches((short)524,"fried fillet of tuna",(byte)0,(byte)0) &&
                !raw.matches((short)503,"fillet of meat",MATERIAL_MEAT_PORK,(byte)0) &&
                !raw.matches((short)524,"fillet of meat",(byte)0,(byte)0),"Reject cooked, chopped, whole, and meat inputs");
        check(CookFish.parse("Any raw chopped fish fillet").matches((short)524,"fillet of salmon",(byte)0,(byte)16) &&
                CookPreparations.ingredient("Any chopped fish fillet",recipes.known)==null,"Do not fillet chopped fish");
        Recipe dish=recipe(1922,"Fish test","cooking",568);
        dish.setTarget(ingredient("raw fish fillet","salmon fish fillet",-1,false,524));
        CookRecipes other=new CookRecipes();other.known.putAll(recipes.known);other.known.put(dish.getRecipeId(),dish);
        other.pin(dish);other.chooseStep(0);CookCut whole=other.currentLines.get(1).cut;
        check(other.current()==fish && whole.matches((short)504,"salmon",(byte)0,(byte)0) &&
                !whole.matches((short)504,"tuna",(byte)0,(byte)0) && !whole.matches((short)504,"salmon",(byte)0,(byte)2),
                "The linked preparation preserves the required raw species");
        Map<Short,Recipe> server=new HashMap<>();
        Recipe custom=recipe(1512,"fish fillet","Cooking",524);
        server.put(custom.getRecipeId(),custom);CookPreparations.include(server);
        check(server.size()==2 && CookPreparations.ingredient("Any raw fish fillet",server)==custom &&
                CookPreparations.ingredient("Meat fillet",server)==meat,"Only override the matching local preparation");

        add(inv,39500,-1,20,"inventory","",true,0);
        add(inv,39501,39500,241,"backpack","",true,0);
        add(inv,39502,39501,755,"butchering knife","",false,0);
        add(inv,39503,39500,940,"knife","",false,0);
        add(inv,39504,39500,504,"salmon","",false,0);
        add(inv,39505,39500,504,"grilled tuna","",false,0);
        add(inv,39506,39500,503,"fillet of meat","fillet of tuna",false,0);
        add(inv,39507,39500,524,"chopped fillet of salmon","",false,0);
        inv.updateItemData(39504,73f,0f,.299f,(short)-1);
        p.targets.refresh(hud,true);p.station.reset();ui.draw();
        check(!ui.enabled("cook.prepare"),"Chopping needs an actual raw fish fillet");
        ui.clickHit("book.line1");recipes.refresh(book);ui.draw();
        check(recipes.current()==fish && recipes.goal()==chop && p.station.selected(0)==39502 &&
                p.station.sources(recipes.currentLines.get(1)).size()==1 && !ui.enabled("cook.tool") &&
                ui.seen.containsKey("Need 300 g of fish"),"Fish prep from screenshot, knife and minimum mass "+ui.seen.keySet());
        inv.updateItemData(39504,73f,0f,.630f,(short)-1);
        CookOutput.Transport previous=p.transfer;List<String> moves=new ArrayList<>();
        p.transfer=(owner,id)->moves.add(id+":"+owner);
        observePair(p,hud);ui.draw();ui.clickHit("receiver.button");ui.clickHit("dest39501");
        int before=fillets.size();
        check(ui.enabled("cook.tool"),"Fish and backpack knife ready");
        noCookControls(ui);
        String out=System.getProperty("cook.preview.dir");
        if(out!=null)new CookSnapshotPaint(ui.body).save(out+"/cook-runtime-fish-fillet.png");
        ui.clickHit("cook.tool");
        check(fillets.size()==before+1 && fillets.get(before)==39504 && activeTool==39502,"One FILET action on the whole salmon");
        inv.updateItemData(39504,73f,0f,.300f,(short)-1);
        add(inv,39508,39500,524,"fillet of tuna","",false,0);
        inv.updateItemData(39508,75f,0f,.3f,(short)-1);
        add(inv,39509,39500,524,"fillet of salmon","",false,0);
        inv.updateItemData(39509,73f,0f,.3f,(short)-1);
        observePair(p,hud);
        check(moves.isEmpty() && p.output.busy(),"Wait for the next fillet even if a different species appears");
        inv.removeItem(39504);add(inv,39510,39500,524,"fillet of salmon","",false,0);observePair(p,hud);
        for(long id:new long[]{39509,39510}) {
            check(moves.get(moves.size()-1).equals(id+":39501"),"Deliver only new salmon fillets "+moves);
            inv.removeItem(id);add(inv,id,39501,524,"fillet of salmon","",false,0);
            inv.updateItemData(id,73f,0f,.3f,(short)-1);observePair(p,hud);
        }
        check(!p.output.busy() && moves.size()==2 && recipes.matchesResult(inventory.getItem(39509)),"Complete the batch");
        ui.draw();ui.clickHit("path.0");
        check(recipes.current()==chop && p.station.selected(0)==39503 && ui.enabled("cook.prepare") &&
                p.station.sources(recipes.currentLines.get(1)).size()==3,"Ready to chop only raw fish with a normal knife");
        if(out!=null)new CookSnapshotPaint(ui.body).save(out+"/cook-runtime-chopped-fish.png");
        CookPanel.RecipeSender previousSender=p.recipeSender;
        List<String> sent=new ArrayList<>();
        p.recipeSender=(a,b,c)->sent.add(c.getId()+"/"+a+"/"+b[0]);
        ui.clickHit("cook.prepare");
        check(sent.equals(Collections.singletonList("8524/39503/39508")),"Chop the selected fillet with the ordinary knife");
        inv.removeItem(39508);add(inv,39508,39500,524,"chopped fillet of tuna","",false,0);
        observePair(p,hud);
        check(!p.output.busy(),"Chopped fillet can be confirmed in place");
        p.recipeSender=previousSender;
        for(long id=39510;id>=39505;id--)if(inventory.getItem(id)!=null)inv.removeItem(id);
        stockInventory=new InventoryMetaWindowManager().getPlayerInventory();
        InventoryMetaWindowControl fsb=(InventoryMetaWindowControl)stockInventory;
        add(fsb,39511,-1,504,"brook trout","1x",false,0);
        fsb.updateItemData(39511,78f,0f,.084f,(short)-1);
        observePair(p,hud);ui.draw();ui.clickHit("book.line1");
        check(ui.enabled("cook.tool"),"FSB checks count before the fish has a physical weight");
        ui.clickHit("cook.tool");answerOne(p);
        check(moves.get(2).equals("39511:39500"),"Stage one fish before cutting");
        fsb.removeItem(39511);
        add(inv,39512,39500,504,"tuna","",false,0);observePair(p,hud);
        check(fillets.size()==before+1,"Never substitute an unrelated arrival during withdrawal");
        add(inv,39513,39500,504,"brook trout","",false,0);
        inv.updateItemData(39513,78f,0f,.6f,(short)-1);observePair(p,hud);
        check(fillets.size()==before+2 && fillets.get(before+1)==39513 && activeTool==39502,"Use the staged trout ID");
        inv.removeItem(39513);add(inv,39514,39500,524,"fillet of brook trout","",false,0);observePair(p,hud);
        check(moves.size()==4 && moves.get(3).equals("39514:39501"),"600 g of fish yields one fillet");
        inv.removeItem(39514);add(inv,39514,39501,524,"fillet of brook trout","",false,0);observePair(p,hud);
        check(!p.output.busy(),"Confirm trout delivery");
        inv.removeItem(39512);
        testFishToBin(ui,hud,inv,fsb,moves);
        stockInventory=null;
        for(long id:new long[]{39514,39503,39502,39501,39500})inv.removeItem(id);
        p.transfer=previous;p.targets.refresh(hud,true);
        System.out.println("PASS: Fish fillet native action, 22 species, food states, FSB, two tick delivery and Chopped fish fillet.");
    }

    private static void testFishToBin(Trace ui,HeadsUpDisplay hud,InventoryMetaWindowControl inv,
                                      InventoryMetaWindowControl fsb,List<String> moves) {
        CookPanel p=ui.body.panel;
        Recipe fish=p.recipes.current();
        int before=fillets.size();
        moves.clear();
        add(inv,39600,39500,524,"fillet of salmon","",false,0);
        add(inv,39601,39500,504,"salmon","",false,0);
        inv.updateItemData(39601,54.86f,0f,13.716f,(short)-1);
        observePair(p,hud);
        int fill=p.targets.mainSlots()-15;
        for(int i=0;i<fill;i++)add(inv,39700+i,39500,357,"carrot","",false,0);
        observePair(p,hud);ui.draw();
        check(!ui.enabled("cook.tool") && ui.seen.containsKey("Free inventory slots · 15 / 42"),
                "A backpack still collects the batch first: "+ui.seen.keySet());
        ui.clickHit("receiver.button");ui.clickHit("dest29230");
        check(ui.enabled("cook.tool") && p.targets.mainSlots()==15,"13,716 g salmon to FSB with 15 slots");
        for(int i=0;i<14;i++)add(inv,39800+i,39500,357,"carrot","",false,0);
        observePair(p,hud);ui.draw();
        check(!ui.enabled("cook.tool") && ui.seen.containsKey("Free inventory slots · 1 / 2"),
                "Leave the server's spare slot");
        for(int i=0;i<14;i++)inv.removeItem(39800+i);
        observePair(p,hud);ui.draw();ui.clickHit("cook.tool");
        check(fillets.size()==before+1 && fillets.get(before)==39601,"One FILET for all 41 portions");
        add(inv,39602,39500,524,"fillet of perch","",false,0);
        long start=CookPanel.now();
        for(int n=1;n<=41;n++) {
            long id=39610+n,now=start+n*1000L;
            if(n%2==1)add(inv,id,39500,524,"fillet of salmon","",false,0);
            else inv.updateItemData(39601,54.86f,0f,(13716-330*n)/1000f,(short)-1);
            p.targets.refresh(hud,true);p.output.observePair(p.targets,now);
            check(moves.size()==n-1 && p.output.busy(),"Wait for both messages at cut "+n);
            if(n==41)inv.removeItem(39601);
            else if(n%2==1)inv.updateItemData(39601,54.86f,0f,(13716-330*n)/1000f,(short)-1);
            else add(inv,id,39500,524,"fillet of salmon","",false,0);
            p.targets.refresh(hud,true);p.output.observePair(p.targets,now+10);
            p.output.observePair(p.targets,now+20);
            check(moves.size()==n && moves.get(n-1).equals(id+":29230") && p.output.busy(),
                    "Send the new salmon fillet immediately and exactly once at cut "+n+": "+moves);
            if(n!=40) {
                inv.removeItem(id);
                p.targets.refresh(hud,true);p.output.observePair(p.targets,now+30);
                check(p.output.busy(),"Do not finish early, even with out-of-order receipts");
            }
        }
        inv.removeItem(39650);
        p.targets.refresh(hud,true);p.output.observePair(p.targets,start+41500);
        check(!p.output.busy() && p.output.delivered(fish) && moves.size()==41 && fillets.size()==before+1 &&
                p.targets.items.containsKey(39600L) && p.targets.items.containsKey(39602L),
                "All 41 receipts, old salmon and unrelated perch left in place");
        System.out.println("PASS: 13,716 g salmon, 15 slots, 41 immediate FSB transfers, reversed events and delayed receipts.");

        inv.removeItem(39602);
        add(fsb,39603,-1,504,"salmon","1x",false,0);
        fsb.updateItemData(39603,75f,0f,.084f,(short)-1);
        observePair(p,hud);
        int extra=p.targets.mainSlots()-2;
        for(int i=0;i<extra;i++)add(inv,39800+i,39500,357,"carrot","",false,0);
        observePair(p,hud);ui.draw();
        check(!ui.enabled("cook.tool") && ui.seen.containsKey("Free inventory slots · 2 / 3"),
                "Withdrawal from the same FSB needs one extra slot");
        inv.removeItem(39800);observePair(p,hud);ui.draw();ui.clickHit("cook.tool");answerOne(p);
        check(moves.size()==42 && moves.get(41).equals("39603:39500"),"Stage one fish from the selected FSB");
        fsb.removeItem(39603);
        add(inv,39604,39500,504,"salmon","",false,0);
        inv.updateItemData(39604,75f,0f,.630f,(short)-1);observePair(p,hud);
        check(p.targets.mainSlots()==2 && fillets.size()==before+2 && fillets.get(before+1)==39604,
                "Two free slots suffice after withdrawal");
        for(long id=39605;id<=39606;id++) {
            if(id==39605)inv.updateItemData(39604,75f,0f,.300f,(short)-1);
            else inv.removeItem(39604);
            add(inv,id,39500,524,"fillet of salmon","",false,0);observePair(p,hud);
            check(moves.get(moves.size()-1).equals(id+":29230"),"Return each portion to the source FSB");
            inv.removeItem(id);observePair(p,hud);
        }
        check(!p.output.busy() && p.output.delivered(fish) && moves.size()==44,"Two slots, two deliveries");
        for(int i=1;i<extra;i++)inv.removeItem(39800+i);
        for(int i=0;i<fill;i++)inv.removeItem(39700+i);

        add(inv,39607,39500,504,"salmon","",false,0);
        inv.updateItemData(39607,75f,0f,.96f,(short)-1);
        observePair(p,hud);ui.draw();ui.clickHit("cook.tool");
        inv.updateItemData(39607,75f,0f,.300f,(short)-1);
        for(long id=39608;id<=39609;id++)add(inv,id,39500,524,"fillet of salmon","",false,0);
        observePair(p,hud);
        check(moves.size()==46 && moves.contains("39608:29230") && moves.contains("39609:29230"),
                "Two cuts in one snapshot");
        inv.removeItem(39609);inv.removeItem(39607);
        add(inv,39610,39500,524,"fillet of salmon","",false,0);
        p.targets.refresh(hud,true);p.output.observePair(p.targets,CookPanel.now()+2000);
        inv.removeItem(39610);
        p.targets.refresh(hud,true);p.output.observePair(p.targets,CookPanel.now()+5500);
        check(!p.output.busy() && p.output.full(29230) && !p.output.delivered(fish) &&
                moves.size()==47 && p.targets.items.containsKey(39608L),"A late cut cannot mask an earlier stalled delivery");
        inv.removeItem(39608);inv.removeItem(39600);
        add(fsb,39611,-1,524,"fillet of salmon","1x",false,0);observePair(p,hud);
        check(!p.output.full(29230) && moves.size()==47,"Late bulk receipt clears the block without a retry");
        add(inv,39612,39500,504,"salmon","",false,0);
        inv.updateItemData(39612,75f,0f,.3f,(short)-1);
        observePair(p,hud);ui.draw();ui.clickHit("cook.tool");
        inv.removeItem(39612);
        for(long id=39613;id<=39614;id++)add(inv,id,39500,524,"fillet of salmon","",false,0);
        observePair(p,hud);
        check(!p.output.busy() && p.output.failure(fish).equals("Several possible results") && moves.size()==47,
                "Do not guess between two new matching fillets for a single cut");
        inv.removeItem(39613);inv.removeItem(39614);
        System.out.println("PASS: Fish from and to one FSB, 3/2 slot thresholds, grouped ticks, independent timeout and no retry.");
    }

    private static void testMeatFillet(RecipeListWindow book,Trace ui) {
        CookPanel p=ui.body.panel;p.recipes.refresh(book);
        Recipe fillet=CookPreparations.ingredient("Meat fillet",p.recipes.known);
        check(fillet!=null&&CookChapters.chapter(fillet).equals("Cooking")&&CookChapters.section(fillet).equals("Prep items"),
                "Native Fillet action is discoverable in Cooking / Prep items");
        CookPreparations.favorite(fillet,true);
        try(java.io.Reader in=java.nio.file.Files.newBufferedReader(java.nio.file.Paths.get("mods","wurm-cook","preparations.properties"))) {
            Properties saved=new Properties();saved.load(in);check("true".equals(saved.getProperty("meat-fillet.favorite")),"Native preparation favorites persist without sending a client-only ID to the server");
        }catch(java.io.IOException e){throw new AssertionError(e);}
        CookPreparations.favorite(fillet,false);
        Recipe bacon=p.recipes.known.get((short)988);
        List<CookRecipes.Line> lines=p.recipes.describe(bacon);
        check(lines.stream().anyMatch(l->l.name.toLowerCase(Locale.ROOT).contains("meat fillet")&&CookPreparations.local(l.link)),
                "Bacon's meat fillet ingredient links to the native preparation");
        InventoryMetaWindowControl inv=(InventoryMetaWindowControl)book.getHud().getWorld().getInventoryManager().getPlayerInventory();
        add(inv,24300,-1,755,"butchering knife","",false,0);
        add(inv,24301,-1,503,"raw meat (pork)","",false,0);inv.updateItemData(24301,81f,0f,.6f,(short)-1);
        p.recipes.pin(fillet);p.targets.refresh(book.getHud(),true);ui.draw();
        check(p.recipes.currentLines.get(0).zone==CookRecipes.Zone.TOOL&&p.recipes.currentLines.get(1).zone==CookRecipes.Zone.INGREDIENT,
                "Fillet separates its knife from the meat ingredient");
        check(ui.enabled("cook.tool"),"A carried knife and meat enable Fillet: "+ui.colors);
        ui.click("Fillet");
        check(activeTool==24300&&fillets.equals(Collections.singletonList(24301L)),"Native FILET action 225 uses the actual knife and meat IDs");
        ui.clickHit("select.1.button");ui.clickHit("item.24301");
        check(!ui.enabled("cook.tool") && p.output.queued()==1,"Already-carried meat stays reserved until both results arrive");
        confirmPork(p,book.getHud(),inv,24301,-1);
        inv.updateItemData(24301,81f,0f,.1f,(short)-1);p.targets.refresh(book.getHud(),true);ui.draw();
        check(!ui.enabled("cook.tool") && ui.seen.containsKey("Need 300 g of meat"),
                "A physical cut below 300 g must show its actual blocker");
        inv.removeItem(24300);p.targets.refresh(book.getHud(),true);ui.draw();
        check(ui.colors.getOrDefault("Fillet",0)!=CookPaint.GREEN,"Missing knife cannot produce a fillet");
        inv.removeItem(24301);
        testPorkFillet(book,ui,inv,bacon,fillet);
        testKnifeRecipes(book.getHud(),p,inv);
        testFilletFromStorage(book,ui,inv,bacon);
        testSmallStockAndDistribution(book,ui,inv,bacon);
        testTakeOut(book,ui,inv,bacon);
        System.out.println("PASS: native Meat fillet preparation, Bacon link, Cooking / Prep items, knife classification and FILET with real IDs.");
    }

    private static void confirmPork(CookPanel p,HeadsUpDisplay hud,InventoryMetaWindowControl inv,long id,long main) {
        inv.updateItemData(id,81f,0f,.01f,(short)-1);
        for (long cut=44000;cut<=44001;cut++) {
            add(inv,cut,main,503,"fillet of meat","",false,0);
            hud.getWorld().getInventoryManager().getPlayerInventory().getItem(cut).setMaterialId(MATERIAL_MEAT_PORK);
            observePair(p,hud);
            check(p.output.queued()==(cut==44000?1:0),"All portions share one direct Fillet slot");
        }
        inv.removeItem(44000);inv.removeItem(44001);
        inv.updateItemData(id,81f,0f,.6f,(short)-1);
        observePair(p,hud);
    }

    private static void testPorkFillet(RecipeListWindow book,Trace ui,InventoryMetaWindowControl inv,Recipe bacon,Recipe fillet) {
        CookPanel p=ui.body.panel;CookRecipes recipes=p.recipes;CookTargets t=p.targets;
        HeadsUpDisplay hud=book.getHud();
        InventoryMetaWindowView contents=hud.getWorld().getInventoryManager().getPlayerInventory();
        add(inv,24400,-1,20,"inventory","",true,0);
        add(inv,24401,24400,503,"meat","",false,0);
        add(inv,24402,24400,503,"meat","pork",false,0);
        add(inv,24403,24400,503,"meat","",false,0);
        add(inv,24404,24400,503,"fillet of meat","",false,0);
        add(inv,24405,24400,503,"fillet of meat","",false,0);
        add(inv,24406,24400,940,"knife","",false,0);
        add(inv,24407,24400,755,"butchering knife","",false,0);
        add(inv,24408,24400,766,"leather knife","knife",false,0);
        add(inv,24409,24400,523,"cooked meat","",false,0);
        add(inv,24410,24400,1201,"carving knife","",false,1);
        inv.updateItemData(24410,99f,0f,.3f,(short)-1);
        contents.getItem(24401).setMaterialId(MATERIAL_MEAT_PORK);
        contents.getItem(24402).setMaterialId(MATERIAL_MEAT_INSECT);
        contents.getItem(24403).setMaterialId(MATERIAL_MEAT_BEEF);
        contents.getItem(24404).setMaterialId(MATERIAL_MEAT_PORK);
        contents.getItem(24405).setMaterialId(MATERIAL_MEAT_BEEF);
        contents.getItem(24409).setMaterialId(MATERIAL_MEAT_PORK);
        inv.updateItemData(24401,10f,0f,.6f,(short)-1);
        inv.updateItemData(24402,99f,0f,.6f,(short)-1);
        t.refresh(hud,true);recipes.pin(bacon);ui.draw();
        check(ui.seen.containsKey("fillet of meat, pork")&&ui.seen.containsKey("fillet of meat, beef"),
                "Inventory shows the actual material for each fillet: "+ui.seen.keySet());
        CookInventory table=new CookInventory();table.query="pork";
        List<CookInventory.Row> rows=table.visible(t,24400);
        check(rows.stream().anyMatch(r->r.item.getId()==24404) && rows.stream().noneMatch(r->r.item.getId()==24405),
                "Inventory filter finds the meat material");
        CookRecipes.Line required=recipes.currentLines.get(1);
        check(required.matches(contents.getItem(24404))&&!required.matches(contents.getItem(24405))
                &&!required.matches(contents.getItem(24401)),"Bacon requires a raw pork fillet");
        ui.clickHit("book.line1");
        recipes.refresh(book);t.refresh(hud,true);ui.draw();
        check(ui.objectCards.contains(9)&&ui.objectCards.contains(13),"One raw steak and one knife in the two cards");
        String out=System.getProperty("cook.preview.dir");
        if(out!=null)new CookSnapshotPaint(ui.body).save(out+"/cook-runtime-bacon.png");
        check(recipes.current()==fillet && recipes.stepName(1).equals("Raw meat fillet (pork)") &&
                ui.seen.containsKey("Raw meat (pork)") && p.station.item(1).id==24401 &&
                p.station.sources(recipes.currentLines.get(1)).size()==1,"Pork requirement survives the recipe link and refresh");
        check(recipes.matchesResult(contents.getItem(24404))&&!recipes.matchesResult(contents.getItem(24405)),
                "Only a pork fillet can finish this step");
        CookCut meat=recipes.currentLines.get(1).cut;
        check(meat.matches((short)503,"meat, pork",(byte)0,(byte)0) &&
                meat.matches((short)503,"meat (pork) (glowing)",(byte)0,(byte)0) &&
                !meat.matches((short)503,"meat (beef) (glowing)",(byte)0,(byte)0) &&
                !meat.matches((short)503,"meat (pork) (warm)",MATERIAL_MEAT_PORK,(byte)4) &&
                !meat.matches((short)503,"meat",MATERIAL_MEAT_PORK,(byte)4) &&
                !meat.matches((short)503,"meat, pork",MATERIAL_MEAT_BEEF,(byte)0),
                "Honor material and food state, including suffix names");
        ui.clickHit("select.1.button");
        check(ui.hit("item.24401")!=null && ui.hit("item.24402")==null && ui.hit("item.24403")==null,
                "Manual choices also exclude non-pork meat");
        ui.clickHit("item.24401");
        check(p.station.selected(0)==24407 && ui.scenes.contains("tool-butchering-knife"),
                "Prefer a butchering knife over higher QL carving knife");
        int before=fillets.size();
        ui.click("Fillet");
        check(activeTool==24407 && fillets.size()==before+1 && fillets.get(before)==24401L,
                "Bacon sends the pork ID with a direct knife");
        confirmPork(p,hud,inv,24401,24400);ui.draw();
        ui.clickHit("select.0.button");
        List<WurmDropdownPopup> menus=CookRecipes.read(CookRecipes.field(HeadsUpDisplay.class,"dropdownPopups"),hud);
        ChamomiloUiV1DropDown knives=(ChamomiloUiV1DropDown)menus.get(menus.size()-1).dropDown;
        List<CookChoices.Option> valid=t.choices.list(t,recipes.currentLines.get(0));
        check(valid.size()==2 && valid.get(0).id==24407 && valid.get(1).id==24410,
                "Only weapon knives, exclude cutlery and renamed leather knife");
        knives.selectIndex(1);ui.draw();
        check(p.station.selected(0)==24410 && ui.scenes.contains("tool-knife"),"Explicit carving knife wins over default");
        testToolPin(book,ui,inv,bacon,fillet,menus);
        menuTarget=0;int sent=fillets.size();ui.click("Fillet");
        check(menuTarget==0&&activeTool==24410&&fillets.size()==sent+1,"Carving knife directly fillets pork");
        confirmPork(p,hud,inv,24401,24400);ui.draw();
        contents.getItem(24401).setMaterialId(MATERIAL_MEAT_BEEF);
        menuTarget=0;ui.click("Fillet");
        check(menuTarget==0 && !ui.enabled("cook.tool") && p.station.item(1)==null,
                "No pork means no substitution or stale Fillet dispatch");
        recipes.pin(fillet);t.refresh(hud,true);ui.draw();
        check(recipes.currentLines.get(1).name.equals("Meat") && p.station.sources(recipes.currentLines.get(1)).size()>=3,
                "Standalone Meat fillet still accepts any type");
        CookRecipes other=new CookRecipes();
        other.known.put(fillet.getRecipeId(),fillet);
        Recipe dish=recipe(2910,"Test dish","Cooking",568);
        other.known.put(dish.getRecipeId(),dish);
        dish.setTarget(ingredient("Raw meat fillet","Meat fillet (beef)",-1,false,503));
        other.pin(dish);other.chooseStep(0);
        check(other.stepName(1).equals("Raw meat fillet (beef)") && other.currentLines.get(1).matches(contents.getItem(24403))
                && !other.currentLines.get(1).matches(contents.getItem(24402)),"Combine parent state and child species");
        dish.setTarget(ingredient("Any meat fillet","Meat fillet",-1,false,503));
        other.pin(dish);other.chooseStep(0);
        check(other.currentLines.get(1).matches(contents.getItem(24403)) && other.currentLines.get(1).matches(contents.getItem(24402))
                && other.matchesResult(contents.getItem(24404)) && other.matchesResult(contents.getItem(24405)),"Any meat fillet accepts mixed species");
        for(long id=24410;id>=24400;id--)inv.removeItem(id);
        t.refresh(hud,true);
        System.out.println("PASS: Bacon -> raw pork, tool filtering, butchering knife default, manual carving knife, artwork and stale guard.");
    }

    private static void testKnifeRecipes(HeadsUpDisplay hud,CookPanel p,InventoryMetaWindowControl inv) {
        String[] names={"knife","butchering knife","carving knife","crude knife","sacrificial knife","leather knife","stone chisel"};
        int[] icons={940,755,1201,1201,1379,766,1201};
        for(int i=0;i<names.length;i++)add(inv,28300+i,-1,icons[i],names[i],"",false,0);
        p.targets.refresh(hud,true);
        Recipe prep=CookPreparations.ingredient("Meat fillet",p.recipes.known);
        List<CookChoices.Option> fillet=p.targets.choices.list(p.targets,CookPreparations.describe(prep).get(0));
        Set<Long> allowed=new HashSet<>();
        for(CookChoices.Option o:fillet)allowed.add(o.id);
        check(allowed.equals(new HashSet<>(Arrays.asList(28301L,28302L,28303L,28304L))),"FILET weapon knives only");
        for(int id:new int[]{510,511,512,515,519,520,522,524,537,546,615,616,617}) {
            int kind=id==519?1:0;
            Recipe r=recipe(id,"Tool test","Cooking",568);
            r.setActive(ingredient(names[kind],names[kind],-1,false,icons[kind]));
            if(id>=615)r.getContainers().add(new RecipeIngredient("Pottery bowl",(byte)0,(short)347,(short)-1,false,false,""));
            else r.setTarget(ingredient("Potato","Potato",-1,false,352));
            CookRecipes.Line line=p.recipes.describe(r).stream().filter(l->l.zone==CookRecipes.Zone.TOOL).findFirst().get();
            List<CookChoices.Option> choices=p.targets.choices.list(p.targets,line);
            check(choices.size()==1 && choices.get(0).id==28300+kind,"Wrong knife for recipe "+id);
        }
        for(int i=0;i<names.length;i++)inv.removeItem(28300+i);
        System.out.println("PASS: All 13 standard knife recipe requirements, four weapon knives for Fillet.");
    }

    private static void reopen(RecipeListWindow book,Trace ui) {
        HeadsUpDisplay hud=book.getHud();
        hud.hideComponent(book);
        WurmCookWindow.pending(hud);
        hud.openRecipeListWindowVisible();
        WurmCookWindow.onOpen(book);
        ui.draw();
    }

    private static void testToolPin(RecipeListWindow book,Trace ui,InventoryMetaWindowControl inv,
                                    Recipe bacon,Recipe fillet,List<WurmDropdownPopup> menus) {
        CookPanel p=ui.body.panel;
        HeadsUpDisplay hud=book.getHud();
        String slot=p.station.key(0);
        ui.clickHit("remember.0.24410");
        check(p.station.pinned(0) && !ui.enabled("select.0.button"),"Pinned knife disables the picker");
        Recipe fish=CookPreparations.ingredient("Fish fillet",p.recipes.known);
        ui.clickHit("choose");p.searchName("fish fillet");ui.draw();
        ui.clickHit("recipe"+fish.getRecipeId());ui.clickHit("preview.select");
        check(p.recipes.current()==fish && p.station.selected(0)==24407 && !p.station.pinned(0),
                "The knife is pinned only for the active preparation");
        ui.clickHit("choose");ui.clickHit("catalog.book");
        ((ChamomiloUiV1DropDown)menus.get(menus.size()-1).dropDown).selectIndex(1);
        p.searchName("Bacon");ui.draw();ui.clickHit("recipe-518");ui.clickHit("preview.select");
        p.recipes.chooseStep(1);ui.draw();
        check(p.recipes.current()==fillet && p.station.pinned(0) && p.station.selected(0)==24410,
                "Danky's Bacon uses the same pinned Meat fillet knife");
        hud.hideComponent(book);WurmCookWindow.pending(hud);WurmCookWindow.openFromBuild(hud,null);
        ui.draw();
        check(p.recipes.danky && p.recipes.current()==fillet && p.station.selected(0)==24410 && ui.enabled("choose"),
                "Build > Cooking resumes Danky's nested fillet step");
        ui.clickHit("choose");
        p.searchName("Bacon");ui.draw();ui.clickHit("recipe"+bacon.getRecipeId());ui.clickHit("preview.select");
        ui.clickHit("book.line1");
        check(p.station.selected(0)==24410 && p.station.pinned(0),"Reopen personal book and return to Bacon");

        CookPanel fresh=new CookPanel(book);
        fresh.recipes.refresh(book);fresh.recipes.pin(bacon);fresh.recipes.chooseStep(1);
        fresh.targets.refresh(hud,true);fresh.station.sync();
        check(fresh.station.selected(0)==24410 && fresh.station.pinned(0),"New window reloads the exact knife from disk");
        CookPins other=new CookPins();
        other.use("Test world","Other");
        check(other.get(slot)==0,"No pin shared across characters");
        other.use("Second world","CookTester");
        check(other.get(slot)==0,"No pin shared across servers");

        inv.removeItem(24410);p.targets.refresh(hud,true);ui.draw();
        check(p.station.selected(0)==0 && ui.enabled("remember.0.24410") && ui.seen.containsKey("unpin") &&
                ui.seen.containsKey("Unavailable") && !ui.enabled("select.0.button") && !ui.enabled("cook.tool"),
                "Missing pinned knife remains checked without substituting a different tool");
        add(inv,24410,24400,1201,"carving knife","",false,1);p.targets.refresh(hud,true);ui.draw();
        check(p.station.pinned(0) && p.station.selected(0)==24410 && ui.enabled("cook.tool"),"Returned knife resumes");
        inv.removeItem(24410);p.targets.refresh(hud,true);ui.draw();ui.clickHit("remember.0.24410");
        other.use("Test world","CookTester");
        check(other.get(slot)==0 && !p.station.pinned(0) && p.station.selected(0)==24407 && ui.enabled("select.0.button"),
                "Unpin while missing re-enables selection and removes the saved pin");
        add(inv,24410,24400,1201,"carving knife","",false,1);p.targets.refresh(hud,true);ui.draw();
        System.out.println("PASS: tool pin across recipes, books, reopen, disk reload, profiles, absence, return and manual unpin.");
    }

    private static void testFilletFromStorage(RecipeListWindow book,Trace ui,InventoryMetaWindowControl inv,Recipe bacon) {
        CookPanel p=ui.body.panel;
        HeadsUpDisplay hud=book.getHud();
        InventoryMetaWindowView inventory=hud.getWorld().getInventoryManager().getPlayerInventory();
        add(inv,24800,-1,20,"inventory","",true,0);
        add(inv,24801,24800,241,"backpack","Knives",true,0);
        add(inv,24802,24801,755,"butchering knife","",false,1);
        add(inv,24803,24800,503,"fillet of meat","",false,0);
        inventory.getItem(24803).setMaterialId(MATERIAL_MEAT_PORK);
        oven=new CookTargets.Node(24810,468,"Cold room","food storage bin");
        ovenInventory=new InventoryMetaWindowManager().getPlayerInventory();
        InventoryMetaWindowControl fsb=(InventoryMetaWindowControl)ovenInventory;
        add(fsb,24811,-1,503,"meat","20x",false,0);
        ovenInventory.getItem(24811).setMaterialId(MATERIAL_MEAT_PORK);
        CookOutput.Transport previous=p.transfer;
        List<String> moves=new ArrayList<>();
        p.transfer=(owner,id)->moves.add(id+":"+owner);
        p.recipes.pin(bacon);p.recipes.chooseStep(1);p.station.reset();
        p.targets.refresh(hud,true);ui.draw();
        ui.clickHit("book.add1");ui.clickHit("select.1.button");ui.clickHit("source.24810");
        p.targets.choices.remember(p.station.key(0),24802);
        int spare=p.targets.mainSlots();
        for (int i=0;i<spare-2;i++)add(inv,27000+i,24800,357,"carrot","",false,0);
        observePair(p,hud);ui.draw();
        Object disabled=ui.hit("cook.tool");
        String tip=CookRecipes.read(CookRecipes.field(disabled.getClass(),"tip"),disabled);
        check(!ui.enabled("cook.tool") && moves.isEmpty() && tip.contains("Main inventory") &&
                tip.contains("Free slots 2") && tip.contains("Slots needed 3"),"Fillet capacity tooltip: "+tip);
        inv.removeItem(27000);observePair(p,hud);p.move(-1,-1);ui.draw();
        check(p.station.ingredient==1 && ui.scenes.contains("tool-butchering-knife") &&
                ui.colors.get("Fillet")==CookPaint.GREEN && ui.enabled("cook.tool"),
                "FSB pork and pinned backpack knife enable green Fillet in Add mode: "+ui.scenes);
        String out=System.getProperty("cook.preview.dir");
        if(out!=null)new CookSnapshotPaint(ui.body).save(out+"/cook-runtime-fillet-fsb.png");
        int before=fillets.size();
        ui.clickHit("cook.tool");
        check(moves.equals(Collections.singletonList("24811:24800")) && !ui.enabled("add.item") &&
                fillets.size()==before,"Stage one unit, keep the knife and existing fillet in place");
        answerOne(p);
        add(inv,24812,24800,503,"meat","",false,0);
        inv.updateItemData(24812,85f,0f,.3f,(short)-1);
        inventory.getItem(24812).setMaterialId(MATERIAL_MEAT_PORK);
        observePair(p,hud);
        check(p.targets.mainSlots()==2 && !p.output.current().failed() && fillets.size()==before,
                "A new item alone does not confirm the withdrawal");
        fsb.removeItem(24811);add(fsb,24811,-1,503,"meat","19x",false,0);
        ovenInventory.getItem(24811).setMaterialId(MATERIAL_MEAT_PORK);
        observePair(p,hud);observePair(p,hud);
        check(fillets.size()==before+1 && fillets.get(before)==24812 && activeTool==24802,
                "One native FILET after both confirmations");
        inv.removeItem(24812);add(inv,24813,24800,503,"fillet of meat","",false,0);
        inventory.getItem(24813).setMaterialId(MATERIAL_MEAT_PORK);
        observePair(p,hud);ui.draw();
        check(!p.output.busy() && !ui.enabled("cook.tool") && moves.size()==1,"Insufficient room for the next Fillet");
        inv.removeItem(27001);observePair(p,hud);ui.draw();
        check(ui.enabled("cook.tool"),"Remaining FSB stock re-enables Fillet");
        ui.clickHit("receiver.button");ui.clickHit("dest24801");ui.clickHit("cook.tool");answerOne(p);
        fsb.removeItem(24811);add(fsb,24811,-1,503,"meat","18x",false,0);
        ovenInventory.getItem(24811).setMaterialId(MATERIAL_MEAT_PORK);
        add(inv,24814,24800,503,"meat","",false,0);inventory.getItem(24814).setMaterialId(MATERIAL_MEAT_PORK);
        inv.updateItemData(24814,85f,0f,.3f,(short)-1);
        observePair(p,hud);
        inv.removeItem(24814);add(inv,24815,24800,503,"fillet of meat","",false,0);
        inventory.getItem(24815).setMaterialId(MATERIAL_MEAT_BEEF);
        observePair(p,hud);
        check(moves.size()==2 && fillets.size()==before+2,"Do not route an unrelated beef fillet");
        inv.removeItem(24815);add(inv,24816,24800,503,"fillet of meat","",false,0);
        inventory.getItem(24816).setMaterialId(MATERIAL_MEAT_PORK);
        observePair(p,hud);ui.draw();
        check(moves.equals(Arrays.asList("24811:24800","24811:24800","24816:24801")) && !ui.enabled("cook.tool"),
                "Deliver only new pork fillet to selected backpack");
        inv.removeItem(24816);add(inv,24816,24801,503,"fillet of meat","",false,0);
        inventory.getItem(24816).setMaterialId(MATERIAL_MEAT_PORK);
        ui.draw();
        check(!p.output.busy() && ui.enabled("cook.tool") && p.station.item(1).id==24811,
                "Immediately ready for next batch after bag receipt");
        ui.clickHit("receiver.button");ui.clickHit("dest24810");ui.clickHit("cook.tool");answerOne(p);
        fsb.removeItem(24811);add(fsb,24811,-1,503,"meat","17x",false,0);
        ovenInventory.getItem(24811).setMaterialId(MATERIAL_MEAT_PORK);
        add(inv,24817,24800,503,"meat","",false,0);
        inv.updateItemData(24817,85f,0f,.3f,(short)-1);
        inventory.getItem(24817).setMaterialId(MATERIAL_MEAT_PORK);
        observePair(p,hud);
        check(fillets.size()==before+3 && fillets.get(before+2)==24817,"Fillet pork withdrawn from the output FSB");
        inv.removeItem(24817);add(inv,24818,24800,503,"fillet of meat","",false,0);
        inventory.getItem(24818).setMaterialId(MATERIAL_MEAT_PORK);
        ui.draw();observePair(p,hud);
        check(moves.size()==5 && moves.get(3).equals("24811:24800") && moves.get(4).equals("24818:24810")
                && p.output.busy(),"Do not confirm while the new pork fillet is still in Inventory");
        inv.removeItem(24818);ui.draw();
        check(!p.output.busy() && p.output.delivered(p.recipes.current()) && ui.enabled("cook.tool")
                && ui.hit("cook.resolve")==null && moves.size()==5 && inventory.getItem(24803)!=null,
                "Same FSB: unlock on source removal without waiting for any stock update");
        System.out.println("PASS: Pork fillet from and to the same FSB, immediate release without an FSB update.");
        ui.clickHit("cook.tool");answerOne(p);
        fsb.removeItem(24811);add(fsb,24811,-1,503,"meat","16x",false,0);
        ovenInventory.getItem(24811).setMaterialId(MATERIAL_MEAT_PORK);
        add(inv,24830,24800,503,"meat","",false,0);
        inv.updateItemData(24830,85f,0f,.3f,(short)-1);
        inventory.getItem(24830).setMaterialId(MATERIAL_MEAT_PORK);
        observePair(p,hud);
        inv.removeItem(24830);add(inv,24831,24800,503,"fillet of meat","",false,0);
        inventory.getItem(24831).setMaterialId(MATERIAL_MEAT_PORK);
        observePair(p,hud);
        p.output.observePair(p.targets,CookPanel.now()+6000);ui.draw();
        check(p.output.full(24810) && !ui.enabled("cook.tool") && ui.hit("cook.resolve")==null &&
                ui.colors.get("Full")==CookPaint.ERROR && ui.colors.get("Output full")==CookPaint.ERROR,
                "Stalled FSB delivery marks capacity red and blocks Fillet");
        ui.clickHit("cook.tool");inv.removeItem(24831);observePair(p,hud);ui.draw();
        check(!ui.enabled("cook.tool") && moves.size()==7 && fillets.size()==before+4,
                "No automatic retry and no unblock from an unrelated inventory change");
        ui.clickHit("receiver.button");ui.clickHit("dest24801");
        check(ui.enabled("cook.tool"),"Another output remains usable");
        ui.clickHit("receiver.button");ui.clickHit("dest24810");
        check(!ui.enabled("cook.tool"),"Returning to the same full FSB keeps the block");
        fsb.removeItem(24811);add(fsb,24811,-1,503,"meat","15x",false,0);
        ovenInventory.getItem(24811).setMaterialId(MATERIAL_MEAT_PORK);
        observePair(p,hud);ui.draw();
        check(ui.enabled("cook.tool") && !p.output.full(24810) && moves.size()==7,"Lower FSB count unlocks without retry");
        System.out.println("PASS: Red full FSB, no retries, lock per destination, release on bulk withdrawal.");
        ui.clickHit("receiver.button");ui.clickHit("dest24801");
        oven=new CookTargets.Node(24820,244,"Chest","large chest");
        ovenInventory=new InventoryMetaWindowManager().getPlayerInventory();
        InventoryMetaWindowControl chest=(InventoryMetaWindowControl)ovenInventory;
        add(chest,24821,-1,503,"meat","",false,0);
        chest.updateItemData(24821,75f,0f,.6f,(short)-1);
        ovenInventory.getItem(24821).setMaterialId(MATERIAL_MEAT_PORK);
        inv.removeItem(27002);
        for(int i=0;i<97;i++)add(inv,28000+i,24801,357,"carrot","",false,0);
        observePair(p,hud);ui.draw();
        ui.clickHit("select.1.button");ui.clickHit("source.24820");
        disabled=ui.hit("cook.tool");
        tip=CookRecipes.read(CookRecipes.field(disabled.getClass(),"tip"),disabled);
        check(!ui.enabled("cook.tool") && tip.contains("Knives") &&
                tip.contains("Free slots 1") && tip.contains("Slots needed 2"),"Named output capacity tooltip: "+tip);
        inv.removeItem(28000);observePair(p,hud);ui.draw();ui.clickHit("cook.tool");
        check(moves.get(7).equals("24821:24800") && fillets.size()==before+4,"Stage a physical item from a chest");
        chest.removeItem(24821);
        add(inv,24821,24800,503,"meat","",false,0);
        inv.updateItemData(24821,75f,0f,.6f,(short)-1);
        inventory.getItem(24821).setMaterialId(MATERIAL_MEAT_PORK);
        ui.draw();
        check(fillets.size()==before+5 && fillets.get(before+4)==24821,"Fillet the same physical meat ID");
        inv.removeItem(24821);
        for(long id:new long[]{24822,24823}) {
            add(inv,id,24800,503,"fillet of meat","",false,0);
            ui.draw();
            inventory.getItem(id).setMaterialId(MATERIAL_MEAT_PORK);
            inv.updateItemData(id,75f,0f,.3f,(short)-1);
            ui.draw();
            if(id==24822)check(moves.size()==8,"Wait for both fillets");
        }
        for(long id:new long[]{24822,24823}) {
            check(moves.get(moves.size()-1).equals(id+":24801") && p.output.busy(),"Deliver each fillet once");
            inv.removeItem(id);add(inv,id,24801,503,"fillet of meat","",false,0);
            inventory.getItem(id).setMaterialId(MATERIAL_MEAT_PORK);
            ui.draw();
        }
        check(!p.output.busy() && moves.size()==10 && !ui.enabled("cook.tool"),"Complete the batch and stop on empty source");
        p.targets.choices.remember(p.station.key(0),24802);
        for (int i=1;i<97;i++)inv.removeItem(28000+i);
        for (int i=3;i<spare-2;i++)inv.removeItem(27000+i);
        for (long id:new long[]{24823,24822,24816,24813,24803,24802,24801,24800})inv.removeItem(id);
        p.transfer=previous;oven=null;ovenInventory=null;p.targets.refresh(hud,true);
        System.out.println("PASS: FSB pork -> main inventory -> native Fillet -> output, knife art and immediate reactivation.");
        System.out.println("PASS: Chest -> two fillets, named space hints and next-frame confirmations without polling delays.");
    }

    private static void testSmallStockAndDistribution(RecipeListWindow book,Trace ui,InventoryMetaWindowControl inv,Recipe bacon) {
        CookPanel p=ui.body.panel;
        HeadsUpDisplay hud=book.getHud();
        InventoryMetaWindowView inventory=hud.getWorld().getInventoryManager().getPlayerInventory();
        add(inv,29200,-1,20,"inventory","",true,0);
        add(inv,29201,29200,241,"backpack","",true,0);
        add(inv,29202,29201,755,"butchering knife","",false,1);
        oven=new CookTargets.Node(29210,289,"oven","oven");
        ovenInventory=new InventoryMetaWindowManager().getPlayerInventory();
        InventoryMetaWindowControl c=(InventoryMetaWindowControl)ovenInventory;
        for (long id=29211;id<=29222;id++) {
            boolean pot=id<29220;
            add(c,id,-1,pot?804:511,pot?"cauldron":"pie dish","",true,0);
            ovenInventory.getItem(id).setMaterialId(pot?MATERIAL_IRON:MATERIAL_POTTERY);
            c.updateItemData(id,id==29218?99f:id==29215?92f:id==29222?97f:75f,0f,1f,(short)-1);
        }
        stockInventory=new InventoryMetaWindowManager().getPlayerInventory();
        InventoryMetaWindowControl fsb=(InventoryMetaWindowControl)stockInventory;
        porkStock(fsb,3);
        CookOutput.Transport previous=p.transfer;
        List<String> moves=new ArrayList<>();
        p.transfer=(owner,id)->moves.add(id+":"+owner);
        p.recipes.pin(bacon);p.recipes.chooseStep(1);p.station.reset();
        observePair(p,hud);ui.draw();
        p.targets.expanded.clear();
        ui.clickHit("receiver.button");
        check(ui.hit("dest29210")!=null,"Oven in picker: "+ui.seen.keySet()+" "+p.targets.visible().size());
        ui.clickHit("dest29210");ui.clickHit("receiver.remember");
        if (p.station.ingredient!=1) ui.clickHit("book.add1");
        ui.clickHit("select.1.button");ui.clickHit("source.29230");
        String pots="output.distribute.29210:group:804:cauldron, iron";
        String pies="output.distribute.29210:group:511:pie dish, pottery";
        check(ui.enabled(pots) && ui.enabled(pies) && ui.hit("output.distribute")==null,
                "Both container stacks have independent controls inside the oven: "+ui.seen.keySet());
        check(ui.enabled("cook.tool") && ui.colors.get("Fillet")==CookPaint.GREEN &&
                !ui.seen.containsKey("Move to inventory"),"3x meat in FSB is bulk volume, not 252 g of physical meat");
        ui.clickHit(pots);
        String out=System.getProperty("cook.preview.dir");
        if (out!=null) new CookSnapshotPaint(ui.body).save(out+"/cook-runtime-fillet-distribution.png");
        checkStackControls(ui,pots,pies);
        for (long id=29211;id<=29219;id++) {
            add(c,id+100,id,503,"fillet of meat","",false,0);
            ovenInventory.getItem(id+100).setMaterialId(MATERIAL_MEAT_PORK);
        }
        observePair(p,hud);ui.draw();
        check(!ui.enabled("cook.tool") && ui.enabled("add.item") && ui.enabled("book.add1") &&
                ui.seen.containsKey("Distribution complete") && moves.isEmpty(),
                "Do not spill into another group when every cauldron already has pork fillet");
        ui.clickHit("add.item");answerOne(p);
        check(moves.equals(Collections.singletonList("29231:29218")),"Add selects highest QL despite an existing fillet: "+moves);
        fsb.removeItem(29231);porkStock(fsb,2);observePair(p,hud);ui.draw();
        ui.clickHit("add.item");answerOne(p);
        check(moves.equals(Arrays.asList("29231:29218","29231:29215")),"Add reserves its own previous target until the row arrives");
        fsb.removeItem(29231);porkStock(fsb,1);
        for (long id=29211;id<=29219;id++) {
            add(c,id+200,id,503,"meat","",false,0);
            ovenInventory.getItem(id+200).setMaterialId(id==29219?MATERIAL_MEAT_BEEF:MATERIAL_MEAT_PORK);
        }
        observePair(p,hud);ui.draw();
        check(ui.enabled("add.item"),"Beef is not raw pork");
        // The last available pot receives pork just before the user releases the button.
        ovenInventory.getItem(29419).setMaterialId(MATERIAL_MEAT_PORK);
        ui.clickHit("add.item");
        check(!ui.enabled("book.add1") && !ui.enabled("add.item") && !ui.enabled("cook.tool") && moves.size()==2,
                "Both action guards recheck the selected group and block duplicates");
        for (long id=29211;id<=29219;id++) c.removeItem(id+100);
        fsb.removeItem(29231);porkStock(fsb,3);moves.clear();
        observePair(p,hud);ui.draw();
        check(ui.enabled("cook.tool") && !ui.enabled("add.item") && !ui.enabled("book.add1"),
                "Raw pork in every cauldron disables Add, never Fillet");
        System.out.println("PASS: Separate pork and fillet distribution checks, QL order, stale-click guard and per-action disabled buttons.");
        int before=fillets.size();
        long[] expected={29218,29215,29222};
        for (int i=0;i<3;i++) {
            if (i==2) ui.clickHit(pies);
            check(ui.enabled("cook.tool"),"Ready with "+(3-i)+" bulk units left: "+ui.seen.keySet());
            ui.clickHit("cook.tool");answerOne(p);
            check(moves.get(2*i).equals("29231:29200"),"Stage one small-stock unit");
            fsb.removeItem(29231);
            if (i<2) porkStock(fsb,2-i);
            long cut=29240+i,result=29250+i;
            add(inv,cut,29200,503,"meat","",false,0);
            inv.updateItemData(cut,98.81f,0f,.3f,(short)-1);
            inventory.getItem(cut).setMaterialId(MATERIAL_MEAT_PORK);
            observePair(p,hud);
            check(fillets.size()==before+i+1 && fillets.get(before+i)==cut && activeTool==29202,"Physical pork and backpack knife");
            inv.removeItem(cut);add(inv,result,29200,503,"fillet of meat","",false,0);
            inventory.getItem(result).setMaterialId(MATERIAL_MEAT_PORK);
            observePair(p,hud);
            check(moves.get(2*i+1).equals(result+":"+expected[i]),"Selected stack in descending QL, no repeat: "+moves);
            inv.removeItem(result);
            // Deliberately delay the first destination update until after the next send.
            if (i==1) for (int n=0;n<2;n++) {
                add(c,29250+n,expected[n],503,"fillet of meat","",false,0);
                ovenInventory.getItem(29250+n).setMaterialId(MATERIAL_MEAT_PORK);
            }
            observePair(p,hud);ui.draw();
        }
        check(!p.output.busy() && !ui.enabled("cook.tool") && moves.size()==6,"Stop after last FSB unit");
        ui.clickHit(pies);ui.clickHit("receiver.remember");ui.clickHit("receiver.button");ui.clickHit("dest29200");
        for(long id=29202;id>=29200;id--)inv.removeItem(id);
        p.transfer=previous;oven=null;ovenInventory=null;stockInventory=null;p.targets.refresh(hud,true);
        System.out.println("PASS: FSB 3x/2x/1x pork, pinned oven, 9 cauldrons and 3 pie dishes, group switching and delayed receipt.");
    }

    private static void testTakeOut(RecipeListWindow book,Trace ui,InventoryMetaWindowControl inv,Recipe bacon) {
        CookPanel p=ui.body.panel;
        HeadsUpDisplay hud=book.getHud();
        InventoryMetaWindowView inventory=hud.getWorld().getInventoryManager().getPlayerInventory();
        add(inv,29300,-1,20,"inventory","",true,0);
        add(inv,29301,29300,241,"backpack","",true,0);
        add(inv,29302,29300,755,"butchering knife","",false,0);
        oven=new CookTargets.Node(29310,289,"oven","oven");
        ovenInventory=new InventoryMetaWindowManager().getPlayerInventory();
        stockInventory=new InventoryMetaWindowManager().getPlayerInventory();
        InventoryMetaWindowControl hot=(InventoryMetaWindowControl)ovenInventory;
        for (int i=0;i<8;i++) {
            add(hot,29311+i,-1,804,i%2==0?"cauldron":"glowing cauldron","",true,0);
            add(hot,29320+i,29311+i,503,"fillet of meat","",false,0);
            ovenInventory.getItem(29320+i).setMaterialId(MATERIAL_MEAT_PORK);
            hot.updateItemData(29320+i,92.5f-i*3.2f,0f,.3f,(short)-1);
        }
        add(hot,29330,29311,503,"fillet of meat","",false,0);
        ovenInventory.getItem(29330).setMaterialId(MATERIAL_MEAT_BEEF);
        add(hot,29331,-1,503,"meat","fillet of meat",false,0);
        add(hot,29332,29312,562,"meal","",false,0);
        CookOutput.Transport previous=p.transfer;
        List<String> moves=new ArrayList<>();
        p.transfer=(owner,id)->moves.add(id+":"+owner);
        int actions=fillets.size();
        long start=CookPanel.now()+100;
        CookScanProbe.clock=start;
        p.recipes.pin(bacon);p.recipes.chooseStep(1);p.station.reset();
        p.targets.refresh(hud,true);ui.draw();
        ui.clickHit("receiver.button");ui.clickHit("dest29310");
        String out=System.getProperty("cook.preview.dir");
        p.move(-1,-1);
        if (out!=null) new CookSnapshotPaint(ui.body).save(out+"/cook-runtime-take-toggle.png");
        ui.checkBannerBelow(CookArt.KITCHEN_BANNER,"take.mode");
        ui.clickHit("take.mode");
        reopen(book,ui);
        check(p.takeTitle().contains("Raw meat fillet (pork)") && ui.hit("take.item.29320")==null &&
                ui.seen.containsKey("Ready to move · 8") && ui.enabled("take.action") && ui.queueLights.size()==8 &&
                ui.hit("cook.tool")==null && moves.isEmpty(),"Take out uses current nested result and no tool "+ui.seen.keySet());
        ui.rightClick("take.source",29320);
        ui.rightClick("inventory.item.take.inventory29302",29302);
        ui.clickHit("take.source.button");
        check(ui.hit("item.29320")!=null && ui.hit("item.29330")==null && ui.hit("item.29331")==null &&
                ui.hit("item.29332")==null && ui.enabled("source.29310") && ui.enabled("source.29311"),
                "Full source hierarchy shows only the current result");
        ui.rightClick("item.29320",29320);
        filter(ui,"sources","QL 92.50");
        check(ui.hit("item.29320")!=null && ui.hit("item.29321")==null && ui.hit("take.action")==null,
                "Ingredient search keeps the matching portion and hides the transfer controls");
        filter(ui,"sources","unavailable");
        check(!ui.enabled("take.action") && ui.seen.containsKey("No match"),"Take out cannot move hidden items");
        filter(ui,"sources","");
        ui.clickHit("source.29310");
        p.move(-1,-1);ui.draw();
        check(ui.colors.get("Take out")==CookPaint.GREEN && p.queueLimit()!=8,"Green action and independent slots");
        if (out!=null) new CookSnapshotPaint(ui.body).save(out+"/cook-runtime-take-out.png");
        checkTakeLayout(ui);
        ui.clickHit("take.queue.7");
        check(Collections.frequency(ui.queueLights,true)==8 && !ui.enabled("take.action") &&
                !ui.enabled("take.source") && moves.equals(Collections.singletonList("29320:29300")),
                "Eight reservations, one immediate move to main "+moves);
        for (int i=0;i<8;i++) {
            // Deliberately leave the first ID visible for more than 200 ms.
            if (i!=0) hot.removeItem(29320+i);
            p.tick(false,true,start+i*200+199);
            check(moves.size()==i+1 && moves.get(i).equals((29320+i)+":29300"),"No early move at 199 ms "+moves);
            p.tick(false,true,start+(i+1)*200);
            check(moves.size()==Math.min(i+2,8),"Next ordinary move at 200 ms "+moves);
        }
        hot.removeItem(29320);p.targets.refresh(hud,true);ui.draw();
        check(moves.size()==8 && !ui.enabled("take.action") && !ui.queueLights.contains(true) &&
                ovenInventory.getItem(29311)!=null && ovenInventory.getItem(29330)!=null &&
                ovenInventory.getItem(29331)!=null && ovenInventory.getItem(29332)!=null && actions==fillets.size(),
                "No cookware, sibling products, ingredients or native cooking actions");

        for (long id=29340;id<29348;id++) {
            add(inv,id,29301,503,"fillet of meat","",false,0);
            inventory.getItem(id).setMaterialId(MATERIAL_MEAT_PORK);
        }
        p.targets.refresh(hud,true);ui.draw();
        ui.clickHit("take.source.button");ui.clickHit("source.29301");
        ui.clickHit("take.dest.button");ui.clickHit("dest29310");
        ui.clickHit("take.action");
        check(moves.size()==9 && moves.get(8).equals("29340:29310"),"Loose fillet to a normal container "+moves);
        inv.removeItem(29340);
        p.tick(true,true,start+1800);ui.draw();
        check(!ui.queueLights.contains(true) && moves.size()==9,"One press, only one move");
        ui.clickHit("take.queue.3");
        for (int i=0;i<4;i++) {
            check(moves.size()==10+i && moves.get(9+i).equals((29341+i)+":29310"),"Four consecutive moves "+moves);
            inv.removeItem(29341+i);p.tick(true,true,start+2000+200*i);
        }
        ui.draw();ui.clickHit("take.dest.button");ui.clickHit("dest29230");
        ui.clickHit("take.queue.1");p.tick(true,true,start+2800);p.tick(true,true,start+8000);
        check(moves.size()==14 && moves.get(13).equals("29345:29230"),"Slow FSB holds the next move "+moves);
        start+=6000;
        p.tick(true,true,start+8000);ui.draw();
        check(moves.size()==14 && Collections.frequency(ui.queueLights,true)==2 &&
                !ui.seen.containsKey("Transfer unconfirmed"),"No deposit timeout or retry while the source ID remains");
        inv.removeItem(29345);p.tick(true,true,start+8050);
        check(moves.size()==15 && moves.get(14).equals("29346:29230"),"Source removal alone releases the second move");
        inv.removeItem(29346);add(inv,29346,29300,503,"fillet of meat","",false,0);
        p.tick(true,true,start+8249);ui.draw();
        check(ui.queueLights.get(0),"Even an immediate source removal retains its 200 ms slot");
        p.tick(true,true,start+8250);ui.draw();
        check(!ui.queueLights.contains(true) && stockInventory.getRootItem().getChildren().isEmpty(),
                "A physical ID outside the original bag counts without any FSB update");
        inv.removeItem(29346);
        ui.clickHit("take.queue.7");p.tick(true,true,start+13550);ui.draw();
        check(moves.size()==16 && ui.queueLights.get(0),"Still waiting for the last item without retry");
        ui.clickHit("take.mode");
        check(!ui.queueLights.contains(true) && moves.size()==16,"Stop releases an unchanged source without retry");
        ui.clickHit("take.dest.button");ui.clickHit("dest29300");
        for (long id=29348;id<=29350;id++) {
            add(inv,id,29301,503,"fillet of meat","",false,0);
            inventory.getItem(id).setMaterialId(MATERIAL_MEAT_PORK);
        }
        p.targets.refresh(hud,true);ui.draw();
        ui.clickHit("take.queue.3");
        check(moves.size()==17 && moves.get(16).equals("29347:29300"),"New batch after user selection");
        inv.removeItem(29347);
        inventory.getItem(29348).setMaterialId(MATERIAL_MEAT_BEEF);
        p.tick(true,true,start+14050);ui.draw();
        check(moves.size()==17 && !ui.queueLights.contains(true) && ui.seen.containsKey("Result not found"),
                "The next item changed species. Do not send it or substitute another.");
        ui.clickHit("take.queue.1");inv.removeItem(29349);
        escape(hud);p.tick(true,true,start+14249);ui.draw();
        check(!ui.enabled("take.action"),"Escape cannot bypass the 200 ms interval");
        p.tick(true,true,start+14250);ui.draw();
        check(ui.enabled("take.action"),"Take out is available again at 200 ms after Escape");
        p.tick(false,true,start+15050);ui.draw();
        check(moves.size()==18 && moves.get(17).equals("29349:29300") && !ui.queueLights.contains(true),
                "Escape cancels unsent Take out moves");
        for(long id=29400;id<29498;id++)add(inv,id,29300,50,"test weight","",false,0);
        p.targets.refresh(hud,true);ui.draw();
        check(!ui.enabled("take.action") && !ui.enabled("take.queue.0") && ui.seen.containsKey("Output full"),
                "Respect the physical main inventory slot limit");
        for(long id=29400;id<29498;id++)inv.removeItem(id);
        p.targets.refresh(hud,true);ui.draw();
        ui.clickHit("take.dest.button");ui.clickHit("dest29301");
        check(!ui.enabled("take.action") && ui.seen.containsKey("Already here"),"Skip same-parent results");
        ui.clickHit("take.dest.button");ui.clickHit("dest29310");
        CookTargets.Node saved=oven;oven=null;
        ui.clickHit("take.action");
        check(moves.size()==18 && !ui.enabled("take.action") && ui.seen.containsKey("Out of reach"),
                "Do not fall back to main when the selected receiver vanishes");
        oven=saved;p.targets.refresh(hud,true);ui.draw();
        testTakeResultTypes(hud,p,inv,inventory);
        InventoryMetaWindowControl fsb=(InventoryMetaWindowControl)stockInventory;
        add(fsb,29360,-1,503,"fillet of meat","2x",false,0);
        stockInventory.getItem(29360).setMaterialId(MATERIAL_MEAT_PORK);
        p.targets.refresh(hud,true);ui.draw();
        ui.clickHit("take.source.button");ui.clickHit("source.29230");
        ui.clickHit("take.dest.button");ui.clickHit("dest29300");
        check(ui.seen.containsKey("Ready to move · 2"),"Count units in a bulk row");
        ui.clickHit("take.queue.1");answerOne(p);
        p.tick(true,true,start+15550);
        check(moves.size()==19 && moves.get(18).equals("29360:29300"),"Wait for reduced bulk stock");
        fsb.removeItem(29360);
        add(fsb,29360,-1,503,"fillet of meat","1x",false,0);
        stockInventory.getItem(29360).setMaterialId(MATERIAL_MEAT_PORK);
        p.tick(true,true,start+15600);answerOne(p);
        check(moves.size()==20 && moves.get(19).equals("29360:29300"),"Re-use only the confirmed bulk row");
        fsb.removeItem(29360);p.tick(true,true,start+15800);ui.draw();
        check(!ui.queueLights.contains(true) && !ui.enabled("take.action"),"Last unit removed from FSB");
        System.out.println("PASS: Take out from FSB counts and withdraws individual units after the previous row update.");
        ui.clickHit("take.mode");
        check(p.takeTitle()==null && p.recipes.goal()==bacon && p.recipes.stepName(1).contains("pork") &&
                p.station.receiving()==29310 && ui.hit("cook.tool")!=null,"Back restores the previous step and receiver");
        ui.clickHit("receiver.button");ui.clickHit("dest29300");
        CookScanProbe.clock=0;
        for(long id:new long[]{29350,29348,29302,29301,29300})inv.removeItem(id);
        p.transfer=previous;oven=null;ovenInventory=null;stockInventory=null;p.targets.refresh(hud,true);
        System.out.println("PASS: Take out nested pork only, direct and grouped sources, 1/2/4/8, ordinary 200 ms and Back.");
        System.out.println("PASS: Take out to FSB uses source disappearance alone, minimum 200 ms, no 5 s timeout, no retry and manual Stop.");
        System.out.println("PASS: Take out Escape, stale result, full inventory, same parent, missing receiver and no fallback.");
    }

    private static void testTakeResultTypes(HeadsUpDisplay hud,CookPanel panel,InventoryMetaWindowControl inv,
                                            InventoryMetaWindowView inventory) {
        CookRecipes recipes=new CookRecipes();
        CookTargets targets=panel.targets;
        String[] result={"chopped veg","fried veg","meat sausage","bread","meatballs","fish fillet"};
        String[] good={"chopped pumpkin","fried carrot","pork sausage","barley bread","meatballs","fillet of salmon"};
        String[] other={"pumpkin","chopped carrot","carrot sausage","slice of bread","raw meatballs","chopped fillet of salmon"};
        int[] icons={501,714,695,505,648,524};
        for (int i=0;i<icons.length;i++) {
            Recipe r=recipe(1600+i,result[i],"Cooking",i==0?0:icons[i]);
            if (i==4) r.getCookers().add(new RecipeIngredient("Oven",(byte)0,(short)289,(short)-1,false,false,""));
            recipes.known.put(r.getRecipeId(),r);recipes.pin(r);
            add(inv,29355,29301,icons[i],good[i],"",false,0);
            add(inv,29356,29301,icons[i],other[i],"",false,0);
            targets.refresh(hud,true);
            CookTakeOut take=new CookTakeOut(recipes,29301,29300);
            take.refresh(targets,CookPanel.now());
            check(take.count()==1 && take.results.get(0)==inventory.getItem(29355),"Take out only "+good[i]);
            inv.removeItem(29355);inv.removeItem(29356);
        }
        targets.refresh(hud,true);
        System.out.println("PASS: Take out distinguishes preparation, cooked state, sausage filling, loaf, raw precursor and fish.");
    }

    private static void checkTakeLayout(Trace ui) {
        WurmCookWindow body=ui.body;
        int w=body.width,h=body.height;
        for(String locale:new String[]{"en","ru","de","pt-BR"}) for(int width:new int[]{900,1280})
            for(int pixels:new int[]{14,16,18}) {
                body.setLocation(body.x,body.y,width,Math.round(width*716f/1280));
                Trace sample=new Trace(body) {
                    @Override String language(){return locale;}
                    @Override int size(){return pixels;}
                };
                sample.draw();
                sample.checkBannerBelow(CookArt.KITCHEN_BANNER,"take.mode");
                int[] action=CookInteractionProbe.hit(body.panel,"take.action");
                int[] first=CookInteractionProbe.hit(body.panel,"take.queue.0");
                int[] last=CookInteractionProbe.hit(body.panel,"take.queue.7");
                int[] card=CookInteractionProbe.hit(body.panel,"take.source");
                check(first[1]>=action[1]+action[3] && last[1]+last[3]<card[1] && first[0]>=card[0] &&
                        last[0]+last[2]<=card[0]+card[2],"Eight buttons under Take out "+locale);
                for (String key:new String[]{"Take out","Select","Back","Stop"}) for (boolean bold:new boolean[]{false,true}) {
                    String text=new CookText().get(key,locale);
                    int available=key.equals("Take out")?action[2]:key.equals("Select")?120:CookInteractionProbe.hit(body.panel,"take.mode")[2];
                    check(CookTypography.ink(text,16,bold,true).width<=available-8,"Caption fits "+text);
                }
            }
        body.setLocation(body.x,body.y,w,h);ui.draw();
    }

    private static void checkStackControls(Trace ui,String pots,String pies) {
        WurmCookWindow body=ui.body;
        int width=body.width,height=body.height;
        CookText text=new CookText();
        for(String locale:new String[]{"en","ru","pt-BR","de"}) for(int pixels:new int[]{14,16,18})
            for(int w:new int[]{900,1280}) {
                body.setLocation(body.x,body.y,w,Math.round(w*716f/1280));
                Trace view=new Trace(body) {
                    @Override String language(){return locale;}
                    @Override int size(){return pixels;}
                    @Override void styledLabel(String s,int x,int y,int width,int h,int rgb,boolean bold,int align,boolean caption,int size) {
                        super.styledLabel(s,x,y,width,h,rgb,bold,align,caption,size);
                        if (!s.startsWith(text.get("Distribute",locale)) && !s.startsWith(text.get("Distribute evenly",locale)))return;
                        for(boolean heavy:new boolean[]{false,true}) {
                            java.awt.Rectangle ink=CookTypography.ink(s,size,heavy,caption);
                            int base=CookTypography.baseline(h,size,caption);
                            check(ink.width<=width && base+ink.y>=0 && base+ink.y+ink.height<=h,"Stack caption "+s+" "+width+" "+size);
                        }
                    }
                };
                view.draw();
                int[] first=CookInteractionProbe.hit(body.panel,pots);
                if (pies!=null) {
                    int[] second=CookInteractionProbe.hit(body.panel,pies);
                    check(first[0]==second[0] && first[1]+first[3]<=second[1],"Separate distribution hit areas "+locale);
                } else check(view.enabled(pots) && first[2]>24,"Vessel group checkbox "+locale);
            }
        body.setLocation(body.x,body.y,width,height);ui.draw();
        System.out.println("PASS: Distribution checkboxes on group rows in four languages, two widths and three reading sizes.");
    }

    private static void porkStock(InventoryMetaWindowControl fsb,int count) {
        add(fsb,29231,-1,503,"meat",count+"x",false,0);
        fsb.updateItemData(29231,98.81f,0f,.084f*count,(short)-1);
        stockInventory.getItem(29231).setMaterialId(MATERIAL_MEAT_PORK);
    }
    private static InventoryMetaWindowView stockInventory;
    private static CookTargets.Node oven;
    private static InventoryMetaWindowView ovenInventory;
    static void addOven(CookTargets targets) {
        if (stockInventory!=null) {
            CookTargets.Node food=new CookTargets.Node(29230,468,"food storage bin","food storage bin");
            targets.nodes.put(food.id,food);
            targets.roots.add(food);
            targets.contents(stockInventory.getRootItem(),food);
        }
        if (oven==null) return;
        targets.nodes.put(oven.id,oven);
        targets.roots.add(oven);
        oven.children.clear();
        if (ovenInventory!=null) targets.contents(ovenInventory.getRootItem(),oven);
    }

    private static void testAdd(RecipeListWindow book,Trace ui) {
        Recipe r=recipe(981,"Garlic broth","Hot food cooking",568);
        r.getContainers().add(new RecipeIngredient("Sauce pan",(byte)0,(short)350,(short)-1,false,false,""));
        r.getCookers().add(new RecipeIngredient("Oven",(byte)0,(short)289,(short)-1,false,false,""));
        r.addGroup((byte)1,RecipeGroup.INGREDIENT_GROUP_MANDATORY).add(ingredient("Garlic","Garlic",-1,false,356));
        RecipeGroup group=r.addGroup((byte)2,RecipeGroup.INGREDIENT_GROUP_ONE_OR_MORE);
        group.add(ingredient("Heart","Heart",-1,false,516));
        group.add(ingredient("Eye","Eye",-1,false,378));
        register(book,r,true);
        CookPanel panel=ui.body.panel;
        CookTargets t=panel.targets;
        panel.recipes.refresh(book);
        panel.recipes.pin(r);
        InventoryMetaWindowControl c=(InventoryMetaWindowControl)book.getHud().getWorld()
                .getInventoryManager().getPlayerInventory();
        add(c,950,-1,350,"sauce pan","",true,0);
        add(c,951,-1,356,"pile of garlic","",false,0);
        add(c,952,-1,356,"chopped pile of garlic","",false,0);
        add(c,953,-1,356,"onion","pile of garlic",false,0);
        add(c,954,-1,356,"garlic","",false,0);
        add(c,955,-1,378,"pile of garlic","",false,0);
        add(c,956,-1,29,"pile of wheat","",false,0);
        add(c,968,50,40,"corpse of aged huge spider","",true,0);
        add(c,957,968,516,"huge spider heart","",false,0);
        add(c,958,50,516,"pig heart","",false,0);
        c.updateItemData(951,94f,0f,.65f,(short)-1);
        c.updateItemData(957,89f,0f,.07f,(short)-1);
        c.updateItemData(958,76f,0f,.07f,(short)-1);
        List<String> moves=new ArrayList<>();
        panel.transfer=(dest,id)->moves.add(id+":"+dest);
        t.refresh(book.getHud(),true);
        ui.draw();
        CookRecipes.Line garlic=panel.station.line(2);
        CookRecipes.Line chopped=new CookRecipes.Line("Target","Chopped garlic",CookRecipes.Zone.INGREDIENT,(short)356,null);
        check(garlic.matches(t.items.get(951L)) && garlic.matches(t.items.get(954L)) &&
                !garlic.matches(t.items.get(952L)) && !garlic.matches(t.items.get(953L)) &&
                !garlic.matches(t.items.get(955L)) && chopped.matches(t.items.get(952L)) &&
                !chopped.matches(t.items.get(951L)),"Pile must preserve preparation, icon and real name");
        check(CookIngredientFilter.forName("Any Veg").matches("pile of garlic") &&
                CookIngredientFilter.forName("Any chopped veg").matches("chopped pile of garlic") &&
                !CookIngredientFilter.forName("Any chopped veg").matches("pile of garlic") &&
                CookIngredientFilter.forName("Any Cereal").matches("Pile of wheat"),"Pile in wildcard requirements");
        ui.click("Add");
        check(ui.seen.containsKey("Whole pile · 650 g") && !ui.seen.containsKey("Put to Oven"),"Pile mass visible before moving");
        ui.click("Add → sauce pan");
        ui.click("Add → sauce pan");
        check(moves.equals(Collections.singletonList("951:950")),"One request for the original pile ID, no duplicated move");
        c.removeItem(951);
        add(c,951,950,356,"pile of garlic","",false,0);
        c.updateItemData(951,94f,0f,.65f,(short)-1);
        t.refresh(book.getHud(),true);
        ui.draw();
        check(ui.seen.containsKey("×1 · 650 g") && panel.station.ingredient==2,"Use entire pile as one item");
        ui.click("Heart");
        ui.clickHit("select.3.button");
        check(ui.enabled("source.968") && ui.enabled("item.957"),"Spider heart is selectable inside its corpse");
        ui.click("Herbs");
        check(!ui.seen.containsKey("Put to Oven") && ui.seen.containsKey("(AUTO-PICK)"),"Waiting for last ingredient");
        ui.drag("icon.516","pile of garlic");
        check(moves.size()==2,"Heart drag must target the vessel: "+moves+"; ingredient="+panel.station.ingredient+"; vessel="+panel.station.vessel()+"; hits="+ui.seen.keySet());
        check(moves.get(1).equals("957:950"),"Drag best heart into pot");
        c.removeItem(957);
        c.removeItem(968);
        add(c,957,950,516,"huge spider heart","",false,0);
        c.updateItemData(957,89f,0f,.07f,(short)-1);
        panel.recipes.refresh(book);
        t.refresh(book.getHud(),true);
        ui.draw();
        check(ui.seen.containsKey("Put to Oven") && ui.seen.containsKey("Ingredients ready") &&
                ui.seen.containsKey("From Herbs. Ql 76.00 Dam 0.00") && panel.station.ingredient==3,
                "Preparation appears in Add with the next auto-picked heart: "+ui.seen.keySet());
        ui.click("Add → sauce pan");
        check(moves.get(2).equals("958:950"),"Second heart permitted");
        c.removeItem(958);
        add(c,958,950,516,"pig heart","",false,0);
        c.updateItemData(958,76f,0f,.07f,(short)-1);
        t.refresh(book.getHud(),true);ui.draw();
        CookContents current=new CookContents(panel.recipes,t,950);
        check(ui.hit("book.add3")==null && ui.seen.containsKey("Heart ×2 · 140 g"),
                "A repeatable group folds and keeps the combined amount");
        ui.clickHit("book/981/group/"+panel.station.line(3).group);
        check(current.problems.isEmpty() && !current.invalid(958) && !current.invalid(957) &&
                ui.seen.containsKey("×2 · 140 g") && ui.seen.containsKey("Put to Oven") &&
                panel.station.ingredient==3 && panel.station.item(3)==null,"Repeated heart stays green with exhausted source");
        add(c,959,950,356,"garlic","",false,0);
        t.refresh(book.getHud(),true);ui.draw();
        check(!ui.seen.containsKey("Put to Oven"),"Mandatory duplicate hides preparation");
        c.removeItem(959);c.removeItem(951);
        t.refresh(book.getHud(),true);ui.draw();
        check(!ui.seen.containsKey("Put to Oven") && panel.station.ingredient==3,"Removal hides action without closing Add");
        add(c,951,950,356,"pile of garlic","",false,0);
        oven=new CookTargets.Node(960,289,"Oven 2","Oven");
        oven.lit=true;
        oven.distance=2;
        t.refresh(book.getHud(),true);ui.draw();
        oven.lit=false;
        ui.click("Put to Oven");
        check(moves.size()==3,"A stale heater selection must not send the pan to an unlit oven");
        oven.lit=true;
        t.refresh(book.getHud(),true);ui.draw();
        ui.click("Put to Oven");
        check(moves.size()==4 && moves.get(3).equals("950:960"),"Send only the chosen pan to the chosen oven");
        c.removeItem(950);
        ovenInventory=new InventoryMetaWindowManager().getPlayerInventory();
        add((InventoryMetaWindowControl)ovenInventory,950,-1,350,"sauce pan","",true,0);
        t.refresh(book.getHud(),true);ui.draw();
        ui.click("Return");
        check(moves.size()==5 && moves.get(4).equals("950:-1"),"Return the same pan from the oven");
        oven=null;
        ovenInventory=null;
        System.out.println("PASS: heater state rechecked on click, selected pan to oven, return to inventory.");
        System.out.println("PASS: raw and chopped Better Farming piles, real mass/ID, solid Add, repeatable hearts and live cooking button.");
    }

    private static void testPileRecipe(RecipeListWindow book,Trace ui) {
        Recipe r=recipe(982,"Vegetable stew","Hot food cooking",568);
        r.getContainers().add(new RecipeIngredient("Pottery bowl",(byte)0,(short)347,(short)-1,false,false,""));
        r.addGroup((byte)1,RecipeGroup.INGREDIENT_GROUP_MANDATORY).add(ingredient("Any Veg","Any Veg",-1,false,1158));
        r.addGroup((byte)2,RecipeGroup.INGREDIENT_GROUP_OPTIONAL).add(ingredient("Garlic","Garlic",-1,false,356));
        register(book,r,true);
        CookPanel panel=ui.body.panel;
        panel.recipes.refresh(book);
        panel.recipes.pin(r);
        InventoryMetaWindowControl c=(InventoryMetaWindowControl)book.getHud().getWorld()
                .getInventoryManager().getPlayerInventory();
        add(c,969,-1,241,"backpack","Bowls",true,0);
        add(c,970,969,347,"pottery bowl","",true,0);
        add(c,971,970,356,"pile of garlic","",false,0);
        add(c,972,970,355,"pile of onion","",false,0);
        add(c,973,969,347,"pottery bowl","",true,0);
        c.updateItemData(971,81f,0f,.65f,(short)-1);
        c.updateItemData(972,79f,0f,.9f,(short)-1);
        panel.targets.refresh(book.getHud(),true);
        ui.draw();
        CookContents ready=new CookContents(panel.recipes,panel.targets,970);
        check(ready.problems.isEmpty() && ready.byId.get(971L).line.name.equals("Garlic") &&
                ready.byId.get(972L).line.name.equals("Any Veg"),"Overlapping wildcard and specific pile requirements");
        ui.click("Add");
        check(ui.hit("add.distribute")==null && panel.station.receiving()==970,
                "Add stays on the individual bowl even when another bowl is empty");
        panel.station.browse(969);ui.draw();
        ui.clickHit("vessels.group.969:group:347:pottery bowl");
        check(panel.station.receiving()==973 && panel.station.sources(panel.station.line(1)).stream()
                .noneMatch(o->o.id==971 || o.id==972),"Distribution skips filled bowls and never takes their contents");
        c.removeItem(972);
        panel.targets.refresh(book.getHud(),true);ui.draw();
        CookContents one=new CookContents(panel.recipes,panel.targets,970);
        check(one.problems.isEmpty() && one.byId.size()==1 && one.byId.get(971L).line.name.equals("Any Veg") &&
                one.byId.get(971L).grams==650,"One pile counts once towards the mandatory wildcard");
        c.removeItem(971);
        panel.targets.refresh(book.getHud(),true);ui.draw();
        check(!ui.seen.containsKey("Ingredients ready"),"Removing the last pile makes the recipe incomplete");
        System.out.println("PASS: mixed pile requirements, no double counting, distribution between bowls.");
    }

    private static void clickPicker(WurmDropdownPopup popup,int pos,int left) {
        int x=popup.x+3+left,y=popup.y+27+pos*popup.dropDown.height+popup.dropDown.height/2;
        CookItemList list=(CookItemList)popup.getComponentAt(x,y);
        list.leftPressed(x,y,1);
        list.leftReleased(x,y);
    }

    private static void testVesselPicker(RecipeListWindow book,Trace ui) {
        HeadsUpDisplay hud=book.getHud();
        CookPanel p=ui.body.panel;
        CookTargets t=p.targets;
        CookStation station=p.station;
        InventoryMetaWindowControl inv=(InventoryMetaWindowControl)hud.getWorld().getInventoryManager().getPlayerInventory();
        long main=t.main.id;
        Recipe gravy=recipe(826,"Gravy","Hot food cooking",568);
        gravy.getContainers().add(new RecipeIngredient("Cauldron",(byte)0,(short)804,(short)-1,false,false,""));
        gravy.getCookers().add(new RecipeIngredient("Oven",(byte)0,(short)289,(short)-1,false,false,""));
        RecipeGroup required=gravy.addGroup((byte)1,RecipeGroup.INGREDIENT_GROUP_MANDATORY);
        required.add(ingredient("Cornflour","Cornflour",-1,false,642));
        required.add(ingredient("Stock","Stock",-1,false,568));
        required.add(ingredient("fat","fat",-1,false,498));
        register(book,gravy,true);
        p.recipes.refresh(book);p.recipes.pin(gravy);station.reset();
        add(inv,44000,main,241,"backpack","Kitchen",true,0);
        add(inv,44001,44000,241,"backpack","Spare",true,0);
        add(inv,44002,44001,804,"cauldron","",true,0);
        add(inv,44003,44001,642,"cornflour","",false,0);
        inv.updateItemData(44002,99f,0f,1f,(short)-1);
        add(inv,44004,main,241,"backpack","Unrelated",true,0);
        add(inv,44005,44001,804,"cauldron","",true,0);
        inv.updateItemData(44005,99f,0f,1f,(short)-1);
        add(inv,44006,44001,568,"stock","",false,0);
        oven=new CookTargets.Node(44010,289,"oven","oven");
        oven.distance=2.5f;oven.lit=true;
        ovenInventory=new InventoryMetaWindowManager().getPlayerInventory();
        InventoryMetaWindowControl hot=(InventoryMetaWindowControl)ovenInventory;
        for (int i=1;i<=11;i++) {
            long id=44010+i;
            boolean pot=i<=8;
            add(hot,id,-1,pot?804:511,pot?"cauldron":"pie dish","",true,0);
            ovenInventory.getItem(id).setMaterialId(pot?MATERIAL_IRON:MATERIAL_POTTERY);
            hot.updateItemData(id,i==4?29.73f:i==2?29.30f:20f-i,0f,1f,(short)-1);
        }
        CookOutput.Transport previous=p.transfer;
        List<String> moves=new ArrayList<>();
        p.transfer=(owner,id)->moves.add(id+":"+owner);
        t.refresh(hud,true);station.sync();
        List<CookChoiceTree.Row> rows=CookChoiceTree.rows(t,station.equipment(CookRecipes.Zone.CONTAINER),Collections.emptySet());
        int nested=-1;
        for (int i=0;i<rows.size();i++) if (rows.get(i).item!=null && rows.get(i).item.id==44002) nested=i;
        check(nested>=3 && rows.get(nested).depth==3 && rows.get(nested-3).owner.id==main &&
                rows.get(nested-2).owner.id==44000 && rows.get(nested-1).owner.id==44001 &&
                rows.stream().noneMatch(r->r.owner.id==44004 || r.item!=null && r.item.icon==511),
                "Only paths to matching vessels, including the complete nested branch");
        check(station.equip(CookRecipes.Zone.CONTAINER,44014),"Set initial oven pot");
        ui.draw();
        List<WurmDropdownPopup> menus=CookRecipes.read(CookRecipes.field(HeadsUpDisplay.class,"dropdownPopups"),hud);
        hud.clearAllPopups();
        ui.clickHit("select.0.button");
        WurmDropdownPopup popup=menus.get(0);
        CookItemList list=(CookItemList)popup.getComponentAt(popup.x+14,popup.y+36);
        String[] labels=CookRecipes.read(CookRecipes.field(CookItemList.class,"labels"),list);
        int first=(list.parent.y-list.y)/popup.dropDown.height;
        check(labels[first].startsWith("oven (8)") && labels[first+1].contains("29.73"),
                "The oven is visible above the current pot: "+Arrays.toString(labels));
        String out=System.getProperty("cook.preview.dir");
        if (out!=null) new CookSnapshotPaint(ui.body).saveItemList(out+"/cook-runtime-vessel-picker.png",popup,list,600);
        for(float alpha:new float[]{0f,.45f,1f}) list.renderComponent(null,alpha);
        check(popup.getComponentAt(list.filter.x+10,list.filter.y+10) instanceof WurmInputField,"Vessel filter is editable");
        list.filter.handleInput("29.73");
        check(list.height==2*popup.dropDown.height && list.y==list.parent.y,"Matching cauldron and its oven");
        list.filter.handleInput("missing vessel");
        check(list.height==popup.dropDown.height,"Empty vessel search keeps the field open");
        list.filter.handleInput("");
        check(list.height==labels.length*popup.dropDown.height,"Clear restores the complete vessel list");
        hud.clearAllPopups();
        ui.clickHit("select.0.button");popup=menus.get(0);
        list=(CookItemList)popup.getComponentAt(popup.x+14,popup.y+36);
        clickPicker(popup,0,38);
        check(menus.size()==1 && list.height==(labels.length-8)*popup.dropDown.height && station.inventoryId==0,
                "The arrow folds only its own branch and does not commit it");
        popup=menus.get(0);
        clickPicker(popup,(list.y+first*popup.dropDown.height-list.parent.y)/popup.dropDown.height,38);
        popup=menus.get(0);
        clickPicker(popup,(list.y+first*popup.dropDown.height-list.parent.y)/popup.dropDown.height,78);
        ui.draw();
        String group="44010:group:804:cauldron, iron",box="vessels.group."+group;
        check(station.inventoryId==44010 && station.vessel()==0 && ui.enabled(box) &&
                ui.hit("inventory.group.pot.vessels44010:group:511:pie dish, pottery")!=null &&
                ui.hit("vessels.group.44010:group:511:pie dish, pottery")==null &&
                !ui.enabled("book.add2") && moves.isEmpty(),"Browse whole oven, only cauldrons selectable: "+ui.seen.keySet());
        ui.clickHit(box);
        check(station.vessel()==44014 && ui.seen.containsKey("QL 29.73 · cauldron, iron") && moves.isEmpty(),
                "Highest QL in the selected stack, never the carried QL 99 vessel");
        if (out!=null) new CookSnapshotPaint(ui.body).save(out+"/cook-runtime-vessel-group.png");
        checkStackControls(ui,box,null);
        ui.clickHit("book.add3");
        p.down(0,0);
        CookJug jug=CookRecipes.read(CookRecipes.field(CookPanel.class,"gesture"),p);
        p.up(0,0);
        check(jug!=null && jug.dest==44014,"Measuring jug uses the group vessel, never the oven or carried pot");
        ui.clickHit("book.add2");
        check(ui.hit("add.distribute")==null && station.receiving()==44014,"No global distribution in a selected group");
        ui.clickHit("select.2.button");
        ui.clickHit("source.44000");
        check(station.item(2).id==44003 && ui.seen.containsKey("(AUTO-PICK)"),"Use a nested ingredient through its ancestor");
        ui.clickHit("add.item");
        check(moves.equals(Collections.singletonList("44003:44014")),"Add to the best pot, not the oven: "+moves);
        inv.removeItem(44003);add(hot,44003,44014,642,"cornflour","",false,0);
        t.refresh(hud,true);ui.draw();
        check(station.receiving()==44012 && station.vessel()==44012,"Next highest QL in the same stack");
        CookTargets.Node saved=oven;oven=null;t.refresh(hud,true);ui.draw();
        check(station.vessel()==0 && station.receiving()==0 && !ui.enabled("add.item"),"Missing parent never redirects to carried pots");
        oven=saved;t.refresh(hud,true);ui.draw();
        check(station.vessel()==44012,"Restore the same group after access returns");
        ui.clickHit(box);
        check(station.vessel()==0 && station.group==null,"Unchecking the group keeps the oven open");
        ui.clickHit(box);
        ui.clickHit("inventory.group.pot.vessels"+group+".expand");
        ui.rightClick("inventory.item.pot.vessels44011",44011);
        check(station.group!=null && station.vessel()==44012,"Right click leaves distribution unchanged");
        ui.clickHit("inventory.item.pot.vessels44011");
        check(station.vessel()==44011 && station.inventoryId==0 && station.group==null && moves.size()==1,
                "Clicking an individual member leaves group mode without transferring anything");
        ui.clickHit("select.0.button");
        clickPicker(menus.get(0),1,90);
        ui.draw();
        check(station.vessel()==44014 && station.inventoryId==0,"Individual vessel row still selects by ID");
        station.browse(44001);ui.draw();
        String nestedGroup="vessels.group.44001:group:804:cauldron";
        ui.clickHit(nestedGroup);
        check(station.vessel()==44002,"Exactly two identical vessels form a group, lower ID wins ties");
        inv.removeItem(44002);t.refresh(hud,true);ui.draw();
        check(station.vessel()==44005 && ui.enabled(nestedGroup),"A one-member remainder still has a checkbox");
        ui.clickHit(nestedGroup);
        check(station.vessel()==0 && ui.hit(nestedGroup)==null,"Unchecking the last member restores its individual row");
        testFatFromCorpse(hud,ui,inv,hot,moves);
        p.transfer=previous;oven=null;ovenInventory=null;
        inv.removeItem(44000);inv.removeItem(44004);t.refresh(hud,true);
        System.out.println("PASS: filtered nested vessel picker, fold and select oven, QL group, Add, lost parent and individual selection.");
    }

    private static void testFatFromCorpse(HeadsUpDisplay hud,Trace ui,InventoryMetaWindowControl inv,
                                          InventoryMetaWindowControl hot,List<String> moves) {
        CookPanel p=ui.body.panel;
        CookStation station=p.station;
        CookTargets t=p.targets;
        add(inv,44030,t.main.id,40,"corpse of venerable pig","",true,0);
        add(inv,44031,44030,498,"pig fat","",false,0);
        inv.updateItemData(44031,61.82f,0f,3f,(short)-1);
        t.refresh(hud,true);station.sync();
        check(station.equip(CookRecipes.Zone.CONTAINER,44014),"Select the Gravy cauldron");
        ui.draw();ui.clickHit("book.add4");
        moves.clear();ui.clickHit("add.item");
        check(moves.equals(Collections.singletonList("44031:44014")) && !t.choices.manual(station.key(4),44031),
                "Using the suggested fat does not turn its old location into a manual selection");
        inv.removeItem(44031);
        add(hot,44031,44014,498,"pig fat","",false,0);
        hot.updateItemData(44031,61.82f,0f,3f,(short)-1);
        t.refresh(hud,true);ui.draw();
        check(ui.seen.containsKey("Already added") && ui.seen.containsKey("×1 · 3000 g") &&
                !ui.seen.containsKey("Select a source") && !ui.enabled("add.item") && ui.enabled("remove.44031"),
                "The only fat is in the pot, and a second portion is unnecessary: "+ui.seen.keySet());
        String preview=System.getProperty("cook.preview.dir");
        if (preview!=null) new CookSnapshotPaint(ui.body).save(preview+"/cook-runtime-fat-added.png");
        ui.clickHit("remove.44031");
        check(moves.get(1).equals("44031:"+t.main.id),"The cross still returns solids to inventory");
        hot.removeItem(44031);
        add(inv,44031,t.main.id,498,"pig fat","",false,0);
        inv.updateItemData(44031,61.82f,0f,3f,(short)-1);
        t.refresh(hud,true);ui.draw();
        check(station.item(4)!=null && station.item(4).id==44031 && ui.enabled("add.item"),
                "Gravy reselects the same fat returned from the cauldron to the main inventory");
        inv.removeItem(44031);
        add(inv,44031,44030,498,"pig fat","",false,0);
        inv.updateItemData(44031,86.16f,0f,3f,(short)-1);
        add(inv,44032,44030,503,"meat","",false,0);
        add(inv,44033,t.main.id,40,"corpse of aged huge spider","",false,0);
        add(inv,44034,44033,498,"huge spider fat (warm)","",false,0);
        add(inv,44035,44030,498,"beeswax","pig fat",false,0);
        add(inv,44036,44030,498,"wax sealing kit","",false,0);
        add(inv,44037,44030,503,"pig fat","",false,0);
        add(inv,44038,44033,516,"huge spider heart","",false,0);
        add(inv,44039,44030,516,"pig heart","",false,0);
        add(inv,44040,t.main.id,468,"food storage bin","",true,0);
        add(inv,44041,44040,516,"heart","3x",false,0);
        t.refresh(hud,true);station.sync();
        CookRecipes.Line rawHeart=new CookRecipes.Line("Mandatory","raw heart",CookRecipes.Zone.INGREDIENT,(short)516,null);
        check(t.bulk(44041) && rawHeart.matches(t.items.get(44041L)) && rawHeart.matches(t.items.get(44038L)),
                "Hearts from storage and from a corpse count as raw by default");
        CookDanky catalog=new CookDanky();
        for (short id:new short[]{-728,-784,-1256}) {
            CookRecipes.Line heart=catalog.describe(catalog.lookup(id),p.recipes.known).stream()
                    .filter(line->line.name.toLowerCase(Locale.ROOT).endsWith("heart")).findFirst().get();
            check(heart.matches(t.items.get(44038L)) && !heart.matches(t.items.get(44031L)) &&
                    heart.matches(t.items.get(44039L)) && heart.matches(t.items.get(44041L)),
                    "Spider, pig and stored hearts accepted in recipe "+id);
        }
        check(station.equip(CookRecipes.Zone.CONTAINER,44014),"Select a single cauldron for Gravy");
        ui.draw();ui.clickHit("book.add4");
        CookRecipes.Line fat=station.line(4);
        check(ui.hit("add.distribute")==null && ui.seen.keySet().stream().noneMatch(s->s.startsWith("Distribute")) &&
                station.receiving()==44014 && ui.enabled("add.item"),"No distribution on an ingredient card");
        check(station.sources(fat).size()==2 && station.item(4).id==44031 && fat.matches(t.items.get(44034L)) &&
                !fat.matches(t.items.get(44035L)) && !fat.matches(t.items.get(44036L)) && !fat.matches(t.items.get(44037L)),
                "Fat accepts creature names but never custom labels, shared wax icons or unrelated templates");
        check(t.inside(44032,44030) && t.inside(44034,44033) && !t.nodes.get(44030L).storage &&
                !t.nodes.get(44033L).storage,"Corpse contents keep their source without creating an output destination");
        String out=System.getProperty("cook.preview.dir");
        if (out!=null) new CookSnapshotPaint(ui.body).save(out+"/cook-runtime-gravy-fat.png");
        ui.clickHit("select.4.button");
        check(ui.enabled("source.44030") && ui.enabled("source.44033") && ui.enabled("item.44031"),
                "Both corpses appear in the ingredient picker");
        ui.clickHit("item.44031");
        moves.clear();ui.clickHit("add.item");
        check(moves.equals(Collections.singletonList("44031:44014")),"Move only the selected pig fat to the chosen cauldron");
        inv.removeItem(44031);
        add(hot,44031,44014,498,"pig fat (glowing)","",false,0);
        t.refresh(hud,true);ui.draw();
        // A cookbook refresh during rendering replaces Line objects, including the Fat key.
        fat=station.line(4);
        check(t.choices.manual(station.key(4),44031) && station.item(4)==null &&
                new CookContents(p.recipes,t,44014).occupied(fat) && station.receiving()==44014 &&
                station.blocker(44034,44014).equals("Already added"),"One portion of any fat fills the slot without redirecting Add");
        station.browse(44010);ui.draw();ui.clickHit("vessels.group.44010:group:804:cauldron, iron");
        check(station.receiving()==44012 && station.sources(fat).size()==1,
                "Only a selected group skips a pot containing another animal's fat");
        inv.removeItem(44030);inv.removeItem(44033);inv.removeItem(44040);
        System.out.println("PASS: Gravy uses fat from carried corpses, individual cauldron and explicit group distribution.");
    }

    private static void testPieDishInOven(RecipeListWindow book,Trace ui) {
        HeadsUpDisplay hud=book.getHud();
        CookPanel p=ui.body.panel;
        CookTargets t=p.targets;
        CookStation station=p.station;
        Recipe pie=recipe(941,"cottage pie","Baking",668);
        pie.getContainers().add(new RecipeIngredient("pie dish",(byte)0,(short)511,(short)-1,false,false,""));
        pie.getCookers().add(new RecipeIngredient("oven",(byte)0,(short)289,(short)-1,false,false,""));
        RecipeGroup required=pie.addGroup((byte)1,RecipeGroup.INGREDIENT_GROUP_MANDATORY);
        required.add(ingredient("Diced meat","Diced meat",510,true,503));
        required.add(ingredient("raw+mashed potato","mashed veg",521,true,1158));
        required.add(ingredient("Gravy","Gravy",826,true,568));
        RecipeGroup optional=pie.addGroup((byte)2,RecipeGroup.INGREDIENT_GROUP_OPTIONAL);
        optional.add(ingredient("chopped any veg","chopped veg",520,true,1158));
        optional.add(ingredient("Pastry","pastry",605,true,664));
        optional.add(ingredient("cheese","cheese",-1,false,561));
        Recipe pastry=recipe(605,"pastry","Baking",664);
        pastry.setActive(ingredient("Hand","hand",-1,false,1));
        pastry.getContainers().add(new RecipeIngredient("Pottery bowl",(byte)0,(short)347,(short)-1,false,false,""));
        RecipeGroup dough=pastry.addGroup((byte)1,RecipeGroup.INGREDIENT_GROUP_MANDATORY);
        dough.add(ingredient("Flour","flour",504,true,201));
        dough.add(ingredient("Salt","Salt",-1,false,643));
        Recipe flour=recipe(504,"flour","Milling",201);
        flour.setActive(ingredient("Grindstone","Grindstone",-1,false,800));
        flour.setTarget(ingredient("Any cereal","Wheat",-1,false,29));
        register(book,flour,true);register(book,pastry,true);
        register(book,pie,true);
        p.recipes.refresh(book);p.recipes.pin(pie);station.reset();
        oven=new CookTargets.Node(45000,289,"oven (glowing)","oven (glowing)");
        oven.distance=2.4f;oven.lit=true;
        ovenInventory=new InventoryMetaWindowManager().getPlayerInventory();
        InventoryMetaWindowControl hot=(InventoryMetaWindowControl)ovenInventory;
        for (int i=1;i<=3;i++) {
            add(hot,45000+i,-1,511,"pie dish (glowing)","",true,0);
            ovenInventory.getItem(45000+i).setMaterialId(MATERIAL_POTTERY);
        }
        add(hot,45004,45003,503,"diced meat","",false,0);
        add(hot,45005,-1,511,"pottery bowl (glowing)","pie dish",true,0);
        add(hot,45006,-1,511,"pie dish (glowing) extra","",true,0);
        t.refresh(hud,true);ui.draw();
        check(p.recipes.current()==pie && station.heater()==45000 && ui.enabled("select.0.button") &&
                station.equipment(CookRecipes.Zone.CONTAINER).size()==3 && station.vessel()==45001,
                "Master recipe must offer all three glowing pie dishes in the oven without a carried dish");
        List<WurmDropdownPopup> menus=CookRecipes.read(CookRecipes.field(HeadsUpDisplay.class,"dropdownPopups"),hud);
        hud.clearAllPopups();
        ui.clickHit("select.0.button");
        WurmDropdownPopup popup=menus.get(0);
        int x=popup.x+90,y=popup.y+27+2*popup.dropDown.height+popup.dropDown.height/2;
        menuTarget=0;
        popup.getComponentAt(x,y).rightPressed(x,y,1);
        check(menuTarget==45002 && station.vessel()==45001 && menus.isEmpty(),"Picker menu does not choose a new dish");
        ui.clickHit("select.0.button");
        clickPicker(menus.get(0),3,90);ui.draw();
        check(station.vessel()==45003 && ui.hit("inventory.item.pot.inventory45004")!=null,
                "Choose the dish containing meat directly from the master recipe");
        ui.rightClick("select.0",45003);
        String group=CookInventory.groupKey(t.items.get(45003L));
        ui.rightClick("inventory.item.pot.inventory45004",45004);
        String header="inventory.group.heater.inventory45000:"+group;
        ui.rightClick(header,45001,45002,45003);
        ui.clickHit(header+".expand");
        ui.rightClick("inventory.item.heater.inventory45002",45002);
        check(station.vessel()==45003,"The oven menu does not switch the recipe to the clicked dish");
        queueLimit(hud,1);
        CookLayoutProbe.server=new com.wurmonline.client.comm.SimpleServerConnectionClass(null);
        CookScanProbe.checkTake(hud,45002);
        CookLayoutProbe.server=null;
        queueLimit(hud,0);
        hot.removeItem(45002);
        ui.rightClick("inventory.item.heater.inventory45002");
        ui.rightClick(header);
        ui.draw();
        ui.clickHit("heater.browse");
        ui.rightClick("inventory.item.floating45003",45003);
        ui.clickHit("floating.close");
        hot.updateItemData(45003,74.45f,0f,1f,(short)-1);
        t.refresh(hud,true);ui.draw();
        String anyDish="CONTAINERS: Any Pie Dish",anyOven="HEATERS: Any Oven";
        String dish="Container: Oven - Pie Dish, pottery (glowing) Ql 74.45",heater="Heater: Oven (glowing)";
        check(ui.bookColors.get(anyDish)==CookPaint.GOLD && ui.bookColors.get(anyOven)==CookPaint.GOLD,
                "Selecting equipment alone leaves both requirements open");
        ui.clickHit("remember.0.45003");
        check(ui.bookColors.getOrDefault(dish,0)==CookPaint.GREEN && ui.bookColors.get(anyOven)==CookPaint.GOLD,
                "Only the pinned vessel is ready: "+ui.bookColors);
        ui.clickHit("remember.1.45000");
        check(ui.bookColors.getOrDefault(heater,0)==CookPaint.GREEN && !ui.seen.containsKey(anyOven),
                "A pinned heater with unknown quality does not invent a QL");
        oven.quality=81.2f;t.refresh(hud,true);ui.draw();
        heater+=" Ql 81.20";
        check(ui.bookColors.getOrDefault(heater,0)==CookPaint.GREEN && ui.bookColors.get(dish)==CookPaint.GREEN,
                "Each pinned item displays its own quality");
        checkPinnedRows(ui,dish,heater);
        testPieHeat(hud,ui,hot);
        testParentDish(book,ui);
        ui.clickHit("remember.0.45003");
        check(ui.bookColors.get(anyDish)==CookPaint.GOLD && ui.bookColors.get(heater)==CookPaint.GREEN,
                "Unpinning the vessel leaves the heater ready");
        ui.clickHit("remember.0.45003");
        hot.updateItemName(45003,"pie dish");
        t.refresh(hud,true);ui.draw();
        check(station.vessel()==45003 && group.equals(CookInventory.groupKey(t.items.get(45003L))),
                "Cooling preserves the selected dish and group");
        oven=null;ovenInventory=null;t.refresh(hud,true);ui.draw();
        check(station.vessel()==0 && !ui.enabled("select.0.button"),"No stale dish after losing access to the oven");
        check(ui.bookColors.get(anyDish)==CookPaint.GOLD && ui.bookColors.get(anyOven)==CookPaint.GOLD &&
                !ui.seen.containsKey(dish) && !ui.seen.containsKey(heater),"Missing pins restore both requirements");
        ui.clickHit("remember.0.45003");ui.clickHit("remember.1.45000");
        Object card=ui.hit("select.0");
        check("No matching vessel in your inventory or nearby".equals(CookRecipes.read(CookRecipes.field(card.getClass(),"tip"),card)),
                "The empty vessel hint covers nearby inventories too");
        System.out.println("PASS: native inventory menus, exact group IDs, stale rows and single-dish Take on the recorded wire.");
        System.out.println("PASS: Cottage pie master recipe, three glowing dishes in one nearby oven, cooling and loss of access.");
    }

    private static void testPieHeat(HeadsUpDisplay hud,Trace ui,InventoryMetaWindowControl hot) {
        CookPanel p=ui.body.panel;
        add(hot,45007,45003,500,"mashed potato","",false,0);
        add(hot,45008,45003,501,"chopped pumpkin","",false,0);
        hot.updateItemData(45004,80.23f,0f,.9f,(short)-1);
        hot.updateItemData(45007,100f,0f,.5f,(short)-1);
        p.targets.refresh(hud,true);ui.draw();
        check(ui.seen.containsKey("Issues · 1"),"Only gravy is missing before heating: "+ui.bookColors);
        String meatKey=CookChoices.productKey(p.targets.items.get(45004L));
        for (String heat:Arrays.asList(" (glowing)",""," (warm)"," (very warm)"," (HOT)"," (searing hot)"," (glowing)")) {
            hot.updateItemName(45004,"diced meat"+heat);
            hot.updateItemName(45007,"mashed potato"+heat);
            hot.updateItemName(45008,"chopped pumpkin"+heat);
            p.targets.refresh(hud,true);ui.draw();
            CookContents live=new CookContents(p.recipes,p.targets,p.station.vessel());
            check(live.problems.size()==1 && ui.seen.containsKey("Issues · 1") &&
                    !live.invalid(45004) && !live.invalid(45007) && !live.invalid(45008),
                    "Only gravy should be missing at"+heat+": "+live.problems);
            for (CookContents.Portion part:live.byId.values())
                check(ui.bookColors.getOrDefault(part.line.name,0)==CookPaint.GREEN,"Green row for "+part.line.name);
            check(meatKey.equals(CookChoices.productKey(p.targets.items.get(45004L))) &&
                    ui.seen.containsKey("chopped pumpkin"+heat),"Keep the product identity and display the heat");
        }
        testPieCapacity(hud,ui,hot);
        add(hot,45009,45003,568,"gravy (boiling)","",false,0);
        hot.updateItemData(45009,90f,0f,2.4f,(short)-1);
        p.targets.refresh(hud,true);ui.draw();
        check(ui.seen.containsKey("Ingredients ready"),"Boiling gravy completes the recipe: "+ui.bookColors);
        hot.updateItemData(45009,90f,0f,1.9f,(short)-1);
        p.targets.refresh(hud,true);ui.draw();
        check(ui.seen.containsKey("Issues · 1") && new CookContents(p.recipes,p.targets,45003).invalid(45009),
                "Underweight gravy is still an error while boiling");
        hot.updateItemData(45009,90f,0f,2.4f,(short)-1);
        hot.updateItemName(45007,"mashed carrot (glowing)");
        hot.updateItemName(45008,"pumpkin (hot)");
        hot.updateItemName(45004,"minced meat (glowing)");
        p.targets.refresh(hud,true);
        CookContents wrong=new CookContents(p.recipes,p.targets,45003);
        check(wrong.invalid(45004) && wrong.invalid(45007) && wrong.invalid(45008) && !wrong.invalid(45009),
                "Heat cannot change the required vegetable or preparation");
        for (long id:new long[]{45007,45008,45009}) hot.removeItem(id);
        hot.updateItemName(45004,"diced meat");
        p.targets.refresh(hud,true);ui.draw();
        System.out.println("PASS: Cottage pie ingredients through heating and cooling, boiling gravy and wrong preparations.");
    }

    private static void testPieCapacity(HeadsUpDisplay hud,Trace ui,InventoryMetaWindowControl hot) {
        CookPanel p=ui.body.panel;
        CookTargets t=p.targets;
        InventoryMetaWindowControl inv=(InventoryMetaWindowControl)hud.getWorld().getInventoryManager().getPlayerInventory();
        add(inv,45030,t.main.id,314,"measuring jug","",true,0);
        add(inv,45031,t.main.id,804,"cauldron","",true,0);
        add(inv,45032,45031,568,"gravy","",false,0);
        inv.updateItemData(45032,99,0,6.82f,(short)-1);
        add(hot,45033,45003,561,"cheese","",false,0);
        add(hot,45034,45003,664,"pastry","",false,0);
        hot.updateItemData(45033,100,0,.5f,(short)-1);
        hot.updateItemData(45034,100,0,1.211f,(short)-1);
        ovenInventory.getItem(45004).setMaterialId(MATERIAL_MEAT_PORK);
        ovenInventory.getItem(45034).setMaterialId(MATERIAL_RYE);
        t.refresh(hud,true);
        t.choices.choose(CookJug.slot(p.recipes.current(),CookJug.JUG,CookJug.TOOL),45030);
        t.choices.chooseSupply(p.station.key(4),45031,new CookChoices.Option(t.items.get(45032L),"",true));
        ui.draw();
        String range="3288-4441 g";
        check(CookExact.free(t,45003)==4441 && ui.seen.containsKey("Gravy · "+range) &&
                range.equals(new CookJug(p.recipes,t,4,0).range) &&
                range.equals(CookJug.bookRange(p.recipes,t,p.station.line(4),0)) &&
                t.batch(p.recipes,45003).problems.get(0).contains(range),
                "Observed Cottage Pie limit for 4111 g of solids: "+CookExact.free(t,45003)+" / "+ui.bookColors);
        ui.clickHit("book.add4");
        if (ui.enabled("jug.exact")) ui.clickHit("jug.exact");
        CookVolumeField editor=ui.body.volume;
        editor.field.setText("4442");ui.draw();
        check(!ui.enabled("jug.go") && ui.seen.containsKey("Not enough space"),"One gram over the dish limit");
        ui.dragLiquid("source.inventory","select.0","568/gravy",()->{
            ui.expectLiquidHover("gravy · 4 441 g",45003);
            int[] jug=CookInteractionProbe.hit(p,"select.-2");
            ui.body.mouseDraggedOver(jug[0]+8,jug[1]+12);
            ui.expectLiquidHover("gravy · 6 820 g",45030);
            ui.body.mouseExited();
            ui.expectLiquidHover("gravy · 6 820 g",0);
            hud.resetDrag();
        });
        editor.field.setText("4441");ui.draw();
        check(ui.enabled("jug.go") && ui.seen.containsKey("Free 4 441 g"),"Exact accepts the last gram: "+ui.seen.keySet());
        add(hot,45035,45003,568,"gravy","",false,0);
        hot.updateItemData(45035,99,0,2f,(short)-1);
        t.refresh(hud,true);editor.field.setText("2441");ui.draw();
        check(ui.enabled("jug.go") && CookExact.free(t,45003)==2441 && ui.seen.containsKey("Gravy · "+range) &&
                ui.seen.containsKey("Issues · 1"),"A partial pour reduces available room without lowering the recipe minimum");
        ui.dragLiquid("source.inventory","pot.inventory","568/gravy",()->{
            ui.expectLiquidHover("gravy · 2 441 g",45003);
            hud.resetDrag();
        });
        CookRecipes ref=new CookRecipes();
        ref.catalog(true);ref.pin(ref.lookup((short)-941));
        CookRecipes.Line gravy=ref.currentLines.stream().filter(l->l.name.equalsIgnoreCase("Gravy")).findFirst().get();
        check(range.equals(t.batch(ref,45003).range(gravy)),"Reference cookbook uses the same dish and partial fill");
        ref.chooseStep(ref.currentLines.indexOf(gravy),45003);
        CookTakeOut take=new CookTakeOut(ref,45031,45003);
        check(take.liquid && range.equals(new CookJug(ref,t,take,45003).range),
                "The Gravy child step uses the full parent composition and its existing gravy");
        hot.updateItemData(45035,99,0,4.441f,(short)-1);
        t.refresh(hud,true);editor.field.setText("1");ui.draw();
        check(!ui.enabled("jug.go") && CookExact.free(t,45003)==0 && ui.seen.containsKey("Ingredients ready") &&
                ui.seen.containsKey("Gravy · "+range),"A full pie remains valid: "+ui.seen.keySet());
        ui.dragLiquid("source.inventory","select.0","568/gravy",()->ui.expectLiquidHover("gravy · 0 g",45003));
        ui.clickHit("jug.vanilla");
        add(inv,45037,45030,568,"gravy","",false,0);
        inv.updateItemData(45037,99,0,9.8f,(short)-1);
        t.refresh(hud,true);ui.draw();
        ui.dragLiquid("source.inventory","jug.inventory","568/gravy",()->{
            ui.expectLiquidHover("gravy · 200 g",45030);
            hud.resetDrag();
        });
        inv.removeItem(45037);t.refresh(hud,true);ui.draw();
        System.out.println("PASS: native cursor shows the actual pour across dish, partial fill, full dish, jug and pointer exit.");
        ui.clickHit("path.0");
        hot.removeItem(45035);
        add(hot,45036,45003,540,"water","",false,0);
        hot.updateItemData(45036,100,0,.5f,(short)-1);
        t.refresh(hud,true);ui.draw();
        check(ui.seen.containsKey("Gravy · 3288-3941 g"),"Another liquid occupies room without adding dry weight");
        hot.updateItemData(45036,100,0,1.5f,(short)-1);
        t.refresh(hud,true);ui.draw();
        check(ui.bookColors.getOrDefault("Gravy · 2941 g < 3288 g",0)==CookPaint.ERROR,
                "Insufficient space cannot produce an inverted range or relax the minimum");
        hot.removeItem(45036);
        hot.removeItem(45008);
        add(hot,45008,45003,CookRules.icon("carrot"),"chopped carrot","",false,0);
        t.refresh(hud,true);ui.draw();
        check(CookExact.free(t,45003)==5351 && ui.seen.containsKey("Gravy · 3288-4933 g"),
                "A carrot of the same weight takes less room and restores the recipe maximum");
        hot.removeItem(45008);
        add(hot,45008,45003,501,"chopped pumpkin","",false,0);
        hot.removeItem(45033);hot.removeItem(45034);
        t.choices.clearSupply(p.station.key(4));
        inv.removeItem(45032);inv.removeItem(45031);inv.removeItem(45030);
        t.refresh(hud,true);ui.draw();
        System.out.println("PASS: Cottage Pie volume from ingredient sizes, observed 4441 g limit, partial fills and ingredient changes.");
    }

    private static void testParentDish(RecipeListWindow book,Trace ui) {
        CookPanel p=ui.body.panel;
        HeadsUpDisplay hud=book.getHud();
        long inventory=p.targets.main.id;
        InventoryMetaWindowControl inv=(InventoryMetaWindowControl)hud.getWorld().getInventoryManager().getPlayerInventory();
        add(inv,45010,inventory,501,"pumpkin","",false,0);
        add(inv,45011,inventory,940,"knife","",false,0);
        add(inv,45012,inventory,755,"fork","",false,0);
        add(inv,45013,inventory,CookRules.icon("potato"),"potato","",false,0);
        p.targets.refresh(hud,true);ui.draw();
        ui.clickHit("book.line3");
        check(p.recipes.currentName().equals("Mashed Potato") && p.station.receiving()==45003 &&
                p.output.destination==45003 && ui.enabled("receiver.button") &&
                ui.hit("inventory.item.receiver.inventory45004")!=null,
                "Mashed potato opens the selected oven dish as its editable receiver: "+ui.seen.keySet());
        p.recipes.refresh(book);ui.draw();
        check(p.station.receiving()==45003 && !ui.enabled("book.add1") && ui.enabled("cook.prepare"),
                "Recipe refresh preserves the dish and requires mashing the potato first: "+ui.seen.keySet());
        String out=System.getProperty("cook.preview.dir");
        if(out!=null)new CookSnapshotPaint(ui.body).save(out+"/cook-runtime-parent-dish.png");
        ui.clickHit("receiver.button");ui.clickHit("dest"+inventory);ui.clickHit("receiver.remember");
        ui.clickHit("path.0");ui.clickHit("book.line3");
        check(p.station.receiving()==inventory && !ui.enabled("receiver.button"),"Pinned child Inventory has priority");
        ui.clickHit("receiver.remember");ui.clickHit("path.0");ui.clickHit("book.line3");
        check(p.station.receiving()==45003 && ui.enabled("receiver.button"),"Inherited again after unpinning Inventory");
        ui.clickHit("path.0");ui.clickHit("book.line4");
        check(p.station.potIndex>=0 && p.station.vessel()!=45003,"Gravy cannot inherit an incompatible pie dish");
        ui.clickHit("path.0");
        check(p.station.vessel()==45003 && p.station.heater()==45000,"Return to the same dish and oven");
        ui.clickHit("book.line5");
        check(p.recipes.current().getRecipeId()==520 && p.station.receiving()==45003,"Chopped veg opens the same dish");
        CookChoices.Option pumpkin=p.station.sources(p.station.line(1)).stream().filter(o->o.id==45010).findFirst().get();
        p.targets.choices.chooseSupply(p.station.key(1),inventory,pumpkin);
        p.targets.refresh(hud,true);ui.draw();ui.clickHit("book.line1");
        check(!ui.enabled("book.add1") && ui.hit("add.item")!=null && !ui.enabled("add.item") &&
                ui.enabled("cook.prepare") && ui.seen.containsKey("Prepare first") &&
                p.station.blocker(45010,45003).equals("Prepare first"),"Raw pumpkin must be chopped: "+ui.seen.keySet());
        if(out!=null)new CookSnapshotPaint(ui.body).save(out+"/cook-runtime-chop-before-add.png");
        ui.clickHit("select.1.button");
        filter(ui,"sources","unavailable");
        check(ui.hit("item.45010")==null && ui.seen.containsKey("No match"),"No stale ingredient rows");
        filter(ui,"sources","PumPKin");
        check(ui.hit("item.45010")!=null && ui.hit("item.45013")==null,"Only pumpkins in the ingredient list");
        ui.clickHit("item.45010");
        List<String> moves=new ArrayList<>(),actions=new ArrayList<>();
        CookOutput.Transport transfer=p.transfer;
        CookPanel.RecipeSender sender=p.recipeSender;
        p.transfer=(owner,id)->moves.add(id+":"+owner);
        p.recipeSender=(a,b,c)->actions.add(c.getId()+"/"+b[0]);
        ui.clickHit("book.add1");ui.clickHit("add.item");
        check(moves.isEmpty() && actions.isEmpty(),"Disabled Add never transfers the raw pumpkin");
        ui.clickHit("cook.prepare");
        check(moves.isEmpty() && actions.equals(Collections.singletonList("8520/45010")),"Cook still chops the selected pumpkin");
        inv.removeItem(45010);add(inv,45014,inventory,501,"chopped pumpkin","",false,0);
        observePair(p,hud);
        check(moves.equals(Collections.singletonList("45014:45003")),"Only the chopped result goes to the inherited dish: "+moves);
        inv.removeItem(45014);
        InventoryMetaWindowControl hot=(InventoryMetaWindowControl)ovenInventory;
        add(hot,45014,45003,501,"chopped pumpkin","",false,0);
        observePair(p,hud);ui.draw();ui.clickHit("path.0");
        check(!p.output.busy() && ui.bookColors.get(p.station.line(5).name)==CookPaint.GREEN,
                "The parent recognizes the delivered ingredient");
        hot.removeItem(45014);
        p.transfer=transfer;p.recipeSender=sender;
        testPastryFlour(book,ui,inv,inventory);
        for(long id:new long[]{45011,45012,45013})inv.removeItem(id);
        p.targets.refresh(hud,true);ui.draw();
        System.out.println("PASS: raw vegetable Add disabled in both places, Cook sends only the chopped result to the parent dish.");
        System.out.println("PASS: parent dish in Mashed potato, refresh, pinned Inventory, unpin and incompatible Gravy.");
    }

    private static void filter(Trace ui,String key,String text) {
        Map<String,ChamomiloUiV1TextField> fields=CookRecipes.read(CookRecipes.field(WurmCookWindow.class,"tableSearch"),ui.body);
        ChamomiloUiV1TextField field=fields.get(key);
        check(field!=null && ui.body.getComponentAt(field.x+10,field.y+10) instanceof WurmInputField,
                "Visible filter receives keyboard focus: "+key);
        field.handleInput(text);ui.draw();
    }

    private static void testPastryFlour(RecipeListWindow book,Trace ui,InventoryMetaWindowControl inv,long inventory) {
        CookPanel p=ui.body.panel;
        HeadsUpDisplay hud=book.getHud();
        add(inv,45021,inventory,347,"pottery bowl","First",true,0);
        add(inv,45022,inventory,347,"pottery bowl","Pastry",true,0);
        inv.updateItemData(45021,100f,0f,1f,(short)-1);
        add(inv,45023,inventory,800,"grindstone","",false,0);
        add(inv,45024,inventory,29,"wheat","",false,0);
        p.targets.refresh(hud,true);ui.draw();
        ui.clickHit("book.line6");
        check(p.recipes.current().getRecipeId()==605 && p.station.equip(CookRecipes.Zone.CONTAINER,45022),
                "Select the second pottery bowl for Pastry");
        ui.draw();ui.clickHit("remember.0.45022");
        ui.clickHit("book.line1");p.recipes.refresh(book);ui.draw();
        check(p.recipes.current().getRecipeId()==504 && p.station.receiving()==45022 && p.output.destination==45022 &&
                ui.enabled("receiver.button"),"Flour inherits the immediate Pastry bowl, not the Cottage pie dish");
        String out=System.getProperty("cook.preview.dir");
        if (out!=null) new CookSnapshotPaint(ui.body).save(out+"/cook-runtime-pastry-flour.png");
        p.targets.expanded.remove(45000L);
        ui.clickHit("receiver.button");
        filter(ui,"destinations","PiE DiSh");
        if (out!=null) new CookSnapshotPaint(ui.body).save(out+"/cook-runtime-filter.png");
        check(ui.hit("dest45003")!=null && ui.hit("dest45000")!=null && ui.hit("dest45022")==null,
                "Case-insensitive filter includes a folded oven and matching dishes: "+ui.seen.keySet());
        filter(ui,"destinations","no such container");
        check(ui.hit("dest45003")==null && ui.seen.containsKey("No match"),"Empty filter result is editable");
        ui.clickHit("closeOutput");ui.clickHit("receiver.button");
        check(ui.body.filterText("destinations").isEmpty() && !p.targets.expanded.contains(45000L),
                "Reopening clears the query and preserves tree expansion");
        filter(ui,"destinations","fIRst");ui.clickHit("dest45021");ui.clickHit("receiver.remember");
        ui.clickHit("path.1");
        check(p.station.vessel()==45022 && p.station.pinned(0),"Back from Flour restores the saved Pastry bowl");
        ui.clickHit("path.0");
        check(p.station.vessel()==45003 && p.station.pinned(0),"Back from Pastry restores the saved Cottage pie dish");
        ui.clickHit("book.line6");
        check(p.station.vessel()==45022,"Pastry's own default wins on reentry");
        ui.clickHit("book.line1");
        check(p.station.receiving()==45021 && !ui.enabled("receiver.button"),"Flour's own default wins on reentry");
        ui.clickHit("receiver.remember");ui.clickHit("path.1");ui.clickHit("book.line1");
        check(p.station.receiving()==45022 && ui.enabled("receiver.button"),"Flour inherits again after unpinning");
        ui.clickHit("path.1");ui.clickHit("remember.0.45022");ui.clickHit("book.line1");ui.clickHit("path.1");
        check(p.station.vessel()==45022 && !p.station.pinned(0),"Back also restores the temporary parent choice");
        ui.clickHit("remember.0.45022");ui.clickHit("book.line1");
        String grain=p.station.key(1),mill=p.station.key(0);
        CookChoices choices=p.targets.choices;
        CookChoices.Option wheat=p.station.sources(p.station.line(1)).stream().filter(o->o.id==45024).findFirst().get();
        choices.chooseSupply(grain,inventory,wheat);
        choices.remember(mill,45023);
        reopen(book,ui);
        check(p.recipes.path.size()==3 && p.recipes.current().getRecipeId()==504 &&
                p.station.receiving()==45022 && p.station.item(1).id==45024 && ui.enabled("receiver.button") &&
                p.station.selected(0)==45023,"Reopen at Flour with the inherited bowl, exact wheat and grindstone");
        ui.clickHit("receiver.remember");ui.clickHit("path.0");
        String dish=p.station.key(0),heater=p.station.key(1),meat=p.station.key(2);
        choices.chooseSupply(meat,inventory,null);
        ui.clickHit("choose");ui.clickHit("cancel");reopen(book,ui);
        ui.clickHit("book.line6");ui.clickHit("book.line1");
        check(choices.manual(grain,45024) && choices.hasAutoPick(meat) && p.station.selected(0)==45023 &&
                p.station.receiving()==45022 && !ui.enabled("receiver.button") && choices.pins.get(dish)==45003 &&
                choices.pins.get(heater)==45000,"Navigation, catalogue preview and reopen keep the preparation");
        CookPins reloaded=new CookPins();reloaded.use("Test world","CookTester");
        check(reloaded.get(mill)==45023 && reloaded.get(dish)==0 && reloaded.get(heater)==0 &&
                reloaded.get("receiver.504")==0,"Only the grindstone is saved to disk");
        ui.clickHit("choose");p.searchName("pastry");p.searchIngredient("");ui.draw();
        ui.clickHit("recipe605");ui.clickHit("preview.select");
        check(p.recipes.goal().getRecipeId()==605 && !p.station.pinned(0) && p.station.vessel()==45021 &&
                !choices.manual(grain,45024) && !choices.hasAutoPick(meat) && choices.pins.get(dish)==0 &&
                choices.pins.get(heater)==0 && choices.pins.get("receiver.504")==0 && choices.pins.get(mill)==45023,
                "Selecting Pastry as a new master clears even the nested choices, except the tool");
        ui.clickHit("book.line1");
        check(p.station.receiving()==45021 && ui.enabled("receiver.button") && p.station.selected(0)==45023 &&
                p.station.pinned(0),"New preparation supplies its own bowl and keeps the pinned tool");
        ui.clickHit("remember.0.45023");
        ui.clickHit("choose");p.searchName("cottage pie");ui.draw();
        ui.clickHit("recipe941");ui.clickHit("preview.select");
        check(!p.station.pinned(0) && !p.station.pinned(1) && p.station.vessel()!=45003 &&
                ui.bookColors.get("CONTAINERS: Any Pie Dish")==CookPaint.GOLD,"Returning to the old recipe starts fresh");
        check(p.station.equip(CookRecipes.Zone.CONTAINER,45003),"Select dish again");ui.draw();
        ui.clickHit("remember.0.45003");ui.clickHit("remember.1.45000");
        System.out.println("PASS: tools alone persist, master change clears manual ingredients, auto-pick, heater, cookware and receiver.");
        for(long id:new long[]{45021,45022,45023,45024})inv.removeItem(id);
        System.out.println("PASS: Cottage pie > Pastry > Flour, inherited bowl, separate defaults, return and container filter.");
    }

    private static void checkPinnedRows(Trace ui,String dish,String heater) {
        WurmCookWindow body=ui.body;
        int w=body.width,h=body.height;
        body.setLocation(body.x,body.y,1280,716);
        ui.draw();
        String out=System.getProperty("cook.preview.dir");
        if (out!=null) {
            CookSnapshotPaint preview=new CookSnapshotPaint(body);
            preview.save(out+"/cook-runtime-pinned-equipment.png");
            for (String key:new String[]{"book.text0","book.text1","book.line2"}) {
                int[] box=CookInteractionProbe.hit(body.panel,key);
                check((preview.output.getRGB(box[0]-body.x+2,box[1]-body.y+2)&0xffffff)==0x304624,
                        "Ready equipment and prepared ingredients share a green background: "+key);
            }
        }
        CookText text=new CookText();
        for (String locale:new String[]{"en","ru","pt-BR","de"}) for (int pixels:new int[]{14,16,18})
            for (int width:new int[]{900,1280}) {
                body.setLocation(body.x,body.y,width,Math.round(width*716f/1280));
                Trace view=new Trace(body) {
                    @Override String language(){return locale;}
                    @Override int size(){return pixels;}
                };
                view.draw();
                for (String original:new String[]{heater,dish}) {
                    String label=text.get(original.substring(0,original.indexOf(':')),locale)+original.substring(original.indexOf(':'));
                    Object row=view.hit(original.equals(heater)?"book.text0":"book.text1");
                    check(view.bookColors.getOrDefault(label,0)==CookPaint.GREEN &&
                            label.equals(CookRecipes.read(CookRecipes.field(row.getClass(),"tip"),row)),
                            "Full localized equipment tooltip "+locale+" "+width);
                    for (boolean bold:new boolean[]{false,true}) {
                        java.awt.Font f=CookTypography.font(pixels-2,bold,false);
                        java.awt.Rectangle ink=CookTypography.ink(label,pixels-2,bold,false);
                        double advance=f.getStringBounds(label,ui.metrics).getWidth();
                        check(f.canDisplayUpTo(label)<0 && (width<1280 ||
                                Math.max(advance,ink.x+ink.width)-Math.min(0,ink.x)<=new CookLayout(0,0,width,body.height).bookW-34),
                                "Pinned label fits at normal width "+label+" "+pixels);
                    }
                }
            }
        body.setLocation(body.x,body.y,w,h);ui.draw();
        System.out.println("PASS: green pinned equipment rows and complete hints, four locales, two widths, three reading sizes.");
    }

    private static void testItemList(HeadsUpDisplay hud,Trace ui) {
        List<WurmDropdownPopup> menus=CookRecipes.read(CookRecipes.field(HeadsUpDisplay.class,"dropdownPopups"),hud);
        ui.clickHit("select.-2.button");
        WurmDropdownPopup popup=menus.get(menus.size()-1);
        int x=popup.x+12,y=popup.y+popup.height/2;
        CookItemList list=(CookItemList)popup.getComponentAt(x,y);
        check(list.height==popup.dropDown.height && list.width==popup.width-6,"Single jug uses full width without arrows");
        for(float alpha:new float[]{0f,.45f,1f}) list.renderComponent(null,alpha);
        String out=System.getProperty("cook.preview.dir");
        if (out!=null) {
            for (int ms:new int[]{0,600}) {
                CookSnapshotPaint snapshot=new CookSnapshotPaint(ui.body);
                snapshot.saveItemList(out+"/cook-runtime-jug-picker-"+ms+".png",popup,list,ms);
                int px=list.x+list.width-5-ui.body.x,py=list.y-ui.body.y;
                check((snapshot.output.getRGB(px,py)&0xffffff)==(ms==0?0xffe083:0x76bd7c),"Opening accent settles");
                check((snapshot.output.getRGB(px,py+5)&0xffffff)==(ms==0?0x307347:0x21583a),"Current item stays green");
            }
        }
        list.leftPressed(x,y,1);
        list.leftReleased(x,y);
        check(menus.isEmpty(),"Clicking the current jug dismisses the dropdown");

        List<CookChoices.Option> rows=new ArrayList<>();
        for(int i=0;i<12;i++) rows.add(new CookChoices.Option(new CookTargets.Node(500+i,289,"Oven "+i,"oven")));
        List<Long> picks=new ArrayList<>();
        CookChoices.open(hud,"equipment",rows,rows.get(11),"Inventory",100,hud.getHeight()-70,400,58,ui,picks::add);
        popup=menus.get(0);
        int step=popup.dropDown.height;
        x=popup.x+40;y=popup.y+popup.height-3-step/2;
        list=(CookItemList)popup.getComponentAt(x,y);
        check(popup.y+popup.height==hud.getHeight()-70 && popup.height==step*8+6 &&
                list.width==popup.width-24 && list.y+step*11+step/2==y,"Open above card, scroll active row into view");
        list.leftPressed(x,y,1);
        list.leftReleased(x,y-step);
        check(picks.isEmpty() && menus.size()==1,"Releasing on another row cannot commit");
        list.leftPressed(x,y-step,1);
        list.leftReleased(x,y-step);
        check(picks.equals(Collections.singletonList(510L)) && menus.isEmpty(),"Pick scrolled item by ID and dismiss");
        for (int pixels=14;pixels<=18;pixels++) {
            final int size=pixels;
            Trace sized=new Trace(ui.body) { @Override int size() {return size;} };
            int cardTop=hud.getHeight()-58-26;
            CookChoices.open(hud,"equipment",rows.subList(0,1),rows.get(0),"Inventory",
                    hud.getWidth()-220,cardTop,220,58,sized,picks::add);
            popup=menus.get(0);
            check(popup.height==size+14+6 && popup.y+popup.height==cardTop && popup.x+popup.width==hud.getWidth(),
                    "Keep the full card visible near the lower right corner at "+size+" px");
            list=(CookItemList)popup.getComponentAt(popup.x+16,popup.y+10);
            list.mouseMoved(popup.x+16,popup.y+10);
            list.renderComponent(null,.25f);
            hud.clearAllPopups();
        }
        System.out.println("PASS: jug picker opening, settled color, native hits, dismissal and scrolling.");
    }

    private static void checkJugCaptions(int pixels,int width,String... labels) {
        java.awt.font.FontRenderContext ctx=new java.awt.font.FontRenderContext(null,true,false);
        for (String text:labels) for (boolean bold:new boolean[]{false,true}) {
            java.awt.Font font=CookTypography.font(pixels,bold,true);
            java.awt.Rectangle ink=CookTypography.ink(text,pixels,bold,true);
            int baseline=CookTypography.baseline(32,pixels,true);
            double advance=font.getStringBounds(text,ctx).getWidth();
            double extent=Math.max(advance,ink.x+ink.width)-Math.min(0,ink.x);
            check(font.canDisplayUpTo(text)<0 && extent<=width-8 && ink.y+baseline>=1 && ink.y+ink.height+baseline<=30,
                    "Exact caption bounds "+text+" "+extent+" of "+width+" at "+pixels);
        }
    }

    private static void checkExactLayout(Trace ui) {
        WurmCookWindow body=ui.body;
        int w=body.width,h=body.height;
        for(int width:new int[]{928,1024,1280,1840}) {
            body.setLocation(body.x,body.y,width,Math.round(width*716f/1280));
            for (String tag:new String[]{"en","de","pt-BR","ru"}) for(int size:new int[]{14,16,18}) {
                Trace localized=new Trace(body) {
                    @Override String language() { return tag; }
                    @Override int size() { return size; }
                };
                localized.draw();
                CookJugButtons b=CookRecipes.read(CookRecipes.field(CookPanel.class,"jugButtons"),body.panel);
                checkJugCaptions(b.modes,(b.width-4)/2,"Vanilla","Exact");
                checkJugCaptions(b.actions,b.left,b.pour,b.stop);
                checkJugCaptions(b.actions,b.right,b.empty);
                check(localized.enabled("jug.go") && body.volume.visible && body.volume.field.value().equals("2 250 000") &&
                        body.volume.field.x+body.volume.field.width<body.x+body.width && localized.hit("jug.inventory")==null,
                        "Exact layout and input at "+width+" "+tag+" "+size);
            }
        }
        body.setLocation(body.x,body.y,w,h);
        ui.draw();
    }

    private static void exactTick(CookPanel panel) {
        panel.tick(true,true,CookScanProbe.clock+150);
    }
    private static void testExact(HeadsUpDisplay hud,Trace ui,InventoryMetaWindowControl c,List<String> moves) {
        CookPanel panel=ui.body.panel;
        CookVolumeField editor=ui.body.volume;
        check(CookExact.MAX==2250000 && CookExact.plan(CookExact.MAX).length==225,"Huge tub capacity");
        int[] best=new int[CookExact.MAX+1];
        for (int n=1;n<best.length;n++) {
            best[n]=n;
            for (int g:CookJug.GRAMS) if (g<=n) best[n]=Math.min(best[n],1+best[n-g]);
            if (n>10000 && n%10000!=0 && n!=CookExact.MAX-1) {
                if(CookExact.pours(n)!=best[n])throw new AssertionError("Nonminimal plan "+n);
                continue;
            }
            int[] plan=CookExact.plan(n);
            check(plan.length==best[n] && Arrays.stream(plan).map(i->CookJug.GRAMS[i]).sum()==n,"Minimal pours "+n);
        }
        check(!editor.visible && ui.enabled("jug.exact"),"Vanilla by default");
        ui.clickHit("jug.exact");
        check(editor.visible && ui.hit("jug.inventory")==null && ui.hit("dose.0")==null &&
                ui.hit("jug.fill")==null && !ui.enabled("jug.go") && !ui.enabled("jug.empty"),"Exact layout");
        ui.dragLiquid("source.inventory","select.-2","540/water",null);
        check(moves.equals(Collections.singletonList("925:923")) && volumes.isEmpty(),
                "Idle Exact allows a manual drag without starting the dosing sequence");
        moves.clear();
        for (String invalid:new String[]{"","0","-1","1.2","6g","2 250 001","12345678"}) {
            editor.field.setText(invalid);ui.draw();
            check(!ui.enabled("jug.go"),"Invalid exact request "+invalid);
        }
        editor.field.setText("");ui.draw();
        WurmInputField input=CookRecipes.read(CookRecipes.field(ChamomiloUiV1TextField.class,"input"),editor.field);
        check(ui.body.getComponentAt(input.x+3,input.y+2)==input,"Native volume editor hit");
        for(char digit:"1234567".toCharArray()) input.keyTyped(digit);
        check(editor.field.value().equals("1 234 567") && editor.amount==1234567,"Grouping during typing "+editor.field.value());
        editor.field.setText("1234");ui.draw();
        try {
            CookRecipes.field(WurmInputField.class,"editPos").setInt(input,3);
            CookRecipes.field(WurmInputField.class,"selectionStart").setInt(input,3);
        } catch(IllegalAccessException e) {throw new AssertionError(e);}
        input.keyTyped('5');input.keyTyped('6');
        check(editor.field.value().equals("125 634"),"Preserve middle caret "+editor.field.value());
        editor.field.setText("2001");ui.draw();
        check(!ui.enabled("jug.go") && ui.seen.containsKey("Not enough liquid"),"No overdraft");
        editor.field.setText("2000");ui.draw();
        check(ui.enabled("jug.go") && ui.colors.get("TO CONTAINER")==CookPaint.GREEN,"Exact source balance");
        c.updateItemData(922,99f,0f,62f,(short)-1);
        ui.clickHit("jug.go");
        check(!ui.enabled("jug.go") && volumes.isEmpty() && moves.isEmpty(),"Recheck space on stale click");
        c.updateItemData(922,99f,0f,1f,(short)-1);
        add(c,926,923,540,"water","",false,0);
        panel.targets.refresh(hud,true);ui.draw();
        check(!ui.enabled("jug.go") && ui.enabled("jug.empty"),"Only empty a nonempty jug");
        ui.clickHit("jug.empty");
        check(dropped.equals(Collections.singletonList(926L)) && moves.isEmpty(),"EMPTY discards only the liquid");
        dropped.clear();c.removeItem(926);
        com.wurmonline.client.comm.ServerConnectionListenerClass listener=
                new com.wurmonline.client.comm.ServerConnectionListenerClass(null,hud.getWorld());
        CookLayoutProbe.server=new com.wurmonline.client.comm.SimpleServerConnectionClass(listener);
        CookScanProbe.clock=CookPanel.now()+2000;
        InventoryMetaWindowManager manager=hud.getWorld().getInventoryManager();
        CookScanProbe.tub(listener,9600,1.1f,"North tub");
        CookScanProbe.tub(listener,9601,1.3f,"South tub");
        manager.addWindow(9600,"North tub");manager.addWindow(9601,"South tub");
        InventoryMetaWindowControl from=manager.getWindow(9600),to=manager.getWindow(9601);
        add(from,9602,9600,540,"water","",false,0);
        from.updateItemData(9602,99f,0f,2250f,(short)-1);
        exactTick(panel);ui.draw();
        ui.clickHit("select.1.button");
        check(!editor.visible,"Volume field hidden while choosing source");
        ui.clickHit("item.9602");
        editor.field.setText("2250000");ui.draw();
        check(!ui.enabled("jug.go") && ui.seen.containsKey("Not enough space"),"Full tub cannot fit in cauldron");
        ui.clickHit("jug.destination");
        List<WurmDropdownPopup> menus=CookRecipes.read(CookRecipes.field(HeadsUpDisplay.class,"dropdownPopups"),hud);
        ChamomiloUiV1DropDown picker=(ChamomiloUiV1DropDown)menus.get(menus.size()-1).dropDown;
        String[] options=CookRecipes.read(CookRecipes.field(WurmDropDown.class,"options"),picker);
        int target=-1;
        for(int i=0;i<options.length;i++) {
            if(options[i].contains("South tub"))target=i;
            check(!options[i].contains("North tub"),"No circular transfer");
        }
        check(target>0,"Destination tub by ground model "+Arrays.toString(options));
        WurmDropdownPopup popup=menus.get(menus.size()-1);
        CookItemList destinations=(CookItemList)popup.getComponentAt(popup.x+14,popup.y+36);
        destinations.filter.handleInput("south tub");
        clickPicker(popup,0,90);ui.body.mouseExited();ui.draw();
        check(picker.selectedIndex()==target,"Filtered result selects the original transfer target");
        check(ui.enabled("jug.go") && ui.seen.containsKey("Pours · 225"),"Full tub fits "+ui.seen.keySet());
        checkExactLayout(ui);
        String out=System.getProperty("cook.preview.dir");
        if(out!=null)new CookSnapshotPaint(ui.body).save(out+"/cook-runtime-exact.png");
        ui.clickHit("jug.go");
        check(volumes.equals(Arrays.asList(737)) && ui.enabled("jug.stop"),"Set first volume");
        check(ui.ground(922)!=null && !ui.enabled(ui.ground(922)),"Exact locks the cauldron's ground action");
        ui.drag("Water 1000 g","Measuring jug");
        check(hud.getDraggedItem()==null && moves.isEmpty(),"A running dose owns the jug");
        WurmCookWindow.eventMessage(hud,"Local","You carefully adjust the measuring jug volume by utilising a small wheel on the bottom and set it to 10kg.");
        exactTick(panel);exactTick(panel);
        check(moves.isEmpty(),"No blind fill on unrelated message or elapsed time");
        check(panel.stopCurrent(),"Cancel pending set");
        ui.draw();ui.clickHit("jug.go");
        panel.tick(true,true,CookScanProbe.clock+CookExact.TIMEOUT);
        check(moves.isEmpty() && !panel.stopCurrent(),"Timeout never retries");
        ui.draw();ui.clickHit("jug.go");
        WurmCookWindow.eventMessage(hud,":Event","You carefully adjust the measuring jug volume by utilising a small wheel on the bottom and set it to 10kg.");
        exactTick(panel);
        add(c,9699,923,540,"water","",false,0);
        c.updateItemData(9699,99f,0f,9f,(short)-1);
        from.updateItemData(9602,99f,0f,2241f,(short)-1);
        exactTick(panel);ui.draw();
        check(moves.equals(Arrays.asList("9602:923")) && ui.enabled("jug.empty") && !ui.enabled("jug.go") &&
                dropped.isEmpty(),"A partial fill is never poured or discarded automatically");
        c.removeItem(9699);moves.clear();
        volumes.clear();
        // Two equal fills, a setting change and a final intact stack. The
        // destination's old weight is intentionally nonzero.
        from.updateItemData(9602,99f,0f,20.082f,(short)-1);
        add(to,9603,9601,540,"water (warm)","",false,0);
        to.updateItemData(9603,99f,0f,.5f,(short)-1);
        editor.field.setText("20082");panel.targets.refresh(hud,true);ui.draw();ui.clickHit("jug.go");
        int remaining=20082,done=0,previous=-1,commands=0;
        for (int setting:CookExact.plan(20082)) {
            int dose=CookJug.GRAMS[setting];
            if (previous!=setting) {
                commands++;
                check(volumes.size()==commands && volumes.get(commands-1)==725+setting,"Adjust once per setting "+volumes);
                WurmCookWindow.eventMessage(hud,":Event","You carefully adjust the measuring jug volume by utilising a small wheel on the bottom and set it to "+CookJug.volume(setting)+".");
                exactTick(panel);
            }
            previous=setting;
            check(moves.equals(Arrays.asList("9602:923")),"Fill from locked tub "+moves);
            remaining-=dose;
            if(remaining==0)from.removeItem(9602);
            else from.updateItemData(9602,99f,0f,remaining/1000f,(short)-1);
            exactTick(panel);exactTick(panel);
            check(moves.size()==1,"Wait for jug receipt");
            long portion=remaining==0?9602:9650+commands;
            add(c,portion,923,540,"water","",false,0);
            c.updateItemData(portion,99f,0f,dose/1000f,(short)-1);
            exactTick(panel);exactTick(panel);
            check(moves.equals(Arrays.asList("9602:923",portion+":9601")),"Only confirmed portion to second tub "+moves);
            moves.clear();done+=dose;
            to.updateItemName(9603,"water");
            to.updateItemData(9603,99f,0f,(500+done)/1000f,(short)-1);
            exactTick(panel);
            check(moves.isEmpty(),"Wait for jug debit too");
            c.removeItem(portion);
            exactTick(panel);
        }
        ui.draw();
        check(ui.seen.containsKey("Transferred · 20 082 g") && volumes.size()==5 && moves.isEmpty() &&
                CookJug.grams(panel.targets.items.get(9603L))==20582,"Full exact transfer "+ui.seen.keySet());
        // A non-recipe liquid can only be chosen explicitly. Verify that a
        // full tub is not limited to one jug or to a cooking recipe's pot.
        add(from,9604,9600,541,"milk","",false,0);
        from.updateItemData(9604,99f,0f,2250f,(short)-1);
        panel.targets.refresh(hud,true);ui.draw();
        ui.clickHit("select.1.button");ui.clickHit("item.9604");
        check(!ui.enabled("jug.go") && ui.seen.containsKey("Incompatible contents"),"Reject milk into water");
        to.removeItem(9603);
        editor.field.setText("2 250 000");
        volumes.clear();panel.targets.refresh(hud,true);ui.draw();ui.clickHit("jug.go");
        WurmCookWindow.eventMessage(hud,":Event","You carefully adjust the measuring jug volume by utilising a small wheel on the bottom and set it to 10kg.");
        exactTick(panel);
        for(int i=1;i<=225;i++) {
            long portion=i==225?9604:30000+i;
            if (i==225) from.removeItem(9604);
            else from.updateItemData(9604,99f,0f,2250-i*10,(short)-1);
            add(c,portion,923,541,"milk","",false,0);
            c.updateItemData(portion,99f,0f,10f,(short)-1);
            exactTick(panel);
            check(moves.equals(Arrays.asList("9604:923",portion+":9601")),"Tub portion "+i+" "+moves);
            moves.clear();c.removeItem(portion);
            if(i==1)add(to,9605,9601,541,"milk","",false,0);
            to.updateItemData(9605,99f,0f,10*i,(short)-1);
            exactTick(panel);
        }
        ui.draw();
        check(ui.seen.containsKey("Transferred · 2 250 000 g") && volumes.equals(Arrays.asList(737)) &&
                moves.isEmpty() && CookExact.free(panel.targets,9601)==0,"225 confirmed pours with one setting");
        ui.clickHit("jug.vanilla");
        check(!editor.visible && ui.enabled("dose.0"),"Vanilla restored");
        manager.removeWindow(9600);manager.removeWindow(9601);
        String vesselSlot=panel.station.key(0),sourceSlot=panel.station.key(1);
        panel.targets.choices.remember(vesselSlot,920);
        CookLayoutProbe.server=null;CookScanProbe.clock=0;
        panel.targets.refresh(hud,true);ui.draw();
        check(panel.recipes.current()==null && panel.targets.choices.pins.get(vesselSlot)==0 &&
                panel.targets.choices.preferredItem(sourceSlot)==0,"Disconnect clears cooking selections");
        panel.searchName("Stock");panel.searchIngredient("");ui.draw();
        ui.clickHit("recipe728");ui.clickHit("preview.select");
        ui.click("Water · 1024-1536 g");
        ui.clickHit("select.1.button");ui.clickHit("item.925");
        volumes.clear();
        System.out.println("PASS: Exact input, 48 layouts, all 2250000 optimal dose counts, 225 tub pours, partial fill, stop, timeout and split inventory receipts.");
    }

    private static void testJug(RecipeListWindow book,Trace ui) {
        Recipe stock=recipe(728,"Stock","Hot food cooking",568);
        stock.getContainers().add(new RecipeIngredient("Cauldron",(byte)0,(short)804,(short)-1,false,false,""));
        stock.setTarget(ingredient("Water","Water",-1,false,540));
        stock.addGroup((byte)1,RecipeGroup.INGREDIENT_GROUP_MANDATORY).add(ingredient("Onion","Onion",-1,false,355));
        register(book,stock,true);
        CookPanel panel=ui.body.panel;
        panel.recipes.refresh(book);
        panel.recipes.pin(stock);
        InventoryMetaWindowControl c=(InventoryMetaWindowControl)book.getHud().getWorld()
                .getInventoryManager().getPlayerInventory();
        add(c,920,-1,804,"cauldron","",true,0);
        add(c,921,920,355,"onion","",false,0);
        add(c,922,920,540,"water","",false,0);
        add(c,923,-1,314,"measuring jug","",true,0);
        add(c,924,-1,803,"water barrel","",true,0);
        add(c,925,924,540,"water","",false,0);
        c.updateItemData(921,70f,0f,.32f,(short)-1);
        c.updateItemData(925,95f,0f,2f,(short)-1);
        List<String> moves=new ArrayList<>();
        panel.transfer=(dest,id)->moves.add(id+":"+dest);
        panel.targets.refresh(book.getHud(),true);
        ui.draw();
        ui.click("Water · 1024-1536 g");
        check(ui.seen.containsKey("Measuring jug") && ui.seen.containsKey("Water 1000 g") &&
                ui.seen.get("Water 1000 g")[1]<ui.seen.get("Measuring jug")[1],"Water amount stays with the receiver");
        check(ui.ground(922)!=null && ui.enabled(ui.ground(922)) && ui.ground(925)==null &&
                ui.enabled("remove.921") && ui.hit("remove.922")==null,"Active water has its own cross next to the solid Return action");
        testItemList(book.getHud(),ui);
        check(!ui.seen.containsKey("Cook"),"No cooking action before the pour");
        c.updateItemData(922,99f,0f,1.2f,(short)-1);
        panel.targets.refresh(book.getHud(),true);ui.draw();
        check(ui.seen.containsKey("Ingredients ready") && ui.seen.containsKey("Cook") &&
                ui.seen.containsKey("FILL WATER"),"Last liquid enables Cook inside Add: "+ui.seen.keySet());
        c.updateItemData(922,99f,0f,1f,(short)-1);
        panel.targets.refresh(book.getHud(),true);ui.draw();
        check(!ui.seen.containsKey("Cook"),"Underweight hides action");
        c.updateItemName(922,"water (boiling)");
        panel.targets.refresh(book.getHud(),true);
        CookJug heated=new CookJug(panel.recipes,panel.targets,1,0);
        check(heated.inPot==1000 && heated.potLiquid==922 && heated.canFillFromPot,
                "Water in a hot cauldron still matches the barrel and can be measured");
        c.updateItemName(922,"water");
        panel.targets.refresh(book.getHud(),true);ui.draw();
        ui.click("icon.540");
        check(ui.seen.containsKey("water · 2000 g") && ui.seen.containsKey("Ql 95.00 Dam 0.00"),
                "Show water source weight and quality in the same list row");
        ui.rightClick("item.925",925);
        ui.click("water · 2000 g");
        testExact(book.getHud(),ui,c,moves);
        ui.click("TO CAULDRON");
        ui.click("RETURN");
        ui.click("ON GROUND");
        check(moves.isEmpty() && dropped.isEmpty(),"Empty jug cannot pour, return or discard");
        check(ui.seen.get("FILL WATER")[0]<ui.seen.get("TO CAULDRON")[0] &&
                ui.seen.get("TO CAULDRON")[0]<ui.seen.get("RETURN")[0] &&
                ui.seen.get("RETURN")[0]<ui.seen.get("ON GROUND")[0],"Four jug buttons in order");
        check(ui.seen.get("2.00")[1]<ui.seen.get("icon.540")[1],"Source weight above water selector");
        check(ui.seen.get("Drop liquid here")[1]<ui.seen.get("Measuring jug")[1],"Inventory above the jug");
        ui.click("FILL WATER");
        check(moves.equals(Collections.singletonList("925:923")),"Fill from chosen water");
        moves.clear();
        for (int i=0;i<13;i++) {
            ui.click(CookJug.volume(i));
            check(volumes.size()==i+1 && volumes.get(i)==725+i,"Volume action "+i);
            for (int k=0;k<13;k++) check((ui.colors.get(CookJug.volume(k))==CookPaint.GREEN)==(k==i),"Highlight "+i);
            WurmCookWindow.eventMessage(book.getHud(),":Event","You carefully adjust the measuring jug volume by utilising a small wheel on the bottom and set it to "+CookJug.volume(i)+".");
            check(panel.targets.jugDials.get(923L).confirmed==i,"Confirm the setting on the original jug");
        }
        check(!ui.seen.containsKey("Fill measuring jug") && !ui.seen.containsKey("Back"),"Liquid selector has no footer");
        ui.drag("2.00","Water 1000 g");
        ui.drag("Water 1000 g","2.00");
        ui.drag("Water 1000 g","Drop liquid here");
        check(moves.equals(Arrays.asList("925:920","922:924","922:923")),"Direct liquid transfers and fill from pot "+moves);
        moves.clear();
        add(c,929,920,540,"water","",false,0);
        panel.targets.refresh(book.getHud(),true);ui.draw();
        ui.dragLiquid("inventory.item.pot.inventory929","select.-2","540/water",null);
        ui.dragLiquid("inventory.item.pot.inventory922","source.inventory","540/water",null);
        check(moves.equals(Arrays.asList("929:923","922:924")),"Use the clicked water ID when two rows match "+moves);
        c.updateItemName(929,"salty water");
        panel.targets.refresh(book.getHud(),true);ui.draw();
        ui.dragLiquid("inventory.item.pot.inventory929","select.1","540/salty water",null);
        ui.dragLiquid("source.inventory","select.0","540/water",()->ui.expectLiquidHover("water · 0 g",920));
        check(moves.size()==2,"Block both fresh and salt water mixing directions");
        ui.clickHit(ui.ground(929));
        check(dropped.equals(Collections.singletonList(929L)) && moves.size()==2,
                "The selected salty water alone is discarded beside the recipe water");
        dropped.clear();
        c.removeItem(929);panel.targets.refresh(book.getHud(),true);ui.draw();moves.clear();
        int[] from=ui.seen.get("2.00"),to=ui.seen.get("Drop liquid here");
        ui.body.leftPressed(from[0],from[1],1); ui.body.mouseDragged(to[0],to[1]); ui.body.leftReleased(to[0],to[1]);
        check(moves.size()==1 && moves.get(0).equals("925:923"),"Drag water from the source inventory to the jug");
        add(c,926,923,540,"water","",false,0);
        c.updateItemData(925,95f,0f,1.8f,(short)-1);
        c.updateItemData(926,99f,0f,.2f,(short)-1);
        panel.targets.refresh(book.getHud(),true);
        ui.draw();
        ui.click("1 g");
        check(volumes.size()==13,"A filled jug cannot be adjusted");
        check(ui.seen.get("0.20")[1]<ui.seen.get("Measuring jug")[1],"Show liquid weight in jug inventory");
        ui.rightClick("source.inventory",925);
        int[] liquid=ui.seen.get("0.20");
        ui.body.rightPressed(liquid[0],liquid[1],1);
        check(menuTarget==926,"Menu on liquid in the jug targets its contents");
        check(ui.seen.containsKey("1.80"),"The remaining source mass follows the server");
        ui.drag("0.20","1.80");
        ui.drag("0.20","Water 1000 g");
        check(moves.equals(Arrays.asList("925:923","926:924","926:920")),"Jug inventory drag to both targets "+moves);
        moves.subList(1,3).clear();
        ui.dragLiquid("select.1","select.0","540/water",null);
        ui.dragLiquid("inventory.item.pot.inventory922","select.1","540/water",null);
        ui.dragLiquid("select.-2","select.1","540/water",()->ui.expectLiquidHover("water · Up to 200 g",924));
        ui.dragLiquid("select.-2","select.0","540/water",()->ui.expectLiquidHover("water · 200 g",920));
        check(moves.equals(Arrays.asList("925:923","925:920","922:924","926:924","926:920")),
                "Native liquid drops on the selected cards, exactly once "+moves);
        moves.subList(1,5).clear();
        ui.dragLiquid("source.inventory","select.0","540/water",()->c.updateItemData(925,95f,0f,1.7f,(short)-1));
        c.updateItemData(925,95f,0f,1.8f,(short)-1);
        panel.targets.refresh(book.getHud(),true);ui.draw();
        ui.dragLiquid("select.-2","select.1","540/water",()->book.getHud().resetDrag());
        check(moves.size()==1,"No dispatch after quantity changed or HUD cancelled the drag");
        add(c,927,-1,803,"water barrel","",true,0);
        add(c,928,927,540,"water","",false,0);
        panel.targets.refresh(book.getHud(),true);ui.draw();
        ui.clickHit("select.1.button");ui.clickHit("item.928");
        ui.dragLiquid("select.-2","select.1","540/water",null);
        check(moves.remove(1).equals("926:927"),"Explicit drag follows the newly chosen barrel");
        ui.click("RETURN");
        check(moves.remove(1).equals("926:924") && dropped.isEmpty(),"Return to original water barrel, not pot or ground");
        ui.clickHit("select.1.button");ui.clickHit("item.925");
        c.removeItem(927);panel.targets.refresh(book.getHud(),true);ui.draw();
        ui.click("TO CAULDRON");
        check(moves.size()==2 && moves.get(1).equals("926:920"),"Only pour jug contents to pot");
        from=ui.seen.get("0.20"); to=ui.seen.get("icon.804");
        ui.body.leftPressed(from[0],from[1],1); ui.body.mouseDragged(to[0],to[1]); ui.body.leftReleased(to[0],to[1]);
        check(moves.size()==3 && moves.get(2).equals("926:920"),"Drag jug inventory row to pot");
        ui.draw();
        check(new CookJug(panel.recipes,panel.targets,1,0).canDiscard,"Water is the only item inside the selected jug");
        ui.click("ON GROUND");
        check(dropped.equals(Collections.singletonList(926L)) && moves.size()==3,"Discard only the liquid ID "+dropped);
        check(CookJug.sources(panel.targets,panel.recipes.currentLines.get(1),920).size()==1,"No circular sources");
        c.removeItem(925);
        panel.targets.refresh(book.getHud(),true);
        ui.draw(); ui.click("RETURN");
        check(moves.remove(3).equals("926:924"),"Return works when the original liquid was used up");
        c.removeItem(924);
        panel.targets.refresh(book.getHud(),true);
        ui.draw(); ui.click("RETURN");
        check(moves.size()==3,"Missing original vessel cannot redirect the return");
        ui.draw();
        from=ui.seen.get("icon.314"); to=ui.seen.get("icon.804");
        ui.body.leftPressed(from[0],from[1],1);
        c.removeItem(926);
        ui.body.mouseDragged(to[0],to[1]); ui.body.leftReleased(to[0],to[1]);
        check(moves.size()==3,"Do not move a stale liquid ID");
        ui.draw(); ui.click("Stock");
        check(!ui.seen.containsKey("TO CAULDRON") && ui.seen.containsKey("Ingredients"),"Click recipe title to leave measurement");
        Recipe special=recipe(981,"Special","Cooking",568);
        special.getContainers().add(new RecipeIngredient("Measuring jug",(byte)0,(short)314,(short)-1,false,false,""));
        List<CookRecipes.Line> fields=panel.recipes.describe(special);
        check(fields.size()==1 && fields.get(0).zone==CookRecipes.Zone.TOOL &&
                CookRecipes.requirementTypes(fields,CookRecipes.Zone.CONTAINER).isEmpty(),"Jug belongs only in Tools");
        System.out.println("PASS: six liquid directions, native HUD cursor and drop, actual row, changed source, cancellation, RETURN and stale IDs.");
    }

    private static void testBookEquipment(RecipeListWindow book,Trace ui) {
        Recipe stew=recipe(946,"Stew","Cooking",568);
        for (String value:Arrays.asList("Oven","Campfire","Forge","oven"))
            stew.getCookers().add(new RecipeIngredient(value,(byte)0,(short)289,(short)-1,false,false,""));
        for (String value:Arrays.asList("sauce pan","Cauldron"))
            stew.getContainers().add(new RecipeIngredient(value,(byte)0,(short)350,(short)-1,false,false,""));
        stew.setTarget(ingredient("Gravy","Gravy",942,true,568));
        register(book,stew,true);
        CookPanel panel=ui.body.panel;
        panel.recipes.refresh(book);
        panel.recipes.pin(stew);
        ui.draw();
        String heaters="HEATERS: Any Forge, Oven or Fireplace",containers="CONTAINERS: Any Sauce Pan or Cauldron";
        check(ui.seen.containsKey(heaters)&&ui.seen.containsKey(containers),"Single-line equipment requirements");
        ui.click(heaters);ui.click(containers);
        check(panel.recipes.mainSelection()==-1&&panel.recipes.current()==stew,"Requirements remain static and informational");
        check(ui.seen.containsKey(heaters)&&ui.seen.containsKey(containers),"Equipment does not collapse");
        ui.click("Ingredients");
        check(!ui.seen.containsKey("Target")&&ui.seen.containsKey(containers),"Ingredient folding preserves the static requirements");
        ui.click("Ingredients");
        check(ui.seen.containsKey("Gravy")&&!ui.seen.containsKey("Target"),"Reopen required ingredients without legacy roles");
        ui.click("Gravy");
        check(panel.recipes.current().getRecipeId()==942 && panel.recipes.mainSelection()==6,
                "Grouped requirements do not shift subrecipe actions");
        System.out.println("PASS: recipe-only heater and container text, fold state and nested recipe links.");
    }

    private static void testAny(RecipeListWindow book,Trace ui) {
        Recipe flour=recipe(945,"Flour","Milling",201);
        RecipeIngredientGroup grains=ingredient("Any Cereal","Wheat",-1,false,29);
        grains.addIngredient("Oat",(byte)0,(short)31,(short)-1,false,false,"");
        flour.setTarget(grains);
        register(book,flour,true);
        CookPanel panel=ui.body.panel;
        panel.recipes.refresh(book);
        panel.recipes.pin(flour);
        InventoryMetaWindowControl c=(InventoryMetaWindowControl)book.getHud().getWorld()
                .getInventoryManager().getPlayerInventory();
        add(c,901,-1,29,"wheat","",false,0);
        add(c,902,50,31,"oat","",false,0);
        add(c,903,50,30,"rye","",false,0);
        add(c,904,50,28,"barley","",false,0);
        add(c,905,51,29,"wheat flour","wheat",false,0);
        c.updateItemData(901,99f,0f,1f,(short)-1);
        c.updateItemData(902,71f,0f,1f,(short)-1);
        c.updateItemData(903,88f,0f,1f,(short)-1);
        c.updateItemData(904,65f,0f,1f,(short)-1);
        panel.targets.refresh(book.getHud(),true); ui.draw();
        check(panel.recipes.currentLines.size()==1 && ui.seen.containsKey("Any Cereal"),"One group slot");
        int[] pt=ui.seen.get("Any Cereal");
        com.wurmonline.client.renderer.PickData data=new com.wurmonline.client.renderer.PickData(book.getHud());
        panel.pick(data,pt[0],pt[1]);
        check(data.getText().contains("Wheat, Barley, Rye, Oat"),"Complete group tooltip");
        ui.click("From Inventory. Ql 99.00 Dam 0.00");
        check(!ui.seen.containsKey("Backpack") && !ui.seen.containsKey("onion"),"Hide non-members");
        ui.click("Ql 65.00 Dam 0.00");
        check(ui.seen.containsKey("barley") && ui.seen.containsKey("icon.28"),"Manual barley name and icon");
        check(!ui.seen.containsKey("(AUTO-PICK)"),"No auto-pick label for a specific item");
        ui.click("From Herbs. Ql 65.00 Dam 0.00");
        ui.click("Herbs");
        check(ui.seen.containsKey("rye") && ui.seen.containsKey("icon.30"),"Best grain in this bag");
        int[] marker=ui.seen.get("(AUTO-PICK)"),rye=ui.seen.get("rye");
        check(marker!=null && marker[0]<rye[0] && marker[1]==rye[1],"Auto-pick before the name");
        c.removeItem(903);
        panel.targets.refresh(book.getHud(),true); ui.draw();
        check(ui.seen.containsKey("oat") && ui.seen.containsKey("icon.31"),"Next species after use");
        check(ui.seen.containsKey("(AUTO-PICK)"),"Keep label when switching grain");
        c.removeItem(902); c.removeItem(904);
        panel.targets.refresh(book.getHud(),true); ui.draw();
        check(ui.seen.containsKey("Select a source"),"Do not switch to main");
        check(!ui.seen.containsKey("(AUTO-PICK)"),"Remove label when the source runs out");
        check(CookIngredientFilter.forName("Any Raw Veg").matches("carrot")
                && !CookIngredientFilter.forName("Any Raw Veg").matches("chopped carrot")
                && CookIngredientFilter.forName("Chopped Any Veg").matches("chopped carrot")
                && !CookIngredientFilter.forName("Chopped Any Veg").matches("chopped carrot (spoiled)")
                && !CookIngredientFilter.forName("Chopped Any Veg").matches("chopped carrot (hot) extra")
                && CookIngredientFilter.forName("Raw+Chopped Any Veg (x3+)").matches("chopped carrot")
                && CookIngredientFilter.forName("Any Spice").matches("Ginger")
                && CookIngredientFilter.forName("Any Oil").matches("Olive oil")
                && CookIngredientFilter.forName("Any Meat")==null && CookIngredientFilter.forName("Any raw meat")==null,
                "Any filters, preparation and meat exception");
        System.out.println("PASS: Any groups, hover, concrete icon, manual selection, mixed bag and depletion.");
    }

    private static void testIngredients(RecipeListWindow book,Trace ui) {
        Recipe stock=recipe(944,"Carrot stew","Cooking",568);
        stock.setTarget(ingredient("Carrot","Carrot",-1,false,355));
        register(book,stock,true);
        CookPanel panel=ui.body.panel;
        panel.recipes.refresh(book);
        panel.recipes.pin(stock);
        InventoryMetaWindowControl c=(InventoryMetaWindowControl)book.getHud().getWorld()
                .getInventoryManager().getPlayerInventory();
        add(c,70,-1,355,"carrot","",false,0);
        add(c,71,50,355,"carrot","",false,0);
        add(c,72,50,355,"carrot","",false,0);
        add(c,73,51,356,"onion","",false,0);
        c.updateItemData(70,90f,0f,1f,(short)-1);
        c.updateItemData(71,64.75f,0f,.125f,(short)-1);
        c.updateItemData(72,82.10f,0f,1f,(short)-1);
        panel.targets.refresh(book.getHud(),true);
        ui.draw();
        check(ui.seen.containsKey("pin") && !ui.seen.containsKey("unpin"),"Current Container has an unlocked Remember checkbox");
        ui.click("From Inventory. Ql 90.00 Dam 0.00");
        ui.clickHit("foldProduct."+ui.product(71));
        check(ui.seen.containsKey("carrot · 125 g") && ui.seen.containsKey("carrot · 1000 g"),"Show individual carrot weights");
        check(ui.seen.containsKey("Herbs") && !ui.seen.containsKey("Backpack") &&
                !ui.seen.containsKey("onion") && !ui.seen.containsKey("Ql 75.00 Dam 0.00"),
                "Only owners with eligible items: "+ui.seen.keySet());
        ui.click("collapse");
        check(!ui.seen.containsKey("Ql 90.00 Dam 0.00") && !ui.seen.containsKey("Herbs"),
                "Folding Inventory hides the whole matching branch without choosing");
        ui.click("expand");
        check(ui.hit("source.50")!=null,"Expanding the parent restores the nested source");
        ui.click("Herbs");
        check(ui.seen.containsKey("From Herbs. Ql 82.10 Dam 0.00"),"Pick best within chosen inventory");
        c.updateItemData(71,92f,0f,1f,(short)-1);
        panel.targets.refresh(book.getHud(),true); ui.draw();
        check(ui.seen.containsKey("From Herbs. Ql 82.10 Dam 0.00"),"Retain selected item until used");
        c.removeItem(72);
        panel.targets.refresh(book.getHud(),true); ui.draw();
        check(ui.seen.containsKey("From Herbs. Ql 92.00 Dam 0.00"),"Reselect after use");
        c.removeItem(71);
        panel.targets.refresh(book.getHud(),true); ui.draw();
        ui.click("Select a source");
        check(!ui.seen.containsKey("Herbs"),"Empty source disappears");
        ui.click("Ql 90.00 Dam 0.00");
        add(c,74,-1,355,"carrot","",false,0);
        c.removeItem(70);
        panel.targets.refresh(book.getHud(),true); ui.draw();
        check(ui.seen.containsKey("Select a source"),"Manual selection must not follow other items");
        CookTargets.Node oven=new CookTargets.Node(81,289,"Oven","oven");
        oven.distance=2.1f; oven.lit=false; oven.quality=65.05f; oven.damage=4.2f;
        check(new CookChoices.Option(oven).details(new CookText(),"en").equals(
                "Distance 2.1m, Not Lit, Ql 65.05, Dam 4.20"),"Heater state on one line");
        check(CookChoices.sourceName(new CookTargets.Node(82,468,"Harvest","food storage bin"))
                .equals("\"Harvest\" FSB"),"Named FSB");
        System.out.println("PASS: filtered ingredient owners, folding, best source quality, consumption, clear and manual selection.");
    }

    private static void testToolStats(RecipeListWindow book, Trace ui) {
        Recipe flour=recipe(505,"Cornflour","Milling",642);
        RecipeIngredientGroup stone=ingredient("Grindstone","Grindstone",-1,false,800);
        flour.setActive(stone);
        register(book,flour,true);
        CookPanel panel=ui.body.panel;
        panel.recipes.refresh(book);
        panel.recipes.pin(flour);
        InventoryMetaWindowControl c=(InventoryMetaWindowControl)book.getHud().getWorld()
                .getInventoryManager().getPlayerInventory();
        add(c,60,-1,800,"grindstone","",false,0);
        add(c,61,50,800,"grindstone","Mill",false,0);
        add(c,62,-1,800,"other","Grindstone",false,0);
        add(c,63,-1,767,"grindstone","",false,0);
        c.updateItemData(60,60f,3.75f,1f,(short)-1);
        c.updateItemData(61,65.98f,0f,1f,(short)-1);
        panel.targets.refresh(book.getHud(),true);
        ui.draw();
        check(panel.recipes.currentLines.size()==1&&panel.recipes.currentLines.get(0).zone==CookRecipes.Zone.TOOL,
                "A grindstone without the native tool flag must still be a tool, never a consumed ingredient");
        int[] stats=ui.seen.get("From Herbs. Ql 65.98 Dam 0.00");
        int[] name=ui.seen.get("Grindstone");
        check(stats!=null && name!=null && stats[1]>name[1] && name[0]<ui.seen.get("pin")[0] &&
                ui.seen.get("pin")[0]<ui.seen.get("Press to select")[0],
                "Tool source and stats under name, pin before button: "+ui.seen.keySet());
        check(!ui.seen.containsKey("hammer"),"No repair when undamaged");
        List<WurmDropdownPopup> menus=CookRecipes.read(CookRecipes.field(HeadsUpDisplay.class,"dropdownPopups"),book.getHud());
        ui.click("Grindstone");
        check(menus.size()==1,"Clicking the name opens the standard dropdown");
        ChamomiloUiV1DropDown menu=(ChamomiloUiV1DropDown)menus.get(0).dropDown;
        WurmDropdownPopup popup=menus.get(0);
        CookItemList tools=(CookItemList)popup.getComponentAt(popup.x+12,popup.y+12);
        check(tools.filter==null && tools.height==2*menu.height,"Tool picker has just the two matching grindstones, no filter");
        check(menu.selectedText().equals("grindstone (Mill) · Herbs · Ql 65.98 Dam 0.00"),menu.selectedText());
        menu.selectIndex(1);
        ui.draw();
        check(ui.seen.containsKey("From Inventory. Ql 60.00 Dam 3.75"),"Choose another tool by ID");
        ui.click("pin");
        ui.click("Grindstone");
        ui.click("Press to select");
        check(ui.seen.containsKey("unpin"),"Pin is active");
        check(menus.size()==1,"Remember must not open a picker");
        panel.targets.choices.forgetRecipe();
        ui.draw();
        int[] hammer=ui.seen.get("hammer");
        ui.body.leftPressed(hammer[0],hammer[1],1);
        ui.body.mouseDragged(hammer[0]+10,hammer[1]);
        ui.body.leftReleased(hammer[0],hammer[1]);
        check(repairs.isEmpty(),"Dragging must cancel repair");
        ui.click("hammer");
        check(repairs.equals(Collections.singletonList(60L)) && menus.size()==1,"Repair exactly selected ID once");
        c.updateItemData(60,60f,0f,1f,(short)-1);
        panel.targets.refresh(book.getHud(),true);
        ui.draw();
        check(!ui.seen.containsKey("hammer"),"Repair disappears after server update");
        ui.click("unpin");
        panel.targets.choices.forgetRecipe();
        c.updateItemData(60,60f,3.75f,1f,(short)-1);
        c.updateItemData(61,65.98f,0.07f,1f,(short)-1);
        panel.targets.refresh(book.getHud(),true);
        ui.draw();
        check(ui.seen.containsKey("From Herbs. Ql 65.98 Dam 0.07"),"New damage from the same instance");
        c.removeItem(61);
        panel.targets.refresh(book.getHud(),true);
        ui.draw();
        check(ui.seen.containsKey("From Inventory. Ql 60.00 Dam 3.75"),"Switch to remaining instance");
        c.removeItem(60);
        panel.targets.refresh(book.getHud(),true);
        ui.draw();
        check(ui.seen.containsKey("Grindstone") && ui.seen.containsKey("Unavailable")
                && !ui.seen.containsKey("No required item in your inventory")
                && !ui.seen.containsKey("From Inventory. Ql 60.00 Dam 3.75") && !ui.seen.containsKey("hammer"),
                "No stale data or partial matches");
        int[] unavailable=ui.seen.get("Unavailable");
        com.wurmonline.client.renderer.PickData hover=new com.wurmonline.client.renderer.PickData(book.getHud());
        panel.pick(hover,unavailable[0],unavailable[1]);
        check(hover.getText().contains("No required item in your inventory"),"Missing item hover");
        ui.click("Unavailable");
        check(menus.size()==1,"Empty picker cannot be selected");
        add(c,64,-1,241,"backpack","Backpack",true,0);
        add(c,65,64,800,"grindstone","",false,1);
        c.updateItemData(65,65.05f,0f,1f,(short)-1);
        panel.targets.refresh(book.getHud(),true);
        panel.targets.items.get(65L).setMaterialId(com.wurmonline.shared.constants.ItemMaterials.MATERIAL_MARBLE);
        ui.draw();
        ui.click("From Backpack. Ql 65.05 Dam 0.00");
        menu=(ChamomiloUiV1DropDown)menus.get(menus.size()-1).dropDown;
        check(menu.selectedText().equals("rare grindstone, marble · Backpack · Ql 65.05 Dam 0.00"),menu.selectedText());
        System.out.println("PASS: filtered tools, native picker, rarity, material, repair, pinning and empty state.");
    }

    private static void testDrag(RecipeListWindow book, Trace ui) {
        InventoryMetaWindowView inv=book.getHud().getWorld().getInventoryManager().getPlayerInventory();
        InventoryMetaWindowControl c=(InventoryMetaWindowControl)inv;
        add(c,50,-1,241,"backpack","Herbs",true,0);
        add(c,51,50,510,"pottery jar","Honey",true,0);
        add(c,52,50,1456,"archaeology journal","Notes",true,0);
        add(c,53,50,242,"satchel","archaeology",true,0);
        inv.getItem(53).setMaterialId(com.wurmonline.shared.constants.ItemMaterials.MATERIAL_COTTON);
        add(c,54,50,242,"satchel","empty",true,0);
        add(c,55,50,244,"tackle box","",true,0);
        add(c,56,50,244,"chest","tackle box",true,0);
        add(c,57,50,1454,"almanac","",true,0);
        add(c,58,50,294,"clay measuring jug","",true,0);
        add(c,59,50,314,"measuring jug","",true,0);
        int[] point=ui.seen.get("Inventory");
        try {
            Class<?> type=Class.forName(InventoryListComponent.class.getName()+"$SingleTreeListItem");
            java.lang.reflect.Constructor<?> ctor=type.getDeclaredConstructor(InventoryListComponent.class,InventoryMetaItem.class);
            ctor.setAccessible(true);
            DraggableComponent drag=(DraggableComponent)ctor.newInstance(null,inv.getItem(50));
            ui.body.itemDropped(point[0],point[1],drag);
        } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
        check(ui.body.panel.output.destination==50,"Native inventory drag");
        ui.draw();
        ui.click("backpack (Herbs)");
        ui.click("expand");
        check(ui.hit("dest52")==null && ui.hit("dest55")==null && ui.hit("dest57")==null && ui.hit("dest58")==null
                && ui.hit("dest56")!=null && ui.hit("dest59")!=null,"Hide unsuitable storage, preserve chest and fired jug");
        check(ui.seen.containsKey("satchel, cotton (archaeology)   QL 75.00") &&
                ui.seen.containsKey("satchel (empty)   QL 75.00"),"Use full native names for renamed bags: "+ui.seen.keySet());
        System.out.println("PASS: Full item names and material, specialized containers excluded by template, not nickname.");
        ui.click("pottery jar (Honey)   QL 75.00");
        check(ui.body.panel.output.destination==51,"Choose nested container by id");
        for (long id=52;id<=59;id++) c.removeItem(id);
        ui.body.panel.targets.refresh(book.getHud(),true);
        System.out.println("PASS: native inventory row drop, named backpack and nested Output selection.");
    }

    private static void add(InventoryMetaWindowControl c,long id,long parent,int icon,String base,
                            String custom,boolean container,int rarity) {
        short bits=ItemTypeUtilites.calcProfile(false,false,container,false,false,false,false,false);
        c.addItem(id,parent,(short)icon,base,"",custom,(byte)0,75,0,1,0,(short)-1,1,1,1,bits,(byte)0,(byte)rarity,(byte)0);
    }
    private static void testOutput(CookRecipes recipes) {
        CookTargets.Node fsb=new CookTargets.Node(20,468,"Cold room","food storage bin");
        CookTargets.Node bsb=new CookTargets.Node(21,469,"Materials","bulk storage bin");
        CookTargets.Node crate=new CookTargets.Node(22,311,"Cargo","large crate");
        CookTargets.Node bag=new CookTargets.Node(23,241,"My bag","backpack");
        check(CookTargets.reachable(6,-6,0,0) && !CookTargets.reachable(6.01f,0,0,0)
                && !CookTargets.reachable(0,0,-1,0),"Reach");
        check(CookRules.worldIcon(-1,"model.container.storagebin.food.oak.")==468 &&
                CookRules.worldIcon(-1,"model.container.storagebin.oak.")==469 &&
                CookRules.worldIcon(-1,"model.container.storagebin.trash.")!=469 &&
                CookRules.worldIcon(289,"model.fireplace.oven.")==289 &&
                CookRules.worldIcon(289,"model.tree.")==Integer.MIN_VALUE,"Container discovery");
        check(CookRules.rejection(642,"flour",0,0,fsb).isEmpty(),"Normal flour");
        check(!CookRules.rejection(642,"icing",0,0,fsb).isEmpty(),"Same icon, dish");
        check(!CookRules.rejection(503,"diced meat",0,0,bsb).isEmpty(),"Diced meat in BSB");
        check(!CookRules.rejection(503,"meat",0,0x90,fsb).isEmpty(),"Processed food");
        for (CookTargets.Node node : Arrays.asList(fsb,bsb,crate)) {
            check(!CookRules.rejection(668,"cottage pie",0,0,node).isEmpty(),"Dish");
            for (int rarity=1;rarity<=3;rarity++) {
                check(CookRules.rejection(642,"flour",rarity,0,node).equals("Rarity"),"Rare bulk");
                check(CookRules.rejection(642,"flour",rarity,0,bag).isEmpty(),"Rare allowed in bag");
            }
        }
        InventoryMetaWindowManager manager=new InventoryMetaWindowManager();
        InventoryMetaWindowView inv=manager.getPlayerInventory();
        InventoryMetaWindowControl c=(InventoryMetaWindowControl)inv;
        add(c,23,-1,241,"backpack","Satchel A",true,0);
        add(c,24,23,244,"chest","Baker",true,0);
        add(c,25,24,510,"pottery jar","",true,0);
        add(c,26,24,642,"flour","",false,1);
        add(c,27,-1,503,"Meat","",false,0);
        add(c,28,-1,503,"Diced meat","",false,0);
        CookTargets t=new CookTargets();
        t.contents(inv.getRootItem(),t.main);
        check(t.visible().size()==2 && t.visible().get(1).node.name.equals("backpack (Satchel A)"),"Named backpack");
        t.expanded.add(23L);
        t.expanded.add(24L);
        check(t.visible().size()==4 && t.visible().get(3).depth==2 && t.visible().get(2).node.name.equals("chest (Baker)"),"Recursive branch");
        t.nodes.put(20L,fsb);
        List<String> moves=new ArrayList<>();
        CookOutput router=new CookOutput((dest,id)->moves.add(id+":"+dest));
        router.select(fsb);
        router.route(t,26,0);
        check(moves.equals(Arrays.asList("26:-1")),"Actual rare item goes directly to main");
        t.parents.put(26L,-1L);router.check(t,100);
        check(!router.busy(),"Confirmed main");
        router.select(bag);
        router.send(41,24,t.main.id,"",1);
        t.parents.put(41L,24L);router.check(t,5002);router.check(t,10003);
        check(moves.equals(Arrays.asList("26:-1","41:23")) && !router.busy() && router.full(23),"No fallback or retry");
        t.parents.put(41L,23L);router.observePair(t,10004);
        check(!router.full(23),"Late receipt clears the destination block");
        router.arm(true,t);
        router.observe(t,recipes,100);
        check(moves.size()==2,"Does not sweep existing items");
        c.updateItemName(27,"Meat (hot)");
        c.updateItemName(28,"Diced meat (warm)");
        router.observe(t,recipes,150);
        check(moves.size()==2 && router.armed,"Heating is neither consumption nor creation of a result");
        add(c,29,-1,503,"Diced meat (glowing)","",false,0);
        t.items.put(29L,inv.getItem(29));
        t.parents.put(29L,-1L);
        router.observe(t,recipes,200);
        check(moves.size()==2,"A new matching item alone is insufficient");
        c.updateItemName(29,"Diced meat (hot)");
        t.items.remove(27L);
        router.observe(t,recipes,400);
        check(moves.size()==3 && moves.get(2).equals("29:23") && !router.armed,"Only new result");
        Recipe master=recipe(2300,"Master pie","Baking",668),child=recipes.current();
        master.setTarget(ingredient(child.getName(),child.getName(),child.getRecipeId(),true,child.getIcon()));
        CookRecipes nested=new CookRecipes();nested.known.put(master.getRecipeId(),master);nested.known.put(child.getRecipeId(),child);
        nested.pin(master);nested.chooseStep(0);
        add(c,30,-1,503,"Meat","",false,0);t.items.put(30L,inv.getItem(30));t.parents.put(30L,-1L);
        router.arm(true,t);
        add(c,31,-1,503,"Diced meat","",false,0);t.items.put(31L,inv.getItem(31));t.parents.put(31L,-1L);t.items.remove(30L);
        router.observe(t,nested,500);
        check(moves.size()==4&&moves.get(3).equals("31:23"),"Current Container receives the nested step result, independently of the master recipe");
        System.out.println("PASS: live inventory model, recursive containers, reach, rarity, batch detection and blocked output.");
    }
}
