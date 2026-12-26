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
        @Override void fill(int x,int y,int w,int h,int rgb) { }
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
        void clickHit(String key) {
            Object h=hit(key);check(h!=null,"Missing hit "+key);
            int x=CookRecipes.read(CookRecipes.field(h.getClass(),"x"),h),y=CookRecipes.read(CookRecipes.field(h.getClass(),"y"),h);
            int w=CookRecipes.read(CookRecipes.field(h.getClass(),"w"),h),height=CookRecipes.read(CookRecipes.field(h.getClass(),"h"),h);
            body.leftPressed(x+w/2,y+height/2,1);body.leftReleased(x+w/2,y+height/2);draw();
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
        List<Recipe> serverRecipes=new ArrayList<>(recipes.sorted);serverRecipes.removeIf(CookPreparations::local);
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
        ui.clickHit("book1");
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
        testMeatFillet(book,ui);
        testFishFillet(book,ui);
        testCookAction(book,ui);
        testNearbyBin(book,ui,diced);
        testButter(book,ui);
        testVegetables(book,ui);
        testBulkForm(book.getHud(),body.panel);
        previewApprovedStates(book,body);
        testCookbooks(book,ui);
        testSausageSteps(book,ui);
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
        t.refresh(hud,true);station.sync();station.focus(3);station.distribute=true;
        check(station.vessel()==41010 && station.availableCount()==3 && station.receiving()==41010 &&
                stoneKey.equals(CookInventory.groupKey(t.items.get(41010L))) &&
                t.items.get(41010L).getBaseName().equalsIgnoreCase("glowing baking stone"),
                "Only the two allowed names and matching type qualify, preserving the selected ID and stack");
        add(hot,41016,41010,525,"dough","",false,0);
        t.refresh(hud,true);station.sync();
        check(station.receiving()==41011 && station.availableCount()==2 &&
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
        check(recipes.danky && recipes.sorted.size()==697 && ui.seen.containsKey("Danky's cook book"),"Reference book");
        ui.checkCatalogHeading("Recipes");
        check(recipes.sorted.stream().allMatch(r->CookPreparations.actionId(r)<0),"No reference action IDs");
        check(recipes.sorted.stream().filter(r->recipes.describe(r).isEmpty()).count()==10,"Unfilled cards stay incomplete");
        Recipe referenceFish=recipes.lookup((short)-524);
        check(CookPreparations.fish(recipes.describe(referenceFish).get(1).link),"Danky's raw fish fillet links to Fillet");
        CookIconProbe.checkPreview(ui);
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
                fresh.station.pinned(pot) && fresh.station.pinned(heater),"Reload the exact stone and oven on a fresh panel");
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
        System.out.println("PASS: Reload pinned cookware and oven, isolate profiles, unpin unavailable equipment.");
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
        System.out.println("PASS: Two independent cookbooks, 697 Danky cards, search, pizza, game discovery and reopen.");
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
        ui.clickHit("select.1.button");ui.clickHit("item.26003");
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
        ui.clickHit("select.0.button");ui.clickHit("item.24501");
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
        ui.draw();ui.clickHit("cook.prepare");
        check(sent.equals(Collections.singletonList("8605/-1/[24510]")) && menuTarget==0,"Bare hand action targets the bowl directly");
        add(inv,24512,24510,643,"salt","",false,0);
        ui.clickHit("cook.prepare");
        check(sent.size()==1 && !ui.enabled("cook.prepare"),"A vessel still rejects excess ingredients");
        inv.removeItem(24512);inv.removeItem(24511);observePair(p,hud);
        check(p.output.queued()==1,"Do not release the bowl until its result arrives");
        add(inv,24513,24510,568,"pastry","",false,0);observePair(p,hud);
        check(!p.output.busy(),"Direct vessel result releases one slot");
        inv.removeItem(24513);inv.removeItem(24510);
        p.recipeSender=previous;
        check(CookPreparations.actionId(recipe(2000,"invalid","Cooking",1))<0,"Do not send non-recipe IDs");
        System.out.println("PASS: Bacon readiness, scoped and selected IDs, footer and direct Cook, stale inputs, hand recipes and strict bowls.");
    }

    private static void testButter(RecipeListWindow book,Trace ui) {
        CookPanel p=ui.body.panel;
        HeadsUpDisplay hud=book.getHud();
        InventoryMetaWindowControl inv=(InventoryMetaWindowControl)hud.getWorld().getInventoryManager().getPlayerInventory();
        Recipe pastry=book.getRecipe((short)605);
        RecipeIngredientGroup butter=new RecipeIngredientGroup("Any butter",(short)609);
        for (String name:new String[]{"bison butter","butter (cow)","sheep butter"}) {
            int id=name.startsWith("bison")?580:name.startsWith("sheep")?579:578;
            Recipe link=recipe(id,name,"dairy food making",609);
            register(book,link,true);
            butter.addIngredient("Any butter",(byte)0,(short)609,(short)id,true,false,"");
        }
        RecipeGroup required=pastry.addGroup((byte)2,RecipeGroup.INGREDIENT_GROUP_MANDATORY);
        required.add(ingredient("Flour","Flour",-1,false,642));
        required.add(ingredient("Water","Water",-1,false,60));
        required.add(butter);
        p.recipes.refresh(book);p.recipes.pin(pastry);
        add(inv,24800,-1,347,"pottery bowl","",true,0);
        add(inv,24801,24800,643,"salt","",false,0);
        add(inv,24802,24800,642,"flour","",false,0);
        add(inv,24803,24800,60,"water","",false,0);
        inv.updateItemData(24803,61f,0f,3.4f,(short)-1);
        p.targets.refresh(hud,true);p.station.sync();
        check(p.station.equip(CookRecipes.Zone.CONTAINER,24800),"Pastry bowl");
        p.move(-1,-1);ui.draw();
        String header="1 piece of any butter";
        check(ui.bookLeft.get("bison butter")-ui.bookLeft.get("Flour")==18 &&
                ui.bookLeft.get("sheep butter").equals(ui.bookLeft.get("bison butter")),"Indent options by one icon");
        check(ui.colors.get(header)==CookPaint.GOLD && ui.seen.containsKey("4") && !ui.enabled("cook.prepare"),
                "Pastry requires one butter in addition to flour, salt and water: "+ui.seen.keySet());
        add(inv,24804,24800,609,"butter","",false,0);p.targets.refresh(hud,true);ui.draw();
        check(ui.bookColors.get(header)==CookPaint.GREEN && ui.bookColors.get("butter (cow)")==CookPaint.GREEN &&
                ui.bookColors.get("sheep butter")==CookPaint.CREAM && ui.bookColors.get("bison butter")==CookPaint.CREAM &&
                ui.enabled("cook.prepare"),"Only the present butter and heading turn green: "+ui.colors);
        String out=System.getProperty("cook.preview.dir");
        if(out!=null)new CookSnapshotPaint(ui.body).save(out+"/cook-runtime-pastry-one.png");
        add(inv,24805,24800,609,"bison butter","",false,0);p.targets.refresh(hud,true);ui.draw();
        if(out!=null)new CookSnapshotPaint(ui.body).save(out+"/cook-runtime-pastry-extra.png");
        check(ui.bookColors.get(header)==CookPaint.ERROR && ui.bookColors.get("butter (cow)")==CookPaint.ERROR &&
                ui.bookColors.get("bison butter")==CookPaint.ERROR && ui.bookColors.get("sheep butter")==CookPaint.CREAM &&
                !ui.enabled("cook.prepare"),"Mark both present varieties red: "+ui.bookColors);
        inv.removeItem(24804);add(inv,24806,24800,609,"bison butter","",false,0);
        p.targets.refresh(hud,true);ui.draw();
        check(ui.bookColors.get(header)==CookPaint.ERROR && ui.bookColors.get("bison butter")==CookPaint.ERROR &&
                ui.bookColors.get("butter (cow)")==CookPaint.CREAM && !ui.enabled("cook.prepare"),"Two of the same kind are also excess");
        inv.removeItem(24806);p.targets.refresh(hud,true);ui.draw();
        check(ui.colors.get(header)==CookPaint.GREEN && ui.enabled("cook.prepare"),"The group recovers after removing one");
        int index=0;
        while (!p.station.line(index).name.equals("bison butter")) index++;
        check(p.station.line(index).link.getRecipeId()==580,"Butter preparation link retained");
        for(long id:new long[]{24805,24803,24802,24801,24800})inv.removeItem(id);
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
                ui.bookLeft.get("Any veg / fried veg").equals(ui.bookLeft.get("Raw any veg")),
                "The repeatable group in Meal uses a one-icon indent: "+ui.bookLeft);
        ui.click("Any veg / fried veg");
        check(p.recipes.current()==fried && p.station.equip(CookRecipes.Zone.CONTAINER,24810),"Linked fried vegetables");
        String header="1 piece of any veg";
        p.move(-1,-1);ui.draw();
        check(ui.bookColors.get(header)==CookPaint.GOLD && ui.seen.containsKey("1") &&
                new CookContents(p.recipes,p.targets,24810).problems.size()==1,"Exactly one missing vegetable");
        add(inv,24811,24810,357,"chopped carrot","",false,0);
        p.targets.refresh(hud,true);ui.draw();
        check(ui.bookColors.get(header)==CookPaint.GREEN && ui.bookColors.get("chopped veg")==CookPaint.GREEN &&
                ui.bookColors.get("mashed veg")==CookPaint.CREAM && new CookContents(p.recipes,p.targets,24810).problems.isEmpty(),
                "Chopped carrot satisfies only the chopped choice: "+ui.bookColors);
        String out=System.getProperty("cook.preview.dir");
        if(out!=null)new CookSnapshotPaint(ui.body).save(out+"/cook-runtime-fried-veg.png");
        add(inv,24812,24810,358,"mashed potato","",false,0);p.targets.refresh(hud,true);ui.draw();
        check(ui.bookColors.get(header)==CookPaint.ERROR && ui.bookColors.get("chopped veg")==CookPaint.ERROR &&
                ui.bookColors.get("mashed veg")==CookPaint.ERROR,"Two different vegetables are excess");
        inv.removeItem(24811);add(inv,24813,24810,357,"mashed carrot","",false,0);
        p.targets.refresh(hud,true);ui.draw();
        check(ui.bookColors.get(header)==CookPaint.ERROR && ui.bookColors.get("chopped veg")==CookPaint.CREAM &&
                ui.bookColors.get("mashed veg")==CookPaint.ERROR,"Two mashed vegetables are excess");
        inv.removeItem(24813);p.targets.refresh(hud,true);ui.draw();
        check(ui.bookColors.get(header)==CookPaint.GREEN && ui.bookColors.get("mashed veg")==CookPaint.GREEN,
                "One mashed potato is valid");
        ui.click("chopped veg");check(p.recipes.current()==chopped,"Chopped preparation link retained");
        p.recipes.back();p.recipes.back();
        add(inv,24814,24810,357,"chopped carrot","",false,0);p.targets.refresh(hud,true);
        CookContents parent=new CookContents(p.recipes,p.targets,24810);
        check(parent.groupMet.size()==1 && parent.groupExcess.isEmpty(),"The parent meal still accepts several vegetables");
        for(long id:new long[]{24812,24814,24810})inv.removeItem(id);
        System.out.println("PASS: Meal > Fried veg, one-of-two preparation states, duplicates, recovery and one-icon indentation.");
        testChopQueue(ui,hud,inv,chopped);
    }

    private static void testChopQueue(Trace ui,HeadsUpDisplay hud,InventoryMetaWindowControl inv,Recipe chopped) {
        CookPanel p=ui.body.panel;
        add(inv,42000,-1,20,"inventory","",true,0);
        add(inv,42001,42000,241,"backpack","",true,0);
        add(inv,42002,42001,940,"knife","",false,0);
        add(inv,42003,42000,241,"backpack","pumpkins",true,0);
        for(int i=0;i<3;i++)add(inv,42004+i,42003,501,"pumpkin","",false,0);
        add(inv,42007,42000,501,"chopped pumpkin","",false,0);
        List<String> moves=new ArrayList<>(),sent=new ArrayList<>();
        CookPanel.RecipeSender sender=p.recipeSender;
        CookOutput.Transport transfer=p.transfer;
        p.recipeSender=(a,b,c)->sent.add(c.getId()+"/"+a+"/"+b[0]);
        p.transfer=(a,b)->moves.add(b+":"+a);
        queueLimit(hud,8);
        p.recipes.pin(chopped);p.targets.refresh(hud,true);p.station.sync();ui.draw();
        ui.clickHit("remember.0.42002");
        ui.clickHit("select.1.button");ui.clickHit("source.42003");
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
        check(p.recipes.matchesResult(p.targets.items.get(42009L)) &&
                CookIngredientFilter.chopped("Chopped herb","oleander").matches("chopped oleander") &&
                CookIngredientFilter.chopped("Chopped mushroom","black mushroom").matches("chopped black mushroom") &&
                CookIngredientFilter.chopped("chopped veg","raw pile of garlic").matches("chopped pile of garlic") &&
                !CookIngredientFilter.chopped("chopped veg","pumpkin").matches("mashed pumpkin"),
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
        required.add(ingredient("Onion","Onion",-1,false,355));required.add(ingredient("Carrot","Carrot",-1,false,354));
        RecipeGroup group=stock.addGroup((byte)2,RecipeGroup.INGREDIENT_GROUP_ONE_OR_MORE);
        group.add(ingredient("Heart","Heart",-1,false,377));group.add(ingredient("Eye","Eye",-1,false,378));group.add(ingredient("Gland","Gland",-1,false,379));
        RecipeGroup optional=stock.addGroup((byte)3,RecipeGroup.INGREDIENT_GROUP_OPTIONAL);
        optional.add(ingredient("Thyme","Thyme",-1,false,818));optional.add(ingredient("Salt","Salt",-1,false,349));
        for(Recipe r:Arrays.asList(pie,gravy,stock))register(book,r,true);
        InventoryMetaWindowControl c=(InventoryMetaWindowControl)book.getHud().getWorld().getInventoryManager().getPlayerInventory();
        add(c,22000,-1,350,"cauldron","",true,0);
        add(c,22001,22000,540,"water","",false,0);c.updateItemData(22001,99f,0f,1f,(short)-1);
        add(c,22002,22000,355,"onion","",false,0);c.updateItemData(22002,66.75f,0f,.08f,(short)-1);
        add(c,22003,22000,354,"carrot","",false,0);c.updateItemData(22003,71.5f,0f,.1f,(short)-1);
        add(c,22004,22000,377,"heart","",false,0);c.updateItemData(22004,62.04f,0f,.07f,(short)-1);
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
        new CookSnapshotPaint(body).save(out+"/cook-runtime-stock.png");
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
        Recipe other=recipe(989,"Other preparation","Cooking",568);register(book,other,true);
        p.recipes.refresh(book);p.recipes.pin(other);ui.draw();
        check(p.station.receiving()==CookTargets.MAIN && t.choices.pins.get("receiver.989")==0,"Receiver and Remember belong to their recipe");
        p.recipes.pin(single);ui.draw();
        check(p.station.receiving()==24103 && t.choices.pins.get("receiver.987")==24103,"Returning restores the remembered recipe container");
        CookPanel fresh=new CookPanel(book);
        fresh.recipes.refresh(book);
        check(fresh.recipes.current()==null && fresh.output.queued()==0 && fresh.takeTitle()==null,
                "New session starts without a recipe, transfers or queue");
        fresh.recipes.pin(single);fresh.targets.refresh(book.getHud(),true);fresh.station.sync();
        check(fresh.station.receiving()==24103 && fresh.targets.choices.pins.get("receiver.987")==24103,
                "Reload pinned result bag without a session selection");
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
        check(fresh.station.receiving()==24110 && fresh.targets.choices.pins.get("receiver.987")==CookTargets.MAIN
                && !ui.enabled("receiver.button"),"Inventory pin is independent of the session header ID");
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
        ui.clickHit("book1");recipes.refresh(book);ui.draw();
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
        observePair(p,hud);ui.draw();ui.clickHit("book1");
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
        ui.clickHit("book2");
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
        ui.clickHit("book2");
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
        check(p.takeTitle().contains("Raw meat fillet (pork)") && ui.hit("take.item.29320")!=null &&
                ui.hit("take.item.29330")==null && ui.hit("take.item.29331")==null && ui.hit("take.item.29332")==null &&
                ui.seen.containsKey("× 8") && ui.enabled("take.action") && ui.queueLights.size()==8 &&
                ui.hit("cook.tool")==null && moves.isEmpty(),"Take out uses current nested result and no tool "+ui.seen.keySet());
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
        ui.clickHit("take.source.button");ui.clickHit("dest29301");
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
        ui.clickHit("take.source.button");ui.clickHit("dest29230");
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
                int[] first=CookInteractionProbe.hit(body.panel,pots),second=CookInteractionProbe.hit(body.panel,pies);
                check(first[0]==second[0] && first[1]+first[3]<=second[1],"Separate distribution hit areas "+locale);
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
        group.add(ingredient("Heart","Heart",-1,false,377));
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
        add(c,957,50,377,"heart","",false,0);
        add(c,958,50,377,"heart","",false,0);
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
        ui.click("From Herbs. Ql 89.00 Dam 0.00");
        ui.click("Herbs");
        check(!ui.seen.containsKey("Put to Oven") && ui.seen.containsKey("(AUTO-PICK)"),"Waiting for last ingredient");
        ui.drag("icon.377","pile of garlic");
        check(moves.size()==2,"Heart drag must target the vessel: "+moves+"; ingredient="+panel.station.ingredient+"; vessel="+panel.station.vessel()+"; hits="+ui.seen.keySet());
        check(moves.get(1).equals("957:950"),"Drag best heart into pot");
        c.removeItem(957);
        add(c,957,950,377,"heart","",false,0);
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
        add(c,958,950,377,"heart","",false,0);
        c.updateItemData(958,76f,0f,.07f,(short)-1);
        t.refresh(book.getHud(),true);ui.draw();
        CookContents current=new CookContents(panel.recipes,t,950);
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
        add(c,970,-1,347,"pottery bowl","",true,0);
        add(c,971,970,356,"pile of garlic","",false,0);
        add(c,972,970,355,"pile of onion","",false,0);
        add(c,973,-1,347,"pottery bowl","",true,0);
        c.updateItemData(971,81f,0f,.65f,(short)-1);
        c.updateItemData(972,79f,0f,.9f,(short)-1);
        panel.targets.refresh(book.getHud(),true);
        ui.draw();
        CookContents ready=new CookContents(panel.recipes,panel.targets,970);
        check(ready.problems.isEmpty() && ready.byId.get(971L).line.name.equals("Garlic") &&
                ready.byId.get(972L).line.name.equals("Any Veg"),"Overlapping wildcard and specific pile requirements");
        ui.click("Add");
        ui.click("Distribute evenly · 1");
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
        picker.selectIndex(target);menus.clear();ui.body.mouseExited();ui.draw();
        check(ui.enabled("jug.go") && ui.seen.containsKey("Pours · 225"),"Full tub fits "+ui.seen.keySet());
        checkExactLayout(ui);
        String out=System.getProperty("cook.preview.dir");
        if(out!=null)new CookSnapshotPaint(ui.body).save(out+"/cook-runtime-exact.png");
        ui.clickHit("jug.go");
        check(volumes.equals(Arrays.asList(737)) && ui.enabled("jug.stop"),"Set first volume");
        WurmCookWindow.jugMessage(hud,"Local","You carefully adjust the measuring jug volume by utilising a small wheel on the bottom and set it to 10kg.");
        exactTick(panel);exactTick(panel);
        check(moves.isEmpty(),"No blind fill on unrelated message or elapsed time");
        check(panel.stopCurrent(),"Cancel pending set");
        ui.draw();ui.clickHit("jug.go");
        panel.tick(true,true,CookScanProbe.clock+CookExact.TIMEOUT);
        check(moves.isEmpty() && !panel.stopCurrent(),"Timeout never retries");
        ui.draw();ui.clickHit("jug.go");
        WurmCookWindow.jugMessage(hud,":Event","You carefully adjust the measuring jug volume by utilising a small wheel on the bottom and set it to 10kg.");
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
        add(to,9603,9601,540,"water","",false,0);
        to.updateItemData(9603,99f,0f,.5f,(short)-1);
        editor.field.setText("20082");panel.targets.refresh(hud,true);ui.draw();ui.clickHit("jug.go");
        int remaining=20082,done=0,previous=-1,commands=0;
        for (int setting:CookExact.plan(20082)) {
            int dose=CookJug.GRAMS[setting];
            if (previous!=setting) {
                commands++;
                check(volumes.size()==commands && volumes.get(commands-1)==725+setting,"Adjust once per setting "+volumes);
                WurmCookWindow.jugMessage(hud,":Event","You carefully adjust the measuring jug volume by utilising a small wheel on the bottom and set it to "+CookJug.volume(setting)+".");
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
        WurmCookWindow.jugMessage(hud,":Event","You carefully adjust the measuring jug volume by utilising a small wheel on the bottom and set it to 10kg.");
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
        CookLayoutProbe.server=null;CookScanProbe.clock=0;
        panel.targets.refresh(hud,true);ui.draw();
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
        ui.click("Water · 1024–1536 g");
        check(ui.seen.containsKey("Measuring jug") && ui.seen.containsKey("Water 1000 g") &&
                ui.seen.get("Water 1000 g")[1]<ui.seen.get("Measuring jug")[1],"Water amount stays with the receiver");
        testItemList(book.getHud(),ui);
        check(!ui.seen.containsKey("Cook"),"No cooking action before the pour");
        c.updateItemData(922,99f,0f,1.2f,(short)-1);
        panel.targets.refresh(book.getHud(),true);ui.draw();
        check(ui.seen.containsKey("Ingredients ready") && ui.seen.containsKey("Cook") &&
                ui.seen.containsKey("FILL WATER"),"Last liquid enables Cook inside Add: "+ui.seen.keySet());
        c.updateItemData(922,99f,0f,1f,(short)-1);
        panel.targets.refresh(book.getHud(),true);ui.draw();
        check(!ui.seen.containsKey("Cook"),"Underweight hides action");
        ui.click("icon.540");
        check(ui.seen.containsKey("water · 2000 g") && ui.seen.containsKey("Ql 95.00 Dam 0.00"),
                "Show water source weight and quality in the same list row");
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
        }
        check(!ui.seen.containsKey("Fill measuring jug") && !ui.seen.containsKey("Back"),"Liquid selector has no footer");
        ui.drag("2.00","Water 1000 g");
        ui.drag("Water 1000 g","2.00");
        ui.drag("Water 1000 g","Drop liquid here");
        check(moves.equals(Arrays.asList("925:920","922:924","922:923")),"Direct liquid transfers and fill from pot "+moves);
        moves.clear();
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
        check(ui.seen.containsKey("1.80"),"The remaining source mass follows the server");
        ui.drag("0.20","1.80");
        ui.drag("0.20","Water 1000 g");
        check(moves.equals(Arrays.asList("925:923","926:924","926:920")),"Jug inventory drag to both targets "+moves);
        moves.subList(1,3).clear();
        ui.click("RETURN");
        check(moves.remove(1).equals("926:924") && dropped.isEmpty(),"Return to original water barrel, not pot or ground");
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
        System.out.println("PASS: six liquid inventory directions, four jug actions, original barrel, empty/unavailable guards, volume and stale IDs.");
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
        check(ui.seen.containsKey("carrot · 125 g") && ui.seen.containsKey("carrot · 1000 g"),"Show individual carrot weights");
        check(ui.seen.containsKey("Herbs") && !ui.seen.containsKey("Backpack") &&
                !ui.seen.containsKey("onion") && !ui.seen.containsKey("Ql 75.00 Dam 0.00"),
                "Only owners with eligible items: "+ui.seen.keySet());
        ui.click("collapse");
        check(!ui.seen.containsKey("Ql 90.00 Dam 0.00"),"Collapse without choosing");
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
        check(menu.selectedText().equals("grindstone (Mill) · Herbs · Ql 65.98 Dam 0.00"),menu.selectedText());
        menu.selectIndex(1);
        ui.draw();
        check(ui.seen.containsKey("From Inventory. Ql 60.00 Dam 3.75"),"Choose another tool by ID");
        ui.click("pin");
        ui.click("Grindstone");
        ui.click("Press to select");
        check(ui.seen.containsKey("unpin"),"Pin is active");
        check(menus.size()==1,"Remember must not open a picker");
        panel.targets.choices.leaveStep();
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
        panel.targets.choices.leaveStep();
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
        add(c,29,-1,503,"Diced meat","",false,0);
        t.items.put(29L,inv.getItem(29));
        t.parents.put(29L,-1L);
        router.observe(t,recipes,200);
        check(moves.size()==2,"A new matching item alone is insufficient");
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
