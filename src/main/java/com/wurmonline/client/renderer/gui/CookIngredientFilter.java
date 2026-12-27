package com.wurmonline.client.renderer.gui;

import com.wurmonline.client.resources.WurmCookUrl;
import java.io.*;
import java.util.*;

/** Match the recipe requirement against the real item name, never a custom label. */
final class CookIngredientFilter {
    private static final Properties GROUPS=new Properties();
    private static final Map<String,CookIngredientFilter> PREPARED=new HashMap<>();
    private static final Set<String> COOKED=new HashSet<>(Arrays.asList(
            "cooked","boiled","fried","grilled","roasted","steamed","baked","fire roasted"));
    static {
        try (InputStream in=WurmCookUrl.ingredientGroups()) { GROUPS.load(in); }
        catch (IOException e) { throw new IllegalStateException("Ingredient groups",e); }
        for (String group:Arrays.asList("veg","herb","mushroom")) preparation("chopped",group);
        for (String state:COOKED) preparation(state,"veg");
        preparation("mashed","veg");
        preparation("pickled","veg");
        preparation("ground","spice");
    }

    private final Set<String> matches=new HashSet<>();
    final String hint,group,food,state;
    private final boolean raw,fillet;

    private static void preparation(String state,String group) {
        PREPARED.put(state+" "+group,new CookIngredientFilter(group,null,!"cooked".equals(state),false,state));
    }

    static String[] groupNames(String group) { return GROUPS.getProperty(group).split(","); }
    static String[] fishNames() { return groupNames("fish"); }

    // Cooking a group produces a named ingredient (for example fried carrot).
    static CookIngredientFilter prepared(String recipe) {
        return PREPARED.get(recipe.toLowerCase(Locale.ROOT));
    }

    // Narrow only a member of this category. A generic label such as "raw any veg"
    // leaves it open, while "any onion" and "raw+mashed onion" both bind onion.
    CookIngredientFilter narrow(String label) {
        String base=product(label).toLowerCase(Locale.ROOT).replaceFirst("\\s*\\(x\\d+\\+?\\)$","")
                .replace('+',' ').replaceFirst("^(?:(?:any|raw)\\s+)+","");
        if (!state.isEmpty() && base.startsWith(state+" ")) base=base.substring(state.length()+1);
        for (String option:GROUPS.getProperty(group).split(","))
            if (option.equalsIgnoreCase(base)) return new CookIngredientFilter(group,base,raw,fillet,state);
        return this;
    }

    String label() {
        String prefix=state.isEmpty() && raw?"raw":state;
        return prefix.isEmpty()?food:prefix+" "+food;
    }

    String preparationTitle() {
        return CookRecipes.equipmentTitle(state+" "+(food==null?group:food));
    }

    static CookIngredientFilter prepared(String recipe,String source) {
        CookIngredientFilter filter=prepared(recipe);
        if (source==null) return filter;
        if (filter!=null) return filter.narrow(source);
        // Some labels give only the operation, e.g. "Any Carrot / Mashed".
        // Bind a short preparation only to a concrete member of its food group.
        String method=recipe.substring(recipe.lastIndexOf('/')+1).trim().toLowerCase(Locale.ROOT);
        if (method.equals("chipped")) method="chopped";
        if (!method.equals("chopped") && !method.equals("mashed") && !method.equals("ground")) return null;
        for (CookIngredientFilter candidate:PREPARED.values()) if (method.equals(candidate.state)) {
            CookIngredientFilter narrowed=candidate.narrow(source);
            if (narrowed.food!=null) return narrowed;
        }
        return null;
    }

    static CookIngredientFilter forName(String name) {
        if (CookTargets.blank(name)) return null;
        String base=name.toLowerCase(Locale.ROOT);
        int slash=base.indexOf(" / ");
        CookIngredientFilter result=prepared(slash<0?base:base.substring(slash+3));
        if (result!=null) return slash<0?result:result.narrow(base.substring(0,slash));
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
        return new CookIngredientFilter(group,null,raw,fillet,String.join(" ",words));
    }

    private CookIngredientFilter(String group,String food,boolean raw,boolean fillet,String state) {
        this.group=group;
        this.food=food;
        this.raw=raw;
        this.fillet=fillet;
        this.state=state;
        String[] options=food==null?GROUPS.getProperty(group).split(","):new String[]{food};
        StringBuilder text=new StringBuilder();
        int width=0;
        for (String option:options) {
            String title=fillet?option+" fillet":CookDairy.title(option);
            if (group.equals("cream") && !state.isEmpty()) title=CookDairy.title(state+" "+option);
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
        if ("fire roasted".equals(state)) matches.add("roasted "+key);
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
    // The server can update the temperature without changing the product.
    // Keep material and preparation qualifiers, even when they are in parentheses.
    static String matchName(String name) {
        return uncounted(CookRules.withoutHeat(name));
    }
    static String product(String name) {
        String value=name==null?"":matchName(PILE.matcher(name).replaceFirst("").trim());
        return value.indexOf(',')<0 && !value.endsWith(")")?value:
                GRAIN_SUFFIX.matcher(value).replaceFirst("$2 $1");
    }
    private static final java.util.regex.Pattern GRAIN_SUFFIX=java.util.regex.Pattern.compile(
            "(?i)^(.+?)(?:\\s*,\\s*| \\()(barley|wheat|rye|oat)\\)?$");

    static String materialName(com.wurmonline.client.game.inventory.InventoryMetaItem item) {
        String base=item.getBaseName();
        if (!com.wurmonline.shared.util.MaterialUtilities.isGrain(item.getMaterialId())) return base;
        StringBuilder text=new StringBuilder();
        com.wurmonline.shared.util.MaterialUtilities.appendNameWithMaterial(text,base,item.getMaterialId());
        return text.toString();
    }
    static boolean sameProduct(String requirement,com.wurmonline.client.game.inventory.InventoryMetaItem item) {
        return CookProducts.ingredient(requirement,item);
    }

    boolean matches(String name) {
        if (name==null) return false;
        String base=CookDairy.canonical(product(name).toLowerCase(Locale.ROOT).replace('+',' '));
        return matches.contains(base) || food==null && state.isEmpty() && !raw &&
                CookProducts.groupMember(group,base);
    }
}
