package com.wurmonline.client.renderer.gui;

import com.wurmonline.client.game.inventory.InventoryMetaItem;
import java.util.*;
import java.util.regex.Pattern;

/** ItemBehaviour.Slice up uses action 225 on a loaf (203) and creates slices (1170).
 * The client exposes the same icon for both, and omits "raw" on ordinary slices. */
final class CookBread {
    static final short ICON=505, ACTION=225;
    static final Recipe SLICE=new Recipe((short)(Short.MIN_VALUE+2),"Slice of Bread",(byte)0,ICON,
            false,false,"","Cooking",new ArrayList<RecipeIngredient>(),new ArrayList<RecipeIngredient>());
    private static final String GRAIN="(?:wheat|rye|barley|oat|corn)";
    private static final String BREAD="(?:"+GRAIN+" )?bread(?:, "+GRAIN+")?";
    private static final Pattern LOAF=Pattern.compile("(?i)"+BREAD);
    private static final Pattern SLICE_NAME=Pattern.compile("(?i)(?:raw )?(?:slice of |sliced )"+BREAD);
    private static final Pattern REQUIREMENT=Pattern.compile("(?i)(?:raw )?(?:slice of bread|sliced bread)(?: \\(x\\d+\\+?\\))?(?: / slice of bread)?");

    static boolean requirement(String name) {
        return name!=null && REQUIREMENT.matcher(name).matches();
    }

    static boolean rawSlice(InventoryMetaItem item) {
        return item.getType()==ICON && (item.getAuxData()&15)==0 &&
                SLICE_NAME.matcher(CookIngredientFilter.product(item.getBaseName())).matches();
    }

    static boolean loaf(InventoryMetaItem item) {
        return item.getType()==ICON && LOAF.matcher(CookIngredientFilter.product(item.getBaseName())).matches();
    }

    static int portions(int grams) {
        // The last slice keeps any remainder under the template weight.
        return grams<=0?0:1+(grams-1)/100;
    }
}
