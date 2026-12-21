package com.wurmonline.client.renderer.gui;

import com.wurmonline.client.game.inventory.InventoryMetaItem;
import java.util.*;
import java.util.function.BiConsumer;

/** One click, one active-on-target action and one result. The book can change while the server replies. */
final class CookPair {
    final Recipe recipe;
    private long destination;
    private boolean distribute;
    private final BiConsumer<Long,Long> cook;
    private final CookRecipes.Line[] lines;
    private final long[] ids,parents;
    private final Set<Long> before=new HashSet<>(),origins=new HashSet<>();
    private final Map<Long,Long> candidates=new HashMap<>();
    private int withdrawing=-1;
    private float oldWeight;
    private int oldCount;
    private byte material,rarity;
    private final boolean paired;
    private long deadline;
    private boolean sent,consumed;
    private final boolean[] staged=new boolean[2];
    long result;
    private long to,stockBefore;
    private int resultGrams;
    private boolean merged;
    String error="";
    boolean failed() { return !error.isEmpty(); }
    long destination() { return destination; }
    boolean distributed() { return distribute; }
    String progress() {
        if (result!=0) return "Delivering result";
        if (sent) return "Cooking…";
        return "Moving ingredient";
    }
    String ingredient() { return withdrawing<0?"":" "+(paired?withdrawing+1:1); }
    private boolean fail(String message) { error=message;return false; }

    CookPair(CookTargets t,CookRecipes recipes,CookContents live,long active,boolean distribute,BiConsumer<Long,Long> cook) {
        this.recipe=recipes.current();
        this.destination=live.vessel;
        this.distribute=distribute;
        this.cook=cook;
        paired=recipes.paired();
        ids=new long[]{active,live.targetItem};
        parents=new long[]{active==0?0L:t.parents.get(active),t.parents.get(ids[1])};
        lines=new CookRecipes.Line[]{null,live.byId.get(ids[1]).line};
        if (paired) lines[0]=live.byId.get(active).line;
        else for (CookRecipes.Line line:recipes.currentLines)
            if (line.zone==CookRecipes.Zone.TOOL) {lines[0]=line;break;}
    }

    // Only immediate children of the selected output. Never use a pan in a different oven.
    static List<Long> pans(CookTargets t,long owner,boolean emptyOnly) {
        List<Long> found=new ArrayList<>();
        for (InventoryMetaItem item:t.inventory(owner)) {
            long id=item.getId();
            if (!t.nodes.containsKey(id) || item.isUnfinished() || emptyOnly && !t.inventory(id).isEmpty()) continue;
            if (item.getType()==784 || "frying pan".equalsIgnoreCase(item.getBaseName()) ||
                    "sauce pan".equalsIgnoreCase(item.getBaseName())) found.add(id);
        }
        Collections.sort(found);
        return found;
    }

    static int slots(CookTargets t,long active,long target) {
        return 1+(t.bulk(active)?1:0)+(t.bulk(target)?1:0);
    }

    static String blocker(CookTargets t,Recipe recipe,long owner,boolean distribute,long active,long target) {
        if (t.mainSlots()<slots(t,active,target)) return "Free inventory slots";
        if (distribute) {
            List<Long> free=pans(t,owner,true);
            if (free.isEmpty()) return "No empty pans";
            owner=free.get(0);
        }
        CookTargets.Node node=t.nodes.get(owner);
        if (node==null) return "Out of reach";
        if (node.closed) return "Open inventory";
        if (!node.playerInventory && node.bin==CookRules.Bin.OTHER && t.inventory(owner).size()>=100)
            return "Output full";
        return CookRules.rejection(recipe.getIcon(),recipe.getName(),0,0,node);
    }

    private void snapshot(CookTargets t) {
        before.clear();
        before.addAll(t.items.keySet());
    }

    // Both messages are required. A stack can remain visible with a smaller
    // count, and the new physical item can arrive before that update.
    private boolean withdraw(CookTargets t) {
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
                    item.getMaterialId()!=material || item.getRarity()!=rarity) continue;
            if (fresh!=0) return false;
            fresh=id;
        }
        if (fresh==0) return false;
        ids[withdrawing]=fresh;
        parents[withdrawing]=t.main.id;
        staged[withdrawing]=true;
        withdrawing=-1;
        return true;
    }

    void keepWithdrawals(CookTargets t) {
        if (!paired) return;
        for (int i=0;i<2;i++) if (staged[i] && Objects.equals(t.parents.get(ids[i]),t.main.id)) {
            for (CookChoices.Option item:t.choices.list(t,lines[i])) if (item.id==ids[i])
                t.choices.chooseSupply(CookJug.slot(recipe,i,lines[i]),t.main.id,item);
        }
    }

    boolean advance(CookTargets t,CookOutput.Transport wire,long now) {
        if (result!=0) return delivered(t,now);
        if (sent) return observe(t,wire,now);
        if (withdrawing>=0 && !withdraw(t)) {
            if (t.mainSlots()==0) return fail("Inventory full");
            if (now>=deadline) return fail("Transfer unconfirmed");
            return false;
        }
        if (failed()) return false;
        String issue=blocker(t,recipe,destination,distribute,ids[0],ids[1]);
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
        for (int i=0;i<2;i++) {
            if (!t.bulk(ids[i])) continue;
            withdrawing=i;
            InventoryMetaItem stock=t.items.get(ids[i]);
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
        origins.add(t.main.id);
        origins.add(parents[1]);
        if (t.parents.containsKey(parents[1])) origins.add(t.parents.get(parents[1]));
        if (CookRules.liquid(recipe.getIcon(),recipe.getName())) origins.add(parents[0]);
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
        if (item.getType()!=recipe.getIcon() || item.isUnfinished()) return false;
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
        if (failed() && now>deadline+CookOutput.TIMEOUT) return false;
        InventoryMetaItem target=t.items.get(ids[1]);
        boolean transformed=!paired && target!=null && !lines[1].matches(target) && matches(target);
        if (!consumed && t.nodes.containsKey(parents[1]) && (target==null || target.getWeight()<oldWeight || transformed)) {
            consumed=true;
            deadline=now+CookOutput.TIMEOUT;
        }
        for (long origin:origins) for (InventoryMetaItem item:t.inventory(origin)) {
            long id=item.getId();
            if ((before.add(id) || transformed && id==ids[1]) && matches(item)) candidates.putIfAbsent(id,now);
        }
        candidates.entrySet().removeIf(e->now-e.getValue()>CookOutput.TIMEOUT || !t.items.containsKey(e.getKey())
                || !origins.contains(t.parents.get(e.getKey())) || !matches(t.items.get(e.getKey())));
        if (!consumed || candidates.isEmpty()) {
            if (now>=deadline) return fail(consumed?"Result not found":"Cooking unconfirmed");
            return false;
        }
        if (candidates.size()>1) return fail("Several possible results");
        if (failed() && !"Result not found".equals(error) && !"Cooking unconfirmed".equals(error)) return false;
        result=candidates.keySet().iterator().next();
        if (failed()) return atDestination(t) || fail("Delivery unconfirmed");
        return deliver(t,wire,now);
    }

    void retry(CookTargets t,CookOutput.Transport wire,long owner,boolean distribute,long now) {
        this.destination=owner;
        this.distribute=distribute;
        error="";
        deliver(t,wire,now);
    }

    private boolean atDestination(CookTargets t) {
        Long parent=t.parents.get(result);
        if (parent==null) return false;
        return distribute?pans(t,destination,false).contains(parent):parent==destination;
    }

    private long matchingGrams(CookTargets t) {
        long grams=0;
        for (InventoryMetaItem item:t.inventory(to)) if (matches(item)) grams+=CookJug.grams(item);
        return grams;
    }

    private boolean deliver(CookTargets t,CookOutput.Transport wire,long now) {
        InventoryMetaItem item=t.items.get(result);
        if (item==null || !matches(item)) return fail("Result not found");
        if (atDestination(t)) return true;
        merged=false;
        to=destination;
        if (distribute) {
            List<Long> free=pans(t,destination,true);
            if (free.isEmpty()) return fail("No empty pans");
            to=free.get(0);
        }
        CookTargets.Node node=t.nodes.get(to);
        if (node==null) return fail("Out of reach");
        if (node.closed) return fail("Open inventory");
        if (node.playerInventory?t.mainSlots()==0:node.bin==CookRules.Bin.OTHER && t.inventory(to).size()>=100)
            return fail("Output full");
        String issue=CookRules.rejection(item.getType(),item.getBaseName(),item.getRarity(),item.getAuxData(),node);
        if (!issue.isEmpty()) return fail(issue);
        merged=node.bin!=CookRules.Bin.OTHER || CookRules.liquid(item.getType(),item.getBaseName());
        resultGrams=CookJug.grams(item);
        stockBefore=matchingGrams(t);
        deadline=now+CookOutput.TIMEOUT;
        request(()->wire.move(to,result));
        return false;
    }

    private boolean delivered(CookTargets t,long now) {
        if (atDestination(t)) return true;
        if (merged && resultGrams>0 && !t.items.containsKey(result) && t.nodes.containsKey(to) &&
                matchingGrams(t)-stockBefore==resultGrams) return true;
        if (!failed()) {
            if (!t.nodes.containsKey(to)) return fail("Out of reach");
            if (now>=deadline) return fail("Delivery unconfirmed");
        }
        return false;
    }
}
