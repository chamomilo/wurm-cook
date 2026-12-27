package com.wurmonline.client.renderer.gui;

import com.wurmonline.client.game.inventory.InventoryMetaItem;
import java.util.*;

/** Requirements shared by the two native Fillet preparations and their parent recipes. */
abstract class CookCut {
    static final List<String> STATES=Arrays.asList("raw","fried","grilled","boiled","roasted","steamed","baked","cooked");
    final boolean fillet;
    final int state; // -1 when the recipe accepts any food state

    CookCut(boolean fillet,int state) { this.fillet=fillet;this.state=state; }

    static CookCut parse(String name) {
        CookMeat meat=CookMeat.parse(name);
        return meat!=null?meat:CookFish.parse(name);
    }

    abstract CookCut withDefaults(CookCut other);
    abstract String label(boolean asFillet);
    abstract boolean specific();
    abstract boolean matches(short icon,String base,byte material,byte aux);

    boolean matches(InventoryMetaItem item) {
        return matches(item.getType(),item.getBaseName(),item.getMaterialId(),item.getAuxData());
    }

    static CookCut product(InventoryMetaItem source) {
        CookMeat meat=CookMeat.parse(source.getBaseName());
        return meat!=null?CookMeat.productOf(source,meat.fillet):CookFish.productOf(source);
    }

    static CookCut result(Recipe recipe,InventoryMetaItem source) {
        if(source==null || recipe==CookBread.SLICE)return null;
        if("diced meat".equalsIgnoreCase(recipe.getName()) || "minced meat".equalsIgnoreCase(recipe.getName()))
            return CookMeat.parse(recipe.getName()).withDefaults(CookMeat.productOf(source,false));
        if(CookPreparations.local(recipe) && !CookPreparations.fish(recipe))return CookMeat.filletOf(source);
        if(CookPreparations.fish(recipe) || "chopped fish fillet".equalsIgnoreCase(recipe.getName())) {
            CookFish fish=CookFish.productOf(source);
            if(fish!=null)return fish.asFillet(!CookPreparations.local(recipe));
        }
        return null;
    }
}
