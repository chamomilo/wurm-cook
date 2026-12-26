package com.wurmonline.client.renderer.gui;

import com.wurmonline.client.game.inventory.InventoryMetaItem;
import java.util.*;

/** One working recipe. Only confirmed inventory changes advance a distribution. */
final class CookStation {
    private final CookRecipes recipes;
    private final CookTargets targets;
    private final java.util.function.LongSupplier receiver;
    int potIndex=-1, heaterIndex=-1, ingredient=-1;
    boolean distribute;
    private String focus;
    private short recipe=-1;
    private long checkedRevision=-1;
    private long pendingItem,pendingOwner,until;
    private int pendingGrams,pendingCount;
    private final Map<Long,Long> homes=new HashMap<>();
    private final Map<Short,Integer> savedPots=new HashMap<>(), savedHeaters=new HashMap<>();

    CookStation(CookRecipes recipes,CookTargets targets,java.util.function.LongSupplier receiver) {
        this.recipes=recipes;
        this.targets=targets;
        this.receiver=receiver;
    }
    void reset() {
        focus=null;
        ingredient=-1;
        distribute=false;
        recipe=-1;
        checkedRevision=-1;
        potIndex=heaterIndex=-1;
    }
    void sync() {
        if (pendingItem!=0) {
            InventoryMetaItem item=targets.items.get(pendingItem);
            if (item==null || !Objects.equals(targets.parents.get(pendingItem),pendingOwner) ||
                    CookJug.grams(item)!=pendingGrams || pendingCount>=0 && CookBulk.count(item)!=pendingCount ||
                    System.nanoTime()>=until) pendingItem=0;
        }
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
        if (checkedRevision!=targets.revision) {
            checkedRevision=targets.revision;
            // Re-evaluate the selected sources even when their cards are off screen.
            for (int i=0;i<recipes.currentLines.size();i++)
                if (line(i).zone==CookRecipes.Zone.INGREDIENT && targets.choices.hasAutoPick(key(i))) item(i);
        }
        if (ingredient>=recipes.currentLines.size() || ingredient>=0 && !key(ingredient).equals(focus)) clearIngredient();
    }
    private int available(CookRecipes.Zone zone,int preferred) {
        int first=-1,available=-1;
        for (int i=0;i<recipes.currentLines.size();i++) {
            CookRecipes.Line line=line(i);
            if (line.zone!=zone) continue;
            // A saved alternative takes priority even before its inventory
            // is loaded. Keep its checkbox available for manual unpinning.
            if (pinned(i)) return i;
            if (first<0) first=i;
            if (targets.choices.list(targets,line).isEmpty()) continue;
            if (available<0 || preferred==i) available=i;
        }
        return available<0?first:available;
    }
    CookRecipes.Line line(int index) { return recipes.currentLines.get(index); }
    String key(int index) { return CookJug.slot(recipes.current(),index,line(index)); }
    long selected(int index) {
        return index<0?0:CookJug.selected(recipes.current(),index,line(index),targets);
    }
    boolean pinned(int index) {
        return index>=0 && targets.choices.pins.get(key(index))>0;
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
        if (recipes.paired()) return targets.choices.pairOptions(recipes,targets,line);
        if (potIndex<0) return handSources(recipes,targets,line,receiver.getAsLong());
        long dest=vessel();
        List<CookChoices.Option> rows=new ArrayList<>();
        Set<Long> batch=new HashSet<>();
        if (distribute) for (CookChoices.Option o:targets.choices.list(targets,line(potIndex))) batch.add(o.id);
        for (CookChoices.Option o:targets.choices.list(targets,line)) {
            if (batch.contains(targets.parents.get(o.id))) continue;
            if (o.id==dest || targets.inside(o.id,dest) || targets.inside(dest,o.id)) continue;
            InventoryMetaItem parent=targets.items.get(targets.parents.get(o.id));
            if (parent!=null && CookJug.isJug(parent.getBaseName())) continue;
            rows.add(o);
        }
        return rows;
    }
    // Both the preview and the action must resolve the same selection. Prefer
    // items at the destination only when the user has not selected a source.
    static List<CookChoices.Option> handSources(CookRecipes recipes,CookTargets targets,CookRecipes.Line line,long dest) {
        List<CookChoices.Option> rows=new ArrayList<>(),other=new ArrayList<>();
        CookDistribution mode=recipes.distribution(dest);
        for (CookChoices.Option o:targets.choices.list(targets,line)) {
            if (o.id==dest || targets.inside(dest,o.id)) continue;
            if (mode!=null && mode.contains(targets,targets.parents.get(o.id))) continue;
            InventoryMetaItem parent=targets.items.get(targets.parents.get(o.id));
            if (parent!=null && CookJug.isJug(parent.getBaseName())) continue;
            if (Objects.equals(targets.parents.get(o.id),dest)) rows.add(o);
            else other.add(o);
        }
        rows.addAll(other);
        return rows;
    }
    CookChoices.Option item(int index) {
        if (index<0 || index>=recipes.currentLines.size()) return null;
        if (recipes.paired()) return targets.choices.picked(key(index),sources(line(index)),targets);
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
        pendingCount=targets.bulk(id)?CookBulk.count(item):-1;
        until=System.nanoTime()+5_000_000_000L;
    }
    void recordHome(long pot) { homes.put(pot,targets.parents.getOrDefault(pot,targets.main.id)); }
    long home(long pot) {
        long id=homes.getOrDefault(pot,targets.main.id);
        CookTargets.Node node=targets.nodes.get(id);
        return node!=null && node.storage && !node.closed?id:targets.main.id;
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
        // The equipment list already restricts external vessels to loaded, reachable inventories.
        CookTargets.Node node=targets.nodes.get(id);
        if (node==null || node.closed || !node.storage || capacity(id)>=100 || ingredient<0) return false;
        if (line(ingredient).choiceHeading!=null && new CookContents(recipes,targets,id).occupied(line(ingredient))) return false;
        for (InventoryMetaItem i:targets.inventory(id))
            if (line(ingredient).matches(i) || recipes.matchesResult(i)) return false;
        return true;
    }
    long receiving() {
        if (potIndex<0) return receiver.getAsLong();
        long pot=vessel();
        if (!distribute || ingredient<0 || pinned(potIndex)) return pot;
        if (pot<=0) return pot;
        for (CookChoices.Option candidate:targets.choices.list(targets,line(potIndex)))
            if (eligible(candidate.id)) return candidate.id;
        return 0;
    }
    String blocker(long source,long dest) {
        if (pending()) return "Waiting for inventory";
        if (source<=0 || !targets.items.containsKey(source)) return "Select a source";
        CookTargets.Node node=targets.nodes.get(dest);
        if (node==null) return distribute?"Distribution complete":"Choose a reachable container";
        if (Objects.equals(targets.parents.get(source),dest)) return "Already added";
        if (source==dest || potIndex>=0 && targets.inside(source,dest) || targets.inside(dest,source)) return "Check destination";
        InventoryMetaItem item=targets.items.get(source);
        String rejection=CookRules.rejection(item.getType(),item.getBaseName(),item.getRarity(),item.getAuxData(),node);
        if (!rejection.isEmpty()) return rejection;
        if (node.closed) return "Open inventory";
        if (node.bin==CookRules.Bin.OTHER && capacity(dest)>=100) return "Container full";
        if(potIndex>=0 && ingredient>=0 && !line(ingredient).repeatable() && !CookJug.liquid(recipes.current(),line(ingredient))) {
            if (new CookContents(recipes,targets,dest).occupied(line(ingredient))) return "Already added";
        }
        return "";
    }
}
