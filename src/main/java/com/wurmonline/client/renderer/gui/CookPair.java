package com.wurmonline.client.renderer.gui;

import com.wurmonline.client.game.inventory.InventoryMetaItem;
import java.util.*;
import java.util.function.BiConsumer;

/** One click, one active-on-target action. The book can change while the server replies. */
final class CookPair {
    final Recipe recipe;
    private final long destination;
    private final CookDistribution distribution;
    private final BiConsumer<Long,Long> cook;
    private final CookRecipes.Line[] lines;
    private final long[] ids,parents;
    private final Set<Long> before=new HashSet<>();
    private final Map<Long,Long> candidates=new LinkedHashMap<>();
    private final Deque<Long> remainingResults=new ArrayDeque<>();
    private final List<Delivery> deliveries=new ArrayList<>();
    private int expected=1;
    private boolean streamFish;
    private int confirmedCuts,routed;
    private int withdrawing=-1;
    private boolean fromBulk;
    private float oldWeight;
    private int oldCount;
    private byte material,rarity;
    private final boolean paired;
    private CookCut fillet;
    private CookFish withdrawnFish;
    private long deadline;
    private boolean sent,consumed;
    private final boolean[] staged=new boolean[2];
    Delivery blocked;
    String error="";
    boolean failed() { return !error.isEmpty(); }
    long destination() { return destination; }
    String progress() {
        if (!deliveries.isEmpty()) return "Delivering result";
        if (sent) return "Cooking…";
        return "Moving ingredient";
    }
    String ingredient() { return withdrawing<0?"":" "+(paired?withdrawing+1:1); }
    private boolean fail(String message) { error=message;return false; }

    CookPair(CookTargets t,CookRecipes recipes,CookContents live,long active,CookDistribution distribution,BiConsumer<Long,Long> cook) {
        this.recipe=recipes.current();
        this.destination=live.vessel;
        this.distribution=distribution;
        this.cook=cook;
        paired=recipes.paired();
        ids=new long[]{active,live.targetItem};
        parents=new long[]{active==0?0L:t.parents.get(active),t.parents.get(ids[1])};
        lines=new CookRecipes.Line[]{null,live.byId.get(ids[1]).line};
        if (paired) lines[0]=live.byId.get(active).line;
        else for (CookRecipes.Line line:recipes.currentLines)
            if (line.zone==CookRecipes.Zone.TOOL) {lines[0]=line;break;}
    }

    private static boolean outsideMain(CookTargets t,long id) {
        return id>0 && !Objects.equals(t.parents.get(id),t.main.id);
    }

    // The recipe handler checks mayCreatureInsertItem before consuming inputs.
    // Both Fillet actions need a spare slot. Only fish sent directly to an FSB
    // frees each result slot while the native action is still running.
    static final class Space {
        final int needed,free,results,outputFree;
        final boolean streamFish;
        final CookTargets.Node node;
        final String issue;

        Space(CookTargets t,Recipe recipe,long owner,CookDistribution distribution,boolean paired,long active,long target) {
            int moves=(paired && active>0 && !t.occupiesMainSlot(active)?1:0)+
                    (target>0 && !t.occupiesMainSlot(target)?1:0);
            InventoryMetaItem ingredient=t.items.get(target);
            boolean local=CookPreparations.local(recipe);
            // A bulk row represents many units. Recheck the actual piece on arrival.
            results=local && ingredient!=null && !t.bulk(target)?
                    Math.max(1,CookPreparations.portions(recipe,CookJug.grams(ingredient))):1;
            free=t.mainSlots();
            int vessels=Integer.MAX_VALUE;
            if (distribution!=null) {
                List<Long> available=distribution.forCook(t,ingredient);
                vessels=available.size();
                owner=available.isEmpty()?0:available.get(0);
            }
            node=t.nodes.get(owner);
            streamFish=CookPreparations.fish(recipe) && distribution==null && node!=null && node.bin==CookRules.Bin.FSB;
            int resultSlots=streamFish?1:results;
            needed=moves+1+(local?resultSlots:0);
            int leaving=(paired && Objects.equals(t.parents.get(active),owner)?1:0)+
                    (Objects.equals(t.parents.get(target),owner)?1:0);
            outputFree=distribution==null && node!=null && !node.playerInventory && node.bin==CookRules.Bin.OTHER?
                    Math.max(0,100-t.inventory(owner).size()+leaving):Integer.MAX_VALUE;
            String portionIssue=local && ingredient!=null?CookPreparations.portionIssue(t,ingredient):"";
            issue=free<needed?"Free inventory slots":!portionIssue.isEmpty()?portionIssue:
                    vessels==0?(distribution.key==null?"No empty pans":"Distribution complete"):
                    vessels<results?"Not enough containers":node==null?"Out of reach":
                    node.closed?"Open inventory":outputFree<results?"Output full":
                    CookRules.rejection(recipe.getIcon(),recipe.getName(),0,0,node);
        }
    }

    private void snapshot(CookTargets t) {
        before.clear();
        before.addAll(t.items.keySet());
    }

    // Both messages are required. A stack can remain visible with a smaller
    // count, and the new physical item can arrive before that update.
    private boolean withdraw(CookTargets t) {
        // A physical item retains its ID even if the source disappears on the
        // way. A bulk row, in contrast, normally produces a brand new ID.
        if (!fromBulk) {
            long id=ids[withdrawing];
            return Objects.equals(t.parents.get(id),t.main.id) && received(id,t.main.id);
        }
        CookTargets.Node source=t.nodes.get(parents[withdrawing]);
        if (source==null || source.closed) return false;
        InventoryMetaItem stock=t.items.get(ids[withdrawing]);
        if (stock!=null && Objects.equals(t.parents.get(stock.getId()),parents[withdrawing])) {
            int count=CookBulk.count(stock);
            if (oldCount>0 && count>=0 ? count!=oldCount-1 : stock.getWeight()>=oldWeight) return false;
        }
        long fresh=0;
        for (InventoryMetaItem item:t.inventory(t.main.id)) {
            long id=item.getId();
            if (id<=0 || id==ids[1-withdrawing] || before.contains(id) && id!=ids[withdrawing] ||
                    item.isUnfinished() || !lines[withdrawing].matches(item) ||
                    withdrawnFish!=null && !withdrawnFish.matches(item) ||
                    item.getMaterialId()!=material || item.getRarity()!=rarity) continue;
            if (fresh!=0) return false;
            fresh=id;
        }
        return fresh!=0 && received(fresh,t.main.id);
    }

    private boolean received(long id,long main) {
        ids[withdrawing]=id;
        parents[withdrawing]=main;
        staged[withdrawing]=true;
        withdrawing=-1;
        return true;
    }

    void keepWithdrawals(CookTargets t) {
        for (int i=0;i<2;i++) if (staged[i] && Objects.equals(t.parents.get(ids[i]),t.main.id)) {
            for (CookChoices.Option item:t.choices.list(t,lines[i])) if (item.id==ids[i])
                t.choices.chooseSupply(CookJug.slot(recipe,i,lines[i]),t.main.id,item);
        }
    }

    boolean advance(CookTargets t,CookOutput.Transport wire,long now) {
        if (!deliveries.isEmpty()) {
            if (!checkDeliveries(t,now)) return false;
            if (!streamFish) return deliveries.isEmpty() && deliverNext(t,wire,now);
            if (routed==expected) return deliveries.isEmpty();
        }
        if (sent) return observe(t,wire,now);
        if (withdrawing>=0 && !withdraw(t)) {
            if (t.mainSlots()==0) return fail("Inventory full");
            if (now>=deadline) return fail("Transfer unconfirmed");
            return false;
        }
        if (failed()) return false;
        Space space=new Space(t,recipe,destination,distribution,paired,ids[0],ids[1]);
        String issue=space.issue;
        if (!issue.isEmpty()) return fail(issue.equals("Free inventory slots")?"Not enough slots":issue);
        for (int i=0;i<2;i++) {
            if (i==0 && !paired && ids[0]==0) continue;
            InventoryMetaItem item=t.items.get(ids[i]);
            if (item==null || item.isUnfinished() || lines[i]==null || !lines[i].matches(item) ||
                    i==0 && !paired && !t.carried(ids[0]) ||
                    !Objects.equals(t.parents.get(ids[i]),parents[i]) || !t.nodes.containsKey(parents[i]))
                return fail("Ingredient unavailable");
        }
        snapshot(t);
        for (int i=paired?0:1;i<2;i++) {
            if (!outsideMain(t,ids[i])) continue;
            withdrawing=i;
            fromBulk=t.bulk(ids[i]);
            InventoryMetaItem stock=t.items.get(ids[i]);
            withdrawnFish=CookFish.productOf(stock);
            oldWeight=stock.getWeight();
            oldCount=CookBulk.count(stock);
            material=stock.getMaterialId();
            rarity=stock.getRarity();
            deadline=now+30000;
            request(()->wire.move(t.main.id,ids[withdrawing]));
            return false;
        }
        if (CookPreparations.local(recipe) && !CookPreparations.ready(t,lines[1],ids[1],ids[0]))
            return fail("Ingredient unavailable");
        fillet=CookCut.result(recipe,t.items.get(ids[1]));
        expected=space.results;
        streamFish=space.streamFish;
        oldWeight=t.items.get(ids[1]).getWeight();
        deadline=now+30000;
        sent=true;
        request(()->cook.accept(ids[0],ids[1]));
        return false;
    }

    private void request(Runnable send) {
        try { send.run(); }
        catch (RuntimeException ex) {
            java.util.logging.Logger.getLogger("wurm-cook").log(java.util.logging.Level.WARNING,progress(),ex);
            fail("Request failed");
        }
    }

    private boolean matches(InventoryMetaItem item) {
        return matches(recipe,fillet,item);
    }

    static boolean matches(Recipe recipe,CookCut fillet,InventoryMetaItem item) {
        if (item.isUnfinished()) return false;
        if (fillet!=null) return fillet.matches(item);
        if (item.getType()!=recipe.getIcon()) return false;
        String name=recipe.getName();
        if (CookIngredientFilter.sameProduct(name,item) || CookIngredientFilter.sameProduct("raw "+name,item)) return true;
        String base=CookIngredientFilter.product(item.getBaseName());
        if (name.equalsIgnoreCase("dough"))
            return base.matches("(?i)((barley|wheat|rye|oat|corn) dough|dough, (barley|wheat|rye|oat|corn))");
        if (name.equalsIgnoreCase("raw rat on a stick")) return base.equalsIgnoreCase("raw rat-on-a-stick");
        if (name.equalsIgnoreCase("raw sheep spit")) return base.equalsIgnoreCase("raw lamb spit");
        return name.equalsIgnoreCase("fruit-ade") && base.toLowerCase(Locale.ROOT).endsWith("ade");
    }

    // The creation and consumption messages may arrive in either order. The
    // server sends no transaction ID, so never guess between several results.
    private boolean observe(CookTargets t,CookOutput.Transport wire,long now) {
        InventoryMetaItem target=t.items.get(ids[1]);
        boolean transformed=!paired && target!=null && !lines[1].matches(target) && matches(target);
        boolean cuttingFish=CookPreparations.fish(recipe);
        if (!consumed && t.nodes.containsKey(parents[1]) && (target==null || target.getWeight()<oldWeight || transformed)) {
            // A single inventory refresh can cover several filetFish ticks.
            if(cuttingFish && target!=null && CookJug.grams(target)>=CookPreparations.FILLET_GRAMS) {
                oldWeight=target.getWeight();
                confirmedCuts=expected-CookPreparations.portions(recipe,CookJug.grams(target));
            } else {
                consumed=true;
                confirmedCuts=expected;
            }
            deadline=now+CookOutput.TIMEOUT;
        }
        for (InventoryMetaItem item:t.inventory(t.main.id)) {
            long id=item.getId();
            // A new row's material can arrive in a later update. Only mark an
            // ID as seen once its complete attributes match the expected output.
            if ((!before.contains(id) || transformed && id==ids[1]) && matches(item)) {
                before.add(id);
                candidates.putIfAbsent(id,now);
            }
        }
        candidates.entrySet().removeIf(e->!cuttingFish && now-e.getValue()>CookOutput.TIMEOUT || !t.items.containsKey(e.getKey())
                || !Objects.equals(t.parents.get(e.getKey()),t.main.id) || !matches(t.items.get(e.getKey())));
        if (streamFish) return streamFillets(t,wire,now);
        if (!consumed || candidates.size()<expected) {
            if (now>=deadline) return fail(consumed?"Result not found":"Cooking unconfirmed");
            return false;
        }
        if (candidates.size()>expected) return fail("Several possible results");
        remainingResults.addAll(candidates.keySet());
        return deliverNext(t,wire,now);
    }

    private boolean streamFillets(CookTargets t,CookOutput.Transport wire,long now) {
        // A new ID can precede its weight update. Never choose between
        // competing IDs or send more fillets than the source fish has lost.
        if (candidates.size()>expected-routed) return fail("Several possible results");
        int ready=confirmedCuts-routed;
        if (candidates.size()<=ready) {
            for (long id:candidates.keySet()) {
                if (!deliver(t,wire,now,id)) return false;
                routed++;
            }
            candidates.clear();
        }
        // A late item may have a later delivery deadline than its weight tick.
        if (deliveries.isEmpty() && now>=deadline) {
            if (candidates.size()>1) return fail("Several possible results");
            return fail(consumed?"Result not found":"Cooking unconfirmed");
        }
        return false;
    }

    private boolean deliverNext(CookTargets t,CookOutput.Transport wire,long now) {
        while (!remainingResults.isEmpty()) {
            long id=remainingResults.removeFirst();
            if (distribution==null && Objects.equals(t.parents.get(id),destination)) continue;
            deliver(t,wire,now,id);
            return false;
        }
        return true;
    }

    static final class Delivery {
        final long id,to,source,revision,deadline;
        Delivery(CookTargets t,long id,long to,long now) {
            this.id=id;
            this.to=to;
            source=t.main.id;
            revision=t.revision;
            deadline=now+CookOutput.TIMEOUT;
        }
        boolean confirmed(CookTargets t) {
            // An FSB absorbs the physical ID before its stock row updates.
            Long parent=t.parents.get(id);
            return Objects.equals(parent,to) || t.revision>revision && t.mainAvailable &&
                    t.main.id==source && !Objects.equals(parent,source);
        }
    }

    private boolean full(Delivery delivery) {
        blocked=delivery;
        return fail("Output full");
    }

    private boolean deliver(CookTargets t,CookOutput.Transport wire,long now,long result) {
        InventoryMetaItem item=t.items.get(result);
        if (item==null || !matches(item)) return fail("Result not found");
        if (!Objects.equals(t.parents.get(result),t.main.id)) return fail("Result not found");
        long to=destination;
        if (distribution!=null) {
            List<Long> free=distribution.available(t,null,fillet);
            if (free.isEmpty()) return fail(distribution.key==null?"No empty pans":"Distribution complete");
            to=free.get(0);
        }
        CookTargets.Node node=t.nodes.get(to);
        if (node==null) return fail("Out of reach");
        if (node.closed) return fail("Open inventory");
        Delivery delivery=new Delivery(t,result,to,now);
        if (node.playerInventory?t.mainSlots()==0:node.bin==CookRules.Bin.OTHER && t.inventory(to).size()>=100)
            return full(delivery);
        String issue=CookRules.rejection(item.getType(),item.getBaseName(),item.getRarity(),item.getAuxData(),node);
        if (!issue.isEmpty()) return fail(issue);
        request(()->wire.move(delivery.to,result));
        if (failed()) return false;
        deliveries.add(delivery);
        return true;
    }

    // Each fillet has its own receipt and timeout. Later cuts cannot extend a
    // stalled move, and a slow receipt does not hold up the next fillet.
    private boolean checkDeliveries(CookTargets t,long now) {
        for (Iterator<Delivery> it=deliveries.iterator();it.hasNext();) {
            Delivery delivery=it.next();
            if (delivery.confirmed(t)) {
                if (distribution!=null) distribution.received(delivery.to,now);
                it.remove();
            } else if (!t.nodes.containsKey(delivery.to)) {
                return fail("Out of reach");
            } else if (now>=delivery.deadline) {
                if (!t.mainAvailable || t.main.id!=delivery.source) return fail("Delivery unconfirmed");
                return full(delivery);
            }
        }
        return true;
    }
}
