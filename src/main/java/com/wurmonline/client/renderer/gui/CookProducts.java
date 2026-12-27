package com.wurmonline.client.renderer.gui;

import com.wurmonline.client.game.inventory.InventoryMetaItem;
import com.wurmonline.client.resources.WurmCookUrl;
import com.wurmonline.shared.constants.ItemMaterials;
import com.wurmonline.shared.util.MaterialUtilities;
import java.io.*;
import java.util.*;
import java.util.regex.Pattern;

/** WU substitutes an ingredient's material ($) or real template (#) in recipe
 * results. Expand only known group members, never arbitrary prefixes/suffixes. */
final class CookProducts {
    private static final Map<String,Rule> RULES=new HashMap<>();
    private static final Map<String,Set<String>> INGREDIENTS=new HashMap<>();
    private static final Map<String,Rule> GRAINS=new HashMap<>();
    private static final Map<String,String> CEREAL_NAMES=new HashMap<>(), MEAT_NAMES=new HashMap<>();
    private static final Map<String,String> EQUIVALENTS=new HashMap<>();
    private static final Map<String,String> ALIASES=new HashMap<>();
    private static final Set<String> TEMPLATE_INPUTS=new HashSet<>(Arrays.asList(
            "fruit juice","jam","jelly","broth","biscuit","scone","pickle","cooking oil","vinegar"));
    private static final Pattern STATES=Pattern.compile("^(?:(?:any|raw|chopped|ground|mashed|diced|minced|cooked|fried|boiled|grilled|roasted|steamed|baked|undistilled|fermenting) )+");

    static {
        // Template names can be plural even when the cookbook uses the singular.
        for (String pair:new String[]{"green apple:apple","blue grapes:blue grape","green grapes:green grape",
                "cherries:cherry","olives:olive","strawberries:strawberry","raspberries:raspberry",
                "hazelnuts:hazelnut","pea pod:pea"}) {
            String[] names=pair.split(":");
            ALIASES.put(names[0],names[1]);
        }
        try (BufferedReader in=new BufferedReader(new InputStreamReader(WurmCookUrl.productNames(),"UTF-8"))) {
            for (String line;(line=in.readLine())!=null;) {
                String[] row=line.toLowerCase(Locale.ROOT).split("\t");
                Rule rule=new Rule(row[0],row[1],row[2],row[3],row.length>4?row[4]:null);
                RULES.put(rule.recipe,rule);
                // Keep the product around the material slot, including multiword
                // dishes such as "green * curry" and "* stew with dumplings".
                if (rule.group.equals("cereal") || rule.group.equals("meat")) {
                    Map<String,String> names=rule.group.equals("cereal")?CEREAL_NAMES:MEAT_NAMES;
                    String plain=row[3].replace("*","").replace("  "," ").trim();
                    names.put(STATES.matcher(plain).replaceFirst(""),rule.template);
                    names.put(rule.template,rule.template);
                }
                if (rule.group.equals("cereal")) {
                    GRAINS.put(rule.recipe,rule);
                    for (String form:rule.forms.keySet()) GRAINS.put(form,rule);
                }
                if (TEMPLATE_INPUTS.contains(rule.template)) {
                    Set<String> names=INGREDIENTS.computeIfAbsent(rule.template,k->new HashSet<>());
                    names.add(rule.recipe);
                    names.addAll(rule.forms.keySet());
                }
            }
        } catch (IOException e) { throw new IllegalStateException("Product names",e); }
        // Slicing and filleting are actions outside the recipe catalogue.
        CEREAL_NAMES.put("slice of bread","slice of bread");
        CEREAL_NAMES.put("sliced bread","slice of bread");
        for (String name:Arrays.asList("meat fillet","fillet of meat","fillet"))
            MEAT_NAMES.put(name,"meat fillet");
    }

    static boolean materialProduct(short icon,String plain,boolean grain) {
        String food=CookIngredientFilter.matchName(plain).toLowerCase(Locale.ROOT);
        if (food.startsWith("pile of ")) food=food.substring(8);
        String template=(grain?CEREAL_NAMES:MEAT_NAMES).get(STATES.matcher(food).replaceFirst(""));
        return template!=null && (CookRules.hasTemplate(icon,template) ||
                template.equals("meat") && CookRules.hasTemplate(icon,"cooked meat"));
    }

    private static final Pattern PIECES=Pattern.compile("\\s*\\(x\\d+\\+?\\)$");
    private static String key(String text) {
        String base=CookIngredientFilter.product(text).toLowerCase(Locale.ROOT);
        if (base.endsWith(")")) base=PIECES.matcher(base).replaceFirst("");
        return CookDairy.canonical(base.replace('+',' '));
    }
    private static String canonical(String text) { return ALIASES.getOrDefault(text,text); }
    private static String material(byte id) {
        return MaterialUtilities.getMaterialString(id).toLowerCase(Locale.ROOT);
    }
    private static Set<String> members(String group) {
        Set<String> names=new LinkedHashSet<>();
        if ("meat".equals(group)) {
            for (byte i=ItemMaterials.MATERIAL_MEAT_BEAR;i<=ItemMaterials.MATERIAL_MEAT_TOUGH;i++) names.add(material(i));
        } else if ("juice".equals(group)) {
            names.addAll(members("fruit"));
            names.addAll(members("berry"));
            names.add("pineapple");
        } else if ("sausage".equals(group)) {
            names.addAll(members("veg"));
            names.addAll(members("meat"));
            names.add("sausage");
        } else {
            for (String option:CookIngredientFilter.groupNames(group)) names.add(option.toLowerCase(Locale.ROOT));
        }
        return names;
    }

    private static final class Rule {
        final String recipe,template,group;
        final String fixedName;
        // Exact inventory names mapped to their originating ingredient.
        final Map<String,String> forms=new HashMap<>();
        final Set<String> sources=new HashSet<>();
        Rule(String recipe,String template,String group,String pattern,String fixedName) {
            this.recipe=recipe;
            this.template=template;
            this.group=group;
            this.fixedName=fixedName;
            if (group.equals("-")) {
                forms.put(pattern,"");
                return;
            }
            for (String member:members(group)) {
                String source=canonical(member);
                sources.add(source);
                String full=pattern.replace("*",member),shortName=pattern.replace("*",source);
                add(full,source);
                if (!full.equals(shortName)) {
                    add(shortName,source);
                    EQUIVALENTS.put(full,shortName);
                }
                if (group.equals("juice")) add(pattern.replace("*",source+" juice"),source);
                if (recipe.endsWith(" broth")) add(source+" broth",source);
            }
        }
        private void add(String form,String source) {
            forms.put(form,source);
            if (form.startsWith("raw ")) forms.put(form.substring(4),source);
        }
        String materialOf(byte id) {
            if (group.equals("cereal") && MaterialUtilities.isGrain(id) ||
                    group.equals("meat") && id>=ItemMaterials.MATERIAL_MEAT_BEAR && id<=ItemMaterials.MATERIAL_MEAT_TOUGH)
                return material(id);
            return null;
        }
        String variant(String base,byte id) {
            String label=forms.get(base);
            String mat=materialOf(id);
            if (label!=null) return mat==null || mat.equals(label)?label:null;
            if (!base.equals(recipe) && !base.equals(fixedName)) return null;
            return mat==null?"":mat;
        }
        String output(String base,byte id) {
            String result=variant(base,id);
            return result==null && base.startsWith("raw ")?variant(base.substring(4),id):result;
        }
        String source(String base,byte id) {
            if (group.equals("-")) return null;
            String name=STATES.matcher(base).replaceFirst("");
            if (group.equals("cereal")) {
                Rule grain=GRAINS.get(name);
                if (grain!=null) return grain.variant(name,id);
            } else if (group.equals("meat")) {
                CookMeat meat=CookMeat.parse(base);
                if (meat==null) return null;
                return materialOf(meat.material!=0?meat.material:id);
            } else if (group.equals("fish")) {
                CookFish fish=CookFish.parse(base);
                return fish==null?null:fish.species;
            } else if (group.equals("juice")) {
                if (!name.endsWith(" juice")) return null;
                name=name.substring(0,name.length()-6);
            } else if (group.equals("sausage") && name.endsWith(" sausage")) {
                name=name.substring(0,name.length()-8);
            } else if (name.endsWith(" gin") || name.endsWith(" brandy")) {
                name=name.substring(0,name.lastIndexOf(' '));
            }
            name=canonical(name);
            return sources.contains(name)?name:null;
        }
    }

    static boolean groupMember(String group,String base) {
        if (group.equals("oil")) group="cooking oil";
        Set<String> names=INGREDIENTS.get(group);
        return names!=null && names.contains(base);
    }

    private static String requirementKey(String label) {
        int slash=label.indexOf(" / ");
        String name=key(slash<0?label:label.substring(0,slash));
        return name.startsWith("any ")?name.substring(4):name;
    }

    static boolean ingredient(String requirement,InventoryMetaItem item) {
        if (item.isUnfinished()) return false;
        String wanted=requirementKey(requirement),base=key(item.getBaseName());
        // Butchering prefixes the template with the creature's name, which
        // can span several words. The fat icon is shared with wax products.
        // Eyeball Stew says raw, but the heart template has no cooking state.
        if (wanted.equals("raw heart")) wanted="heart";
        if (wanted.equals("fat") || wanted.equals("heart")) return CookRules.hasTemplate(item.getType(),wanted) &&
                (base.equals(wanted) || base.endsWith(" "+wanted) || base.startsWith(wanted+", ") ||
                        base.startsWith(wanted+" (") && base.endsWith(")"));
        if (CookWater.water(wanted)) return CookWater.matches(requirement,wanted,item.getBaseName(),base);
        Rule grain=GRAINS.get(wanted);
        if (grain!=null) {
            String actual=grain.variant(base,item.getMaterialId());
            return actual!=null && (wanted.equals(grain.recipe) || actual.equals(grain.forms.get(wanted)));
        }
        if (EQUIVALENTS.getOrDefault(wanted,wanted).equals(EQUIVALENTS.getOrDefault(base,base)) ||
                groupMember(wanted,base)) return true;
        Rule rule=RULES.get(wanted);
        if (rule!=null && rule.variant(base,item.getMaterialId())!=null) return true;
        return !base.isEmpty() && MaterialUtilities.isGrain(item.getMaterialId()) &&
                wanted.equals(key(CookIngredientFilter.materialName(item)));
    }

    // Only a generic requirement may inherit all the variants of a linked recipe.
    static boolean specific(String requirement,String recipe) {
        Rule rule=RULES.get(key(recipe));
        return rule!=null && rule.forms.containsKey(requirementKey(requirement));
    }

    static String grain(String requirement) {
        String name=requirementKey(requirement);
        Rule rule=GRAINS.get(name);
        return rule==null?null:rule.forms.get(name);
    }

    static boolean grainProduct(String name) { return GRAINS.containsKey(requirementKey(name)); }

    static short icon(String name) {
        CookDairy dairy=CookDairy.find(name);
        if (dairy!=null) return CookRules.icon(dairy.base);
        Rule rule=RULES.get(key(name));
        return CookRules.icon(rule==null || rule.template.startsWith("any ")?name:rule.template);
    }

    // A job owns its input snapshot, even after the player changes the book.
    static final class Expected {
        private final Rule rule;
        private final Set<String> sources=new HashSet<>();
        Expected(Recipe recipe) { rule=RULES.get(key(recipe.getName())); }
        void include(InventoryMetaItem item) {
            if (item!=null) include(item.getBaseName(),item.getMaterialId());
        }
        void include(String base,byte material) {
            if (rule==null) return;
            String source=rule.source(key(base),material);
            if (source!=null && !source.isEmpty()) sources.add(source);
        }
        boolean accepts(InventoryMetaItem item) {
            if (sources.isEmpty()) return true;
            String name=key(item.getBaseName());
            return name.equals(rule.fixedName) || sources.contains(rule.output(name,item.getMaterialId()));
        }
    }

    static boolean result(String name,InventoryMetaItem item) {
        String wanted=key(name),base=key(item.getBaseName());
        Rule rule=RULES.get(wanted);
        if (rule==null) return wanted.equals(base) || ("raw "+wanted).equals(base);
        return rule.output(base,item.getMaterialId())!=null;
    }
}
