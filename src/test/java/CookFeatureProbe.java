package com.wurmonline.client.renderer.gui;

import com.wurmonline.client.game.inventory.*;
import com.wurmonline.shared.util.ItemTypeUtilites;
import java.util.*;

final class CookFeatureProbe {
    static final List<Integer> volumes=new ArrayList<>();
    static final List<Long> dropped=new ArrayList<>();
    static final List<Long> repairs=new ArrayList<>();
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

    static final class Trace extends CookPaint {
        final Map<String,int[]> seen=new LinkedHashMap<>();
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
            if (s.equals("(AUTO-PICK)")) check(rgb==GREEN && w>=dataWidth(s,true),"Full green auto-pick label");
            check(w>0 && h>0 && x>=body.x && y>=body.y && x+w<=body.x+body.width && y+h<=body.y+body.height,
                    "Bounds "+s+" "+x+" "+y+" "+w+" "+h);
            // Prefer the dropdown over the field and the tool row over the recipe page.
            if (s.equals("Stock") && y>body.y+70 || s.equals("Main Inventory") || s.equals("Grindstone") || s.equals("Press to select") && x>body.x+320) seen.put(s,new int[]{x+w/2,y+h/2});
            else seen.putIfAbsent(s,new int[]{x+w/2,y+h/2});
        }
        void draw() {
            seen.clear();
            body.panel.draw(this,true,body.x+2,body.y,1100,619);
        }
        void click(String s) {
            int[] pt=seen.get(s);
            check(pt!=null,"Missing "+s+" in "+seen.keySet());
            body.leftPressed(pt[0],pt[1],1);
            body.leftReleased(pt[0],pt[1]);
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
        check(recipes.sorted.equals(Arrays.asList(pie,diced,gravy,stock)),"Skill order and visibility");
        int[] pt=ui.seen.get("Choose recipe");
        check(book.getComponentAt(pt[0],pt[1])==body,"Body must receive native pointer events");
        ui.click("Choose recipe");
        ui.click("Cottage pie");
        check(recipes.goal()==null && ui.seen.containsKey("Sauce") && !ui.seen.containsKey("Secret"),"Separate preview and privacy");
        ui.click("Select recipe");
        ui.click("Gravy");
        check(recipes.goal()==pie && recipes.current()==gravy,"Goal remains pinned");
        ui.click("Target · Stock");
        check(recipes.current()==stock && recipes.goal()==pie,"Nested link");
        ui.click("Target · Gravy");
        check(recipes.path.size()==3,"Cycle guard");
        ui.click("Back");
        check(recipes.current()==gravy,"Back");
        ui.click("Cottage pie");
        ui.click("Diced meat");
        ui.click("Select recipe");
        check(!ui.seen.containsKey("Remember for this recipe") && ui.seen.containsKey("Knife")
              && ui.seen.containsKey("Meat"),"Two-line selectors: "+ui.seen.keySet());
        ui.click("Main Inventory");
        ui.click("Close");
        check(recipes.goal()==diced,"Dropdown does not reset goal");
        ui.click("Main Inventory");
        ui.click("Main Inventory");
        check(body.panel.output.armed,"Selecting Output arms the next batch");
        ui.click("Stop");
        check(!body.panel.output.armed,"Stop automatic routing");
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
    }

    private static CookTargets.Node oven;
    private static InventoryMetaWindowView ovenInventory;
    static void addOven(CookTargets targets) {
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
        check(ui.seen.containsKey("Measuring jug") && ui.seen.containsKey("Water · 1000 g") &&
                ui.seen.get("Water · 1000 g")[1]<ui.seen.get("Measuring jug")[1],"Water amount stays with the receiver");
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
        ui.drag("2.00","Water · 1000 g");
        ui.drag("Water · 1000 g","2.00");
        ui.drag("Water · 1000 g","Drop liquid here");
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
        ui.drag("0.20","Water · 1000 g");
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
        ui.click("Heater");
        ui.click("Container");
        ui.click("Any Forge, Oven or Fireplace");
        ui.click("Any Sauce Pan or Cauldron");
        check(panel.recipes.mainSelection()==-1 && panel.recipes.current()==stew,"Requirements are informational");
        ui.click("Heater");
        check(!ui.seen.containsKey("Any Forge, Oven or Fireplace") && ui.seen.containsKey("Any Sauce Pan or Cauldron"),
                "Independent equipment sections");
        ui.click("Ingredients");
        check(!ui.seen.containsKey("Target") && ui.seen.containsKey("Any Sauce Pan or Cauldron"),"Fold required ingredients only");
        ui.click("Ingredients");
        check(ui.seen.containsKey("Target"),"Reopen required ingredients");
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
        ui.click("From Main Inventory. Ql 99.00 Dam 0.00");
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
        check(!ui.seen.containsKey("pin") && !ui.seen.containsKey("unpin"),"No ingredient pin");
        ui.click("From Main Inventory. Ql 90.00 Dam 0.00");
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
        stone.setIsTool(true);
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
        check(menu.selectedText().equals("Herbs - Mill (grindstone) Ql 65.98 Dam 0.00"),menu.selectedText());
        menu.selectIndex(1);
        ui.draw();
        check(ui.seen.containsKey("From Main Inventory. Ql 60.00 Dam 3.75"),"Choose another tool by ID");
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
        check(ui.seen.containsKey("From Main Inventory. Ql 60.00 Dam 3.75"),"Switch to remaining instance");
        c.removeItem(60);
        panel.targets.refresh(book.getHud(),true);
        ui.draw();
        check(ui.seen.containsKey("Grindstone") && ui.seen.containsKey("Unavailable")
                && !ui.seen.containsKey("No required item in your inventory")
                && !ui.seen.containsKey("From Main Inventory. Ql 60.00 Dam 3.75") && !ui.seen.containsKey("hammer"),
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
        check(menu.selectedText().equals("Backpack - rare grindstone, marble Ql 65.05 Dam 0.00"),menu.selectedText());
        System.out.println("PASS: filtered tools, native picker, rarity, material, repair, pinning and empty state.");
    }

    private static void testDrag(RecipeListWindow book, Trace ui) {
        InventoryMetaWindowView inv=book.getHud().getWorld().getInventoryManager().getPlayerInventory();
        InventoryMetaWindowControl c=(InventoryMetaWindowControl)inv;
        add(c,50,-1,241,"backpack","Herbs",true,0);
        add(c,51,50,510,"pottery jar","Honey",true,0);
        int[] point=ui.seen.get("slot");
        try {
            Class<?> type=Class.forName(InventoryListComponent.class.getName()+"$SingleTreeListItem");
            java.lang.reflect.Constructor<?> ctor=type.getDeclaredConstructor(InventoryListComponent.class,InventoryMetaItem.class);
            ctor.setAccessible(true);
            DraggableComponent drag=(DraggableComponent)ctor.newInstance(null,inv.getItem(50));
            ui.body.itemDropped(point[0],point[1],drag);
        } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
        check(ui.body.panel.output.destination==50,"Native inventory drag");
        ui.draw();
        ui.click("Herbs");
        ui.click("expand");
        ui.click("Honey   Ql 75.00");
        check(ui.body.panel.output.destination==51,"Choose nested container by id");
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
        check(t.visible().size()==2 && t.visible().get(1).node.name.equals("Satchel A"),"Named backpack");
        t.expanded.add(23L);
        t.expanded.add(24L);
        check(t.visible().size()==4 && t.visible().get(3).depth==2 && t.visible().get(2).node.name.equals("Baker"),"Recursive branch");
        t.nodes.put(20L,fsb);
        List<String> moves=new ArrayList<>();
        CookOutput router=new CookOutput((dest,id)->moves.add(id+":"+dest));
        router.select(fsb);
        router.route(t,26,0);
        check(moves.equals(Arrays.asList("26:-1")),"Actual rare item goes directly to main");
        router.check(Collections.singletonMap(26L,-1L),100);
        check(!router.busy(),"Confirmed main");
        router.select(bag);
        router.send(41,24,"",1);
        router.check(Collections.singletonMap(41L,24L),5002);
        router.check(Collections.singletonMap(41L,24L),10003);
        check(moves.equals(Arrays.asList("26:-1","41:23","41:-1")) && !router.busy(),"Exactly one fallback");
        router.send(42,-1,"",1);
        router.check(Collections.singletonMap(42L,-1L),5002);
        router.send(43,24,"",1);
        router.check(Collections.singletonMap(43L,23L),5002);
        router.send(44,24,"",1);
        router.check(Collections.emptyMap(),5002);
        check(moves.size()==6 && !router.busy(),"No retry for main, accepted or consumed item");
        router.arm(true,t);
        router.observe(t,recipes,100);
        check(moves.size()==6,"Does not sweep existing items");
        add(c,29,-1,503,"Diced meat","",false,0);
        t.items.put(29L,inv.getItem(29));
        t.parents.put(29L,-1L);
        router.observe(t,recipes,200);
        check(moves.size()==6,"A new matching item alone is insufficient");
        t.items.remove(27L);
        router.observe(t,recipes,400);
        check(moves.size()==7 && moves.get(6).equals("29:23") && !router.armed,"Only new result");
        System.out.println("PASS: live inventory model, recursive containers, reach, rarity, batch detection and fallback.");
    }
}
