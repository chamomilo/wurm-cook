package com.wurmonline.client.renderer.gui;

import org.chamomilo.wurm.ui.v1.UiButtonLayout;
import org.chamomilo.wurm.ui.v1.UiButtonMotion;
import org.chamomilo.wurm.ui.v1.UiDensity;
import org.chamomilo.wurm.ui.v1.UiScale;

/** cook.queue.counts — one HIGH numeral group, including occupied and empty slots.
 * The 33 x 32 Build menu cells share one size and baseline across all rows. */
final class CookQueueBar {
    final int count,width,columns,gap,cellW,cellH,height,pixels;
    final UiScale scale;
    final String[] numbers;
    final UiButtonMotion[] motion;

    CookQueueBar(int count,int width) {
        this.count=count;
        this.width=width;
        columns=Math.min(count,Math.max(1,(width+2)/23));
        gap=width>=columns*37-4?4:2;
        cellW=Math.min(33,(width+gap)/columns-gap);
        cellH=Math.min(32,cellW);
        height=((count+columns-1)/columns)*(cellH+gap)-gap;
        scale=cellW==33?UiScale.BASE:new UiScale(cellW/33f);
        numbers=new String[count];
        motion=new UiButtonMotion[count];
        int size=24;
        for (int i=0;i<count;i++) {
            numbers[i]=Integer.toString(i+1);
            motion[i]=new UiButtonMotion();
            UiButtonLayout layout=UiButtonLayout.fit(new String[]{numbers[i]},cellW,cellH,UiDensity.HIGH,scale,true);
            size=Math.min(size,layout.fontPixels);
        }
        pixels=size;
    }

    int left(int i) {
        int rowCount=Math.min(columns,count-i/columns*columns);
        return (width+gap-rowCount*(cellW+gap))/2+i%columns*(cellW+gap);
    }
    int top(int i) { return i/columns*(cellH+gap); }
}
