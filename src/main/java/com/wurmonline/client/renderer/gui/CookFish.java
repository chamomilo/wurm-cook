package com.wurmonline.client.renderer.gui;

import com.wurmonline.client.game.inventory.InventoryMetaItem;
import java.util.*;
import java.util.regex.*;

/** Fish species are part of the server name, unlike meat materials. */
final class CookFish extends CookCut {
    static final short WHOLE=504, FILLET=524;
    private static final String SPECIES=String.join("|",CookIngredientFilter.fishNames()).toLowerCase(Locale.ROOT);
    private static final Pattern NAME=Pattern.compile("^(?:any )?(?:("+String.join("|",STATES)+") )?"+
            "(?:any )?(chopped )?(?:any )?(?:"+
            "fillets? of (fish|"+SPECIES+")|"+
            "(fish|"+SPECIES+")((?: fish)? fillets?)?|"+
            "fish fillet(?:, | \\()("+SPECIES+")\\)?)$");
    final String species; // null for a generic fish requirement
    final boolean chopped;

    private CookFish(String species,boolean fillet,boolean chopped,int state) {
        super(fillet,state);
        this.species=species;
        this.chopped=chopped;
    }

    static CookFish parse(String name) {
        if(name==null || name.isEmpty())return null;
        String text=CookIngredientFilter.matchName(name).toLowerCase(Locale.ROOT);
        if(text.contains("fillet fish"))text=text.replace("fillet fish","fish fillet");
        int slash=text.indexOf(" / ");
        if(slash>=0)text=text.substring(0,slash);
        if(text.contains("(x"))text=text.replaceFirst("\\s*\\(x\\d+\\+?\\)$","");
        if(text.contains("pile of "))text=CookIngredientFilter.product(text);
        Matcher m=NAME.matcher(text.replace('+',' ').trim());
        if(!m.matches())return null;
        String species=m.group(3)!=null?m.group(3):m.group(4)!=null?m.group(4):m.group(6);
        boolean fillet=m.group(4)==null || m.group(5)!=null;
        return new CookFish("fish".equals(species)?null:species,fillet,m.group(2)!=null,STATES.indexOf(m.group(1)));
    }

    boolean specific() { return species!=null || state>=0 || chopped; }
    String iconName() { return fillet?"fish fillet":species==null?"salmon":species; }
    CookFish withDefaults(CookCut fallback) {
        CookFish other=(CookFish)fallback;
        return new CookFish(species!=null?species:other.species,fillet,chopped||other.chopped,state<0?other.state:state);
    }
    CookFish asFillet(boolean chop) { return new CookFish(species,true,chop,state); }
    String label(boolean asFillet) {
        String text=(state<0?"":STATES.get(state)+" ")+(chopped?"chopped ":"")+
                (species==null?"fish":species)+(asFillet?" fillet":"");
        return Character.toUpperCase(text.charAt(0))+text.substring(1);
    }

    static CookFish productOf(InventoryMetaItem item) {
        return actual(item.getType(),item.getBaseName(),item.getAuxData());
    }
    private static CookFish actual(short icon,String base,byte aux) {
        if(icon!=WHOLE && icon!=FILLET)return null;
        CookFish fish=parse(base);
        if(fish==null || !fish.fillet && icon!=WHOLE)return null;
        int food=aux&15;
        return new CookFish(fish.species,fish.fillet,fish.chopped || (aux&16)!=0,
                food!=0?food:Math.max(0,fish.state));
    }
    boolean matches(short icon,String base,byte material,byte aux) {
        CookFish fish=actual(icon,base,aux);
        if(fish==null || fish.fillet!=fillet || fish.chopped!=chopped)return false;
        if(species!=null && !species.equals(fish.species))return false;
        return state<0 || (state==7?fish.state>=1 && fish.state<=7:fish.state==state);
    }
}
