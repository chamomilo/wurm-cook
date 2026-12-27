package com.wurmonline.client.renderer.gui;

import com.wurmonline.client.resources.WurmCookUrl;
import java.io.*;
import java.util.*;

/** WU output constraints, independent of the recipe's cooking vessel. */
final class CookRules {
    enum Bin { FSB, BSB, CRATE, OTHER }
    static final int HOLLOW=1, VESSEL=2, LIQUID=4, FOOD=8, BULK=16, DISH=32, STATE=64;
    private static final int NO_STORAGE=128;
    // Special insertion rules in Item.moveToItem and template restrictions.
    // Match template names, never a player's inscription on a bag or chest.
    private static final Set<String> specialized=new HashSet<>(Arrays.asList(
            "archaeology journal","almanac","almanac folder","book","quiver","tackle box","compartment",
            "fishing rod","fishing pole","fish keep net","fishing rod rack","saddle","armour stand",
            "weapons rack","polearms rack","bow rack","wine barrel rack","small barrel rack","planter rack",
            "amphora rack","crate rack","rack for empty bsb","wagoner container","kiln","smelter","ice box",
            "creature transporter","ship transporter","chicken coop","spirit house","spirit cottage",
            "spirit mansion","spirit castle","trash heap"));
    private static final Map<Integer,Integer> common = new HashMap<>();
    private static final Map<Integer,Integer> possible = new HashMap<>();
    private static final Map<Integer,Map<String,Integer>> byName = new HashMap<>();
    private static final Map<String,Integer> models = new HashMap<>();
    private static final Map<String,Short> icons = new HashMap<>();
    private static final Map<String,String> hotVessels = new HashMap<>();
    private static final List<String> temperatures=Arrays.asList("warm","very warm","hot","searing hot","boiling","glowing","frozen");
    private static final java.util.regex.Pattern TEMPERATURE_TAG=java.util.regex.Pattern.compile(
            "(?i)(?:^|\\s+)\\((?:"+String.join("|",temperatures)+")\\)(?=\\s|,|$)");
    // Hot Dog, Hot Chocolate and Hot Cross Bun are actual cookbook names.
    private static final java.util.regex.Pattern TEMPERATURE_PREFIX=java.util.regex.Pattern.compile(
            "(?i)^(?!hot (?:dog|chocolate|cross bun)\\b)(?:"+String.join("|",temperatures)+")\\s+");
    static {
        try (BufferedReader in = new BufferedReader(new InputStreamReader(WurmCookUrl.outputRules(),"US-ASCII"))) {
            for (String line; (line=in.readLine())!=null;) {
                String[] fields=line.split("\\t",-1);
                int icon=Integer.parseInt(fields[0]), mask=Integer.parseInt(fields[1]);
                icons.putIfAbsent(fields[3].toLowerCase(Locale.ROOT),(short)icon);
                if ((mask & HOLLOW)!=0 && specialized.contains(fields[3].toLowerCase(Locale.ROOT))) mask|=NO_STORAGE;
                common.merge(icon,mask,(a,b)->a & b);
                possible.merge(icon,mask,(a,b)->a | b);
                byName.computeIfAbsent(icon,k->new HashMap<>()).merge(fields[3].toLowerCase(Locale.ROOT),mask,(a,b)->a & b);
                if (!fields[2].isEmpty()) {
                    String model=fields[2].endsWith(".")?fields[2]:fields[2]+".";
                    models.merge(model,icon,(a,b)->a.equals(b)?a:-1);
                }
            }
        } catch (IOException e) { throw new IllegalStateException("Output flags", e); }
        // Heat can be a prefix or a parenthesized suffix in the base name.
        // Only accept exact aliases for known vessels with the matching icon.
        for (String vessel:Arrays.asList("baking stone","cake tin","cauldron","frying pan","open helm",
                "pie dish","plate","pottery bowl","pottery jar","roasting dish","sauce pan")) {
            hotVessels.put("glowing "+vessel,vessel);
            for (String state:temperatures)
                hotVessels.put(vessel+" ("+state+")",vessel);
        }
    }

    static boolean hasTemplate(short icon,String template) {
        return byName.getOrDefault((int)icon,Collections.emptyMap()).containsKey(template);
    }

    static boolean food(int icon,String base) {
        int flags=possible.getOrDefault(icon,0);
        if ((flags & (FOOD|DISH|LIQUID))==0) return false;
        String key=base.toLowerCase(Locale.ROOT);
        flags=byName.getOrDefault(icon,Collections.emptyMap()).getOrDefault(key,flags);
        if ((flags & (FOOD|DISH))!=0) return true;
        // Dyes and other crafting liquids can share icons with drinks and sauces.
        return (flags & LIQUID)!=0 && !key.endsWith("dye") && !key.endsWith(" ink")
                && !key.endsWith(" liquid") && !key.equals("lye") && !key.equals("source") && !key.equals("tannin");
    }

    static short icon(String name) {
        String base=name.toLowerCase(Locale.ROOT).replaceFirst("\\s*\\(x\\d+\\)$","");
        if(base.startsWith("meal (") && base.endsWith(")"))base="meal";
        CookFish fish=CookFish.parse(base);
        if(fish!=null)return fish.fillet?CookFish.FILLET:CookFish.WHOLE;
        while (!icons.containsKey(base) && base.contains(" ")) base=base.substring(base.indexOf(' ')+1);
        return icons.getOrDefault(base,(short)0);
    }

    static String vesselName(int icon,String base) {
        String vessel=hotVessels.get(base.toLowerCase(Locale.ROOT));
        return vessel!=null && byName.getOrDefault(icon,Collections.emptyMap()).containsKey(vessel)?vessel:base;
    }

    private static int heatStart(String name) {
        if (!name.endsWith(")")) return name.length();
        int start=name.lastIndexOf(" (");
        if (start<0) return name.length();
        String state=name.substring(start+2,name.length()-1);
        return temperatures.contains(state.toLowerCase(Locale.ROOT))?start:name.length();
    }

    static String heatSuffix(String name) { return name.substring(heatStart(name)); }
    // Match the server's base name, never the player's description. Temperature
    // may precede the material ("flour (glowing), rye") or a stack count.
    static String withoutHeat(String name) {
        if (name==null || name.isEmpty()) return name;
        if (name.indexOf('(')>=0) name=TEMPERATURE_TAG.matcher(name).replaceAll("").trim();
        return name.indexOf(' ')<0?name:TEMPERATURE_PREFIX.matcher(name).replaceFirst("");
    }
    static boolean sameBaseName(String a,String b) {
        return CookWater.identity(a).equals(CookWater.identity(b));
    }

    /** Ground objects sometimes omit the icon. Prefer the longest matching model prefix. */
    static int worldIcon(int icon,String model) {
        model=model.toLowerCase(Locale.ROOT);
        String prefix=model.endsWith(".")?model:model+".";
        while (prefix.length()>6) {
            Integer match=models.get(prefix);
            if (match!=null) return match<0?icon:match;
            int cut=prefix.lastIndexOf('.',prefix.length()-2);
            if (cut<0) break;
            prefix=prefix.substring(0,cut+1);
        }
        return Integer.MIN_VALUE;
    }

    static boolean container(int icon,String name) {
        name=vesselName(icon,name);
        return bin(icon,name)!=Bin.OTHER ||
                (byName.getOrDefault(icon,Collections.emptyMap()).getOrDefault(
                        name.toLowerCase(Locale.ROOT),0) & HOLLOW)!=0;
    }

    static boolean storage(int icon,String base) {
        String key=vesselName(icon,base).toLowerCase(Locale.ROOT).trim();
        int flags=byName.getOrDefault(icon,Collections.emptyMap()).getOrDefault(key,common.getOrDefault(icon,0));
        return (flags & NO_STORAGE)==0 && !specialized.contains(key);
    }

    static Bin bin(int icon, String base) {
        String key = base.toLowerCase(Locale.ROOT);
        if (icon==468 || key.contains("food storage bin")) return Bin.FSB;
        if (icon==469 || key.contains("bulk storage bin") || key.contains("bulk storage shelf")) return Bin.BSB;
        if (icon==311 || icon==312 || key.endsWith(" crate")) return Bin.CRATE;
        return Bin.OTHER;
    }

    static boolean liquid(int icon,String name) {
        String key=name==null?"":CookWater.template(withoutHeat(name.trim()).toLowerCase(Locale.ROOT));
        return (byName.getOrDefault(icon,Collections.emptyMap()).getOrDefault(key,common.getOrDefault(icon,0)) & LIQUID)!=0;
    }

    /** Empty means eligible for a server attempt. Capacity, lock and permissions are live server state. */
    static String rejection(int icon, String name, int rarity, int aux, CookTargets.Node dest) {
        String key = CookWater.template(withoutHeat(name.trim()).toLowerCase(Locale.ROOT));
        Integer exact=byName.getOrDefault(icon,Collections.emptyMap()).get(key);
        int flags = exact==null ? common.getOrDefault(icon,0) : exact;
        int any = exact==null ? possible.getOrDefault(icon,0) : exact;
        if (dest.bin != Bin.OTHER) {
            if (rarity > 0) return "Rarity";
            if ((any & DISH)!=0 || key.contains("cottage pie")) return "Prepared dish";
            if ((flags & BULK)==0) return "Not bulk";
            if (dest.bin==Bin.BSB && ((any & FOOD)!=0 || key.contains("diced meat"))) return "Food";
            if (dest.bin==Bin.FSB && (flags & FOOD)==0) return "Non-food";
            // Vanilla moveToItem checks both food state bits together.
            if ((any & STATE)!=0 && (aux & 0x90)==0x90) return "Processed food";
        }
        if ((flags & LIQUID)!=0 && !dest.playerInventory &&
                possible.containsKey((int)dest.icon) && (possible.get((int)dest.icon) & VESSEL)==0)
            return "Liquid needs a vessel";
        return "";
    }
}
