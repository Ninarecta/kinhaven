package kinhaven.desk.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/** A button which is no more than its words, a small picture and a thin dark band behind them, so that what lies under it can be seen. */
final class Plate extends Button {
    private static final Identifier ICONS=Identifier.fromNamespaceAndPath("kinhaven","textures/gui/desk_icons.png");private static final int KINDS=10;
    static final int HEIGHT=15,BAND=0x9E101216,LIT=0xE02E4A6B;
    /** Which picture, or -1. */
    int icon=-1;/** A triangle: 1 down, 2 left, 3 right. */ int arrow;int color=0xFFE8E8E8,back=BAND;/** Only the picture, unless the mouse is on it or it is chosen. */ boolean small;boolean chosen;
    Plate(int x,int y,int w,int h,Component text,OnPress press){super(x,y,w,h,text,press,DEFAULT_NARRATION);}
    Plate icon(int i){icon=i;return this;}
    Plate arrow(int a){arrow=a;return this;}
    Plate color(int c){color=c;return this;}
    static void icon(GuiGraphicsExtractor g,int i,int x,int y){g.blit(ICONS,x,y,x+10,y+10,i/(float)KINDS,(i+1)/(float)KINDS,0,1);}
    /** How wide it has to be for its words. */
    static int wide(String shown,boolean icon,boolean arrow){return Minecraft.getInstance().font.width(shown)+8+(icon?13:0)+(arrow?11:0);}
    @Override protected void extractContents(GuiGraphicsExtractor g){
        var font=Minecraft.getInstance().font;int x=getX(),y=getY(),w=getWidth(),h=getHeight();g.fill(x,y,x+w,y+h,chosen||active&&isHighlighted()?LIT:back);int at=x+4,mid=y+(h-8)/2,end=x+w-3;
        if(icon>=0){icon(g,icon,small?x+(w-10)/2:at,y+(h-10)/2);at+=13;}if(small)return;
        int ink=active||chosen?color:0xFF7C828C;if(arrow==2){for(int i=0;i<4;i++)g.fill(at+i,y+h/2-i,at+i+1,y+h/2+i+1,ink);at+=8;}
        if(arrow==1)for(int i=0;i<4;i++)g.fill(end-9+i,y+h/2-2+i,end-2-i,y+h/2-1+i,ink);if(arrow==3)for(int i=0;i<4;i++)g.fill(end-5+i,y+h/2-3+i,end-4+i,y+h/2+4-i,ink);if((arrow&1)==1)end-=10;
        g.text(font,font.plainSubstrByWidth(getMessage().getString(),end-at+1),at,mid,ink);
    }
}
