package com.wurmonline.client.renderer.gui;

import com.wurmonline.client.game.inventory.InventoryMetaItem;
import java.util.*;

/** One selected stack in one output inventory. Re-resolve its members on every move. */
final class CookDistribution {
    final long owner,parent;
    final String key;
    private final Recipe recipe;
    private final Map<Long,Long> awaiting=new HashMap<>();
    private final Map<Long,Long> adding=new HashMap<>();
    private String addingProduct;

    CookDistribution(long owner,CookInventory.Row group,CookRecipes recipes) {
        this.owner=owner;
        parent=group==null?owner:group.groupParent;
        key=group==null?null:group.key;
        recipe=recipes.current();
    }

    static boolean pan(InventoryMetaItem item) {
        String base=CookRules.vesselName(item.getType(),item.getBaseName());
        return item.getType()==784 || "frying pan".equalsIgnoreCase(base) || "sauce pan".equalsIgnoreCase(base);
    }
    private boolean matches(InventoryMetaItem item) {
        return key==null?pan(item):key.equals(parent+":"+CookInventory.groupKey(item));
    }
    boolean contains(CookTargets t,long id) {
        InventoryMetaItem item=t.items.get(id);
        return item!=null && Objects.equals(t.parents.get(id),parent) && matches(item);
    }

    // The source removal can precede the update in the receiving vessel.
    void received(long id,long now) { awaiting.put(id,now+CookOutput.TIMEOUT); }

    void added(long id,InventoryMetaItem source,long now) {
        String product=productKey(source);
        if (!product.equals(addingProduct)) adding.clear();
        addingProduct=product;
        adding.put(id,now+CookOutput.TIMEOUT);
    }

    private static String productKey(InventoryMetaItem item) {
        return CookIngredientFilter.product(item.getBaseName())+"/"+item.getMaterialId()+"/"+(item.getAuxData()&15);
    }

    List<Long> forAdd(CookTargets t,InventoryMetaItem source) {
        if (source==null) return Collections.emptyList();
        return available(t,source,CookCut.product(source));
    }

    List<Long> forCook(CookTargets t,InventoryMetaItem source) {
        return available(t,null,CookCut.result(recipe,source));
    }

    // Both actions share a stack, but each checks its own product. The
    // incoming ingredient and its preparation may even share the same icon.
    List<Long> available(CookTargets t,InventoryMetaItem source,CookCut cut) {
        List<Long> free=new ArrayList<>();
        if (parent!=owner && !t.inside(parent,owner)) return free;
        boolean cook=source==null;
        Map<Long,Long> waiting=cook?awaiting:productKey(source).equals(addingProduct)?adding:null;
        String name=cook?recipe.getName():CookIngredientFilter.materialName(source);
        long now=CookPanel.now();
        for (InventoryMetaItem item:t.inventory(parent)) {
            long id=item.getId();
            CookTargets.Node node=t.nodes.get(id);
            if (node==null || !node.storage || node.closed || item.isUnfinished() || !matches(item)) continue;
            List<InventoryMetaItem> contents=t.inventory(id);
            boolean used=contents.stream().anyMatch(i->
                    cook?CookPair.matches(recipe,cut,i):cut!=null?cut.matches(i):CookIngredientFilter.sameProduct(name,i));
            if (used) {if (waiting!=null) waiting.remove(id);continue;}
            if (waiting!=null && waiting.getOrDefault(id,0L)>now || node.bin==CookRules.Bin.OTHER && contents.size()>=100) continue;
            if (!CookRules.rejection(cook?recipe.getIcon():source.getType(),name,cook?0:source.getRarity(),
                    cook?0:source.getAuxData(),node).isEmpty()) continue;
            free.add(id);
        }
        free.sort(Comparator.comparingDouble((Long id)->-t.items.get(id).getQuality()).thenComparingLong(id->id));
        return free;
    }
}
