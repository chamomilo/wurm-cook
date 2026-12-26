package com.wurmonline.client.renderer.gui;

import com.wurmonline.client.renderer.PickData;
import com.wurmonline.client.renderer.backend.Queue;
import org.chamomilo.wurm.ui.v1.UiBackground;
import org.chamomilo.wurm.ui.v1.UiCanvas;
import org.chamomilo.wurm.ui.v1.UiColor;
import org.chamomilo.wurm.ui.v1.UiIcon;

/** Cook's item rows inside Wurm's detached dropdown. The HUD still owns dismissal. */
final class CookItemList extends FlexComponent {
    private static final int FRAME=3, LEFT=30, RIGHT=8;
    static final int INSETS=2*FRAME+18+LEFT+RIGHT; // scrollbar and check mark included
    private static final UiColor BACK=UiColor.rgb(0x143a2c), SELECTED=UiColor.rgb(0x21583a);
    private static final UiColor BRIGHT=UiColor.rgb(0x307347), CHECK=UiColor.rgb(0xc0ff9a);
    private static final UiColor EDGE=UiColor.rgb(0x76bd7c), GOLD=UiColor.rgb(0xffe083);
    private static final UiColor HOVER=UiColor.rgb(CookPaint.HOVER);
    private final ChamomiloUiV1DropDown field;
    private final String[] labels;
    private final CookPaint paint;
    private final int pixels;
    private int hover=-1,pressed=-1;
    private long firstFrame;

    static void show(HeadsUpDisplay hud,ChamomiloUiV1DropDown field,String[] labels,CookPaint paint,int cardTop) {
        CookItemList list=new CookItemList(field,labels,paint);
        int height=Math.min(hud.getHeight(),Math.min(8,labels.length)*field.height+2*FRAME);
        int top=field.y+field.height;
        if (top+height>hud.getHeight()) top=Math.max(0,cardTop-height);
        boolean overflow=list.height>height-2*FRAME;
        ChamomiloUiV1ScrollPanel scroll=new ChamomiloUiV1ScrollPanel(field.name+".scroll",list,false,overflow);
        ChamomiloUiV1Panel body=new ChamomiloUiV1Panel(field.name+".popup",UiBackground.LEATHER,FRAME,0);
        body.put(scroll,ChamomiloUiV1Panel.Region.CENTER);
        WurmDropdownPopup popup=new WurmDropdownPopup(field,field.x,top,field.width,new String[0],0);
        popup.component=body;
        body.parent=popup;
        popup.setSize(field.width,height);
        popup.layout();
        hud.showDropdownPopupComponent(popup);
        if (overflow) {
            scroll.verticalBar().setStep(field.height);
            scroll.scrollTo(0,field.selectedIndex()*field.height);
        }
    }

    private CookItemList(ChamomiloUiV1DropDown field,String[] labels,CookPaint owner) {
        super(field.name+".items",0,0,field.width-2*FRAME,labels.length*field.height);
        sizeFlags=FIXED_HEIGHT;
        this.field=field;
        this.labels=labels;
        pixels=owner.size();
        paint=new CookPaint(owner.body);
    }

    private int rowAt(int mx,int my) {
        if (!contains(mx,my) || !parent.contains(mx,my)) return -1;
        int row=(my-y)/field.height;
        return row<labels.length?row:-1;
    }
    @Override public void pick(PickData data,int mx,int my) {
        super.pick(data,mx,my);
        int row=rowAt(mx,my);
        if (row>=0 && paint.fontAt(pixels,true,false).getWidth(labels[row])>width-LEFT-RIGHT)
            data.addText(labels[row]);
    }
    @Override void mouseMoved(int mx,int my) { hover=rowAt(mx,my); }
    @Override void mouseExited() { hover=pressed=-1; }
    @Override void leftPressed(int mx,int my,int count) { pressed=rowAt(mx,my); }
    @Override void leftReleased(int mx,int my) {
        int row=pressed;
        pressed=-1;
        if (row<0 || row!=rowAt(mx,my)) return;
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
        for (int i=Math.max(0,(top-y)/step);i<labels.length && y+i*step<bottom;i++) {
            int ry=y+i*step;
            boolean selected=i==field.selectedIndex(),hot=i==hover;
            if (selected) {
                canvas.fill(settle(BRIGHT,SELECTED,elapsedMs),1f,x,ry,width,step);
                UiIcon.CHECK.paint(canvas,CHECK,1f,x+4,ry+(step-24)/2,24);
            } else if (hot) {
                UiIcon.CHEVRON_RIGHT.paint(canvas,HOVER,1f,x+4,ry+(step-24)/2,24);
            }
            p.styledLabel(labels[i],x+LEFT,ry,width-LEFT-RIGHT,step,hot?CookPaint.HOVER:0xfff8df,
                    selected || hot,CookTypography.LEFT,false,pixels);
        }
        canvas.fill(edge,1f,x,top,width,2);
        canvas.fill(edge,1f,x,bottom-2,width,2);
    }
}
