package com.wurmonline.client.renderer.gui;

import com.wurmonline.client.renderer.PickData;
import com.wurmonline.client.game.inventory.InventoryMetaItem;
import com.wurmonline.shared.constants.PlayerAction;
import java.util.*;
import static com.wurmonline.client.renderer.gui.CookPaint.*;

/** All bounds are in Wurm screen coordinates, shared by rendering, picking and dropping. */
final class CookPanel {
    private final RecipeListWindow book;
    private final HeadsUpDisplay hud;
    final CookRecipes recipes=new CookRecipes();
    final CookTargets targets=new CookTargets();
    final CookStation station=new CookStation(recipes,targets);
    private CookContents composition;
    private CookRecipes.Line vesselLine;
    private long contentsRevision;
    private boolean showOutput;
    private long draggedItem,draggedPot;
    private int sortColumn=-1;
    private boolean descending;
    final CookOutput output;
    CookOutput.Transport transfer;
    private static final int FILL=-1, POUR=-2, GROUND=-3, RETURN=-4;
    private static final int SOURCE_TO_POT=-5, POT_TO_SOURCE=-6, POT_TO_JUG=-7, JUG_TO_SOURCE=-8;
    private static final String SOURCE_ROW="source.inventory", JUG_ROW="jug.inventory", POT_ROW="pot.inventory";
    private int liquidIndex;
    private String measuring;
    private CookJug gesture;
    private String origin;
    private final List<Hit> hits=new ArrayList<>();
    private final Map<String,Integer> scroll=new HashMap<>();
    private final Set<String> collapsed=new HashSet<>();
    private final Set<String> openRequirements=new HashSet<>();
    private boolean chooser, dropdown, highRes, destinationChosen;
    private Short preview;
    private CookRecipes.Line supplyLine;
    private String supplySlot;
    private int sourceX,sourceY,sourceWidth;
    private final Set<Long> foldedSources=new HashSet<>();
    private int mouseX=-1,mouseY=-1,downX,downY;
    String pressed;
    private long nextRecipes, nextItems;
    private CookPaint p;
    private int row;
    private String locale="en";
    private final CookText strings=new CookText();

    CookPanel(RecipeListWindow book) {
        this.book=book;
        hud=book.getHud();
        transfer=(dest,id) -> hud.getWorld().getServerConnection().sendMoveSomeItems(dest,new long[]{id});
        output=new CookOutput(transfer);
    }

    private static final class Hit {
        final String key,tip;
        final int x,y,w,h;
        final Runnable click;
        String wheel;
        int max;
        Hit(String key,String tip,int x,int y,int w,int h,Runnable click) {
            this.key=key; this.tip=tip; this.x=x; this.y=y; this.w=w; this.h=h; this.click=click;
        }
        boolean contains(int px,int py) { return px>=x && px<x+w && py>=y && py<y+h; }
    }

    private Hit at(int x,int y) {
        for (int i=hits.size()-1;i>=0;i--) {
            Hit hit=hits.get(i);
            if (hit.contains(x,y) && hit.wheel==null) return hit;
        }
        return null;
    }
    void move(int x,int y) { mouseX=x; mouseY=y; }
    void down(int x,int y) {
        move(x,y);
        downX=x; downY=y;
        Hit hit=at(x,y);
        pressed=hit==null ? null : hit.key;
        origin=pressed;
        gesture=measurement();
        draggedPot=station.vessel();
        CookChoices.Option item=station.item(station.ingredient);
        draggedItem=item==null?0:item.id;
    }
    void drag(int x,int y) {
        move(x,y);
        if (Math.abs(downX-x)+Math.abs(downY-y)>6) pressed=null;
    }
    void up(int x,int y) {
        move(x,y);
        Hit hit=at(x,y);
        boolean fire=hit!=null && hit.key.equals(pressed);
        pressed=null;
        CookJug drag=gesture;
        gesture=null;
        if (drag!=null && hit!=null && !fire && !chooser && !dropdown && supplyLine==null) {
            int operation=liquidDrop(drag,origin,potArea(hit.key)?POT_ROW:hit.key);
            if (operation!=0) { jugAction(drag,operation); hits.clear(); return; }
        }
        if (!fire && hit!=null && !chooser && !dropdown && supplyLine==null) {
            if (("select."+station.ingredient).equals(origin) && station.ingredient>=0 &&
                    (potArea(hit.key) || hit.key.equals("select."+station.potIndex))) {
                if (station.vessel()==draggedPot) addItem(station.key(station.ingredient),draggedItem,station.receiving());
                hits.clear(); return;
            }
            if (station.potIndex>=0 && ("select."+station.potIndex).equals(origin) &&
                    (hit.key.equals("heater.inventory") || hit.key.equals("select."+station.heaterIndex))) {
                heat(draggedPot,station.heater(),false); hits.clear(); return;
            }
        }
        if (fire && hit.click!=null) {
            hit.click.run();
            hits.clear();
        }
    }
    void pick(PickData data,int x,int y) {
        Hit h=at(x,y);
        if (h!=null && h.tip!=null && !h.tip.isEmpty()) data.addText(h.tip);
    }
    void wheel(int x,int y,int delta) {
        for (int i=hits.size()-1;i>=0;i--) {
            Hit hit=hits.get(i);
            if (hit.wheel!=null && hit.contains(x,y)) {
                int n=scroll.getOrDefault(hit.wheel,0)-Integer.signum(delta)*(hit.max>15?3:1);
                scroll.put(hit.wheel,Math.max(0,Math.min(hit.max,n)));
                pressed=null;
                return;
            }
        }
    }
    private static boolean potArea(String key) {
        return POT_ROW.equals(key) || key.startsWith("pot.row.") || key.startsWith("remove.");
    }
    void drop(int x,int y,DraggableComponent item) {
        Hit h=at(x,y);
        if (h==null || chooser || dropdown || supplyLine!=null) return;
        long id=CookTargets.dragged(item);
        if (id>0 && station.potIndex>=0 && h.key.equals("select."+station.potIndex)) {
            targets.refresh(hud,highRes);
            station.equip(CookRecipes.Zone.CONTAINER,id);
            return;
        }
        if (id>0 && h.key.equals("heater.inventory") && id==station.vessel()) {
            heat(id,station.heater(),false);
            return;
        }
        if (potArea(h.key) && id>0 && station.ingredient>=0) {
            addItem(station.key(station.ingredient),id,station.receiving());
            return;
        }
        if (JUG_ROW.equals(h.key) || SOURCE_ROW.equals(h.key) || potArea(h.key)) {
            CookJug m=measurement();
            if (m!=null && id>0) {
                String from=id==m.source?SOURCE_ROW:id==m.contents?JUG_ROW:id==m.potLiquid?POT_ROW:null;
                int operation=liquidDrop(m,from,potArea(h.key)?POT_ROW:h.key);
                if (operation!=0) jugAction(m,operation);
            }
            return;
        }
        if (!"slot".equals(h.key) && !"result".equals(h.key)) return;
        targets.refresh(hud,highRes);
        if ("slot".equals(h.key)) {
            CookTargets.Node node=targets.nodes.get(id);
            if (node!=null) chooseDestination(node);
            else output.status="Choose a reachable container";
        } else {
            output.arm(false,targets);
            output.route(targets,id,now());
        }
        hud.resetDrag();
        pressed=null;
    }

    private void chooseDestination(CookTargets.Node node) {
        destinationChosen=true;
        output.select(node);
        output.arm(recipes.goal()!=null,targets);
    }

    static long now() { return System.nanoTime()/1000000; }
    void poll(boolean visible) {
        long time=now();
        if (visible && time>=nextRecipes) {
            recipes.refresh(book);
            if (recipes.goal()==null && output.armed) output.arm(false,targets);
            nextRecipes=time+750;
        }
        if (time>=nextItems && (visible || output.busy())) {
            targets.refresh(hud,highRes);
            output.check(targets.parents,time);
            if (visible) output.observe(targets,recipes,time);
            nextItems=time+(output.busy()||output.armed||station.pending() ? 250 : dropdown?450:950);
        }
    }

    private String tr(String key) { return strings.get(key,locale); }
    private boolean hit(String key,String tip,int x,int y,int w,int h,Runnable run) {
        Hit r=new Hit(key,tip,x,y,w,h,run);
        hits.add(r);
        return r.contains(mouseX,mouseY);
    }
    private void label(String text,int x,int y,int w,int h,int color,boolean bold) {
        p.label(text,x,y,w,h,color,bold,false,false);
    }
    private void title(String text,int x,int y,int w,int h) {
        p.label(text,x,y,w,h,GOLD,true,true,true);
    }
    private void button(String key,String text,String tip,int x,int y,int w,int h,Runnable run) {
        boolean hot=hit(key,tip,x,y,w,h,run);
        boolean down=hot && key.equals(pressed);
        p.action(key,x,y,w,h,hot,down);
        p.label(text,x+5,y+(down?1:0),w-10,h,hot?HOVER:CREAM,hot,true,true);
    }

    /** Visible rows are the only ones with hit rectangles. Track clicks jump to a position. */
    private int start(String key,int size,int x,int y,int w,int h,int stride) {
        int count=h/stride, max=Math.max(0,size-count);
        int start=Math.min(scroll.getOrDefault(key,0),max);
        if (max>0 && count>0) {
            Hit view=new Hit(key,"",x,y,w,h,null);
            view.wheel=key;
            view.max=max;
            hits.add(view);
            int track=count*stride, thumb=Math.max(10,track*count/size);
            p.fill(x+w-9,y,8,track,0x15120f);
            boolean hot=hit("bar"+key,"",x+w-11,y,12,track,()->scroll.put(key,
                    Math.min(max,Math.max(0,(mouseY-y-thumb/2)*max/Math.max(1,track-thumb)))));
            p.fill(x+w-8,y+(track-thumb)*start/max,6,thumb,hot?HOVER:0xb38a51);
        }
        return start;
    }

    void draw(CookPaint paint,boolean remastered,int x,int y,int w,int h) {
        p=paint;
        highRes=remastered;
        row=Math.max(24,p.size()+9);
        locale=p.language();
        hits.clear();
        if (w<340 || h<270) {
            p.panel(x,y,w,h,false);
            title(tr("Enlarge window"),x,y,w,h);
            return;
        }
        poll(true);
        station.sync();
        if (measurement()==null) measuring=null;
        if (station.potIndex<0) composition=null;
        else if (composition==null || contentsRevision!=targets.revision ||
                station.line(station.potIndex)!=vesselLine || composition.vessel!=station.vessel()) {
            composition=new CookContents(recipes,targets,station.vessel());
            vesselLine=station.line(station.potIndex);
            contentsRevision=targets.revision;
        }
        int side=Math.max(225,Math.min(422,Math.round(w*(composition==null?.275f:.313f))));
        int left=x+Math.max(7,(int)(w*.145f)-side/2);
        int bottom=y+h-12;
        int outH=Math.min(164,h*2/5);
        int outTop=bottom-outH;
        int bookY=y+(composition==null?Math.max(50,Math.round(h*.176f)):76);
        int bookH=Math.min(outTop-bookY-10,Math.round(h*.48f));
        if (chooser) {
            catalog(x,y,w,h);
            return;
        }
        recipeCard(left,y,side,bookY-y);
        boolean compactOutput=composition!=null && !showOutput;
        if (compactOutput) bookH=bottom-bookY-42;
        if (recipes.goal()!=null) {
            page("book",recipes.current(),recipes.currentLines,left,bookY,side,bookH,true);
            if (w-side>280) steps(left+side+18,y+12,x+w-left-side-32,h-24);
        }
        if (compactOutput) {
            button("output.open",tr("Output")+" · "+tr(output.destinationName),tr("Output"),
                    left,bottom-34,side,32,()->showOutput=true);
        } else {
            output(left,outTop,side,outH);
            if (composition!=null) button("output.fold","−",tr("Close"),left+side-35,outTop+4,28,24,()->showOutput=false);
        }
        if (supplyLine!=null) ingredients(x,y,w,h);
        if (dropdown) destinations(x,y,w,h,left,outTop,side);
    }

    private void recipeCard(int x,int y,int w,int h) {
        Runnable open=()->{
            preview=recipes.goal()==null ? null : recipes.goal().getRecipeId();
            chooser=true;
            scroll.remove("details");
            nextRecipes=0;
        };
        String title=tr("Choose recipe");
        Recipe goal=recipes.goal();
        if (goal!=null) title=goal.getName();
        String detail=goal==null?tr("Known recipes"):CookRecipes.skill(goal);
        if (h<62 || w<250) {
            button("choose",title,detail,x+14,y+(h-32)/2,w-28,32,open);
            return;
        }
        int top=y+(h-54)/2;
        boolean hover=hit("choose",detail,x,top,w,54,open);
        p.panel(x,top,w,54,true);
        int left=x+8;
        if (goal!=null && w>=300) {
            p.icon(goal.getIcon(),left,top+9,36);
            left+=42;
        }
        int end=x+w-126;
        label(title,left,top+3,end-left-5,24,hover?HOVER:CREAM,true);
        label(detail,left,top+26,x+w-left-8,24,CREAM,false);
        button("choose.button",tr("Press to select"),detail,end,top+3,120,24,open);
    }

    private void catalog(int x,int y,int w,int h) {
        int width=Math.min(920,w-24),height=Math.min(540,h-24);
        int left=x+(w-width)/2, top=y+(h-height)/2;
        p.panel(left,top,width,height,true);
        title(tr("Known recipes"),left+14,top+9,width-152,30);
        button("cancel",tr("Close"),"",left+width-128,top+9,116,28,()->chooser=false);
        int listW=(width-32)*51/100, listX=left+11, listY=top+44, listH=height-56;
        p.panel(listX,listY,listW,listH,false);
        List<Object> rows=new ArrayList<>();
        String last=null;
        for (Recipe r: recipes.sorted) {
            String skill=CookRecipes.skill(r);
            if (!skill.equalsIgnoreCase(last)) { last=skill; rows.add(skill); }
            if (!collapsed.contains(skill)) rows.add(r);
        }
        int stride=Math.max(33,row+5);
        int first=start("catalog",rows.size(),listX+6,listY+6,listW-12,listH-12,stride);
        if (rows.isEmpty()) title(tr("No known recipes"),listX,listY+8,listW,32);
        for (int i=first;i<Math.min(rows.size(),first+(listH-12)/stride);i++) {
            int rx=listX+6,ry=listY+6+(i-first)*stride,rw=listW-24;
            Object entry=rows.get(i);
            if (entry instanceof String) {
                String skill=(String)entry;
                boolean hot=hit("group"+skill,skill,rx,ry,rw,stride,()->{
                    if (!collapsed.remove(skill)) collapsed.add(skill);
                });
                p.fill(rx,ry,rw,stride-1,hot?0x57442a:0x413222);
                p.arrow(rx+8,ry+(stride-10)/2,!collapsed.contains(skill),GOLD);
                label(skill,rx+28,ry,rw-32,stride,hot?HOVER:GOLD,true);
            } else {
                Recipe r=(Recipe)entry;
                short id=r.getRecipeId();
                boolean chosen=preview!=null && preview==id;
                int bw=chosen ? Math.min(154,rw/2) : 0;
                boolean hot=hit("recipe"+id,r.getName(),rx,ry,rw-bw,stride,()->{
                    preview=id;
                    scroll.remove("details");
                });
                p.fill(rx,ry,rw,stride-1,chosen?0x285c35:hot?0x4c3a21:i%2==0?0x29231b:0x211c17);
                p.icon(r.getIcon(),rx+7,ry+(stride-22)/2,22);
                label(r.getName(),rx+36,ry,rw-40-bw,stride,hot?HOVER:CREAM,chosen);
                if (chosen) button("pin",tr("Select recipe"),r.getName(),rx+rw-bw-2,ry+(stride-26)/2,bw,26,()->{
                    recipes.pin(r);
                    resetSteps();
                    targets.refresh(hud,highRes);
                    output.arm(destinationChosen,targets);
                    scroll.keySet().removeIf(k->!k.equals("catalog"));
                    chooser=false;
                });
            }
        }
        int dx=listX+listW+9,dw=left+width-11-dx;
        Recipe recipe=recipes.known.get(preview);
        if (recipe!=null) page("details",recipe,recipes.describe(recipe),dx,listY,dw,listH,false);
        else {
            p.panel(dx,listY,dw,listH,false);
            title(tr("Choose recipe"),dx,listY+listH/2-16,dw,32);
        }
    }

    // Keep visual row positions independent of the recipe indices used by nested steps.
    private static final class BookRow {
        final int index;
        final String toggle, text, summary;
        BookRow(int index,String toggle,String text,String summary) {
            this.index=index; this.toggle=toggle; this.text=text; this.summary=summary;
        }
    }

    private void requirement(List<BookRow> rows,String key,List<CookRecipes.Line> lines,CookRecipes.Zone zone,int width) {
        List<String> types=CookRecipes.requirementTypes(lines,zone);
        if (types.isEmpty()) return;
        String toggle=key+"/"+zone;
        rows.add(new BookRow(-1,toggle,tr(zone==CookRecipes.Zone.COOKER?"Heater":"Container"),String.join(", ",types)));
        if (!openRequirements.contains(toggle)) return;
        String last=types.remove(types.size()-1);
        String value=tr("Any")+" "+(types.isEmpty()?"":String.join(", ",types)+" "+tr("or")+" ")+last;
        String part="";
        for (String word:value.split(" ")) {
            String next=part.isEmpty()?word:part+" "+word;
            if (!part.isEmpty() && p.dataWidth(next,false)>width) {
                rows.add(new BookRow(-1,null,part,value));
                part=word;
            } else part=next;
        }
        rows.add(new BookRow(-1,null,part,value));
    }

    private void page(String key,Recipe recipe,List<CookRecipes.Line> lines,int x,int y,int w,int h,boolean main) {
        p.panel(x,y,w,h,false);
        title(recipe.getName(),x+6,y+5,w-12,27);
        boolean endMeasure=main && recipe==recipes.current() && (measuring!=null || station.ingredient>=0);
        hit("name"+key,endMeasure?tr("Back"):recipe.getName()+" · "+CookRecipes.skill(recipe),
                x+6,y+5,w-12,27,endMeasure?this::leaveAdd:null);
        int top=y+34;
        if (h>168) {
            p.label(CookRecipes.skill(recipe),x+6,top-3,w-12,row,CREAM,false,true,false);
            top+=row;
        }
        int inner=y+h-7-top;
        List<BookRow> rows=new ArrayList<>();
        String section=key+"/"+recipe.getRecipeId();
        requirement(rows,section,lines,CookRecipes.Zone.COOKER,w-54);
        requirement(rows,section,lines,CookRecipes.Zone.CONTAINER,w-54);
        List<BookRow> required=new ArrayList<>(),optional=new ArrayList<>();
        Set<Integer> groups=new HashSet<>();
        int requiredCount=0;
        for (int i=0;i<lines.size();i++) {
            CookRecipes.Line line=lines.get(i);
            BookRow entry=new BookRow(i,null,null,null);
            if (line.zone==CookRecipes.Zone.TOOL) rows.add(entry);
            if (line.zone!=CookRecipes.Zone.INGREDIENT) continue;
            List<BookRow> sectionRows=line.optional()?optional:required;
            if (line.alternatives()) {
                if (groups.add(line.group)) {
                    String heading=line.repeatable()?"One or more items of any type from below":line.role;
                    sectionRows.add(new BookRow(-2-line.group,null,tr(heading),line.role));
                    if (!line.optional()) requiredCount++;
                }
            } else if (!line.optional()) requiredCount++;
            sectionRows.add(entry);
        }
        if (!required.isEmpty()) {
            String toggle=section+"/Ingredients";
            rows.add(new BookRow(-1,toggle,tr("Ingredients"),Integer.toString(requiredCount)));
            if (!collapsed.contains(toggle)) rows.addAll(required);
        }
        if (!optional.isEmpty()) rows.add(new BookRow(-1,null,tr("Optional"),tr("Optional")));
        rows.addAll(optional);
        int n=rows.size();
        String notes=recipe.getNotes();
        boolean showNote=!CookTargets.blank(notes);
        int first=start(key,n+(showNote?1:0),x+6,top,w-12,inner,row);
        for (int i=first;i<Math.min(n+(showNote?1:0),first+inner/row);i++) {
            int ix=x+6,iy=top+(i-first)*row,iw=w-24;
            if (i==n) {
                hit("notes"+key,notes,ix,iy,iw,row,null);
                label(notes,ix+5,iy,iw-10,row,GOLD,false);
                continue;
            }
            BookRow entry=rows.get(i);
            if (entry.index<0) {
                if (entry.index<=-2) {
                    boolean met=main && composition!=null && composition.groupMet.contains(-2-entry.index);
                    p.fill(ix,iy,iw,row-1,met?0x2a4926:0x362814);
                    hit(key+".group"+i,entry.text,ix,iy,iw,row,null);
                    label(entry.text,ix+5,iy,iw-10,row,met?GREEN:GOLD,true);
                } else if (entry.toggle==null) {
                    hit(key+".text"+i,entry.summary,ix,iy,iw,row,null);
                    label(entry.text,ix+25,iy,iw-30,row,GOLD,false);
                } else {
                    boolean ingredients=entry.toggle.endsWith("/Ingredients");
                    Set<String> state=ingredients?collapsed:openRequirements;
                    boolean open=ingredients!=state.contains(entry.toggle);
                    boolean hover=hit(entry.toggle,entry.summary,ix,iy,iw,row,()->{
                        if (!state.add(entry.toggle)) state.remove(entry.toggle);
                    });
                    p.fill(ix,iy,iw,row-1,hover?0x53432a:0x29231b);
                    p.arrow(ix+6,iy+(row-10)/2,open,hover?HOVER:CREAM);
                    int titleW=Math.min(p.dataWidth(entry.text,true)+6,iw-23);
                    label(entry.text,ix+20,iy,titleW,row,hover?HOVER:CREAM,true);
                    if ((!open || ingredients) && iw-30-titleW>25)
                        label(entry.summary,ix+25+titleW,iy,iw-30-titleW,row,GOLD,false);
                }
                continue;
            }
            final int idx=entry.index;
            CookRecipes.Line line=lines.get(idx);
            CookContents.Portion part=main && composition!=null?composition.portions.get(line):null;
            String role=part==null || line.role.equals("Target") || line.role.equals("Active")?tr(line.role):"";
            String bookName=line.name;
            if (part!=null && !part.range().isEmpty()) { bookName+=" · "+part.range(); role=""; }
            boolean picked=main && (station.ingredient==idx || measuring!=null && liquidIndex==idx ||
                    composition==null && recipes.selected==idx);
            String quantity=part!=null && part.count>0?part.amount():"";
            String hint=line.tip(bookName+(line.link==null?"":" → "+line.link.getName())+
                    (quantity.isEmpty()?"":" · "+quantity));
            boolean hot=hit(key+i,hint,ix,iy,iw,row,main?()->{
                if (line.link!=null) { recipes.chooseStep(idx);resetSteps(); }
                else if (part!=null) openIngredient(idx);
                else recipes.chooseStep(idx);
            }:null);
            boolean valid=part!=null && part.count>0 && !part.invalid;
            boolean wrong=part!=null && part.invalid;
            p.fill(ix,iy,iw,row-1,wrong?0x632820:valid?0x304624:hot?0x53432a:i%2==0?0x29231b:0x211c17);
            if (picked) p.fill(ix,iy,3,row-1,GOLD);
            int right=ix+iw-2;
            if (part!=null) {
                right-=48;
                button(key+".add"+idx,tr("Add"),hint,right,iy,48,row-1,()->openIngredient(idx));
                if (!quantity.isEmpty() && !part.liquid && role.isEmpty()) {
                    int qw=Math.min(line.link==null?iw/3:iw/4,p.dataWidth(quantity,false)+6);
                    right-=qw;
                    label(quantity,right,iy,qw,row,wrong?CREAM:GREEN,false);
                }
            }
            if (line.link!=null && part!=null && iw>268 && role.isEmpty()) {
                right-=56;
                button(key+".cook"+idx,tr("Cook"),hint,right,iy,54,row-1,()->{recipes.chooseStep(idx);resetSteps();});
            } else if (line.link!=null) { right-=16; p.arrow(right+2,iy+(row-10)/2,false,GOLD); }
            int roleW=role.isEmpty()?3:Math.min(116,iw*34/100);
            if (!role.isEmpty()) label(role,ix+5,iy,roleW-6,row,GOLD,false);
            p.icon(line.icon,ix+roleW+2,iy+(row-18)/2,18);
            label(bookName,ix+roleW+25,iy,Math.max(1,right-ix-roleW-26),row,
                    hot?HOVER:valid?GREEN:CREAM,picked);
        }
    }

    private void leaveAdd() {
        measuring=null;
        station.clearIngredient();
    }
    private void openIngredient(int index) {
        if (station.potIndex<0) return;
        if (CookJug.liquid(recipes.current(),station.line(index))) measure(index);
        else { measuring=null;station.focus(index); }
    }

    private void resetSteps() {
        scroll.keySet().removeIf(k->k.startsWith("zone") || k.startsWith("book") || k.startsWith("contents"));
        supplyLine=null;
        measuring=null; station.reset(); showOutput=false;
        targets.choices.leaveStep();
    }

    private void repairButton(String key,CookChoices.Option item,int x,int y,Runnable repair) {
        String id="repair."+key+"."+item.id;
        boolean hover=hit(id,tr("Repair")+" "+item.name,x,y,24,24,repair);
        boolean down=hover && id.equals(pressed);
        p.action("repair."+key,x,y,24,24,hover,down);
        p.hammer(x+4+(down?1:0),y+4+(down?1:0));
    }

    private void repair(long id) {
        com.wurmonline.client.game.inventory.InventoryMetaItem item=targets.items.get(id);
        CookTargets.Node world=targets.nodes.get(id);
        if (item!=null?item.getDamage()>0:world!=null && world.damage>0) {
            hud.sendAction(com.wurmonline.shared.constants.PlayerAction.REPAIR,id);
            nextItems=0;
        }
    }

    private void measure(int index) {
        Recipe r=recipes.current();
        if (r==null || index<0 || index>=recipes.currentLines.size()) return;
        CookRecipes.Line line=recipes.currentLines.get(index);
        if (!CookJug.liquid(r,line) || recipes.currentLines.stream().noneMatch(l->l.zone==CookRecipes.Zone.CONTAINER)) return;
        measuring=CookJug.slot(r,index,line);
        station.clearIngredient();
        liquidIndex=index;
    }

    private CookJug measurement() {
        if (measuring==null || recipes.current()==null || liquidIndex>=recipes.currentLines.size()) return null;
        CookRecipes.Line line=recipes.currentLines.get(liquidIndex);
        if (!measuring.equals(CookJug.slot(recipes.current(),liquidIndex,line))) return null;
        return new CookJug(recipes,targets,liquidIndex,station.potIndex);
    }

    private List<CookChoices.Option> options(CookRecipes.Line line) {
        if (line.zone==CookRecipes.Zone.INGREDIENT && CookJug.liquid(recipes.current(),line)) {
            int v=CookJug.vessel(recipes,targets,station.potIndex);
            long dest=v<0?0:CookJug.selected(recipes.current(),v,recipes.currentLines.get(v),targets);
            return CookJug.sources(targets,line,dest);
        }
        if (station.potIndex>=0 && line.zone==CookRecipes.Zone.INGREDIENT) return station.sources(line);
        return targets.choices.list(targets,line);
    }

    private static int liquidDrop(CookJug m,String from,String to) {
        if (m==null || from==null) return 0;
        boolean toJug=JUG_ROW.equals(to) || ("select."+CookJug.JUG).equals(to);
        boolean toPot=POT_ROW.equals(to) || ("select."+m.container).equals(to);
        if (SOURCE_ROW.equals(from) || ("select."+m.ingredient).equals(from)) {
            if (toJug && m.canFill) return FILL;
            if (toPot && m.canPourDirect) return SOURCE_TO_POT;
        } else if (JUG_ROW.equals(from) || ("select."+CookJug.JUG).equals(from)) {
            if (toPot && m.canPour) return POUR;
            if (SOURCE_ROW.equals(to) && m.jugToSource>0) return JUG_TO_SOURCE;
        } else if (POT_ROW.equals(from) && m.potLiquid>0) {
            if (toJug && m.canFillFromPot) return POT_TO_JUG;
            if (SOURCE_ROW.equals(to) && m.sourceTarget>0) return POT_TO_SOURCE;
        }
        return 0;
    }

    private String liquidPreview(CookJug m,String target) {
        int op=liquidDrop(gesture,origin,target);
        if (op==0 || !gesture.same(m)) return "";
        int amount=op==FILL || op==SOURCE_TO_POT?m.inSource:
                op==POT_TO_JUG || op==POT_TO_SOURCE?m.potRowGrams:m.inJug;
        String name;
        if (op==FILL || op==POT_TO_JUG) {
            amount=Math.min(amount,CookJug.GRAMS[m.setting]-m.inJug);
            name=CookJug.TOOL.name;
        } else if (op==POT_TO_SOURCE || op==JUG_TO_SOURCE) {
            CookTargets.Node node=targets.nodes.get(op==POT_TO_SOURCE?m.sourceTarget:m.jugToSource);
            if (node==null) return "";
            name=node.name;
        } else name=m.destName;
        return amount+" g → "+name;
    }

    private void jugAction(CookJug shown,int operation) {
        if (shown==null || chooser || dropdown || supplyLine!=null) return;
        targets.refresh(hud,highRes);
        CookJug live=measurement();
        if (!shown.same(live)) return;
        if (operation==SOURCE_TO_POT && live.canPourDirect) {
            transfer.move(live.dest,live.source);
            targets.liquidSources.put(live.sourceKey,live.sourceOwner);
        } else if (operation==POT_TO_SOURCE && live.sourceTarget>0 && live.potLiquid>0) {
            transfer.move(live.sourceTarget,live.potLiquid);
        } else if (live.jug<=0) return;
        else if ((operation==FILL && live.canFill) || (operation==POT_TO_JUG && live.canFillFromPot)) {
            transfer.move(live.jug,operation==FILL?live.source:live.potLiquid);
            live.rememberFill(targets,operation==POT_TO_JUG);
            if (operation==FILL) targets.liquidSources.put(live.sourceKey,live.sourceOwner);
        } else if (operation==POUR && live.canPour) transfer.move(live.dest,live.contents);
        else if (operation==JUG_TO_SOURCE && live.jugToSource>0) transfer.move(live.jugToSource,live.contents);
        else if (operation==RETURN && live.returnTo>0) transfer.move(live.returnTo,live.contents);
        else if (operation==GROUND && live.canDiscard) {
            // WU's "Pour / On ground" targets only the contained liquid, never the jug.
            hud.sendAction(com.wurmonline.shared.constants.PlayerAction.DROP,live.contents);
        } else if (operation>=0 && operation<CookJug.GRAMS.length && live.empty) {
            com.wurmonline.shared.constants.PlayerAction action=new com.wurmonline.shared.constants.PlayerAction(
                    (short)(725+operation),com.wurmonline.shared.constants.PlayerAction.INVENTORY_ITEM,
                    CookJug.volume(operation),false);
            hud.sendAction(action,live.jug);
        } else return;
        nextItems=0;
    }

    private void liquidInventory(CookJug m,boolean tools,int x,int y,int w,int h) {
        p.panel(x,y,w,h,false);
        int middle=y+h/2;
        com.wurmonline.client.game.inventory.InventoryMetaItem liquid=targets.items.get(tools?m.contents:m.source);
        String blank=tr(tools && m.empty?"Drop liquid here":"Unavailable");
        int grams=liquid==null?0:CookJug.grams(liquid);
        String tip=liquid==null?blank:liquid.getBaseName()+" · "+grams+" g";
        String key=tools?JUG_ROW:SOURCE_ROW;
        boolean hover=hit(key,tip,x,y,w,h,null);
        int left=x+6,side=Math.min(62,w/6),weightW=Math.min(76,w/5),weightX=x+w-5-weightW;
        int damageX=weightX-side,qlX=damageX-side;
        p.fill(x+3,y+3,w-6,middle-y-3,0x211810);
        int lineH=h-h/2-3;
        String preview=hover?liquidPreview(m,key):"";
        if (!preview.isEmpty()) {
            p.label(preview,left,y+3,w-12,middle-y-3,GOLD,true,true,false);
            p.fill(x+3,middle,w-6,lineH,0x53432a);
        } else {
            label(tr("Name"),left,y+3,qlX-left,middle-y-3,GOLD,true);
            p.label("QL",qlX,y+3,side,middle-y-3,GOLD,true,true,true);
            p.label("DMG",damageX,y+3,side,middle-y-3,GOLD,true,true,true);
            p.label(tr("Weight"),weightX,y+3,weightW,middle-y-3,GOLD,true,true,true);
        }
        if (liquid==null) {
            label(blank,left,middle,w-12,lineH,CREAM,false);
            return;
        }
        p.icon(liquid.getType(),left,middle+(lineH-18)/2,18);
        label(liquid.getBaseName(),left+24,middle,qlX-left-25,lineH,CREAM,false);
        p.label(String.format(Locale.ROOT,"%.2f",liquid.getQuality()),qlX,middle,side,lineH,CREAM,false,true,false);
        p.label(String.format(Locale.ROOT,"%.2f",liquid.getDamage()),damageX,middle,side,lineH,CREAM,false,true,false);
        String weight=String.format(Locale.ROOT,grams%10==0?"%.2f":"%.3f",liquid.getWeight());
        p.label(weight,weightX,middle,weightW,lineH,CREAM,false,true,false);
    }

    private void jugButton(String key,String title,String tip,int x,int y,int w,boolean enabled,Runnable onClick) {
        int height=32;
        boolean hot=hit(key,tip,x,y,w,height,enabled?onClick:null) && enabled;
        p.action(key,x,y,w,height,hot,hot && key.equals(pressed));
        int color=!enabled?0x948778:hot?HOVER:("jug.ground".equals(key)||"jug.return".equals(key))?CREAM:GREEN;
        int split=title.indexOf(' ');
        if (split>0 && p.captionWidth(title)>w-9) {
            p.label(title.substring(0,split),x+4,y,w-8,16,color,true,true,true);
            p.label(title.substring(split+1),x+4,y+15,w-8,16,color,true,true,true);
        } else p.label(title,x+4,y,w-8,height,color,true,true,true);
    }

    private void jugActions(CookJug m,int x,int y,int w) {
        String[] titles={tr("Fill")+" "+m.sourceName,tr("To")+" "+(m.dest>0?m.destName:tr("Container")),
                tr("Return"),tr("On ground")};
        String[] keys={"jug.fill","jug.pour","jug.return","jug.ground"};
        int[] commands={FILL,POUR,RETURN,GROUND};
        boolean[] enabled={m.canFill,m.canPour,m.returnTo>0,m.canDiscard};
        int[] widths=new int[4];
        int total=0,usable=w-9;
        for (int i=0;i<4;i++) {
            titles[i]=titles[i].toUpperCase(Locale.ROOT);
            widths[i]=p.captionWidth(titles[i])+12;
            total+=widths[i];
        }
        // Wrap longer captions before shrinking the short, single-word Return button.
        if (total>usable) for (int i=0;i<4;i++) {
            int split=titles[i].indexOf(' ');
            if (split<0) continue;
            total-=widths[i];
            widths[i]=Math.max(p.captionWidth(titles[i].substring(0,split)),
                    p.captionWidth(titles[i].substring(split+1)))+12;
            total+=widths[i];
        }
        for (int i=0;i<4;i++) {
            final int command=commands[i];
            int width=usable>=total?widths[i]+(usable-total)/(4-i):widths[i]*usable/total;
            String tip=titles[i];
            if (command==RETURN) tip=m.returnTo>0?tip+" → "+targets.nodes.get(m.returnTo).name:tr("Original source unavailable");
            jugButton(keys[i],titles[i],tip,x,y,width,enabled[i],()->jugAction(m,command));
            x+=width+3;
            usable-=width;
            total-=widths[i];
        }
    }

    private void measurePanel(CookJug m,boolean tools,int x,int bottom,int w,int available) {
        int inventory=2*row+12;
        int step=Math.max(22,Math.min(30,(available-inventory-106)/3));
        int height=tools?106+3*step:70;
        if (height+inventory>available || w<210) {
            p.panel(x,bottom-row-6,w,row+6,false);
            label(tr("Enlarge window"),x+5,bottom-row-4,w-10,row,GOLD,true);
            return;
        }
        int y=bottom-height;
        liquidInventory(m,tools,x,y-inventory,w,inventory-5);
        p.panel(x,y,w,height,false);
        x+=6; y+=6; w-=12;
        choiceCard(tools?CookJug.JUG:m.ingredient,tools?CookJug.TOOL:m.line,x,y,w,58);
        y+=60;
        if (tools) {
            String content=m.empty?tr("Empty"):m.contents==0?tr("Unavailable"):m.liquidName+" · "+m.inJug+" g";
            label(content,x+4,y,w/2-4,step,CREAM,true);
            p.label(tr(m.empty?"Select volume":"Empty jug first"),x+w/2,y,w/2,step,GOLD,false,true,false);
            y+=step;
            for (int i=0;i<CookJug.GRAMS.length;i++) {
                final int setting=i;
                int left=x+i%7*w/7,top=y+i/7*step,width=x+(i==12?7:i%7+1)*w/7-left-2;
                boolean hot=hit("dose."+i,tr(m.empty?"Select volume":"Empty jug first"),left,top,width,step-2,
                        m.empty?()->jugAction(m,setting):null);
                boolean chosen=m.setting==i;
                p.fill(left,top,width,step-2,chosen?0x285c35:hot&&m.empty?0x53432a:0x29231b);
                p.label(CookJug.volume(i),left+1,top,width-2,step-2,chosen?GREEN:m.empty?CREAM:0x998876,chosen,true,false);
            }
            y+=step*2;
            jugActions(m,x,y,w);
        }
    }

    private void choiceCard(int index,CookRecipes.Line line,int x,int y,int w,int h) {
        CookChoices choices=targets.choices;
        String slot=CookJug.slot(recipes.current(),index,line);
        boolean equipment=line.zone==CookRecipes.Zone.CONTAINER || line.zone==CookRecipes.Zone.COOKER;
        List<CookChoices.Option> options=equipment?station.equipment(line.zone):options(line);
        boolean ingredient=line.zone==CookRecipes.Zone.INGREDIENT;
        CookChoices.Option item=ingredient?choices.ingredient(slot,options,targets):choices.current(slot,equipment?choices.list(targets,line):options);
        boolean autoPick=ingredient && item!=null && choices.automatic(slot,targets.parents.getOrDefault(item.id,CookTargets.MAIN));
        String main=tr("Main Inventory");
        String name=equipment && item!=null?item.name:line.name;
        if (equipment && item!=null && (!item.external || !targets.nodes.get(item.id).closed)) {
            String counted=name+" "+station.capacity(item.id)+"/100";
            if (p.dataWidth(counted,true)<=w-215) name=counted;
        }
        String key="select."+index;
        boolean remember=!ingredient;
        boolean locked=remember && item!=null && choices.pinned(slot,item.id);
        int half=h/2;
        String info=item==null?tr(options.isEmpty()?"Unavailable":"Select a source"):item.details(strings,locale);
        String autoLabel="(AUTO-PICK)";
        int autoWidth=autoPick?p.dataWidth(autoLabel,true):0;
        String tip=line.tip(options.isEmpty()?tr(line.zone==CookRecipes.Zone.COOKER?"No heater in reach":"No required item in your inventory"):
                (autoPick?autoLabel+" ":"")+(item==null?name:item.name)+" · "+info);
        Runnable open=()->{
            if (locked) return;
            if (ingredient) {
                if (station.potIndex>=0) openIngredient(index);
                supplyLine=line;
                supplySlot=slot;
                sourceX=x;sourceY=y;sourceWidth=w;
                foldedSources.clear();
                scroll.remove("sources");
                return;
            }
            CookChoices.open(hud,key,options,item,main,x,y,w,h,p.size(),picked->{
                targets.refresh(hud,highRes);
                station.sync();
                if (recipes.current()==null || index>=recipes.currentLines.size() ||
                        !slot.equals(CookJug.slot(recipes.current(),index,index<0?CookJug.TOOL:station.line(index)))) return;
                if (equipment) { station.equip(line.zone,picked); return; }
                CookChoices.Option current=choices.current(slot,choices.list(targets,line));
                if (current!=null && choices.pinned(slot,current.id)) return;
                for (CookChoices.Option candidate:choices.list(targets,line))
                    if (candidate.id==picked) { choices.choose(slot,picked); break; }
            });
        };
        boolean enabled=!options.isEmpty() && !locked;
        boolean hot=hit(key,tip,x,y,w,h,enabled?open:null);
        p.panel(x,y,w,h,true);
        if (measuring!=null && line.zone==CookRecipes.Zone.CONTAINER && index==CookJug.vessel(recipes,targets,station.potIndex))
            p.fill(x+1,y+1,3,h-2,GOLD);
        boolean compact=h<54 || w<190+autoWidth;
        int left=x+7,right=x+w-6;
        if (!compact && w>=290) {
            int side=Math.min(40,h-10);
            p.icon(ingredient && item!=null?item.icon:line.icon,x+6,y+(h-side)/2,side);
            left=x+side+13;
        }
        int end=right;
        if (!compact) {
            int bx=right-120, by=y+(half-24)/2+1;
            if (!enabled) {
                p.action(key+".button",bx,by,120,24,false,false);
                p.label(tr("Press to select"),bx+5,by,110,24,0x938776,false,true,true);
            } else button(key+".button",tr("Press to select"),tip,bx,by,120,24,open);
            end=bx-4;
        }
        if (remember && item!=null) {
            int by=y+((compact?h:half)-24)/2;
            String type=line.zone==CookRecipes.Zone.TOOL?"tool":line.zone==CookRecipes.Zone.COOKER?"heater":"container";
            boolean over=hit("remember."+index+"."+item.id,tr(CookText.pinHint(type)),end-24,by,24,24,
                    ()->{choices.remember(slot,item.id);if (line.zone==CookRecipes.Zone.CONTAINER) station.distribute=false;});
            p.pin(end-24,by,locked,over);
            end-=28;
        }
        int titleX=left,titleH=compact?h-2:half;
        if (autoPick && end-titleX>=autoWidth+25) {
            label(autoLabel,titleX,y+1,autoWidth,titleH,GREEN,true);
            titleX+=autoWidth+5;
        }
        label(ingredient && item!=null?item.name:name,titleX,y+1,end-titleX,titleH,hot && enabled?HOVER:CREAM,true);
        if (compact) return;
        boolean worn=remember && item!=null && item.damage>0;
        int infoW=right-left-(worn?30:0);
        label(info,left,y+half-1,infoW,half,options.isEmpty()?0xb7aa94:0xead4ae,false);
        if (worn) {
            int hx=left+Math.min(infoW,p.dataWidth(info,false))+6;
            repairButton(key,item,hx,y+half+(half-24)/2-1,()->{
                targets.refresh(hud,highRes);
                CookChoices.Option live=choices.current(slot,choices.list(targets,line));
                if (live!=null && live.id==item.id) repair(live.id);
            });
        }
    }

    private void refreshStation() {
        targets.refresh(hud,highRes);
        station.sync();
        nextItems=0;
    }

    private void addItem(String slot,long source,long destination) {
        refreshStation();
        int i=station.ingredient;
        if (i<0 || !station.key(i).equals(slot) || station.receiving()!=destination ||
                !station.blocker(source,destination).isEmpty()) return;
        CookRecipes.Line line=station.line(i);
        if (CookJug.liquid(recipes.current(),line)) return;
        for (CookChoices.Option option:station.sources(line)) if (option.id==source) {
            long owner=targets.parents.get(source);
            if (!targets.choices.automatic(slot,owner)) targets.choices.chooseSupply(slot,owner,option);
            transfer.move(destination,source);
            station.moved(source);
            // Remain in Add. Re-evaluate the selection only on the next inventory snapshot.
            return;
        }
    }

    private void takeOut(long pot,long id) {
        refreshStation();
        InventoryMetaItem item=targets.items.get(id);
        if (station.pending() || station.vessel()!=pot || item==null || !Objects.equals(targets.parents.get(id),pot)) return;
        if (CookRules.liquid(item.getType(),item.getBaseName())) return;
        transfer.move(CookTargets.MAIN,id);
        station.moved(id);
    }

    private void heat(long pot,long heater,boolean returning) {
        refreshStation();
        if (pot<=0 || heater<=0 || pot!=station.vessel() || heater!=station.heater() || station.pending()) return;
        CookTargets.Node oven=targets.nodes.get(heater);
        if (oven==null || returning!=targets.inside(pot,heater)) return;
        if (returning) {
            transfer.move(station.home(pot),pot);
        } else {
            CookContents live=new CookContents(recipes,targets,pot);
            if (!live.problems.isEmpty() || live.finished || Boolean.FALSE.equals(oven.lit) ||
                    station.capacity(heater)>=100) return;
            if (oven.closed) { hud.sendAction(PlayerAction.OPEN,heater); return; }
            station.recordHome(pot);
            targets.choices.choose(station.key(station.potIndex),pot);
            transfer.move(heater,pot);
        }
        station.moved(pot);
    }

    // Server mods can change the available actions. Open the real context menu for this pair.
    private void prepare(short recipeId,long dest,long tool) {
        refreshStation();
        Recipe recipe=recipes.current();
        if (recipe==null || recipe.getRecipeId()!=recipeId || !targets.items.containsKey(dest) || station.pending()) return;
        if (station.potIndex>=0) {
            if (station.vessel()!=dest || station.heaterIndex>=0) return;
            CookContents live=new CookContents(recipes,targets,dest);
            if (live.finished || !live.problems.isEmpty()) return;
        } else if (workItem()!=dest) return;
        if (tool!=activeTool() || tool<0) return;
        if (tool>0) hud.setActiveToolItem(targets.items.get(tool));
        hud.popupRequested(mouseX,mouseY,targets.items.get(dest).getBaseName(),dest);
    }

    private long activeTool() {
        for (int i=0;i<recipes.currentLines.size();i++) if (station.line(i).zone==CookRecipes.Zone.TOOL) {
            long id=station.selected(i);
            return id>0?id:-1;
        }
        return 0;
    }
    private long workItem() {
        for (int i=0;i<recipes.currentLines.size();i++) {
            CookRecipes.Line l=station.line(i);
            if (l.zone!=CookRecipes.Zone.INGREDIENT || l.link!=null) continue;
            CookChoices.Option item=station.item(i);
            return item==null?0:item.id;
        }
        return 0;
    }

    private void addPanel(int x,int bottom,int w) {
        int i=station.ingredient;
        CookRecipes.Line line=station.line(i);
        CookChoices.Option current=station.item(i);
        long source=current==null?0:current.id;
        String slot=station.key(i);
        boolean multi=!station.pinned(station.potIndex) &&
                targets.choices.list(targets,station.line(station.potIndex)).size()>1;
        int height=110+(multi?28:0),y=bottom-height;
        p.panel(x,y,w,height,false);
        x+=6;y+=6;w-=12;
        choiceCard(i,line,x,y,w,58);
        y+=62;
        if (multi) {
            String hint=tr("Distribute evenly")+" · "+station.availableCount();
            boolean hot=hit("add.distribute",hint,x,y,w,26,()->station.distribute=!station.distribute);
            p.pin(x,y+1,station.distribute,hot);
            label(hint,x+30,y,w-32,26,hot?HOVER:CREAM,false);
            y+=28;
        }
        long dest=station.receiving();
        String reason=tr(station.blocker(source,dest));
        InventoryMetaItem real=targets.items.get(source);
        boolean pile=real!=null && CookIngredientFilter.pile(real.getBaseName());
        String amount=real==null?"":(pile?tr("Whole pile")+" · ":"")+CookJug.grams(real)+" g";
        String info=reason.isEmpty()?amount:reason;
        int bw=Math.min(155,w/2);
        label(info,x+4,y,w-bw-8,32,pile?GOLD:CREAM,false);
        String label=tr("Add");
        if (dest>0) label+=" → "+targets.items.get(dest).getBaseName();
        jugButton("add.item",label,info,x+w-bw,y,bw,reason.isEmpty(),()->addItem(slot,source,dest));
    }

    private void inventoryPanel(boolean heater,CookJug active,int x,int bottom,int w,int available) {
        int index=heater?station.heaterIndex:station.potIndex;
        long id=station.selected(index);
        CookTargets.Node node=targets.nodes.get(id);
        List<InventoryMetaItem> items=new ArrayList<>(targets.inventory(id));
        if (id<=0 || available<166 || w<216) {
            choiceCard(index,station.line(index),x,bottom-58,w,58);
            return;
        }
        String key=heater?"heater.inventory":POT_ROW;
        int stride=Math.max(21,row-3);
        int count=Math.max(1,Math.min(Math.max(1,items.size()),(available-110-stride)/stride));
        int height=110+(count+1)*stride,y=bottom-height;
        p.panel(x,y,w,height,false);
        x+=6;y+=6;w-=12;
        choiceCard(index,station.line(index),x,y,w,58);
        y+=62;
        int side=Math.max(36,w/7),mass=Math.max(44,w/6);
        int right=x+w-(items.size()>count?13:0),wx=right-mass,dx=wx-side,qx=dx-side;
        int[] columns={x,qx,dx,wx,right};
        String[] header={tr("Name"),"QL","DMG",tr("Weight")};
        p.fill(x,y,w,stride-1,0x211810);
        for (int j=0;j<4;j++) {
            final int col=j;
            int width=columns[j+1]-columns[j];
            boolean hot=hit(key+".sort"+j,header[j],columns[j],y,width,stride,()->{
                descending=sortColumn==col?!descending:col!=0;
                sortColumn=col;
            });
            p.label(header[j],columns[j]+2,y,width-3,stride,hot?HOVER:GOLD,true,j!=0,true);
        }
        if (sortColumn>=0) {
            Comparator<InventoryMetaItem> order=sortColumn==0?Comparator.comparing(InventoryMetaItem::getBaseName,String.CASE_INSENSITIVE_ORDER):
                    sortColumn==1?Comparator.comparingDouble(InventoryMetaItem::getQuality):
                    sortColumn==2?Comparator.comparingDouble(InventoryMetaItem::getDamage):Comparator.comparingDouble(InventoryMetaItem::getWeight);
            items.sort(descending?order.reversed():order);
        }
        y+=stride;
        boolean closed=heater && node!=null && node.closed;
        hit(key,closed?tr("Open inventory"):node==null?"":node.name,x,y,w,count*stride,closed?()->hud.sendAction(PlayerAction.OPEN,id):null);
        int first=start("contents."+id,items.size(),x,y,w,count*stride,stride);
        if (items.isEmpty()) label(tr(closed?"Open inventory":"Empty"),x+4,y,w-8,stride,CREAM,false);
        for (int j=0;j<count && first+j<items.size();j++) {
            InventoryMetaItem item=items.get(first+j);
            int top=y+j*stride;
            long itemId=item.getId();
            boolean liquid=active!=null && itemId==active.potLiquid;
            boolean wrong=!heater && composition.invalid(itemId);
            String name=liquid?active.line.name+" · "+active.inPot+" g":item.getBaseName();
            String hint=item.getBaseName()+" · "+CookJug.grams(item)+" g";
            boolean hot=hit(heater||liquid?key:"pot.row."+itemId,hint,x,top,right-x,stride,null);
            p.fill(x,top,right-x,stride-1,hot?0x53432a:wrong?0x632820:heater?0x29231b:0x2d4123);
            int color=wrong?0xffbe97:heater?CREAM:GREEN;
            p.icon(item.getType(),x+2,top+(stride-18)/2,18);
            boolean remove=!heater && !liquid && !CookRules.liquid(item.getType(),item.getBaseName());
            label(name,x+24,top,qx-x-(remove?45:26),stride,color,false);
            if (remove) {
                boolean over=hit("remove."+itemId,tr("Return")+" → "+tr("Main Inventory"),qx-21,top,21,stride,()->takeOut(id,itemId));
                p.label("×",qx-21,top,21,stride,over?HOVER:GOLD,true,true,false);
            }
            p.label(String.format(Locale.ROOT,"%.2f",item.getQuality()),qx,top,side,stride,color,false,true,false);
            p.label(String.format(Locale.ROOT,"%.2f",item.getDamage()),dx,top,side,stride,color,false,true,false);
            p.label(String.format(Locale.ROOT,CookJug.grams(item)%10==0?"%.2f":"%.3f",item.getWeight()),wx,top,mass,stride,color,false,true,false);
        }
        y+=count*stride+4;
        if (!heater) vesselFooter(x,y,w);
        else {
            String text=node.lit==null?node.name:tr(node.lit?"Lit":"Not Lit");
            label(text,x+4,y,w/2-5,32,Boolean.TRUE.equals(node.lit)?GREEN:CREAM,true);
            if (closed) button("heater.open",tr("Open inventory"),node.name,x+w/2,y,w-w/2,32,()->hud.sendAction(PlayerAction.OPEN,id));
            else p.label(station.capacity(id)+"/100",x+w/2,y,w-w/2,32,GOLD,false,true,false);
        }
    }

    private void vesselFooter(int x,int y,int w) {
        long pot=station.vessel(),heater=station.heater();
        boolean inside=heater>0 && targets.inside(pot,heater);
        boolean ready=composition.problems.isEmpty() && !composition.finished;
        String status=composition.finished?recipes.current().getName():ready?tr("Ingredients ready"):
                tr("Issues")+" · "+composition.problems.size();
        String hint=String.join("\n",composition.problems);
        int bw=Math.min(162,w/2);
        hit("contents.status",hint,x,y,w-bw,32,null);
        label(status,x+4,y,w-bw-7,32,composition.problems.isEmpty()?GREEN:0xffb18a,true);
        if (!ready && !inside) return;
        int bx=x+w-bw;
        if (station.heaterIndex>=0) {
            CookTargets.Node node=targets.nodes.get(heater);
            String name=inside?tr("Return"):tr("Put to")+" "+(node==null?station.line(station.heaterIndex).name:node.base);
            String reason=node==null?tr("No heater in reach"):inside?"":Boolean.FALSE.equals(node.lit)?tr("Not Lit"):
                    station.capacity(heater)>=100?tr("Container full"):node.closed?tr("Open inventory"):"";
            jugButton("cook.heat",name,reason,bx,y,bw,node!=null && !station.pending() &&
                    (inside || !Boolean.FALSE.equals(node.lit) && station.capacity(heater)<100),()->heat(pot,heater,inside));
        } else {
            long tool=activeTool();
            short recipeId=recipes.current().getRecipeId();
            jugButton("cook.prepare",tr("Cook"),status,bx,y,bw,tool>=0 && !station.pending(),()->prepare(recipeId,pot,tool));
        }
    }

    private void steps(int x,int y,int w,int h) {
        boolean nested=recipes.path.size()>1;
        if (nested) {
            int bw=Math.min(100,w/4);
            button("back",tr("Back"),tr("Previous step"),x,y,bw,32,()->{recipes.back(); resetSteps();});
            int titleW=Math.min(w-bw-6,310);
            p.panel(x+bw+6,y,titleW,32,false);
            title(recipes.current().getName(),x+bw+10,y,titleW-8,32);
            if (measuring!=null || station.ingredient>=0) hit("step.title",tr("Back"),x+bw+6,y,titleW,32,this::leaveAdd);
        }
        CookJug active=measurement();
        long target=composition==null?workItem():0,tool=target>0?activeTool():0;
        if (target>0 && tool>0) {
            short recipeId=recipes.current().getRecipeId();
            jugButton("cook.tool",tr("Cook"),recipes.current().getName(),x+w-158,y,156,true,()->prepare(recipeId,target,tool));
        }
        for (CookRecipes.Zone zone:CookRecipes.Zone.values()) {
            List<Integer> indexes=new ArrayList<>();
            for (int i=0;i<recipes.currentLines.size();i++)
                if (recipes.currentLines.get(i).zone==zone) indexes.add(i);
            int n=zone.ordinal(),cw=(w-14)/2, ch=h/2;
            int cx=x+n%2*(cw+14), bottom=y+(n/2+1)*ch-6;
            int available=ch-18-(nested && n<2?36:0);
            if (composition!=null && zone==CookRecipes.Zone.CONTAINER) {
                inventoryPanel(false,active,cx,bottom,cw,available);
                continue;
            }
            if (composition!=null && zone==CookRecipes.Zone.COOKER && station.heaterIndex>=0) {
                inventoryPanel(true,null,cx,bottom,cw,available);
                continue;
            }
            if (composition!=null && zone==CookRecipes.Zone.INGREDIENT && active==null) {
                if (station.ingredient>=0) addPanel(cx,bottom,cw);
                continue;
            }
            if (active!=null && n>=2) {
                measurePanel(active,zone==CookRecipes.Zone.TOOL,cx,bottom,cw,available);
                continue;
            }
            if (indexes.isEmpty()) continue;
            boolean onlyLinks=indexes.stream().allMatch(i->recipes.currentLines.get(i).link!=null);
            int card=2*Math.max(29,row)+3;
            int stride=onlyLinks?row:Math.min(card,available);
            if (stride<row) continue;
            int count=Math.min(indexes.size(),Math.min(available/stride,5));
            int height=12+count*stride,cy=bottom-height;
            String key="zone"+n;
            p.panel(cx,cy,cw,height,false);
            int first=start(key,indexes.size(),cx+6,cy+6,cw-12,count*stride,stride);
            for (int j=0;j<count;j++) {
                int i=indexes.get(j+first);
                CookRecipes.Line line=recipes.currentLines.get(i);
                int ix=cx+6, iy=cy+6+j*stride, iw=cw-(count<indexes.size()?24:12);
                if (line.link==null) {
                    choiceCard(i,line,ix,iy,iw,stride-3);
                    continue;
                }
                boolean hot=hit(key+"-"+i,line.tip(tr(line.role)+" · "+line.name),ix,iy,iw,stride,()->{
                    recipes.chooseStep(i);
                    if (line.link!=null) resetSteps();
                });
                p.fill(ix,iy,iw,stride-1,hot?0x53432a:0x272018);
                p.icon(line.icon,ix+4,iy+(stride-20)/2,20);
                String s=zone==CookRecipes.Zone.INGREDIENT ? tr(line.role)+" · "+line.name : line.name;
                boolean liquid=CookJug.liquid(recipes.current(),line);
                if (liquid) button("measure."+i,tr("Add"),tr("Fill measuring jug"),ix+iw-82,iy,60,stride,()->measure(i));
                label(s,ix+29,iy,iw-(liquid?114:47),stride,hot?HOVER:CREAM,false);
                if (line.link!=null) p.arrow(ix+iw-15,iy+(stride-10)/2,false,GOLD);
            }
        }
    }

    private void output(int x,int y,int w,int h) {
        p.panel(x,y,w,h,false);
        title(tr("Output"),x+6,y+4,w-12,24);
        int side=Math.min(58,Math.max(34,h-106)), sy=y+30;
        CookTargets.Node node=targets.nodes.get(output.destination);
        String warn=output.warning(targets,recipes.goal());
        boolean bad=!warn.isEmpty();
        boolean hot=hit("slot",tr("Drop a container"),x+10,sy,side,side,()->dropdown=true);
        p.fill(x+10,sy,side,side,hot?HOVER:bad?WARNING:0xa77b44);
        p.fill(x+12,sy+2,side-4,side-4,0x191510);
        if (node!=null) p.icon(node.icon,x+15,sy+5,side-10);
        int left=x+side+18,width=w-side-28;
        int fieldH=h>=128?58:32;
        String display=node==null ? output.destinationName : node.id==CookTargets.MAIN ? tr("Main Inventory") : node.name;
        Runnable open=()->{dropdown=true;nextItems=0;};
        CookChoices.Option item=node==null?null:targets.choices.destination(targets,targets.items.get(node.id));
        String info=!output.status.isEmpty()?tr(output.status):bad?tr(warn)+" → "+tr("Main Inventory"):
                item!=null?item.details(strings,locale):node!=null && node.distance>0?
                tr("Distance")+String.format(Locale.ROOT," %.1fm",node.distance):tr("Drop a container");
        String details=display+" · "+info;
        boolean hover=hit("destination",details,left,sy,width,fieldH,open);
        p.panel(left,sy,width,fieldH,true);
        int end=left+width-5;
        if (h>=128) {
            int bw=Math.min(120,width-50);
            button("selectOutput",tr("Press to select"),details,end-bw,sy+3,bw,24,open);
            end-=bw+4;
            label(info,left+7,sy+29,width-14,24,bad?WARNING:0xead4ae,false);
        }
        label(display,left+7,sy+1,end-left-7,28,hover?HOVER:bad?WARNING:CREAM,true);
        int by=sy+Math.max(side,h>=128?56:33)+5;
        int bw=(w-26)/2;
        if (recipes.goal()!=null) {
            button("auto",tr(output.armed?"Stop":"Auto · next"),tr("Track one batch"),x+10,by,bw,28,()->{
                targets.refresh(hud,highRes);
                output.arm(!output.armed,targets);
            });
        }
        int dx=recipes.goal()==null ? x+10 : x+bw+16, dw=x+w-10-dx;
        boolean over=hit("result",tr("Drop a finished item"),dx,by,dw,28,null);
        p.fill(dx,by,dw,28,over?HOVER:0x977446);
        p.fill(dx+1,by+1,dw-2,26,0x34281a);
        p.label(tr("Drop result"),dx+4,by,dw-8,28,over?HOVER:CREAM,true,true,false);
        if (y+h-by>=52) {
            String hint=output.busy()?tr("Moving…"):output.armed?tr("Tracking next batch"):
                bad?tr("Fallback → Main Inventory"):node!=null && node.bin!=CookRules.Bin.OTHER ?
                    tr("Normal rarity only"):tr("Fallback → Main Inventory");
            p.label(hint,x+7,by+30,w-14,y+h-by-35,output.armed?GREEN:GOLD,false,true,false);
        }
    }

    private static final class SupplyRow {
        final CookTargets.Node owner;
        final CookChoices.Option item;
        final int count;
        SupplyRow(CookTargets.Node owner,CookChoices.Option item,int count) {
            this.owner=owner;
            this.item=item;
            this.count=count;
        }
    }

    /** The disclosure glyph only changes visibility. The adjacent row selects the source. */
    private void ingredients(int x,int y,int w,int h) {
        CookChoices choices=targets.choices;
        List<CookChoices.Option> options=options(supplyLine);
        CookChoices.Option selected=choices.ingredient(supplySlot,options,targets);
        Map<Long,List<CookChoices.Option>> groups=new LinkedHashMap<>();
        for (CookChoices.Option item:options) {
            Long owner=targets.parents.get(item.id);
            if (owner!=null && targets.nodes.containsKey(owner))
                groups.computeIfAbsent(owner,k->new ArrayList<>()).add(item);
        }
        List<SupplyRow> entries=new ArrayList<>();
        for (Map.Entry<Long,List<CookChoices.Option>> group:groups.entrySet()) {
            CookTargets.Node owner=targets.nodes.get(group.getKey());
            entries.add(new SupplyRow(owner,null,group.getValue().size()));
            if (!foldedSources.contains(owner.id))
                for (CookChoices.Option item:group.getValue()) entries.add(new SupplyRow(owner,item,0));
        }
        if (entries.isEmpty()) { supplyLine=null; return; }
        hits.clear();
        hit("dismissSources","",x,y,w,h,()->supplyLine=null);
        int width=Math.min(w-16,Math.max(400,sourceWidth));
        int left=Math.max(x+8,Math.min(sourceX,x+w-width-8)),stride=row+6;
        int count=Math.min(entries.size(),Math.min(12,Math.max(1,(sourceY-y-12)/stride)));
        int height=count*stride+10,top=Math.max(y+4,sourceY-height-2);
        p.panel(left,top,width,height,true);
        hit("sources","",left,top,width,height,null);
        int first=start("sources",entries.size(),left+4,top+5,width-8,count*stride,stride);
        for (int j=0;j<count;j++) {
            SupplyRow entry=entries.get(first+j);
            CookTargets.Node owner=entry.owner;
            CookChoices.Option item=entry.item;
            boolean folder=item==null;
            int ix=left+5,iy=top+5+j*stride,iw=width-(entries.size()>count?24:10);
            String ownerName=owner==targets.main?tr("Main Inventory"):CookChoices.sourceName(owner);
            String text=folder?ownerName:item.name;
            String value=folder?"×"+entry.count:item.stats;
            String mass=folder?"":" · "+Math.round(item.weight*1000f)+" g";
            String hint=folder?ownerName+" · "+tr("Use highest Ql from this source"):item.label(tr("Main Inventory"))+mass;
            int indent=folder?25:44;
            boolean chosen=folder?choices.automatic(supplySlot,owner.id):item==selected;
            boolean hover=hit(folder?"source."+owner.id:"item."+item.id,hint,
                    ix+(folder?25:0),iy,iw-(folder?25:0),stride,()->{
                targets.refresh(hud,highRes);
                List<CookChoices.Option> live=options(supplyLine);
                for (CookChoices.Option candidate:live) {
                    if (!Objects.equals(targets.parents.get(candidate.id),owner.id)) continue;
                    if (!folder && candidate.id!=item.id) continue;
                    choices.chooseSupply(supplySlot,owner.id,folder?null:candidate);
                    choices.ingredient(supplySlot,live,targets);
                    break;
                }
                supplyLine=null;
            });
            p.fill(ix,iy,iw,stride-1,chosen?0x285c35:hover?0x53432a:folder?0x413222:0x211c17);
            if (folder) {
                boolean over=hit("foldSource."+owner.id,tr("Expand"),ix,iy,25,stride,()->{
                    if (!foldedSources.add(owner.id)) foldedSources.remove(owner.id);
                });
                p.arrow(ix+7,iy+(stride-10)/2,!foldedSources.contains(owner.id),over?HOVER:GOLD);
            }
            int sw=Math.min(iw/2,p.dataWidth(value,false)+2);
            p.icon(folder?owner.icon:item.icon,ix+indent,iy+(stride-20)/2,20);
            int nameLeft=ix+indent+26,space=iw-indent-36-sw;
            int color=hover?HOVER:folder?GOLD:CREAM;
            // Keep the weight visible if a long custom name needs truncation.
            int massW=folder?0:p.dataWidth(mass,false)+2;
            if (massW>0 && p.dataWidth(text+mass,false)>space && space>massW+12) {
                label(text,nameLeft,iy,space-massW,stride,color,false);
                label(mass,nameLeft+space-massW,iy,massW,stride,color,false);
            } else label(text+mass,nameLeft,iy,space,stride,color,folder);
            label(value,ix+iw-sw-6,iy,sw,stride,GOLD,false);
        }
    }

    private void destinations(int x,int y,int w,int h,int left,int top,int side) {
        hits.clear();
        hit("dismiss","",x,y,w,h,()->dropdown=false);
        List<CookTargets.Entry> entries=targets.visible();
        int rw=Math.min(w-22,Math.max(408,side+105));
        int stride=row+4;
        int bottom=top+30;
        int count=Math.max(1,Math.min(entries.size(),(bottom-y-62)/stride));
        int height=count*stride+49, ry=bottom-height;
        p.panel(left,ry,rw,height,true);
        hit("pane","",left,ry,rw,height,null);
        title(tr("Output"),left+10,ry+8,rw-122,28);
        button("closeOutput",tr("Close"),"",left+rw-104,ry+8,94,26,()->dropdown=false);
        int first=start("destinations",entries.size(),left+7,ry+40,rw-14,count*stride,stride);
        for (int j=0;j<count;j++) {
            CookTargets.Entry entry=entries.get(j+first);
            CookTargets.Node node=entry.node;
            int ix=left+8, iy=ry+40+j*stride, iw=rw-28;
            int indent=Math.min(iw/3,entry.depth*18);
            boolean folder=node.closed || !node.children.isEmpty();
            boolean expanded=targets.expanded.contains(node.id);
            boolean picked=output.destination==node.id;
            String reason=recipes.goal()==null ? "" : CookRules.rejection(recipes.goal().getIcon(),
                    recipes.goal().getName(),0,0,node);
            String name=node.id==CookTargets.MAIN ? tr("Main Inventory") : node.label();
            String tip=name+"  #"+node.id+(reason.isEmpty()?"":" · "+tr(reason)+" → "+tr("Main Inventory"));
            int lx=ix+indent+25;
            boolean hover=hit("dest"+node.id,tip,lx,iy,ix+iw-lx,stride,()->{
                chooseDestination(node);
                dropdown=false;
            });
            p.fill(ix,iy,iw,stride-1,picked?0x285c35:hover?0x53432a:j%2==0?0x29231b:0x211c17);
            if (folder) {
                boolean over=hit("expand"+node.id,tr(node.closed?"Open inventory":"Expand"),ix+indent,iy,25,stride,()->{
                    targets.toggle(hud,node);
                    nextItems=0;
                });
                p.arrow(lx-18,iy+(stride-10)/2,expanded,over?HOVER:GOLD);
            }
            p.icon(node.icon,lx+1,iy+(stride-20)/2,20);
            int reserve=reason.isEmpty()?0:96;
            label(name,lx+26,iy,ix+iw-lx-31-reserve,stride,hover?HOVER:reason.isEmpty()?CREAM:WARNING,picked);
            if (!reason.isEmpty()) label(tr(reason),ix+iw-reserve,iy,reserve-2,stride,WARNING,false);
        }
    }
}
