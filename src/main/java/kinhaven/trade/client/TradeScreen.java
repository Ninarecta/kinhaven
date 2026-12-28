package kinhaven.trade.client;

import kinhaven.Tr;
import kinhaven.map.client.MapScreen;
import kinhaven.trade.Escort;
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
    private static final int[] SELL={1,16,64,128,256,512,1024},BUY={-1,1,4,16,64,128,256,512,1024};private static final String[] GOODS={Tr.of("食料"),Tr.of("資材"),Tr.of("燃料"),Tr.of("部品"),Tr.of("富")};
    private final int to;private String sell="",want="",find="";private int count=64,buy=-1,waited,firstHave,firstShelf;private boolean repeat,sent;private Ride ride=Ride.WALK;private Button way,send,again,person,sells,buys;private EditBox search;private java.util.UUID who;private int escort;private Button guards;private final Button[] stops=new Button[TradePayloads.CARAVANS];
    public TradeScreen(int to){this(to,0);}
    /** @param village from there, or 0 for the one where the player is. */
    public TradeScreen(int to,int village){super(Tr.text(Tr.of("隊商")));this.to=to;TradeClient.village=village;TradeClient.state=TradeClient.state.silent();TradeClient.find=List.of();}
    /** Another village of the player, or 0: nothing is bought or sold there. */
    private int own(){return TradePayloads.own(to);}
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
    /** From one caravan to the next on the list. More than two get one line each. */
    private int step(){return state().trips().size()>2?16:36;}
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
        send=addRenderableWidget(Button.builder(Tr.text(Tr.of("送り出す")),b->{sent=true;TradeClient.ask(new Ask(TradePayloads.SEND,to,sell,sell.isEmpty()?0:selling(),want,buying(),repeat,0,who,ride.ordinal(),TradeClient.find,TradeClient.village,escorts()));}).bounds(width-110,y,54,20).build());
        person=addRenderableWidget(Button.builder(Tr.text(Tr.of("行く人を選ぶ")),b->minecraft.gui.setScreen(new PersonScreen(this))).bounds(224,y,Math.max(60,width-336),20).build());
        addRenderableWidget(Button.builder(Tr.text(Tr.of("地図へ")),b->minecraft.gui.setScreen(new MapScreen())).bounds(width-54,y,50,20).build());
        buys.setVisible(own()==0);way=addRenderableWidget(Button.builder(Component.empty(),b->ride(Ride.of((ride.ordinal()+1)%Ride.values().length))).bounds(16+2*part(),bottom()-22,width-24-2*part(),18).build());
        guards=addRenderableWidget(Button.builder(Component.empty(),b->{escort=escorts()>=could()?0:escorts()+1;buttons();}).bounds(16+2*part(),bottom()-42,width-24-2*part(),18).build());guards.setVisible(own()==0);
        int w=part(),x=8+w,words=own()!=0?font.width(Tr.show(Tr.of("相手の倉庫")))+12:44;search=addRenderableWidget(new EditBox(font,x+words,TOP+2,w-words-2,12,Tr.text(Tr.of("品を探す"))));search.setHint(Tr.text(Tr.of("探す")));search.setMaxLength(32);search.setValue(find);search.setResponder(this::search);
        for(int i=0;i<stops.length;i++){int k=i;stops[i]=addRenderableWidget(Button.builder(Tr.text(Tr.of("やめる")),b->{if(k<state().trips().size())TradeClient.ask(new Ask(TradePayloads.STOP,to,"",0,"",0,false,state().trips().get(k).id(),null,0,TradeClient.find,TradeClient.village,0));}).bounds(width-46,TOP+27,38,14).build());stops[i].setVisible(false);}
        TradeClient.look(to);buttons();
    }
    private int most(String key){var w=Wares.of(key);return w==null?Wares.LOAD:ride.most(w);}
    private static int next(int[] of,int now,int most){for(int i:of)if(i>now&&i<=most)return i;return of[0];}
    /** For tests. */
    public void ride(Ride r){ride=r;buttons();}
    public void escort(int n){escort=n;buttons();}
    /** Guards who could go along, in the order in which the village sends them. */
    private List<TradePayloads.Person> ready(){return state().people().stream().filter(p->p.armour()>=0&&!p.id().equals(who)).sorted(Comparator.comparingInt(TradePayloads.Person::armour).thenComparing(TradePayloads.Person::id)).toList();}
    /** Guards who stay at home when so many go along. */
    private int stay(int n){var p=going();return state().guards()-n-(p!=null&&p.armour()!=TradePayloads.NOT?1:0);}
    private int could(){return own()!=0?0:Math.clamp(Math.min(ready().size(),stay(0)-Escort.STAY),0,Escort.MOST);}
    private int escorts(){return Math.min(escort,could());}
    /** Meals for everybody who goes. */
    private int meals(){var p=going();if(p==null)return 0;var b=of(state().shelf(),want);long t=seconds()*40L+(b!=null&&b.order()?TradePayloads.ORDER:0);int n=Escort.meals(p.fullness(),t);for(var g:ready().subList(0,escorts()))n+=Escort.meals(g.fullness(),t);return n;}
    private String why(){var l=state().rides();return ride.ordinal()<l.size()?l.get(ride.ordinal()):"";}
    /** What is not on the shelf here can be sent for: the village is asked for its price. */
    private void search(String text){
        String t=text.strip().toLowerCase(Locale.ROOT);if(t.equals(find))return;find=t;firstShelf=0;
        TradeClient.find=t.isEmpty()?List.of():Wares.ALL.stream().filter(w->!w.treasure()&&fits(w.key())).map(Wares.Ware::key).sorted(Comparator.comparingInt((String k)->name(k).length()).thenComparing(k->k)).limit(TradePayloads.FIND).toList();waited=14;
    }
    private Component again(){return Tr.text(Tr.of("くり返し%s",repeat?"ON":"OFF"));}
    private void buttons(){
        State s=state();var p=going();person.active=s.village()>=0;person.setMessage(Tr.text(p==null?Tr.of("行く人を選ぶ"):font.plainSubstrByWidth(Tr.show(Tr.of("行く人: %s",p.name())),person.getWidth()-8)));
        sells.active=!sell.isEmpty();sells.setMessage(Tr.text(own()!=0?Tr.of("送る数 %s",sell.isEmpty()?"-":selling()):Tr.of("売る数 %s",sell.isEmpty()?"-":selling())));buys.active=!want.isEmpty();buys.setMessage(Tr.text(Tr.of("買う数 %s",want.isEmpty()?"-":buying()<0?Tr.of("売った分"):Math.min(buying(),most(want)))));way.setMessage(Tr.text(font.plainSubstrByWidth(Tr.show(Tr.of("運び方: %s %s個まで",ride.label,number(Wares.LOAD*ride.load))),way.getWidth()-6)));
        int n=escorts(),most=could();guards.active=most>0;guards.setMessage(Tr.text(font.plainSubstrByWidth(Tr.show(most==0?s.guards()==0?Tr.of("護衛: 衛兵がいない"):stay(0)<=Escort.STAY?Tr.of("護衛: 衛兵が足りない"):Tr.of("護衛: 今は出られない"):n==0?Tr.of("護衛: なし"):Tr.of("護衛: %s人 (村に残る%s人)",n,stay(n))),guards.getWidth()-6)));
        send.active=why().isEmpty()&&p!=null&&p.why().isEmpty()&&s.village()>=0&&s.to()==to&&!sell.equals(want)&&s.trips().size()<s.most()&&(sell.isEmpty()||selling()>0)&&works();
        for(int i=0;i<stops.length;i++){stops[i].setY(TOP+27+i*step());stops[i].setVisible(i<s.trips().size()&&s.trips().get(i).repeat());}
    }
    private Wares.Deal plan(){
        State s=state();var a=of(s.have(),sell);var b=of(s.shelf(),want);var w=Wares.of(want);return Wares.deal(a==null?null:Wares.of(sell),selling(),a==null?0:a.price(),a==null?0:a.glut(),s.left(),b==null?null:w,buying()<0?-1:w==null?0:Math.min(buying(),ride.most(w)),b==null?0:b.price(),b==null?0:b.count()+(long)Wares.KEEP,s.money(),ride.load);
    }
    private boolean works(){if(own()!=0)return !sell.isEmpty();var d=plan();return (sell.isEmpty()||d.sold()>0)&&(want.isEmpty()||d.bought()>0);}
    @Override public void tick(){if(++waited%20==0)TradeClient.look(to);buttons();}
    @Override public boolean mouseClicked(MouseButtonEvent e,boolean twice){
        int i=(int)Math.floor((e.y()-TOP-HEAD)/ROW),c=(int)((e.x()-4)/(part()+4));
        if(i>=0&&i<rows()&&e.x()>=4&&c<2){setFocused(null);List<Offer> l=c==0?state().have():shelf();int k=i+(c==0?firstHave:firstShelf);if(k<l.size()){String key=l.get(k).item();if(c==0){sell=sell.equals(key)?"":key;}else if(own()==0)want=want.equals(key)?"":key;buttons();}return true;}return super.mouseClicked(e,twice);
    }
    @Override public boolean mouseScrolled(double x,double y,double sideways,double up){
        int d=-(int)Math.signum(up)*3;if(x<6+part())firstHave=Math.clamp(firstHave+d,0,Math.max(0,state().have().size()-rows()));else if(x<10+2*part())firstShelf=Math.clamp(firstShelf+d,0,Math.max(0,shelf().size()-rows()));return true;
    }
    private static String number(long n){return String.format(Locale.ROOT,"%,d",n);}
    private void right(GuiGraphicsExtractor g,String s,int x,int y,int color){g.text(font,Tr.show(s),x-font.width(Tr.show(s)),y,color);}
    private void list(GuiGraphicsExtractor g,int x,int w,List<Offer> l,int first,String chosen,boolean sale){
        State s=state();for(int i=0;i<rows()&&first+i<l.size();i++){
            Offer o=l.get(first+i);var ware=Wares.of(o.item());if(ware==null)continue;int y=TOP+HEAD+i*ROW;if(o.item().equals(chosen))g.fill(x,y,x+w,y+ROW,0x40FFFFFF);boolean good=!o.order()&&!(sale&&ware.mixed())&&ware.good()==(sale?Wares.wants(s.culture()):Wares.plenty(s.culture()));
            g.fakeItem(new ItemStack(ware.item()),x+2,y);String price=s.to()==to&&own()==0?number(o.price()):"";right(g,price,x+w-7,y+5,o.order()?GOLD:good?GOOD:TEXT);int left=w-32-font.width(Tr.show(price));
            if(sale){String n=number(o.count());right(g,n,x+w-12-font.width(Tr.show(price))-4,y+5,DIM);left-=font.width(Tr.show(n))+6;}g.text(font,font.plainSubstrByWidth(Tr.show((o.order()?Tr.of("取寄 "):"")+name(o.item())),left),x+20,y+5,o.count()==0?DIM:TEXT);
        }
        if(l.size()>rows()){int h=rows()*ROW,b=Math.max(8,h*rows()/l.size()),y=TOP+HEAD+(h-b)*first/Math.max(1,l.size()-rows());g.fill(x+w-3,y,x+w-1,y+b,0x80FFFFFF);}
    }
    @Override public void extractBackground(GuiGraphicsExtractor g){
        g.fill(0,0,width,height,BACK);int w=part();for(int i=0;i<2;i++)g.fill(4+i*(w+4),TOP,4+i*(w+4)+w,bottom(),PANEL);g.fill(12+2*w,TOP,width-4,bottom(),PANEL);
    }
    @Override public void extractRenderState(GuiGraphicsExtractor g){
        State s=state();int w=part();firstHave=Math.min(firstHave,Math.max(0,s.have().size()-rows()));List<Offer> shelf=shelf();firstShelf=Math.min(firstShelf,Math.max(0,shelf.size()-rows()));
        g.text(font,Tr.show(own()!=0?Tr.of("自分の村 #%s へ荷を送る",own()):Tr.of("%s へ隊商を送る",kinhaven.map.client.MapClient.village(to))),8,5,0xFFFFFFFF);if(s.to()==to)right(g,own()!=0?Tr.of("片道 %s秒",seconds()):Tr.of("片道 %s秒  高く買う: %s  安く売る: %s",seconds(),GOODS[Wares.wants(s.culture())],GOODS[Wares.plenty(s.culture())]),width-8,5,DIM);
        g.text(font,Tr.show(own()!=0?Tr.of("送る品 (倉庫)"):Tr.of("売る品 (倉庫)")),10,TOP+4,TEXT);if(own()==0)right(g,Tr.of("1個"),4+w-7,TOP+4,DIM);g.text(font,Tr.show(own()!=0?Tr.of("相手の倉庫"):Tr.of("買う品")),14+w,TOP+4,TEXT);
        list(g,4,w,s.have(),firstHave,sell,true);list(g,8+w,w,shelf,firstShelf,want,own()!=0);
        if(s.have().isEmpty())g.text(font,Tr.show(own()!=0?Tr.of("倉庫は空です"):Tr.of("倉庫に売れる品がありません")),10,TOP+HEAD+5,DIM);if(shelf.isEmpty()&&s.to()==to)g.text(font,Tr.show(Tr.of("見つかりません")),14+w,TOP+HEAD+5,DIM);
        int x=12+2*w,y=TOP+4;g.text(font,Tr.show(Tr.of("金庫の残高 %sコイン",number(s.money()))),x+6,y,GOLD);y+=12;g.text(font,Tr.show(Tr.of("出ている隊商 %s/%s",s.trips().size(),s.most())),x+6,y,TEXT);y+=14;
        for(Row r:s.trips()){boolean road=r.stage()<2;g.text(font,font.plainSubstrByWidth(Tr.show(Tr.of("%s %s",r.to()<0?Tr.of("自分の村 #%s",-r.to()):Tr.of("村%s",r.to()),road?Tr.of("%s あと%s秒",r.text(),TradeClient.left(r)):r.text())+(step()<36?" "+r.goods():"")),width-x-(r.repeat()?52:12)),x+6,y,road?GOLD:TEXT);if(step()<36){y+=step();continue;}g.text(font,font.plainSubstrByWidth(Tr.show(r.goods()),width-x-12),x+6,y+12,DIM);if(!r.who().isEmpty())g.text(font,font.plainSubstrByWidth(Tr.show(Tr.of("行く人: %s",r.who())),width-x-(r.repeat()?52:12)),x+6,y+22,DIM);y+=36;}
        y=Math.max(y+2,TOP+68);g.text(font,Tr.show(Tr.of("これまで")),x+6,y,TEXT);y+=12;for(String l:s.log()){var lines=font.split(Tr.text(l),width-x-14);if(y+lines.size()*10>bottom()-(own()!=0?36:56))break;for(var f:lines){g.text(font,f,x+6,y,DIM);y+=10;}y+=2;}
        if(going()!=null){int n=meals();g.text(font,font.plainSubstrByWidth(Tr.show(n==0?Tr.of("旅の食料: いらない (満腹)"):Tr.of("旅の食料: 約%s食 (倉庫から)",n)),width-x-12),x+6,bottom()-(own()!=0?33:53),TEXT);}
        String line;int color=TEXT;var d=plan();var b=of(s.shelf(),want);
        if(s.village()<0){line=Tr.of("隊商を出すには、自分の村コアが必要です。");color=BAD;}else if(!why().isEmpty()){line=ride.label+": "+why();color=BAD;}else if(own()!=0){if(sell.isEmpty())line=Tr.of("送る品を押してください。コインはかからず、道で襲われることもありません。");else{line=Tr.of("%s %s個を、自分の村 #%s へ運ぶ",name(sell),selling(),own());if(ride.coal>0)line+=Tr.of("  石炭%s個を使う",ride.coal);var p=going();if(p==null)line+=Tr.of("  行く人を選んでください。");else if(!p.why().isEmpty()){line=Tr.of("%sは出発できません (%s)。",p.name(),p.why());color=BAD;}}}
        else if(sell.isEmpty()&&want.isEmpty())line=Tr.of("売る品か買う品を押してください。片方だけでも出せます。ない品は「探す」で取り寄せられます。");else if(sell.equals(want)){line=Tr.of("売る品と買う品は、別のものにしてください。");color=BAD;}
        else{
            line="";if(!sell.isEmpty()){if(d.sold()<1){line=Tr.of("今日はもう買ってもらえません。日が変わると、また売れます。");color=BAD;}else line=Tr.of("%s %s個を売る +%s%s",name(sell),d.sold(),number(d.earned()),d.sold()<selling()?Tr.of(" (今日はここまで)"):"");}
            if(!want.isEmpty()&&color!=BAD){if(d.bought()<1){line=(line.isEmpty()?"":line+"  ")+(b!=null&&b.count()<1?Tr.of("相手に在庫がありません。"):Tr.of("1個も買えません。残高が足りません。"));color=BAD;}else line+=Tr.of("%s%s %s個を%s -%s%s",line.isEmpty()?"":"  ",name(want),d.bought(),b!=null&&b.order()?Tr.of("取り寄せる"):Tr.of("買う"),number(d.cost()),b!=null&&b.order()?Tr.of(" (5分長くかかる)"):"");}
            if(color!=BAD){if(ride.coal>0)line+=Tr.of("  石炭%s個を使う",ride.coal);line+=Tr.of("  → 残高 %s",number(s.money()+d.earned()-d.cost()));var p=going();if(p==null)line+=Tr.of("  行く人を選んでください。");else if(!p.why().isEmpty()){line=Tr.of("%sは出発できません (%s)。",p.name(),p.why());color=BAD;}}
        }
        g.text(font,font.plainSubstrByWidth(Tr.show(line),width-16),8,height-46,color);if(!s.answer().isEmpty())g.text(font,font.plainSubstrByWidth(Tr.show(s.answer()),width-16),8,height-35,s.done()?GOOD:BAD);super.extractRenderState(g);
    }
}
