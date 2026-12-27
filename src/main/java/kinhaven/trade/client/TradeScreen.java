package kinhaven.trade.client;

import kinhaven.map.client.MapScreen;
import kinhaven.trade.Ride;
import kinhaven.trade.TradePayloads;
import kinhaven.trade.TradePayloads.Ask;
import kinhaven.trade.TradePayloads.Offer;
import kinhaven.trade.TradePayloads.Row;
import kinhaven.trade.TradePayloads.State;
import kinhaven.trade.Wares;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/** What to sell to one remote village, and what to buy there. One of both is enough. */
public final class TradeScreen extends Screen {
    private static final int BACK=0xFF23262D,PANEL=0xF2101216,TEXT=0xFFE8E8E8,DIM=0xFFA8ACB4,GOOD=0xFF9BE28A,BAD=0xFFFF6B5E,GOLD=0xFFFFD34D;
    public static final int ROW=17,TOP=18,HEAD=16;
    private static final int[] SELL={1,16,64,128,256,512,1024},BUY={-1,1,4,16,64,128,256,512,1024};private static final String[] GOODS={"食料","資材","燃料","部品","富"};
    private final int to;private String sell="",want="",find="";private int count=64,buy=-1,waited,firstHave,firstShelf;private boolean repeat,sent;private Ride ride=Ride.WALK;private Button way,send,again,person,sells,buys;private EditBox search;private java.util.UUID who;private final Button[] stops=new Button[2];
    public TradeScreen(int to){super(Component.literal("隊商"));this.to=to;TradeClient.state=TradeClient.state.silent();TradeClient.find=List.of();}
    public void choose(String sell,String want){this.sell=sell;this.want=want;}
    public void counts(int sell,int buy){count=sell;this.buy=buy;}
    public void choose(java.util.UUID who){this.who=who;}
    /** For tests. */
    public void seek(String text){search.setValue(text);}
    public int place(String key){var l=shelf();for(int i=0;i<l.size();i++)if(l.get(i).item().equals(key))return i;return -1;}
    /** Whoever has just left is no longer chosen for the next caravan. */
    private TradePayloads.Person going(){if(sent&&who!=null)for(var p:state().people())if(p.id().equals(who)&&!p.why().isEmpty()&&state().done()){who=null;sent=false;}for(var p:state().people())if(p.id().equals(who))return p;return null;}
    private int seconds(){var p=going();return ride==Ride.SHIP||ride==Ride.AIRSHIP?(int)(state().seconds()/ride.speed):p==null?state().seconds():state().seconds()*100/Math.max(1,p.pace());}
    private State state(){return TradeClient.state;}
    private int part(){return (width-16)/3;}
    private int bottom(){return height-50;}
    private int rows(){return Math.max(1,(bottom()-TOP-HEAD)/ROW);}
    private static String name(String key){var w=Wares.of(key);return w==null?key:Component.translatable(w.item().getDescriptionId()).getString();}
    private boolean fits(String key){return find.isEmpty()||name(key).toLowerCase(Locale.ROOT).contains(find)||key.contains(find);}
    private List<Offer> shelf(){return state().to()!=to?List.of():state().shelf().stream().filter(o->fits(o.item())).toList();}
    private static Offer of(List<Offer> l,String key){for(Offer o:l)if(o.item().equals(key))return o;return null;}
    private int selling(){var o=of(state().have(),sell);var w=Wares.of(sell);return o==null||w==null?0:Math.min(count,Math.min(ride.most(w),o.count()));}
    /** Nothing sold pays for nothing. */
    private int buying(){return want.isEmpty()?0:buy<0&&sell.isEmpty()?1:buy;}
    @Override public boolean isPauseScreen(){return false;}
    @Override protected void init(){
        int y=height-24;sells=addRenderableWidget(Button.builder(Component.empty(),b->count=next(SELL,Math.min(count,most(sell)),most(sell))).bounds(4,y,66,20).build());buys=addRenderableWidget(Button.builder(Component.empty(),b->buy=next(BUY,Math.min(buy,most(want)),most(want))).bounds(72,y,82,20).build());
        again=addRenderableWidget(Button.builder(again(),b->{repeat=!repeat;b.setMessage(again());}).bounds(156,y,66,20).build());
        send=addRenderableWidget(Button.builder(Component.literal("送り出す"),b->{sent=true;TradeClient.ask(new Ask(TradePayloads.SEND,to,sell,sell.isEmpty()?0:selling(),want,buying(),repeat,0,who,ride.ordinal(),TradeClient.find));}).bounds(width-110,y,54,20).build());
        person=addRenderableWidget(Button.builder(Component.literal("行く人を選ぶ"),b->minecraft.gui.setScreen(new PersonScreen(this))).bounds(224,y,Math.max(60,width-336),20).build());
        addRenderableWidget(Button.builder(Component.literal("地図へ"),b->minecraft.gui.setScreen(new MapScreen())).bounds(width-54,y,50,20).build());
        way=addRenderableWidget(Button.builder(Component.empty(),b->ride(Ride.of((ride.ordinal()+1)%Ride.values().length))).bounds(16+2*part(),bottom()-22,width-24-2*part(),18).build());
        int w=part(),x=8+w;search=addRenderableWidget(new EditBox(font,x+44,TOP+2,w-46,12,Component.literal("品を探す")));search.setHint(Component.literal("探す"));search.setMaxLength(32);search.setValue(find);search.setResponder(this::search);
        for(int i=0;i<2;i++){int k=i;stops[i]=addRenderableWidget(Button.builder(Component.literal("やめる"),b->{if(k<state().trips().size())TradeClient.ask(new Ask(TradePayloads.STOP,to,"",0,"",0,false,state().trips().get(k).id(),null,0,TradeClient.find));}).bounds(width-46,TOP+27+i*36,38,14).build());stops[i].setVisible(false);}
        TradeClient.look(to);buttons();
    }
    private int most(String key){var w=Wares.of(key);return w==null?Wares.LOAD:ride.most(w);}
    private static int next(int[] of,int now,int most){for(int i:of)if(i>now&&i<=most)return i;return of[0];}
    /** For tests. */
    public void ride(Ride r){ride=r;buttons();}
    private String why(){var l=state().rides();return ride.ordinal()<l.size()?l.get(ride.ordinal()):"";}
    /** What is not on the shelf here can be sent for: the village is asked for its price. */
    private void search(String text){
        String t=text.strip().toLowerCase(Locale.ROOT);if(t.equals(find))return;find=t;firstShelf=0;
        TradeClient.find=t.isEmpty()?List.of():Wares.ALL.stream().filter(w->!w.treasure()&&fits(w.key())).map(Wares.Ware::key).sorted(Comparator.comparingInt((String k)->name(k).length()).thenComparing(k->k)).limit(TradePayloads.FIND).toList();waited=14;
    }
    private Component again(){return Component.literal("くり返し"+(repeat?"ON":"OFF"));}
    private void buttons(){
        State s=state();var p=going();person.active=s.village()>=0;person.setMessage(Component.literal(p==null?"行く人を選ぶ":font.plainSubstrByWidth("行く人: "+p.name(),person.getWidth()-8)));
        sells.active=!sell.isEmpty();sells.setMessage(Component.literal("売る数 "+(sell.isEmpty()?"-":selling())));buys.active=!want.isEmpty();buys.setMessage(Component.literal("買う数 "+(want.isEmpty()?"-":buying()<0?"売った分":Math.min(buying(),most(want)))));way.setMessage(Component.literal(font.plainSubstrByWidth("運び方: "+ride.label+" "+number(Wares.LOAD*ride.load)+"個まで",way.getWidth()-6)));
        send.active=why().isEmpty()&&p!=null&&p.why().isEmpty()&&s.village()>=0&&s.to()==to&&!sell.equals(want)&&s.trips().size()<2&&(sell.isEmpty()||selling()>0)&&works();
        for(int i=0;i<2;i++)stops[i].setVisible(i<s.trips().size()&&s.trips().get(i).repeat());
    }
    private Wares.Deal plan(){
        State s=state();var a=of(s.have(),sell);var b=of(s.shelf(),want);var w=Wares.of(want);return Wares.deal(a==null?null:Wares.of(sell),selling(),a==null?0:a.price(),a==null?0:a.glut(),s.left(),b==null?null:w,buying()<0?-1:w==null?0:Math.min(buying(),ride.most(w)),b==null?0:b.price(),b==null?0:b.count()+(long)Wares.KEEP,s.money(),ride.load);
    }
    private boolean works(){var d=plan();return (sell.isEmpty()||d.sold()>0)&&(want.isEmpty()||d.bought()>0);}
    @Override public void tick(){if(++waited%20==0)TradeClient.look(to);buttons();}
    @Override public boolean mouseClicked(MouseButtonEvent e,boolean twice){
        int i=(int)Math.floor((e.y()-TOP-HEAD)/ROW),c=(int)((e.x()-4)/(part()+4));
        if(i>=0&&i<rows()&&e.x()>=4&&c<2){setFocused(null);List<Offer> l=c==0?state().have():shelf();int k=i+(c==0?firstHave:firstShelf);if(k<l.size()){String key=l.get(k).item();if(c==0){sell=sell.equals(key)?"":key;}else want=want.equals(key)?"":key;buttons();}return true;}return super.mouseClicked(e,twice);
    }
    @Override public boolean mouseScrolled(double x,double y,double sideways,double up){
        int d=-(int)Math.signum(up)*3;if(x<6+part())firstHave=Math.clamp(firstHave+d,0,Math.max(0,state().have().size()-rows()));else if(x<10+2*part())firstShelf=Math.clamp(firstShelf+d,0,Math.max(0,shelf().size()-rows()));return true;
    }
    private static String number(long n){return String.format(Locale.ROOT,"%,d",n);}
    private void right(GuiGraphicsExtractor g,String s,int x,int y,int color){g.text(font,s,x-font.width(s),y,color);}
    private void list(GuiGraphicsExtractor g,int x,int w,List<Offer> l,int first,String chosen,boolean sale){
        State s=state();for(int i=0;i<rows()&&first+i<l.size();i++){
            Offer o=l.get(first+i);var ware=Wares.of(o.item());if(ware==null)continue;int y=TOP+HEAD+i*ROW;if(o.item().equals(chosen))g.fill(x,y,x+w,y+ROW,0x40FFFFFF);boolean good=!o.order()&&!(sale&&ware.mixed())&&ware.good()==(sale?Wares.wants(s.culture()):Wares.plenty(s.culture()));
            g.fakeItem(new ItemStack(ware.item()),x+2,y);String price=s.to()==to?number(o.price()):"";right(g,price,x+w-7,y+5,o.order()?GOLD:good?GOOD:TEXT);int left=w-32-font.width(price);
            if(sale){String n=number(o.count());right(g,n,x+w-12-font.width(price)-4,y+5,DIM);left-=font.width(n)+6;}g.text(font,font.plainSubstrByWidth((o.order()?"取寄 ":"")+name(o.item()),left),x+20,y+5,o.count()==0?DIM:TEXT);
        }
        if(l.size()>rows()){int h=rows()*ROW,b=Math.max(8,h*rows()/l.size()),y=TOP+HEAD+(h-b)*first/Math.max(1,l.size()-rows());g.fill(x+w-3,y,x+w-1,y+b,0x80FFFFFF);}
    }
    @Override public void extractBackground(GuiGraphicsExtractor g){
        g.fill(0,0,width,height,BACK);int w=part();for(int i=0;i<2;i++)g.fill(4+i*(w+4),TOP,4+i*(w+4)+w,bottom(),PANEL);g.fill(12+2*w,TOP,width-4,bottom(),PANEL);
    }
    @Override public void extractRenderState(GuiGraphicsExtractor g){
        State s=state();int w=part();firstHave=Math.min(firstHave,Math.max(0,s.have().size()-rows()));List<Offer> shelf=shelf();firstShelf=Math.min(firstShelf,Math.max(0,shelf.size()-rows()));
        g.text(font,kinhaven.map.client.MapClient.village(to)+" へ隊商を送る",8,5,0xFFFFFFFF);if(s.to()==to)right(g,"片道 "+seconds()+"秒  高く買う: "+GOODS[Wares.wants(s.culture())]+"  安く売る: "+GOODS[Wares.plenty(s.culture())],width-8,5,DIM);
        g.text(font,"売る品 (倉庫)",10,TOP+4,TEXT);right(g,"1個",4+w-7,TOP+4,DIM);g.text(font,"買う品",14+w,TOP+4,TEXT);
        list(g,4,w,s.have(),firstHave,sell,true);list(g,8+w,w,shelf,firstShelf,want,false);
        if(s.have().isEmpty())g.text(font,"倉庫に売れる品がありません",10,TOP+HEAD+5,DIM);if(shelf.isEmpty()&&s.to()==to)g.text(font,"見つかりません",14+w,TOP+HEAD+5,DIM);
        int x=12+2*w,y=TOP+4;g.text(font,"金庫の残高 "+number(s.money())+"コイン",x+6,y,GOLD);y+=12;g.text(font,"出ている隊商 "+s.trips().size()+"/2",x+6,y,TEXT);y+=14;
        for(Row r:s.trips()){boolean road=r.stage()<2;g.text(font,font.plainSubstrByWidth("村"+r.to()+" "+(road?r.text()+" あと"+TradeClient.left(r)+"秒":r.text()),width-x-(r.repeat()?52:12)),x+6,y,road?GOLD:TEXT);g.text(font,font.plainSubstrByWidth(r.goods(),width-x-12),x+6,y+12,DIM);if(!r.who().isEmpty())g.text(font,font.plainSubstrByWidth("行く人: "+r.who(),width-x-(r.repeat()?52:12)),x+6,y+22,DIM);y+=36;}
        y=Math.max(y+2,TOP+68);g.text(font,"これまで",x+6,y,TEXT);y+=12;for(String l:s.log()){var lines=font.split(Component.literal(l),width-x-14);if(y+lines.size()*10>bottom()-24)break;for(var f:lines){g.text(font,f,x+6,y,DIM);y+=10;}y+=2;}
        String line;int color=TEXT;var d=plan();var b=of(s.shelf(),want);
        if(s.village()<0){line="隊商を出すには、自分の村コアが必要です。";color=BAD;}else if(!why().isEmpty()){line=ride.label+": "+why();color=BAD;}else if(sell.isEmpty()&&want.isEmpty())line="売る品か買う品を押してください。片方だけでも出せます。ない品は「探す」で取り寄せられます。";else if(sell.equals(want)){line="売る品と買う品は、別のものにしてください。";color=BAD;}
        else{
            line="";if(!sell.isEmpty()){if(d.sold()<1){line="今日はもう買ってもらえません。日が変わると、また売れます。";color=BAD;}else line=name(sell)+" "+d.sold()+"個を売る +"+number(d.earned())+(d.sold()<selling()?" (今日はここまで)":"");}
            if(!want.isEmpty()&&color!=BAD){if(d.bought()<1){line=(line.isEmpty()?"":line+"  ")+(b!=null&&b.count()<1?"相手に在庫がありません。":"1個も買えません。残高が足りません。");color=BAD;}else line+=(line.isEmpty()?"":"  ")+name(want)+" "+d.bought()+"個を"+(b!=null&&b.order()?"取り寄せる":"買う")+" -"+number(d.cost())+(b!=null&&b.order()?" (5分長くかかる)":"");}
            if(color!=BAD){if(ride.coal>0)line+="  石炭"+ride.coal+"個を使う";line+="  → 残高 "+number(s.money()+d.earned()-d.cost());var p=going();if(p==null)line+="  行く人を選んでください。";else if(!p.why().isEmpty()){line=p.name()+"は出発できません ("+p.why()+")。";color=BAD;}}
        }
        g.text(font,font.plainSubstrByWidth(line,width-16),8,height-46,color);if(!s.answer().isEmpty())g.text(font,font.plainSubstrByWidth(s.answer(),width-16),8,height-35,s.done()?GOOD:BAD);super.extractRenderState(g);
    }
}
