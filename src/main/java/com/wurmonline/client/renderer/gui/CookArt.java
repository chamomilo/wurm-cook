package com.wurmonline.client.renderer.gui;

import java.util.*;

/** Semantic keys shared with the approved HTML. Never resolve a renamed item by its custom name. */
final class CookArt {
    static final String KITCHEN_BANNER="wurm-kitchen", BOOK_BANNER="book-of-recipes";
    static final String CATALOG_BOOK="catalog-book", CATALOG_QUILL="catalog-quill";
    static String path(String key) {
        return "org/chamomilo/wurmcook/art/"+key+".png";
    }

    private static final Map<String,String> names=new HashMap<>();
    private static final Map<String,Integer> atlas=new HashMap<>();
    static {
        String[] keys={"meat","mash","cornflour","fat","water","onion","carrot","heart","salt",
                "oven","fire","pot","pan","dish","pie","jug","thyme","potato","raw","corn","stock","fork","knife","stone","gravy"};
        for(int i=0;i<keys.length;i++)atlas.put(keys[i],i);
        add("meat","diced meat","meat fillet","raw meat fillet","fillet of meat");add("mash","mashed potato");add("cornflour","cornflour");
        add("pot","cauldron");add("pan","sauce pan","frying pan");add("dish","pie dish");
        add("pie","cottage pie");add("jug","measuring jug");add("fire","campfire","fireplace");
        add("fork","fork","meat fork");add("stone","grindstone");add("raw","meat","any raw meat","raw meat","any meat");
        add("knife","butchering knife","carving knife","crude knife","sacrificial knife");
        add("potato","raw potato","potato");add("carrot","any veg","any vegetable","any vegetables");
        add("cereal","any cereal");add("fruitcake","fruit cake");add("cakemix","cake mix");
        add("fruit","any fruit");add("nut","any nut");add("petals","rose petals","petals");
        add("tin","cake tin");add("still","still");add("barrel","wine barrel","small barrel","barrel");
        add("bowl","pottery bowl");add("pack","backpack","inventory");add("bag","bag","satchel");
        add("bin","food storage bin");add("bulk","bulk storage bin");add("crate","large crate","small crate");
        add("scrap","wood scrap");add("seed","any seed");add("oliveoil","olive oil");
        add("cornoil","corn oil");add("cottonseedoil","cottonseed oil");add("mayo","mayonnaise");
        add("ricewine","rice wine");add("fermenting","fermenting rice wine");add("unfermented","unfermented rice wine");
        add("cookedrice","cooked rice");add("syrup","maple syrup");add("sap","maple sap");
        add("greenapple","green apple");add("peapod","pea pod");add("rocksalt","rock salt");
        add("butter","butter (cow)","cow butter","bison butter","sheep butter");
        add("cheese","cow cheese","feta cheese","buffalo cheese","any cheese","any raw cheese");
        add("milk","cow milk","sheep milk","bison milk","any milk");
        add("butter","any butter");
        add("chopped","chopped veg");add("mash","mashed veg");
        add("undistilled","undistilled brandy");add("redwine","red wine");add("whitewine","white wine");
        add("chopped","chopped carrot");
        add("press","fruit press");add("drill","wooden spindle","wooden drill");
        for(String key:keys)names.putIfAbsent(key,key);
        for(String key:new String[]{"onion","garlic","carrot","cabbage","pumpkin","lettuce","cucumber","pea","tomato","fennel","ginger","basil","sugar","egg","lemon","wheat","barley","rye","oat","rice","flour","butter","cheese","pastry","ketchup","vinegar","milk","brandy","walnut","spoon","eye","gland","juice","oil","hammer","book"})names.putIfAbsent(key,key);
    }
    private static void add(String key,String... aliases){for(String alias:aliases)names.put(alias,key);}
    static String key(String name) {
        String value=CookDairy.canonical(CookIngredientFilter.product(name).toLowerCase(Locale.ROOT).replace('+',' ').trim());
        String key=names.get(CookWater.template(value));
        if(key!=null)return key;
        value=value.replaceFirst("^(?:rare|supreme|fantastic)\\s+","");
        CookMeat meat=CookMeat.parse(value);
        if(meat!=null)return meat.fillet?"meat":"raw";
        // Let the renderer use the fish icon rather than the generic vegetable fallback.
        if(CookFish.parse(value)!=null)return null;
        value=value.replaceFirst("^(?:raw|cooked|boiled|fried|grilled|roasted|steamed|baked|chopped|diced|ground)\\s+","");
        value=value.replaceFirst("\\s*\\([^)]+\\)$","");
        if(value.endsWith(" fat"))return "fat";
        if(value.endsWith(" heart"))return "heart";
        key=names.get(value);
        if(key!=null)return key;
        if(value.startsWith("any ")) {
            CookIngredientFilter filter=CookIngredientFilter.forName(value);
            if(filter!=null && !filter.group.equals("cream"))return value.contains("cereal")?"cereal":value.contains("herb")?"thyme":"carrot";
        }
        return null;
    }
    static boolean paint(CookPaint p,String name,int x,int y,int side) {
        String key=key(name);
        if(key==null)return false;
        Integer i=atlas.get(key);
        if(i==null) {p.art("inv-"+key,x,y,side,side);return true;}
        boolean food=i<9;int index=food?i:i-9,cols=food?3:4;
        p.cell(food?"food":"objects",x,y,side,index,cols);
        return true;
    }
}
