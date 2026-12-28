package kinhaven.trade.client;

import kinhaven.Tr;
import kinhaven.npc.StallPayloads;
import kinhaven.npc.StallPayloads.Ask;
import kinhaven.npc.StallPayloads.Row;
import kinhaven.npc.StallPayloads.View;
import kinhaven.work.Goods;
import java.util.List;
import java.util.Locale;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/** Buying and selling with a merchant who stands there. On the left what the merchant sells, on the right what it buys. */
public final class StallScreen extends Screen {
    private static final int BACK=0xFF23262D,PANEL=0xF2101216,TEXT=0xFFE8E8E8,DIM=0xFFA8ACB4,GOOD=0xFF9BE28A,BAD=0xFFFF6B5E,GOLD=0xFFFFD34D;
    public static final int ROW=17,TOP=30,HEAD=16;
    private static final int[] STEPS={-16,-1,1,16};
    private View view;private String chosen="";private boolean buys;private int count=1,waited;private final int[] first=new int[2];private final Button[] steps=new Button[STEPS.length];private Button all,deal;
    public StallScreen(View v){super(Tr.text(v.title()));view=v;}
    public static void hear(net.minecraft.client.Minecraft m,View v){
        if(m.gui.screen() instanceof StallScreen s){if(v.entity()<0)s.onClose();else if(v.open()||v.entity()==s.view.entity()){s.view=v.keeping(s.view);s.buttons();}}else if(v.open()&&m.gui.screen()==null)m.gui.setScreen(new StallScreen(v));
    }
    public View view(){return view;}
    /** For tests. */
    public void choose(String item,boolean buys,int n){chosen=item;this.buys=buys;count=n;buttons();}
    private List<Row> rows(boolean buys){return view.rows().stream().filter(r->r.buys()==buys).toList();}
    private Row row(){for(Row r:view.rows())if(r.buys()==buys&&r.item().equals(chosen))return r;return null;}
    private int most(){Row r=row();return r==null?0:StallPayloads.most(view,r);}
    private int now(){return Math.clamp(count,Math.min(1,most()),Math.max(0,most()));}
    private int half(){return (width-12)/2;}
    private int bottom(){return height-52;}
    private int shown(){return Math.max(1,(bottom()-TOP-HEAD)/ROW);}
    private static ItemStack stack(String key){return new ItemStack(Goods.item(key));}
    private static String name(String key){return stack(key).getHoverName().getString();}
    private static String number(long n){return String.format(Locale.ROOT,"%,d",n);}
    private boolean gems(){return view.kind()==StallPayloads.EMERALDS;}
    private String sum(long coins,boolean buys){return gems()?Tr.of("エメラルド%s個",StallPayloads.emeralds(coins,view.gem(),buys)):Tr.of("%sコイン",number(coins));}
    private void ask(int n){Row r=row();if(ClientPlayNetworking.canSend(Ask.TYPE))ClientPlayNetworking.send(n==0||r==null?new Ask(view.entity(),"",false,0,0):new Ask(view.entity(),r.item(),buys,n,r.price()));}
    @Override public boolean isPauseScreen(){return false;}
    @Override protected void init(){
        int y=height-24,x=4;for(int i=0;i<STEPS.length;i++){if(i==2)x+=46;int d=STEPS[i];steps[i]=addRenderableWidget(Button.builder(Component.literal(d>0?"+"+d:Integer.toString(d)),b->{count=now()+d;buttons();}).bounds(x,y,28,20).build());x+=30;}
        all=addRenderableWidget(Button.builder(Tr.text(Tr.of("最大##個数")),b->{count=most();buttons();}).bounds(x,y,36,20).build());x+=40;
        deal=addRenderableWidget(Button.builder(Component.empty(),b->ask(now())).bounds(x,y,Math.max(50,width-x-62),20).build());addRenderableWidget(Button.builder(Tr.text(Tr.of("とじる")),b->onClose()).bounds(width-54,y,50,20).build());buttons();
    }
    private void buttons(){
        if(deal==null)return;int n=now(),most=most();for(int i=0;i<STEPS.length;i++)steps[i].active=STEPS[i]<0?n>1:n<most;all.active=n<most;deal.active=n>0&&(!gems()||!buys||(long)n*row().price()>=view.gem());deal.setMessage(Tr.text(buys?Tr.of("売る##動作"):Tr.of("買う##動作")));
    }
    @Override public void tick(){if(++waited%20==0)ask(0);buttons();}
    @Override public boolean mouseClicked(MouseButtonEvent e,boolean twice){
        int i=(int)Math.floor((e.y()-TOP-HEAD)/ROW),c=(int)((e.x()-4)/(half()+4));
        if(i>=0&&i<shown()&&e.x()>=4&&c<2){setFocused(null);List<Row> l=rows(c==1);int k=i+first[c];if(k<l.size()){chosen=l.get(k).item();buys=c==1;count=1;buttons();}return true;}return super.mouseClicked(e,twice);
    }
    @Override public boolean mouseScrolled(double x,double y,double sideways,double up){int c=x<6+half()?0:1;first[c]=Math.clamp(first[c]-(int)Math.signum(up)*2,0,Math.max(0,rows(c==1).size()-shown()));return true;}
    private void right(GuiGraphicsExtractor g,String s,int x,int y,int color){g.text(font,Tr.show(s),x-font.width(Tr.show(s)),y,color);}
    private void list(GuiGraphicsExtractor g,int c){
        int w=half(),x=4+c*(w+4);List<Row> l=rows(c==1);first[c]=Math.min(first[c],Math.max(0,l.size()-shown()));int price=x+w-7,number=price-46;
        g.text(font,Tr.show(c==0?Tr.of("買う品"):Tr.of("売る品")),x+6,TOP+4,TEXT);right(g,Tr.of("1個"),price,TOP+4,DIM);right(g,c==0?Tr.of("残り"):view.kind()==StallPayloads.HOME?Tr.of("倉庫"):Tr.of("手持ち"),number,TOP+4,DIM);
        for(int i=0;i<shown()&&first[c]+i<l.size();i++){
            Row r=l.get(first[c]+i);int y=TOP+HEAD+i*ROW,n=c==0?r.left():r.have();boolean can=StallPayloads.most(view,r)>0;if(r.item().equals(chosen)&&buys==(c==1))g.fill(x,y,x+w,y+ROW,0x40FFFFFF);
            g.fakeItem(stack(r.item()),x+2,y);right(g,number(r.price()),price,y+5,can?GOLD:DIM);right(g,number(n),number,y+5,DIM);g.text(font,font.plainSubstrByWidth(name(r.item()),number-font.width(number(n))-x-24),x+20,y+5,can?TEXT:DIM);
        }
        if(l.size()>shown()){int h=shown()*ROW,b=Math.max(8,h*shown()/l.size()),y=TOP+HEAD+(h-b)*first[c]/Math.max(1,l.size()-shown());g.fill(x+w-3,y,x+w-1,y+b,0x80FFFFFF);}
    }
    @Override public void extractBackground(GuiGraphicsExtractor g){g.fill(0,0,width,height,BACK);for(int i=0;i<2;i++)g.fill(4+i*(half()+4),TOP,4+i*(half()+4)+half(),bottom(),PANEL);}
    @Override public void extractRenderState(GuiGraphicsExtractor g){
        g.text(font,Tr.show(view.title()),8,5,0xFFFFFFFF);right(g,gems()?Tr.of("手持ちのエメラルド %s個",number(view.money()/view.gem())):Tr.of("金庫の残高 %sコイン",number(view.money())),width-8,5,GOLD);
        g.text(font,font.plainSubstrByWidth(Tr.show(switch(view.kind()){case StallPayloads.HOME->Tr.of("村の倉庫と、村の金庫を使います。");case StallPayloads.PURSE->Tr.of("手持ちの品と、自分の村の金庫を使います。");default->Tr.of("村を作るとコインで払えます。今はエメラルドで払います (1個 %sコイン)。",view.gem());}),width-16),8,17,DIM);
        for(int c=0;c<2;c++)list(g,c);Row r=row();int n=now();String line;int color=TEXT;
        if(r==null){line=Tr.of("買う品か売る品を押してください。");color=DIM;}
        else if(n<1){color=BAD;line=r.left()<1?Tr.of("今日の分は、もう終わりました。"):buys?r.have()<1?view.kind()==StallPayloads.HOME?Tr.of("倉庫にありません。"):Tr.of("手持ちにありません。"):Tr.of("商人は、今日はもうお金がありません。"):gems()?Tr.of("エメラルドが足りません。"):Tr.of("金庫の残高が足りません。");}
        else{long coins=(long)n*r.price();if(gems()&&buys&&coins<view.gem()){line=Tr.of("その数では、エメラルド1個になりません。");color=BAD;}else{line=buys?Tr.of("%s %s個を売る +%s",name(r.item()),n,sum(coins,true)):Tr.of("%s %s個を買う -%s",name(r.item()),n,sum(coins,false));if(!gems())line+=Tr.of("  → 残高 %s",number(view.money()+(buys?coins:-coins)));}}
        g.text(font,font.plainSubstrByWidth(Tr.show(line),width-16),8,height-48,color);if(!view.answer().isEmpty())g.text(font,font.plainSubstrByWidth(Tr.show(view.answer()),width-16),8,height-36,view.done()?GOOD:BAD);
        String many=Tr.show(Tr.of("%s個",n));g.text(font,many,64+(46-font.width(many))/2,height-18,TEXT);super.extractRenderState(g);
    }
}
