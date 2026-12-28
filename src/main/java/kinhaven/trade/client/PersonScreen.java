package kinhaven.trade.client;

import kinhaven.Tr;
import kinhaven.trade.TradePayloads.Person;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/** Who goes with the caravan. */
public final class PersonScreen extends Screen {
    private static final int BACK=0xFF23262D,PANEL=0xF2101216,TEXT=0xFFE8E8E8,DIM=0xFFA8ACB4,GOOD=0xFF9BE28A,BAD=0xFFFF6B5E;
    public static final int ROW=18,TOP=34;
    private final TradeScreen from;private int first,waited;
    public PersonScreen(TradeScreen from){super(Tr.text(Tr.of("行く人を選ぶ")));this.from=from;}
    private List<Person> people(){return TradeClient.state.people();}
    private int shown(){return Math.max(1,(height-32-TOP)/ROW);}
    @Override public boolean isPauseScreen(){return false;}
    @Override public void onClose(){minecraft.gui.setScreen(from);}
    @Override protected void init(){addRenderableWidget(Button.builder(Tr.text(Tr.of("もどる")),b->onClose()).bounds(width-66,height-24,62,20).build());}
    @Override public void tick(){if(++waited%20==0)TradeClient.look(TradeClient.state.to());}
    @Override public boolean mouseScrolled(double x,double y,double sideways,double up){first=Math.clamp(first-(int)Math.signum(up),0,Math.max(0,people().size()-shown()));return true;}
    @Override public boolean mouseClicked(MouseButtonEvent e,boolean twice){
        int i=(int)Math.floor((e.y()-TOP)/ROW);if(i>=0&&i<shown()&&first+i<people().size()&&e.x()>=4&&e.x()<width-4){Person p=people().get(first+i);if(p.why().isEmpty()){from.choose(p.id());onClose();}return true;}return super.mouseClicked(e,twice);
    }
    @Override public void extractBackground(GuiGraphicsExtractor g){g.fill(0,0,width,height,BACK);}
    @Override public void extractRenderState(GuiGraphicsExtractor g){
        g.text(font,Tr.show(Tr.of("隊商と一緒に行く人を選んでください")),8,6,0xFFFFFFFF);int a=width*36/100,b=width*47/100,c=width*58/100,d=width*70/100;
        g.text(font,Tr.show(Tr.of("名前")),12,TOP-12,DIM);g.text(font,Tr.show(Tr.of("農業##見出し")),a,TOP-12,DIM);g.text(font,Tr.show(Tr.of("速さ")),b,TOP-12,DIM);g.text(font,Tr.show(Tr.of("満腹")),c,TOP-12,DIM);g.text(font,Tr.show(Tr.of("今")),d,TOP-12,DIM);g.fill(4,TOP-2,width-4,TOP+shown()*ROW,PANEL);
        if(people().isEmpty())g.text(font,Tr.show(Tr.of("住民がいません。")),12,TOP+5,DIM);
        for(int i=0;i<shown()&&first+i<people().size();i++){
            Person p=people().get(first+i);int y=TOP+i*ROW+5;boolean can=p.why().isEmpty();int color=can?TEXT:DIM;g.text(font,font.plainSubstrByWidth(Tr.show(p.name()),a-18),12,y,color);g.text(font,Integer.toString(p.farming()),a,y,color);g.text(font,Tr.show(p.pace()+"%"),b,y,can&&p.pace()>100?GOOD:color);g.text(font,Integer.toString(p.fullness()),c,y,color);
            g.text(font,font.plainSubstrByWidth(Tr.show(can?p.doing():p.why()),width-d-10),d,y,can?DIM:BAD);
        }
        g.text(font,Tr.show(Tr.of("出かけている間は村で働けません。農業の低い人が向いています。")),8,height-18,DIM);super.extractRenderState(g);
    }
}
