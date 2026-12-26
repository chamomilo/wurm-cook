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
    final long jug,dest,source,sourceOwner,contents,returnTo,potLiquid,sourceTarget,jugToSource;
    final String liquidName,sourceName,destName,potLiquidName,sourceKey;
    final int setting,inJug,inPot,inSource,potRowGrams;
    final boolean empty,canFill,canPour,canDiscard,canFillFromPot,canPourDirect;
    final String range;

    // The server can split a stack into a new liquid ID or move the last drop
    // intact. Keep the original vessel, not the current ingredient selection.
    static final class ReturnPath {
        final long owner;
        final String liquid;
        final boolean fromPot;
        final long deadline=System.nanoTime()+10_000_000_000L;
        long portion;
        int amount;
        ReturnPath(long owner,String liquid,boolean fromPot) {
            this.owner=owner;
            this.liquid=liquid;
            this.fromPot=fromPot;
        }
        boolean observe(InventoryMetaItem vessel) {
            if (vessel==null) return false;
            if (vessel.getChildren().isEmpty()) return portion==0 && System.nanoTime()<deadline;
            if (vessel.getChildren().size()!=1) return false;
            InventoryMetaItem current=vessel.getChildren().get(0);
            if (!liquid.equalsIgnoreCase(current.getBaseName())) return false;
            if (portion==0) {
                if (System.nanoTime()>=deadline) return false;
                portion=current.getId();
            } else if (current.getId()!=portion || grams(current)>amount) return false;
            amount=grams(current);
            return true;
        }
    }

    void rememberFill(CookTargets targets,boolean fromPot) {
        // A top-up from another vessel would make the return destination ambiguous.
        long owner=fromPot?dest:sourceOwner;
        if (owner>0 && (empty || owner==returnTo))
            targets.jugSources.put(jug,new ReturnPath(owner,fromPot?potLiquidName:sourceName,fromPot));
        else targets.jugSources.remove(jug);
    }

    private boolean fitsJug(InventoryMetaItem item,InventoryMetaItem content) {
        return item!=null && grams(item)>0 && setting>=0 && setting<GRAMS.length && inJug<GRAMS[setting] &&
                (empty || content!=null && line.matches(content) && item.getBaseName().equalsIgnoreCase(liquidName));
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
        List<CookChoices.Option> rows=new ArrayList<>();
        for (CookChoices.Option option:t.choices.list(t,line)) {
            long parent=t.parents.getOrDefault(option.id,t.main.id);
            InventoryMetaItem owner=t.items.get(parent);
            if (parent!=dest && (exactReceiver<=0 || parent!=exactReceiver) &&
                    (owner==null || !isJug(owner.getBaseName()))) rows.add(option);
        }
        // A tub-to-tub transfer can use a liquid outside the current recipe.
        // Keep these options last and require an explicit choice.
        if (exactReceiver>=0) for (CookTargets.Node n:t.nodes.values()) {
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
        CookChoices.Option picked=t.choices.ingredient(slot,rows,t);
        if (picked==null || t.choices.manual(slot,picked.id) || t.choices.hasAutoPick(slot)) return picked;
        return line.matches(t.items.get(picked.id))?picked:null;
    }
    private static String range(Recipe r,CookRecipes.Line line,InventoryMetaItem pot) {
        int ratio=ratio(r,line);
        if (ratio==0 || pot==null) return "";
        long solids=0;
        for (InventoryMetaItem i:pot.getChildren()) {
            if (!line.matches(i) && !CookRules.liquid(i.getType(),i.getBaseName())) solids+=grams(i);
        }
        long target=solids*ratio/100;
        return target>0?target*8/10+"–"+target*12/10+" g":"";
    }
    static String bookRange(CookRecipes recipes,CookTargets t,CookRecipes.Line line,int preferred) {
        int v=vessel(recipes,t,preferred);
        if (v<0) return "";
        long dest=selected(recipes.current(),v,recipes.currentLines.get(v),t);
        return range(recipes.current(),line,t.items.get(dest));
    }

    CookJug(CookRecipes recipes,CookTargets t,int index,int preferred) {
        this(recipes,t,index,preferred,-1);
    }
    CookJug(CookRecipes recipes,CookTargets t,int index,int preferred,long exactReceiver) {
        Recipe r=recipes.current();
        ingredient=index;
        line=recipes.currentLines.get(index);
        container=vessel(recipes,t,preferred);
        dest=container<0?0:selected(r,container,recipes.currentLines.get(container),t);
        jug=selected(r,JUG,TOOL,t);
        String key=slot(r,index,line);
        CookChoices.Option choice=pick(t,exactReceiver<0?key:t.choices.jugSlot(key),line,sources(t,line,dest,exactReceiver));
        source=choice==null?0:choice.id;
        sourceOwner=t.parents.getOrDefault(source,0L);
        InventoryMetaItem j=t.items.get(jug),pot=t.items.get(dest),src=t.items.get(source);
        sourceName=src==null?line.name:src.getBaseName();
        inSource=src==null?0:grams(src);
        destName=pot==null?"":pot.getBaseName();
        empty=j!=null && j.getChildren().isEmpty();
        setting=j==null?-1:12-j.getAuxData();
        InventoryMetaItem content=j!=null && j.getChildren().size()==1?j.getChildren().get(0):null;
        contents=content==null?0:content.getId();
        inJug=content==null?0:grams(content);
        liquidName=content==null?"":content.getBaseName();
        canFill=fitsJug(src,content);
        canDiscard=content!=null && contents>0 && contents!=jug && inJug>0
                && CookRules.liquid(content.getType(),liquidName)
                && Objects.equals(t.parents.get(contents),jug);
        ReturnPath path=t.jugSources.get(jug);
        CookTargets.Node original=path==null?null:t.nodes.get(path.owner);
        returnTo=canDiscard && original!=null && !original.closed && original.id!=jug
                && path.portion==contents ? original.id : 0;
        boolean room=pot!=null && !CookContents.full(t,dest,line);
        canPour=room && pot!=j && content!=null && inJug>0 && line.matches(content);
        canPourDirect=src!=null && grams(src)>0 && room && sourceOwner!=dest && dest!=jug;
        int amount=0,matches=0;
        InventoryMetaItem row=null;
        if (pot!=null) for (InventoryMetaItem i:pot.getChildren()) {
            if (!line.matches(i)) continue;
            amount+=grams(i);
            if (src==null || src.getBaseName().equalsIgnoreCase(i.getBaseName())) {
                row=i;
                matches++;
            }
        }
        inPot=amount;
        // A combined weight must never move an arbitrary item from several stacks.
        if (row==null || matches!=1 || grams(row)<=0 || !Objects.equals(t.parents.get(row.getId()),dest)) row=null;
        potLiquid=row==null?0:row.getId();
        potRowGrams=row==null?0:grams(row);
        potLiquidName=row==null?"":row.getBaseName();
        canFillFromPot=fitsJug(row,content);
        sourceKey=slot(r,index,line)+"/"+dest+"/"+(src!=null?sourceName:row!=null?potLiquidName:liquidName);
        long owner=source>0?sourceOwner:t.liquidSources.getOrDefault(sourceKey,0L);
        CookTargets.Node node=t.nodes.get(owner);
        sourceTarget=owner>0 && owner!=dest && owner!=jug && node!=null && !node.closed?owner:0;
        // A portion taken from the pot can also be dragged to the ingredient vessel.
        // A portion taken from an ingredient follows the same original vessel as RETURN.
        jugToSource=path!=null && !path.fromPot?returnTo:
                canDiscard && line.matches(content) && (src==null || sourceName.equalsIgnoreCase(liquidName))?sourceTarget:0;
        range=range(r,line,pot);
    }

    // Never redirect a pending mouse gesture to a replacement item or a different vessel.
    boolean same(CookJug live) {
        return live!=null && ingredient==live.ingredient && jug==live.jug && dest==live.dest
                && source==live.source && sourceOwner==live.sourceOwner && returnTo==live.returnTo
                && potLiquid==live.potLiquid && inPot==live.inPot && inSource==live.inSource && sourceTarget==live.sourceTarget
                && jugToSource==live.jugToSource && contents==live.contents && inJug==live.inJug && setting==live.setting;
    }
}
