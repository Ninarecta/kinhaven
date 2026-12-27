package kinhaven.survey.client;

import kinhaven.survey.SurveyPayloads;
import kinhaven.survey.SurveyPayloads.Offer;
import kinhaven.work.Sites;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** What to make of the marked area. The world stays visible around it. */
public final class SurveyScreen extends Screen {
    private static final int PANEL=0xF2101216,TEXT=0xFFE8E8E8,DIM=0xFFA8ACB4,GOOD=0xFF9BE28A,BAD=0xFFFF6B5E;
    private static final int WIDE=340,HIGH=218;
    private Offer offer;private int[] pit,wood;private boolean done;private int sure;
    private Button way,deep,stones,ores,logs,dig,fell,area,keep,back,all;private EditBox name;private String typed="";private boolean house;private final List<Button> first=new java.util.ArrayList<>();
    SurveyScreen(Offer o){super(Component.literal("範囲"));offer=o;pit=o.pit().clone();wood=o.wood().clone();}
    void learn(Offer o){offer=o;buttons();}
    void finish(){done=true;onClose();}
    @Override public boolean isPauseScreen(){return false;}
    /** Leaving without a choice gives the corners up. */
    @Override public void removed(){if(!done)SurveyClient.ask(SurveyPayloads.CANCEL,false,new int[4]);super.removed();}
    private int left(){return (width-WIDE)/2;}
    private int top(){return (height-HIGH)/2;}
    private Button add(int x,int y,int w,Runnable r){return addRenderableWidget(Button.builder(Component.empty(),b->{r.run();buttons();}).bounds(left()+x,top()+y,w,19).build());}
    private static int next(List<Integer> of,int now){return of.get((of.indexOf(now)+1)%of.size());}
    private void check(){sure=0;SurveyClient.ask(SurveyPayloads.CHECK,false,pit);}
    private void begin(boolean w,boolean has){int k=w?2:1;if(has&&sure!=k){sure=k;return;}sure=0;SurveyClient.ask(SurveyPayloads.BEGIN,w,w?wood:pit);}
    @Override protected void init(){
        int half=WIDE/2,w=half-14;
        way=add(8,74,w,()->{boolean on=pit[0]!=Sites.TUNNEL;pit[0]=on?Sites.TUNNEL:0;pit[1]=on?48:Sites.DEPTHS.stream().filter(d->d<=16&&d<=Sites.deepest(offer.wx(),offer.wz())).max(Integer::compare).orElse(8);check();});
        deep=add(8,95,w,()->{pit[1]=pit[0]==Sites.TUNNEL?next(Sites.TUNNELS,pit[1]):next(Sites.DEPTHS.stream().filter(d->d<=Sites.deepest(offer.wx(),offer.wz())).toList(),pit[1]);check();});stones=add(8,116,w,()->pit[2]=next(Sites.STONE_GOALS,pit[2]));ores=add(8,137,w,()->{pit[3]=1-pit[3];});dig=add(8,158,w,()->begin(false,offer.hasPit()));
        logs=add(half+6,116,w,()->wood[2]=next(Sites.LOG_GOALS,wood[2]));fell=add(half+6,158,w,()->begin(true,offer.hasWood()));
        area=add(8,179,w,()->SurveyClient.ask(SurveyPayloads.AREA,false,pit));all=add(half+6,179,w,()->house=true);first.clear();first.addAll(List.of(way,deep,stones,ores,logs,dig,fell,area,all));
        name=addRenderableWidget(new EditBox(font,left()+60,top()+137,WIDE-68,19,Component.literal("名前")));name.setMaxLength(16);name.setValue(typed);name.setResponder(s->typed=s);
        keep=add(8,179,w,()->SurveyClient.house(typed,pit));back=add(half+6,179,w,()->house=false);
        addRenderableWidget(Button.builder(Component.literal("選び直す"),b->onClose()).bounds(left()+WIDE-74,top()+4,70,18).build());buttons();
    }
    public static String depth(int n){return n>=Sites.ENDLESS?"深さ: 一番下まで":"深さ: "+n;}
    private static String goal(int n){return n>=Sites.ENDLESS?"入るだけ":n+"個まで";}
    private void buttons(){
        if(back==null)return;for(Button b:first)b.setVisible(!house);name.setVisible(house);keep.setVisible(house);back.setVisible(house);all.setMessage(Component.literal("建ててある家を登録する"));keep.setMessage(Component.literal("この家を登録する"));keep.active=offer.houseWhy().isEmpty();back.setMessage(Component.literal("もどる"));area.setMessage(Component.literal(offer.areaWhy().isEmpty()?"家などを建ててよい範囲にする":offer.areaWhy()));area.active=offer.areaWhy().isEmpty();boolean galleries=pit[0]==Sites.TUNNEL;way.setMessage(Component.literal(galleries?"掘り方: 坑道":"掘り方: 露天掘り"));ores.active=!galleries;deep.setMessage(Component.literal(depth(pit[1])));stones.setMessage(Component.literal("丸石: "+goal(pit[2])));ores.setMessage(Component.literal(galleries||pit[3]!=0?"鉱石: 全部":"鉱石: 銅・鉄・石炭"));logs.setMessage(Component.literal("原木: "+goal(wood[2])));
        dig.setMessage(Component.literal(sure==1?"今の採掘場をやめて移す":offer.hasPit()?"採掘場をここへ移す":"採掘場にする"));fell.setMessage(Component.literal(sure==2?"今の伐採場をやめて移す":offer.hasWood()?"伐採場をここへ移す":"伐採場にする"));dig.active=offer.pitWhy().isEmpty();fell.active=offer.woodWhy().isEmpty();
    }
    @Override public void extractBackground(GuiGraphicsExtractor g){}
    private void lines(GuiGraphicsExtractor g,String s,int x,int y,int color){for(var l:font.split(Component.literal(s),WIDE/2-16)){if(y>top()+68)break;g.text(font,l,x,y,color);y+=10;}}
    @Override public void extractRenderState(GuiGraphicsExtractor g){
        int x=left(),y=top(),half=x+WIDE/2;g.fill(x,y,x+WIDE,y+HIGH,PANEL);
        if(house){
            g.text(font,"建ててある家を登録",x+8,y+9,TEXT);boolean good=offer.houseWhy().isEmpty();int at=y+28;for(var l:font.split(Component.literal(good?offer.house():offer.houseWhy()),WIDE-16)){if(at>y+122)break;g.text(font,l,x+8,at,good?GOOD:BAD);at+=10;}
            g.text(font,"名前",x+8,y+143,TEXT);g.text(font,font.plainSubstrByWidth("同じ家を、大工が倉庫の材料で建てます。箱の中身は写しません。",WIDE-16),x+8,y+163,DIM);if(!offer.answer().isEmpty())g.text(font,font.plainSubstrByWidth(offer.answer(),WIDE-16),x+8,y+HIGH-13,BAD);super.extractRenderState(g);return;
        }
        g.text(font,offer.wx()+"×"+offer.wz()+" の範囲を何にしますか",x+8,y+9,TEXT);g.fill(half,y+28,half+1,y+176,0xFF3A3F48);
        g.text(font,"採掘場",x+8,y+28,TEXT);lines(g,offer.pitWhy().isEmpty()?pit[0]==Sites.TUNNEL?"階段で下り、支柱や足場を作りながら横へ掘ります。":"上から四角く掘ります。":offer.pitWhy(),x+8,y+40,offer.pitWhy().isEmpty()?GOOD:BAD);
        g.text(font,"伐採場",half+8,y+28,TEXT);lines(g,offer.woodWhy().isEmpty()?offer.trees()>0?"今ある木は"+offer.trees()+"本です。切った後に植え直します。":"今は木がありません。苗木を植えておくと、育ってから切ります。":offer.woodWhy(),half+8,y+40,offer.woodWhy().isEmpty()?offer.trees()>0?GOOD:DIM:BAD);
        if(!offer.answer().isEmpty())g.text(font,font.plainSubstrByWidth(offer.answer(),WIDE-16),x+8,y+HIGH-13,BAD);super.extractRenderState(g);
    }
}
