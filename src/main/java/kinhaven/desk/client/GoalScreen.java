package kinhaven.desk.client;

import kinhaven.Tr;
import kinhaven.desk.DeskPayloads;
import kinhaven.desk.DeskPayloads.Remote;
import kinhaven.map.client.MapClient;
import kinhaven.map.client.MapScreen;
import kinhaven.trade.TradeKeeper;
import kinhaven.trade.TradePayloads;
import kinhaven.trade.client.TradeClient;
import kinhaven.trade.client.TradeScreen;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.input.MouseButtonEvent;

/** On the left where caravans can go, on the right those which are on their way. */
public final class GoalScreen extends DeskPage {
    public static final int HEAD=18,ROW=18;private static final int TRIP=33;
    private Button gems;private final List<Button> stops=new ArrayList<>();private int first,firstTrip;
    GoalScreen(){super(TRADE,Tr.of("交易"));}
    /** Other villages of the player, and then the remote ones. */
    private List<Remote> goals(){
        List<Remote> all=new ArrayList<>();var towns=state().more().towns();var here=towns.stream().filter(t->t.id()==state().village()).findFirst().orElse(null);if(here!=null&&mine())for(var t:towns)if(t!=here&&t.same())all.add(new Remote(TradePayloads.to(t.id()),t.x(),t.z(),(int)Math.hypot(t.x()-(double)here.x(),t.z()-(double)here.z())));all.addAll(state().remotes());return all;
    }
    private int mid(){return width*54/100;}
    private int rows(){return Math.max(1,(bottom()-TOP-HEAD-24)/ROW);}
    private int trips(){return Math.max(1,(bottom()-TOP-HEAD-24)/TRIP);}
    private static List<TradePayloads.Row> out(){return TradeClient.state.village()==state().village()?TradeClient.state.trips():List.of();}
    @Override void build(){
        TradeClient.village=state().village();TradeClient.look(-1);button(Tr.of("地図で選ぶ"),8,bottom()-22,mid()-12,19,()->minecraft.gui.setScreen(new MapScreen()));gems=button("",mid()+8,bottom()-22,width-mid()-16,19,()->DeskClient.ask(DeskPayloads.GEMS,false,new int[0]));stops.clear();
        for(int i=0;i<trips();i++){int k=i;stops.add(button(Tr.of("やめる"),width-46,TOP+HEAD+i*TRIP,38,14,()->{if(firstTrip+k<out().size())TradeClient.ask(new TradePayloads.Ask(TradePayloads.STOP,-1,"",0,"",0,false,out().get(firstTrip+k).id(),null,0,List.of(),TradeClient.village,0));}));}
    }
    @Override void buttons(){
        if(gems==null)return;if(waited%20==10)TradeClient.look(-1);long n=state().more().gems();gems.setVisible(mine());gems.active=n>0;gems.setMessage(Tr.text(n>0?Tr.of("手のエメラルドを売る (%s)",TradeKeeper.coins(n)):Tr.of("エメラルドを手に持つと売れます")));
        for(int i=0;i<stops.size();i++){int k=firstTrip+i;stops.get(i).setVisible(mine()&&k<out().size()&&out().get(k).repeat());}
    }
    @Override public boolean mouseScrolled(double x,double y,double sideways,double up){int d=-(int)Math.signum(up);if(x<mid())first=Math.clamp(first+d,0,Math.max(0,goals().size()-rows()));else{firstTrip=Math.clamp(firstTrip+d,0,Math.max(0,out().size()-trips()));buttons();}return true;}
    @Override public boolean mouseClicked(MouseButtonEvent e,boolean twice){int i=(int)Math.floor((e.y()-TOP-HEAD)/ROW);if(i>=0&&i<rows()&&first+i<goals().size()&&e.x()>=4&&e.x()<mid()){click();minecraft.gui.setScreen(new TradeScreen(goals().get(first+i).id(),state().village()));return true;}return super.mouseClicked(e,twice);}
    @Override public void extractRenderState(GuiGraphicsExtractor g){
        int m=mid(),mx=(int)minecraft.mouseHandler.getScaledXPos(minecraft.getWindow()),my=(int)minecraft.mouseHandler.getScaledYPos(minecraft.getWindow());g.fill(4,TOP,m,bottom(),PANEL);g.fill(m+4,TOP,width-4,bottom(),PANEL);head(g,Tr.of("金庫の残高 %sコイン",String.format(Locale.ROOT,"%,d",state().sight().coins())),GOLD);
        var l=goals();first=Math.clamp(first,0,Math.max(0,l.size()-rows()));g.text(font,Tr.show(Tr.of("行き先 (近い順)")),10,TOP+6,TEXT);if(l.isEmpty())g.text(font,cut(Tr.of("取り引きできる村がありません。"),m-18),10,TOP+HEAD+5,DIM);
        for(int i=0;i<rows()&&first+i<l.size();i++){Remote r=l.get(first+i);int own=TradePayloads.own(r.id()),y=TOP+HEAD+i*ROW;boolean over=mx>=4&&mx<m&&my>=y&&my<y+ROW;g.fill(8,y,m-6,y+ROW-2,over?0xFF2E4A6B:0x20FFFFFF);String far=Tr.of("%sブロック",r.far()),go=Tr.of("選ぶ");right(g,go,m-10,y+4,over?TEXT:NEW);right(g,far,m-16-wide(go),y+4,DIM);g.text(font,cut(own!=0?Tr.of("自分の村 #%s",own):MapClient.village(r.id()),m-34-wide(go)-wide(far)),13,y+4,own!=0?GOLD:TEXT);}
        bar(g,m,TOP+HEAD,rows()*ROW,first,rows(),l.size());var t=out();firstTrip=Math.clamp(firstTrip,0,Math.max(0,t.size()-trips()));g.text(font,Tr.show(Tr.of("出ている隊商 %s/%s",t.size(),TradeClient.state.most())),m+10,TOP+6,TEXT);if(t.isEmpty())g.text(font,cut(Tr.of("今はいません。"),width-m-18),m+10,TOP+HEAD+5,DIM);
        for(int i=0;i<trips()&&firstTrip+i<t.size();i++){var r=t.get(firstTrip+i);int y=TOP+HEAD+3+i*TRIP,w=width-m-18-(r.repeat()?40:0);boolean road=r.stage()<2;g.text(font,cut(r.to()<0?Tr.of("自分の村 #%s",-r.to()):MapClient.village(r.to()),w),m+10,y,TEXT);g.text(font,cut(road?Tr.of("%s あと%s秒",r.text(),TradeClient.left(r)):r.text(),width-m-18),m+10,y+10,road?GOLD:DIM);g.text(font,cut(r.goods()+(r.who().isEmpty()?"":"  "+Tr.of("行く人: %s",r.who())),width-m-18),m+10,y+20,DIM);}
        bar(g,width-4,TOP+HEAD,trips()*TRIP,firstTrip,trips(),t.size());foot(g,Tr.of("行き先を選ぶと、売り買いする品と、行く人を決められます。"));super.extractRenderState(g);
    }
}
