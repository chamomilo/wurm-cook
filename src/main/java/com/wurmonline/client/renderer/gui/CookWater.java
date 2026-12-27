package com.wurmonline.client.renderer.gui;

import com.wurmonline.client.game.inventory.InventoryMetaItem;
import java.util.*;

/** Template 128 keeps salinity independently of its temperature. WU accepts
 * either kind as a Water ingredient, but cannot merge the two liquids. */
final class CookWater {
    static final int GRAMS_PER_SALT=10000;
    static final Recipe SALT=saltRecipe();

    // This is a heating reaction in Item, outside the server's recipe list.
    // Keep the output name and icon identical to the salt made by milling.
    private static Recipe saltRecipe() {
        Recipe r=new Recipe((short)(Short.MIN_VALUE+3),"Salt",(byte)0,CookRules.icon("salt"),
                false,false,"","Hot food cooking",new ArrayList<RecipeIngredient>(),new ArrayList<RecipeIngredient>());
        r.getContainers().add(equipment("Cauldron"));
        for (String heater:Arrays.asList("Oven","Campfire","Forge")) r.getCookers().add(equipment(heater));
        return r;
    }

    private static RecipeIngredient equipment(String name) {
        return new RecipeIngredient(name,(byte)0,CookRules.icon(name),(short)-1,false,false,"");
    }

    // Keys here have already had stack counts and temperature tags removed.
    static boolean salty(String key) {
        return "salty water".equals(key) || "salted water".equals(key) || "salt water".equals(key) ||
                "salty boiling water".equals(key) || "salted boiling water".equals(key);
    }
    static boolean water(String key) { return "water".equals(key) || salty(key); }
    static String template(String key) { return salty(key)?"water":key; }
    static String identity(String name) {
        String key=CookRules.withoutHeat(name).toLowerCase(Locale.ROOT);
        return salty(key)?"salty water":key;
    }
    static boolean matches(String requirement,String wanted,String actual,String base) {
        return water(base) && (!salty(wanted) || salty(base)) &&
                (!boiling(requirement) || boiling(actual));
    }
    private static boolean boiling(String name) {
        String text=name.toLowerCase(Locale.ROOT);
        return text.startsWith("boiling ") || text.contains(" boiling water") || text.contains("(boiling)");
    }
    static boolean compatible(InventoryMetaItem liquid,List<InventoryMetaItem> rows) {
        if (liquid==null || !CookRules.hasTemplate(liquid.getType(),"water")) return true;
        String key=identity(liquid.getBaseName());
        if (!water(key)) return true;
        for (InventoryMetaItem row:rows) {
            if (row.getType()!=liquid.getType()) continue;
            String other=identity(row.getBaseName());
            if (water(other) && !key.equals(other)) return false;
        }
        return true;
    }

    // The server leaves ordinary water and one salt item per full 10 kg.
    static boolean finished(CookRecipes recipes,List<InventoryMetaItem> rows) {
        boolean found=false;
        for (InventoryMetaItem item:rows) {
            if (recipes.matchesResult(item)) found=true;
            else if (!CookRules.hasTemplate(item.getType(),"water") ||
                    !"water".equals(identity(item.getBaseName()))) return false;
        }
        return found;
    }
}
