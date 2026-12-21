package com.wurmonline.client.renderer.gui;

import com.wurmonline.client.game.inventory.InventoryMetaItem;
import java.util.*;

/** Public native preparation actions that are not entries in the server Cookbook. */
final class CookPreparations {
    // Recipe.getMenuId and Recipes.isRecipeAction use [8000,10000).
    // The Cookbook sends a recipe ID, without the action offset.
    static int actionId(Recipe recipe) {
        int id=recipe.getRecipeId();
        return id>=0 && id<2000 ? 8000+id : -1;
    }
    private static final short FILLET_ID=Short.MIN_VALUE;
    private static final Recipe FILLET=new Recipe(FILLET_ID,"Meat fillet",(byte)0,(short)503,false,false,"","Butchering",
            new ArrayList<RecipeIngredient>(),new ArrayList<RecipeIngredient>());
    private static final java.nio.file.Path PREFERENCES=java.nio.file.Paths.get("mods","wurm-cook","preparations.properties");
    static {
        if(java.nio.file.Files.isRegularFile(PREFERENCES))try(java.io.Reader in=java.nio.file.Files.newBufferedReader(PREFERENCES)) {
            Properties state=new Properties();state.load(in);FILLET.setIsFavourite(Boolean.parseBoolean(state.getProperty("meat-fillet.favorite","false")));
        }catch(java.io.IOException e){java.util.logging.Logger.getLogger("wurm-cook").warning("Cannot read preparation preferences: "+e.getMessage());}
    }
    static void favorite(boolean value) {
        FILLET.setIsFavourite(value);
        try {
            java.nio.file.Files.createDirectories(PREFERENCES.getParent());
            Properties state=new Properties();state.setProperty("meat-fillet.favorite",Boolean.toString(value));
            try(java.io.Writer out=java.nio.file.Files.newBufferedWriter(PREFERENCES)){state.store(out,"Wurm Cook native preparations");}
        }catch(java.io.IOException e){java.util.logging.Logger.getLogger("wurm-cook").warning("Cannot save preparation preferences: "+e.getMessage());}
    }
    static void include(Map<Short,Recipe> recipes) {
        // Prefer a real server recipe when one is provided by a server mod.
        for(Recipe r:recipes.values())if(r.getName().equalsIgnoreCase(FILLET.getName()))return;
        recipes.put(FILLET_ID,FILLET);
    }
    static boolean local(Recipe recipe) { return recipe==FILLET; }
    static Recipe ingredient(String name,Map<Short,Recipe> recipes) {
        CookMeat meat=CookMeat.parse(name);
        if(meat==null || !meat.fillet)return null;
        for(Recipe r:recipes.values())if(r.getName().equalsIgnoreCase(FILLET.getName()))return r;
        return null;
    }
    static boolean cookingTool(String name) {
        if(name==null)return false;
        String key=name.toLowerCase(Locale.ROOT).trim().replaceFirst("^any\\s+","");
        return Arrays.asList("grindstone","knife","butchering knife","carving knife","fork","meat fork",
                "spoon","wooden spoon","measuring jug","mortar and pestle","fruit press","press","cheese drill").contains(key);
    }
    // Template 258 is a food tool, not a weapon knife. Ask the connected
    // server which actions it offers instead of assuming action 225 works.
    static boolean menuKnife(InventoryMetaItem item) {
        return item!=null && item.getType()==940 && "knife".equalsIgnoreCase(item.getBaseName());
    }
    private static boolean knife(InventoryMetaItem item) {
        String base=item.getBaseName();
        return menuKnife(item) || item.getType()==755 && "butchering knife".equalsIgnoreCase(base) ||
                item.getType()==1201 && ("carving knife".equalsIgnoreCase(base)||"crude knife".equalsIgnoreCase(base)) ||
                item.getType()==1379 && "sacrificial knife".equalsIgnoreCase(base);
    }
    static List<CookRecipes.Line> describe() {
        return Arrays.asList(
            new CookRecipes.Line("Tool","Knife",CookRecipes.Zone.TOOL,(short)755,null,CookPreparations::knife),
            new CookRecipes.Line("Target","Meat",CookRecipes.Zone.INGREDIENT,(short)503,null));
    }
    static boolean ready(CookTargets targets,CookRecipes.Line required,long meat,long knife) {
        InventoryMetaItem source=targets.items.get(meat),tool=targets.items.get(knife);
        return source!=null&&tool!=null&&required.matches(source)&&knife(tool)&&targets.carried(meat)&&targets.carried(knife)&&CookJug.grams(source)>=300;
    }
}
