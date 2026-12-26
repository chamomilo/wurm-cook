package com.wurmonline.client.renderer.gui;

/** Geometry transcribed from output/cottage-pie.html: 1280 x 716 kitchen body. */
final class CookLayout {
    final int x,y,w,h,bookX,bookY,bookW,potX,heatX,zoneW,upperBottom,bottom,selectorY;
    final int bannerY,bannerH;
    CookLayout(int x,int y,int w,int h) {
        this.x=x;this.y=y;this.w=w;this.h=h;
        bookX=x+sx(21);bookY=y+sy(78);bookW=sx(404);
        // Keep the 404 x 32 artwork proportional. Very small windows retain just the title.
        bannerH=sx(32)>=18?sx(32):0;
        bannerY=y+h-bannerH-4;
        potX=x+sx(449);heatX=x+w-sx(397);zoneW=sx(372);
        upperBottom=y+h-sy(363);bottom=y+h-sy(13);selectorY=y+sy(10);
    }
    int sx(int n) { return Math.round(n*w/1280f); }
    int sy(int n) { return Math.round(n*h/716f); }
    int takeY() { return Math.min(y+sy(660)-16,bannerY-4-32); }
    int upperHeight() { return upperBottom-selectorY; }
    int lowerHeight() { return bottom-upperBottom-8; }
}
