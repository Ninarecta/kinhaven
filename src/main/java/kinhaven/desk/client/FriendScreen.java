package kinhaven.desk.client;

import kinhaven.Tr;
import kinhaven.desk.DeskPayloads;
import kinhaven.desk.DeskPayloads.Friend;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Who else may change this village. Only its owner sees it. */
public final class FriendScreen extends Screen {
    private static final int BACK=0xFF23262D,PANEL=0xF2101216,TEXT=0xFFE8E8E8,DIM=0xFFA8ACB4,GOOD=0xFF9BE28A,BAD=0xFFFF6B5E,TOP=28,ROW=22;
    private Button[] choices=new Button[0];private int first,waited;
    public FriendScreen(){super(Tr.text(Tr.of("手伝う人")));}
    @Override public boolean isPauseScreen(){return false;}
    private static List<Friend> all(){return DeskClient.state.friends();}
    private int rows(){return Math.max(1,(height-34-TOP-32)/ROW);}
    @Override protected void init(){
        addRenderableWidget(Button.builder(Tr.text(Tr.of("もどる")),b->onClose()).bounds(width-54,4,50,20).build());
        choices=new Button[rows()];for(int i=0;i<choices.length;i++){int k=i;choices[i]=addRenderableWidget(Button.builder(Component.empty(),b->{if(first+k<all().size()){Friend f=all().get(first+k);DeskClient.help(f.id(),!f.helps());}}).bounds(width-116,TOP+28+i*ROW,104,19).build());}buttons();
    }
    private void buttons(){for(int i=0;i<choices.length;i++){Friend f=first+i<all().size()?all().get(first+i):null;choices[i].setVisible(f!=null);if(f!=null)choices[i].setMessage(Tr.text(f.helps()?Tr.of("手伝いをやめる"):Tr.of("手伝ってもらう")));}}
    @Override public void tick(){if(++waited%20==0)DeskClient.ask(DeskPayloads.LOOK,false,new int[0]);first=Math.clamp(first,0,Math.max(0,all().size()-rows()));buttons();}
    @Override public boolean mouseScrolled(double x,double y,double sideways,double up){first=Math.clamp(first-(int)Math.signum(up),0,Math.max(0,all().size()-rows()));buttons();return true;}
    @Override public void onClose(){minecraft.gui.setScreen(DeskPage.page(DeskPage.SETTINGS));}
    @Override public void extractBackground(GuiGraphicsExtractor g){g.fill(0,0,width,height,BACK);}
    @Override public void extractRenderState(GuiGraphicsExtractor g){
        g.fill(4,TOP,width-4,height-30,PANEL);g.text(font,Tr.show(Tr.of("手伝う人")),10,10,TEXT);g.text(font,font.plainSubstrByWidth(Tr.show(Tr.of("手伝う人は、担当、建築、生産、交易、倉庫、研究を、あなたと同じように決められます。")),width-24),12,TOP+8,DIM);
        for(int i=0;i<rows()&&first+i<all().size();i++){Friend f=all().get(first+i);int y=TOP+33+i*ROW;g.text(font,Tr.show(f.name()),12,y,f.helps()?GOOD:TEXT);if(!f.here())g.text(font,Tr.show(Tr.of("今はいません")),12+font.width(Tr.show(f.name()))+10,y,DIM);}
        var s=DeskClient.state;if(!s.answer().isEmpty()){var l=font.split(Tr.text(s.answer()),width-16);for(int i=0;i<Math.min(2,l.size());i++)g.text(font,l.get(i),8,height-24+i*11,s.done()?GOOD:BAD);}super.extractRenderState(g);
    }
}
