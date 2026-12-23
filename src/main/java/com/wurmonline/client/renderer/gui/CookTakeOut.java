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
    long source,destination;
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
        name=recipes.stepName(recipes.path.size()-1);
        cut=recipes.resultCut();
        prepared=CookIngredientFilter.prepared(recipe.getName());
        this.source=source;
        this.destination=destination;
    }

    private boolean matches(InventoryMetaItem item) {
        if (item==null || item.getId()<=0 || item.isUnfinished()) return false;
        if (cut!=null) return cut.matches(item);
        if (prepared!=null && prepared.matches(item.getBaseName())) return true;
        if ("Bread".equalsIgnoreCase(recipe.getName())) return CookBread.loaf(item);
        // A hand preparation can yield a "raw" variant. A heat recipe must
        // not collect that precursor (e.g. raw meatballs) as a finished dish.
        if (!recipe.getCookers().isEmpty() && item.getBaseName().regionMatches(true,0,"raw ",0,4)
                && !recipe.getName().regionMatches(true,0,"raw ",0,4)) return false;
        if (recipe.getIcon()==0) return CookIngredientFilter.sameProduct(recipe.getName(),item);
        return CookPair.matches(recipe,null,item);
    }

    void choose(boolean from,CookTargets.Node node) {
        if (busy() || !node.storage) return;
        if (from) source=node.id;
        else destination=node.id;
        revision=-1;
        failure="";
    }

    private static String unavailable(CookTargets t,long id) {
        CookTargets.Node node=t.nodes.get(id);
        if (node==null || !node.storage || node.playerInventory && !t.mainAvailable) return "Out of reach";
        return node.closed?"Open inventory":"";
    }

    private boolean child(CookTargets t,long id) {
        CookTargets.Node node=t.nodes.get(id);
        return node!=null && node.storage && !node.closed && id!=destination &&
                Objects.equals(t.parents.get(id),source) && !t.items.get(id).isUnfinished();
    }

    private static int room(CookTargets t,CookTargets.Node dest) {
        if (dest.playerInventory) return t.mainSlots();
        return dest.bin==CookRules.Bin.OTHER?Math.max(0,100-t.inventory(dest.id).size()):Integer.MAX_VALUE;
    }

    String rejection(CookTargets t,InventoryMetaItem item) {
        if (item.getId()==destination || t.inside(destination,item.getId()) ||
                Objects.equals(t.parents.get(item.getId()),destination)) return "Already here";
        if (sent.containsKey(item.getId())) return "Waiting for inventory";
        if (t.bulk(item.getId()) && (CookBulk.count(item)==0 || item.getWeight()<=0)) return "Empty";
        String problem=unavailable(t,destination);
        if (!problem.isEmpty()) return problem;
        CookTargets.Node dest=t.nodes.get(destination);
        if (room(t,dest)==0) return "Output full";
        return CookRules.rejection(item.getType(),item.getBaseName(),item.getRarity(),item.getAuxData(),dest);
    }

    // Include loose results and the contents of the selected inventory's containers.
    // A collapsed table group is a display construct, never a move target or item ID.
    void refresh(CookTargets t,long now) {
        if (revision==t.revision) return;
        revision=t.revision;
        results.clear();
        available.clear();
        ready=0;
        sent.values().removeIf(m->now>=m.deadline || !Objects.equals(t.parents.get(m.id),m.owner));
        issue=unavailable(t,source);
        if (!issue.isEmpty()) return;
        boolean alreadyHere=false;
        for (InventoryMetaItem item:t.inventory(source)) {
            if (matches(item)) {
                if (source==destination) alreadyHere=true;
                else results.add(item);
            }
            if (child(t,item.getId()))
                for (InventoryMetaItem inside:t.inventory(item.getId())) if (matches(inside)) results.add(inside);
        }
        results.sort(Comparator.comparingDouble(InventoryMetaItem::getQuality).reversed()
                .thenComparingLong(InventoryMetaItem::getId));
        issue=unavailable(t,destination);
        if (!issue.isEmpty()) return;
        issue=alreadyHere?"Already here":"Result not found";
        int limit=Math.min(LIMIT,room(t,t.nodes.get(destination)));
        for (InventoryMetaItem item:results) {
            String reason=rejection(t,item);
            if (!reason.isEmpty()) {
                if (available.isEmpty()) issue=reason;
                continue;
            }
            issue="";
            int units=t.bulk(item.getId())?Math.max(1,CookBulk.count(item)):1;
            ready+=units;
            for (int i=0;i<units && available.size()<limit;i++)
                available.add(new Move(item.getId(),t.parents.get(item.getId())));
        }
        ready=Math.min(ready,room(t,t.nodes.get(destination)));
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
        if (busy()) return;
        refresh(t,now);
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
        String problem=unavailable(t,source);
        if (!problem.isEmpty()) { fail(problem,now);return; }
        Move head=queue.getFirst();
        if (head.started) {
            if (head.owner!=source && !child(t,head.owner)) {fail("Out of reach",now);return;}
            if ((head.deposit || head.withdrawal) && !head.leftSource(t)) {
                problem=unavailable(t,destination);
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
        if (!matches(item) || !Objects.equals(t.parents.get(head.id),head.owner) ||
                head.owner!=source && !child(t,head.owner)) {fail("Result not found",now);return;}
        problem=rejection(t,item);
        if (!problem.isEmpty()) {fail(problem,now);return;}
        head.started=true;
        head.withdrawal=t.bulk(head.id);
        head.deposit=t.nodes.get(destination).bin!=CookRules.Bin.OTHER;
        head.sentRevision=t.revision;
        head.units=CookBulk.count(item);
        head.weight=item.getWeight();
        head.checkAt=now+INTERVAL;
        head.deadline=now+CookOutput.TIMEOUT;
        // Ordinary transfers have a fixed slot. Guard against reselecting a
        // stale ID if the inventory update arrives after that slot has ended.
        sent.put(head.id,head);
        try {wire.move(destination,head.id);}
        catch (RuntimeException error) {fail("Transfer unconfirmed",now);}
    }

    private static final class Move {
        final long id,owner;
        long checkAt,deadline,sentRevision;
        boolean started,withdrawal,deposit;
        int units;
        float weight;
        Move(long id,long owner) {this.id=id;this.owner=owner;}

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
