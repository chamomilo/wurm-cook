package com.wurmonline.client.renderer.gui;

import java.lang.reflect.Field;
import java.util.*;

/** A character's native Cookbook is the only discovery source. */
final class CookRecipes {
    enum Zone { CONTAINER, COOKER, INGREDIENT, TOOL }
    static final class Line {
        final String role, name;
        final Zone zone;
        final short icon;
        final Recipe link;
        final CookIngredientFilter filter;
        int group=-1;
        boolean repeatable() { return "One or more".equals(role) || "Any".equals(role); }
        boolean optional() { return "Optional".equals(role) || "Zero or one".equals(role) || "Any".equals(role); }
        boolean alternatives() { return "One or more".equals(role) || "One of".equals(role) || "Zero or one".equals(role); }
        Line(String role, String name, Zone zone, short icon, Recipe link) {
            this.role = role;
            this.name = name;
            this.zone = zone;
            this.icon = icon;
            this.link = link;
            filter=zone==Zone.INGREDIENT?CookIngredientFilter.forName(name):null;
        }
        boolean matches(com.wurmonline.client.game.inventory.InventoryMetaItem item) {
            if (filter!=null) return filter.matches(item.getBaseName());
            if (item.getType()!=icon || CookTargets.blank(name)) return false;
            String base=item.getBaseName();
            if (zone==Zone.INGREDIENT) base=CookIngredientFilter.product(base);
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
    final List<Recipe> sorted = new ArrayList<>();
    final List<Recipe> path = new ArrayList<>();
    final List<Line> lines = new ArrayList<>();
    final List<Line> currentLines = new ArrayList<>();
    private final List<Integer> branches = new ArrayList<>();
    int selected = -1;
    Recipe goal() { return path.isEmpty() ? null : path.get(0); }
    Recipe current() { return path.isEmpty() ? null : path.get(path.size()-1); }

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
        sorted.clear();
        sorted.addAll(known.values());
        sorted.sort(Comparator.comparing(CookRecipes::skill, String.CASE_INSENSITIVE_ORDER)
                .thenComparing(Recipe::getName, String.CASE_INSENSITIVE_ORDER)
                .thenComparingInt(Recipe::getRecipeId));
        if (goal() == null) return;
        // Rebuild the path against fresh server objects, including removed links.
        Recipe root = known.get(goal().getRecipeId());
        List<Recipe> old = new ArrayList<>(path);
        List<Integer> edges = new ArrayList<>(branches);
        int was = selected;
        pin(root);
        if (root == null) return;
        for (int i=0; i<edges.size(); i++) {
            int index=edges.get(i);
            if (index >= currentLines.size()) return;
            Recipe next=currentLines.get(index).link;
            if (next == null || next.getRecipeId() != old.get(i+1).getRecipeId()) return;
            chooseStep(index);
        }
        if (was >= 0 && was < currentLines.size() && currentLines.get(was).link == null) selected = was;
    }

    static String skill(Recipe r) {
        return r.getSkillName() == null || r.getSkillName().isEmpty() ? "Other" : r.getSkillName();
    }

    void pin(Recipe recipe) {
        path.clear();
        branches.clear();
        selected = -1;
        if (recipe != null && known.get(recipe.getRecipeId()) == recipe) path.add(recipe);
        lines.clear();
        lines.addAll(describe(goal()));
        showCurrent();
    }

    void chooseMainLine(int i) {
        if (i < 0 || i >= lines.size()) return;
        while (path.size() > 1) back();
        chooseStep(i);
    }

    void chooseStep(int i) {
        if (i < 0 || i >= currentLines.size()) return;
        Recipe next=currentLines.get(i).link;
        if (next == null || path.contains(next)) {
            selected=i;
            return;
        }
        branches.add(i);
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

    int mainSelection() { return branches.isEmpty() ? selected : branches.get(0); }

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
    }

    List<Line> describe(Recipe r) {
        List<Line> out = new ArrayList<>();
        if (r == null) return out;
        if (r.getContainers()!=null)
            for (RecipeIngredient item : r.getContainers()) add(out,"Container",Zone.CONTAINER,item);
        if (r.getCookers()!=null)
            for (RecipeIngredient item : r.getCookers()) add(out,"Cooker",Zone.COOKER,item);
        group(out, "Active", r.getActiveItemGroup());
        group(out, "Target", r.getTargetItemGroup());
        int groupId=0;
        if (r.getGroups()!=null) for (RecipeGroup g : r.getGroups()) {
            int first=out.size();
            for (RecipeIngredientGroup items : g.getIngredientGroups()) group(out, g.getGroupTypeName(), items);
            for (int i=first;i<out.size();i++) out.get(i).group=groupId;
            groupId++;
        }
        return out;
    }

    private void group(List<Line> out, String role, RecipeIngredientGroup g) {
        if (g == null) return;
        String label = g.getName();
        // A category with several concrete alternatives is still one selectable slot.
        if (!g.isTool() && CookIngredientFilter.forName(label)!=null &&
                g.getIngredients().stream().allMatch(item -> !item.isTool() && item.getLinkRecipeId()<0)) {
            out.add(new Line(role,label,Zone.INGREDIENT,g.getIconId(),null));
            return;
        }
        if (g.getIngredients().isEmpty()) {
            if (label!=null && !label.isEmpty()) out.add(new Line(role,label,Zone.INGREDIENT,g.getIconId(),null));
            return;
        }
        // The group name is the visible ingredient. Children may name recipes
        // which the character has not learned, even in a known parent recipe.
        int before=out.size();
        for (RecipeIngredient ing : g.getIngredients()) {
            if (ing.getLinkRecipeId()>=0 && (!ing.isLinkKnown() || !known.containsKey(ing.getLinkRecipeId()))) continue;
            boolean tool=g.isTool() || ing.isTool();
            String name=ing.getName();
            Recipe link=ing.isLinkKnown() ? known.get(ing.getLinkRecipeId()) : null;
            if (link!=null && !CookTargets.blank(label) && !label.equalsIgnoreCase(name))
                name=label+" / "+link.getName();
            out.add(new Line(tool ? "Tool" : role, name, tool?Zone.TOOL:Zone.INGREDIENT,ing.getIconId(),link));
        }
        if (before==out.size() && !CookTargets.blank(label))
            out.add(new Line(g.isTool()?"Tool":role,label,g.isTool()?Zone.TOOL:Zone.INGREDIENT,g.getIconId(),null));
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
