package com.wurmonline.client.renderer.gui;

import com.wurmonline.client.game.inventory.InventoryMetaItem;
import com.wurmonline.shared.constants.PlayerAction;
import java.util.*;

/** One live inventory snapshot. Only the server changes contents or jug capacity. */
final class CookJug {
    static final int[] GRAMS={1,2,5,10,20,50,100,200,500,1000,2000,5000,10000};
    static final CookRecipes.Line TOOL=new CookRecipes.Line("Tool","Measuring jug",CookRecipes.Zone.TOOL,(short)314,null);
    static final int JUG=-2;
    static boolean isJug(String name) { return TOOL.name.equalsIgnoreCase(name); }
    static String slot(Recipe r,int index,CookRecipes.Line line) {
        return r.getRecipeId()+"/"+index+"/"+line.zone+"/"+line.icon+"/"+line.name;
    }
    static String volume(int i) {
        return GRAMS[i]>=1000?GRAMS[i]/1000+" kg":GRAMS[i]+" g";
    }
    static void setVolume(HeadsUpDisplay hud,long jug,int setting) {
        hud.sendAction(new PlayerAction((short)(725+setting),PlayerAction.INVENTORY_ITEM,volume(setting),false),jug);
    }

    // WU only sends auxData when creating an inventory row. An in-place
    // adjustment is acknowledged in Event, without the ID of the jug.
    static int confirmation(String message) {
        String marker=" volume by utilising a small wheel on the bottom and set it to ";
        int pos=message.indexOf(marker);
        if (pos<0) return -1;
        String amount=message.substring(pos+marker.length()).replace(" ","").replaceFirst("\\(x[0-9]+\\)$","");
        for (int i=0;i<GRAMS.length;i++)
            if (amount.equals(volume(i).replace(" ","")+".")) return i;
        return -1;
    }

    static final class Dial {
        final InventoryMetaItem row;
        final int original;
        int confirmed,requested=-1;
        long deadline;
        Dial(InventoryMetaItem row) {
            this.row=row;
            confirmed=original=GRAMS.length-1-row.getAuxData();
        }
        int setting(long now) { return requested>=0 && now<deadline?requested:confirmed; }
        boolean current(InventoryMetaItem item) {
            return item==row && GRAMS.length-1-item.getAuxData()==original;
        }
        void request(int index,long now) {
            requested=index;
            deadline=now+CookExact.TIMEOUT;
        }
        void confirm(int index) {
            confirmed=index;
            requested=-1;
        }
    }

    // Only apply verified standard WU coefficients to a matching recipe and ingredient.
    // Unknown or customised recipes still allow manual measurement.
    static int ratio(Recipe r,CookRecipes.Line l) {
        if(l.ratio>0)return l.ratio;
        String name=l.name.split(" / ",2)[0].trim();
        switch (r.getRecipeId()) {
        case 728: return "Stock".equalsIgnoreCase(r.getName()) && "Water".equalsIgnoreCase(name)?400:0;
        case 605: return "Pastry".equalsIgnoreCase(r.getName()) && "Water".equalsIgnoreCase(name)?100:0;
        case 623: return "Tomato Ketchup".equalsIgnoreCase(r.getName()) && "Vinegar".equalsIgnoreCase(name)?33:0;
        case 826: return "Gravy".equalsIgnoreCase(r.getName()) && "Stock".equalsIgnoreCase(name)?100:0;
        case 941:
            if ("Cottage Pie".equalsIgnoreCase(r.getName())) {
                if ("Gravy".equalsIgnoreCase(name)) return 100;
                if ("Mayonnaise".equalsIgnoreCase(name)) return 20;
            }
            break;
        case 677:
            if ("Mayonnaise".equalsIgnoreCase(r.getName())) {
                if ("Any Oil".equalsIgnoreCase(name)) return 50;
                if ("Vinegar".equalsIgnoreCase(name) || "Lemon Juice".equalsIgnoreCase(name)) return 25;
            }
            break;
        }
        return 0;
    }
    static boolean liquid(Recipe recipe,CookRecipes.Line line) {
        return line.zone==CookRecipes.Zone.INGREDIENT && !CookTargets.blank(line.name) &&
                (ratio(recipe,line)>0 || CookRules.liquid(line.icon,line.name));
    }
    static int grams(InventoryMetaItem item) {
        return Math.round(item.getWeight()*1000f);
    }

    final int ingredient,container;
    final CookRecipes.Line line;
    final long jug,dest,source,sourceOwner,contents,returnTo,potLiquid,sourceTarget;
    final String liquidName,sourceName,destName,potLiquidName,sourceKey;
    final int setting,inJug,inPot,inSource;
    final Dial dial;
    final CookDistribution group;
    final int dose,remaining;
    final boolean empty,canFill,canPour,canDiscard,canFillFromPot,canPourDirect;
    final String range;

    // The server can split a stack into a new liquid ID or move the last drop
    // intact. Keep the original vessel, not the current ingredient selection.
    static final class ReturnPath {
        final long owner;
        final String liquid;
        final long deadline=System.nanoTime()+10_000_000_000L;
        long portion;
        int amount;
        ReturnPath(long owner,String liquid) {
            this.owner=owner;
            this.liquid=liquid;
        }
        boolean observe(InventoryMetaItem vessel) {
            if (vessel==null) return false;
            if (vessel.getChildren().isEmpty()) return portion==0 && System.nanoTime()<deadline;
            if (vessel.getChildren().size()!=1) return false;
            InventoryMetaItem current=vessel.getChildren().get(0);
            if (!CookRules.sameBaseName(liquid,current.getBaseName())) return false;
            if (portion==0) {
                if (System.nanoTime()>=deadline) return false;
                portion=current.getId();
            } else if (current.getId()!=portion || grams(current)>amount) return false;
            amount=grams(current);
            return true;
        }
    }

    void rememberFill(CookTargets targets,long owner,String name) {
        // A top-up from another vessel would make the return destination ambiguous.
        if (owner>0 && (empty || owner==returnTo))
            targets.jugSources.put(jug,new ReturnPath(owner,name));
        else targets.jugSources.remove(jug);
    }

    boolean fitsJug(InventoryMetaItem item,InventoryMetaItem content) {
        return item!=null && grams(item)>0 && setting>=0 && setting<GRAMS.length && inJug<GRAMS[setting] &&
                (empty || content!=null && item.getType()==content.getType() && CookRules.sameBaseName(item.getBaseName(),liquidName));
    }

    static int vessel(CookRecipes recipes,CookTargets t,int preferred) {
        int fallback=-1;
        for (int i=0;i<recipes.currentLines.size();i++) {
            CookRecipes.Line l=recipes.currentLines.get(i);
            if (l.zone!=CookRecipes.Zone.CONTAINER || isJug(l.name)) continue;
            if (i==preferred) return i;
            if (fallback<0 && !t.choices.list(t,l).isEmpty()) fallback=i;
        }
        return fallback;
    }
    static long selected(Recipe r,int index,CookRecipes.Line l,CookTargets t) {
        CookChoices.Option opt=t.choices.current(slot(r,index,l),t.choices.list(t,l));
        return opt==null?0:opt.id;
    }
    static List<CookChoices.Option> sources(CookTargets t,CookRecipes.Line line,long dest) {
        return sources(t,line,dest,-1);
    }
    static List<CookChoices.Option> sources(CookTargets t,CookRecipes.Line line,long dest,long exactReceiver) {
        return sources(t,line,dest,exactReceiver,null);
    }
    static List<CookChoices.Option> sources(CookTargets t,CookRecipes.Line line,long dest,long exactReceiver,CookDistribution group) {
        List<CookChoices.Option> rows=new ArrayList<>();
        for (CookChoices.Option option:t.choices.list(t,line)) {
            long parent=t.parents.getOrDefault(option.id,t.main.id);
            if (group!=null && group.contains(t,parent)) continue;
            InventoryMetaItem owner=t.items.get(parent);
            if (parent!=dest && (exactReceiver<=0 || parent!=exactReceiver) &&
                    (owner==null || !isJug(owner.getBaseName()))) rows.add(option);
        }
        // A tub-to-tub transfer can use a liquid outside the current recipe.
        // Keep these options last and require an explicit choice.
        if (exactReceiver>=0 && !CookWater.salty(CookWater.identity(line.name))) for (CookTargets.Node n:t.nodes.values()) {
            if (n.id==exactReceiver || n.id==dest || n.icon!=245 && !n.model.startsWith("model.container.barrel.huge.")
                    || CookExact.capacity(n)!=CookExact.MAX) continue;
            for (InventoryMetaItem item:t.inventory(n.id)) {
                if (!item.isUnfinished() && CookRules.liquid(item.getType(),item.getBaseName()) && !line.matches(item))
                    rows.add(new CookChoices.Option(item,CookChoices.sourceName(n),true));
            }
        }
        return rows;
    }
    static CookChoices.Option pick(CookTargets t,String slot,CookRecipes.Line line,List<CookChoices.Option> rows) {
        CookChoices.Option picked=line.milk?t.choices.liquid(slot,rows,t):t.choices.ingredient(slot,rows,t);
        if (picked==null || t.choices.manual(slot,picked.id) || t.choices.hasAutoPick(slot)) return picked;
        return line.matches(t.items.get(picked.id))?picked:null;
    }
    static String bookRange(CookRecipes recipes,CookTargets t,CookRecipes.Line line,int preferred) {
        int v=vessel(recipes,t,preferred);
        if (v<0) return "";
        long dest=selected(recipes.current(),v,recipes.currentLines.get(v),t);
        return t.batch(recipes,dest).range(line);
    }

    CookJug(CookRecipes recipes,CookTargets t,int index,int preferred) {
        this(recipes,t,index,preferred,-1);
    }
    CookJug(CookRecipes recipes,CookTargets t,int index,int preferred,long exactReceiver) {
        this(recipes,t,index,preferred,exactReceiver,-1);
    }
    CookJug(CookRecipes recipes,CookTargets t,int index,int preferred,long exactReceiver,long vesselId) {
        this(recipes,t,index,preferred,exactReceiver,vesselId,null,null,0,0);
    }
    CookJug(CookRecipes recipes,CookTargets t,int index,CookStation station,long exactReceiver,int amount,long locked) {
        this(recipes,t,index,station.potIndex,exactReceiver,station.inventoryId==0?-1:station.vessel(),null,station,amount,locked);
    }
    CookJug(CookRecipes recipes,CookTargets t,CookTakeOut take,long receiver) {
        this(recipes,t,-3,-1,-1,receiver,take,null,0,0);
    }
    private CookJug(CookRecipes recipes,CookTargets t,int index,int preferred,long exactReceiver,long vesselId,
                    CookTakeOut take,CookStation station,int exactAmount,long locked) {
        Recipe r=recipes.current();
        ingredient=index;
        line=take==null?recipes.currentLines.get(index):take.product;
        container=take==null?vessel(recipes,t,preferred):-1;
        group=station==null?null:station.group;
        long vessel=take!=null || vesselId>=0?vesselId:container<0?0:selected(r,container,recipes.currentLines.get(container),t);
        jug=selected(r,JUG,TOOL,t);
        String key=slot(r,index,line);
        CookChoices.Option choice=take!=null?take.selected:
                pick(t,exactReceiver<0?key:t.choices.jugSlot(key),line,sources(t,line,vessel,exactReceiver,group));
        source=choice==null?0:choice.id;
        sourceOwner=t.parents.getOrDefault(source,0L);
        InventoryMetaItem j=t.items.get(jug),src=t.items.get(source);
        sourceName=src==null?line.name:src.getBaseName();
        inSource=src==null?0:grams(src);
        empty=j!=null && j.getChildren().isEmpty();
        dial=j==null?null:t.jugDials.computeIfAbsent(jug,id->new Dial(j));
        setting=dial==null?-1:dial.setting(CookPanel.now());
        InventoryMetaItem content=j!=null && j.getChildren().size()==1?j.getChildren().get(0):null;
        contents=content==null?0:content.getId();
        inJug=content==null?0:grams(content);
        liquidName=content==null?"":content.getBaseName();
        dose=exactAmount>0?exactAmount:setting>=0 && setting<GRAMS.length?GRAMS[setting]:inJug;
        dest=group==null?vessel:station.liquidReceiver(line,content!=null?content:src,dose,locked);
        remaining=group==null?Integer.MAX_VALUE:station.remaining(dest);
        InventoryMetaItem pot=t.items.get(dest);
        destName=pot!=null?pot.getBaseName():t.nodes.containsKey(dest)?t.nodes.get(dest).base:"";
        canFill=fitsJug(src,content) && (take==null || sourceOwner!=dest) &&
                Math.min(GRAMS[setting],inJug+inSource)<=remaining;
        canDiscard=content!=null && contents>0 && contents!=jug && inJug>0
                && CookRules.liquid(content.getType(),liquidName)
                && Objects.equals(t.parents.get(contents),jug);
        ReturnPath path=t.jugSources.get(jug);
        CookTargets.Node original=path==null?null:t.nodes.get(path.owner);
        returnTo=canDiscard && original!=null && !original.closed && original.id!=jug
                && path.portion==contents && CookWater.compatible(content,t.inventory(original.id)) ? original.id : 0;
        boolean room=(take==null?pot!=null:CookExact.capacity(t.nodes.get(dest))>0 &&
                !CookScan.unloaded(t,dest) && sourceOwner!=dest) && !CookContents.full(t,dest,line);
        canPour=room && inJug<=remaining && (take==null || CookExact.free(t,dest)>=inJug) && dest!=jug && content!=null && inJug>0 && line.matches(content) &&
                CookWater.compatible(content,t.inventory(dest));
        canPourDirect=src!=null && grams(src)>0 && room && sourceOwner!=dest && dest!=jug &&
                CookWater.compatible(src,t.inventory(dest));
        int amount=0,matches=0;
        InventoryMetaItem row=null;
        for (InventoryMetaItem i:t.inventory(dest)) {
            if (!line.matches(i)) continue;
            amount+=grams(i);
            if (src==null || CookRules.sameBaseName(src.getBaseName(),i.getBaseName())) {
                row=i;
                matches++;
            }
        }
        inPot=amount;
        // A combined weight must never move an arbitrary item from several stacks.
        if (row==null || matches!=1 || grams(row)<=0 || !Objects.equals(t.parents.get(row.getId()),dest)) row=null;
        potLiquid=row==null?0:row.getId();
        potLiquidName=row==null?"":row.getBaseName();
        canFillFromPot=fitsJug(row,content);
        sourceKey=slot(r,index,line)+"/"+dest+"/"+CookWater.identity(src!=null?sourceName:row!=null?potLiquidName:liquidName);
        long owner=source>0?sourceOwner:t.liquidSources.getOrDefault(sourceKey,0L);
        CookTargets.Node node=t.nodes.get(owner);
        sourceTarget=owner>0 && owner!=dest && owner!=jug && node!=null && !node.closed &&
                CookWater.compatible(row,t.inventory(owner))?owner:0;
        range=take==null?t.batch(recipes,dest).range(line):recipes.parentRange(t,dest);
    }

    // Never redirect a pending mouse gesture to a replacement item or a different vessel.
    boolean same(CookJug live) {
        return live!=null && ingredient==live.ingredient && group==live.group && remaining==live.remaining &&
                dose==live.dose && sourceKey.equals(live.sourceKey) && jug==live.jug && dest==live.dest
                && source==live.source && sourceOwner==live.sourceOwner && returnTo==live.returnTo
                && CookRules.sameBaseName(sourceName,live.sourceName) && CookRules.sameBaseName(liquidName,live.liquidName)
                && CookRules.sameBaseName(potLiquidName,live.potLiquidName)
                && potLiquid==live.potLiquid && inPot==live.inPot && inSource==live.inSource && sourceTarget==live.sourceTarget
                && contents==live.contents && inJug==live.inJug && setting==live.setting;
    }
}
