package com.wurmonline.client.renderer.gui;

import java.util.*;

/** The three milks share one material ID. WU distinguishes them by template
 * and names fresh milk after the animal (for example "Brown cow milk"). */
enum CookDairy {
    COW_MILK(0,null,"Cow Milk","milk","brown cow milk"),
    SHEEP_MILK(0,null,"Sheep Milk","sheep milk"),
    BISON_MILK(0,null,"Bison Milk","bison milk","buffalo milk"),
    COW_CHEESE(566,COW_MILK,"Cow Cheese","cheese"),
    FETA(567,SHEEP_MILK,"Feta Cheese","feta cheese","sheep cheese"),
    BUFFALO(568,BISON_MILK,"Buffalo Cheese","buffalo cheese","bison cheese"),
    COW_BUTTER(578,COW_MILK,"Cow Butter","butter"),
    SHEEP_BUTTER(579,SHEEP_MILK,"Sheep Butter","sheep butter"),
    BISON_BUTTER(580,BISON_MILK,"Bison Butter","bison butter","buffalo butter"),
    COW_CREAM(577,COW_MILK,"Cow Cream","cream"),
    SHEEP_CREAM(581,SHEEP_MILK,"Sheep Cream","sheep cream"),
    BISON_CREAM(583,BISON_MILK,"Bison Cream","bison cream","buffalo cream"),
    WHIPPED_COW(582,COW_CREAM,"Whipped Cow Cream","whipped cream","cow whipped cream"),
    WHIPPED_SHEEP(584,SHEEP_CREAM,"Whipped Sheep Cream","whipped sheep cream","sheep whipped cream"),
    WHIPPED_BISON(585,BISON_CREAM,"Whipped Bison Cream","whipped bison cream","bison whipped cream","whipped buffalo cream"),
    CLOTTED_COW(1078,COW_CREAM,"Clotted Cow Cream","clotted cream","cow clotted cream"),
    CLOTTED_SHEEP(1079,SHEEP_CREAM,"Clotted Sheep Cream","clotted sheep cream","sheep clotted cream"),
    CLOTTED_BISON(1080,BISON_CREAM,"Clotted Bison Cream","clotted bison cream","bison clotted cream","clotted buffalo cream");

    final short recipe;
    final CookDairy input;
    final String title,base;
    private final String[] aliases;
    CookDairy(int recipe,CookDairy input,String title,String base,String... aliases) {
        this.recipe=(short)recipe;
        this.input=input;
        this.title=title;
        this.base=base;
        this.aliases=aliases;
    }

    private static final Map<String,CookDairy> NAMES=new HashMap<>();
    static {
        for (CookDairy product:values()) {
            NAMES.put(product.base,product);
            add(product.title.toLowerCase(Locale.ROOT),product);
            for (String alias:product.aliases) add(alias,product);
        }
    }
    private static void add(String name,CookDairy product) {
        NAMES.put(name,product);
        String state=name.startsWith("whipped ")?"whipped ":name.startsWith("clotted ")?"clotted ":"";
        int split=name.indexOf(' ',state.length());
        if (name.startsWith("brown cow ")) split="brown cow".length();
        String food=state+name.substring(split+1),animal=name.substring(state.length(),split);
        NAMES.put(food+" ("+animal+")",product);
        NAMES.put(food+", "+animal,product);
    }

    static CookDairy find(String name) {
        return name==null?null:NAMES.get(name.toLowerCase(Locale.ROOT));
    }
    static String title(String name) {
        CookDairy product=find(name);
        return product==null?name:product.title;
    }

    // WU recipes 578–580 use the 250 g butter template with 75% loss.
    // Only the matching milk target of a standard butter recipe has this cost.
    static int butterMilkGrams(Recipe recipe,String milk) {
        CookDairy product=find(recipe.getName());
        if (product!=COW_BUTTER && product!=SHEEP_BUTTER && product!=BISON_BUTTER) return 0;
        return Math.abs(recipe.getRecipeId())==product.recipe && find(milk)==product.input?1000:0;
    }

    // Product matching uses the server template spelling, including for
    // dishes that substitute the real ingredient in a name like "cheese toast".
    static String canonical(String key) {
        CookDairy product=NAMES.get(key);
        if (product!=null) return product.base;
        if (key.startsWith("raw ") && (product=NAMES.get(key.substring(4)))!=null) return "raw "+product.base;
        return key;
    }

    // The native book can repeat a shared template instead of the real
    // source. Only narrow that template on its own dairy preparation.
    static String inputName(Recipe parent,String name) {
        if (!"cream".equalsIgnoreCase(name) && !"milk".equalsIgnoreCase(name)) return name;
        CookDairy output=find(parent.getName());
        if (output==null || output.input==null || !output.input.base.endsWith(name.toLowerCase(Locale.ROOT))) return name;
        return output.input.title;
    }

    static boolean sharedTemplate(String name) {
        return "butter".equalsIgnoreCase(name) || "cream".equalsIgnoreCase(name) ||
                "whipped cream".equalsIgnoreCase(name) || "clotted cream".equalsIgnoreCase(name);
    }

    static String nativeName(String label,String child,Recipe link,boolean multiple) {
        if (find(label)!=null) return link==null && sharedTemplate(label)?child:label;
        if (link!=null && find(link.getName())!=null && label!=null && label.regionMatches(true,0,"any ",0,4))
            return multiple?title(link.getName()):label;
        return null;
    }

    static String ingredient(String name,Recipe link) {
        if (name==null) return null;
        String key=name.toLowerCase(Locale.ROOT);
        if (key.equals("any milk") || key.equals("any cheese") || key.equals("any butter") || key.equals("any cream"))
            return CookRecipes.equipmentTitle(key);
        // Unlike the distinct cheese templates, butter and cream share their
        // template across species. A recipe link can specify the exact kind.
        if (sharedTemplate(key)) {
            CookDairy linked=link==null?null:find(link.getName());
            return linked==null?"Any "+CookRecipes.equipmentTitle(key):linked.title;
        }
        return title(name);
    }
}
