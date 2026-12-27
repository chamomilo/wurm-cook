package com.wurmonline.client.renderer.gui;

import java.lang.reflect.Field;
import java.util.*;
import com.wurmonline.client.game.inventory.InventoryMetaItem;

/** Server recipes come from the character's Cookbook; public preparation actions stay local. */
final class CookRecipes {
    enum Zone { CONTAINER, COOKER, INGREDIENT, TOOL }
    static final class Line {
        final String role, name;
        final Zone zone;
        final short icon;
        final Recipe link;
        final CookIngredientFilter filter;
        final CookCut cut;
        final boolean milk;
        private final java.util.function.Predicate<com.wurmonline.client.game.inventory.InventoryMetaItem> matcher;
        int group=-1;
        int ratio, minimumGrams, pieces=1;
        String choiceName;
        List<Line> preparations=Collections.emptyList();
        boolean repeatable() { return "One or more".equals(role) || "Any".equals(role); }
        boolean optional() { return "Optional".equals(role) || "Zero or one".equals(role) || "Any".equals(role); }
        boolean alternatives() { return "One or more".equals(role) || "One of".equals(role) || "Zero or one".equals(role); }
        // A single portion of salt can be prepared in two ways. Keep hand-action
        // slots (e.g. active salt in Bacon) and unrelated server links intact.
        boolean saltMethods() {
            return zone==Zone.INGREDIENT && "salt".equalsIgnoreCase(name) && !"Active".equals(role) &&
                    !"Target".equals(role) && (link==null || milledSalt(link));
        }
        Line(String role, String name, Zone zone, short icon, Recipe link) {
            this(role,name,zone,icon,link,null);
        }
        Line(String role,String name,Zone zone,short icon,Recipe link,
                java.util.function.Predicate<com.wurmonline.client.game.inventory.InventoryMetaItem> matcher) {
            this(role,name,zone,icon,link,matcher,null);
        }
        private Line(String role,String name,Zone zone,short icon,Recipe link,
                java.util.function.Predicate<InventoryMetaItem> matcher,CookIngredientFilter filter) {
            this.role = role;
            this.name = zone==Zone.INGREDIENT?CookDairy.ingredient(name,link):name;
            this.zone = zone;
            this.filter=filter!=null || zone!=Zone.INGREDIENT?filter:CookIngredientFilter.forName(this.name);
            CookDairy dairy=zone==Zone.INGREDIENT?CookDairy.find(this.name):null;
            milk=dairy!=null && dairy.input==null || this.filter!=null && this.filter.group.equals("milk");
            this.icon = this.filter!=null && this.filter.food!=null?CookRules.icon(this.filter.food):icon;
            this.link = link;
            if(zone==Zone.INGREDIENT && CookBread.requirement(name))this.matcher=CookBread::rawSlice;
            else this.matcher=matcher;
            cut=zone==Zone.INGREDIENT?CookCut.parse(name):null;
        }
        String iconName() { return filter!=null && filter.food!=null?filter.food:name; }
        static Line preparation(String role,short icon,Recipe link,CookIngredientFilter prepared) {
            return new Line(role,prepared.preparationTitle(),Zone.INGREDIENT,icon,link,null,prepared);
        }
        // A tool acts on one item ID even if the book offers several ways to prepare it.
        static Line preparationTarget(List<Line> options) {
            Line first=options.get(0);
            String name=equipmentTitle(first.filter.food==null?first.filter.group:first.filter.food);
            Line target=new Line("Target",name,Zone.INGREDIENT,first.icon,null);
            target.preparations=Collections.unmodifiableList(new ArrayList<>(options));
            return target;
        }
        Line matchingPreparation(InventoryMetaItem item) {
            if (item!=null) for (Line option:preparations) if (option.matches(item)) return option;
            return null;
        }
        Line constrained(String label,CookIngredientFilter narrowed) {
            Line copy=new Line(role,label,zone,icon,link,null,narrowed);
            copy.group=group;
            copy.choiceName=choiceName;
            copy.ratio=ratio;
            copy.minimumGrams=minimumGrams;
            copy.pieces=pieces;
            return copy;
        }
        boolean matches(com.wurmonline.client.game.inventory.InventoryMetaItem item) {
            if (!preparations.isEmpty()) return matchingPreparation(item)!=null;
            if(matcher!=null)return matcher.test(item);
            if(cut!=null)return cut.matches(item);
            if(zone==Zone.INGREDIENT && ("sausage".equalsIgnoreCase(name) || "any sausage".equalsIgnoreCase(name))
                    && CookSausage.ingredient(item))return true;
            if (filter!=null) return filter.matches(item.getBaseName()) || filter.matches(CookIngredientFilter.materialName(item));
            if (item.getType()!=icon || CookTargets.blank(name)) return false;
            if (zone==Zone.INGREDIENT) {
                String requirement=name.split(" / ",2)[0];
                return CookIngredientFilter.sameProduct(requirement,item) || link!=null && !CookWater.water(CookWater.identity(requirement)) &&
                        CookDairy.find(requirement)==null && !CookPreparations.local(link) &&
                        !CookProducts.specific(requirement,link.getName()) && CookIngredientFilter.sameProduct(link.getName(),item);
            }
            String base=zone==Zone.CONTAINER?CookRules.vesselName(item.getType(),item.getBaseName()):item.getBaseName();
            return name.equalsIgnoreCase(base) || link!=null && link.getName().equalsIgnoreCase(base);
        }
        String tip(String text) {
            return filter==null?text:text+"\n"+filter.hint;
        }
    }

    private static final Field ITEMS = field(RecipeListWindow.class, "recipeItemList");
    static Field field(Class<?> owner, String name) {
        try {
            Field f = owner.getDeclaredField(name);
            f.setAccessible(true);
            return f;
        } catch (ReflectiveOperationException ex) { throw new IllegalStateException(name, ex); }
    }

    @SuppressWarnings("unchecked")
    static <T> T read(Field field, Object owner) {
        try { return (T) field.get(owner); }
        catch (IllegalAccessException ex) { throw new IllegalStateException(field.getName(), ex); }
    }

    final Map<Short,Recipe> known = new HashMap<>();
    private CookDanky reference;
    boolean danky;
    Recipe lookup(Short id) {
        if(id==null)return null;
        if(id==CookBread.SLICE.getRecipeId())return CookBread.SLICE;
        if(id==CookWater.SALT.getRecipeId())return CookWater.SALT;
        Recipe r=known.get(id);
        return r==null && reference!=null ? reference.lookup(id) : r;
    }
    void catalog(boolean useDanky) {
        if(useDanky && danky)return;
        danky=useDanky;
        if(danky && reference==null)reference=new CookDanky();
        sorted.clear();
        sorted.addAll(danky?reference.catalog:known.values());
        sorted.sort(Comparator.comparing(CookRecipes::skill, String.CASE_INSENSITIVE_ORDER)
                .thenComparing(CookRecipes::title, String.CASE_INSENSITIVE_ORDER)
                .thenComparingInt(Recipe::getRecipeId));
    }
    final List<Recipe> sorted = new ArrayList<>();
    final List<Recipe> path = new ArrayList<>();
    final List<Line> lines = new ArrayList<>();
    final List<Line> currentLines = new ArrayList<>();
    private static final class Branch {
        final int index;
        final CookCut result;
        final CookIngredientFilter prepared;
        final String grain;
        final List<Line> parentLines;
        final long parentContainer;
        long receiver;
        Branch(int index,List<Line> lines,Line line,Recipe next,long parentContainer,long receiver) {
            this.index=index;
            parentLines=new ArrayList<>(lines);
            grain=CookProducts.grainProduct(next.getName())?CookProducts.grain(line.name):null;
            this.parentContainer=parentContainer;
            this.receiver=receiver;
            CookCut output=CookCut.parse(next.getName());
            boolean fillet=output!=null && output.fillet && output.getClass().isInstance(line.cut) && line.cut.fillet;
            boolean meat=output instanceof CookMeat && ((CookMeat)output).processed() &&
                    line.cut instanceof CookMeat && ((CookMeat)line.cut).material!=0;
            result=fillet || meat?line.cut.withDefaults(output):null;
            prepared=line.filter!=null && line.filter.food!=null && !line.filter.state.isEmpty()?
                    line.filter:null;
        }
    }
    private final List<Branch> branches = new ArrayList<>();
    long parentContainer() { return branches.isEmpty()?0:branches.get(branches.size()-1).parentContainer; }
    int parentRatio() {
        if (branches.isEmpty()) return 0;
        Branch step=branches.get(branches.size()-1);
        return CookJug.ratio(path.get(path.size()-2),step.parentLines.get(step.index));
    }
    String parentRange(CookTargets targets,long vessel) {
        if (branches.isEmpty() || vessel<=0) return "";
        Branch step=branches.get(branches.size()-1);
        Recipe parent=path.get(path.size()-2);
        return targets.batch(this,vessel,parent,step.parentLines).range(step.parentLines.get(step.index));
    }
    long stepReceiver() { return branches.isEmpty()?0:branches.get(branches.size()-1).receiver; }
    void chooseReceiver(long id) { branches.get(branches.size()-1).receiver=id; }
    private CookCut cutResult;
    int selected = -1;
    Recipe goal() { return path.isEmpty() ? null : path.get(0); }
    Recipe current() { return path.isEmpty() ? null : path.get(path.size()-1); }
    final Map<Short,CookDistribution> distributeTo=new HashMap<>();
    CookDistribution distribution(long owner) {
        CookDistribution mode=current()==null?null:distributeTo.get(current().getRecipeId());
        return mode!=null && mode.owner==owner?mode:null;
    }
    String stepName(int level) {
        if (level>0 && branches.get(level-1).grain!=null)
            return branches.get(level-1).grain+" "+path.get(level).getName();
        CookIngredientFilter prepared=stepFilter(level);
        if (prepared!=null) return prepared.preparationTitle();
        CookCut result=level==0?null:branches.get(level-1).result;
        return result==null?title(path.get(level)):result.label(result.fillet);
    }
    CookIngredientFilter stepFilter(int level) { return level<=0?null:branches.get(level-1).prepared; }
    String currentName() { return stepName(path.size()-1); }
    CookIngredientFilter preparedResult() {
        CookIngredientFilter filter=stepFilter(path.size()-1);
        return filter!=null?filter:CookIngredientFilter.prepared(current().getName());
    }
    CookCut resultCut() { return cutResult; }
    String resultGrain() { return branches.isEmpty()?null:branches.get(branches.size()-1).grain; }
    boolean matchesResult(InventoryMetaItem item) {
        Recipe r=current();
        if(r==null || item.isUnfinished())return false;
        if(resultGrain()!=null && !CookIngredientFilter.sameProduct(currentName(),item))return false;
        CookIngredientFilter group=preparedResult();
        if(group!=null)return group.matches(item.getBaseName());
        return CookPair.matches(r,cutResult,item);
    }

    void refresh(RecipeListWindow book) {
        List<RecipeListItem> nativeRows = read(ITEMS, book);
        known.clear();
        if (nativeRows != null) {
            for (RecipeListItem row : nativeRows) {
                if (!row.isKnown()) continue;
                Recipe r = book.getRecipe(row.getRecipeId());
                if (r != null) known.put(r.getRecipeId(), r);
            }
        }
        CookPreparations.include(known);
        known.put(CookWater.SALT.getRecipeId(),CookWater.SALT);
        catalog(danky);
        if (goal() == null) return;
        // Rebuild the path against fresh server objects, including removed links.
        Recipe root = lookup(goal().getRecipeId());
        List<Recipe> old = new ArrayList<>(path);
        List<Branch> edges = new ArrayList<>(branches);
        int was = selected;
        pin(root);
        if (root == null) return;
        for (int i=0; i<edges.size(); i++) {
            int index=edges.get(i).index;
            if (index >= currentLines.size()) return;
            Recipe prior=lookup(old.get(i+1).getRecipeId());
            Line option=offeredLine(currentLines.get(index),prior);
            if (option==null) return;
            // Two different vegetables can point to the very same recipe ID.
            CookIngredientFilter priorFilter=edges.get(i).prepared;
            CookIngredientFilter filter=option.filter;
            if (!Objects.equals(priorFilter==null?null:priorFilter.food,filter==null?null:filter.food)) return;
            Branch previous=edges.get(i);
            enterStep(index,option,prior,previous.parentContainer,previous.receiver);
        }
        if (was >= 0 && was < currentLines.size() && currentLines.get(was).link == null) selected = was;
    }

    private static boolean milledSalt(Recipe r) {
        return r!=null && Math.abs(r.getRecipeId())==575 && "salt".equalsIgnoreCase(r.getName());
    }

    Recipe saltMill(Line line) {
        if (milledSalt(line.link)) return line.link;
        Recipe mill=known.get((short)575);
        if (milledSalt(mill)) return mill;
        // Some books give only the ingredient name. The read-only card can
        // show the preparation without pretending the server taught it.
        if (reference==null) reference=new CookDanky();
        return reference.lookup((short)-575);
    }

    static String title(Recipe r) {
        if (milledSalt(r)) return "Salt (Rock Salt)";
        return r==CookWater.SALT?"Salt (Salty Water)":CookDairy.title(r.getName());
    }
    static String skill(Recipe r) {
        return r.getSkillName() == null || r.getSkillName().isEmpty() ? "Other" : r.getSkillName();
    }

    boolean matches(Recipe r,String name,String ingredient) {
        String n=name.trim().toLowerCase(Locale.ROOT),q=ingredient.trim().toLowerCase(Locale.ROOT);
        if (r==CookWater.SALT) n=n.replace("salted water","salty water");
        if (!title(r).toLowerCase(Locale.ROOT).contains(n) && !r.getName().toLowerCase(Locale.ROOT).contains(n) &&
                !(r==CookBread.SLICE && "sliced bread".contains(n))) return false;
        if (q.isEmpty()) return true;
        for (Line line:describe(r)) if (line.zone==Zone.INGREDIENT &&
                (line.name.toLowerCase(Locale.ROOT).contains(q) ||
                 !line.preparations.isEmpty() && line.preparations.stream().anyMatch(option->option.name.toLowerCase(Locale.ROOT).contains(q)) ||
                 CookWater.salty(q) &&
                 CookWater.salty(line.name.toLowerCase(Locale.ROOT)) ||
                 line.filter!=null && line.filter.hint.toLowerCase(Locale.ROOT).contains(q))) return true;
        return false;
    }

    private final Runnable changedGoal;
    CookRecipes() { this(()->{}); }
    CookRecipes(Runnable changedGoal) { this.changedGoal=changedGoal; }

    void pin(Recipe recipe) {
        Recipe previous=goal();
        path.clear();
        branches.clear();
        selected = -1;
        if (recipe != null && lookup(recipe.getRecipeId()) == recipe) path.add(recipe);
        // Server refreshes replace Recipe objects and rebuild the path.
        // Only a different master recipe ends the current preparation.
        if (previous!=null && (goal()==null || previous.getRecipeId()!=goal().getRecipeId())) {
            distributeTo.clear();
            changedGoal.run();
        }
        lines.clear();
        lines.addAll(describe(goal()));
        showCurrent();
    }

    void chooseMainLine(int i) {
        if (i < 0 || i >= lines.size()) return;
        while (path.size() > 1) back();
        chooseStep(i);
    }

    // Resolve only on explicit selection. The two books and an open reference
    // card stay independent when the game later announces a discovery.
    Recipe forCooking(Recipe card) {
        if(!CookDanky.reference(card))return card;
        if(card.getRecipeId()>-10000) {
            Recipe nativeRecipe=known.get((short)-card.getRecipeId());
            if(nativeRecipe!=null && title(card).equalsIgnoreCase(title(nativeRecipe)))return nativeRecipe;
        }
        return card;
    }

    void chooseStep(int i) { chooseStep(i,0); }
    void chooseStep(int i,long parentContainer) {
        if (i < 0 || i >= currentLines.size()) return;
        chooseStep(i,parentContainer,currentLines.get(i).link);
    }

    private Line offeredLine(Line line,Recipe method) {
        if (method==null) return null;
        if (line.saltMethods() && method==CookWater.SALT) return line;
        for (Line option:line.preparations)
            if (option.link==method || forCooking(option.link)==method) return option;
        Recipe link=line.saltMethods()?saltMill(line):line.link;
        return link==method || forCooking(link)==method?line:null;
    }

    void chooseStep(int i,long parentContainer,Recipe method) {
        if (i<0 || i>=currentLines.size()) return;
        Line line=currentLines.get(i);
        Line option=method==null?line:offeredLine(line,method);
        if (option!=null) enterStep(i,option,forCooking(method),parentContainer,parentContainer);
    }

    private void enterStep(int i,Line option,Recipe next,long parentContainer,long receiver) {
        if (next == null || path.contains(next)) {
            selected=i;
            return;
        }
        branches.add(new Branch(i,currentLines,option,next,parentContainer,receiver));
        path.add(next);
        selected=-1;
        showCurrent();
    }

    void back() {
        if (path.size() <= 1) { selected=-1; return; }
        path.remove(path.size()-1);
        branches.remove(branches.size()-1);
        selected=-1;
        showCurrent();
    }

    int mainSelection() { return branches.isEmpty() ? selected : branches.get(0).index; }

    // Display names only. The real template names and icons still drive the selectors.
    static String equipmentTitle(String name) {
        StringBuilder title=new StringBuilder(name);
        for (int i=0;i<name.length();i++) {
            if (name.charAt(i)=='(' || name.charAt(i)==',') break;
            if (i==0 || name.charAt(i-1)==' ') title.setCharAt(i,Character.toUpperCase(name.charAt(i)));
        }
        return title.toString();
    }
    static List<String> requirementTypes(List<Line> lines,Zone zone) {
        Map<String,String> types=new LinkedHashMap<>();
        for (Line line:lines) {
            if (line.zone!=zone || CookTargets.blank(line.name)) continue;
            String name=line.name.trim().replaceFirst("(?i)^any\\s+","");
            if (zone==Zone.COOKER && name.equalsIgnoreCase("campfire")) name="Fireplace";
            if (name.isEmpty()) continue;
            types.putIfAbsent(name.toLowerCase(Locale.ROOT),equipmentTitle(name));
        }
        List<String> result=new ArrayList<>(types.values());
        if (zone==Zone.COOKER)
            result.sort(Comparator.comparingInt(s->s.equalsIgnoreCase("Forge")?-1:s.equalsIgnoreCase("Fireplace")?1:0));
        return result;
    }

    private void showCurrent() {
        currentLines.clear();
        currentLines.addAll(current() == goal() ? lines : describe(current()));
        cutResult=branches.isEmpty()?null:branches.get(branches.size()-1).result;
        if(cutResult==null && current()!=null)cutResult=CookCut.parse(current().getName());
        String grain=resultGrain();
        if (grain!=null) {
            for (int i=0;i<currentLines.size();i++) {
                Line input=currentLines.get(i);
                if (input.zone!=Zone.INGREDIENT) continue;
                if (input.filter!=null && input.filter.group.equals("cereal")) {
                    CookIngredientFilter narrowed=input.filter.narrow(grain);
                    currentLines.set(i,input.constrained(narrowed.label(),narrowed));
                } else if (CookProducts.grainProduct(input.name) && CookProducts.grain(input.name)==null)
                    currentLines.set(i,input.constrained(grain+" "+input.name,null));
            }
        }
        CookIngredientFilter prepared=stepFilter(path.size()-1);
        if(prepared==null && (cutResult==null || !cutResult.specific() ||
                !cutResult.fillet && !(cutResult instanceof CookMeat && ((CookMeat)cutResult).processed())))return;
        // Constrain the input of this step only. The shared recipe and its
        // standalone selection must continue to accept other species.
        for(int i=0;i<currentLines.size();i++) {
            Line line=currentLines.get(i);
            if(prepared!=null) {
                if(line.filter==null || !line.filter.group.equals(prepared.group) || line.filter.food!=null)continue;
                CookIngredientFilter narrowed=line.filter.narrow(prepared.food);
                currentLines.set(i,line.constrained(narrowed.label(),narrowed));
            } else if(!cutResult.fillet && line.cut instanceof CookMeat && !line.cut.fillet) {
                CookMeat input=((CookMeat)line.cut).inputFor((CookMeat)cutResult);
                currentLines.set(i,line.constrained(input.label(false),null));
            } else if(cutResult.fillet && cutResult.getClass().isInstance(line.cut) && !line.cut.fillet) {
                currentLines.set(i,line.constrained(cutResult.withDefaults(line.cut).label(false),null));
            }
        }
    }

    // Hand is the character's working hand, not an inventory ingredient or
    // an empty active slot. Keep it separate from the numbered supply rows.
    static boolean usesHand(Recipe recipe) {
        RecipeIngredientGroup active=recipe==null?null:recipe.getActiveItemGroup();
        return active!=null && ("hand".equalsIgnoreCase(active.getName()) ||
                active.getIngredients().size()==1 && "hand".equalsIgnoreCase(active.getIngredients().get(0).getName()));
    }

    boolean paired() {
        return currentLines.size()==2 && currentLines.get(0).zone==Zone.INGREDIENT &&
                currentLines.get(1).zone==Zone.INGREDIENT && "Active".equals(currentLines.get(0).role) &&
                "Target".equals(currentLines.get(1).role);
    }

    boolean toolAndIngredient() {
        return currentLines.size()==2 && currentLines.get(0).zone==Zone.TOOL &&
                currentLines.get(1).zone==Zone.INGREDIENT && "Target".equals(currentLines.get(1).role);
    }

    // The target ID is the liquid inside a vessel, never the vessel itself.
    // Recipes with their own cooking pot still use the measuring controls.
    boolean toolOnLiquid() {
        return toolAndIngredient() && CookJug.liquid(current(),currentLines.get(1));
    }

    boolean chooseLiquid(Line line) {
        return line.milk || "Target".equals(line.role) && toolOnLiquid();
    }

    // A hand preparation can send the input unchanged only if the parent
    // also accepts it. Ordinary storage remains available for staging.
    boolean needsPreparation(InventoryMetaItem source,long destination,InventoryMetaItem vessel) {
        if (source==null || !toolAndIngredient() || branches.isEmpty()) return false;
        Branch step=branches.get(branches.size()-1);
        boolean forParent=destination>0 && destination==step.parentContainer;
        for (Line line:step.parentLines) {
            if (line.zone==Zone.INGREDIENT && line.matches(source)) return false;
            if (!forParent && line.zone==Zone.CONTAINER && vessel!=null && line.matches(vessel)) forParent=true;
        }
        return forParent;
    }

    boolean singleTarget() {
        return toolAndIngredient() || currentLines.size()==1 && currentLines.get(0).zone==Zone.INGREDIENT &&
                "Target".equals(currentLines.get(0).role);
    }

    // Several learned alternatives in one native group still supply just one action ID slot.
    private static Line input(String role,RecipeIngredientGroup group,List<Line> alternatives) {
        if (alternatives.size()==1) return alternatives.get(0);
        String label=CookTargets.blank(group.getName())?alternatives.get(0).name:group.getName();
        return new Line(role,label,Zone.INGREDIENT,group.getIconId(),null,
                item->alternatives.stream().anyMatch(line->line.matches(item)));
    }

    List<Line> describe(Recipe r) {
        List<Line> lines=recipeLines(r);
        if (lines.size()==2 && lines.get(0).zone==Zone.TOOL && lines.get(1).milk && "Target".equals(lines.get(1).role)) {
            Line milk=lines.get(1);
            milk.minimumGrams=CookDairy.butterMilkGrams(r,milk.name);
        }
        return lines;
    }

    private List<Line> recipeLines(Recipe r) {
        List<Line> out = new ArrayList<>();
        if (r == null) return out;
        if (r==CookBread.SLICE) {
            Recipe bread=reference==null?known.get((short)764):reference.lookup((short)-764);
            return CookPreparations.sliceLines(bread!=null && "bread".equalsIgnoreCase(bread.getName())?bread:null);
        }
        if (CookPreparations.local(r)) return CookPreparations.describe(r);
        if (CookDanky.reference(r) && reference!=null) return reference.describe(r,known);
        if (r.getContainers()!=null)
            for (RecipeIngredient item : r.getContainers()) add(out,"Container",Zone.CONTAINER,item);
        if (r.getCookers()!=null)
            for (RecipeIngredient item : r.getCookers()) add(out,"Cooker",Zone.COOKER,item);
        if (r==CookWater.SALT) {
            Line water=new Line("Mandatory","Salty Water",Zone.INGREDIENT,CookRules.icon("water"),null);
            water.minimumGrams=CookWater.GRAMS_PER_SALT;
            out.add(water);
            return out;
        }
        RecipeIngredientGroup active=r.getActiveItemGroup();
        if (!usesHand(r)) group(r,out,"Active",active);
        int split=out.size();
        group(r,out,"Target",r.getTargetItemGroup());
        List<Line> targets=out.subList(split,out.size());
        if (targets.size()>1 && (split==0 || split==1 && out.get(0).zone==Zone.TOOL) &&
                targets.stream().allMatch(line->line.link!=null && line.filter!=null && !line.filter.state.isEmpty() &&
                        Objects.equals(line.filter.food,targets.get(0).filter.food) &&
                        line.filter.group.equals(targets.get(0).filter.group))) {
            Line target=Line.preparationTarget(targets);
            targets.clear();
            out.add(target);
        }
        if (split>0 && split<out.size() && out.size()>2 && (r.getGroups()==null || r.getGroups().isEmpty()) &&
                out.stream().allMatch(line->line.zone==Zone.INGREDIENT)) {
            return Arrays.asList(input("Active",active,out.subList(0,split)),
                    input("Target",r.getTargetItemGroup(),out.subList(split,out.size())));
        }
        int groupId=0;
        if (r.getGroups()!=null) for (RecipeGroup g : r.getGroups()) {
            int shared=groupId++;
            for (RecipeIngredientGroup items : g.getIngredientGroups()) {
                int first=out.size();
                String role=g.getGroupTypeName();
                if ("Mandatory".equals(role) || "Optional".equals(role)) singleChoices(out,items,"Optional".equals(role));
                boolean single=out.size()>first;
                if (!single) group(r,out,role,items);
                int id=single?groupId++:shared;
                for (int i=first;i<out.size();i++) out.get(i).group=id;
            }
        }
        return out;
    }

    // Only the alternatives of one native slot share a count. Two slots can
    // legitimately point to the same recipes, e.g. onion and carrot in Stock.
    private void singleChoices(List<Line> out,RecipeIngredientGroup group,boolean optional) {
        String label=group.getName();
        if (CookTargets.blank(label) || group.isTool() || group.getIngredients().size()<2) return;
        String quantity=label.toLowerCase(Locale.ROOT).trim();
        if (quantity.matches(".*\\(x\\d+\\+?\\)$") && !quantity.endsWith("(x1)")) return;
        // Plain category members (e.g. the four cereals) already share a filter.
        if (CookIngredientFilter.forName(label)!=null && group.getIngredients().stream().noneMatch(child->
                child.getLinkRecipeId()>=0 || child.getName()!=null && CookIngredientFilter.prepared(child.getName())!=null)) return;
        CookCut requirement=CookCut.parse(label);
        List<Line> options=new ArrayList<>();
        Set<String> seen=new HashSet<>();
        for (RecipeIngredient child:group.getIngredients()) {
            if (child.isTool() || CookPreparations.cookingTool(child.getName())) return;
            Recipe link=child.isLinkKnown()?known.get(child.getLinkRecipeId()):null;
            if (child.getLinkRecipeId()>=0 && link==null) continue;
            String name=link==null?child.getName():title(link);
            if (CookTargets.blank(name)) continue;
            CookCut cut=CookCut.parse(name);
            if (requirement!=null && requirement.getClass().isInstance(cut) && requirement.fillet==cut.fillet)
                name=requirement.withDefaults(cut).label(requirement.fillet);
            CookIngredientFilter prepared=CookIngredientFilter.prepared(name,label);
            if (optional && prepared==null && link==null) return;
            String role=optional?"Zero or one":"One of";
            Line option=prepared==null?new Line(role,name,Zone.INGREDIENT,child.getIconId(),link):
                    Line.preparation(role,child.getIconId(),link,prepared);
            if (!seen.add(option.name.toLowerCase(Locale.ROOT))) continue;
            option.choiceName=prepared!=null && prepared.food!=null?equipmentTitle(prepared.food):label;
            options.add(option);
        }
        if (options.size()>1) out.addAll(options);
    }

    private void group(Recipe recipe,List<Line> out,String role,RecipeIngredientGroup g) {
        if (g == null) return;
        String label=CookDairy.inputName(recipe,g.getName());
        // A category with several concrete alternatives is still one selectable slot.
        boolean groupTool=g.isTool() || CookPreparations.cookingTool(label);
        if (!groupTool && CookIngredientFilter.forName(label)!=null &&
                g.getIngredients().stream().allMatch(item -> !item.isTool() && item.getLinkRecipeId()<0)) {
            out.add(new Line(role,label,Zone.INGREDIENT,g.getIconId(),CookPreparations.ingredient(label,known)));
            return;
        }
        if (g.getIngredients().isEmpty()) {
            if (label!=null && !label.isEmpty()) out.add(new Line(groupTool?"Tool":role,label,groupTool?Zone.TOOL:Zone.INGREDIENT,
                    g.getIconId(),CookPreparations.ingredient(label,known)));
            return;
        }
        // The group name is the visible ingredient. Children may name recipes
        // which the character has not learned, even in a known parent recipe.
        int before=out.size();
        for (RecipeIngredient ing : g.getIngredients()) {
            if (ing.getLinkRecipeId()>=0 && (!ing.isLinkKnown() || !known.containsKey(ing.getLinkRecipeId()))) continue;
            boolean tool=groupTool || ing.isTool() || CookPreparations.cookingTool(ing.getName());
            String name=CookDairy.inputName(recipe,ing.getName());
            if (!tool && !CookTargets.blank(label) && "water".equalsIgnoreCase(name) &&
                    CookWater.water(CookWater.identity(label))) name=label;
            Recipe link=ing.isLinkKnown() ? known.get(ing.getLinkRecipeId()) : null;
            CookCut groupCut=tool?null:CookCut.parse(label);
            CookCut childCut=tool?null:CookCut.parse(name);
            String dairy=tool?null:CookDairy.nativeName(label,name,link,g.getIngredients().size()>1);
            if (dairy!=null) {
                out.add(new Line(role,dairy,Zone.INGREDIENT,ing.getIconId(),link));
                continue;
            }
            if(!tool && (CookBread.requirement(label) || !CookTargets.blank(label) && CookProducts.grain(label)!=null))
                name=label;
            if(groupCut!=null) {
                if(childCut==null)name=label;
                else if(groupCut.getClass()==childCut.getClass() && groupCut.fillet==childCut.fillet && !label.equalsIgnoreCase(name))
                    name=groupCut.withDefaults(childCut).label(groupCut.fillet);
            }
            if(link==null&&!tool)link=CookPreparations.ingredient(name,known);
            if (link!=null && !tool && groupCut==null && childCut==null && !CookTargets.blank(label)) {
                CookIngredientFilter prepared=CookIngredientFilter.prepared(link.getName(),label);
                if (prepared!=null && (prepared.food!=null || !label.equalsIgnoreCase(name))) {
                    out.add(Line.preparation(role,ing.getIconId(),link,prepared));
                    continue;
                }
                if (!label.equalsIgnoreCase(name)) name=label+" / "+link.getName();
            }
            out.add(new Line(tool ? "Tool" : role, name, tool?Zone.TOOL:Zone.INGREDIENT,ing.getIconId(),link));
        }
        if (before==out.size() && !CookTargets.blank(label))
            out.add(new Line(groupTool?"Tool":role,label,groupTool?Zone.TOOL:Zone.INGREDIENT,g.getIconId(),CookPreparations.ingredient(label,known)));
    }

    private void add(List<Line> out, String role, Zone zone, RecipeIngredient item) {
        Recipe link = item.isLinkKnown() ? known.get(item.getLinkRecipeId()) : null;
        if (zone==Zone.CONTAINER && CookJug.isJug(item.getName())) {
            out.add(CookJug.TOOL);
            return;
        }
        out.add(new Line(role,item.getName(),zone,item.getIconId(),link));
    }
}
