package com.wurmonline.client.renderer.gui;

import com.wurmonline.client.game.inventory.InventoryMetaItem;
import java.util.*;

/** One working recipe. Only confirmed inventory changes advance a distribution. */
final class CookStation {
    private final CookRecipes recipes;
    private final CookTargets targets;
    int potIndex=-1, heaterIndex=-1, ingredient=-1;
    boolean distribute;
    private String focus;
    private short recipe=-1;
    private long pendingItem,pendingOwner,until;
    private int pendingGrams;
    private final Map<Long,Long> homes=new HashMap<>();
    private final Map<Short,Integer> savedPots=new HashMap<>(), savedHeaters=new HashMap<>();

    CookStation(CookRecipes recipes,CookTargets targets) {
        this.recipes=recipes;
        this.targets=targets;
    }
    void reset() {
        focus=null;
        ingredient=-1;
        distribute=false;
        recipe=-1;
        potIndex=heaterIndex=-1;
    }
    void sync() {
        Recipe r=recipes.current();
        if (r==null) {reset();return;}
        short current=r.getRecipeId();
        if (recipe!=current) {
            reset();
            recipe=current;
            potIndex=savedPots.getOrDefault(recipe,-1);
            heaterIndex=savedHeaters.getOrDefault(recipe,-1);
        }
        potIndex=available(CookRecipes.Zone.CONTAINER,potIndex);
        heaterIndex=available(CookRecipes.Zone.COOKER,heaterIndex);
        if (potIndex<0) clearIngredient();
        if (ingredient>=recipes.currentLines.size() || ingredient>=0 && !key(ingredient).equals(focus)) clearIngredient();
        if (pendingItem!=0) {
            InventoryMetaItem item=targets.items.get(pendingItem);
            if (item==null || !Objects.equals(targets.parents.get(pendingItem),pendingOwner) ||
                    CookJug.grams(item)!=pendingGrams || System.nanoTime()>=until) pendingItem=0;
        }
    }
    private int available(CookRecipes.Zone zone,int preferred) {
        int first=-1;
        for (int i=0;i<recipes.currentLines.size();i++) {
            CookRecipes.Line line=line(i);
            if (line.zone!=zone) continue;
            if (first<0) first=i;
            if (targets.choices.list(targets,line).isEmpty()) continue;
            if (preferred==i || targets.choices.pinned(key(i),selected(i))) return i;
            if (targets.choices.list(targets,line(first)).isEmpty()) first=i;
        }
        return first;
    }
    CookRecipes.Line line(int index) { return recipes.currentLines.get(index); }
    String key(int index) { return CookJug.slot(recipes.current(),index,line(index)); }
    long selected(int index) {
        return index<0?0:CookJug.selected(recipes.current(),index,line(index),targets);
    }
    boolean pinned(int index) {
        return index>=0 && targets.choices.pinned(key(index),selected(index));
    }
    long vessel() { return selected(potIndex); }
    long heater() { return selected(heaterIndex); }
    void clearIngredient() { focus=null;ingredient=-1;distribute=false; }
    void focus(int index) {
        if (ingredient!=index) distribute=false;
        ingredient=index;
        focus=key(index);
    }
    List<CookChoices.Option> sources(CookRecipes.Line line) {
        long dest=vessel();
        List<CookChoices.Option> rows=new ArrayList<>();
        Set<Long> batch=new HashSet<>();
        if (distribute && potIndex>=0) for (CookChoices.Option o:targets.choices.list(targets,line(potIndex))) batch.add(o.id);
        for (CookChoices.Option o:targets.choices.list(targets,line)) {
            if (batch.contains(targets.parents.get(o.id))) continue;
            if (o.id==dest || targets.inside(o.id,dest)) continue;
            InventoryMetaItem parent=targets.items.get(targets.parents.get(o.id));
            if (parent!=null && CookJug.isJug(parent.getBaseName())) continue;
            rows.add(o);
        }
        return rows;
    }
    CookChoices.Option item(int index) {
        if (index<0 || index>=recipes.currentLines.size()) return null;
        return targets.choices.ingredient(key(index),sources(line(index)),targets);
    }
    List<CookChoices.Option> equipment(CookRecipes.Zone zone) {
        Map<Long,CookChoices.Option> items=new LinkedHashMap<>();
        for (CookRecipes.Line line:recipes.currentLines) if (line.zone==zone)
            for (CookChoices.Option item:targets.choices.list(targets,line)) items.putIfAbsent(item.id,item);
        return new ArrayList<>(items.values());
    }
    boolean equip(CookRecipes.Zone zone,long id) {
        int active=zone==CookRecipes.Zone.CONTAINER?potIndex:heaterIndex;
        if (active<0 || pinned(active)) return false;
        for (int i=0;i<recipes.currentLines.size();i++) {
            if (line(i).zone!=zone) continue;
            for (CookChoices.Option o:targets.choices.list(targets,line(i))) if (o.id==id) {
                targets.choices.choose(key(i),id);
                if (zone==CookRecipes.Zone.CONTAINER) {
                    savedPots.put(recipe,potIndex=i);
                    distribute=false;
                } else savedHeaters.put(recipe,heaterIndex=i);
                return true;
            }
        }
        return false;
    }
    boolean pending() { return pendingItem!=0; }
    void moved(long id) {
        InventoryMetaItem item=targets.items.get(id);
        if (item==null) return;
        pendingItem=id;
        pendingOwner=targets.parents.getOrDefault(id,0L);
        pendingGrams=CookJug.grams(item);
        until=System.nanoTime()+5_000_000_000L;
    }
    void recordHome(long pot) { homes.put(pot,targets.parents.getOrDefault(pot,CookTargets.MAIN)); }
    long home(long pot) {
        long id=homes.getOrDefault(pot,CookTargets.MAIN);
        return targets.inside(id,CookTargets.MAIN)?id:CookTargets.MAIN;
    }
    int capacity(long dest) { return targets.inventory(dest).size(); }
    int availableCount() {
        if (potIndex<0) return 0;
        int n=0;
        for (CookChoices.Option candidate:targets.choices.list(targets,line(potIndex)))
            if (eligible(candidate.id)) n++;
        return n;
    }
    private boolean eligible(long id) {
        if (capacity(id)>=100 || ingredient<0 || !targets.inside(id,CookTargets.MAIN)) return false;
        for (InventoryMetaItem i:targets.inventory(id))
            if (line(ingredient).matches(i) || recipes.current().getName().equalsIgnoreCase(i.getBaseName())) return false;
        return true;
    }
    long receiving() {
        long pot=vessel();
        if (!distribute || ingredient<0 || pinned(potIndex)) return pot;
        if (pot<=0 || eligible(pot)) return pot;
        for (CookChoices.Option candidate:targets.choices.list(targets,line(potIndex)))
            if (eligible(candidate.id)) return candidate.id;
        return 0;
    }
    String blocker(long source,long dest) {
        if (pending()) return "Waiting for inventory";
        if (source<=0 || !targets.items.containsKey(source)) return "Select a source";
        if (dest<=0) return distribute?"Distribution complete":"Choose a reachable container";
        if (source==dest || targets.inside(source,dest) || targets.inside(dest,source)) return "Check destination";
        if (capacity(dest)>=100) return "Container full";
        return "";
    }
}
