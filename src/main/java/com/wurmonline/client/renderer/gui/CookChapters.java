package com.wurmonline.client.renderer.gui;

import java.util.*;
import java.util.regex.Pattern;

/** Broad navigation groups. Native recipe skills, names and requirements stay unchanged. */
final class CookChapters {
    static final class Row {
        final String key,title;
        final Recipe recipe;
        final int depth,count;
        Row(String key,String title,int depth,int count){this.key=key;this.title=title;this.depth=depth;this.count=count;recipe=null;}
        Row(Recipe recipe,int depth){this.recipe=recipe;this.depth=depth;key=Short.toString(recipe.getRecipeId());title=CookRecipes.title(recipe);count=0;}
    }
    private static final Comparator<Recipe> ORDER=Comparator.comparing((Recipe r)->!r.isFavourite())
            .thenComparing(CookRecipes::title,String.CASE_INSENSITIVE_ORDER).thenComparingInt(Recipe::getRecipeId);
    private static final Map<String,Pattern> WORDS=new HashMap<>();
    private static boolean words(String value,String alternatives) {
        return WORDS.computeIfAbsent(alternatives,a->Pattern.compile("(?i)(?<![a-z])(?:"+a+")(?![a-z])")).matcher(value).find();
    }
    private static String name(Recipe r){return r.getName().trim().toLowerCase(Locale.ROOT);}
    private static boolean prep(Recipe r) {
        String n=name(r);
        if(r==CookWater.SALT || CookPreparations.local(r) || n.equals("meat fillet") || n.equals("fish fillet"))return true;
        if(n.startsWith("raw bacon")||n.equals("bacon")&&(r.getCookers()==null||r.getCookers().isEmpty()))return true;
        if(n.startsWith("chopped ")||n.startsWith("diced ")||n.startsWith("minced "))return true;
        if(Arrays.asList("stock","gravy","mayonnaise","tomato ketchup","coconut","cinnamon","sausage skin","dry pasta","fresh pasta").contains(n))return true;
        return !n.contains(" with ")&&!n.contains(" in ")&&(n.endsWith("sauce")||n.endsWith(" broth"));
    }
    static String chapter(Recipe r) {
        String skill=CookRecipes.skill(r);
        if(skill.equalsIgnoreCase("Hot food cooking")||skill.equalsIgnoreCase("Cooking")||
                skill.equalsIgnoreCase("Butchering")&&prep(r))return "Cooking";
        for(String title:new String[]{"Baking","Beverages","Butchering","Dairy food making","Milling","Other"})
            if(skill.equalsIgnoreCase(title))return title;
        return skill;
    }
    static String section(Recipe r) {
        String chapter=chapter(r),n=name(r);
        if(chapter.equalsIgnoreCase("Cooking")) {
            if(prep(r))return "Prep items";
            if(words(n,"soup|soups|stew|stews|chowder|gulasch|goulash"))return "Soups & stews";
            if(words(n,"ice cream|sorbet|cheesecake|pudding|trifle|jam|jelly|marmalade|candied|dessert|spread"))return "Desserts & preserves";
            return "Main dishes";
        }
        if(chapter.equalsIgnoreCase("Baking")) {
            if(words(n,"sandwich|sandwiches|butty|toast|toasts|burger|hot dog"))return "Sandwiches & toast";
            if(words(n,"pie|pies|tart|tarts|quiche|pizza|pizzas|pasty|pasties|calzone|sausage roll"))return "Pies & pastries";
            if(words(n,"cake|cakes|cheesecake|muffin|muffins|biscuit|biscuits|cookie|cookies|pancake|pancakes|crepe|crepes|donut|donuts|doughnut|waffle|waffles|gateau|trifle|baklava|brownie|brownies|pudding|meringue|shortbread"))return "Cakes & sweets";
            if(words(n,"bread|breads|dough|pastry|batter|bun|buns|roll|rolls|flatbread|scone|scones|crumpet|crumpets"))return "Bread & dough";
            return "Other baking";
        }
        if(chapter.equalsIgnoreCase("Beverages")) {
            if(n.startsWith("unfermented ")||n.equals("wort")||n.startsWith("wort "))return "Unfermented";
            if(n.startsWith("fermenting ")||n.startsWith("fermented ")||n.startsWith("fementing "))return "Fermented";
            if(n.startsWith("undistilled "))return "Undistilled";
            if(n.startsWith("distilled "))return "Distilled";
            if(words(n,"vinegar|oil|juice|tea|coffee|cocktail"))return "Other beverages";
            if(r.getCookers()!=null)for(RecipeIngredient cooker:r.getCookers())
                if(cooker.getName().equalsIgnoreCase("Still"))return "Distilled";
            if(words(n,"brandy|gin|rum|whisky|whiskey|vodka|moonshine|bourbon"))return "Distilled";
            if(words(n,"beer|ale|cider|mead|wine|bitter|stout|porter|lager|pilsner|witbier|hefeweizen|bock"))return "Fermented";
            return "Other beverages";
        }
        // Small chapters keep their recipes directly under the chapter heading.
        return "";
    }
    private static List<String> sectionOrder(String chapter,Set<String> available) {
        List<String> order=new ArrayList<>(chapter.equalsIgnoreCase("Beverages")?
            Arrays.asList("Unfermented","Fermented","Undistilled","Distilled","Other beverages"):
            chapter.equalsIgnoreCase("Cooking")?Arrays.asList("Prep items","Soups & stews","Main dishes","Desserts & preserves"):
            chapter.equalsIgnoreCase("Baking")?Arrays.asList("Bread & dough","Pies & pastries","Cakes & sweets","Sandwiches & toast","Other baking"):
            Collections.<String>emptyList());
        for(String section:available)if(!order.contains(section))order.add(section);
        order.removeIf(s->!available.contains(s));return order;
    }
    static List<Row> rows(CookRecipes recipes,String name,String ingredient,Set<String> opened) {
        Map<String,List<Recipe>> chapters=new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        List<Recipe> favorites=new ArrayList<>();
        boolean searching=!name.trim().isEmpty()||!ingredient.trim().isEmpty();
        for(Recipe r:recipes.sorted) {
            if(!recipes.matches(r,name,ingredient))continue;
            chapters.computeIfAbsent(chapter(r),k->new ArrayList<>()).add(r);
            if(r.isFavourite())favorites.add(r);
        }
        List<Row> result=new ArrayList<>();
        if(!favorites.isEmpty()) {
            result.add(new Row("Favorites","Favorites",0,favorites.size()));
            if(searching||opened.contains("Favorites")){favorites.sort(ORDER);for(Recipe r:favorites)result.add(new Row(r,1));}
        }
        for(Map.Entry<String,List<Recipe>> chapter:chapters.entrySet()) {
            String title=chapter.getKey();List<Recipe> items=chapter.getValue();items.sort(ORDER);
            result.add(new Row(title,title,0,items.size()));
            if(!searching&&!opened.contains(title))continue;
            Map<String,List<Recipe>> sections=new LinkedHashMap<>();
            for(Recipe r:items)sections.computeIfAbsent(section(r),k->new ArrayList<>()).add(r);
            for(String section:sectionOrder(title,sections.keySet())) {
                List<Recipe> group=sections.get(section);
                if(section.isEmpty()){for(Recipe r:group)result.add(new Row(r,1));continue;}
                String key=title+"/"+section;result.add(new Row(key,section,1,group.size()));
                if(searching||opened.contains(key))for(Recipe r:group)result.add(new Row(r,2));
            }
        }
        return result;
    }
}
