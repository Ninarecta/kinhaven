package kinhaven.desk.client;

import kinhaven.Tr;
import kinhaven.desk.KeepPayloads;
import kinhaven.desk.KeepPayloads.Ask;
import kinhaven.desk.KeepPayloads.Row;
import kinhaven.desk.KeepPayloads.State;
import kinhaven.desk.KeepPayloads.Stock;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/** On the left what has numbers already, on the right what lies in the warehouses. */
public final class KeepScreen extends Screen {
    private static final int BACK=0xFF23262D,PANEL=0xF2101216,TEXT=0xFFE8E8E8,DIM=0xFFA8ACB4,GOOD=0xFF9BE28A,BAD=0xFFFF6B5E,GOLD=0xFFFFD34D;
    public static final int TOP=28,HEAD=18,ROW=18;
    private static final int[] STEPS={0,1,4,8,16,32,64,128,256,512,1024,2048,4096,8192,16384};
    private static String find="";
    private int first,firstItem,waited,chosen;private Button lowLess,lowMore,highLess,highMore,to,stop,stones,woods,ores;private EditBox search;
    public KeepScreen(){super(Tr.text(Tr.of("残す数")));}
    private static State state(){return KeepClient.state;}
    private void ask(int what,int item,int low,int high,int to){Ask a=new Ask(what,DeskClient.state.village(),item,low,high,to);if(ClientPlayNetworking.canSend(Ask.TYPE))ClientPlayNetworking.send(a);}
    @Override public boolean isPauseScreen(){return false;}
    private int mid(){return width*62/100;}
    private int bottom(){return height-30;}
    private int detail(){return bottom()-70;}
    private int rows(){return Math.max(1,(detail()-TOP-HEAD)/ROW);}
    private int items(){return Math.max(1,(bottom()-TOP-HEAD)/ROW);}
    private Row row(){for(Row r:state().rows())if(r.item()==chosen)return r;return null;}
    private static Item item(int id){return BuiltInRegistries.ITEM.byId(id);}
    private static String name(int id){return new ItemStack(item(id)).getHoverName().getString();}
    private List<Stock> shown(){return state().stock().stream().filter(s->find.isEmpty()||name(s.item()).toLowerCase(Locale.ROOT).contains(find)).toList();}
    /** For tests. */
    public void choose(int item){chosen=item;buttons();}
    private Button small(int x,int y,int wide,String s,Runnable r){return addRenderableWidget(Button.builder(Tr.text(s),b->r.run()).bounds(x,y,wide,18).build());}
    @Override protected void init(){
        int m=mid();search=addRenderableWidget(new EditBox(font,m+76,TOP+3,width-m-84,12,Tr.text(Tr.of("品を探す"))));search.setHint(Tr.text(Tr.of("探す")));search.setMaxLength(32);search.setValue(find);search.setResponder(s->{find=s.strip().toLowerCase(Locale.ROOT);firstItem=0;});
        addRenderableWidget(Button.builder(Tr.text(Tr.of("もどる")),b->onClose()).bounds(width-54,4,50,20).build());
        int x=width-58;ores=many(x,Tr.of("鉱石"),KeepPayloads.ORES);stones=many(ores.getX()-2,Tr.of("石材"),KeepPayloads.STONES);woods=many(stones.getX()-2,Tr.of("木材"),KeepPayloads.WOODS);
        int y=detail()+16,half=(m-12)/2;lowLess=small(8,y,20,"-",()->low(-1));lowMore=small(4+half-16,y,20,"+",()->low(1));highLess=small(12+half,y,20,"-",()->high(-1));highMore=small(m-24,y,20,"+",()->high(1));
        to=small(8,bottom()-21,m-70,"",this::turn);stop=small(m-58,bottom()-21,54,Tr.of("やめる"),()->{ask(KeepPayloads.FORGET,chosen,0,0,0);chosen=0;});ask(KeepPayloads.LOOK,0,0,0,0);buttons();
    }
    private Button many(int right,String s,int what){int w=font.width(Tr.show(s))+12;return addRenderableWidget(Button.builder(Tr.text(s),b->ask(what,0,0,0,0)).bounds(right-w,4,w,20).build());}
    private int words(){return woods.getX()-font.width(Tr.show(Tr.of("まとめて決める:")))-4;}
    private static int step(int n,int by){if(by>0){for(int k:STEPS)if(k>n)return k;return n;}for(int i=STEPS.length-1;i>=0;i--)if(STEPS[i]<n)return STEPS[i];return -1;}
    private void low(int by){Row r=row();if(r==null)return;int n=Math.max(0,step(r.low(),by));ask(KeepPayloads.SET,chosen,n,r.high()<0?-1:Math.max(n,r.high()),r.to());}
    /** Below nothing is never. */
    private void high(int by){Row r=row();if(r==null)return;int n=r.high()<0&&by<0?-1:step(r.high(),by);ask(KeepPayloads.SET,chosen,n<0?r.low():Math.min(r.low(),n),n,r.to());}
    private void turn(){Row r=row();if(r==null)return;List<Integer> all=new ArrayList<>(List.of(0));for(int t:state().towns())all.add(t);ask(KeepPayloads.SET,chosen,r.low(),r.high(),all.get((all.indexOf(r.to())+1)%all.size()));}
    private void buttons(){
        Row r=row();boolean may=state().mine()&&r!=null;for(Button b:new Button[]{lowLess,lowMore,highLess,highMore,to,stop})b.setVisible(r!=null);stones.active=woods.active=ores.active=state().mine();if(r==null)return;
        lowLess.active=may&&r.low()>0;lowMore.active=may&&r.low()<STEPS[STEPS.length-1];highLess.active=may&&r.high()>=0;highMore.active=may&&r.high()<STEPS[STEPS.length-1];stop.active=may;to.active=may&&(state().towns().length>0||r.to()!=0);
        to.setMessage(Tr.text(r.to()!=0?Tr.of("余りの行き先: 自分の村 #%s",r.to()):Tr.of("余りの行き先: 売る")));
    }
    @Override public void tick(){if(++waited%20==0)ask(KeepPayloads.LOOK,0,0,0,0);first=Math.clamp(first,0,Math.max(0,state().rows().size()-rows()));buttons();}
    @Override public void onClose(){minecraft.gui.setScreen(DeskPage.page(DeskPage.STORE));}
    @Override public boolean mouseScrolled(double x,double y,double sideways,double up){int d=-(int)Math.signum(up)*3;if(x<mid())first=Math.clamp(first+d,0,Math.max(0,state().rows().size()-rows()));else firstItem=Math.clamp(firstItem+d,0,Math.max(0,shown().size()-items()));return true;}
    @Override public boolean mouseClicked(MouseButtonEvent e,boolean twice){
        int i=(int)Math.floor((e.y()-TOP-HEAD)/ROW);if(i>=0&&e.x()>=4&&e.x()<mid()&&i<rows()){setFocused(null);if(first+i<state().rows().size())choose(state().rows().get(first+i).item());return true;}
        if(i>=0&&i<items()&&e.x()>=mid()+4&&e.x()<width-4){setFocused(null);var l=shown();if(firstItem+i<l.size())add(l.get(firstItem+i).item());return true;}return super.mouseClicked(e,twice);
    }
    /** Nothing happens with it until a number is chosen. What is there already is only chosen. */
    public void add(int id){chosen=id;Row r=row();first=Math.max(0,(r==null?state().rows().size():state().rows().indexOf(r))-rows()+1);if(r==null&&state().mine())ask(KeepPayloads.SET,id,0,-1,0);buttons();}
    @Override public void extractBackground(GuiGraphicsExtractor g){g.fill(0,0,width,height,BACK);g.fill(4,TOP,mid(),bottom(),PANEL);g.fill(mid()+4,TOP,width-4,bottom(),PANEL);}
    private void right(GuiGraphicsExtractor g,String s,int x,int y,int color){g.text(font,Tr.show(s),x-font.width(Tr.show(s)),y,color);}
    private void middle(GuiGraphicsExtractor g,String s,int a,int b,int y,int color){g.text(font,Tr.show(s),(a+b-font.width(Tr.show(s)))/2,y,color);}
    private static String less(Row r){return r.low()==0?Tr.of("買わない"):state().towns().length>0?Tr.of("%s個より減ったら届ける",r.low()):Tr.of("%s個より減ったら買う",r.low());}
    private static String more(Row r){return r.high()<0?Tr.of("売らない"):r.to()!=0?Tr.of("%s個より増えたら運ぶ",r.high()):Tr.of("%s個より増えたら売る",r.high());}
    @Override public void extractRenderState(GuiGraphicsExtractor g){
        State s=state();int m=mid(),c1=m-118,c2=m-62,c3=m-8;g.text(font,Tr.show(Tr.of("残す数")),10,10,TEXT);g.text(font,Tr.show(Tr.of("品")),10,TOP+5,DIM);right(g,Tr.of("今"),c1,TOP+5,DIM);right(g,Tr.of("下限"),c2,TOP+5,DIM);right(g,Tr.of("上限"),c3,TOP+5,DIM);g.text(font,Tr.show(Tr.of("倉庫の品")),m+10,TOP+5,DIM);
        if(s.rows().isEmpty()){int y=TOP+HEAD+4;for(var t:font.split(Tr.text(Tr.of("右の一覧から品を選び、下限と上限を決めます。上限より増えた分は、手の空いた人が一番得な村へ売りに行きます。下限より減ると、ほかの自分の村から届けるか、買いに行きます。食べ物は、住民の分を必ず残します。")),m-18)){g.text(font,t,10,y,DIM);y+=11;}}
        for(int i=0;i<rows()&&first+i<s.rows().size();i++){
            Row r=s.rows().get(first+i);int y=TOP+HEAD+i*ROW;if(r.item()==chosen)g.fill(4,y,m,y+ROW,0x40FFFFFF);g.fakeItem(new ItemStack(item(r.item())),8,y+1);String n=Integer.toString(r.have());right(g,n,c1,y+5,r.have()<r.low()?BAD:r.more()>0?GOLD:GOOD);
            g.text(font,font.plainSubstrByWidth(name(r.item()),c1-font.width(n)-34),28,y+5,TEXT);right(g,r.low()==0?"-":Integer.toString(r.low()),c2,y+5,TEXT);right(g,r.high()<0?"-":(r.to()!=0?"#"+r.to()+" ":"")+r.high(),c3,y+5,TEXT);
        }
        Row r=row();g.fill(8,detail(),m-4,detail()+1,0x40FFFFFF);if(r!=null){
            int half=(m-12)/2,y=detail();g.text(font,font.plainSubstrByWidth(Tr.show(name(r.item())+(r.coming()>0?Tr.of("  届く予定: %s個",r.coming()):"")+(r.more()>0?Tr.of("  余り: %s個",r.more()):"")),m-18),10,y+5,TEXT);middle(g,less(r),28,half-12,y+21,r.low()==0?DIM:TEXT);middle(g,more(r),32+half,m-24,y+21,r.high()<0?DIM:TEXT);
        }
        if(!s.trip().isEmpty())g.text(font,font.plainSubstrByWidth(Tr.show(s.trip()),words()-54),50,10,GOLD);g.text(font,Tr.show(Tr.of("まとめて決める:")),words(),10,DIM);
        var l=shown();firstItem=Math.clamp(firstItem,0,Math.max(0,l.size()-items()));for(int i=0;i<items()&&firstItem+i<l.size();i++){Stock x=l.get(firstItem+i);int y=TOP+HEAD+i*ROW;g.fakeItem(new ItemStack(item(x.item())),m+8,y+1);String n=Integer.toString(x.have());right(g,n,width-10,y+5,DIM);boolean has=s.rows().stream().anyMatch(k->k.item()==x.item());g.text(font,font.plainSubstrByWidth(name(x.item()),width-m-44-font.width(n)),m+28,y+5,has?GOOD:TEXT);}
        if(!s.answer().isEmpty()){var a=font.split(Tr.text(s.answer()),width-16);for(int i=0;i<Math.min(2,a.size());i++)g.text(font,a.get(i),8,height-24+i*11,s.done()?GOOD:BAD);}super.extractRenderState(g);
    }
}
