package com.wurmonline.client.renderer.gui;

import com.wurmonline.client.game.inventory.InventoryMetaItem;
import java.util.*;

/** One read-only inventory snapshot shared by the book, vessel and transfer controls. */
final class CookContents {
    static final class Portion {
        final CookRecipes.Line line;
        final boolean liquid;
        int count,grams;
        long min,max;
        boolean invalid,bulk;
        Portion(Recipe r,CookRecipes.Line l) {
            line=l;
            liquid=CookJug.liquid(r,l);
        }
        String range() { return max>0?min+"–"+max+" g":""; }
        String amount() {
            if (liquid) return grams+" g";
            return "×"+count+" · "+grams+" g";
        }
    }

    final long vessel;
    final List<InventoryMetaItem> rows;
    final Map<CookRecipes.Line,Portion> portions=new LinkedHashMap<>();
    final Map<Long,Portion> byId=new HashMap<>();
    final Set<Integer> groupMet=new HashSet<>();
    final Set<Integer> groupExcess=new HashSet<>();
    final List<String> problems=new ArrayList<>();
    final boolean finished,receiver;
    long activeItem, targetItem;

    CookContents(CookRecipes recipes,CookTargets t,long vessel) {
        this(recipes,t,vessel,false);
    }

    CookContents(CookRecipes recipes,CookTargets t,long vessel,boolean receiver) {
        this.vessel=vessel;
        this.receiver=receiver;
        Recipe recipe=recipes.current();
        rows=t.inventory(vessel);
        finished=!receiver && rows.size()==1 && recipes.matchesResult(rows.get(0));
        Map<Integer,List<Portion>> groups=new LinkedHashMap<>();
        for (CookRecipes.Line line:recipes.currentLines) {
            if (line.zone!=CookRecipes.Zone.INGREDIENT) continue;
            Portion slot=new Portion(recipe,line);
            portions.put(line,slot);
            if (line.alternatives()) groups.computeIfAbsent(line.group,k->new ArrayList<>()).add(slot);
        }
        if (receiver) {
            matchReceiver(recipes,t);
            return;
        }
        if (finished) return;
        if (vessel<=0) { problems.add("Choose a reachable container"); return; }
        long solids=0;
        // A pile may qualify for both Garlic and Any Veg. Assign the least flexible
        // ingredients first, independently of inventory order, and count each ID once.
        Map<InventoryMetaItem,List<Portion>> matches=new LinkedHashMap<>();
        for (InventoryMetaItem item:rows) {
            List<Portion> options=new ArrayList<>();
            for (Portion part:portions.values()) if (part.line.matches(item)) options.add(part);
            matches.put(item,options);
        }
        List<InventoryMetaItem> order=new ArrayList<>(rows);
        order.sort(Comparator.comparingInt(i->matches.get(i).size()));
        for (InventoryMetaItem item:order) {
            Portion slot=null;
            for (Portion candidate:matches.get(item))
                if (slot==null || priority(candidate)<priority(slot)) slot=candidate;
            int weight=CookJug.grams(item);
            if (slot==null) problems.add(item.getBaseName()+" · ?");
            else {
                byId.put(item.getId(),slot);
                slot.count++;
                slot.grams+=weight;
            }
            if ((slot==null || !slot.liquid) && !CookRules.liquid(item.getType(),item.getBaseName())) solids+=weight;
        }
        for (Portion slot:portions.values()) {
            CookRecipes.Line l=slot.line;
            if (slot.liquid) {
                long target=solids*CookJug.ratio(recipe,l)/100;
                slot.min=target*8/10;
                slot.max=target*12/10;
                slot.invalid=slot.count>0 && slot.max>0 && (slot.grams<slot.min || slot.grams>slot.max);
            } else slot.invalid=slot.count>0 && slot.count!=l.pieces && !l.repeatable() && l.choiceHeading==null;
            if (slot.invalid) problems.add(l.name+" · "+slot.amount()+" / "+(slot.liquid?slot.range():l.pieces));
            else if (slot.count==0 && !l.optional() && !l.alternatives()) problems.add(l.name+" · 0 / "+l.pieces);
        }
        for (Map.Entry<Integer,List<Portion>> entry:groups.entrySet()) {
            List<Portion> group=entry.getValue();
            CookRecipes.Line first=group.get(0).line;
            int kinds=0,pieces=0;
            List<String> names=new ArrayList<>();
            for (Portion slot:group) {
                if (slot.count>0) kinds++;
                pieces+=slot.count;
                names.add(slot.line.name);
            }
            boolean ok=first.choiceHeading!=null?pieces==1:first.repeatable()?kinds>0:first.optional()?kinds<=1:kinds==1;
            if (ok) groupMet.add(entry.getKey());
            else {
                if (pieces>1) groupExcess.add(entry.getKey());
                problems.add(first.choiceHeading!=null?first.choiceHeading+" · "+pieces+" / 1":first.role+" · "+String.join(", ",names));
                for (Portion slot:group) if (slot.count>0) slot.invalid=true;
            }
        }
    }
    boolean occupied(CookRecipes.Line line) {
        Portion part=portions.get(line);
        return line.choiceHeading==null?part!=null && part.count>=line.pieces:
                groupMet.contains(line.group) || groupExcess.contains(line.group);
    }

    // A hand recipe uses one active item and one target. Other belongings and
    // spare portions are not part of the batch, even in the flat (-1) inventory.
    private void matchReceiver(CookRecipes recipes,CookTargets t) {
        for (int i=0;i<recipes.currentLines.size();i++) {
            CookRecipes.Line line=recipes.currentLines.get(i);
            Portion part=portions.get(line);
            if (part==null) continue;
            String slot=CookJug.slot(recipes.current(),i,line);
            long id=0;
            if (recipes.paired()) {
                CookChoices.Option choice=t.choices.picked(slot,t.choices.pairOptions(recipes,t,line),t);
                if (choice!=null && !byId.containsKey(choice.id)) id=choice.id;
            } else if (recipes.singleTarget()) {
                CookChoices.Option choice=t.choices.ingredient(slot,CookStation.handSources(recipes,t,line,vessel),t);
                if (choice!=null) id=choice.id;
            } else {
                long preferred=t.choices.preferredItem(slot);
                for (CookChoices.Option option:t.choices.list(t,line)) {
                    if (!Objects.equals(t.parents.get(option.id),vessel) || byId.containsKey(option.id)) continue;
                    if (id==0 || option.id==preferred) id=option.id;
                    if (id==preferred) break;
                }
            }
            if (id==0) continue;
            part.count=1;
            part.bulk=t.bulk(id);
            part.grams=CookJug.grams(t.items.get(id));
            byId.put(id,part);
            if ("Active".equals(line.role) && activeItem==0) activeItem=id;
            if ("Target".equals(line.role) && targetItem==0) targetItem=id;
        }
        // Several learned subrecipes may describe alternatives for the same role.
        for (Portion part:portions.values()) {
            CookRecipes.Line line=part.line;
            if (part.count>0 || line.optional()) continue;
            if ("Active".equals(line.role) && activeItem>0 || "Target".equals(line.role) && targetItem>0) continue;
            problems.add(line.name+" · 0 / 1");
        }
    }
    private static int priority(Portion slot) {
        return (slot.count>0?4:0)+(slot.line.optional()?2:0)+(slot.line.filter!=null?1:0);
    }
    boolean invalid(long id) {
        Portion slot=byId.get(id);
        return !finished && (slot==null || slot.invalid);
    }
    static boolean full(CookTargets targets,long id,CookRecipes.Line liquid) {
        if (targets.inventory(id).size()<100) return false;
        if (liquid!=null) for (InventoryMetaItem row:targets.inventory(id)) if (liquid.matches(row)) return false;
        return true;
    }
}
