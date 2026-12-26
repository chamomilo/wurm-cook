package com.wurmonline.client.renderer.gui;

import com.wurmonline.client.comm.SimpleServerConnectionClass;
import com.wurmonline.client.game.inventory.InventoryMetaItem;
import java.util.*;
import static com.wurmonline.client.renderer.gui.CookJug.*;

/** One fixed source stack, measuring jug and receiving vessel. The HUD thread
 * sends at most one command per transition and never retries a missing receipt. */
final class CookExact {
    static final int MAX=100*150*150; // WU template 576, huge tub
    static final int DIGITS=Integer.toString(MAX).length();
    static final long TIMEOUT=10000;
    static int parse(String value) {
        if (value.isEmpty() || value.length()>DIGITS) return 0;
        int n=0;
        for (int i=0;i<value.length();i++) {
            int digit=value.charAt(i)-'0';
            if (digit<0 || digit>9) return 0;
            n=n*10+digit;
        }
        return n<=MAX?n:0;
    }

    // WU uses 1, 2, 5 per decade. Carrying 2 ones, 2 twos + 1,
    // 3 twos or 2 fives always reduces the count. Largest first is optimal.
    static int pours(int grams) {
        if (grams<1 || grams>MAX) throw new IllegalArgumentException("Invalid volume");
        int count=0,left=grams;
        for (int i=GRAMS.length-1;i>=0;i--) {
            count+=left/GRAMS[i];
            left%=GRAMS[i];
        }
        return count;
    }
    static int[] plan(int grams) {
        int[] settings=new int[pours(grams)];
        for (int i=GRAMS.length-1,k=0;i>=0;i--)
            while (grams>=GRAMS[i]) { settings[k++]=i; grams-=GRAMS[i]; }
        return settings;
    }

    // Ground objects can have a player-supplied title and may only exist as
    // window roots. Identify them by model before using the inventory base name.
    static int capacity(CookTargets.Node node) {
        if (node==null || node.id<=0 || node.closed || !node.storage) return 0;
        String model=node.model;
        if (model.startsWith("model.container.barrel.huge.oil.")) return 0;
        if (model.startsWith("model.container.barrel.huge.")) return MAX;
        if (model.startsWith("model.container.barrel.large.")) return 250000;
        if (model.startsWith("model.container.barrel.small.")) return 45000;
        switch (CookRules.vesselName(node.icon,node.base).toLowerCase(Locale.ROOT)) {
        case "huge tub": case "tub": return node.icon==245?MAX:0;
        case "large barrel": return 250000;
        case "small barrel": return 45000;
        case "bucket": case "small bucket": return 12000;
        case "pottery flask": return 250;
        case "water skin": return 2500;
        case "cauldron": return 64000;
        case "pottery bowl": return 9000;
        case "sauce pan": return 11*21*31;
        case "pie dish": case "cake tin": case "roasting dish": case "plate": return 6000;
        case "baking stone": return 15*25*35;
        case "open helm": case "pottery jar": return 2000;
        default: return 0;
        }
    }

    static int free(CookTargets t,long dest) {
        long room=capacity(t.nodes.get(dest));
        // WU reports grams for liquid, but not the dimensions of solid items.
        for (InventoryMetaItem item:t.inventory(dest)) room-=Math.max(0,grams(item));
        return (int)Math.max(0,room);
    }

    static String problem(CookTargets t,CookJug m,long dest,int amount) {
        if (m.jug<=0 || !t.inside(m.jug,t.main.id) || CookScan.unloaded(t,m.jug)) return "Move jug to inventory";
        if (!m.empty) return "Empty jug first";
        if (amount<=0 || amount>MAX) return "Specify required volume";
        InventoryMetaItem src=t.items.get(m.source);
        if (src==null || m.sourceOwner<=0 || !CookRules.liquid(src.getType(),src.getBaseName()) ||
                t.bulk(m.source) || m.sourceOwner==m.jug) return "Select a source";
        if (m.inSource<amount) return "Not enough liquid";
        if (dest==m.sourceOwner || dest==m.jug || t.inside(m.jug,dest)) return "Choose another container";
        if (!m.line.matches(src) && capacity(t.nodes.get(dest))!=MAX) return "Choose a huge tub";
        return roomProblem(t,dest,src,amount);
    }

    private static boolean sameLiquid(InventoryMetaItem a,InventoryMetaItem b) {
        return a.getType()==b.getType() && a.getBaseName().equalsIgnoreCase(b.getBaseName()) &&
                a.getMaterialId()==b.getMaterialId() && a.getRarity()==b.getRarity() && a.getAuxData()==b.getAuxData();
    }
    private static int received(CookTargets t,long dest,InventoryMetaItem liquid) {
        int weight=0;
        for (InventoryMetaItem row:t.inventory(dest)) if (sameLiquid(row,liquid)) weight+=grams(row);
        return weight;
    }
    private static String roomProblem(CookTargets t,long dest,InventoryMetaItem liquid,int amount) {
        CookTargets.Node node=t.nodes.get(dest);
        if (capacity(node)==0 || CookScan.unloaded(t,dest)) return "Choose a reachable container";
        if (free(t,dest)<amount || t.inventory(dest).size()>=100 && received(t,dest,liquid)==0)
            return "Not enough space";
        boolean cooking=capacity(node)!=MAX && COOKING.contains(CookRules.vesselName(node.icon,node.base).toLowerCase(Locale.ROOT));
        for (InventoryMetaItem row:t.inventory(dest)) {
            if (sameLiquid(row,liquid)) continue;
            if (!cooking || row.getBaseName().equalsIgnoreCase(liquid.getBaseName())) return "Incompatible contents";
        }
        return "";
    }

    private static final Set<String> COOKING=new HashSet<>(Arrays.asList("cauldron","pottery bowl","sauce pan",
            "pie dish","cake tin","roasting dish","plate","baking stone","open helm","pottery jar"));
    private enum Phase { SET, FILL, POUR }
    final SimpleServerConnectionClass connection;
    final CookJug start;
    final long dest;
    final int total;
    private final InventoryMetaItem liquid;
    private final int initial;
    private final int[] steps;
    private int index,oldSetting;
    private long deadline,portion;
    private Phase phase;
    private boolean adjusted;
    int delivered;
    String result;

    CookExact(HeadsUpDisplay hud,CookTargets t,CookJug m,long dest,int amount) {
        connection=hud.getWorld().getServerConnection();
        start=m;
        this.dest=dest;
        total=amount;
        liquid=t.items.get(m.source);
        initial=received(t,dest,liquid);
        steps=plan(amount);
    }

    private int dose() { return GRAMS[steps[index]]; }
    void adjust(HeadsUpDisplay hud,CookJug m,long now) {
        phase=Phase.SET;
        oldSetting=m.setting;
        adjusted=false;
        deadline=now+TIMEOUT;
        setVolume(hud,start.jug,steps[index]);
    }
    // The WU client only initializes auxData when a row is created. For an
    // in-place adjustment the server's Event message is the acknowledgement.
    void event(String message) {
        if (phase!=Phase.SET || !message.startsWith("You carefully adjust the ")) return;
        String marker=" volume by utilising a small wheel on the bottom and set it to ";
        int pos=message.indexOf(marker);
        if (pos<0) return;
        String amount=message.substring(pos+marker.length()).replace(" ","");
        if (amount.equals(volume(steps[index]).replace(" ","")+".")) adjusted=true;
        else result="Inventory changed";
    }
    private void fill(CookTargets t,CookJug m,CookOutput.Transport move,long now) {
        phase=Phase.FILL;
        deadline=now+TIMEOUT;
        m.rememberFill(t,false);
        t.liquidSources.put(m.sourceKey,m.sourceOwner);
        move.move(start.jug,start.source);
    }
    private int sourceLeft(CookTargets t) {
        if (!Objects.equals(t.parents.get(start.source),start.sourceOwner)) return 0;
        InventoryMetaItem src=t.items.get(start.source);
        return src!=null && sameLiquid(src,liquid)?grams(src):-1;
    }
    void advance(HeadsUpDisplay hud,CookTargets t,CookJug m,CookOutput.Transport move,long now) {
        if (result!=null) return;
        if (now>=deadline) { result="No server confirmation";return; }
        CookTargets.Node owner=t.nodes.get(start.sourceOwner);
        if (m==null || m.jug!=start.jug || m.dest!=start.dest || m.ingredient!=start.ingredient ||
                owner==null || owner.closed || !t.inside(start.jug,t.main.id) || capacity(t.nodes.get(dest))==0) {
            result="Inventory changed";return;
        }
        int before=start.inSource-delivered,after=before-dose();
        int left=sourceLeft(t),gain=received(t,dest,liquid)-initial-delivered;
        InventoryMetaItem content=t.items.get(m.contents);
        boolean filled=m.inJug==dose() && content!=null && sameLiquid(liquid,content) &&
                Objects.equals(t.parents.get(m.contents),m.jug);
        if (phase==Phase.POUR) {
            // The debit and credit can arrive in either order, also for the
            // last drop when the server moves the original stack unchanged.
            if (left!=after || !m.empty && (!filled || m.contents!=portion) || gain!=0 && gain!=dose()) {
                result="Inventory changed";return;
            }
            if (!m.empty || gain==0) return;
            delivered+=gain;
            if (++index==steps.length) { result="Transferred";return; }
            if (m.source!=start.source) { result="Inventory changed";return; }
            String problem=problem(t,m,dest,total-delivered);
            if (!problem.isEmpty()) { result=problem;return; }
            if (steps[index]==steps[index-1]) fill(t,m,move,now);
            else adjust(hud,m,now);
            return;
        }
        if (gain!=0 || left!=before && left!=after) { result="Inventory changed";return; }
        String problem=roomProblem(t,dest,liquid,total-delivered);
        if (!problem.isEmpty()) { result=problem;return; }
        if (phase==Phase.SET) {
            if (left!=before || m.source!=start.source || !m.empty) { result="Inventory changed";return; }
            if (adjusted || oldSetting!=m.setting && m.setting==steps[index]) fill(t,m,move,now);
            return;
        }
        if (!m.empty && !filled) { result="Unexpected jug contents";return; }
        if (left!=after || !filled) return;
        phase=Phase.POUR;
        portion=m.contents;
        deadline=now+TIMEOUT;
        move.move(dest,portion);
    }
}
