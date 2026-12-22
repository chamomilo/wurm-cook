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
        return r!=null && r.getRecipeId() < -1 && !CookPreparations.local(r);
    }
    private static final class Card {
        final Recipe recipe;
        final List<String[]> rows=new ArrayList<>();
        List<Line> lines;
        Card(String[] fields) {
            recipe=new Recipe(key(fields[1]),fields[2],(byte)0,CookRules.icon(fields[2]),false,false,"",fields[3],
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
                } else {
                    card.rows.add(fields);
                    if(fields[0].equals("Cooker"))
                        card.recipe.getCookers().add(new RecipeIngredient(fields[2],(byte)0,CookRules.icon(fields[2]),(short)-1,false,false,""));
                }
            }
        } catch(IOException ex) { throw new IllegalStateException("Danky cookbook",ex); }
        catalog.add(CookBread.SLICE);
    }

    Recipe lookup(short id) {
        Card card=cards.get(id);
        return card==null?null:card.recipe;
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
                if(name.matches("(?i)any (raw )?diced meat"))link=lookup((short)-510);
                if(name.matches("(?i)any (raw )?minced meat"))link=lookup((short)-515);
            }
            if(reference(link) && cards.get(link.getRecipeId()).rows.isEmpty())link=null;
            if(link==null && zone==Zone.INGREDIENT) {
                link=CookPreparations.ingredient(name,known);
                if(link!=null)usesPreparation=true;
            }
            short icon=CookRules.icon(name);
            Line line=new Line(role,name,zone,icon,link,icon==0 && zone==Zone.INGREDIENT &&
                    CookCut.parse(name)==null && CookIngredientFilter.forName(name)==null ?
                    item->CookIngredientFilter.sameProduct(name,item):null);
            line.ratio=Integer.parseInt(row[4]);
            line.pieces=Integer.parseInt(row[5]);
            if(line.alternatives())line.group=groups.computeIfAbsent(role+row[1],g->groups.size());
            lines.add(line);
        }
        // A newly learned server preparation can replace a local one at refresh.
        if(!usesPreparation)card.lines=lines;
        return lines;
    }
}
