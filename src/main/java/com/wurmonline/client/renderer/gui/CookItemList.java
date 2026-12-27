package com.wurmonline.client.renderer.gui;

import com.wurmonline.client.renderer.PickData;
import com.wurmonline.client.renderer.backend.Queue;
import org.chamomilo.wurm.ui.v1.UiBackground;
import org.chamomilo.wurm.ui.v1.UiCanvas;
import org.chamomilo.wurm.ui.v1.UiColor;
import org.chamomilo.wurm.ui.v1.UiIcon;
import java.util.*;

/** Cook's item rows inside Wurm's detached dropdown. The HUD still owns dismissal. */
final class CookItemList extends FlexComponent {
    private static final int FRAME=3, LEFT=30, RIGHT=8;
    static final int INSETS=2*FRAME+18+LEFT+RIGHT; // scrollbar and check mark included
    private static final UiColor BACK=UiColor.rgb(0x143a2c), SELECTED=UiColor.rgb(0x21583a);
    private static final UiColor BRIGHT=UiColor.rgb(0x307347), CHECK=UiColor.rgb(0xc0ff9a);
    private static final UiColor EDGE=UiColor.rgb(0x76bd7c), GOLD=UiColor.rgb(0xffe083);
    private static final UiColor HOVER=UiColor.rgb(CookPaint.HOVER);
    private final ChamomiloUiV1DropDown field;
    final ChamomiloUiV1TextField filter;
    private ChamomiloUiV1ScrollPanel scroll;
    private final String[] labels;
    private final List<CookChoiceTree.Row> tree;
    private final CookPanel.ItemMenu[] menus;
    private final BitSet folded=new BitSet();
    private final int[] visible;
    private int count,cardTop;
    private boolean folding;
    private final CookPaint paint;
    private final int pixels;
    private int hover=-1,pressed=-1;
    private long firstFrame;

    static int indent(List<CookChoiceTree.Row> tree,int index) {
        return tree==null?0:18*(1+Math.min(10,tree.get(index).depth));
    }

    static void show(HeadsUpDisplay hud,ChamomiloUiV1DropDown field,String[] labels,CookPaint paint,int cardTop,
                     List<CookChoiceTree.Row> tree,java.util.function.IntToLongFunction itemId,boolean searchable) {
        CookItemList list=new CookItemList(field,labels,paint,tree,itemId,searchable);
        list.cardTop=cardTop;
        int first=field.selectedIndex();
        if (first>=labels.length) first=0;
        // Keep the immediate inventory visible even when a nested bag follows
        // many sibling items. Include earlier ancestors when the branch fits.
        if (tree!=null) {
            int depth=tree.get(first).depth;
            int owner=tree.get(first).item==null?first:-1;
            for (int i=first-1;i>=0 && depth>0;i--) {
                if (tree.get(i).depth>=depth) continue;
                if (owner<0) owner=i;
                if (owner-i>=8) break;
                first=i;
                depth=tree.get(i).depth;
            }
        }
        list.open(hud,first);
    }

    private void project(String text) {
        String query=text.trim().toLowerCase(Locale.ROOT);
        BitSet keep=query.isEmpty()?null:CookChoiceTree.matching(labels.length,
                i->tree==null?0:tree.get(i).depth,i->labels[i].toLowerCase(Locale.ROOT).contains(query));
        count=0;
        for (int i=0;i<labels.length;i++) {
            if (keep!=null && !keep.get(i)) continue;
            visible[count++]=i;
            if (folded.get(i)) {
                int depth=tree.get(i).depth;
                while (i+1<labels.length && tree.get(i+1).depth>depth) i++;
            }
        }
        sizeFlags=0;
        setSize(field.width-2*FRAME,Math.max(1,count)*field.height);
        sizeFlags=FIXED_HEIGHT;
    }

    private void search(String text) {
        folded.clear();
        pressed=hover=-1;
        project(text);
        scroll.layout();
        scroll.scrollTo(0,0);
    }

    private void open(HeadsUpDisplay hud,int first) {
        project(filter==null?"":filter.value());
        int header=filter==null?0:filter.height;
        int height=Math.min(hud.getHeight(),Math.min(8,count)*field.height+2*FRAME+header);
        int top=field.y+field.height;
        if (top+height>hud.getHeight()) top=Math.max(0,cardTop-height);
        boolean overflow=this.height>height-2*FRAME-header;
        scroll=new ChamomiloUiV1ScrollPanel(field.name+".scroll",this,false,overflow || labels.length>count);
        scroll.setAutoHideScrollBars(true);
        ChamomiloUiV1Panel body=new ChamomiloUiV1Panel(field.name+".popup",UiBackground.LEATHER,FRAME,0);
        if (filter!=null) body.put(filter,ChamomiloUiV1Panel.Region.TOP);
        body.put(scroll,ChamomiloUiV1Panel.Region.CENTER);
        WurmDropdownPopup popup=new WurmDropdownPopup(field,field.x,top,field.width,new String[0],0);
        popup.component=body;
        body.parent=popup;
        popup.setSize(field.width,height);
        popup.layout();
        hud.showDropdownPopupComponent(popup);
        if (scroll.verticalBar()!=null) {
            scroll.verticalBar().setStep(field.height);
            scroll.scrollTo(0,first*field.height);
        }
    }

    private CookItemList(ChamomiloUiV1DropDown field,String[] labels,CookPaint owner,List<CookChoiceTree.Row> tree,
                         java.util.function.IntToLongFunction itemId,boolean searchable) {
        super(field.name+".items",0,0,field.width-2*FRAME,labels.length*field.height);
        this.field=field;
        this.labels=labels;
        this.tree=tree;
        if (searchable) {
            filter=new ChamomiloUiV1TextField(field.name+".filter",width,100,this::search,this::search);
            filter.resize(width,24);
            filter.setPlaceholder(owner.body.panel.tr("Filter"));
        } else filter=null;
        menus=new CookPanel.ItemMenu[labels.length];
        for (int i=0;i<labels.length;i++) menus[i]=owner.body.panel.menuFor(itemId.applyAsLong(i));
        visible=new int[labels.length];
        pixels=owner.size();
        paint=new CookPaint(owner.body);
    }

    private int rowAt(int mx,int my) {
        if (!contains(mx,my) || !parent.contains(mx,my)) return -1;
        int row=(my-y)/field.height;
        return row<count?visible[row]:-1;
    }
    private boolean arrowAt(int row,int mx) {
        if (row<0 || tree==null || tree.get(row).item!=null) return false;
        int end=x+LEFT+indent(tree,row);
        return mx>=end-20 && mx<end;
    }
    @Override public void pick(PickData data,int mx,int my) {
        super.pick(data,mx,my);
        int row=rowAt(mx,my);
        if (row>=0 && paint.fontAt(pixels,true,false).getWidth(labels[row])>width-LEFT-RIGHT-indent(tree,row))
            data.addText(labels[row]);
    }
    @Override void mouseMoved(int mx,int my) { hover=rowAt(mx,my); }
    @Override void mouseExited() { hover=pressed=-1; }
    @Override void rightPressed(int mx,int my,int count) {
        int row=rowAt(mx,my);
        if (row<0 || arrowAt(row,mx) || menus[row]==null) return;
        pressed=-1;
        hud.clearAllPopups();
        menus[row].open(mx,my);
    }
    @Override void leftPressed(int mx,int my,int count) { pressed=rowAt(mx,my);folding=arrowAt(pressed,mx); }
    @Override void leftReleased(int mx,int my) {
        int row=pressed;
        pressed=-1;
        if (row<0 || row!=rowAt(mx,my) || folding!=arrowAt(row,mx)) return;
        if (folding) {
            int first=Math.max(0,(parent.y-y)/field.height);
            folded.flip(row);
            hover=-1;
            hud.clearAllPopups();
            open(hud,first);
            return;
        }
        field.selectIndex(row);
        hud.clearAllPopups();
    }

    @Override protected void renderComponent(Queue queue,float ignoredAlpha) {
        long now=System.nanoTime();
        if (firstFrame==0) firstFrame=now;
        paint.begin(queue);
        draw(paint,(now-firstFrame)/1_000_000L);
    }

    // Hold the opening color briefly, then settle once. Text and HUD opacity stay fixed.
    private static UiColor settle(UiColor from,UiColor to,long ms) {
        if (ms<=120) return from;
        if (ms>=600) return to;
        float t=(ms-120)/480f;
        return new UiColor(from.red+(to.red-from.red)*t,from.green+(to.green-from.green)*t,
                from.blue+(to.blue-from.blue)*t);
    }

    void draw(CookPaint p,long elapsedMs) {
        UiCanvas canvas=p.queueCanvas();
        int top=parent.y,bottom=top+parent.height,step=field.height;
        UiColor edge=settle(GOLD,EDGE,elapsedMs);
        canvas.fill(BACK,1f,x,top,width,parent.height);
        if (count==0) p.styledLabel(paint.body.panel.tr("No match"),x+LEFT,top,width-LEFT-RIGHT,
                step,0xffe083,false,CookTypography.LEFT,false,pixels);
        for (int pos=Math.max(0,(top-y)/step);pos<count && y+pos*step<bottom;pos++) {
            int i=visible[pos],ry=y+pos*step;
            int left=LEFT+indent(tree,i);
            boolean folder=tree!=null && tree.get(i).item==null;
            boolean selected=i==field.selectedIndex(),hot=i==hover;
            if (selected) {
                canvas.fill(settle(BRIGHT,SELECTED,elapsedMs),1f,x,ry,width,step);
                UiIcon.CHECK.paint(canvas,CHECK,1f,x+4,ry+(step-24)/2,24);
            } else if (hot && !folder) {
                UiIcon.CHEVRON_RIGHT.paint(canvas,HOVER,1f,x+4,ry+(step-24)/2,24);
            }
            if (folder) (folded.get(i)?UiIcon.CHEVRON_RIGHT:UiIcon.CHEVRON_DOWN)
                    .paint(canvas,hot?HOVER:GOLD,1f,x+left-19,ry+(step-16)/2,16);
            p.styledLabel(labels[i],x+left,ry,Math.max(1,width-left-RIGHT),step,hot?CookPaint.HOVER:folder?0xffe083:0xfff8df,
                    selected || hot || folder,CookTypography.LEFT,false,pixels);
        }
        canvas.fill(edge,1f,x,top,width,2);
        canvas.fill(edge,1f,x,bottom-2,width,2);
    }
}
