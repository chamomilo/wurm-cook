package com.wurmonline.client.renderer.gui;

import com.wurmonline.client.game.inventory.InventoryMetaItem;

/** Match both halves of a pour even if WU merges the liquid into a different stack. */
final class CookPour {
    final long dest,source,owner,deadline;
    private final String liquid;
    private final int before,weight;
    boolean received;

    CookPour(CookTargets targets,long dest,InventoryMetaItem item,long now) {
        this.dest=dest;
        source=item.getId();
        owner=targets.parents.get(source);
        liquid=item.getBaseName();
        weight=CookJug.grams(item);
        before=amount(targets);
        deadline=now+CookExact.TIMEOUT;
    }

    private int amount(CookTargets targets) {
        int grams=0;
        for (InventoryMetaItem item:targets.inventory(dest))
            if (CookRules.sameBaseName(liquid,item.getBaseName())) grams+=CookJug.grams(item);
        return grams;
    }

    boolean arrived(CookTargets targets) { return amount(targets)>before; }
    boolean debited(CookTargets targets) {
        InventoryMetaItem item=targets.items.get(source);
        return item==null || targets.parents.getOrDefault(source,0L)!=owner || CookJug.grams(item)<weight;
    }
}
