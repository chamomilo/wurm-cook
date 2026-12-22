package com.wurmonline.client.renderer.gui;

import com.wurmonline.client.game.inventory.InventoryMetaItem;
import java.util.Locale;

/** Recipe 785 substitutes the meat material, 786 the vegetable template.
 * The casing and several unrelated foods also have icon 695. */
final class CookSausage {
    private static final CookIngredientFilter VEGETABLES=CookIngredientFilter.forName("Any veg");

    static boolean recipe(Recipe r) {
        return "Meat sausage".equalsIgnoreCase(r.getName()) || "Veg sausage".equalsIgnoreCase(r.getName());
    }

    private static String kind(InventoryMetaItem item) {
        if(item.getType()!=695 || item.isUnfinished())return null;
        String base=CookIngredientFilter.product(item.getBaseName()).toLowerCase(Locale.ROOT);
        if(base.equals("sausage") || base.equals("tall tail sausage"))return base;
        if(!base.endsWith(" sausage"))return null;
        String filling=base.substring(0,base.length()-" sausage".length());
        if("meat".equals(filling) || CookMeat.species(filling))return "meat sausage";
        if("veg".equals(filling) || VEGETABLES.matches(filling))return "veg sausage";
        return null;
    }

    static boolean result(Recipe r,InventoryMetaItem item) {
        return item.getType()==r.getIcon() && r.getName().equalsIgnoreCase(kind(item));
    }

    static boolean ingredient(InventoryMetaItem item) { return kind(item)!=null; }

    // TempStates.checkForChange consumes the skin (1236) and inserts the
    // finished product into its parent. Count actual contents, not actions.
    static int inHeater(CookRecipes recipes,CookTargets targets,long heater) {
        if(!recipe(recipes.current()))return 0;
        int count=0;
        for(InventoryMetaItem item:targets.inventory(heater))if(recipes.matchesResult(item))count++;
        return count;
    }
}
