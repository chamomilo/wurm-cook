package com.wurmonline.client.renderer.gui;

import com.wurmonline.client.game.inventory.InventoryMetaItem;
import java.util.*;

/** One routing decision per actual item, with at most one retry to the player. */
final class CookOutput {
    interface Transport { void move(long destination, long id); }
    static final long TIMEOUT=5000;
    private final Transport wire;
    long destination=CookTargets.MAIN;
    String destinationName="Inventory";
    String status="";
    boolean armed;
    private final Map<Long,Pending> pending=new LinkedHashMap<>();
    private final Map<Long,Sample> previous=new HashMap<>();
    private final Map<Long,Long> consumed=new HashMap<>();
    private final Map<Long,Sample> candidates=new HashMap<>();
    private long lastObserved;

    CookOutput(Transport wire) { this.wire=wire; }
    void select(CookTargets.Node node) {
        if (destination!=node.id) deliveredUntil=0;
        destination=node.id;
        destinationName=node.name;
        status="";
    }
    CookPair pair;
    private long deliveredUntil;
    private long deliveredTo;
    private short deliveredRecipe;
    boolean delivered(Recipe recipe) {
        return recipe!=null && deliveredRecipe==recipe.getRecipeId() && deliveredTo==destination && CookPanel.now()<deliveredUntil;
    }
    boolean busy() { return pair!=null || !pending.isEmpty(); }

    void startPair(CookTargets t,CookRecipes recipes,CookContents live,long active,boolean distribute,long now,
                   java.util.function.BiConsumer<Long,Long> cook) {
        if (busy()) return;
        arm(false,t);
        deliveredUntil=0;
        pair=new CookPair(t,recipes,live,active,distribute,cook);
        observePair(t,now);
    }

    void observePair(CookTargets t,long now) {
        if (pair!=null && pair.advance(t,wire,now)) {
            deliveredRecipe=pair.recipe.getRecipeId();
            deliveredTo=pair.destination();
            deliveredUntil=now+4000;
            pair=null;
        }
    }

    void resolvePair(CookPair expected,CookTargets t,long owner,boolean distribute,long now) {
        if (expected!=pair || pair==null || !pair.failed()) return;
        long result=pair.result;
        observePair(t,now);
        if (pair!=expected || !pair.failed() || result!=pair.result) return;
        if (pair.result!=0 && t.items.containsKey(pair.result)) {
            pair.retry(t,wire,owner,distribute,now);
            observePair(t,now);
        } else {
            pair.keepWithdrawals(t);
            pair=null;
        }
    }

    static final class Pending {
        final long source,inventory;
        long to, deadline;
        Pending(long source,long to,long inventory,long now) {
            this.source=source;
            this.to=to;
            this.inventory=inventory;
            deadline=now+TIMEOUT;
        }
    }

    private static final class Sample {
        final long parent;
        final short icon;
        final byte material,aux;
        final String name;
        final float weight;
        final long time;
        Sample(long parent, InventoryMetaItem i,long time) {
            this.parent=parent;
            icon=i.getType();
            material=i.getMaterialId();
            aux=i.getAuxData();
            name=i.getBaseName();
            weight=i.getWeight();
            this.time=time;
        }
    }

    String warning(CookTargets targets, Recipe recipe) {
        CookTargets.Node node=targets.nodes.get(destination);
        if (node==null) return "Out of reach";
        return recipe==null ? "" : CookRules.rejection(recipe.getIcon(),recipe.getName(),0,0,node);
    }

    void route(CookTargets targets,long id,long now) {
        InventoryMetaItem item=targets.items.get(id);
        if (item==null || id<=0 || id==destination || targets.nodes.containsKey(id)) {
            status="Drop a finished item";
            return;
        }
        CookTargets.Node node=targets.nodes.get(destination);
        String reason=node==null ? "Out of reach" :
                CookRules.rejection(item.getType(),item.getBaseName(),item.getRarity(),item.getAuxData(),node);
        send(id,targets.parents.get(id),targets.main.id,reason,now);
    }

    void send(long id,long source,long inventory,String reason,long now) {
        if (pending.containsKey(id)) return;
        long to=reason.isEmpty()?destination:inventory;
        status=!reason.isEmpty() ? reason+" → Inventory" : to==inventory ? "Inventory" : destinationName;
        if (source==to) return;
        wire.move(to,id);
        pending.put(id,new Pending(source,to,inventory,now));
    }

    void check(Map<Long,Long> parents,long now) {
        Iterator<Map.Entry<Long,Pending>> it=pending.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<Long,Pending> entry=it.next();
            long id=entry.getKey();
            Pending p=entry.getValue();
            Long at=parents.get(id);
            if (at!=null && at==p.to) {
                it.remove();
            } else if (at!=null && at!=p.source) {
                // A manual move or another server action supersedes the request.
                it.remove();
            } else if (now>=p.deadline) {
                if (at==null) {
                    // Items can disappear from the visible tree when accepted by a closed bin.
                    status="Check destination";
                    it.remove();
                } else if (p.to==p.inventory) {
                    status="Inventory refused";
                    it.remove();
                } else {
                    status="Fallback → Inventory";
                    if (p.source==p.inventory) it.remove();
                    else {
                        p.to=p.inventory;
                        p.deadline=now+TIMEOUT;
                        wire.move(p.inventory,id);
                    }
                }
            }
        }
    }

    void arm(boolean enabled,CookTargets t) {
        armed=enabled;
        previous.clear();
        consumed.clear();
        candidates.clear();
        lastObserved=0;
        status="";
        if (enabled) snapshot(t,0);
    }

    private void snapshot(CookTargets t,long now) {
        previous.clear();
        for (InventoryMetaItem item : t.items.values())
            previous.put(item.getId(),new Sample(t.parents.get(item.getId()),item,now));
        lastObserved=now;
    }

    // Vanilla inventory messages have no craft transaction id. Watch one batch only
    // after explicit arming. A matching name alone must never sweep existing food.
    void observe(CookTargets t,CookRecipes recipes,long now) {
        if (!armed || recipes.current()==null || recipes.paired()) return;
        if (lastObserved!=0 && now-lastObserved>TIMEOUT) {
            // A reopened book cannot establish the origin of changes made while it was closed.
            consumed.clear();
            candidates.clear();
            snapshot(t,now);
            return;
        }
        Set<Short> ingredients=new HashSet<>(), vessels=new HashSet<>();
        List<CookIngredientFilter> filters=new ArrayList<>();
        List<CookMeat> meats=new ArrayList<>();
        for (CookRecipes.Line line : recipes.currentLines) {
            if (line.meat!=null) meats.add(line.meat);
            else if (line.filter!=null) filters.add(line.filter);
            else if (line.zone==CookRecipes.Zone.INGREDIENT) ingredients.add(line.icon);
            if (line.zone==CookRecipes.Zone.CONTAINER) vessels.add(line.icon);
        }
        consumed.values().removeIf(until->until<now);
        for (Map.Entry<Long,Sample> before : previous.entrySet()) {
            Sample s=before.getValue();
            if (!ingredients.contains(s.icon) && filters.stream().noneMatch(f->f.matches(s.name)) &&
                    meats.stream().noneMatch(m->m.matches(s.icon,s.name,s.material,s.aux))) continue;
            InventoryMetaItem item=t.items.get(before.getKey());
            if (item==null || item.getWeight()<s.weight || item.getType()!=s.icon || !s.name.equals(item.getBaseName()))
                consumed.put(s.parent,now+2000);
        }
        // The server can report the new item before it removes the ingredients.
        candidates.values().removeIf(s->now-s.time>2000);
        for (InventoryMetaItem item : t.items.values()) {
            if (!recipes.matchesResult(item)) continue;
            long parent=t.parents.get(item.getId());
            CookTargets.Node source=t.nodes.get(parent);
            if (source==null || (vessels.isEmpty() ? parent!=t.main.id : !vessels.contains(source.icon))) continue;
            Sample old=previous.get(item.getId());
            if (old!=null && (old.parent!=parent || old.name.equals(item.getBaseName()))) continue;
            candidates.put(item.getId(),new Sample(parent,item,now));
        }
        boolean found=false;
        for (Map.Entry<Long,Sample> candidate : candidates.entrySet()) {
            long id=candidate.getKey();
            Sample s=candidate.getValue();
            InventoryMetaItem item=t.items.get(id);
            if (item==null || !recipes.matchesResult(item) || s.icon!=item.getType() || s.parent!=t.parents.get(id)
                    || !s.name.equals(item.getBaseName()) || !consumed.containsKey(s.parent)) continue;
            route(t,id,now);
            found=true;
        }
        if (found) {
            armed=false;
            previous.clear();
            consumed.clear();
            candidates.clear();
        } else snapshot(t,now);
    }
}
