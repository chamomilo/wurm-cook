package com.wurmonline.client.renderer.gui;

import com.wurmonline.client.comm.ServerConnectionListenerClass;
import com.wurmonline.client.game.World;
import com.wurmonline.client.game.inventory.*;
import com.wurmonline.client.renderer.ObjectData;
import com.wurmonline.client.renderer.cell.CreatureCellRenderable;
import com.wurmonline.client.renderer.cell.GroundItemCellRenderable;
import com.wurmonline.shared.constants.PlayerAction;
import com.wurmonline.shared.util.ItemTypeUtilites;
import java.lang.reflect.Field;
import java.util.*;

/** One snapshot of reachable roots and the inventory data the server has actually sent. */
final class CookTargets {
    static final long MAIN = -1L;
    static final long EQUIPMENT = -2L;
    private static final Field WINDOWS = CookRecipes.field(InventoryMetaWindowManager.class,"inventoryWindows");
    private static final Field GROUND = CookRecipes.field(ServerConnectionListenerClass.class,"groundItems");
    private static final Field DATA = CookRecipes.field(GroundItemCellRenderable.class,"item");
    static final class Node {
        final long id;
        final short icon;
        final String name, base;
        String alias;
        String model="";
        final CookRules.Bin bin;
        final boolean playerInventory;
        final boolean storage;
        final List<Node> children = new ArrayList<>();
        boolean closed;
        Boolean lit;
        float distance, heightDelta, quality, damage;
        Node(long id, int icon, String name, String base) {
            this(id,icon,name,base,false);
        }
        private Node(long id, int icon, String name, String base,boolean playerInventory) {
            this.id=id;
            this.icon=(short)icon;
            this.name=name;
            this.base=base;
            this.playerInventory=playerInventory;
            storage=playerInventory || CookRules.storage(icon,base);
            bin=CookRules.bin(icon,base);
        }
        String label() {
            String suffix = quality>0 ? String.format(Locale.ROOT,"   QL %.2f",quality) : "";
            if (distance>0) suffix+="   "+Math.round(distance*10)/10f+" m";
            return name + suffix;
        }
    }

    static final class Entry {
        final Node node;
        final int depth;
        Entry(Node node, int depth) { this.node=node; this.depth=depth; }
    }

    Node main;
    boolean mainAvailable;
    long handId;
    private final Node equipment = new Node(EQUIPMENT,0,"Equipment","equipment");
    final Map<Long,Node> nodes = new LinkedHashMap<>();
    final List<Node> roots = new ArrayList<>();
    final List<Node> nearby = new ArrayList<>();
    final List<InventoryMetaWindowView> liveViews = new ArrayList<>();
    final Map<Long,InventoryMetaItem> items = new HashMap<>();
    final Map<Long,Long> parents = new HashMap<>();
    long revision;
    final Map<Long,List<InventoryMetaItem>> inventories=new HashMap<>();
    List<InventoryMetaItem> inventory(long id) { return inventories.getOrDefault(id,Collections.emptyList()); }
    // The jug and the recipe page share the same ingredient assignment per inventory snapshot.
    private CookContents batch;
    private CookRecipes.Line batchLine;
    CookContents batch(CookRecipes recipes,long vessel) {
        return batch(recipes,vessel,recipes.current(),recipes.currentLines);
    }
    CookContents batch(CookRecipes recipes,long vessel,Recipe recipe,List<CookRecipes.Line> lines) {
        CookRecipes.Line first=lines.isEmpty()?null:lines.get(0);
        if (batch==null || batch.vessel!=vessel || batch.recipe!=recipe || batchLine!=first) {
            batch=new CookContents(recipes,this,vessel,false,recipe,lines);
            batchLine=first;
        }
        return batch;
    }
    private int freeSlots=-1;
    int mainSlots() {
        if (freeSlots<0) freeSlots=Math.max(0,100-occupied(main.id));
        return freeSlots;
    }
    // Virtual inventory groups share the main inventory's slot budget.
    boolean occupiesMainSlot(long id) {
        Long parent=parents.get(id);
        while (parent!=null && parent!=main.id) {
            InventoryMetaItem group=items.get(parent);
            if (group==null || !ItemTypeUtilites.isInventoryGroup(group.getTypeBits())) return false;
            parent=parents.get(parent);
        }
        return parent!=null;
    }
    // Server Item.getNumItemsNotCoins counts virtual groups recursively. A
    // physical bag occupies one slot regardless of how many items it holds.
    private int occupied(long owner) {
        int count=0;
        for (InventoryMetaItem item:inventory(owner)) {
            if (ItemTypeUtilites.isInventoryGroup(item.getTypeBits())) {
                count+=occupied(item.getId());
                continue;
            }
            int icon=item.getType();
            if (icon>=570 && icon<=573 && item.getBaseName().toLowerCase(Locale.ROOT).endsWith("coin") ||
                    icon==641 && "sleep powder".equalsIgnoreCase(item.getBaseName())) continue;
            count++;
        }
        return count;
    }
    boolean inside(long item,long owner) {
        Long parent=parents.get(item);
        for (int i=0;parent!=null && i<=parents.size();i++) {
            if (parent==owner) return true;
            parent=parents.get(parent);
        }
        return false;
    }
    boolean carried(long item) { return inside(item,main.id) || inside(item,EQUIPMENT); }
    boolean bulk(long item) {
        Node owner=nodes.get(parents.get(item));
        return owner!=null && owner.bin!=CookRules.Bin.OTHER;
    }
    boolean live(HeadsUpDisplay hud,InventoryMetaItem item) {
        InventoryMetaWindowManager manager=hud.getWorld().getInventoryManager();
        if (manager==null) return false;
        if (manager.getPlayerInventory().getItem(item.getId())==item) return true;
        Map<Long,InventoryMetaWindowView> views=CookRecipes.read(WINDOWS,manager);
        for (InventoryMetaWindowView view:views.values()) if (view.getItem(item.getId())==item) return true;
        return false;
    }
    final Map<Long,CookJug.ReturnPath> jugSources = new HashMap<>();
    final Map<Long,CookJug.Dial> jugDials = new HashMap<>();
    final Map<String,Long> liquidSources = new HashMap<>();
    final Set<Long> expanded = new HashSet<>();
    final CookChoices choices = new CookChoices();
    private final Map<String,Boolean> worldTypes = new HashMap<>();
    private static final Comparator<Node> ORDER = Comparator.comparing((Node n)->n.name,String.CASE_INSENSITIVE_ORDER)
            .thenComparingLong(n->n.id);
    CookTargets() { clear(null); }

    private void clear(InventoryMetaItem inventory) {
        revision++;
        batch=null;
        batchLine=null;
        handId=0;
        freeSlots=-1;
        main=new Node(inventory==null?MAIN:inventory.getId(),inventory==null?20:inventory.getType(),
                "Inventory","inventory",true);
        equipment.children.clear();
        nodes.clear();
        nodes.put(main.id,main);
        nearby.clear();
        liveViews.clear();
        roots.clear();
        roots.add(main);
        parents.clear();
        inventories.clear();
        items.clear();
        choices.refresh();
    }

    static boolean reachable(float dx,float dy,int layer,int playerLayer) {
        return layer==playerLayer && Math.abs(dx)<=6f && Math.abs(dy)<=6f;
    }

    void refresh(HeadsUpDisplay hud, boolean remastered) {
        readInventories(hud,remastered);
        jugDials.values().removeIf(d->!d.current(items.get(d.row.getId())));
        jugSources.entrySet().removeIf(e->!e.getValue().observe(items.get(e.getKey())));
    }

    // The client window (-1) can contain both the actual inventory and worn
    // items. Only the native inventory header, never a renamed bag, replaces it.
    private static InventoryMetaItem inventoryHeader(InventoryMetaItem root) {
        if (root==null) return null;
        for (InventoryMetaItem item:root.getChildren()) {
            if (item.getId()>0 && "inventory".equalsIgnoreCase(item.getBaseName()) &&
                    ItemTypeUtilites.isContainer(item.getTypeBits())) return item;
        }
        return null;
    }

    private void readInventories(HeadsUpDisplay hud, boolean remastered) {
        World w=hud.getWorld();
        if (w!=null && w.getPlayer()!=null) choices.pins.use(w.getServerName(),w.getPlayer().getPlayerName());
        InventoryMetaWindowManager manager=w==null?null:w.getInventoryManager();
        InventoryMetaWindowView inv=manager==null?null:manager.getPlayerInventory();
        InventoryMetaItem root=inv==null?null:inv.getRootItem();
        InventoryMetaItem inventory=inventoryHeader(root);
        clear(inventory);
        mainAvailable=root!=null;
        if (manager==null) return;
        if (inv!=null) liveViews.add(inv);
        contents(inventory==null?root:inventory,main);
        nodes.put(EQUIPMENT,equipment);
        if (inventory!=null) contents(root,equipment);
        InventoryMetaWindowView worn=manager.getPlayerEquipment();
        if (worn!=null) {
            liveViews.add(worn);
            contents(worn.getRootItem(),equipment);
        }
        roots.sort(Comparator.comparingInt((Node n)->n==main?0:1).thenComparing(ORDER));
        if (w.getServerConnection()==null) return;
        ServerConnectionListenerClass listener=w.getServerConnection().getServerConnectionListener();
        if (listener==null) return;
        Map<Long,InventoryMetaWindowView> views=CookRecipes.read(WINDOWS,manager);
        Map<Long,GroundItemCellRenderable> ground=CookRecipes.read(GROUND,listener);
        float px=w.getPlayerPosX(),py=w.getPlayerPosY(),ph=w.getPlayerPosH();
        int layer=w.getPlayerLayer();
        for (GroundItemCellRenderable obj : ground.values()) {
            float dx=obj.getXPos()-px, dy=obj.getYPos()-py;
            if (!reachable(dx,dy,obj.getLayer(),layer)) continue;
            ObjectData data=CookRecipes.read(DATA,obj);
            world(obj.getId(),dx,dy,obj.getHPos()-ph,data,views,remastered);
        }
        for (CreatureCellRenderable obj : listener.getCreatures().values()) {
            if (!obj.isItem()) continue;
            float dx=obj.getXPosValue(1f)-px, dy=obj.getYPosValue(1f)-py;
            if (reachable(dx,dy,obj.getLayer(),layer))
                world(obj.getId(),dx,dy,obj.getHPosValue(1f)-ph,obj.getCreatureData(),views,remastered);
        }
        nearby.sort(Comparator.comparingDouble((Node n)->n.distance).thenComparing(ORDER));
        roots.addAll(nearby);
        expanded.retainAll(nodes.keySet());
    }

    private void world(long id, float dx, float dy, float dh, ObjectData data, Map<Long,InventoryMetaWindowView> views,
                       boolean remastered) {
        if (data==null || nodes.containsKey(id)) return;
        InventoryMetaWindowView view=views.get(id);
        if (view!=null) liveViews.add(view);
        String model=data.getModelName()==null ? "" : data.getModelName().toString();
        int matched=CookRules.worldIcon(data.getIconId(),model);
        int icon=matched==Integer.MIN_VALUE ? data.getIconId() : matched;
        String base=data.getName()==null ? "" : data.getName();
        if (view==null && matched==Integer.MIN_VALUE) {
            String key=icon+"|"+model+"|"+base;
            if (worldTypes.size()>2048) worldTypes.clear();
            if (!worldTypes.computeIfAbsent(key,k -> CookRules.container(icon,base) ||
                    remastered && WurmCookSkin.container(model,icon,base))) return;
        }
        String name=view!=null && !blank(view.getWindowName()) ? view.getWindowName() : base;
        Node n=new Node(id,icon,blank(name) ? "#"+id : name,base);
        n.model=model.toLowerCase(Locale.ROOT);
        n.distance=(float)Math.hypot(dx,dy);
        n.heightDelta=dh;
        n.closed=view==null;
        String state="."+model.toLowerCase(Locale.ROOT)+".";
        if (state.contains(".lit.") || state.contains(".burning.")) n.lit=true;
        else if (state.contains(".unlit.")) n.lit=false;
        // Only use figures supplied for this particular object. Some roots are synthetic.
        InventoryMetaItem root=view==null?null:view.getRootItem();
        if (root!=null && root.getId()==id && root.getQuality()>0) {
            n.quality=root.getQuality();
            n.damage=root.getDamage();
        }
        nodes.put(id,n);
        nearby.add(n);
        if (root!=null) contents(root,n);
    }

    static boolean blank(String s) { return s==null || s.trim().isEmpty(); }
    void contents(InventoryMetaItem parent, Node dest) {
        if (parent==null) return;
        for (InventoryMetaItem item : parent.getChildren()) {
            if (ItemTypeUtilites.isBodypart(item.getTypeBits())) {
                // PaperDollInventory.addBodyPart assigns slot 8 to workingHandItem.
                // Only trust the player's own body tree, never nearby inventories.
                if ((dest==equipment || dest==main) && item.getAuxData()==8 && item.getId()>0)
                    handId=item.getId();
                contents(item,dest);
                continue;
            }
            long id=item.getId();
            if (id==main.id || id==dest.id || items.putIfAbsent(id,item)!=null) continue;
            parents.put(id,dest.id);
            inventories.computeIfAbsent(dest.id,k->new ArrayList<>()).add(item);
            short bits=item.getTypeBits();
            Node child=dest;
            // Preserve a loaded corpse as the source even without the container
            // bit. Its no-put flag still excludes it from output destinations.
            if (id>0 && (ItemTypeUtilites.isContainer(bits) || ItemTypeUtilites.isInventoryGroup(bits) ||
                    !item.getChildren().isEmpty() && CookRules.hasTemplate(item.getType(),"corpse"))) {
                if (nodes.containsKey(id)) continue;
                String base=item.getBaseName();
                String name=item.getDisplayName();
                child=new Node(id,item.getType(),blank(name) ? base : name,base);
                child.alias=item.getCustomName();
                child.quality=item.getQuality();
                child.damage=item.getDamage();
                nodes.put(id,child);
                if (dest==equipment || dest==main && (item.getType()==241 || base.equalsIgnoreCase("backpack"))) roots.add(child);
                else dest.children.add(child);
            }
            if (!item.getChildren().isEmpty()) contents(item,child);
        }
        dest.children.sort(ORDER);
    }

    List<Entry> visible() {
        return visible("","Inventory");
    }
    List<Entry> visible(String query,String inventory) {
        List<Entry> rows=new ArrayList<>();
        for (Node node : roots) append(rows,node,0,!query.isEmpty());
        if (!query.isEmpty()) {
            BitSet keep=CookChoiceTree.matching(rows.size(),i->rows.get(i).depth,i->{
                Node node=rows.get(i).node;
                return (node==main?inventory:node.label()).toLowerCase(Locale.ROOT).contains(query);
            });
            List<Entry> result=new ArrayList<>();
            for (int i=keep.nextSetBit(0);i>=0;i=keep.nextSetBit(i+1)) result.add(rows.get(i));
            return result;
        }
        return rows;
    }
    private void append(List<Entry> rows,Node n,int depth,boolean searching) {
        if (!n.storage) {
            for (Node child:n.children) append(rows,child,depth,searching);
            return;
        }
        rows.add(new Entry(n,depth));
        if (searching || expanded.contains(n.id)) for (Node child : n.children) append(rows,child,depth+1,searching);
    }
    void toggle(HeadsUpDisplay hud,Node n) {
        if (expanded.remove(n.id)) return;
        expanded.add(n.id);
        if (n.closed) hud.sendAction(PlayerAction.OPEN,n.id);
    }
    static long dragged(DraggableComponent d) {
        if (d instanceof InventoryListComponent.InventoryTreeListItem) {
            InventoryListComponent.InventoryTreeListItem row=(InventoryListComponent.InventoryTreeListItem)d;
            return row.item!=null ? row.item.getId() : Long.MIN_VALUE;
        }
        if (d instanceof InventoryContainerWindow.InventoryContainerItem) {
            InventoryMetaItem i=((InventoryContainerWindow.InventoryContainerItem)d).getItem();
            if (i!=null) return i.getId();
        }
        if (d instanceof PaperDollItem) return ((PaperDollItem)d).getId();
        return Long.MIN_VALUE;
    }
}
