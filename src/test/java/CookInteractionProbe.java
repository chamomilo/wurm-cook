package com.wurmonline.client.renderer.gui;

import com.wurmonline.client.game.inventory.*;
import java.util.*;

final class CookInteractionProbe {
    private static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    static int[] hit(CookPanel panel,String key) {
        List<?> hits=CookRecipes.read(CookRecipes.field(CookPanel.class,"hits"),panel);
        for(Object h:hits)if(key.equals(CookRecipes.read(CookRecipes.field(h.getClass(),"key"),h)))
            return new int[]{CookRecipes.<Integer>read(CookRecipes.field(h.getClass(),"x"),h),
                CookRecipes.<Integer>read(CookRecipes.field(h.getClass(),"y"),h),
                CookRecipes.<Integer>read(CookRecipes.field(h.getClass(),"w"),h),
                CookRecipes.<Integer>read(CookRecipes.field(h.getClass(),"h"),h)};
        throw new AssertionError("Missing hit "+key);
    }
    private static Map<String,Integer> scroll(CookPanel p){return CookRecipes.read(CookRecipes.field(CookPanel.class,"scroll"),p);}
    static void run(RecipeListWindow book,WurmCookWindow body) {
        CookPanel panel=body.panel;
        CookFeatureProbe.Trace ui=new CookFeatureProbe.Trace(body);
        for(int i=0;i<80;i++) {
            short id=(short)(2000+i);
            Recipe r=new Recipe(id,String.format(Locale.ROOT,"Recipe %03d",i),(byte)0,(short)668,false,false,"","Baking",
                new ArrayList<RecipeIngredient>(),new ArrayList<RecipeIngredient>());
            Map<Short,Recipe> recipes=CookRecipes.read(CookRecipes.field(RecipeListWindow.class,"recipes"),book);
            recipes.put(id,r);
            book.addItemToRecipeList(new RecipeListItem(id,r.getName(),true,(byte)0,r.getIcon(),false,false,"",book));
        }
        panel.recipes.refresh(book);ui.draw();
        int[] open=hit(panel,"choose");body.leftPressed(open[0]+5,open[1]+5,1);body.leftReleased(open[0]+5,open[1]+5);ui.draw();
        check(!ui.seen.containsKey("Recipe 074")&&ui.seen.containsKey("Baking"),"Contents shows chapters before recipes");
        ui.click("Baking");
        ui.click("Other baking");
        ui.checkBannerBelow(CookArt.BOOK_BANNER,"catalog");
        int[] viewport=hit(panel,"catalog");int x=viewport[0]+30,y=viewport[1]+35;
        // Exactly the client's dispatch: real coordinates during hit-testing, zeroes in the wheel callback.
        WurmComponent receiver=book.getComponentAt(x,y);
        check(receiver==body,"Native wheel target");
        receiver.mouseWheeled(0,0,1);ui.draw();
        check(scroll(panel).get("catalog")==3,"HUD wheel must scroll down over recipe rows");
        receiver=book.getComponentAt(x,y);receiver.mouseWheeled(0,0,-1);ui.draw();
        check(scroll(panel).get("catalog")==0,"Reverse wheel direction");
        int[] bar=hit(panel,"barcatalog");
        body.leftPressed(bar[0]+5,bar[1]+4,1);
        body.mouseDragged(bar[0]+5,bar[1]+bar[3]/2);ui.draw();
        check(scroll(panel).get("catalog")>3,"Thumb follows drag across redraws");
        body.mouseDragged(bar[0]+50,bar[1]+bar[3]+500);ui.draw();
        int maximum=scroll(panel).get("catalog");
        body.leftReleased(bar[0]+50,bar[1]+bar[3]+500);ui.draw();
        check(scroll(panel).get("catalog")==maximum,"Release outside retains bounded scroll offset");
        WurmCookWindow.onOpen(book);ui.draw();
        check(scroll(panel).get("catalog")==maximum && ui.seen.containsKey("Recipe 079"),"Reopen keeps expanded chapter and scroll");
        check(CookRecipes.read(CookRecipes.field(CookPanel.class,"scrollDrag"),panel)==null,"Release ends scrollbar capture");
        body.nameSearch.setText("Recipe 074");body.nameSearch.handleInputChanged(null,"Recipe 074");ui.draw();
        check(ui.seen.containsKey("Recipe 074")&&!ui.seen.containsKey("Recipe 073"),"Name search narrows the catalogue");
        ui.clickHit("recipe2074");
        book.getHud().hideComponent(book);WurmCookWindow.pending(book.getHud());
        WurmCookWindow.openFromBuild(book.getHud(),null);ui.draw();
        check("Recipe 074".equals(body.nameSearch.value()) && ui.enabled("preview.select") &&
                ui.seen.containsKey("Recipe 074") && !ui.seen.containsKey("Recipe 073"),"Reopen retains query and preview");
        check(scroll(panel).get("catalog")==0,"Filtering resets stale scroll position");
        int[] field={body.nameSearch.x+8,body.nameSearch.y+body.nameSearch.height/2};
        check(body.getComponentAt(field[0],field[1]) instanceof WurmInputField,"Real native editor receives keyboard focus");
        body.nameSearch.setText("no such recipe");body.nameSearch.handleInputChanged(null,"no such recipe");ui.draw();
        check(ui.seen.containsKey("No matching recipes"),"Explicit empty search state");
        body.clearSearch();ui.draw();
        Recipe any=new Recipe((short)2100,"Search test",(byte)0,(short)568,false,false,"","Cooking",
                new ArrayList<RecipeIngredient>(),new ArrayList<RecipeIngredient>());
        RecipeIngredientGroup veg=new RecipeIngredientGroup("Any Veg",(short)355);
        veg.addIngredient("Any Veg",(byte)0,(short)355,(short)-1,false,false,"");any.setTarget(veg);
        check(panel.recipes.matches(any,"search","garlic"),"Ingredient search expands supported Any groups");
        check(!panel.recipes.matches(any,"different","garlic"),"Both search fields apply together");
        testChaptersAndFavorites(book,body,ui);
        testTypographyAndPreview(book,body,ui);
        body.clearSearch();ui.draw();
        int[] close=hit(panel,"cancel");body.leftPressed(close[0]+5,close[1]+5,1);body.leftReleased(close[0]+5,close[1]+5);ui.draw();
        check(!ui.seen.containsKey("Output")&&!ui.seen.containsKey("Active")&&!ui.seen.containsKey("Target"),"No legacy controls");
        CookInventory table=new CookInventory();
        List<InventoryMetaItem> all=new ArrayList<>(panel.targets.items.values());
        if(!all.isEmpty()) {
            InventoryMetaItem item=all.get(0);Long root=panel.targets.parents.get(item.getId());
            table.query=item.getBaseName();table.sort(1);
            check(!table.visible(panel.targets,root).isEmpty(),"Table filter operates on actual inventory snapshots");
        }
        String out=System.getProperty("cook.preview.dir");
        if(out!=null)new CookSnapshotPaint(body).save(out+"/cook-runtime-layout.png");
        Recipe previous=panel.recipes.goal();
        WurmCookWindow.onOpen(book);ui.draw();
        check(panel.recipes.goal()==previous && ui.enabled("choose"),"Reopen stays in the kitchen");
        ui.clickHit("choose");
        check(panel.recipes.goal()==previous && ui.seen.containsKey("Choose a chapter")&&!ui.seen.containsKey("Recipe 074"),
                "Explicit recipe selection still opens a clean catalogue");
        if(out!=null)new CookSnapshotPaint(body).save(out+"/cook-runtime-contents.png");
        System.out.println("PASS: HUD wheel coordinates/direction, thumb capture/release, name/ingredient search, native input and approved layout assets.");
    }
    private static void testTypographyAndPreview(RecipeListWindow book,WurmCookWindow body,CookFeatureProbe.Trace ui) {
        CookPanel p=body.panel;p.searchName("Recipe 074");ui.draw();ui.click("Recipe 074");
        int[] button=hit(p,"preview.select"),row=hit(p,"recipe2074");
        check(button[0]>row[0]+row[2]&&button[1]<row[1]+70,"Select recipe belongs to the right preview header");
        check(ui.seen.containsKey("icon.668"),"Preview title has the recipe icon");
        String out=System.getProperty("cook.preview.dir");
        if(out!=null)new CookSnapshotPaint(body).save(out+"/cook-runtime-preview.png");
        // The native border panel lays out its child again when the search fields resize.
        int oldW=book.width,oldH=book.height,frameW=oldW-body.width,frameH=oldH-body.height;
        for(String locale:new String[]{"en","ru","de","pt-BR"})for(int pixels:new int[]{14,16,18})for(int width:new int[]{900,1280}) {
            final String lang=locale;final int size=pixels;
            book.setLocation(book.x,book.y,width+frameW,Math.round(width*716f/1280)+frameH);
            CookFeatureProbe.Trace sample=new CookFeatureProbe.Trace(body) {
                @Override String language(){return lang;}
                @Override int size(){return size;}
            };
            sample.draw();
            check(body.width==width,"Catalogue width was reset by the parent");
            sample.checkBannerBelow(CookArt.BOOK_BANNER,"recipe2074");
            sample.checkCatalogHeading(new CookText().get("Known recipes",lang));
            for(boolean caption:new boolean[]{false,true}) {
                int nominal=caption?16:pixels,height=caption?24:34;
                int baseline=CookTypography.baseline(height,nominal,caption);
                for(boolean bold:new boolean[]{false,true}) {
                    java.awt.Rectangle box=CookTypography.ink(caption?"H0123456789":"Hgjpqy0123456789",nominal,bold,caption);
                    check(baseline+box.y>=0&&baseline+box.y+box.height<=height,"Visible font ink fits its shared vertical baseline");
                    int centered=CookTypography.textX("Select recipe",nominal,bold,caption,180,100,CookTypography.CENTER);
                    check(centered>=0,"Centered captions preserve their visible bounds");
                }
            }
        }
        book.setLocation(book.x,book.y,680+frameW,Math.round(680*716f/1280)+frameH);
        ui.draw();
        check(body.width==680 && ui.seen.containsKey("Known recipes") && !ui.seen.containsKey(CookArt.CATALOG_BOOK) &&
                !ui.seen.containsKey(CookArt.CATALOG_QUILL) && ui.enabled("catalog.book"),
                "A narrow header keeps the title and picker without cramped ornaments");
        book.setLocation(book.x,book.y,oldW,oldH);body.clearSearch();ui.draw();
        System.out.println("PASS: localized catalogue ornaments, book picker clearance and narrow fallback.");
        System.out.println("PASS: preview header button/icon, typographic baselines, four languages, reading sizes 14/16/18 and narrow/standard layouts.");
    }
    private static Recipe recipe(int id,String name,String skill) {
        return new Recipe((short)id,name,(byte)0,(short)568,false,false,"",skill,new ArrayList<RecipeIngredient>(),new ArrayList<RecipeIngredient>());
    }
    private static void testChaptersAndFavorites(RecipeListWindow book,WurmCookWindow body,CookFeatureProbe.Trace ui) {
        String[][] cases={{"Raw bacon","Cooking","Cooking","Prep items"},{"Diced meat","Butchering","Cooking","Prep items"},
            {"Gravy","Hot food cooking","Cooking","Prep items"},{"Haggis with whisky sauce","Hot food cooking","Cooking","Main dishes"},
            {"Unfermented rice wine","Beverages","Beverages","Unfermented"},{"Fermenting rice wine","Beverages","Beverages","Fermented"},
            {"Rice wine","Beverages","Beverages","Fermented"},{"Undistilled brandy","Beverages","Beverages","Undistilled"},
            {"Brandy","Beverages","Beverages","Distilled"},{"Apple juice","Beverages","Beverages","Other beverages"},
            {"Flour","Milling","Milling",""},{"Butter","Dairy food making","Dairy food making",""}};
        for(int i=0;i<cases.length;i++) {
            Recipe r=recipe(3000+i,cases[i][0],cases[i][1]);
            check(CookChapters.chapter(r).equals(cases[i][2])&&CookChapters.section(r).equals(cases[i][3]),"Broad chapter assignment: "+r.getName());
            check(r.getSkillName().equals(cases[i][1]),"Navigation must not rewrite the native skill");
        }
        CookPanel panel=body.panel;
        panel.searchName("Recipe 074");ui.draw();
        int[] star=hit(panel,"favorite.2074");
        Recipe goal=panel.recipes.goal();
        body.leftPressed(star[0]+12,star[1]+12,1);body.leftReleased(star[0]+12,star[1]+12);ui.draw();
        check(panel.recipes.known.get((short)2074).isFavourite()&&panel.recipes.goal()==goal,"Star marks the native favorite without selecting a new recipe");
        Set<String> all=new HashSet<>();
        for(Recipe r:panel.recipes.sorted){String chapter=CookChapters.chapter(r);all.add(chapter);all.add(chapter+"/"+CookChapters.section(r));}
        List<CookChapters.Row> rows=CookChapters.rows(panel.recipes,"","",all);
        check(rows.get(0).title.equals("Favorites"),"Favorites heading comes before the ordinary chapters");
        int starred=-1,ordinary=-1;
        Set<Short> ids=new HashSet<>();
        for(int i=0;i<rows.size();i++)if(rows.get(i).recipe!=null){Recipe r=rows.get(i).recipe;check(ids.add(r.getRecipeId()),"Normal chapters must not duplicate a recipe");if(r.getRecipeId()==2074)starred=i;if(r.getRecipeId()==2000)ordinary=i;}
        check(ids.size()==panel.recipes.known.size()&&starred<ordinary,"Every known recipe remains reachable, with starred recipes first within a section");
        all.clear();all.add("Favorites");
        rows=CookChapters.rows(panel.recipes,"","",all);
        check(rows.size()>1&&rows.get(1).recipe==panel.recipes.known.get((short)2074),"Favorites also provides a direct duplicate entry");
        star=hit(panel,"favorite.2074");body.leftPressed(star[0]+12,star[1]+12,1);body.leftReleased(star[0]+12,star[1]+12);ui.draw();
        check(!panel.recipes.known.get((short)2074).isFavourite(),"Unstar removes the native favorite");
        System.out.println("PASS: broad chapters, beverage stages, cooking preparations, full recipe coverage, native favorites and favorites-first ordering.");
    }
}
