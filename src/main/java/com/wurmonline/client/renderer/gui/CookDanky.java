package com.wurmonline.client.renderer.gui;

import com.wurmonline.client.resources.WurmCookUrl;
import java.io.*;
import java.util.*;
import static com.wurmonline.client.renderer.gui.CookRecipes.*;

/** Separate, read-only reference. Its keys are never native recipe or action IDs. */
final class CookDanky {
    private static short key(String source) {
        return (short)(-Integer.parseInt(source.substring(3))-(source.startsWith("SK-")?10000:0));
    }
    static boolean reference(Recipe r) {
        return r!=null && r.getRecipeId() < -1 && r!=CookWater.SALT && !CookPreparations.local(r);
    }
    private static final class Card {
        final Recipe recipe;
        final List<String[]> rows=new ArrayList<>();
        List<Line> lines;
        Card(String[] fields) {
            recipe=new Recipe(key(fields[1]),fields[2],(byte)0,CookProducts.icon(fields[2]),false,false,"",fields[3],
                    new ArrayList<RecipeIngredient>(),new ArrayList<RecipeIngredient>());
        }
    }
    private final Map<Short,Card> cards=new LinkedHashMap<>();
    final List<Recipe> catalog=new ArrayList<>();

    CookDanky() {
        try(BufferedReader in=new BufferedReader(new InputStreamReader(WurmCookUrl.danky(),"UTF-8"))) {
            Card card=null;
            for(String row;(row=in.readLine())!=null;) {
                String[] fields=row.split("\\t",-1);
                if(fields[0].equals("Recipe")) {
                    card=new Card(fields);
                    cards.put(card.recipe.getRecipeId(),card);
                    catalog.add(card.recipe);
                } else if (fields[0].equals("Hand")) {
                    card.recipe.setActive(new RecipeIngredientGroup(fields[2],CookRules.icon("hand")));
                } else {
                    card.rows.add(fields);
                    if(fields[0].equals("Cooker"))
                        card.recipe.getCookers().add(new RecipeIngredient(fields[2],(byte)0,CookRules.icon(fields[2]),(short)-1,false,false,""));
                }
            }
        } catch(IOException ex) { throw new IllegalStateException("Danky cookbook",ex); }
        catalog.add(CookBread.SLICE);
        catalog.add(CookWater.SALT);
    }

    Recipe lookup(short id) {
        Card card=cards.get(id);
        return card==null?null:card.recipe;
    }

    // The reference flattens preparation links into a single name. Only expand
    // plain WU vegetable slots. Onion Rings explicitly requires pstate=none.
    private boolean vegetableChoices(Recipe recipe,Line input,List<Line> lines,int group) {
        boolean target="Target".equals(input.role) && (recipe.getRecipeId()==-505 || recipe.getRecipeId()==-556);
        if (recipe.getRecipeId()<=-10000 || recipe.getRecipeId()==-888 || input.link!=null ||
                input.pieces!=1 || input.ratio!=0 || !(target || "Mandatory".equals(input.role) || "Optional".equals(input.role)))
            return false;
        // Roasted, fried and fire roasted veg allow preparation. Other WU
        // cards with the same "Any Raw Veg" caption require whole vegetables.
        if ("Any Raw Veg".equalsIgnoreCase(input.name)) {
            if (recipe.getRecipeId() < -736 || recipe.getRecipeId() > -734) return false;
        } else if (!target && !VEGETABLES.contains(input.name.toLowerCase(Locale.ROOT))) return false;
        String role=input.optional()?"Zero or one":"One of";
        List<Line> options=new ArrayList<>(2);
        for (short id:new short[]{-520,-521}) {
            Recipe link=lookup(id);
            CookIngredientFilter filter=CookIngredientFilter.prepared(link.getName(),input.name);
            Line option=Line.preparation(role,input.icon,link,filter);
            option.group=group;
            option.choiceName=input.name;
            options.add(option);
        }
        if (target) lines.add(Line.preparationTarget(options));
        else lines.addAll(options);
        return true;
    }

    private static final Set<String> VEGETABLES=new HashSet<>();
    static {
        for (String food:CookIngredientFilter.groupNames("veg")) VEGETABLES.add(food.toLowerCase(Locale.ROOT));
    }

    List<Line> describe(Recipe recipe,Map<Short,Recipe> known) {
        Card card=cards.get(recipe.getRecipeId());
        if(card.lines!=null)return card.lines;
        List<Line> lines=new ArrayList<>();
        boolean usesPreparation=false;
        Map<String,Integer> groups=new HashMap<>();
        for(String[] row:card.rows) {
            String role=row[0],name=row[2];
            // WU-0546 creates the skin from a bladder. Only the heat recipes consume it.
            if(recipe.getRecipeId()==-546 && "Container".equals(role))continue;
            Zone zone="Cooker".equals(role)?Zone.COOKER:"Container".equals(role)?Zone.CONTAINER:
                    "Tool".equals(role)?Zone.TOOL:Zone.INGREDIENT;
            Recipe link=row[3].isEmpty()?null:lookup(key(row[3]));
            if(link==null && zone==Zone.INGREDIENT) {
                CookDairy dairy=CookDairy.find(CookDairy.ingredient(name,null));
                if(dairy!=null && dairy.recipe!=0)link=lookup((short)-dairy.recipe);
                if(name.matches("(?i)any (raw )?diced meat"))link=lookup((short)-510);
                if(name.matches("(?i)any (raw )?minced meat"))link=lookup((short)-515);
            }
            if(reference(link) && cards.get(link.getRecipeId()).rows.isEmpty())link=null;
            if(link==null && zone==Zone.INGREDIENT) {
                link=CookPreparations.ingredient(name,known);
                if(link!=null)usesPreparation=true;
            }
            short icon=zone==Zone.INGREDIENT?CookProducts.icon(name):CookRules.icon(name);
            Line line=new Line(role,name,zone,icon,link,icon==0 && zone==Zone.INGREDIENT &&
                    CookCut.parse(name)==null && CookIngredientFilter.forName(name)==null ?
                    item->CookIngredientFilter.sameProduct(name,item):null);
            line.ratio=Integer.parseInt(row[4]);
            line.pieces=Integer.parseInt(row[5]);
            // Reference group numbers are local to each role. Preparation pairs
            // need distinct slots even if the same two recipe IDs recur.
            if (vegetableChoices(recipe,line,lines,card.rows.size()+lines.size())) continue;
            if(line.alternatives())line.group=groups.computeIfAbsent(role+row[1],g->groups.size());
            lines.add(line);
        }
        // A newly learned server preparation can replace a local one at refresh.
        if(!usesPreparation)card.lines=lines;
        return lines;
    }
}
