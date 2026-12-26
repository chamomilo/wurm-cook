package com.wurmonline.client.renderer.gui;

import com.wurmonline.client.renderer.backend.Queue;

/** Compiled against Remastered. The provider owns the frame, controls and resizing. */
final class WurmCookSkin extends HighResNativeWindow {
    private final Trail trail;
    private WurmCookSkin(RecipeListWindow book) {
        super("wurm-cook", WurmCookWindow.TITLE, book, book.getHud());
        trail=new Trail();trail.parent=header;
    }

    static void attachTo(RecipeListWindow book) {
        if (HighResWindowIntegration.skin(book) == null) {
            HighResWindowIntegration.attach(new WurmCookSkin(book));
        }
    }

    static boolean container(String model, int icon, String name) {
        return org.highreshud.client.craft.CraftCatalog.isWorldContainer(model, icon, name);
    }

    static void paint(RecipeListWindow book, Queue queue) {
        attachTo(book);
        HighResWindowIntegration.skin(book).render(queue);
    }

    @Override void close() { window.closePressed(); }
    @Override void paintHeaderControls(Queue queue) {
        if(trail!=null&&!window.minimized){trail.position();trail.render(queue,1f);}
    }
    @Override FlexComponent headerControlAt(int x,int y) {
        FlexComponent nativeControl=super.headerControlAt(x,y);
        if(nativeControl!=null||trail==null||window.minimized||!header.contains(x,y))return nativeControl;
        trail.position();
        // Only a link back to a parent recipe needs its own click handler.
        // Leave the current title, separators and empty space to the native header.
        return trail.contains(x,y)&&trail.index(x)>=0?trail:null;
    }
    private final class Trail extends FlexComponent {
        int count,pressed=-1,hover=-1,startX,startY;
        boolean dragging;
        int[] left=new int[0],sizes=new int[0];
        Trail(){super("cook.recipe.trail",0,0,1,24);}
        WurmCookWindow body(){return window.getComponent() instanceof WurmCookWindow?(WurmCookWindow)window.getComponent():null;}
        void position() {
            WurmCookWindow body=body();count=body==null?0:body.panel.recipes.path.size();
            int start=window.x+24+(body==null?0:body.painter.captionWidth(WurmCookWindow.TITLE));
            setLocation(start,window.y+2,Math.max(1,header.decrease.x-start-13),24);
            if (body!=null && body.panel.takeTitle()!=null) count=0;
            left=new int[count];sizes=new int[count];
            if(count==0)return;
            int total=0;
            for(int i=0;i<count;i++){sizes[i]=body.painter.captionWidth(body.panel.recipes.stepName(i))+24;total+=sizes[i];}
            int used=Math.min(width,total),cursor=x+(width-used)/2;
            for(int i=0;i<count;i++) {
                sizes[i]=Math.max(1,total<=width?sizes[i]:sizes[i]*width/Math.max(1,total));
                left[i]=cursor;cursor+=sizes[i];
            }
        }
        int index(int px){for(int i=0;i<count-1;i++)if(px>=left[i]&&px<left[i]+sizes[i]-20)return i;return -1;}
        @Override public void mouseMoved(int px,int py){hover=index(px);}
        @Override public void mouseExited(){hover=-1;}
        @Override public void leftPressed(int px,int py,int clicks){
            pressed=index(px);startX=px;startY=py;dragging=false;
        }
        @Override public void mouseDragged(int px,int py){
            if(!dragging) {
                if(pressed<0 || Math.max(Math.abs(px-startX),Math.abs(py-startY))<4)return;
                dragging=true;pressed=-1;
                header.leftPressed(startX,startY,1);
            }
            header.mouseDragged(px,py);
        }
        @Override public void leftReleased(int px,int py){
            if(dragging)header.leftReleased(px,py);
            else if(pressed>=0&&contains(px,py)&&index(px)==pressed)body().panel.navigate(pressed);
            pressed=-1;dragging=false;
        }
        @Override protected void renderComponent(Queue queue,float ignoredAlpha) {
            WurmCookWindow body=body();if(body==null)return;
            CookPaint paint=body.painter;paint.begin(queue);
            String title=body.panel.takeTitle();
            if (title!=null) {
                paint.label(title,x,y,width,height,CookPaint.GOLD,true,true,true);
                return;
            }
            for(int i=0;i<count;i++) {
                paint.label(body.panel.recipes.stepName(i),left[i],y,Math.max(1,sizes[i]-20),height,
                        hover==i?CookPaint.HOVER:i==count-1?CookPaint.GOLD:CookPaint.CREAM,true,true,true);
                if(i<count-1)paint.label(">",left[i]+sizes[i]-18,y,16,height,CookPaint.GOLD,true,true,true);
            }
        }
    }
}
