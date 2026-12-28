package kinhaven.desk.client;

import kinhaven.Tr;
import kinhaven.desk.DeskPayloads;
import kinhaven.desk.DeskPayloads.Need;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/** What the building which is planned is made of, and two ways to get what is lacking. */
public final class NeedScreen extends Screen {
    private static final int BACK=0xFF23262D,PANEL=0xF2101216,TEXT=0xFFE8E8E8,DIM=0xFFA8ACB4,GOOD=0xFF9BE28A,BAD=0xFFFF6B5E,GOLD=0xFFFFD34D,TOP=28,ROW=18;
    private Button[] buys=new Button[0];private Button dig;private int first,waited;
    public NeedScreen(){super(Tr.text(Tr.of("材料の一覧")));}
    @Override public boolean isPauseScreen(){return false;}
    private DeskPayloads.State state(){return DeskClient.state;}
    private List<Need> needs(){return state().growth().needs();}
    private int rows(){return Math.max(1,(height-34-TOP-16)/ROW);}
    private static Item item(Need n){Identifier id=Identifier.tryParse(n.item());return id==null?null:BuiltInRegistries.ITEM.getOptional(id).orElse(null);}
    @Override protected void init(){
        dig=addRenderableWidget(Button.builder(Component.empty(),b->DeskClient.ask(DeskPayloads.DIG,false,new int[0])).bounds(4,4,Math.min(230,width-62),20).build());addRenderableWidget(Button.builder(Tr.text(Tr.of("もどる")),b->onClose()).bounds(width-54,4,50,20).build());
        buys=new Button[rows()];for(int i=0;i<buys.length;i++){int k=i;buys[i]=addRenderableWidget(Button.builder(Tr.text(Tr.of("買いに行く")),b->{if(first+k<needs().size()){Item x=item(needs().get(first+k));if(x!=null)DeskClient.ask(DeskPayloads.BUY,false,new int[]{BuiltInRegistries.ITEM.getId(x)});}}).bounds(width-74,TOP+15+i*ROW,66,16).build());}buttons();
    }
    private void buttons(){
        boolean mine=state().mine();dig.active=mine&&!needs().isEmpty();dig.setMessage(Tr.text(state().growth().dig()?Tr.of("多めに切る、掘る: している"):Tr.of("足りない分を、多めに切る、掘る")));
        for(int i=0;i<buys.length;i++){Need n=first+i<needs().size()?needs().get(first+i):null;buys[i].setVisible(n!=null&&n.lack()>0);buys[i].active=mine&&n!=null&&n.price()>0&&n.lack()>n.coming();}
    }
    @Override public void tick(){if(++waited%20==0)DeskClient.ask(DeskPayloads.LOOK,false,new int[0]);first=Math.clamp(first,0,Math.max(0,needs().size()-rows()));buttons();}
    @Override public boolean mouseScrolled(double x,double y,double sideways,double up){first=Math.clamp(first-(int)Math.signum(up)*2,0,Math.max(0,needs().size()-rows()));buttons();return true;}
    @Override public void onClose(){minecraft.gui.setScreen(DeskPage.page(DeskPage.BUILDINGS));}
    @Override public void extractBackground(GuiGraphicsExtractor g){g.fill(0,0,width,height,BACK);}
    private void right(GuiGraphicsExtractor g,String s,int x,int y,int color){g.text(font,Tr.show(s),x-font.width(Tr.show(s)),y,color);}
    @Override public void extractRenderState(GuiGraphicsExtractor g){
        g.fill(4,TOP,width-4,height-30,PANEL);int need=width*46/100,lack=width*58/100;g.text(font,Tr.show(Tr.of("材料")),12,TOP+4,DIM);right(g,Tr.of("これから要る"),need,TOP+4,DIM);right(g,Tr.of("足りない"),lack,TOP+4,DIM);
        if(needs().isEmpty())g.text(font,Tr.show(Tr.of("今は、材料を数える建物がありません。")),12,TOP+22,GOLD);
        for(int i=0;i<rows()&&first+i<needs().size();i++){
            Need n=needs().get(first+i);Item x=item(n);if(x==null)continue;int y=TOP+15+i*ROW;ItemStack s=new ItemStack(x);g.fakeItem(s,10,y);right(g,Integer.toString(n.need()),need,y+4,TEXT);g.text(font,font.plainSubstrByWidth(Tr.show(s.getHoverName().getString()),need-font.width(Integer.toString(n.need()))-38),30,y+4,TEXT);
            right(g,n.lack()==0?Tr.of("なし"):Integer.toString(n.lack()),lack,y+4,n.lack()==0?GOOD:BAD);
            String t=n.lack()==0?"":n.coming()>0?Tr.of("隊商が%s個",n.coming()):n.made()?Tr.of("村で作る"):n.price()>0?Tr.of("1個 %sコイン",n.price()):Tr.of("売る村がない");g.text(font,font.plainSubstrByWidth(Tr.show(t),width-82-lack),lack+8,y+4,n.coming()>0||n.made()?GOLD:DIM);
        }
        String a=state().answer();if(!a.isEmpty()){var l=font.split(Tr.text(a),width-16);for(int i=0;i<Math.min(2,l.size());i++)g.text(font,l.get(i),8,height-24+i*11,state().done()?GOOD:BAD);}super.extractRenderState(g);
    }
}
