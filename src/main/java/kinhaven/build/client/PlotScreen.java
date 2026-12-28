package kinhaven.build.client;

import java.util.ArrayList;
import java.util.List;
import kinhaven.Tr;
import kinhaven.build.Design;
import kinhaven.build.PlotPayloads;
import kinhaven.build.PlotPayloads.Choice;
import kinhaven.build.PlotPayloads.Choices;
import kinhaven.build.PlotPayloads.Due;
import kinhaven.desk.client.DeskPage;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;

/** On the left what can be set somewhere, on the right what it takes, and what is planned already. */
public final class PlotScreen extends Screen {
    private static final int BACK=0xFF23262D,PANEL=0xF2101216,TEXT=0xFFE8E8E8,DIM=0xFFA8ACB4,GOOD=0xFF9BE28A,BAD=0xFFFF6B5E;
    public static final int TOP=28,HEAD=18,ROW=18,DUES=5;
    private static String chosen="";
    private final int village;private int first,waited,sure;private Button go;private final Button[] drops=new Button[DUES];
    public PlotScreen(int village){super(Tr.text(Tr.of("場所を決めて建てる")));this.village=village;}
    private Choices now(){return PlotClient.choices.village()==village?PlotClient.choices:Choices.NONE;}
    private Choice choice(){for(Choice c:now().all())if(c.design().equals(chosen))return c;return now().all().isEmpty()?null:now().all().getFirst();}
    @Override public boolean isPauseScreen(){return false;}
    @Override public void onClose(){minecraft.gui.setScreen(DeskPage.page(DeskPage.BUILDINGS));}
    private int mid(){return width/2;}
    private int bottom(){return height-30;}
    private int rows(){return Math.max(1,(bottom()-TOP-HEAD)/ROW);}
    private int dues(){return bottom()-DUES*17-2;}
    @Override protected void init(){
        PlotClient.ask(PlotPayloads.LIST,village,"",0);addRenderableWidget(Button.builder(Tr.text(Tr.of("もどる")),b->onClose()).bounds(width-54,4,50,20).build());
        go=addRenderableWidget(Button.builder(Tr.text(Tr.of("これの場所を決める")),b->{Choice c=choice();if(c==null)return;PlotClient.start(village,c.design());minecraft.gui.setScreen(null);}).bounds(mid()+8,dues()-36,width-mid()-16,20).build());
        for(int i=0;i<DUES;i++){int k=i;drops[i]=addRenderableWidget(Button.builder(Tr.text(Tr.of("やめる")),b->{if(k>=now().due().size())return;Due d=now().due().get(k);if(d.begun()&&sure!=d.number()){sure=d.number();buttons();return;}sure=0;PlotClient.ask(PlotPayloads.DROP,village,"",d.number());}).bounds(width-66,dues()+i*17,58,16).build());}buttons();
    }
    private void buttons(){go.active=choice()!=null;for(int i=0;i<DUES;i++){boolean is=i<now().due().size();drops[i].setVisible(is);if(is)drops[i].setMessage(Tr.text(sure==now().due().get(i).number()&&sure!=0?Tr.of("本当に"):Tr.of("やめる")));}}
    @Override public void tick(){if(++waited%20==0)PlotClient.ask(PlotPayloads.LIST,village,"",0);first=Math.clamp(first,0,Math.max(0,now().all().size()-rows()));buttons();}
    /** For tests. */
    public void choose(String design){chosen=design;buttons();}
    @Override public boolean mouseScrolled(double x,double y,double sideways,double up){first=Math.clamp(first-(int)Math.signum(up)*3,0,Math.max(0,now().all().size()-rows()));return true;}
    @Override public boolean mouseClicked(MouseButtonEvent e,boolean twice){int i=(int)Math.floor((e.y()-TOP-HEAD)/ROW);if(i>=0&&i<rows()&&e.x()>=4&&e.x()<mid()&&first+i<now().all().size()){choose(now().all().get(first+i).design());return true;}return super.mouseClicked(e,twice);}
    @Override public void extractBackground(GuiGraphicsExtractor g){g.fill(0,0,width,height,BACK);g.fill(4,TOP,mid(),bottom(),PANEL);g.fill(mid()+4,TOP,width-4,bottom(),PANEL);}
    private void right(GuiGraphicsExtractor g,String s,int x,int y,int color){g.text(font,Tr.show(s),x-font.width(Tr.show(s)),y,color);}
    @Override public void extractRenderState(GuiGraphicsExtractor g){
        Choices s=now();Choice at=choice();int m=mid();g.text(font,Tr.show(Tr.of("場所を決めて建てる")),10,10,TEXT);g.text(font,Tr.show(Tr.of("建物")),10,TOP+5,DIM);right(g,Tr.of("東西×南北×高さ"),m-8,TOP+5,DIM);
        for(int i=0;i<rows()&&first+i<s.all().size();i++){
            Choice c=s.all().get(first+i);int y=TOP+HEAD+i*ROW;if(c==at)g.fill(4,y,m,y+ROW,0x40FFFFFF);String size=c.w()+"×"+c.d()+"×"+c.high();right(g,size,m-8,y+5,DIM);g.text(font,font.plainSubstrByWidth(Tr.show(c.label()),m-26-font.width(size)),10,y+5,c.own()?GOOD:TEXT);
        }
        if(s.all().size()>rows()){int h=rows()*ROW,b=Math.max(8,h*rows()/s.all().size()),y=TOP+HEAD+(h-b)*first/Math.max(1,s.all().size()-rows());g.fill(m-3,y,m-1,y+b,0x80FFFFFF);}
        if(at!=null){int y=TOP+5;List<String> l=new ArrayList<>();l.add(at.label()+(at.beds()>0?Tr.of("  ベッド%s台",at.beds()):""));l.add(Tr.of("広さ 東西%s×南北%s、高さ%s (周りの通り道も入れて)。",at.w(),at.d(),at.high()));l.add(Tr.of("材料: %s",at.cost()));
            for(int i=0;i<l.size();i++)for(var t:font.split(Tr.text(l.get(i)),width-m-20)){if(y>dues()-48)break;g.text(font,t,m+10,y,i==0?TEXT:DIM);y+=11;}}
        g.text(font,Tr.show(s.due().isEmpty()?Tr.of("建てる予定: なし"):Tr.of("建てる予定 %s件 (上から順に)",s.due().size())),m+10,dues()-12,DIM);
        for(int i=0;i<DUES&&i<s.due().size();i++){Due d=s.due().get(i);g.text(font,font.plainSubstrByWidth((i+1)+". "+Tr.show(d.text()).replaceAll("[、,] *$",""),width-m-84),m+10,dues()+i*17+4,d.begun()?GOOD:TEXT);}
        if(!s.answer().isEmpty())g.text(font,font.plainSubstrByWidth(Tr.show(s.answer()),width-16),8,height-20,s.done()?GOOD:BAD);super.extractRenderState(g);
    }
}
