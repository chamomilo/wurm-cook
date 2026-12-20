package com.wurmonline.client.renderer.gui;

import com.wurmonline.client.resources.WurmCookUrl;
import java.io.*;
import java.util.*;

/** WU output constraints, independent of the recipe's cooking vessel. */
final class CookRules {
    enum Bin { FSB, BSB, CRATE, OTHER }
    static final int HOLLOW=1, VESSEL=2, LIQUID=4, FOOD=8, BULK=16, DISH=32, STATE=64;
    private static final Map<Integer,Integer> common = new HashMap<>();
    private static final Map<Integer,Integer> possible = new HashMap<>();
    private static final Map<Integer,Map<String,Integer>> byName = new HashMap<>();
    private static final Map<String,Integer> models = new HashMap<>();
    static {
        try (BufferedReader in = new BufferedReader(new InputStreamReader(WurmCookUrl.outputRules(),"US-ASCII"))) {
            for (String line; (line=in.readLine())!=null;) {
                String[] fields=line.split("\\t",-1);
                int icon=Integer.parseInt(fields[0]), mask=Integer.parseInt(fields[1]);
                common.merge(icon,mask,(a,b)->a & b);
                possible.merge(icon,mask,(a,b)->a | b);
                byName.computeIfAbsent(icon,k->new HashMap<>()).merge(fields[3].toLowerCase(Locale.ROOT),mask,(a,b)->a & b);
                if (!fields[2].isEmpty()) {
                    String model=fields[2].endsWith(".")?fields[2]:fields[2]+".";
                    models.merge(model,icon,(a,b)->a.equals(b)?a:-1);
                }
            }
        } catch (IOException e) { throw new IllegalStateException("Output flags", e); }
    }

    /** Ground objects sometimes omit the icon. Prefer the longest matching model prefix. */
    static int worldIcon(int icon,String model) {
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

    static Bin bin(int icon, String base) {
        String key = base.toLowerCase(Locale.ROOT);
        if (icon==468 || key.contains("food storage bin")) return Bin.FSB;
        if (icon==469 || key.contains("bulk storage bin") || key.contains("bulk storage shelf")) return Bin.BSB;
        if (icon==311 || icon==312 || key.endsWith(" crate")) return Bin.CRATE;
        return Bin.OTHER;
    }

    static boolean liquid(int icon,String name) {
        String key=name==null?"":name.toLowerCase(Locale.ROOT).trim();
        return (byName.getOrDefault(icon,Collections.emptyMap()).getOrDefault(key,common.getOrDefault(icon,0)) & LIQUID)!=0;
    }

    /** Empty means eligible for a server attempt. Capacity, lock and permissions are live server state. */
    static String rejection(int icon, String name, int rarity, int aux, CookTargets.Node dest) {
        String key = name.toLowerCase(Locale.ROOT).trim();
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
        if ((flags & LIQUID)!=0 && dest.id!=CookTargets.MAIN &&
                possible.containsKey((int)dest.icon) && (possible.get((int)dest.icon) & VESSEL)==0)
            return "Liquid needs a vessel";
        return "";
    }
}
