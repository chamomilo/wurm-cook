package com.wurmonline.client.renderer.gui;

import com.wurmonline.client.game.inventory.InventoryMetaItem;
import java.util.*;

/** Independent table state: typed stable sorting, filtering, expansion and selected physical ID. */
final class CookInventory {
    static final class Row {
        final String key,name,base;
        final InventoryMetaItem item;
        final int depth;
        final short icon;
        final boolean children;
        long groupParent;
        List<InventoryMetaItem> members;
        Row(String key,String name,String base,InventoryMetaItem item,int depth,short icon,boolean children) {
            this.key=key;this.name=name;this.base=base;this.item=item;this.depth=depth;this.icon=icon;this.children=children;
        }
    }
    static String groupKey(InventoryMetaItem item) {
        String display=item.getDisplayName().toLowerCase(Locale.ROOT);
        String base=item.getBaseName().toLowerCase(Locale.ROOT);
        String plain=CookRules.vesselName(item.getType(),base);
        if (!plain.equals(base)) {
            int at=display.indexOf(base);
            if(at>=0)display=display.substring(0,at)+plain+display.substring(at+base.length());
        }
        return "group:"+item.getType()+":"+display;
    }
    private final int groupSize;
    CookInventory() { this(3); }
    CookInventory(int groupSize) { this.groupSize=groupSize; }
    String query="",keepGroup;
    int sort=-1;
    boolean descending;
    long selected;
    private long reveal;
    final Set<String> expanded=new HashSet<>();
    void toggle(String key) {if(!expanded.remove(key))expanded.add(key);}
    void showPour(CookTargets targets,long root,long vessel,boolean received) {
        if (!targets.inside(vessel,root)) return;
        for (long id=vessel;id!=root;id=targets.parents.get(id)) {
            long parent=targets.parents.get(id);
            expanded.add(parent+":"+groupKey(targets.items.get(id)));
            if (received || id!=vessel) expanded.add(Long.toString(id));
        }
        reveal=vessel;
    }
    int revealStart(List<Row> rows,int start,int count) {
        if (reveal==0) return start;
        long vessel=reveal;
        reveal=0;
        for (int i=0;i<rows.size();i++) {
            Row row=rows.get(i);
            if (row.item==null || row.item.getId()!=vessel) continue;
            int last=i+(row.children && count>1?1:0);
            return Math.max(last-count+1,Math.min(start,i));
        }
        return start;
    }
    void sort(int column) {descending=sort==column?!descending:column!=0;sort=column;}
    List<Row> visible(CookTargets targets,long root) {
        List<Row> rows=new ArrayList<>();
        append(targets,targets.inventory(root),0,rows,new HashSet<Long>());
        return rows;
    }
    private Comparator<InventoryMetaItem> order() {
        Comparator<InventoryMetaItem> c=sort==1?Comparator.comparingDouble(InventoryMetaItem::getQuality):
                sort==2?Comparator.comparingDouble(InventoryMetaItem::getDamage):
                sort==3?Comparator.comparingDouble(InventoryMetaItem::getWeight):
                Comparator.comparing(InventoryMetaItem::getDisplayName,String.CASE_INSENSITIVE_ORDER);
        if(descending)c=c.reversed();
        return c.thenComparingLong(InventoryMetaItem::getId);
    }
    private boolean matches(CookTargets t,InventoryMetaItem item,Set<Long> seen) {
        if(!seen.add(item.getId()))return false;
        if(item.getDisplayName().toLowerCase(Locale.ROOT).contains(query.trim().toLowerCase(Locale.ROOT)))return true;
        for(InventoryMetaItem child:t.inventory(item.getId()))if(matches(t,child,seen))return true;
        return false;
    }
    private void append(CookTargets t,List<InventoryMetaItem> original,int depth,List<Row> out,Set<Long> seen) {
        if(depth>32)return;
        List<InventoryMetaItem> items=new ArrayList<>(original);
        items.sort(order());
        Map<String,List<InventoryMetaItem>> groups=new LinkedHashMap<>();
        for(InventoryMetaItem item:items) {
            if(!query.trim().isEmpty()&&!matches(t,item,new HashSet<Long>()))continue;
            String key=t.nodes.containsKey(item.getId())?groupKey(item):"item:"+item.getId();
            groups.computeIfAbsent(key,k->new ArrayList<>()).add(item);
        }
        for(Map.Entry<String,List<InventoryMetaItem>> entry:groups.entrySet()) {
            List<InventoryMetaItem> group=entry.getValue();
            int indent=depth;
            InventoryMetaItem first=group.get(0);
            long parent=t.parents.get(first.getId());
            String groupId=parent+":"+entry.getKey();
            if(group.size()>=groupSize || groupId.equals(keepGroup)) {
                Row groupRow=new Row(groupId,first.getDisplayName()+" ("+group.size()+")",first.getBaseName(),null,depth,first.getType(),true);
                groupRow.groupParent=parent;
                groupRow.members=group;
                out.add(groupRow);
                if(query.trim().isEmpty()&&!expanded.contains(groupId))continue;
                indent++;
            }
            for(InventoryMetaItem item:group) {
                if(!seen.add(item.getId()))continue;
                boolean children=!t.inventory(item.getId()).isEmpty();
                String key=Long.toString(item.getId());
                out.add(new Row(key,item.getDisplayName(),item.getBaseName(),item,indent,item.getType(),children));
                if(children&&(expanded.contains(key)||!query.trim().isEmpty()))append(t,t.inventory(item.getId()),indent+1,out,seen);
            }
        }
    }
}
