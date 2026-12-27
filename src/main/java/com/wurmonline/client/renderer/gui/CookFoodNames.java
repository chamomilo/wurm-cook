package com.wurmonline.client.renderer.gui;

import com.wurmonline.client.game.inventory.InventoryMetaItem;
import com.wurmonline.client.options.Options;
import com.wurmonline.shared.constants.ItemMaterials;
import com.wurmonline.shared.util.MaterialUtilities;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Keep the native inventory's grouping key separate from the individual item label. */
public final class CookFoodNames {
    private CookFoodNames() {}

    private static final Pattern[] MATERIAL=new Pattern[ItemMaterials.MATERIAL_MEAT_TOUGH+1];
    static {
        for (byte id=0;id<MATERIAL.length;id++) {
            if (!MaterialUtilities.isGrain(id) && id<ItemMaterials.MATERIAL_MEAT_BEAR) continue;
            String word=Pattern.quote(MaterialUtilities.getClientMaterialString(id,true));
            // "rye flour", "green pork curry", "flour, rye" and "flour (rye)".
            MATERIAL[id]=Pattern.compile("(?i)(?<!\\S)"+word+"\\s+|(?:,\\s*"+word+"|\\s+\\("+word+"\\))(?=\\s|$)");
        }
    }

    public static String group(InventoryMetaItem item,String original) {
        String base=item.getBaseName();
        if (base==null || base.isEmpty() || base.charAt(0)=='"') return original;
        String plain=CookRules.withoutHeat(base);
        if (base.equals(plain) || plain.isEmpty() || !CookRules.food(item.getType(),plain)) return original;
        // The native key may already include a rarity or material before the base.
        int at=original.indexOf(base);
        return at<0?original:original.substring(0,at)+plain+original.substring(at+base.length());
    }

    static String ingredientGroup(InventoryMetaItem item) {
        String base=CookIngredientFilter.matchName(item.getBaseName());
        if (MaterialUtilities.isGrain(item.getMaterialId()) && CookProducts.grain(base)==null)
            base=CookIngredientFilter.matchName(CookIngredientFilter.materialName(item));
        return base;
    }

    public static String display(InventoryMetaItem item,String original) {
        byte id=item.getMaterialId();
        if (id<0 || id>=MATERIAL.length || MATERIAL[id]==null) return original;
        String base=item.getBaseName();
        if (base==null || base.isEmpty() || base.charAt(0)=='"') return original;
        Matcher match=MATERIAL[id].matcher(base);
        if (!match.find()) return original;
        String plain=base.substring(0,match.start())+base.substring(match.end());
        if (!CookProducts.materialProduct(item.getType(),plain,MaterialUtilities.isGrain(id))) return original;

        StringBuilder text=new StringBuilder();
        MaterialUtilities.insertRarityDescription(text,item.getRarity());
        if (Options.materialAsSuffix.value()) MaterialUtilities.appendNameWithMaterialSuffix(text,plain,id);
        else MaterialUtilities.appendNameWithMaterial(text,plain,id);
        String custom=item.getCustomName();
        if (custom!=null && !custom.isEmpty()) text.append(" (").append(custom).append(')');
        return text.toString();
    }
}
