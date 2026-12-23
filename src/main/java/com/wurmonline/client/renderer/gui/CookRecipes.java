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
        private final java.util.function.Predicate<com.wurmonline.client.game.inventory.InventoryMetaItem> matcher;
        int group=-1;
        int ratio, pieces=1;
        String choiceHeading;
        boolean repeatable() { return "One or more".equals(role) || "Any".equals(role); }
        boolean optional() { return "Optional".equals(role) || "Zero or one".equals(role) || "Any".equals(role); }
        boolean alternatives() { return "One or more".equals(role) || "One of".equals(role) || "Zero or one".equals(role); }
        Line(String role, String name, Zone zone, short icon, Recipe link) {
            this(role,name,zone,icon,link,null);
        }
        Line(String role,String name,Zone zone,short icon,Recipe link,
                java.util.function.Predicate<com.wurmonline.client.game.inventory.InventoryMetaItem> matcher) {
            this.role = role;
            this.name = name;
            this.zone = zone;
            this.icon = icon;
            this.link = link;
            if(zone==Zone.INGREDIENT && CookBread.requirement(name))this.matcher=CookBread::rawSlice;
            else this.matcher=matcher;
            cut=zone==Zone.INGREDIENT?CookCut.parse(name):null;
            filter=zone==Zone.INGREDIENT?CookIngredientFilter.forName(name):null;
        }
        boolean matches(com.wurmonline.client.game.inventory.InventoryMetaItem item) {
            if(matcher!=null)return matcher.test(item);
            if(cut!=null)return cut.matches(item);
            if(zone==Zone.INGREDIENT && ("sausage".equalsIgnoreCase(name) || "any sausage".equalsIgnoreCase(name))
                    && CookSausage.ingredient(item))return true;
            if (filter!=null) return filter.matches(item.getBaseName()) || filter.matches(CookIngredientFilter.materialName(item));
            if (item.getType()!=icon || CookTargets.blank(name)) return false;
            if (zone==Zone.INGREDIENT) {
                String requirement=name.split(" / ",2)[0];
                return CookIngredientFilter.sameProduct(requirement,item) || link!=null && !CookPreparations.local(link) &&
                        !CookIngredientFilter.product(requirement).matches("(?i)(?:barley|wheat|rye|oat) flour") &&
                        CookIngredientFilter.sameProduct(link.getName(),item);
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
                .thenComparing(Recipe::getName, String.CASE_INSENSITIVE_ORDER)
                .thenComparingInt(Recipe::getRecipeId));
    }
    final List<Recipe> sorted = new ArrayList<>();
    final List<Recipe> path = new ArrayList<>();
    final List<Line> lines = new ArrayList<>();
    final List<Line> currentLines = new ArrayList<>();
    private static final class Branch {
        final int index;
        final CookCut result;
        Branch(int index,Line line) {
            this.index=index;
            CookCut output=CookCut.parse(line.link.getName());
            result=output!=null && output.fillet && output.getClass().isInstance(line.cut) && line.cut.fillet ?
                    line.cut.withDefaults(output) : null;
        }
    }
    private final List<Branch> branches = new ArrayList<>();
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
        CookCut result=level==0?null:branches.get(level-1).result;
        return result==null?path.get(level).getName():result.label(true);
    }
    CookCut resultCut() { return cutResult; }
    boolean matchesResult(InventoryMetaItem item) {
        Recipe r=current();
        if(r==null)return false;
        if(cutResult!=null)return cutResult.matches(item);
        if(r==CookBread.SLICE)return CookBread.rawSlice(item);
        if(CookSausage.recipe(r))return CookSausage.result(r,item);
        CookIngredientFilter group=CookIngredientFilter.chopped(r.getName(),null);
        if(group!=null)return !item.isUnfinished() && group.matches(item.getBaseName());
        return item.getType()==r.getIcon() && CookIngredientFilter.sameProduct(r.getName(),item);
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
            Recipe next=currentLines.get(index).link;
            Recipe prior=lookup(old.get(i+1).getRecipeId());
            if (next==null || prior==null || next!=prior && forCooking(next)!=prior) return;
            enterStep(index,prior);
        }
        if (was >= 0 && was < currentLines.size() && currentLines.get(was).link == null) selected = was;
    }

    static String skill(Recipe r) {
        return r.getSkillName() == null || r.getSkillName().isEmpty() ? "Other" : r.getSkillName();
    }

    boolean matches(Recipe r,String name,String ingredient) {
        String n=name.trim().toLowerCase(Locale.ROOT),q=ingredient.trim().toLowerCase(Locale.ROOT);
        if (!r.getName().toLowerCase(Locale.ROOT).contains(n) && !(r==CookBread.SLICE && "sliced bread".contains(n))) return false;
        if (q.isEmpty()) return true;
        for (Line line:describe(r)) if (line.zone==Zone.INGREDIENT &&
                (line.name.toLowerCase(Locale.ROOT).contains(q) ||
                 line.filter!=null && line.filter.hint.toLowerCase(Locale.ROOT).contains(q))) return true;
        return false;
    }

    void pin(Recipe recipe) {
        path.clear();
        branches.clear();
        selected = -1;
        if (recipe != null && lookup(recipe.getRecipeId()) == recipe) path.add(recipe);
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
            if(nativeRecipe!=null && card.getName().equalsIgnoreCase(nativeRecipe.getName()))return nativeRecipe;
        }
        return card;
    }

    void chooseStep(int i) {
        if (i < 0 || i >= currentLines.size()) return;
        enterStep(i,forCooking(currentLines.get(i).link));
    }

    private void enterStep(int i,Recipe next) {
        if (next == null || path.contains(next)) {
            selected=i;
            return;
        }
        branches.add(new Branch(i,currentLines.get(i)));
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
    static List<String> requirementTypes(List<Line> lines,Zone zone) {
        Map<String,String> types=new LinkedHashMap<>();
        for (Line line:lines) {
            if (line.zone!=zone || CookTargets.blank(line.name)) continue;
            String name=line.name.trim().replaceFirst("(?i)^any\\s+","");
            if (zone==Zone.COOKER && name.equalsIgnoreCase("campfire")) name="Fireplace";
            if (name.isEmpty()) continue;
            StringBuilder title=new StringBuilder(name);
            for (int i=0;i<name.length();i++) {
                if (i==0 || name.charAt(i-1)==' ') title.setCharAt(i,Character.toUpperCase(name.charAt(i)));
            }
            types.putIfAbsent(name.toLowerCase(Locale.ROOT),title.toString());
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
        if(cutResult==null || !cutResult.fillet || !cutResult.specific())return;
        // Constrain the input of this step only. The shared recipe and its
        // standalone selection must continue to accept other species.
        for(int i=0;i<currentLines.size();i++) {
            Line line=currentLines.get(i);
            if(!cutResult.getClass().isInstance(line.cut) || line.cut.fillet)continue;
            Line constrained=new Line(line.role,cutResult.withDefaults(line.cut).label(false),line.zone,line.icon,line.link);
            constrained.group=line.group;
            currentLines.set(i,constrained);
        }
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
        RecipeIngredientGroup active=r.getActiveItemGroup();
        // The native Hand marker denotes an action with no selected item.
        if (active!=null && !"hand".equalsIgnoreCase(active.getName())) group(out, "Active", active);
        int split=out.size();
        group(out, "Target", r.getTargetItemGroup());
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
                if ("Mandatory".equals(g.getGroupTypeName())) singleChoices(out,items);
                boolean single=out.size()>first;
                if (!single) group(out,g.getGroupTypeName(),items);
                int id=single?groupId++:shared;
                for (int i=first;i<out.size();i++) out.get(i).group=id;
            }
        }
        return out;
    }

    // Linked preparations of a single mandatory ingredient share one count.
    // Keep the surrounding mandatory ingredients and the parent's repeatable groups separate.
    private void singleChoices(List<Line> out,RecipeIngredientGroup group) {
        if (CookTargets.blank(group.getName())) return;
        String label=group.getName().toLowerCase(Locale.ROOT).replace('+',' ').trim();
        boolean butter=label.equals("any butter") || label.equals("butter");
        if (!butter && !label.endsWith("any veg") && !label.endsWith("any vegetable")) return;
        List<Line> options=new ArrayList<>();
        Set<String> seen=new HashSet<>();
        for (RecipeIngredient child:group.getIngredients()) {
            Recipe link=child.isLinkKnown()?known.get(child.getLinkRecipeId()):null;
            if (child.getLinkRecipeId()>=0 && link==null) continue;
            String name=link==null?child.getName():link.getName();
            if (butter && "butter".equalsIgnoreCase(name)) name="butter (cow)";
            if (CookTargets.blank(name) || !seen.add(name.toLowerCase(Locale.ROOT))) continue;
            if (!butter && !"chopped veg".equalsIgnoreCase(name) && !"mashed veg".equalsIgnoreCase(name)) return;
            if (butter && "any butter".equalsIgnoreCase(name)) return;
            Line option=new Line("One of",name,Zone.INGREDIENT,child.getIconId(),link);
            option.choiceHeading=butter?"1 piece of any butter":"1 piece of any veg";
            options.add(option);
        }
        out.addAll(options);
    }

    private void group(List<Line> out, String role, RecipeIngredientGroup g) {
        if (g == null) return;
        String label = g.getName();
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
            String name=ing.getName();
            Recipe link=ing.isLinkKnown() ? known.get(ing.getLinkRecipeId()) : null;
            CookCut groupCut=tool?null:CookCut.parse(label);
            CookCut childCut=tool?null:CookCut.parse(name);
            if(!tool && CookBread.requirement(label))name=label;
            if(groupCut!=null) {
                if(childCut==null)name=label;
                else if(groupCut.getClass()==childCut.getClass() && groupCut.fillet==childCut.fillet && !label.equalsIgnoreCase(name))
                    name=groupCut.withDefaults(childCut).label(groupCut.fillet);
            }
            if(link==null&&!tool)link=CookPreparations.ingredient(name,known);
            if (link!=null && groupCut==null && childCut==null && !CookTargets.blank(label) && !label.equalsIgnoreCase(name))
                name=label+" / "+link.getName();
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
