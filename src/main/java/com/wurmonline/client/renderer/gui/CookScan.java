package com.wurmonline.client.renderer.gui;

import com.wurmonline.client.comm.SimpleServerConnectionClass;
import com.wurmonline.client.game.World;
import com.wurmonline.client.game.inventory.*;
import com.wurmonline.shared.constants.PlayerAction;
import java.util.*;
import java.util.logging.Logger;

/** HUD-thread inventory requests. The client manager owns the actual live item trees. */
public final class CookScan implements InventoryMetaListener {
    static final long STOP_MS=450, INTERVAL_MS=180, REPLY_WAIT_MS=1200, TIMEOUT_MS=8000;
    // Leave room for differences between the rendered and server positions
    // on new background requests. Already open views keep their normal reach.
    private static final float OPEN_RADIUS=5.5f;
    private static final Logger LOG=Logger.getLogger("wurm-cook");
    // HeadsUpDisplay.getSourceItemId() with no active tool. -10 is an
    // owner sentinel, not a valid source for the server's action handler.
    private static final long NO_SOURCE=-1L;
    private SimpleServerConnectionClass connection;
    private InventoryMetaWindowManager manager;
    private static final class OpenRequest {
        final long sentAt;
        final float distance, height;
        final String details;
        OpenRequest(CookTargets.Node node,long now) {
            sentAt=now;
            distance=node.distance;
            height=node.heightDelta;
            details=String.format(Locale.ROOT,"bin=%s icon=%d distance=%.2fm heightDelta=%.2fm name=%s",
                    node.bin,node.icon,distance,height,node.base.replace('\n',' ').replace('\r',' '));
        }
        boolean closer(CookTargets.Node node) {
            return node.distance<=distance-.5f || Math.abs(node.heightDelta)<=Math.abs(height)-.5f;
        }
    }
    private final Map<Long,OpenRequest> pending=new HashMap<>(), unanswered=new HashMap<>();
    private final Map<Long,InventoryMetaWindowView> hidden=new HashMap<>(), closing=new HashMap<>();
    private final Set<Long> nearby=new LinkedHashSet<>();
    private final Set<Long> queue=new LinkedHashSet<>();
    private final Set<Long> attempted=new HashSet<>();
    private final Map<Long,Integer> bulkRows=new HashMap<>();
    private boolean active, requested, rebuild, dirty, sending;
    private float x,y,height;
    private int layer;
    private long stoppedAt, nextSend;

    // The client only forwards "has more items" to listeners. Remember these
    // markers even before Cooking opens, without keeping any closed window alive.
    private static final Map<InventoryMetaWindowView,Set<Long>> deferred=new WeakHashMap<>();
    static boolean unloaded(CookTargets targets,long id) {
        for (InventoryMetaWindowView view:targets.liveViews) {
            Set<Long> ids=deferred.get(view);
            if (ids!=null && ids.contains(id)) return true;
        }
        return false;
    }
    public static void more(InventoryMetaWindowView view,long parent,boolean present) {
        if (parent<=0 || view.getWindowId()>=1 && view.getWindowId()<=4) return;
        if (present) deferred.computeIfAbsent(view,k->new LinkedHashSet<>()).add(parent);
        else {
            Set<Long> ids=deferred.get(view);
            if (ids!=null) ids.remove(parent);
        }
    }

    // The player or the native preload setting may have expanded the same bag.
    public static void expanding(SimpleServerConnectionClass server,long window,long parent) {
        HeadsUpDisplay hud=WurmComponent.hud;
        if (deferred.isEmpty() || hud==null || hud.getWorld()==null || hud.getWorld().getServerConnection()!=server) return;
        InventoryMetaWindowControl live=hud.getWorld().getInventoryManager().getWindow(window);
        if (live instanceof InventoryMetaWindowView) more((InventoryMetaWindowView)live,parent,false);
    }

    private static CookScan current(HeadsUpDisplay hud) {
        RecipeListWindow book=hud==null?null:hud.getRecipeListWindow();
        return book!=null && book.getComponent() instanceof WurmCookWindow?
                ((WurmCookWindow)book.getComponent()).panel.scan:null;
    }

    // Called after the manager has registered the view but before the HUD
    // creates its ItemListWindow. Never capture by title or by proximity.
    public static boolean opened(HeadsUpDisplay hud,InventoryMetaWindowView view) {
        CookScan scan=current(hud);
        if (scan==null || scan.connection==null || hud.getWorld().getServerConnection()!=scan.connection ||
                scan.manager!=hud.getWorld().getInventoryManager() || scan.manager.getWindow(view.getWindowId())!=view ||
                scan.pending.remove(view.getWindowId())==null) return false;
        scan.hidden.put(view.getWindowId(),view);
        LOG.info("Cooking scan received inventory "+view.getWindowId());
        view.addItemListener(scan);
        scan.dirty=true;
        return true;
    }

    // The window, its rows and the contents of its bags may arrive on different ticks.
    @Override public void addInventoryItem(InventoryMetaItem item) {dirty=true;}
    @Override public void removeInventoryItem(InventoryMetaItem item) {dirty=true;}
    @Override public void updateInventoryItem(InventoryMetaItem item) {}
    @Override public void addFakeInventoryItem(long id) {}
    @Override public void removeFakeInventoryItem(long id) {}

    // An already watched object will not get a second OPEN reply. Relinquish
    // our watch before the player's OPEN and let the normal UI handle the reply.
    public static void manual(SimpleServerConnectionClass sender,long[] ids,PlayerAction action) {
        if (action==null || ids==null || action.getId()!=PlayerAction.OPEN.getId() &&
                action.getId()!=PlayerAction.DEFAULT_ACTION.getId()) return;
        CookScan scan=current(WurmComponent.hud);
        if (scan==null || scan.sending || scan.connection!=sender) return;
        for (long id:ids) {
            if (scan.nearby.contains(id)) scan.attempted.add(id);
            scan.queue.remove(id);
            scan.pending.remove(id);
            scan.unanswered.remove(id);
            scan.release(id);
        }
    }

    private void release(long id) {
        InventoryMetaWindowView owned=hidden.remove(id);
        if (owned==null) return;
        owned.removeItemListener(this);
        if (manager.getWindow(id)==owned) {
            closing.put(id,owned);
            connection.sendInventoryWindowClosed(id);
        }
    }

    /** True when a fresh local snapshot is needed before dispatch. */
    boolean update(World world,boolean visible,boolean working,boolean transferring,long now) {
        SimpleServerConnectionClass server=world==null?null:world.getServerConnection();
        if (server!=null && (!server.isLoggedIn() || server.getServerConnectionListener()==null)) server=null;
        if (server!=connection || server!=null && manager!=world.getInventoryManager()) {
            for (InventoryMetaWindowView view:hidden.values()) view.removeItemListener(this);
            connection=server;
            manager=server==null?null:world.getInventoryManager();
            active=rebuild=dirty=false;
            nearby.clear(); queue.clear(); attempted.clear(); bulkRows.clear();
            pending.clear(); unanswered.clear(); hidden.clear(); closing.clear();
            nextSend=stoppedAt=0;
        }
        if (server==null || manager==null) return false;
        if (!pending.isEmpty()) pending.entrySet().removeIf(e->{
            if (now-e.getValue().sentAt<TIMEOUT_MS) return false;
            unanswered.put(e.getKey(),e.getValue());
            LOG.info("Cooking scan no OPEN reply for "+e.getKey()+" "+e.getValue().details);
            return true;
        });
        if (!closing.isEmpty()) closing.entrySet().removeIf(e->manager.getWindow(e.getKey())!=e.getValue());
        if (!visible) {
            active=rebuild=requested=false;
            queue.clear(); nearby.clear(); attempted.clear(); bulkRows.clear();
            if (!transferring && !hidden.isEmpty())
                for (long id:new ArrayList<>(hidden.keySet())) release(id);
            return false;
        }
        if (!working) return false;
        float px=world.getPlayerPosX(),py=world.getPlayerPosY(),ph=world.getPlayerPosH();
        int pl=world.getPlayerLayer();
        if (!active || Math.abs(px-x)>.02f || Math.abs(py-y)>.02f || Math.abs(ph-height)>.05f || pl!=layer) {
            x=px; y=py; height=ph; layer=pl;
            stoppedAt=active?now+STOP_MS:now;
            active=requested=true;
            queue.clear();
        }
        if (requested && now>=stoppedAt) {
            requested=false;
            rebuild=true;
        }
        return rebuild || dirty;
    }

    void snapshot(CookTargets targets) {
        if (!active) return;
        if (dirty || rebuild) targets.choices.repick();
        dirty=false;
        nearby.clear();
        // Surface/cave layer alone does not distinguish storeys. Use a more
        // conservative envelope for unsolicited OPEN than for manual access.
        for (CookTargets.Node n:targets.nearby)
            if (n.id>0 && n.distance<=6f && Math.abs(n.heightDelta)<=2f) nearby.add(n.id);
        if (!hidden.isEmpty()) for (long id:new ArrayList<>(hidden.keySet())) {
            if (!nearby.contains(id) || manager.getWindow(id)!=hidden.get(id)) release(id);
        }
        if (requested) return;
        if (rebuild) attempted.clear();
        attempted.retainAll(nearby);
        // Reopening the book from the same spot cannot fix a rejected OPEN.
        // A manual open, approaching the object or leaving the area can.
        unanswered.keySet().retainAll(nearby);
        bulkRows.keySet().retainAll(nearby);
        // The world can deliver new ground objects after the first snapshot,
        // even while the player is stationary. Only request each closed ID once.
        queue.clear();
        // Bulk first, then ordinary containers, nearest first in each group.
        // OPEN on a populated hive can sting the character.
        for (boolean bulk:new boolean[]{true,false}) for (CookTargets.Node n:targets.nearby) {
            if (!nearby.contains(n.id) || (n.bin!=CookRules.Bin.OTHER)!=bulk || n.icon==287) continue;
            if (!n.closed && !closing.containsKey(n.id)) {
                unanswered.remove(n.id);
                if (!hidden.containsKey(n.id)) attempted.remove(n.id);
                if (bulk) {
                    int count=targets.inventory(n.id).size();
                    if (!Objects.equals(bulkRows.put(n.id,count),count))
                        LOG.info("Cooking scan "+n.bin+" "+n.id+" rows="+count);
                }
            } else {
                bulkRows.remove(n.id);
                if (n.distance>OPEN_RADIUS) continue;
                OpenRequest missed=unanswered.get(n.id);
                if (missed!=null) {
                    if (!missed.closer(n)) continue;
                    unanswered.remove(n.id);
                    attempted.remove(n.id);
                }
                if (pending.containsKey(n.id)) attempted.add(n.id);
                if (!attempted.contains(n.id)) queue.add(n.id);
            }
        }
        if (rebuild) LOG.info("Cooking scan nearby="+nearby.size()+" queued="+queue.size());
        rebuild=false;
    }

    // A nonzero destination limits new OPENs to the saved receiver. Keep
    // refreshing inventory rows the server has already offered in either mode.
    void dispatch(long now,CookTargets targets,long onlyDestination) {
        if (!active || requested || rebuild || now<nextSend) return;
        // A newly opened FSB may offer its root before sending any ingredients.
        if (!deferred.isEmpty() && expand(now,true)) return;
        if (!queue.isEmpty() && (onlyDestination==0 || queue.contains(onlyDestination)) &&
                !waitingForReply(now) && openNext(now,targets,onlyDestination)) return;
        if (!deferred.isEmpty()) expand(now,false);
    }

    // Let a normal reply stop the search. Keep tracking late replies for the
    // full timeout without blocking all other sources for eight seconds each.
    private boolean waitingForReply(long now) {
        for (Map.Entry<Long,OpenRequest> e:pending.entrySet())
            if (nearby.contains(e.getKey()) && now-e.getValue().sentAt<REPLY_WAIT_MS) return true;
        return false;
    }

    private boolean openNext(long now,CookTargets targets,long onlyDestination) {
        Iterator<Long> ids=queue.iterator();
        while (ids.hasNext()) {
            long id=ids.next();
            if (onlyDestination!=0 && id!=onlyDestination) continue;
            if (closing.containsKey(id) || pending.containsKey(id)) continue;
            ids.remove();
            CookTargets.Node node=targets.nodes.get(id);
            if (node==null || !node.closed || node.distance>OPEN_RADIUS ||
                    manager.getWindow(id) instanceof InventoryMetaWindowView) continue;
            nextSend=now+INTERVAL_MS;
            attempted.add(id);
            OpenRequest request=new OpenRequest(node,now);
            pending.put(id,request);
            sending=true;
            try {
                connection.sendAction(NO_SOURCE,new long[]{id},PlayerAction.OPEN);
                LOG.info("Cooking scan OPEN "+id+" "+request.details);
            }
            finally { sending=false; }
            return true;
        }
        return false;
    }

    private boolean expand(long now,boolean rootOnly) {
        Iterator<Map.Entry<InventoryMetaWindowView,Set<Long>>> windows=deferred.entrySet().iterator();
        while (windows.hasNext()) {
            Map.Entry<InventoryMetaWindowView,Set<Long>> entry=windows.next();
            if (entry.getValue().isEmpty()) { windows.remove(); continue; }
            InventoryMetaWindowView view=entry.getKey();
            long window=view.getWindowId();
            if (rootOnly && !entry.getValue().contains(window)) continue;
            if (view!=manager.getPlayerInventory() && view!=manager.getPlayerEquipment() &&
                    (!nearby.contains(window) || closing.containsKey(window) || manager.getWindow(window)!=view)) continue;
            Iterator<Long> parents=entry.getValue().iterator();
            while (parents.hasNext()) {
                long parent=parents.next();
                if (rootOnly && parent!=window) continue;
                parents.remove();
                InventoryMetaItem item=view.getItem(parent);
                if (item==null || !item.getChildren().isEmpty()) continue;
                nextSend=now+INTERVAL_MS;
                connection.sendOpenInventory(window,parent);
                return true;
            }
        }
        return false;
    }
}
