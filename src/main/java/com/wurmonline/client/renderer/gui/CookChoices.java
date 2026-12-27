package com.wurmonline.client.renderer.gui;

import com.wurmonline.client.game.inventory.InventoryMetaItem;
import com.wurmonline.client.renderer.gui.text.ChamomiloUiV1Fonts;
import org.chamomilo.wurm.ui.v1.UiDensity;
import org.chamomilo.wurm.ui.v1.UiScale;
import java.util.*;
import java.util.function.LongConsumer;

/** Inventory candidates are snapshots. A click commits an ID, never a row index. */
final class CookChoices {
    // Exclude custom labels, weight, QL and damage. A bin's changing count
    // must not change the product selected for a later withdrawal.
    static String productKey(InventoryMetaItem item) {
        return item.getType()+":"+item.getMaterialId()+":"+(item.getAuxData()&127)+":"+
                CookIngredientFilter.matchName(item.getBaseName()).toLowerCase(Locale.ROOT);
    }

    static final class Option {
        final long id;
        final short icon;
        final String origin,name,stats,product;
        final float quality,damage;
        final float weight;
        final Boolean lit;
        final boolean external;
        Option(InventoryMetaItem item,String origin,boolean wear) {
            id=item.getId();
            icon=item.getType();
            product=productKey(item);
            external=false;
            lit=null;
            this.origin=origin;
            name=item.getDisplayName();
            quality=item.getQuality();
            weight=item.getWeight();
            damage=wear?item.getDamage():0;
            stats=String.format(Locale.ROOT,wear?"Ql %.2f Dam %.2f":"Ql %.2f",quality,damage);
        }
        Option(CookTargets.Node world) {
            id=world.id;
            icon=(short)world.icon;
            product=null;
            name=world.name;
            external=true;
            lit=world.lit;
            origin=String.format(Locale.ROOT,"%.1fm",world.distance);
            quality=world.quality;
            weight=0;
            damage=world.damage;
            stats=quality>0?String.format(Locale.ROOT,"Ql %.2f, Dam %.2f",quality,damage):"";
        }
        String details(CookText strings,String locale) {
            if (external) {
                String state=lit==null?"":", "+strings.get(lit?"Lit":"Not Lit",locale);
                return strings.get("Distance",locale)+" "+origin+state+(stats.isEmpty()?"":", "+stats);
            }
            String source=origin.isEmpty()?strings.get("Inventory",locale):origin;
            return strings.get("From",locale)+" "+source+". "+stats;
        }
        String label(String main) {
            return name+" · "+(origin.isEmpty()?main:origin)+(stats.isEmpty()?"":" · "+stats);
        }
    }

    static String sourceName(CookTargets.Node source) {
        if (source.playerInventory) return "";
        if (source.bin!=CookRules.Bin.FSB && source.bin!=CookRules.Bin.BSB)
            return CookTargets.blank(source.alias)?source.name:source.alias;
        String title=source.name.replaceFirst("(?i)^(?:food|bulk) storage (?:bin|shelf)\\s*[-:·]?\\s*","")
                .replaceFirst("(?i)\\s*[-:·]?\\s*(?:food|bulk) storage (?:bin|shelf)$","").trim();
        return title.isEmpty()?source.bin.name():"\""+title+"\" "+source.bin.name();
    }

    private final Map<String,Long> selected=new HashMap<>();
    final CookPins pins=new CookPins();
    private final Map<CookRecipes.Line,List<Option>> cache=new HashMap<>();
    private Option output;
    void refresh() { cache.clear(); output=null; }
    Option destination(CookTargets targets,InventoryMetaItem item) {
        if (item==null) return null;
        if (output==null || output.id!=item.getId()) {
            CookTargets.Node parent=targets.nodes.get(targets.parents.get(item.getId()));
            output=new Option(item,parent==null?"":sourceName(parent),false);
        }
        return output;
    }
    void forgetRecipe() {
        selected.clear();
        supplies.clear();
        pins.forgetRecipe();
        refresh();
    }
    void remember(String slot,long id) {
        pins.toggle(slot,id);
        selected.put(slot,id);
    }
    void choose(String slot,long id) { selected.put(slot,id); }

    // A direct selection never authorizes switching to a different ingredient.
    private static final class Supply {
        final long parent,manualId;
        final boolean automatic;
        final String product;
        Option chosen;
        Supply(long parent,Option chosen,boolean automatic,String product) {
            this.parent=parent;
            this.automatic=automatic;
            this.product=product;
            manualId=chosen==null?0:chosen.id;
            this.chosen=chosen;
        }
    }
    private final Map<String,Supply> supplies=new HashMap<>();
    void clearSupply(String slot) { supplies.remove(slot); }
    boolean includes(String slot,Option item,CookTargets targets) {
        Supply source=supplies.get(slot);
        if (source==null) return true;
        if (!source.automatic) return item.id==source.manualId && Objects.equals(targets.parents.get(item.id),source.parent);
        if (source.product!=null) return source.product.equals(item.product) &&
                Objects.equals(targets.parents.get(item.id),source.parent);
        return targets.inside(item.id,source.parent);
    }
    java.util.function.LongPredicate reserved=id->false;
    void chooseSupply(String slot,long parent,Option item) {
        supplies.put(slot,new Supply(parent,item,item==null,null));
    }
    void toggleProduct(String slot,long parent,String product) {
        boolean enable=!productSelected(slot,parent,product);
        supplies.put(slot,new Supply(parent,null,enable,enable?product:null));
    }
    String selectedProduct(String slot) {
        Supply source=supplies.get(slot);
        return source==null?null:source.product;
    }
    boolean productSelected(String slot,long parent,String product) {
        Supply source=supplies.get(slot);
        return source!=null && source.parent==parent && product.equals(source.product);
    }
    String selectedGroup(String slot) {
        Supply source=supplies.get(slot);
        return source==null || source.product==null?null:source.parent+":"+source.product;
    }
    // A non-recipe liquid selected for a tub transfer must not overwrite
    // the ingredient used by the recipe or its Vanilla jug controls.
    String jugSlot(String slot) {
        return supplies.containsKey(slot+"/tub")?slot+"/tub":slot;
    }
    void chooseJugSupply(String slot,long parent,Option item,boolean tubOnly) {
        supplies.remove(slot+"/tub");
        chooseSupply(tubOnly?slot+"/tub":slot,parent,item);
    }
    boolean hasAutoPick(String slot) {
        Supply choice=supplies.get(slot);
        return choice!=null && choice.automatic;
    }
    boolean manual(String slot,long id) {
        Supply source=supplies.get(slot);
        return source!=null && !source.automatic && source.manualId==id;
    }
    void repick() {
        for (Supply choice:supplies.values()) if (choice.automatic) choice.chosen=null;
    }
    boolean automatic(String slot,long parent) {
        Supply choice=supplies.get(slot);
        return choice!=null && choice.parent==parent && choice.automatic && choice.product==null && choice.chosen!=null;
    }
    long preferredItem(String slot) {
        Supply choice=supplies.get(slot);
        return choice==null || choice.chosen==null ? 0 : choice.chosen.id;
    }
    List<Option> pairOptions(CookRecipes recipes,CookTargets t,CookRecipes.Line line) {
        int opposite="Active".equals(line.role)?1:0;
        long used=preferredItem(CookJug.slot(recipes.current(),opposite,recipes.currentLines.get(opposite)));
        List<Option> rows=list(t,line);
        if (used==0 || rows.stream().noneMatch(o->o.id==used)) return rows;
        List<Option> distinct=new ArrayList<>(rows);
        distinct.removeIf(o->o.id==used);
        return distinct;
    }
    Option picked(String slot,List<Option> rows,CookTargets targets) {
        return supplies.containsKey(slot)?ingredient(slot,rows,targets):null;
    }
    // An explicit liquid selection is bound to the portion and its owner.
    Option liquid(String slot,List<Option> rows,CookTargets targets) {
        Supply choice=supplies.get(slot);
        return choice==null || choice.automatic?null:ingredient(slot,rows,targets);
    }
    Option ingredient(String slot,List<Option> rows,CookTargets targets) {
        Supply source=supplies.get(slot);
        if (source==null) {
            for (Option o:rows) if (!reserved.test(o.id)) return o;
            return null;
        }
        Option previous=source.chosen,best=null;
        for (Option o:rows) {
            if (!includes(slot,o,targets)) continue;
            if (!source.automatic) return source.chosen=o;
            if (reserved.test(o.id)) continue;
            if (previous!=null && o.id==previous.id && o.weight>=previous.weight)
                return source.chosen=o;
            if (best==null || o.quality>best.quality) best=o;
        }
        // A temporarily unloaded source can return. Only its exact manual ID may be restored.
        return source.chosen=best;
    }

    List<Option> list(CookTargets t,CookRecipes.Line line) {
        return cache.computeIfAbsent(line,l->{
            List<Option> rows=new ArrayList<>();
            if (CookTargets.blank(l.name)) return rows;
            if (l.zone==CookRecipes.Zone.COOKER) {
                for (CookTargets.Node n:t.roots)
                    if (!n.playerInventory && n.distance>=0 && n.id>0 && !t.items.containsKey(n.id) &&
                            (n.icon==l.icon && l.icon>0 || l.name.equalsIgnoreCase(n.base))) rows.add(new Option(n));
                return rows;
            }
            for (InventoryMetaItem item:t.items.values()) {
                if (item.getId()<=0 || item.isUnfinished()) continue;
                if (l.zone==CookRecipes.Zone.CONTAINER && CookJug.isJug(item.getBaseName())) continue;
                if (!l.matches(item)) continue;
                Long parent=t.parents.get(item.getId()),root=parent;
                while (root!=null && t.parents.containsKey(root)) root=t.parents.get(root);
                boolean carried=Objects.equals(root,t.main.id) || Objects.equals(root,CookTargets.EQUIPMENT);
                if (!carried && ((l.zone!=CookRecipes.Zone.INGREDIENT && l.zone!=CookRecipes.Zone.CONTAINER)
                        || !t.nodes.containsKey(root) || t.nodes.get(root).closed)) continue;
                CookTargets.Node source=t.nodes.get(parent);
                boolean wear=l.zone==CookRecipes.Zone.TOOL || l.zone==CookRecipes.Zone.INGREDIENT &&
                        source!=null && source.bin==CookRules.Bin.OTHER && !t.nodes.containsKey(item.getId());
                if (source!=null) rows.add(new Option(item,sourceName(source),wear));
            }
            rows.sort(Comparator.comparingInt((Option o)->l.zone==CookRecipes.Zone.TOOL && l.icon==755 &&
                    CookPreparations.butcheringKnife(t.items.get(o.id))?-1:
                    l.zone==CookRecipes.Zone.CONTAINER && !t.carried(o.id)?1:0)
                    .thenComparingDouble(o->-o.quality).thenComparingLong(o->o.id));
            return rows;
        });
    }

    Option current(String slot,List<Option> rows) {
        long pinned=pins.get(slot);
        if (pinned>0) {
            for (Option o:rows) if (o.id==pinned) return o;
            return null;
        }
        Long wanted=selected.get(slot);
        if (wanted!=null) for (Option o:rows) if (o.id==wanted) return o;
        return rows.isEmpty()?null:rows.get(0);
    }

    /** The native field is a popup anchor. The illustrated card handles the closed state. */
    static void open(HeadsUpDisplay hud,String key,List<Option> rows,Option active,String main,
                     int x,int y,int w,int h,CookPaint paint,LongConsumer onPick) {
        if (rows.isEmpty()) return;
        String[] labels=new String[rows.size()];
        int initial=0;
        for (int i=0;i<rows.size();i++) {
            labels[i]=rows.get(i).label(main);
            if (active!=null && rows.get(i).id==active.id) initial=i;
        }
        openItems(hud,key,labels,initial,x,y,w,h,paint,i->onPick.accept(rows.get(i).id),null,i->rows.get(i).id);
    }

    static void openVessels(HeadsUpDisplay hud,String key,CookTargets t,List<Option> options,
                            long inventory,Option active,String main,int x,int y,int w,int h,CookPaint paint,
                            java.util.function.Consumer<CookChoiceTree.Row> onPick) {
        List<CookChoiceTree.Row> rows=CookChoiceTree.rows(t,options,Collections.emptySet());
        if (rows.isEmpty()) return;
        String[] labels=new String[rows.size()];
        int initial=-1;
        for (int i=0;i<rows.size();i++) {
            CookChoiceTree.Row row=rows.get(i);
            if (row.item==null) {
                CookTargets.Node node=row.owner;
                String name=node.playerInventory?main:sourceName(node);
                labels[i]=name+" ("+row.count+")"+(node.distance>0?String.format(Locale.ROOT," · %.1f m",node.distance):"");
                if (inventory==node.id) initial=i;
            } else {
                labels[i]=row.item.name+" · "+row.item.stats;
                if (inventory==0 && active!=null && active.id==row.item.id) initial=i;
            }
        }
        openItems(hud,key,labels,initial,x,y,w,h,paint,i->onPick.accept(rows.get(i)),rows,
                i->rows.get(i).item==null?rows.get(i).owner.id:rows.get(i).item.id);
    }

    static void openItems(HeadsUpDisplay hud,String key,String[] labels,int initial,int x,int y,int w,int h,
                          CookPaint paint,java.util.function.IntConsumer onPick,List<CookChoiceTree.Row> tree,
                          java.util.function.IntToLongFunction itemId) {
        int width=w;
        for (int i=0;i<labels.length;i++) {
            String label=labels[i];
            int extent=Math.max(paint.dataWidth(label,false),paint.dataWidth(label,true));
            width=Math.max(width,extent+CookItemList.INSETS+CookItemList.indent(tree,i));
        }
        int height=paint.size()+14;
        // A vanished inventory has no selected row. Keep the native field's
        // mandatory selection outside the visible list so row zero still works.
        String[] values=labels;
        if (initial<0) {
            initial=labels.length;
            values=Arrays.copyOf(labels,initial+1);
            values[initial]="";
        }
        ChamomiloUiV1DropDown field=anchor(hud,key,values,initial,x+w,y+h-height,width,height,onPick);
        CookItemList.show(hud,field,labels,paint,y,tree,itemId,tree!=null || "jug.destination".equals(key));
    }

    static void openLabels(HeadsUpDisplay hud,String key,String[] labels,int initial,
                           int x,int y,int w,int h,int fontSize,java.util.function.IntConsumer onPick) {
        int pixels=fontSize<15?14:fontSize>16?18:16;
        int width=w;
        for(String label:labels)for(boolean bold:new boolean[]{false,true})
            width=Math.max(width,ChamomiloUiV1Fonts.caption(pixels,bold,UiDensity.LOW).getWidth(label)+54);
        int height=pixels+14;
        int top=y+h+Math.min(8,labels.length)*height+6>hud.getHeight()?y:y+h-height;
        ChamomiloUiV1DropDown field=anchor(hud,key,labels,initial,x+w,top,width,height,onPick);
        field.setCaptionTypography(pixels,UiDensity.LOW,CookTypography.baseline(height,pixels,false),UiScale.BASE);
        field.leftPressed(field.x+4,field.y+4,1);
    }

    private static ChamomiloUiV1DropDown anchor(HeadsUpDisplay hud,String key,String[] labels,int initial,
            int right,int top,int width,int height,java.util.function.IntConsumer onPick) {
        width=Math.min(hud.getWidth(),width);
        int left=Math.max(0,Math.min(right-width,hud.getWidth()-width));
        ChamomiloUiV1DropDown field=new ChamomiloUiV1DropDown(key,width,labels,i->{
            if (i!=initial) onPick.accept(i);
        });
        field.resize(width,height);
        field.selectIndex(initial);
        field.setLocation(left,top,width,height);
        return field;
    }
}
