package com.wurmonline.client.renderer.gui;

import com.wurmonline.client.game.inventory.*;
import com.wurmonline.client.options.Options;
import com.wurmonline.client.resources.WurmCookUrl;
import com.wurmonline.shared.util.MaterialUtilities;
import java.io.*;
import java.util.*;
import static com.wurmonline.shared.constants.ItemMaterials.*;

/** Exercise the InventoryMetaItem bytecode loaded from the packaged mod. */
public final class CookFoodNamesProbe {
    private final InventoryMetaWindowView view=new InventoryMetaWindowManager().getPlayerInventory();
    private final InventoryMetaWindowControl inv=(InventoryMetaWindowControl)view;
    private long next=100;

    private static void equal(Object expected,Object actual) {
        if (!expected.equals(actual)) throw new AssertionError("Expected ["+expected+"], got ["+actual+"]");
    }

    private InventoryMetaItem add(int icon,String base,byte material,String expected) {
        inv.addItem(++next,-1,(short)icon,base,"","",material,75,0,1,0,(short)-1,1,1,1,
                (short)0,(byte)0,(byte)0,(byte)0);
        InventoryMetaItem item=view.getItem(next);
        equal(base,item.getBaseName());
        equal(material,item.getMaterialId());
        equal(expected,item.getDisplayName());
        return item;
    }

    private void temperatureGroups(boolean suffix) {
        InventoryMetaItem flour=add(642,"rye flour",MATERIAL_RYE,suffix?"flour, rye":"rye flour");
        for (String temp:Arrays.asList("warm","very warm","hot","searing hot","boiling","glowing","frozen")) {
            String tag=" ("+temp+")";
            InventoryMetaItem heated=add(642,"rye flour"+tag,MATERIAL_RYE,
                    suffix?"flour"+tag+", rye":"rye flour"+tag);
            equal(flour.getGroupName(),heated.getGroupName());
            equal("rye flour",CookFoodNames.ingredientGroup(heated));
            equal(CookChoices.productKey(flour),CookChoices.productKey(heated));
            inv.updateItemName(next,temp+" rye flour");
            equal("rye flour",heated.getGroupName());
            inv.updateItemName(next,"rye flour");
            equal(flour.getGroupName(),heated.getGroupName());
            equal(flour.getDisplayName(),heated.getDisplayName());
        }
        equal("rye flour",add(642,"rye flour (glowing)",(byte)0,"rye flour (glowing)").getGroupName());
        equal("barley flour",add(642,"barley flour (hot)",MATERIAL_BARLEY,
                suffix?"flour (hot), barley":"barley flour (hot)").getGroupName());
        equal("flour",add(642,"flour (hot)",MATERIAL_RYE,
                suffix?"flour (hot), rye":"rye flour (hot)").getGroupName());
        equal("chopped pumpkin",add(501,"chopped pumpkin (hot)",(byte)0,"chopped pumpkin (hot)").getGroupName());
        equal("gravy",add(568,"gravy (boiling)",(byte)0,"gravy (boiling)").getGroupName());
        equal("hot chocolate",add(624,"hot chocolate (warm)",(byte)0,"hot chocolate (warm)").getGroupName());
        equal("knife (glowing)",add(940,"knife (glowing)",(byte)0,"knife (glowing)").getGroupName());
        equal("red dye (warm)",add(582,"red dye (warm)",(byte)0,"red dye (warm)").getGroupName());
        InventoryMetaItem meat=add(503,"diced meat",MATERIAL_MEAT_PORK,suffix?"diced meat, pork":"pork diced meat");
        meat.setRarity((byte)1);
        String group=meat.getGroupName();
        inv.updateItemCustomName(next,"warm");
        inv.updateItemName(next,"glowing diced meat");
        equal(group,meat.getGroupName());
        inv.updateItemName(next,"diced meat (frozen)");
        equal(group,meat.getGroupName());
        equal("warm",meat.getCustomName());
        System.out.println("PASS: temperature-independent food groups, individual heat labels, cooling, materials and preparation, suffix="+suffix);
    }

    private void run(boolean suffix) throws IOException {
        Options.materialAsSuffix.set(suffix);
        temperatureGroups(suffix);
        Map<String,Integer> groups=new HashMap<>();
        for (int i=0;i<10;i++) {
            String base=i<3?"rye flour":i<5?"barley flour":"flour";
            byte material=i>=3 && i<5?MATERIAL_BARLEY:MATERIAL_RYE;
            String grain=material==MATERIAL_RYE?"rye":"barley";
            InventoryMetaItem item=add(642,base,material,suffix?"flour, "+grain:grain+" flour");
            groups.merge(item.getGroupName(),1,Integer::sum);
        }
        equal(3,groups.size());
        equal(3,groups.get("rye flour"));
        equal(2,groups.get("barley flour"));
        equal(5,groups.get("flour"));

        int rules=0;
        try (BufferedReader in=new BufferedReader(new InputStreamReader(WurmCookUrl.productNames(),"UTF-8"))) {
            for (String line;(line=in.readLine())!=null;) {
                String[] row=line.split("\t");
                boolean grain=row[2].equals("cereal");
                if (!grain && !row[2].equals("meat")) continue;
                short icon=CookRules.icon(row[1]);
                String plain=row[3].replace("*","").replace("  "," ").trim();
                for (byte id=grain?MATERIAL_RYE:MATERIAL_MEAT_BEAR;id<=(grain?MATERIAL_WHEAT:MATERIAL_MEAT_TOUGH);id++) {
                    String word=MaterialUtilities.getClientMaterialString(id,true);
                    String expected=suffix?plain+", "+word:word+" "+plain;
                    add(icon,row[3].replace("*",word),id,expected);
                    add(icon,plain+", "+word,id,expected);
                    add(icon,plain,id,expected);
                }
                rules++;
            }
        }
        if (rules<44) throw new AssertionError("Incomplete material products");
        equal("green pork curry",add(539,"green pork curry",MATERIAL_MEAT_PORK,
                suffix?"green curry, pork":"pork green curry").getGroupName());
        add(503,"raw fillet of beef meat",MATERIAL_MEAT_BEEF,suffix?"raw fillet of meat, beef":"beef raw fillet of meat");
        add(505,"slice of oat bread",MATERIAL_OAT,suffix?"slice of bread, oat":"oat slice of bread");
        add(642,"pile of rye flour",MATERIAL_RYE,suffix?"pile of flour, rye":"pile of rye flour");
        add(642,"flour (rye) (12x) (warm)",MATERIAL_RYE,suffix?"flour (12x) (warm), rye":"rye flour (12x) (warm)");
        add(642,"rye flour",(byte)0,"rye flour");
        add(642,"barley flour",MATERIAL_RYE,suffix?"barley flour, rye":"rye barley flour");
        add(480,"rye",MATERIAL_RYE,"rye");
        add(608,"cooked oatmeal",MATERIAL_OAT,"cooked oatmeal");
        add(241,"rye flour",MATERIAL_RYE,"rye flour");
        add(642,"\"rye flour\"",MATERIAL_RYE,"\"rye flour\"");

        InventoryMetaItem changed=add(642,"flour",(byte)0,"flour");
        inv.updateItemName(next,"rye flour");
        changed.setMaterialId(MATERIAL_RYE);
        changed.setRarity((byte)1);
        inv.updateItemCustomName(next,"wheat flour");
        equal("rare "+(suffix?"flour, rye":"rye flour")+" (wheat flour)",changed.getDisplayName());
        equal("rye flour",changed.getGroupName());
        inv.updateItemType(next,(short)525,"dough, rye");
        equal("rare "+(suffix?"dough, rye":"rye dough")+" (wheat flour)",changed.getDisplayName());
        equal("dough, rye",changed.getGroupName());
        System.out.println("PASS: "+rules+" material recipes, original 3/2/5 groups, item updates, suffix="+suffix);
    }

    public static void main(String[] args) throws IOException {
        boolean old=Options.materialAsSuffix.value();
        try {
            new CookFoodNamesProbe().run(true);
            new CookFoodNamesProbe().run(false);
        } finally { Options.materialAsSuffix.set(old); }
    }
}
