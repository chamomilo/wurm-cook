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
        boolean invalid,bulk,shortOfSpace;
        Portion(Recipe r,CookRecipes.Line l) {
            line=l;
            liquid=CookJug.liquid(r,l);
        }
        void measure(Recipe recipe,long solids,int free) {
            long target=solids*CookJug.ratio(recipe,line)/100;
            min=Math.max(line.minimumGrams,target*8/10);
            max=target*12/10;
            // The book shows the total in the dish. Exact checks only the next
            // addition, so liquid already here must not consume the limit twice.
            if (free>=0) {
                long attainable=(long)grams+free;
                shortOfSpace=attainable<min;
                if (max>0) max=Math.min(max,attainable);
                else if (shortOfSpace) max=attainable;
            }
        }
        String range() {
            if (shortOfSpace) return max+" g < "+min+" g";
            // The native HUD atlas can omit U+2013.
            return max>0?min+"-"+max+" g":"";
        }
        String amount() {
            if (liquid) return grams+" g";
            return "×"+count+" · "+grams+" g";
        }
    }

    final Recipe recipe;
    final long vessel;
    final List<InventoryMetaItem> rows;
    final Map<CookRecipes.Line,Portion> portions=new LinkedHashMap<>();
    final Map<Long,Portion> byId=new HashMap<>();
    final Map<Integer,List<Portion>> groups=new LinkedHashMap<>();
    final Set<Integer> groupMet=new HashSet<>();
    final Set<Integer> groupExcess=new HashSet<>();
    final List<String> problems=new ArrayList<>();
    final boolean finished,receiver;
    long activeItem, targetItem;

    CookContents(CookRecipes recipes,CookTargets t,long vessel) {
        this(recipes,t,vessel,false);
    }

    CookContents(CookRecipes recipes,CookTargets t,long vessel,boolean receiver) {
        this(recipes,t,vessel,receiver,recipes.current(),recipes.currentLines);
    }

    CookContents(CookRecipes recipes,CookTargets t,long vessel,boolean receiver,Recipe recipe,List<CookRecipes.Line> lines) {
        this.recipe=recipe;
        this.vessel=vessel;
        this.receiver=receiver;
        rows=t.inventory(vessel);
        // A child step's result is an ingredient when measuring its parent.
        finished=!receiver && recipe==recipes.current() && (recipe==CookWater.SALT?CookWater.finished(recipes,rows):
                rows.size()==1 && recipes.matchesResult(rows.get(0)));
        for (CookRecipes.Line line:lines) {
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
        int free=CookExact.capacity(t.nodes.get(vessel))>0?CookExact.free(t,vessel):-1;
        for (Portion slot:portions.values()) {
            CookRecipes.Line l=slot.line;
            if (slot.liquid) {
                slot.measure(recipe,solids,free);
                slot.invalid=slot.count>0 && (slot.grams<slot.min || slot.max>0 && slot.grams>slot.max ||
                        recipe==CookWater.SALT && rows.size()!=1);
            } else slot.invalid=slot.count>0 && slot.count!=l.pieces && !l.repeatable() && l.choiceName==null;
            if (slot.invalid || slot.count==0 && !l.optional() && !l.alternatives()) {
                String expected=slot.range();
                if (expected.isEmpty()) expected=l.minimumGrams>0?l.minimumGrams+" g+ ×1":Integer.toString(l.pieces);
                problems.add(l.name+" · "+(slot.count==0?"0":slot.amount())+" / "+expected);
            }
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
            // An empty optional slot is available for either preparation.
            if (first.optional() && pieces==0) continue;
            boolean ok=first.choiceName!=null?pieces==1:first.repeatable()?kinds>0:kinds==1;
            if (ok) groupMet.add(entry.getKey());
            else {
                if (pieces>1) groupExcess.add(entry.getKey());
                problems.add(first.choiceName!=null?first.choiceName+" · "+pieces+" / 1":first.role+" · "+String.join(", ",names));
                for (Portion slot:group) if (slot.count>0) slot.invalid=true;
            }
        }
    }
    boolean occupied(CookRecipes.Line line) {
        Portion part=portions.get(line);
        return line.choiceName==null?part!=null && part.count>=line.pieces:
                groupMet.contains(line.group) || groupExcess.contains(line.group);
    }

    String range(CookRecipes.Line line) {
        Portion portion=portions.get(line);
        return portion==null?"":portion.range();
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
                List<CookChoices.Option> rows=CookStation.handSources(recipes,t,line,vessel);
                CookChoices.Option choice=recipes.chooseLiquid(line)?t.choices.liquid(slot,rows,t):t.choices.ingredient(slot,rows,t);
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
            if (part.grams<line.minimumGrams) {
                part.invalid=true;
                problems.add("Insufficient materials");
            }
            byId.put(id,part);
            if ("Active".equals(line.role) && activeItem==0) activeItem=id;
            if ("Target".equals(line.role) && targetItem==0) targetItem=id;
        }
        // Several learned subrecipes may describe alternatives for the same role.
        for (Portion part:portions.values()) {
            CookRecipes.Line line=part.line;
            if (part.count>0 || line.optional()) continue;
            if ("Active".equals(line.role) && activeItem>0 || "Target".equals(line.role) && targetItem>0) continue;
            problems.add(line.milk && line.minimumGrams>0?"Select milk":line.name+" · 0 / 1");
        }
    }
    private static int priority(Portion slot) {
        boolean category=slot.line.filter!=null && slot.line.filter.food==null;
        return (slot.count>0?4:0)+(slot.line.optional()?2:0)+(category?1:0);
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
