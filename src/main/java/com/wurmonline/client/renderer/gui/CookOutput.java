package com.wurmonline.client.renderer.gui;

import com.wurmonline.client.game.inventory.InventoryMetaItem;
import com.wurmonline.client.game.inventory.InventoryMetaListener;
import com.wurmonline.client.game.inventory.InventoryMetaWindowView;
import java.util.*;

/** One routing decision per actual item. Failed deliveries never resend the result. */
final class CookOutput implements InventoryMetaListener {
    private static final java.util.logging.Logger LOG=java.util.logging.Logger.getLogger("wurm-cook");
    interface Transport { void move(long destination, long id); }
    static final long TIMEOUT=5000;
    private final Transport wire;
    CookTakeOut.History results=new CookTakeOut.History();
    long destination=CookTargets.MAIN;
    String destinationName="Inventory";
    String status="";
    boolean armed;
    private final Map<Long,Pending> pending=new LinkedHashMap<>();
    private final Map<Long,FullOutput> fullOutputs=new HashMap<>();
    private final Map<Long,Sample> previous=new HashMap<>();
    private static final class Batch {
        final CookProducts.Expected product;
        long until;
        Batch(Recipe recipe) { product=new CookProducts.Expected(recipe); }
    }
    private final Map<Long,Batch> consumed=new HashMap<>();
    private final Map<Long,Sample> candidates=new HashMap<>();
    private long lastObserved;

    CookOutput(Transport wire) { this.wire=wire; }
    void select(CookTargets.Node node) {
        if (destination!=node.id) deliveredUntil=0;
        destination=node.id;
        destinationName=node.name;
        status="";
    }
    // The head is the only job allowed to observe receipts or touch the wire.
    // A job stays here during every withdrawal, action and delivery.
    private final Deque<CookPair> queue=new ArrayDeque<>();
    private CookPair cancelled;
    private long cancelledAt;
    boolean stopping() { return cancelled!=null; }
    CookPair current() { return queue.peekFirst(); }
    int queued() { return queue.size(); }
    boolean canQueue(int limit) { return pending.isEmpty() && queued()<limit; }
    boolean reserved(CookTargets t,long id) {
        if (queue.isEmpty() || id==0) return false;
        InventoryMetaItem stock=t.items.get(id);
        int units=stock!=null && t.bulk(id)?Math.max(1,CookBulk.count(stock)):1;
        for (CookPair job:queue) if (job.reserves(t,id) && --units==0) return true;
        return false;
    }
    CookPair at(int index) {
        for (CookPair job:queue) if (index--==0) return job;
        return null;
    }
    private final List<InventoryMetaWindowView> watched=new ArrayList<>();
    boolean changed;
    // Acknowledge inventory changes on the next HUD frame, never send a new
    // action inside the client's callback while its tree is still changing.
    @Override public void addInventoryItem(InventoryMetaItem item) {changed=true;}
    @Override public void removeInventoryItem(InventoryMetaItem item) {changed=true;}
    @Override public void updateInventoryItem(InventoryMetaItem item) {changed=true;}
    @Override public void addFakeInventoryItem(long id) {}
    @Override public void removeFakeInventoryItem(long id) {}
    private void stopWatching() {
        for (InventoryMetaWindowView view:watched) view.removeItemListener(this);
        watched.clear();
        changed=false;
    }
    void clearQueue() {
        stopWatching();
        cancelled=null;
        queue.clear();
    }
    boolean stopCurrent(CookBulk bulk,long now) {
        CookPair removed=queue.removeFirst();
        if (stopping()) return false; // Another press removes the next waiting job only.
        cancelled=removed;
        cancelledAt=now;
        cancelled.cancel(bulk);
        return cancelled.needsStop();
    }
    boolean readyAfterStop(CookTargets t,long now,boolean progressDone) {
        if (!stopping()) return true;
        if (cancelled.needsStop() && (!progressDone || now-cancelledAt<250)) return false;
        if (now-cancelledAt<TIMEOUT && !cancelled.movesSettled(t,now)) return false;
        stopWatching();
        cancelled=null;
        if (current()!=null) current().refreshSources(t);
        return true;
    }
    private long deliveredUntil;
    private long deliveredTo;
    private short deliveredRecipe;
    private String lastError="";
    private short failedRecipe;
    private long errorUntil;
    String failure(Recipe recipe) {
        return recipe!=null && failedRecipe==recipe.getRecipeId() && CookPanel.now()<errorUntil?lastError:"";
    }
    boolean delivered(Recipe recipe) {
        return recipe!=null && deliveredRecipe==recipe.getRecipeId() && deliveredTo==destination && CookPanel.now()<deliveredUntil;
    }
    private void failure(CookPair job,String reason,long now) {
        lastError=reason;
        failedRecipe=job.recipe.getRecipeId();
        errorUntil=now+4000;
        deliveredUntil=0;
    }

    // The server already refused this action. Do not send STOP or start the
    // next recipe inside textMessage. The next HUD tick rechecks its inputs.
    boolean reject(CookTargets t,String message,long now) {
        CookPair job=current();
        if (stopping() || job==null) return false;
        String reason=job.rejection(t,message);
        if (reason==null) return false;
        stopWatching();
        queue.removeFirst();
        job.keepWithdrawals(t);
        if (current()!=null) current().refreshSources(t);
        failure(job,reason,now);
        LOG.info("Cooking action rejected recipe="+job.recipe.getName()+" remaining="+queue.size()+" reason="+reason);
        return true;
    }
    boolean busy() { return stopping() || !queue.isEmpty() || !pending.isEmpty(); }
    boolean full(long owner) { return fullOutputs.containsKey(owner); }

    // The client has no reliable free-volume value for bulk storage. Keep the
    // refusal with this destination until its contents shrink or a late move lands.
    private static final class FullOutput {
        final long target,result;
        int slots;
        long grams,units;
        FullOutput(CookTargets t,long target,long result) {
            this.target=target;
            this.result=result;
            update(t);
        }
        boolean update(CookTargets t) {
            CookTargets.Node node=t.nodes.get(target);
            if (node==null || node.closed || node.playerInventory && !t.mainAvailable) return false;
            if (Objects.equals(t.parents.get(result),target)) return true;
            int count=t.inventory(target).size();
            long weight=0,amount=0;
            for (InventoryMetaItem item:t.inventory(target)) {
                weight+=CookJug.grams(item);
                if (node.bin!=CookRules.Bin.OTHER) amount+=Math.max(1,CookBulk.count(item));
            }
            boolean freed=weight<grams || amount<units || node.bin==CookRules.Bin.OTHER && count<slots;
            boolean arrived=node.bin!=CookRules.Bin.OTHER && (amount>units || weight>grams)
                    && t.mainAvailable && !t.items.containsKey(result);
            slots=count;
            grams=weight;
            units=amount;
            return freed || arrived;
        }
    }

    boolean enqueue(CookTargets t,CookPair job,int limit,long now) {
        if (!canQueue(limit) || full(job.destination()) || job.conflicts(t,this)) return false;
        queue.addLast(job);
        if (queue.size()==1) {
            arm(false,t);
            deliveredUntil=errorUntil=0;
            observePair(t,now);
        }
        // Starting the first job can fail immediately and clear the queue.
        return queue.peekLast()==job;
    }

    void observePair(CookTargets t,long now) {
        changed=false;
        fullOutputs.values().removeIf(block->block.update(t));
        if (stopping()) return;
        while (!queue.isEmpty()) {
            CookPair pair=current();
            if (watched.isEmpty()) {
                watched.addAll(t.liveViews);
                for (InventoryMetaWindowView view:watched) view.addItemListener(this);
            }
            if (pair.advance(t,wire,now)) {
                results.confirm(pair.recipe,pair.name,pair.lastResult);
                deliveredRecipe=pair.recipe.getRecipeId();
                deliveredTo=pair.destination();
                deliveredUntil=now+4000;
                stopWatching();
                queue.removeFirst();
                LOG.info("Cooking queue completed recipe="+pair.recipe.getName()+" remaining="+queue.size());
                if (!queue.isEmpty() && pair.singleUse()) {
                    lastError="Selected ingredient used. Queue cleared";
                    LOG.info("Cooking queue cleared remaining="+queue.size()+" reason="+lastError);
                    failedRecipe=deliveredRecipe;
                    errorUntil=now+4000;
                    queue.clear();
                }
                if (!queue.isEmpty()) current().refreshSources(t);
                continue;
            }
            if (!pair.failed()) return;
            LOG.info("Cooking queue stopped recipe="+pair.recipe.getName()+" stage="+pair.progress()+
                    " jobs="+queue.size()+" reason="+pair.error);
            if (pair.blocked!=null) {
                fullOutputs.put(pair.destination(),new FullOutput(t,pair.blocked.to,pair.blocked.id));
            } else {
                failure(pair,pair.error,now);
            }
            pair.keepWithdrawals(t);
            // A late reply cannot be safely attributed to another batch.
            clearQueue();
        }
    }

    static final class Pending {
        final long source,inventory,to,deadline;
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
        if (full(destination)) { status="Output full";return; }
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

    void check(CookTargets t,long now) {
        Iterator<Map.Entry<Long,Pending>> it=pending.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<Long,Pending> entry=it.next();
            long id=entry.getKey();
            Pending p=entry.getValue();
            Long at=t.parents.get(id);
            if (at!=null && at!=p.source || at==null && t.nodes.containsKey(p.source) && t.mainAvailable) {
                it.remove();
            } else if (now>=p.deadline) {
                if (at==null) status="Check destination";
                else if (p.to==p.inventory) status="Inventory refused";
                else if (!t.nodes.containsKey(p.to)) status="Out of reach";
                else {
                    status="Output full";
                    fullOutputs.put(p.to,new FullOutput(t,p.to,id));
                }
                it.remove();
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
        List<CookCut> cuts=new ArrayList<>();
        for (CookRecipes.Line line : recipes.currentLines) {
            if (line.cut!=null) cuts.add(line.cut);
            else if (line.filter!=null) filters.add(line.filter);
            else if (line.zone==CookRecipes.Zone.INGREDIENT) ingredients.add(line.icon);
            if (line.zone==CookRecipes.Zone.CONTAINER) vessels.add(line.icon);
        }
        consumed.values().removeIf(batch->batch.until<now);
        for (Map.Entry<Long,Sample> before : previous.entrySet()) {
            Sample s=before.getValue();
            if (!ingredients.contains(s.icon) && filters.stream().noneMatch(f->f.matches(s.name)) &&
                    cuts.stream().noneMatch(m->m.matches(s.icon,s.name,s.material,s.aux))) continue;
            InventoryMetaItem item=t.items.get(before.getKey());
            if (item==null || item.getWeight()<s.weight || item.getType()!=s.icon || !CookRules.sameBaseName(s.name,item.getBaseName())) {
                Batch batch=consumed.computeIfAbsent(s.parent,k->new Batch(recipes.current()));
                batch.until=now+2000;
                batch.product.include(s.name,s.material);
            }
        }
        // The server can report the new item before it removes the ingredients.
        candidates.values().removeIf(s->now-s.time>2000);
        for (InventoryMetaItem item : t.items.values()) {
            if (!recipes.matchesResult(item)) continue;
            long parent=t.parents.get(item.getId());
            CookTargets.Node source=t.nodes.get(parent);
            if (source==null || (vessels.isEmpty() ? parent!=t.main.id : !vessels.contains(source.icon))) continue;
            Sample old=previous.get(item.getId());
            if (old!=null && (old.parent!=parent || CookRules.sameBaseName(old.name,item.getBaseName()))) continue;
            candidates.put(item.getId(),new Sample(parent,item,now));
        }
        boolean found=false;
        for (Map.Entry<Long,Sample> candidate : candidates.entrySet()) {
            long id=candidate.getKey();
            Sample s=candidate.getValue();
            InventoryMetaItem item=t.items.get(id);
            Batch batch=consumed.get(s.parent);
            if (item==null || batch==null || !recipes.matchesResult(item) || s.icon!=item.getType() || s.parent!=t.parents.get(id)
                    || !CookRules.sameBaseName(s.name,item.getBaseName()) || !batch.product.accepts(item)) continue;
            results.confirm(recipes.current(),recipes.currentName(),id);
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
