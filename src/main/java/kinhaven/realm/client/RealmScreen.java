package kinhaven.realm.client;

import kinhaven.Tr;
import kinhaven.map.client.MapScreen;
import kinhaven.realm.RealmPayloads;
import kinhaven.realm.RealmPayloads.Row;
import kinhaven.realm.RealmPayloads.State;
import kinhaven.realm.Realms;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/** All realms, what they think of the player, and what the player may do about it. */
public final class RealmScreen extends Screen {
    private static final int BACK=0xFF23262D,PANEL=0xF2101216,TEXT=0xFFE8E8E8,DIM=0xFFA8ACB4,GOOD=0xFF9BE28A,BAD=0xFFFF6B5E,ROW=18,TOP=20;
    private int chosen=-1,waited;private boolean sure;private final Button[] acts=new Button[5];
    public RealmScreen(){super(Tr.text(Tr.of("国")));RealmClient.quiet();}
    public void choose(int id){chosen=id;sure=false;}
    private State state(){return RealmClient.state;}
    private int split(){return width*45/100;}
    private int listBottom(){return Math.min(height-80,TOP+16+Math.max(6,state().rows().size())*ROW+4);}
    @Override public boolean isPauseScreen(){return false;}
    @Override protected void init(){
        int x=split()+10,w=(width-x-14)/2;String[] names={"",Tr.of("同盟を申し込む"),Tr.of("宣戦する"),Tr.of("やめる"),Tr.of("持ち物を贈る")};
        for(int i=1;i<5;i++){int what=i;acts[i]=addRenderableWidget(Button.builder(Tr.text(names[i]),b->act(what)).bounds(x+(i-1)%2*(w+4),TOP+74+(i-1)/2*22,w,20).build());}
        addRenderableWidget(Button.builder(Tr.text(Tr.of("地図へ")),b->minecraft.gui.setScreen(new MapScreen())).bounds(width-66,height-24,62,20).build());RealmClient.ask(RealmPayloads.LOOK,-1);
    }
    /** War is asked for twice. */
    private void act(int what){if(what==RealmPayloads.WAR&&!sure){sure=true;return;}sure=false;RealmClient.ask(what,chosen);}
    @Override public void tick(){
        if(++waited%40==0)RealmClient.ask(RealmPayloads.LOOK,-1);Row r=state().row(chosen);boolean on=r!=null&&state().me()>=0&&r.bond()>=0&&!r.temper().equals(Tr.of("プレイヤー"));int b=on?r.bond():-1;
        acts[1].active=on&&b==Realms.Bond.PEACE.ordinal()||on&&b==Realms.Bond.TRUCE.ordinal();acts[2].active=on&&b!=Realms.Bond.WAR.ordinal()&&b!=Realms.Bond.TRUCE.ordinal();
        acts[3].active=on&&(b==Realms.Bond.WAR.ordinal()||b==Realms.Bond.ALLIANCE.ordinal());acts[3].setMessage(Tr.text(b==Realms.Bond.ALLIANCE.ordinal()?Tr.of("同盟をやめる"):Tr.of("休戦を申し込む")));acts[2].setMessage(Tr.text(sure?Tr.of("本当に宣戦する"):Tr.of("宣戦する")));acts[4].active=on&&r.gift();
    }
    @Override public boolean mouseClicked(MouseButtonEvent e,boolean twice){
        int i=(int)((e.y()-TOP-16)/ROW);if(e.x()>=4&&e.x()<split()&&e.y()>=TOP+16&&e.y()<listBottom()&&i<state().rows().size()){choose(state().rows().get(i).id());return true;}return super.mouseClicked(e,twice);
    }
    private String names(int mask){List<String> l=new ArrayList<>();for(Row r:state().rows())if((mask>>r.id()&1)!=0)l.add(r.name());return l.isEmpty()?Tr.of("なし"):Tr.list(l);}
    private static int color(int bond){return bond==Realms.Bond.ALLIANCE.ordinal()?GOOD:bond==Realms.Bond.WAR.ordinal()?BAD:DIM;}
    @Override public void extractBackground(GuiGraphicsExtractor g){g.fill(0,0,width,height,BACK);}
    @Override public void extractRenderState(GuiGraphicsExtractor g){
        State s=state();g.text(font,Tr.show(Tr.of("国どうしの関係")),8,6,0xFFFFFFFF);if(s.rows().isEmpty()){g.text(font,Tr.show(Tr.of("国はまだありません。/colony realm on で始められます。")),8,30,DIM);super.extractRenderState(g);return;}
        String time=Tr.of("%s期  次の期まで %s秒",s.turn(),s.seconds());g.text(font,Tr.show(time),width-8-font.width(Tr.show(time)),6,DIM);int mid=split(),bottom=listBottom();
        g.fill(4,TOP,mid,bottom,PANEL);g.text(font,Tr.show(Tr.of("国")),26,TOP+5,DIM);g.text(font,Tr.show(Tr.of("村##数")),mid-104,TOP+5,DIM);g.text(font,Tr.show(Tr.of("力")),mid-78,TOP+5,DIM);g.text(font,Tr.show(Tr.of("関係")),mid-46,TOP+5,DIM);
        for(int i=0;i<s.rows().size();i++){
            Row r=s.rows().get(i);int y=TOP+16+i*ROW;if(r.id()==chosen)g.fill(4,y,mid,y+ROW,0x40FFFFFF);g.fill(10,y+4,20,y+14,0xFF000000|r.color());g.text(font,font.plainSubstrByWidth(Tr.show(r.name()),mid-136),26,y+5,TEXT);
            g.text(font,Integer.toString(r.villages()),mid-104,y+5,TEXT);g.text(font,Integer.toString(r.power()),mid-78,y+5,TEXT);g.text(font,Tr.show(r.id()==s.me()?Tr.of("自分"):r.bond()<0?"-":Realms.Bond.values()[r.bond()].label),mid-46,y+5,r.bond()<0?DIM:color(r.bond()));
        }
        Row r=s.row(chosen);int x=mid+10;g.fill(mid+4,TOP,width-4,bottom,PANEL);
        if(r==null)g.text(font,Tr.show(Tr.of("国を選んでください。")),x,TOP+8,DIM);else{
            g.text(font,Tr.show(r.name()),x,TOP+6,0xFFFFFFFF);g.text(font,Tr.show(r.temper()),x+font.width(Tr.show(r.name()))+8,TOP+6,DIM);int at=TOP+20;
            if(r.bond()>=0){g.text(font,Tr.show(Tr.of("友好度 %s",r.opinion())),x,at,TEXT);int from=x+Math.max(70,font.width(Tr.show(Tr.of("友好度 %s",r.opinion())))+8),w=Math.max(20,width-from-14),zero=from+w/2,to=zero+w/2*r.opinion()/100;g.fill(from,at+1,from+w,at+7,0x30FFFFFF);g.fill(Math.min(zero,to),at+1,Math.max(zero,to),at+7,r.opinion()<0?BAD:GOOD);g.fill(zero,at-1,zero+1,at+9,TEXT);}
            else g.text(font,Tr.show(r.id()==s.me()?Tr.of("あなたの国です。"):Tr.of("村コアを置くと、外交ができます。")),x,at,DIM);
            at+=14;for(var l:font.split(Tr.text(Tr.of("同盟: %s",names(r.allies()))),width-x-10)){g.text(font,l,x,at,TEXT);at+=10;}for(var l:font.split(Tr.text(Tr.of("戦争: %s",names(r.foes()))),width-x-10)){if(at>TOP+64)break;g.text(font,l,x,at,r.foes()==0?TEXT:BAD);at+=10;}
        }
        g.fill(4,bottom+4,width-4,height-28,PANEL);int at=bottom+8;for(String l:s.chronicle()){if(at>height-39)break;g.text(font,font.plainSubstrByWidth(Tr.show(l),width-20),10,at,at==bottom+8?TEXT:DIM);at+=11;}
        if(!s.answer().isEmpty())g.text(font,font.plainSubstrByWidth(Tr.show(s.answer()),width-80),8,height-18,s.done()?GOOD:BAD);super.extractRenderState(g);
    }
}
