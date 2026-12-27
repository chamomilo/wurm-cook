package com.wurmonline.client.renderer.gui;

import com.wurmonline.client.game.inventory.InventoryMetaItem;
import java.util.*;

/** A transfer uses the open recipe step and never invokes its crafting action. */
final class CookTakeOut {
    static final int LIMIT=8;
    static final long INTERVAL=200;
    final Recipe recipe;
    final String name;
    private final CookCut cut;
    private final CookIngredientFilter prepared;
    private final String grain;
    static final String SLOT="take.result";
    final CookRecipes.Line product;
    boolean liquid;
    private final long preferredOwner;
    private long latest;
    long destination,receiving;
    CookDistribution group;
    CookChoices.Option selected;
    final List<InventoryMetaItem> results=new ArrayList<>();
    private final List<Move> available=new ArrayList<>();
    private final Deque<Move> queue=new ArrayDeque<>();
    private final Map<Long,Move> sent=new HashMap<>();
    private long revision=-1;

    private String issue="",failure="";
    private long failureUntil;
    private int ready;

    CookTakeOut(CookRecipes recipes,long source,long destination) {
        recipe=recipes.current();
        name=recipes.currentName();
        cut=recipes.resultCut();
        prepared=recipes.preparedResult();
        grain=recipes.resultGrain();
        preferredOwner=source;
        this.destination=destination;
        product=new CookRecipes.Line("Result",name,CookRecipes.Zone.INGREDIENT,recipe.getIcon(),null,this::matches);
        product.ratio=recipes.parentRatio();
        liquid=product.ratio>0 || CookRules.liquid(recipe.getIcon(),recipe.getName()) ||
                CookRules.liquid(CookProducts.icon(recipe.getName()),recipe.getName());
    }

    // Only a new or increased result in an already visible inventory is evidence
    // of production. Opening a barrel of older stock must not make it the latest.
    static final class History {
        private short recipe;
        private String name;
        private long revision=-1;
        private final Map<String,Long> latest=new HashMap<>();
        private String confirmed;
        void confirm(Recipe recipe,String name,long id) {
            if (id<=0) return;
            confirmed=recipe.getRecipeId()+"/"+name;
            latest.put(confirmed,id);
        }
        private final Map<Long,Integer> amounts=new HashMap<>();
        private final Set<Long> loaded=new HashSet<>();
        long observe(CookRecipes recipes,CookTargets t,long vessel) {
            if (recipes.current()==null) return 0;
            if (recipe!=recipes.current().getRecipeId() || !recipes.currentName().equals(name)) {
                recipe=recipes.current().getRecipeId();
                name=recipes.currentName();
                amounts.clear();loaded.clear();revision=-1;
            }
            String key=recipe+"/"+name;
            if (revision==t.revision) return latest.getOrDefault(key,0L);
            revision=t.revision;
            Map<Long,Integer> current=new HashMap<>();
            long candidate=0;
            for (InventoryMetaItem item:t.items.values()) {
                long id=item.getId(),owner=t.parents.getOrDefault(id,0L);
                if (id<=0 || !recipes.matchesResult(item)) continue;
                int weight=CookJug.grams(item);
                current.put(id,weight);
                if (loaded.contains(owner) && weight>amounts.getOrDefault(id,-1) &&
                        (candidate==0 || owner==vessel)) candidate=id;
            }
            if (candidate!=0 && !key.equals(confirmed)) latest.put(key,candidate);
            confirmed=null;
            amounts.clear();amounts.putAll(current);
            loaded.clear();
            for (CookTargets.Node node:t.nodes.values())
                if (!node.closed && !CookScan.unloaded(t,node.id)) loaded.add(node.id);
            return latest.getOrDefault(key,0L);
        }
    }

    void open(CookTargets t,long recent) {
        latest=recent;
        t.choices.clearSupply(SLOT);
        changed();
    }

    private boolean matches(InventoryMetaItem item) {
        if (item==null || item.getId()<=0 || item.isUnfinished()) return false;
        if (grain!=null && !CookIngredientFilter.sameProduct(name,item)) return false;
        if (cut!=null) return cut.matches(item);
        if (prepared!=null) return prepared.matches(item.getBaseName());
        if ("Bread".equalsIgnoreCase(recipe.getName())) return CookBread.loaf(item);
        return CookPair.matches(recipe,null,item);
    }

    void changed() { revision=-1;failure=""; }

    void choose(CookTargets.Node node) {
        if (busy() || !node.storage) return;
        destination=node.id;
        group=null;
        changed();
    }

    boolean checked(CookInventory.Row row) { return group!=null && group.key.equals(row.key); }
    void toggle(CookInventory.Row row,CookRecipes recipes) {
        if (busy()) return;
        group=checked(row)?null:new CookDistribution(destination,row,recipes);
        changed();
    }

    List<CookChoices.Option> sources(CookTargets t) {
        List<CookChoices.Option> rows=new ArrayList<>();
        List<CookChoices.Option> matches=t.choices.list(t,product);
        // A custom recipe can use a different icon from the finished liquid.
        if (!liquid) for (CookChoices.Option option:matches) {
            InventoryMetaItem item=t.items.get(option.id);
            if (item!=null && CookRules.liquid(item.getType(),item.getBaseName())) {liquid=true;break;}
        }
        for (CookChoices.Option option:matches) {
            long owner=t.parents.get(option.id);
            CookTargets.Node node=t.nodes.get(owner);
            if (node==null || node.closed || CookJug.isJug(node.base) || group!=null && group.contains(t,owner)) continue;
            if (liquid && (option.weight<=0 || t.bulk(option.id))) continue;
            rows.add(option);
        }
        return rows;
    }

    private static String unavailable(CookTargets t,long id) {
        CookTargets.Node node=t.nodes.get(id);
        if (node==null || !node.storage || node.playerInventory && !t.mainAvailable) return "Out of reach";
        return node.closed?"Open inventory":"";
    }

    private boolean member(CookTargets t,long dest) {
        if (group==null) return dest==destination;
        if (group.parent!=destination && !t.inside(group.parent,destination) ||
                !group.contains(t,dest) || !unavailable(t,dest).isEmpty() || CookScan.unloaded(t,dest) ||
                t.items.get(dest).isUnfinished() || room(t,t.nodes.get(dest))==0) return false;
        for (InventoryMetaItem item:t.inventory(dest)) if (matches(item)) return false;
        return true;
    }

    private List<Long> destinations(CookTargets t) {
        if (group==null) return Collections.singletonList(destination);
        List<Long> rows=new ArrayList<>();
        for (InventoryMetaItem item:t.inventory(group.parent)) {
            long id=item.getId();
            if (member(t,id) && sent.values().stream().noneMatch(m->m.to==id) &&
                    (!liquid || CookExact.free(t,id)>0)) rows.add(id);
        }
        rows.sort(Comparator.comparingDouble((Long id)->-t.items.get(id).getQuality()).thenComparingLong(id->id));
        return rows;
    }

    private static int room(CookTargets t,CookTargets.Node dest) {
        if (dest.playerInventory) return t.mainSlots();
        return dest.bin==CookRules.Bin.OTHER?Math.max(0,100-t.inventory(dest.id).size()):Integer.MAX_VALUE;
    }

    private String rejection(CookTargets t,InventoryMetaItem item,long destId) {
        if (item.getId()==destId || t.inside(destId,item.getId()) ||
                Objects.equals(t.parents.get(item.getId()),destId)) return "Already here";
        if (sent.containsKey(item.getId())) return "Waiting for inventory";
        if (t.bulk(item.getId()) && (CookBulk.count(item)==0 || item.getWeight()<=0)) return "Empty";
        String problem=unavailable(t,destId);
        if (!problem.isEmpty()) return problem;
        CookTargets.Node dest=t.nodes.get(destId);
        if (room(t,dest)==0) return "Output full";
        return CookRules.rejection(item.getType(),item.getBaseName(),item.getRarity(),item.getAuxData(),dest);
    }

    void refresh(CookTargets t,long now) {
        if (revision==t.revision) return;
        revision=t.revision;
        results.clear();available.clear();ready=0;
        sent.values().removeIf(m->now>=m.deadline || !Objects.equals(t.parents.get(m.id),m.owner));
        List<CookChoices.Option> options=sources(t);
        selected=t.choices.picked(SLOT,options,t);
        // Keep the full picker available when a selected source disappears.
        // Automatic selection prefers the last observed result, then the active vessel.
        for (CookChoices.Option option:options) {
            if (!t.choices.includes(SLOT,option,t)) continue;
            results.add(t.items.get(option.id));
        }
        final long first=selected==null?latest:selected.id;
        results.sort(Comparator.comparingInt((InventoryMetaItem i)->i.getId()==first?0:
                selected==null && t.inside(i.getId(),preferredOwner)?1:2));
        issue=unavailable(t,destination);
        List<Long> destinations=issue.isEmpty()?destinations(t):Collections.emptyList();
        receiving=destinations.isEmpty()?0:destinations.get(0);
        if (issue.isEmpty()) issue=destinations.isEmpty()?"Distribution complete":"Result not found";
        long show=results.isEmpty()?0:results.get(0).getId();
        int limit=receiving==0?0:group==null?room(t,t.nodes.get(receiving)):destinations.size();
        if (receiving!=0 && limit==0 && !results.isEmpty()) issue="Output full";
        for (InventoryMetaItem item:results) {
            if (ready>=limit) break;
            long target=group==null?destination:destinations.get(ready);
            String reason=rejection(t,item,target);
            if (!reason.isEmpty()) {
                if (ready==0) issue=reason;
                continue;
            }
            if (ready==0) show=item.getId();
            issue="";
            if (liquid) break;
            int units=t.bulk(item.getId())?Math.max(1,CookBulk.count(item)):1;
            units=Math.min(units,limit-ready);
            for (int i=0;i<units && available.size()<LIMIT;i++)
                available.add(new Move(item.getId(),t.parents.get(item.getId()),group==null?destination:destinations.get(ready+i)));
            ready+=units;
        }
        selected=null;
        for (CookChoices.Option option:options) if (option.id==show) {selected=option;break;}
    }

    int count() { return available.size(); }
    int ready() { return ready; }
    int remaining() { return queue.size(); }
    boolean busy() { return !queue.isEmpty(); }
    String status(long now) {
        if (busy()) return "Moving…";
        return now<failureUntil && !failure.isEmpty()?failure:issue;
    }
    long nextCheck() {
        Move move=queue.peekFirst();
        return move==null?Long.MAX_VALUE:move.checkAt;
    }

    // Reserve physical IDs and their original parents on click. Never refill a
    // batch from fresh arrivals or a different vessel while a move is in flight.
    void start(CookTargets t,CookOutput.Transport wire,int count,long now) {
        if (busy() || liquid) return;
        long shown=selected==null?0:selected.id,receiver=receiving;
        refresh(t,now);
        if (liquid || selected==null || selected.id!=shown || receiver!=receiving) return;
        failure="";
        for (int i=0;i<Math.min(count,available.size());i++) queue.addLast(available.get(i));
        advance(t,wire,now);
    }

    void stop(CookBulk bulk) {
        if (!busy()) return;
        Move head=queue.getFirst();
        if (head.started && head.withdrawal) bulk.skipPending(head.id,()->sent.remove(head.id));
        queue.clear();
        revision=-1;
    }

    private void fail(String reason,long now) {
        queue.clear();
        failure=reason;
        failureUntil=now+4000;
        revision=-1;
    }

    void advance(CookTargets t,CookOutput.Transport wire,long now) {
        if (queue.isEmpty() || now<nextCheck()) return;
        String problem=unavailable(t,destination);
        if (!problem.isEmpty()) { fail(problem,now);return; }
        Move head=queue.getFirst();
        if (head.started) {
            if (!t.nodes.containsKey(head.owner)) {fail("Out of reach",now);return;}
            if ((head.deposit || head.withdrawal) && !head.leftSource(t)) {
                problem=unavailable(t,head.to);
                if (!problem.isEmpty()) fail(problem,now);
                else if (!head.deposit && now>=head.deadline) fail("Transfer unconfirmed",now);
                else head.checkAt=now+50;
                return;
            }
            if (head.deposit || head.withdrawal) sent.remove(head.id);
            queue.removeFirst();
            revision=-1;
            if (queue.isEmpty()) return;
            head=queue.getFirst();
        }
        InventoryMetaItem item=t.items.get(head.id);
        if (!matches(item) || !Objects.equals(t.parents.get(head.id),head.owner)) {fail("Result not found",now);return;}
        if (liquid || CookRules.liquid(item.getType(),item.getBaseName())) {fail("Measuring jug",now);return;}
        if (!member(t,head.to)) {fail("Distribution complete",now);return;}
        problem=rejection(t,item,head.to);
        if (!problem.isEmpty()) {fail(problem,now);return;}
        head.started=true;
        head.withdrawal=t.bulk(head.id);
        head.deposit=t.nodes.get(head.to).bin!=CookRules.Bin.OTHER;
        head.sentRevision=t.revision;
        head.units=CookBulk.count(item);
        head.weight=item.getWeight();
        head.checkAt=now+INTERVAL;
        head.deadline=now+CookOutput.TIMEOUT;
        // Ordinary transfers have a fixed slot. Guard against reselecting a
        // stale ID if the inventory update arrives after that slot has ended.
        sent.put(head.id,head);
        try {wire.move(head.to,head.id);}
        catch (RuntimeException error) {fail("Transfer unconfirmed",now);}
    }

    private static final class Move {
        final long id,owner,to;
        long checkAt,deadline,sentRevision;
        boolean started,withdrawal,deposit;
        int units;
        float weight;
        Move(long id,long owner,long to) {this.id=id;this.owner=owner;this.to=to;}

        boolean leftSource(CookTargets t) {
            // Like CookPair.Delivery, check the original parent in a fresh,
            // still accessible inventory. The bin may never show this ID.
            if (t.revision<=sentRevision) return false;
            if (!Objects.equals(t.parents.get(id),owner)) return true;
            if (!withdrawal) return false;
            InventoryMetaItem row=t.items.get(id);
            int current=CookBulk.count(row);
            return units>0 && current>=0?current<units:row.getWeight()<weight;
        }
    }
}
