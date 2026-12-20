package com.wurmonline.client.renderer.gui;

import com.wurmonline.client.resources.WurmCookUrl;
import java.io.*;
import java.util.*;

/** Match the recipe requirement against the real item name, never a custom label. */
final class CookIngredientFilter {
    private static final Properties GROUPS=new Properties();
    private static final Set<String> COOKED=new HashSet<>(Arrays.asList(
            "cooked","boiled","fried","grilled","roasted","steamed","baked","fire roasted"));
    static {
        try (InputStream in=WurmCookUrl.ingredientGroups()) { GROUPS.load(in); }
        catch (IOException e) { throw new IllegalStateException("Ingredient groups",e); }
    }

    private final Set<String> matches=new HashSet<>();
    final String hint;

    static CookIngredientFilter forName(String name) {
        if (CookTargets.blank(name)) return null;
        String base=name.toLowerCase(Locale.ROOT);
        if (!base.contains("any ")) return null;
        // The native book can join preparation states with + and append a portion count.
        base=base.split(" / ",2)[0].trim().replaceFirst("\\s*\\(x\\d+\\+?\\)$","").replace('+',' ');
        List<String> words=new ArrayList<>(Arrays.asList(base.replace(',',' ').split("\\s+")));
        if (!words.remove("any") || words.contains("meat")) return null;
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
    static String product(String name) {
        return name==null?"":PILE.matcher(name).replaceFirst("").trim();
    }

    boolean matches(String name) {
        return name!=null && matches.contains(product(name).toLowerCase(Locale.ROOT).replace('+',' '));
    }
}
