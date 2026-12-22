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
    String query="";
    int sort=-1;
    boolean descending;
    long selected;
    final Set<String> expanded=new HashSet<>();
    void toggle(String key) {if(!expanded.remove(key))expanded.add(key);}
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
            if(group.size()>2) {
                InventoryMetaItem first=group.get(0);
                long parent=t.parents.get(first.getId());
                String key=parent+":"+entry.getKey();
                Row groupRow=new Row(key,first.getDisplayName()+" ("+group.size()+")",first.getBaseName(),null,depth,first.getType(),true);
                groupRow.groupParent=parent;
                out.add(groupRow);
                if(query.trim().isEmpty()&&!expanded.contains(key))continue;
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
