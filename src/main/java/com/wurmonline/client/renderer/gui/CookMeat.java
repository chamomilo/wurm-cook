package com.wurmonline.client.renderer.gui;

import com.wurmonline.client.game.inventory.InventoryMetaItem;
import com.wurmonline.shared.constants.ItemMaterials;
import com.wurmonline.shared.util.MaterialUtilities;
import java.util.*;
import java.util.regex.*;

/** The native Fillet action copies the meat's material and food state to the result. */
final class CookMeat extends CookCut {
    private static final Map<String,Byte> MATERIALS=new HashMap<>();
    private static final Pattern NAME;
    static {
        for(byte id=ItemMaterials.MATERIAL_MEAT_BEAR;id<=ItemMaterials.MATERIAL_MEAT_TOUGH;id++)
            MATERIALS.put(MaterialUtilities.getMaterialString(id).toLowerCase(Locale.ROOT),id);
        String species=String.join("|",MATERIALS.keySet());
        NAME=Pattern.compile("^(?:any )?(?:("+String.join("|",STATES)+") )?(?:any )?"+
                "(?:("+species+") )?(meat fillet|meat|fillet)(?:\\s*[,]\\s*("+species+")|\\s*\\(("+species+"|any)\\))?$");
    }

    final byte material; // 0 means that the recipe accepts any meat material.
    private CookMeat(boolean fillet,byte material,int state) {
        super(fillet,state);this.material=material;
    }
    boolean specific() { return material!=0 || state>=0; }
    static CookMeat parse(String name) {
        if(name==null)return null;
        String text=CookIngredientFilter.uncounted(name).toLowerCase(Locale.ROOT);
        if(!text.contains("meat")&&!text.contains("fillet"))return null;
        int slash=text.indexOf(" / ");
        if(slash>=0)text=text.substring(0,slash);
        // A server-created item is named "fillet of meat", with its material
        // supplied separately or displayed after the name.
        text=text.trim();
        if(text.contains("(x"))text=text.replaceFirst("\\s*\\(x\\d+\\+?\\)$","");
        if(text.contains("fillet of "))text=text.replaceFirst("\\bfillet of ((?:\\w+ )?meat)\\b","$1 fillet");
        text=text.replace('+',' ');
        Matcher m=NAME.matcher(text);
        if(!m.matches())return null;
        String species=m.group(2)!=null?m.group(2):m.group(4)!=null?m.group(4):m.group(5);
        if(m.group(3).equals("fillet")&&species==null)return null;
        return new CookMeat(!m.group(3).equals("meat"),MATERIALS.getOrDefault(species,(byte)0),STATES.indexOf(m.group(1)));
    }

    // Cookbook groups and their child entries can specify different parts of a requirement.
    CookMeat withDefaults(CookCut fallback) {
        CookMeat other=(CookMeat)fallback;
        return new CookMeat(fillet,material==0?other.material:material,state<0?other.state:state);
    }

    static CookMeat filletOf(InventoryMetaItem source) {
        return productOf(source,true);
    }

    static CookMeat productOf(InventoryMetaItem source,boolean fillet) {
        CookMeat meat=parse(source.getBaseName());
        byte id=source.getMaterialId();
        if (id==0 || id==ItemMaterials.MATERIAL_MEAT) id=meat==null?0:meat.material;
        int state=source.getAuxData()&15;
        if (state==0 && meat!=null && meat.state>0) state=meat.state;
        return new CookMeat(fillet,id,state);
    }

    String label(boolean asFillet) {
        String text=(state<0?"":STATES.get(state)+" ")+(asFillet?"meat fillet":"meat");
        if(material!=0)text+=" ("+MaterialUtilities.getMaterialString(material)+")";
        return Character.toUpperCase(text.charAt(0))+text.substring(1);
    }

    boolean matches(short icon,String base,byte id,byte aux) {
        if(icon!=503 && icon!=523 || fillet && icon!=503)return false;
        CookMeat actual=parse(base);
        if(actual==null || actual.fillet!=fillet)return false;
        if(material!=0) {
            if(id==0 || id==ItemMaterials.MATERIAL_MEAT)id=actual.material;
            if(id!=material || actual.material!=0 && actual.material!=material)return false;
        }
        int food=aux&15;
        if(state==0)return icon!=523 && food==0 && actual.state<=0;
        if(state<0)return true;
        if(food==0)food=actual.state>0?actual.state:icon==523?7:0;
        return state==7?food>=1 && food<=7:food==state;
    }

    static String species(InventoryMetaItem item) {
        byte id=item.getMaterialId();
        if(id<ItemMaterials.MATERIAL_MEAT_BEAR || id>ItemMaterials.MATERIAL_MEAT_TOUGH)return "";
        return MaterialUtilities.getMaterialString(id);
    }
    static String shortName(InventoryMetaItem item,String original) {
        String material=species(item);
        if(material.isEmpty())return original;
        CookMeat meat=parse(item.getBaseName());
        return meat==null?original:material+(meat.fillet?" fillet":" meat");
    }
}
