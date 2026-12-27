package com.wurmonline.client.renderer.gui;

import com.wurmonline.client.resources.textures.Texture;
import org.wurmhighres.client.NativeItemIcons;
import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.*;
import java.util.*;

/** Exercise the real painter through its final draw calls, without a GPU. */
public final class CookIconProbe extends CookHighResPaint {
    private static final String ROOT="/org/wurmhighres/client/cookbook/";
    private static final boolean hasSheets=CookIconProbe.class.getResource(ROOT+"recipes.tsv")!=null;
    private Texture texture;
    private String art;
    private int atlas=-1;

    private CookIconProbe() {super(null,null);}
    @Override void drawIcon(Texture t,int x,int y,int side) {texture=t;}
    @Override void art(String key,int x,int y,int w,int h,float u,float v,float du,float dv) {art=key;}
    @Override void icon(short id,int x,int y,int side) {atlas=id;}
    private void reset() {texture=null;art=null;atlas=-1;}
    private static void check(boolean ok,String message) {if(!ok)throw new AssertionError(message);}

    static void checkPreview(CookFeatureProbe.Trace ui) {
        if(!hasSheets)return;
        WurmCookWindow body=ui.body;
        for(short id:new short[]{-578,-691,-1263}) {
            Recipe r=body.panel.recipes.lookup(id);
            body.nameSearch.setText(r.getName());
            body.panel.searchName(r.getName());
            ui.draw();
            ui.clickHit("recipe"+id);
            CookSnapshotPaint snapshot=new CookSnapshotPaint(body);
            String out=System.getProperty("cook.preview.dir");
            if(out==null)body.drawPanel(snapshot);
            else snapshot.save(out+"/cook-runtime-icons"+id+".png");
            for(int side:new int[]{22,40}) {
                Texture expected=NativeItemIcons.overrideCookbook((short)-id,r.getIcon(),r.getName(),null,side);
                check(expected!=null && snapshot.recipeIcons.get(side)==expected,r.getName()+" at "+side);
            }
            if(id==-691) {
                checkItem(snapshot,538,"Breadcrumbs");
                checkItem(snapshot,0,"Any Spice");
                // The two salt methods can push the final optional row below the fold.
                body.panel.move(body.x+body.width*2/3,body.y+body.height/2);
                for(int i=0;i<12;i++)body.panel.wheel(1);
                body.drawPanel(snapshot);
                checkItem(snapshot,561,"Any Cheese");
            } else if(id==-1263) {
                checkItem(snapshot,561,"Cow Cheese");
                checkItem(snapshot,561,"Feta Cheese");
                checkItem(snapshot,561,"Buffalo Cheese");
            } else checkItem(snapshot,541,"Cow Milk");
        }
        body.nameSearch.setText("Full House Pizza");
        body.panel.searchName("Full House Pizza");
        System.out.println("PASS: actual 22 px list, 40 px preview and 18 px ingredient draws.");
    }

    private static void checkItem(CookSnapshotPaint snapshot,int icon,String name) {
        Texture expected=NativeItemIcons.overrideByName((short)icon,name,null,18);
        check(expected!=null && snapshot.itemIcons.get(name)==expected,"Preview ingredient "+name);
    }

    private void fallbacks(CookRecipes book) throws Exception {
        CookPaint vanilla=new CookPaint(null) {
            @Override Texture artwork(String key) { art=key;return null; }
        };
        for (String liquid:new String[]{"stock","gravy","water"}) {
            reset();
            vanilla.dragIcon((short)("water".equals(liquid)?540:568),liquid);
            check(("inv-"+liquid).equals(art),"Dedicated cursor for "+liquid);
        }
        Texture milk=NativeItemIcons.overrideByName((short)541,"milk",null,16);
        check(milk!=null && dragIcon((short)541,"milk")==milk,"16 px Remastered milk cursor");
        System.out.println("PASS: named vanilla liquid cursors and native Remastered drag texture.");
        for (int side:new int[]{22,30,36,40}) {
            reset();
            recipeIcon(CookWater.SALT,0,0,side);
            check("inv-sea-salt".equals(art) && texture==null && atlas<0,"Dedicated salt bowl at "+side);
            for (short id:new short[]{-504,-575}) {
                reset();
                recipeIcon(book.lookup(id),0,0,side);
                check(!"inv-sea-salt".equals(art),"Separate flour and milled salt icons");
            }
        }
        reset();
        icon((short)721,"Unmapped test item",0,0,18);
        check(atlas==721 && texture==null && art==null,"Missing item must keep its atlas index");
        reset();
        icon((short)0,"Raw tuna fillet",0,0,18);
        check(texture!=null && texture==NativeItemIcons.overrideByName((short)524,"fish fillet",null,18),
                "Unmapped fish still uses the generic fillet");
        java.lang.reflect.Field enabled=CookRecipes.field(Class.forName("org.wurmhighres.client.WurmHighresSettings"),"replaceIcons");
        boolean previous=enabled.getBoolean(null);
        try {
            enabled.setBoolean(null,false);
            reset();
            recipeIcon(book.lookup((short)-578),0,0,40);
            check("inv-butter".equals(art) && texture==null && atlas<0,"Disabled recipe fallback");
            reset();
            icon((short)561,"Cheese",0,0,18);
            check("inv-cheese".equals(art) && texture==null && atlas<0,"Disabled ingredient fallback");
            reset();
            recipeIcon(CookBread.SLICE,0,0,22);
            check(atlas==505 && texture==null && art==null,"Disabled atlas fallback");
        } finally {enabled.setBoolean(null,previous);}
        System.out.println("PASS: unmapped, fish, disabled and stock icon fallbacks.");
    }

    private final Map<Short,Integer> recipes=new HashMap<>();
    private final Map<String,Integer> ingredients=new HashMap<>();
    private final List<Recipe> stock=new ArrayList<>();
    private void read(String table) throws IOException {
        try(BufferedReader in=new BufferedReader(new InputStreamReader(
                getClass().getResourceAsStream(ROOT+table+".tsv"),"UTF-8"))) {
            for(String line;(line=in.readLine())!=null;) {
                if(line.startsWith("#") || line.isEmpty())continue;
                String[] row=line.split("\t",-1);
                int cell=Integer.parseInt(row[0]);
                if(table.equals("ingredients"))ingredients.put(row[1]+":"+row[2],cell);
                else {
                    short id=Short.parseShort(row[1].substring(3));
                    if(row[1].startsWith("SK-"))id+=10000;
                    else stock.add(new Recipe(id,row[3],(byte)0,Short.parseShort(row[2]),false,false,"","",
                            new ArrayList<RecipeIngredient>(),new ArrayList<RecipeIngredient>()));
                    recipes.put(id,cell);
                }
            }
        }
    }

    private void verify(BufferedImage sheet,Integer cell,String label) {
        check(atlas<0 && (art!=null)!=(texture!=null),"Unexpected fallback for "+label+" (atlas "+atlas+")");
        if(cell==null)return;
        BufferedImage actual=CookSnapshotPaint.pixels(texture);
        int side=sheet.getWidth()/26;
        check(actual!=null && actual.getWidth()==side && actual.getHeight()==side &&
                Arrays.equals(actual.getRGB(0,0,side,side,null,0,side),
                        sheet.getRGB(cell%26*side,cell/26*side,side,side,null,0,side)),
                "Wrong texture for "+label+", expected cell "+cell+" at "+side+" px");
    }

    private void audit(CookRecipes book,int side,BufferedImage sheet) {
        int dishes=0,details=0,inputs=0,groups=0,chopped=0,local=0,localDetails=0;
        Set<Texture> soups=Collections.newSetFromMap(new IdentityHashMap<Texture,Boolean>());
        for(Recipe r:stock) {
            reset();
            recipeIcon(r,0,0,side);
            verify(sheet,recipes.get(r.getRecipeId()),"stock "+r.getName());
        }
        for(Recipe r:book.sorted) {
            reset();
            recipeIcon(r,0,0,side);
            Integer cell=r==CookBread.SLICE?ingredients.get("505:slice of bread"):recipes.get((short)-r.getRecipeId());
            verify(sheet,cell,r.getRecipeId()+" "+r.getName());
            if(cell!=null)dishes++;
            if(art!=null)local++;
            if("Soups & stews".equals(CookChapters.section(r)))soups.add(texture);
            for(CookRecipes.Line line:book.describe(r)) {
                reset();
                icon(line.icon,line.iconName(),0,0,side);
                String name=line.iconName().toLowerCase(Locale.ROOT);
                cell=ingredients.get(line.icon+":"+name);
                verify(sheet,cell,r.getName()+" / "+line.name);
                if(art!=null)localDetails++;
                details++;
                if(line.zone==CookRecipes.Zone.INGREDIENT)inputs++;
                if(name.contains("any ") && ("carrot".equals(CookArt.key(name)) ||
                        name.equals("any cheese") || name.equals("any raw cheese") || name.equals("any milk"))) {
                    check(cell!=null,"Missing group "+name);
                    groups++;
                }
                if(line.cut instanceof CookFish && line.cut.fillet && ((CookFish)line.cut).chopped) {
                    check(cell!=null,"Missing chopped fillet "+name);
                    chopped++;
                }
            }
        }
        System.out.printf("Icons %d px: stock=%d Danky=%d bound=%d local=%d rows=%d localRows=%d ingredients=%d groups=%d chopped=%d soups=%d%n",
                side,stock.size(),book.sorted.size(),dishes,local,details,localDetails,inputs,groups,chopped,soups.size());
        check(stock.size()>=541 && dishes>=656 && book.sorted.size()==698 && details==4913 && inputs==3285 &&
                groups==355 && chopped==32 && soups.size()==36,"Incomplete cookbook coverage");
    }

    public static void main(String[] args) throws Exception {
        CookRecipes book=new CookRecipes();
        book.catalog(true);
        CookIconProbe probe=new CookIconProbe();
        probe.fallbacks(book);
        if(!hasSheets) {
            System.out.println("Legacy Remastered without cookbook sheets.");
            return;
        }
        probe.read("recipes");
        probe.read("ingredients");
        for(int size:new int[]{16,32,64})try(InputStream in=CookIconProbe.class.getResourceAsStream(ROOT+"recipes-"+size+".png")) {
            BufferedImage sheet=ImageIO.read(in);
            for(int side:new int[]{16,18,22,26,30,36,40,64})
                if((side<=16?16:side<=32?32:64)==size)probe.audit(book,side,sheet);
        }
    }
}
