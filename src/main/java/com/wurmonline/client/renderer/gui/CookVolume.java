package com.wurmonline.client.renderer.gui;

import com.wurmonline.client.game.inventory.InventoryMetaItem;
import com.wurmonline.client.resources.WurmCookUrl;
import java.io.*;
import java.util.*;

/** WU Item.getUsedVolume counts liquids in grams and ordinary solids by their dimensions. */
final class CookVolume {
    private static final Map<Short,Map<String,CookVolume>> FOODS=new HashMap<>();
    private final int x,y,z,combineWeight;

    static {
        try (BufferedReader in=new BufferedReader(new InputStreamReader(WurmCookUrl.foodSizes(),"UTF-8"))) {
            for (String line;(line=in.readLine())!=null;) {
                String[] fields=line.split("\t");
                FOODS.computeIfAbsent(Short.parseShort(fields[0]),k->new HashMap<>())
                        .put(fields[1],new CookVolume(fields));
            }
        } catch (IOException e) { throw new IllegalStateException("Food dimensions",e); }
    }

    private CookVolume(String[] fields) {
        x=Integer.parseInt(fields[2]);
        y=Integer.parseInt(fields[3]);
        z=Integer.parseInt(fields[4]);
        combineWeight=Integer.parseInt(fields[5]);
    }

    private int volume(int grams) {
        if (combineWeight==0 || grams==combineWeight) return x*y*z;
        // DbItem.setWeight scales each axis separately for ITEM_TYPE_COMBINE.
        double scale=Math.min(4,Math.pow(grams,1.0/3)/Math.pow(combineWeight,1.0/3));
        return Math.max(1,(int)(x*scale))*Math.max(1,(int)(y*scale))*Math.max(1,(int)(z*scale));
    }

    static int occupied(InventoryMetaItem item) {
        int grams=Math.max(0,CookJug.grams(item));
        Map<String,CookVolume> foods=FOODS.get(item.getType());
        if (foods==null || CookRules.liquid(item.getType(),item.getBaseName())) return grams;
        // Match the longest template name on this icon. Preparation, grain and
        // animal prefixes can change while the underlying item keeps its size.
        String name=CookIngredientFilter.product(item.getBaseName()).toLowerCase(Locale.ROOT);
        int comma=name.indexOf(',');
        if (comma>=0) name=name.substring(0,comma).trim();
        if (item.getType()==CookFish.FILLET && CookFish.parse(name)!=null) name="fish fillet";
        while (true) {
            CookVolume size=foods.get(name);
            if (size!=null) return size.volume(grams);
            int space=name.indexOf(' ');
            if (space<0) return grams; // Unknown or server-specific item.
            name=name.substring(space+1);
        }
    }
}
