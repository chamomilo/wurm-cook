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
    static final int FILLET_GRAMS=300;
    private static Recipe preparation(short id,String name,short icon) {
        return new Recipe(id,name,(byte)0,icon,false,false,"","Butchering",
                new ArrayList<RecipeIngredient>(),new ArrayList<RecipeIngredient>());
    }
    private static final Recipe MEAT=preparation(Short.MIN_VALUE,"Meat fillet",(short)503);
    private static final Recipe FISH=preparation((short)(Short.MIN_VALUE+1),"Fish fillet",CookFish.FILLET);
    private static final java.nio.file.Path PREFERENCES=java.nio.file.Paths.get("mods","wurm-cook","preparations.properties");
    static {
        if(java.nio.file.Files.isRegularFile(PREFERENCES))try(java.io.Reader in=java.nio.file.Files.newBufferedReader(PREFERENCES)) {
            Properties state=new Properties();state.load(in);
            MEAT.setIsFavourite(Boolean.parseBoolean(state.getProperty("meat-fillet.favorite","false")));
            FISH.setIsFavourite(Boolean.parseBoolean(state.getProperty("fish-fillet.favorite","false")));
        }catch(java.io.IOException e){java.util.logging.Logger.getLogger("wurm-cook").warning("Cannot read preparation preferences: "+e.getMessage());}
    }
    static void favorite(Recipe recipe,boolean value) {
        if(!local(recipe))return;
        recipe.setIsFavourite(value);
        try {
            java.nio.file.Files.createDirectories(PREFERENCES.getParent());
            Properties state=new Properties();
            state.setProperty("meat-fillet.favorite",Boolean.toString(MEAT.isFavourite()));
            state.setProperty("fish-fillet.favorite",Boolean.toString(FISH.isFavourite()));
            try(java.io.Writer out=java.nio.file.Files.newBufferedWriter(PREFERENCES)){state.store(out,"WURM KITCHEN native preparations");}
        }catch(java.io.IOException e){java.util.logging.Logger.getLogger("wurm-cook").warning("Cannot save preparation preferences: "+e.getMessage());}
    }
    static void include(Map<Short,Recipe> recipes) {
        // Prefer a real server recipe when one is provided by a server mod.
        for(Recipe local:Arrays.asList(MEAT,FISH))
            if(recipes.values().stream().noneMatch(r->r.getName().equalsIgnoreCase(local.getName())))
                recipes.put(local.getRecipeId(),local);
    }
    static boolean local(Recipe recipe) { return recipe==MEAT || recipe==FISH || recipe==CookBread.SLICE; }
    static boolean fish(Recipe recipe) { return recipe==FISH; }
    static String actionName(Recipe recipe) {
        return recipe==CookBread.SLICE?"Slice up":local(recipe)?"Fillet":"Cook";
    }
    static int portions(Recipe recipe,int grams) {
        if(recipe==CookBread.SLICE)return CookBread.portions(grams);
        // MethodsItems.filetFish consumes a further tenth between successive fillets.
        int extra=fish(recipe)?FILLET_GRAMS/10:0;
        return (grams+extra)/(FILLET_GRAMS+extra);
    }
    static Recipe ingredient(String name,Map<Short,Recipe> recipes) {
        if(CookBread.requirement(name))return CookBread.SLICE;
        CookCut cut=CookCut.parse(name);
        if(cut==null || !cut.fillet || cut instanceof CookFish && ((CookFish)cut).chopped)return null;
        Recipe local=cut instanceof CookFish?FISH:MEAT;
        if(recipes.get(local.getRecipeId())==local)return local;
        for(Recipe r:recipes.values())if(r.getName().equalsIgnoreCase(local.getName()))return r;
        return null;
    }
    static boolean cookingTool(String name) {
        if(name==null)return false;
        String key=name.toLowerCase(Locale.ROOT).trim().replaceFirst("^any\\s+","");
        return Arrays.asList("grindstone","knife","butchering knife","carving knife","fork","meat fork",
                "spoon","wooden spoon","measuring jug","mortar and pestle","fruit press","press","cheese drill").contains(key);
    }
    static boolean butcheringKnife(InventoryMetaItem item) {
        return item!=null && item.getType()==755 && "butchering knife".equalsIgnoreCase(item.getBaseName());
    }
    // ItemBehaviour offers FILET on meat and fish only for isWeaponKnife (type 17).
    // Cookbook recipes use their own exact tool templates, including knife 258.
    private static boolean knife(InventoryMetaItem item) {
        String base=item.getBaseName();
        return butcheringKnife(item) ||
                item.getType()==1201 && ("carving knife".equalsIgnoreCase(base)||"crude knife".equalsIgnoreCase(base)) ||
                item.getType()==1379 && "sacrificial knife".equalsIgnoreCase(base);
    }
    private static boolean slicingKnife(InventoryMetaItem item) {
        return knife(item) || item.getType()==940 && "knife".equalsIgnoreCase(item.getBaseName());
    }
    static List<CookRecipes.Line> sliceLines(Recipe bread) {
        return Arrays.asList(
            new CookRecipes.Line("Tool","Knife",CookRecipes.Zone.TOOL,(short)940,null,CookPreparations::slicingKnife),
            new CookRecipes.Line("Target","Bread",CookRecipes.Zone.INGREDIENT,CookBread.ICON,bread,CookBread::loaf));
    }
    static List<CookRecipes.Line> describe(Recipe recipe) {
        return Arrays.asList(
            new CookRecipes.Line("Tool","Knife",CookRecipes.Zone.TOOL,(short)755,null,CookPreparations::knife),
            fish(recipe)?new CookRecipes.Line("Target","Any fish",CookRecipes.Zone.INGREDIENT,CookFish.WHOLE,null):
                         new CookRecipes.Line("Target","Meat",CookRecipes.Zone.INGREDIENT,(short)503,null));
    }
    static String portionIssue(Recipe recipe,CookTargets targets,InventoryMetaItem item) {
        // For an FSB row getFullWeight(false) carries stored volume, not the
        // weight of one cut. A 3x meat row can therefore report just 0.252.
        if (targets.bulk(item.getId())) {
            int units=CookBulk.count(item);
            return units>0 || units<0 && item.getWeight()>0?"":"Ingredient unavailable";
        }
        if (recipe==CookBread.SLICE)return CookJug.grams(item)>0?"":"Ingredient unavailable";
        return CookJug.grams(item)>=FILLET_GRAMS?"":item.getType()==CookFish.WHOLE?"Need 300 g of fish":"Need 300 g of meat";
    }
    static boolean suitable(Recipe recipe,CookTargets targets,CookRecipes.Line required,long target,long knife) {
        InventoryMetaItem source=targets.items.get(target),tool=targets.items.get(knife);
        return source!=null && tool!=null && required.matches(source) && targets.carried(knife)
                && (recipe==CookBread.SLICE?slicingKnife(tool):knife(tool)) && portionIssue(recipe,targets,source).isEmpty();
    }
    static boolean ready(Recipe recipe,CookTargets targets,CookRecipes.Line required,long target,long knife) {
        return Objects.equals(targets.parents.get(target),targets.main.id) && suitable(recipe,targets,required,target,knife);
    }
}
