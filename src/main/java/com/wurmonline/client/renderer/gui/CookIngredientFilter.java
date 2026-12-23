package com.wurmonline.client.renderer.gui;

import com.wurmonline.client.resources.WurmCookUrl;
import java.io.*;
import java.util.*;

/** Match the recipe requirement against the real item name, never a custom label. */
final class CookIngredientFilter {
    private static final Properties GROUPS=new Properties();
    private static final Map<String,CookIngredientFilter> CHOPPED=new HashMap<>();
    private static final Set<String> COOKED=new HashSet<>(Arrays.asList(
            "cooked","boiled","fried","grilled","roasted","steamed","baked","fire roasted"));
    static {
        try (InputStream in=WurmCookUrl.ingredientGroups()) { GROUPS.load(in); }
        catch (IOException e) { throw new IllegalStateException("Ingredient groups",e); }
        for (String group:Arrays.asList("veg","herb","mushroom"))
            CHOPPED.put("chopped "+group,new CookIngredientFilter(GROUPS.getProperty(group).split(","),true,false,"chopped"));
    }

    private final Set<String> matches=new HashSet<>();
    final String hint;

    static String[] fishNames() { return GROUPS.getProperty("fish").split(","); }

    // Cooking a group produces a named ingredient (for example fried carrot).
    static CookIngredientFilter prepared(String recipe) {
        String name=recipe.toLowerCase(Locale.ROOT);
        if (CHOPPED.containsKey(name)) return CHOPPED.get(name);
        int split=name.lastIndexOf(' ');
        if (split<0) return null;
        String state=name.substring(0,split), group=name.substring(split+1);
        if (!("veg".equals(group) && (COOKED.contains(state) || "mashed".equals(state) || "pickled".equals(state))
                || "ground spice".equals(name))) return null;
        return new CookIngredientFilter(GROUPS.getProperty(group).split(","),true,false,state);
    }

    // The book names a group, but the result keeps the actual ingredient's
    // name and icon. For an action, narrow the group to the unit on the knife.
    static CookIngredientFilter chopped(String recipe,String source) {
        CookIngredientFilter group=CHOPPED.get(recipe.toLowerCase(Locale.ROOT));
        if (group==null || source==null) return group;
        String food=product(source).replace('+',' ').replaceFirst("(?i)^raw ","");
        return new CookIngredientFilter(new String[]{food},true,false,"chopped");
    }

    static CookIngredientFilter forName(String name) {
        if (CookTargets.blank(name)) return null;
        String base=name.toLowerCase(Locale.ROOT);
        // A linked vegetable preparation specifies the state, even when its
        // parent label is just "any veg". Whole raw vegetables are distinct.
        if (base.equals("chopped veg") || base.endsWith(" / chopped veg")) return CHOPPED.get("chopped veg");
        if (base.equals("mashed veg") || base.endsWith(" / mashed veg")) base="raw mashed any veg";
        if (!base.contains("any ")) return null;
        // The native book can join preparation states with + and append a portion count.
        base=base.split(" / ",2)[0].trim().replaceFirst("\\s*\\(x\\d+\\+?\\)$","").replace('+',' ');
        List<String> words=new ArrayList<>(Arrays.asList(base.replace(',',' ').split("\\s+")));
        if (!words.removeAll(Collections.singleton("any")) || words.contains("meat")) return null;
        boolean raw=words.remove("raw"),fillet=words.remove("fillet");
        if (words.isEmpty()) return null;
        String group=words.remove(words.size()-1);
        if (group.equals("vegetable") || group.equals("vegetables")) group="veg";
        if (!GROUPS.containsKey(group) || fillet && !group.equals("fish")) return null;
        return new CookIngredientFilter(GROUPS.getProperty(group).split(","),raw,fillet,String.join(" ",words));
    }

    private CookIngredientFilter(String[] options,boolean raw,boolean fillet,String state) {
        StringBuilder text=new StringBuilder();
        int width=0;
        for (String option:options) {
            String title=fillet?option+" fillet":option;
            if (width!=0) {
                if (width+title.length()>49) { text.append(",\n"); width=0; }
                else { text.append(", "); width+=2; }
            }
            text.append(title);
            width+=title.length();
            String key=option.toLowerCase(Locale.ROOT);
            if (fillet) {
                accept("fillet of "+key,raw,state);
                accept(key+" fish fillet",raw,state);
                accept("fish fillet",raw,state);
                key+=" fillet";
            }
            accept(key,raw,state);
        }
        hint=text.toString();
    }

    private void accept(String key,boolean raw,String state) {
        String value=state.isEmpty()?key:state+" "+key;
        if (!state.equals("cooked")) {
            matches.add(value);
            matches.add("raw "+value);
        }
        if (!raw && (state.isEmpty() || state.equals("cooked"))) {
            for (String method:COOKED) matches.add(method+" "+key);
        }
    }

    // bdew Better Farming changes the server name and mass, not the ingredient.
    // Keep preparation prefixes and never substitute an item's custom label.
    private static final java.util.regex.Pattern PILE=java.util.regex.Pattern.compile(
            "(?i)(?<!\\S)pile\\s+of\\s+(?=\\S)");
    static boolean pile(String name) { return name!=null && PILE.matcher(name).find(); }
    // Some inventory views expose "salt (5x)" as a base name. Others send
    // "salt" and keep the count in customName. Never match a custom label.
    private static final java.util.regex.Pattern COUNT=java.util.regex.Pattern.compile("(?i)\\s+\\(\\d+x\\)$");
    static String uncounted(String name) {
        return name!=null && name.endsWith(")")?COUNT.matcher(name).replaceFirst(""):name;
    }
    static String product(String name) {
        String value=name==null?"":uncounted(PILE.matcher(name).replaceFirst("").trim());
        return value.replaceFirst("(?i)^flour\\s*,\\s*(barley|wheat|rye|oat)$","$1 flour");
    }

    static String materialName(com.wurmonline.client.game.inventory.InventoryMetaItem item) {
        String base=item.getBaseName();
        if (!com.wurmonline.shared.util.MaterialUtilities.isGrain(item.getMaterialId())) return base;
        StringBuilder text=new StringBuilder();
        com.wurmonline.shared.util.MaterialUtilities.appendNameWithMaterial(text,base,item.getMaterialId());
        return text.toString();
    }
    static boolean sameProduct(String requirement,com.wurmonline.client.game.inventory.InventoryMetaItem item) {
        String name=product(requirement);
        // The cow milk recipe produces plain butter. Other varieties keep their prefix.
        if ("butter (cow)".equalsIgnoreCase(name) && ("butter".equalsIgnoreCase(item.getBaseName()) ||
                "cow butter".equalsIgnoreCase(item.getBaseName()))) return true;
        return name.equalsIgnoreCase(product(item.getBaseName())) || name.equalsIgnoreCase(product(materialName(item)));
    }

    boolean matches(String name) {
        return name!=null && matches.contains(product(name).toLowerCase(Locale.ROOT).replace('+',' '));
    }
}
