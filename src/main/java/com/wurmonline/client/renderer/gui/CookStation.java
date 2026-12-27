package com.wurmonline.client.renderer.gui;

import com.wurmonline.client.game.inventory.InventoryMetaItem;
import java.util.*;

/** One working recipe. Only confirmed inventory changes advance a distribution. */
final class CookStation {
    private final CookRecipes recipes;
    private final CookTargets targets;
    private final java.util.function.LongSupplier receiver;
    int potIndex=-1, heaterIndex=-1, ingredient=-1;
    // The inventory shown on the card is never itself a cooking destination.
    long inventoryId;
    CookDistribution group;
    private long groupVessel;
    private CookRecipes.Line liquid;
    private InventoryMetaItem sample;
    private int dose;
    private long lockedPot;
    private final Map<Long,Integer> needed=new HashMap<>();
    private String focus;
    private short recipe=-1;
    private long checkedRevision=-1;
    private long pendingItem,pendingOwner,until;
    private int pendingGrams,pendingCount;
    private final Map<Long,Long> homes=new HashMap<>();
    private final Map<Short,Integer> savedPots=new HashMap<>(), savedHeaters=new HashMap<>();
    private int preferredPot=-1,preferredHeater=-1;

    CookStation(CookRecipes recipes,CookTargets targets,java.util.function.LongSupplier receiver) {
        this.recipes=recipes;
        this.targets=targets;
        this.receiver=receiver;
    }
    void forgetRecipe() {
        savedPots.clear();
        savedHeaters.clear();
        homes.clear();
        reset();
    }
    void reset() {
        leaveInventory();
        focus=null;
        ingredient=-1;
        recipe=-1;
        checkedRevision=-1;
        potIndex=heaterIndex=preferredPot=preferredHeater=-1;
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
            preferredPot=savedPots.getOrDefault(recipe,-1);
            preferredHeater=savedHeaters.getOrDefault(recipe,-1);
        }
        // A temporary fallback while nearby inventories reload must not
        // replace the player's choice of equipment type.
        potIndex=available(CookRecipes.Zone.CONTAINER,preferredPot>=0?preferredPot:potIndex);
        heaterIndex=available(CookRecipes.Zone.COOKER,preferredHeater>=0?preferredHeater:heaterIndex);
        if (potIndex<0 || pinned(potIndex)) leaveInventory();
        if (ingredient>=recipes.currentLines.size() || ingredient>=0 && !key(ingredient).equals(focus)) clearIngredient();
        if (checkedRevision!=targets.revision) {
            checkedRevision=targets.revision;
            resolveGroup();
            // Re-evaluate the selected sources even when their cards are off screen.
            for (int i=0;i<recipes.currentLines.size();i++)
                if (line(i).zone==CookRecipes.Zone.INGREDIENT && targets.choices.hasAutoPick(key(i))) item(i);
        }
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
        if (inventoryId!=0 && index==potIndex) return groupVessel;
        return index<0?0:CookJug.selected(recipes.current(),index,line(index),targets);
    }
    boolean pinned(int index) {
        return index>=0 && targets.choices.pins.get(key(index))>0;
    }
    CookChoices.Option pinnedEquipment(CookRecipes.Zone zone) {
        int index=zone==CookRecipes.Zone.CONTAINER?potIndex:heaterIndex;
        if (!pinned(index)) return null;
        // Resolve against the same eligible items as the card, including a missing pin.
        return targets.choices.current(key(index),targets.choices.list(targets,line(index)));
    }
    long vessel() { return selected(potIndex); }
    long heater() { return selected(heaterIndex); }
    void clearIngredient() {
        focus=null;ingredient=-1;
        clearLiquid();
        resolveGroup();
    }
    private void clearLiquid() {
        liquid=null;sample=null;lockedPot=0;
        needed.clear();
    }
    void focus(int index) {
        clearLiquid();
        ingredient=index;
        focus=key(index);
        resolveGroup();
    }
    List<CookChoices.Option> sources(CookRecipes.Line line) {
        if (recipes.paired()) return targets.choices.pairOptions(recipes,targets,line);
        if (potIndex<0) return handSources(recipes,targets,line,receiver.getAsLong());
        long dest=vessel();
        List<CookChoices.Option> rows=new ArrayList<>();
        for (CookChoices.Option o:targets.choices.list(targets,line)) {
            if (group!=null && group.contains(targets,targets.parents.get(o.id))) continue;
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
        List<CookChoices.Option> rows=new ArrayList<>(),carried=new ArrayList<>(),other=new ArrayList<>();
        CookDistribution mode=recipes.distribution(dest);
        boolean inPlace=recipes.toolOnLiquid();
        for (CookChoices.Option o:targets.choices.list(targets,line)) {
            if (o.id==dest || targets.inside(dest,o.id)) continue;
            if (mode!=null && mode.contains(targets,targets.parents.get(o.id))) continue;
            InventoryMetaItem parent=targets.items.get(targets.parents.get(o.id));
            if (inPlace) {
                if (!liquidInContainer(targets,o.id)) continue;
            } else if (parent!=null && CookJug.isJug(parent.getBaseName())) continue;
            if (Objects.equals(targets.parents.get(o.id),dest)) rows.add(o);
            else if (recipes.parentContainer()==dest && Objects.equals(targets.parents.get(o.id),targets.main.id))
                carried.add(o);
            else other.add(o);
        }
        rows.addAll(carried);
        rows.addAll(other);
        return rows;
    }
    static boolean liquidInContainer(CookTargets targets,long id) {
        InventoryMetaItem item=targets.items.get(id);
        CookTargets.Node owner=targets.nodes.get(targets.parents.get(id));
        return item!=null && owner!=null && !owner.closed && !owner.playerInventory && owner.id>0 &&
                owner.bin==CookRules.Bin.OTHER && item.getWeight()>0 && CookRules.liquid(item.getType(),item.getBaseName());
    }
    CookChoices.Option item(int index) {
        if (index<0 || index>=recipes.currentLines.size()) return null;
        if (recipes.paired()) return targets.choices.picked(key(index),sources(line(index)),targets);
        if (recipes.chooseLiquid(line(index))) return targets.choices.liquid(key(index),sources(line(index)),targets);
        return targets.choices.ingredient(key(index),sources(line(index)),targets);
    }
    List<CookChoices.Option> equipment(CookRecipes.Zone zone) {
        Map<Long,CookChoices.Option> items=new LinkedHashMap<>();
        for (CookRecipes.Line line:recipes.currentLines) if (line.zone==zone)
            for (CookChoices.Option item:targets.choices.list(targets,line)) items.putIfAbsent(item.id,item);
        return new ArrayList<>(items.values());
    }
    // On entry or return, use this exact vessel only if the recipe accepts it.
    // A temporary preference must not change the recipe's saved alternative.
    void preferVessel(long id) { equip(CookRecipes.Zone.CONTAINER,id,false); }
    boolean equip(CookRecipes.Zone zone,long id) { return equip(zone,id,true); }
    private boolean equip(CookRecipes.Zone zone,long id,boolean manual) {
        int active=zone==CookRecipes.Zone.CONTAINER?potIndex:heaterIndex;
        if (active<0 || pinned(active)) return false;
        for (int i=0;i<recipes.currentLines.size();i++) {
            if (line(i).zone!=zone) continue;
            for (CookChoices.Option o:targets.choices.list(targets,line(i))) if (o.id==id) {
                targets.choices.choose(key(i),id);
                if (zone==CookRecipes.Zone.CONTAINER) {
                    leaveInventory();
                    preferredPot=potIndex=i;
                    if (manual) savedPots.put(recipe,i);
                } else {
                    preferredHeater=heaterIndex=i;
                    savedHeaters.put(recipe,i);
                }
                return true;
            }
        }
        return false;
    }
    private void leaveInventory() {
        inventoryId=groupVessel=0;
        group=null;
        clearLiquid();
    }
    void browse(long owner) {
        if (potIndex<0 || pinned(potIndex) || !targets.nodes.containsKey(owner)) return;
        for (CookChoices.Option item:equipment(CookRecipes.Zone.CONTAINER)) if (targets.inside(item.id,owner)) {
            leaveInventory();
            inventoryId=owner;
            return;
        }
    }
    boolean matchesGroup(CookInventory.Row row) {
        return group!=null && group.key.equals(row.key);
    }
    void toggleGroup(CookInventory.Row row) {
        if (inventoryId==0 || pending()) return;
        CookDistribution previous=group;
        group=matchesGroup(row)?null:new CookDistribution(inventoryId,row,recipes);
        resolveGroup();
        if (group!=null && groupVessel==0) {
            // The clicked row disappeared during the inventory refresh.
            group=previous;
            resolveGroup();
        }
    }
    // Measure against each member's own recipe, including its solids and
    // existing liquid. A user-selected dose supplies the target for recipes
    // without a known minimum. A running Exact transfer owns one fixed pot.
    long liquidReceiver(CookRecipes.Line line,InventoryMetaItem item,int grams,long locked) {
        if (liquid!=line || sample!=item || dose!=grams || lockedPot!=locked) {
            liquid=line;sample=item;dose=grams;lockedPot=locked;
            resolveGroup();
        }
        return locked>0?groupVessel:receiving();
    }
    int remaining(long id) { return needed.getOrDefault(id,0); }
    private int liquidNeed(long id) {
        List<InventoryMetaItem> rows=targets.inventory(id);
        if (CookContents.full(targets,id,liquid) || !CookWater.compatible(sample,rows)) return 0;
        for (InventoryMetaItem row:rows)
            if (recipes.matchesResult(row) || recipes.current()==CookWater.SALT && !liquid.matches(row)) return 0;
        CookContents batch=new CookContents(recipes,targets,id);
        CookContents.Portion part=batch.portions.get(liquid);
        if (batch.finished || part==null || part.shortOfSpace) return 0;
        long minimum=part.min>0?part.min:Math.max(1,dose);
        if (part.grams>=minimum) return 0;
        long target=Math.max(minimum,dose);
        if (part.max>0) target=Math.min(target,part.max);
        int room=CookExact.capacity(targets.nodes.get(id))>0?CookExact.free(targets,id):Integer.MAX_VALUE;
        return (int)Math.min(room,target-part.grams);
    }
    private void resolveGroup() {
        groupVessel=0;
        needed.clear();
        if (group==null || group.parent!=inventoryId && !targets.inside(group.parent,inventoryId)) return;
        // Prefer a free member while adding. When all are filled keep showing
        // the best vessel for inspection, but receiving() will block Add.
        CookChoices.Option best=null;
        int bestFit=-1;
        for (int i=0;i<recipes.currentLines.size();i++) {
            if (line(i).zone!=CookRecipes.Zone.CONTAINER) continue;
            for (CookChoices.Option o:targets.choices.list(targets,line(i))) {
                if (!group.contains(targets,o.id)) continue;
                CookTargets.Node node=targets.nodes.get(o.id);
                if (node==null || node.closed || !node.storage || CookScan.unloaded(targets,o.id)) continue;
                if (lockedPot>0 && o.id!=lockedPot) continue;
                if (liquid!=null) needed.put(o.id,liquidNeed(o.id));
                // Prefer a whole portion over a partial top-up, then use the
                // usual quality and ID order within that set of vessels.
                int fit=liquid!=null?Math.min(Math.max(1,dose),remaining(o.id)):ingredient<0 || eligible(o.id)?1:0;
                if (fit<bestFit) continue;
                if (best==null || fit>bestFit || o.quality>best.quality || o.quality==best.quality && o.id<best.id) {
                    best=o;
                    bestFit=fit;
                    potIndex=i;
                    groupVessel=o.id;
                }
            }
        }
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
    private boolean eligible(long id) {
        // The equipment list already restricts external vessels to loaded, reachable inventories.
        CookTargets.Node node=targets.nodes.get(id);
        if (node==null || node.closed || !node.storage || capacity(id)>=100 || ingredient<0) return false;
        if (line(ingredient).choiceName!=null && new CookContents(recipes,targets,id).occupied(line(ingredient))) return false;
        for (InventoryMetaItem i:targets.inventory(id))
            if (line(ingredient).matches(i) || recipes.matchesResult(i)) return false;
        return true;
    }
    long receiving() {
        if (potIndex<0) return receiver.getAsLong();
        long pot=vessel();
        if (group!=null && liquid!=null && remaining(pot)<=0) return 0;
        if (group!=null && ingredient>=0 && !eligible(pot)) return 0;
        return pot;
    }
    String preparationIssue(long source,long dest) {
        return recipes.needsPreparation(targets.items.get(source),dest,targets.items.get(dest))?"Prepare first":"";
    }
    String blocker(long source,long dest) {
        if (pending()) return "Waiting for inventory";
        if (source<=0 || !targets.items.containsKey(source)) return "Select a source";
        CookTargets.Node node=targets.nodes.get(dest);
        if (node==null) return group!=null?"Distribution complete":"Choose a reachable container";
        if (Objects.equals(targets.parents.get(source),dest)) return "Already added";
        if (source==dest || potIndex>=0 && targets.inside(source,dest) || targets.inside(dest,source)) return "Check destination";
        String preparation=preparationIssue(source,dest);
        if (!preparation.isEmpty()) return preparation;
        InventoryMetaItem item=targets.items.get(source);
        String rejection=CookRules.rejection(item.getType(),item.getBaseName(),item.getRarity(),item.getAuxData(),node);
        if (!rejection.isEmpty()) return rejection;
        if (node.closed) return "Open inventory";
        if (!CookWater.compatible(item,targets.inventory(dest))) return "Incompatible contents";
        if (node.bin==CookRules.Bin.OTHER && capacity(dest)>=100) return "Container full";
        if(potIndex>=0 && ingredient>=0 && !line(ingredient).repeatable() && !CookJug.liquid(recipes.current(),line(ingredient))) {
            if (new CookContents(recipes,targets,dest).occupied(line(ingredient))) return "Already added";
        }
        return "";
    }
}
