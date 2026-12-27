package com.wurmonline.client.renderer.gui;

import com.wurmonline.client.game.inventory.InventoryMetaItem;
import com.wurmonline.client.renderer.PickData;
import com.wurmonline.client.resources.textures.Texture;
import java.util.Objects;

/** A native HUD drag carries one actual liquid row, never its vessel or a sum of rows. */
final class CookLiquidDrag implements DraggableComponent {
    final CookJug start;
    final long id,owner;
    final String name;
    final int grams;
    private final short icon;
    private final CookPaint paint;
    private Texture texture;

    static CookLiquidDrag begin(CookTargets t,CookJug m,long id,CookPaint paint) {
        if (m==null || id<=0 || !CookStation.liquidInContainer(t,id)) return null;
        long owner=t.parents.get(id);
        if (id!=m.source && id!=m.contents && owner!=m.dest) return null;
        return new CookLiquidDrag(m,t.items.get(id),owner,paint);
    }

    private CookLiquidDrag(CookJug m,InventoryMetaItem item,long parent,CookPaint paint) {
        start=m;
        id=item.getId();
        owner=parent;
        name=item.getBaseName();
        icon=item.getType();
        grams=CookJug.grams(item);
        this.paint=paint;
    }

    @Override public Texture getIcon() {
        if (texture==null) texture=paint.dragIcon(icon,name);
        return texture;
    }
    @Override public int getIconSize() { return 16; }
    @Override public void getHoverDescription(PickData data) {
        // WU replaces the hovered row's tooltip with this one during a drag.
        data.addText(name+" · "+paint.body.panel.liquidHover(this));
    }

    // Both the hover preview and the final dispatch use the current target.
    // The RETURN button alone follows the jug's historical fill path.
    int amount(CookTargets t,CookJug m,long to) {
        if (to<=0 || to==owner || !start.same(m) || !Objects.equals(t.parents.get(id),owner)) return 0;
        InventoryMetaItem liquid=t.items.get(id);
        CookTargets.Node node=t.nodes.get(to);
        if (liquid==null || icon!=liquid.getType() || !CookRules.sameBaseName(name,liquid.getBaseName()) ||
                grams!=CookJug.grams(liquid) || !CookStation.liquidInContainer(t,id) ||
                node==null || node.closed || node.playerInventory || node.bin!=CookRules.Bin.OTHER ||
                CookScan.unloaded(t,to) || CookScan.unloaded(t,owner) || !CookWater.compatible(liquid,t.inventory(to))) return 0;
        if (to==m.jug) {
            boolean fits=id==m.source?m.canFill:id==m.potLiquid?m.canFillFromPot:m.fitsJug(liquid,t.items.get(m.contents));
            if (!fits) return 0;
            return Math.min(grams,CookJug.GRAMS[m.setting]-m.inJug);
        }
        if (to==m.sourceTarget) {
            if (m.source>0 && !CookRules.sameBaseName(name,m.sourceName)) return 0;
        } else {
            if (to==m.dest && id==m.source && !m.canPourDirect) return 0;
            if (to!=m.dest && (id!=m.source && id!=m.contents || !m.line.matches(liquid))) return 0;
            if (!CookRules.rejection(icon,name,liquid.getRarity(),liquid.getAuxData(),node).isEmpty()) return 0;
        }
        if (t.inventory(to).size()>=100 && t.inventory(to).stream().noneMatch(row->
                row.getType()==icon && CookRules.sameBaseName(name,row.getBaseName()))) return 0;
        return CookExact.capacity(node)>0?Math.min(grams,CookExact.free(t,to)):grams;
    }

    void deliver(CookTargets t,CookJug m,long to,CookOutput.Transport transfer) {
        transfer.move(to,id);
        if (to==m.jug) m.rememberFill(t,owner,name);
        if (id==m.source) t.liquidSources.put(m.sourceKey,owner);
    }
}
