package kinhaven.desk.client;

import kinhaven.Tr;
import kinhaven.build.Halls;
import kinhaven.build.Works;
import kinhaven.core.CoreContent;
import kinhaven.desk.DeskPayloads;
import kinhaven.desk.DeskPayloads.Building;
import kinhaven.desk.DeskPayloads.Sight;
import kinhaven.desk.DeskPayloads.State;
import kinhaven.desk.DeskPayloads.Town;
import kinhaven.map.client.VillageView;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.world.item.ItemStack;

/** The first page: the village itself, seen from above and from the side, with a few small words on it. Everything else is one step behind it. */
public final class DeskScreen extends DeskPage {
    private static final int M=4,H=Plate.HEIGHT,GAP=2,URGENT=0xEB6E1812,MENU=0xE6101216,ALWAYS=0xC4101216;
    private static final VillageView VIEW=new VillageView();
    static void first(){VIEW.reset();}
    private Plate name,settings,people,coins,food,before,after,news;private Button call,build,move;private final List<Plate> entries=new ArrayList<>();
    /** What was opened on the picture: its buttons, where it stands, and the building it is for, or null. */
    private record Line(String text,Runnable go){}
    private final List<Plate> menu=new ArrayList<>();private String title="",note="";private int menuX,menuY,menuW;private Building on;
    private double downX,downY;private boolean down,moved;
    public DeskScreen(){super(VILLAGE,Tr.of("村"));}

    private Plate plate(int x,int y,int w,String s,Runnable r){return addRenderableWidget(new Plate(x,y,w,H,Tr.text(s),b->r.run()));}
    @Override protected void init(){
        menu.clear();on=null;entries.clear();
        if(state().village()<0){String c=Tr.of("とじる");int w=wide(c)+12;button(c,width-4-w,4,w,20,this::onClose);name=null;return;}
        name=plate(M,M,60,"",()->{if(menu.isEmpty()||on!=null)towns();else shut();}).arrow(1);settings=plate(M,M,Plate.wide(Tr.show(NAMES[SETTINGS]),false,false),NAMES[SETTINGS],()->go(SETTINGS));
        people=plate(0,M,20,"",()->go(PEOPLE)).icon(PEOPLE);coins=plate(0,M,20,"",()->go(TRADE)).icon(TRADE).color(GOLD);food=plate(0,M,20,"",()->go(STORE)).icon(STORE);
        before=plate(M,height/2-7,40,"",()->visit(-1)).arrow(2);after=plate(0,height/2-7,40,"",()->visit(1)).arrow(3);
        for(int i=PEOPLE;i<=LAST;i++){int k=i-1,to=i,w=column();entries.add(plate(M+k%2*(w+GAP),height-M-3*H-2*GAP+k/2*(H+GAP),w,NAMES[i],()->go(to)).icon(i));}
        news=plate(0,0,20,Tr.of("ニュース"),()->go(NEWS));news.back=0;
        call=button(Tr.of("最初の住民を呼ぶ"),0,0,20,20,()->DeskClient.ask(DeskPayloads.CALL,false,new int[0]));build=button("",0,0,20,20,()->DeskClient.ask(DeskPayloads.BUILD,false,new int[0]));move=button(Tr.of("元の村から2人呼ぶ"),0,0,20,20,()->DeskClient.ask(DeskPayloads.MOVE,false,new int[0]));buttons();
    }
    @Override void build(){}
    @Override public void onClose(){minecraft.gui.setScreen(null);}
    /** Villages which can be looked at from here, always in the same order. */
    private static List<Town> all(){return state().more().towns();}
    private static int here(){for(int i=0;i<all().size();i++)if(all().get(i).id()==state().village())return i;return 0;}
    private static Town next(int by){return all().get(Math.floorMod(here()+by,all().size()));}
    private void visit(int by){if(all().size()>1)visit(next(by));}
    private void visit(Town t){shut();DeskClient.state=DeskClient.state.silent();DeskClient.visit(t.id());}
    private static String number(long n){return String.format(Locale.ROOT,"%,d",n);}
    private static String days(int tenths){return tenths<0?Tr.of("食料 %s食",state().meals()):tenths<100?Tr.of("食料 %s日分",tenths<10?"0."+tenths:tenths/10):tenths>=1000?Tr.of("食料 %s日分","99+"):Tr.of("食料 %s日分",tenths/10);}
    private void set(Plate p,String s,int x){p.setMessage(Tr.text(s));p.setWidth(Plate.wide(Tr.show(s),p.icon>=0,p.arrow!=0));if(x>=0)p.setX(x);}
    @Override void buttons(){
        State s=state();if((name==null)!=(s.village()<0)){rebuildWidgets();return;}if(name==null)return;Sight v=s.sight();
        set(name,Tr.of("コア村 #%s  %s",s.village(),Halls.STAGES[Math.clamp(s.hall().stage(),0,2)]),M);settings.setX(M+name.getWidth()+GAP);
        food.color=v.food()>=0&&v.food()<10?BAD:v.food()>=0&&v.food()<20?GOLD:TEXT;set(food,days(v.food()),-1);food.setX(width-M-food.getWidth());set(coins,number(v.coins()),-1);coins.setX(food.getX()-GAP-coins.getWidth());
        set(people,Tr.of("%s/%s人",s.people().size(),s.limit())+(s.coming()>0?Tr.of(" (あと%s人来ます)",s.coming()):""),-1);people.setX(coins.getX()-GAP-people.getWidth());
        boolean more=all().size()>1;before.setVisible(more&&all().size()>2);after.setVisible(more);if(more){set(before,Tr.of("村 #%s",next(-1).id()),M);set(after,Tr.of("村 #%s",next(1).id()),-1);after.setX(width-M-after.getWidth());}
        call.setVisible(s.mine()&&s.call());build.setVisible(s.mine()&&s.missing()!=0);move.setVisible(s.mine()&&s.more().home()!=0&&s.people().size()+s.coming()<s.limit());build.setMessage(Tr.text(s.more().home()!=0?Tr.of("最初の建物 (1つ200コイン)"):Tr.of("最初の建物を建てる")));
        int y=height-M-20;for(Button b:List.of(build,call,move))if(b.isVisible()){int w=Math.max(100,font.width(b.getMessage())+12);b.setWidth(w);b.setX(middle()-w/2);b.setY(y);y-=22;}
        news.setX(newsX()+1);news.setY(newsY()+1);news.setWidth(wide(Tr.of("ニュース"))+8);
        // A menu goes away with what it was for.
        if(on!=null&&v.buildings().stream().noneMatch(b->java.util.Arrays.equals(b.box(),on.box())))shut();
    }
    /** Each of the six buttons is as wide as the longest of their names needs. */
    private int column(){int w=53;for(int i=PEOPLE;i<=LAST;i++)w=Math.max(w,Plate.wide(Tr.show(NAMES[i]),true,false));return w;}
    /** Between the six buttons and the news. */
    private int middle(){return (M+2*column()+GAP+newsX())/2;}
    private int newsW(){return Math.clamp(width*34/100,126,190);}
    private int newsX(){return width-M-newsW();}
    private List<net.minecraft.util.FormattedCharSequence> tip(){String t=state().more().next();if(t.isEmpty())return List.of();var l=font.split(Tr.text(t),newsW()-8);return l.size()>5?l.subList(0,5):l;}
    private int tipH(){int n=tip().size();return n==0?0:n*10+5;}
    private int newsY(){int t=tipH();return height-M-t-(t==0?0:GAP)-38;}

    // ---- the list on the picture ----
    private void shut(){for(Plate p:menu)removeWidget(p);menu.clear();on=null;}
    private void open(Building b,String title,String note,List<Line> lines,int x,int y){
        shut();on=b;this.title=title;this.note=note;menuW=Math.max(84,wide(title)+(note.isEmpty()?0:wide(note)+10)+10);for(Line l:lines)menuW=Math.max(menuW,wide(l.text)+10);int h=14+lines.size()*H;menuX=Math.clamp(x,M,Math.max(M,width-M-menuW));menuY=Math.clamp(y,M+H+GAP,Math.max(M+H+GAP,height-M-h));
        for(int i=0;i<lines.size();i++){Line l=lines.get(i);Plate p=new Plate(menuX,menuY+14+i*H,menuW,H,Tr.text(l.text),q->l.go.run());p.back=0;menu.add(addWidget(p));}
    }
    private void towns(){
        List<Line> l=new ArrayList<>();int most=Math.max(1,(height-60)/H),from=Math.clamp(here()-most/2,0,Math.max(0,all().size()-most));for(Town t:all().subList(from,Math.min(all().size(),from+most)))l.add(new Line((t.id()==state().village()?"> ":"")+Tr.of("コア村 #%s  %s人",t.id(),t.people())+(t.same()?"":Tr.of(" (手伝い)")),()->{if(t.id()==state().village())shut();else visit(t);}));
        open(null,Tr.of("見る村を選ぶ"),"",l,M,M+H+GAP);
    }
    private void light(Building b){DeskClient.ask(DeskPayloads.LIGHT,false,b.box());onClose();}
    private void press(Building b,int x,int y){
        List<Line> l=new ArrayList<>();boolean may=mine();String note="";
        switch(b.kind()){
            case Building.HOUSE->{note=Tr.of("住む人 %s/%s",b.who().size(),b.room());if(!b.who().isEmpty())l.add(new Line(Tr.of("住む人を見る"),()->{PeopleScreen.only(b.who());go(PEOPLE);}));if(may&&b.better())l.add(better(b,Tr.of("家を良くする")));}
            case Building.STORE->{l.add(new Line(Tr.of("中身を見る"),()->go(STORE)));if(may&&b.better())l.add(better(b,Tr.of("倉庫を良くする")));}
            case Building.HALL->{note=Halls.STAGES[Math.clamp(state().hall().stage(),0,2)];l.add(new Line(Tr.of("研究を見る"),()->go(STUDIES)));l.add(new Line(Tr.of("村の段階を見る"),()->go(HALL)));}
            case Building.PORT,Building.POST->l.add(new Line(Tr.of("交易を見る"),()->go(TRADE)));
            case Building.PLAN->{l.add(new Line(Tr.of("建築を見る"),()->go(BUILDINGS)));if(!state().growth().needs().isEmpty())l.add(new Line(Tr.of("材料の一覧"),()->minecraft.gui.setScreen(new NeedScreen())));}
            case Building.PIT,Building.WOOD->{var p=state().place(b.kind()==Building.WOOD);if(p!=null&&p.paused())note=Tr.of("休み");l.add(new Line(Tr.of("決まりを変える"),()->go(WORK)));if(may&&p!=null&&!p.finished())l.add(new Line(p.paused()?Tr.of("再開する"):Tr.of("休みにする"),()->{shut();DeskClient.ask(DeskPayloads.PAUSE,b.kind()==Building.WOOD,new int[0]);}));}
            case Building.CORE->l.add(new Line(Tr.of("村のようすを見る"),()->go(SETTINGS)));
            default->{}
        }
        l.add(new Line(Tr.of("場所を光らせる"),()->light(b)));open(b,b.label(),note,l,x,y);
    }
    private Line better(Building b,String s){return new Line(s,()->{shut();DeskClient.ask(DeskPayloads.BETTER,false,new int[]{b.kind(),b.box()[0],b.box()[1],b.box()[2]});});}
    /** The building under this place, the smallest where several are. */
    private Building at(double x,double y){
        int[] p=VIEW.at(x,y);if(p==null)return null;Building best=null;int size=Integer.MAX_VALUE;
        for(Building b:state().sight().buildings()){int[] q=b.box();int edge=b.kind()==Building.PIT||b.kind()==Building.WOOD?0:1;if(p[0]<q[0]-edge||p[0]>q[3]+edge||p[2]<q[2]-edge||p[2]>q[5]+edge)continue;int n=(q[3]-q[0]+1)*(q[5]-q[2]+1);if(n<size){size=n;best=b;}}return best;
    }
    /** For tests: where on the screen the first building of this kind is, or null. */
    public double[] find(int kind){for(Building b:state().sight().buildings())if(b.kind()==kind){int[] q=b.box();for(int up=0;up<14;up++){double[] p=VIEW.place((q[0]+q[3]+1)/2.0,q[1]+up,(q[2]+q[5]+1)/2.0);if(at(p[0],p[1])==b)return p;}}return null;}
    public boolean seen(){return VIEW.seen();}
    /** For tests: the words of the open list, and where one of them is. */
    public List<String> menu(){return menu.stream().map(b->b.getMessage().getString()).toList();}
    public double[] line(int i){return new double[]{menu.get(i).getX()+10,menu.get(i).getY()+5};}
    private boolean over(double x,double y){return !menu.isEmpty()&&x>=menuX&&x<menuX+menuW&&y>=menuY&&y<menuY+14+menu.size()*H;}
    /** Where words stand, the picture is not pressed. */
    private boolean words(double x,double y){return x>=newsX()&&y>=newsY()&&x<width-M&&y<height-M;}
    @Override public boolean mouseClicked(MouseButtonEvent e,boolean twice){
        if(name==null)return super.mouseClicked(e,twice);down=false;
        if(over(e.x(),e.y())){for(Plate p:List.copyOf(menu))if(p.mouseClicked(e,twice))return true;return true;}
        if(!menu.isEmpty()){boolean own=name.isMouseOver(e.x(),e.y());if(!own){shut();return true;}}
        if(super.mouseClicked(e,twice))return true;
        if(words(e.x(),e.y())){click();if(e.y()>=newsY()+40&&tipH()>0){if(state().more().page()!=VILLAGE)go(state().more().page());}else go(NEWS);return true;}
        down=true;moved=false;downX=e.x();downY=e.y();return true;
    }
    @Override public boolean mouseDragged(MouseButtonEvent e,double dx,double dy){if(!down)return super.mouseDragged(e,dx,dy);if(!moved&&Math.hypot(e.x()-downX,e.y()-downY)<3)return true;moved=true;VIEW.drag(dx,dy,width);return true;}
    @Override public boolean mouseReleased(MouseButtonEvent e){if(!down)return super.mouseReleased(e);down=false;if(!moved){Building b=at(e.x(),e.y());if(b!=null){click();press(b,(int)e.x()+4,(int)e.y()+4);}}return true;}
    @Override public boolean mouseScrolled(double x,double y,double sideways,double up){if(name==null)return false;shut();VIEW.zoom((int)Math.signum(up),width);return true;}

    // ---- drawing ----
    @Override public void extractBackground(GuiGraphicsExtractor g){if(name==null){g.fill(0,0,width,height,BACK);return;}Sight v=state().sight();VIEW.look(v.x(),v.y(),v.z(),v.radius());VIEW.draw(g,width,height);}
    private void centre(GuiGraphicsExtractor g,String s,int y,int back,int color){String t=cut(s,width-40);int w=font.width(t)+12;g.fill((width-w)/2,y,(width+w)/2,y+14,back);g.text(font,t,(width-w)/2+6,y+3,color);}
    @Override public void extractRenderState(GuiGraphicsExtractor g){
        State s=state();int mx=(int)minecraft.mouseHandler.getScaledXPos(minecraft.getWindow()),my=(int)minecraft.mouseHandler.getScaledYPos(minecraft.getWindow());
        if(name==null){int y=TOP+10;for(String t:new String[]{Tr.of("ここには、まだ村がありません。"),Tr.of("村コア (板材8枚でチェスト1個を囲んで作る) を地面に置くと、"),Tr.of("最初の住民が来て、村が始まります。")}){g.text(font,Tr.show(t),12,y,TEXT);y+=14;}
            // The recipe, as on a crafting table.
            y+=6;for(int i=0;i<9;i++){int x=12+i%3*20,z=y+i/3*20;g.fill(x,z,x+18,z+18,PANEL);g.fakeItem(new ItemStack(i==4?net.minecraft.world.item.Items.CHEST:net.minecraft.world.item.Items.OAK_PLANKS),x+1,z+1);}g.text(font,"→",80,y+25,TEXT);g.fill(96,y+20,114,y+38,PANEL);g.fakeItem(new ItemStack(CoreContent.CORE_ITEM),97,y+21);superRender(g);return;}
        if(!VIEW.seen())centre(g,Tr.of("この村の図は、近くへ行くと描かれます。"),height/2-20,ALWAYS,DIM);
        boolean free=menu.isEmpty()&&!moved&&!words(mx,my)&&children().stream().noneMatch(c->c.isMouseOver(mx,my));Building b=on!=null?on:free?at(mx,my):null;if(b!=null){VIEW.outline(g,width,height,b.box(),0xF0FFD34D);if(on==null){int w=wide(b.label())+8,x=Math.min(mx+8,width-w-2),y=Math.max(2,my-14);g.fill(x,y,x+w,y+13,ALWAYS);g.text(font,Tr.show(b.label()),x+4,y+3,TEXT);}}
        // What cannot wait stands in the middle above, the answer to what was pressed under it.
        int y=M+H+6;if(!s.sight().urgent().isEmpty()){centre(g,s.sight().urgent(),y,URGENT,0xFFFFFFFF);y+=17;}
        if(!s.answer().isEmpty())for(var l:font.split(Tr.text(s.answer()),Math.min(width-60,300))){int w=font.width(l)+10;g.fill((width-w)/2,y,(width+w)/2,y+12,ALWAYS);g.text(font,l,(width-w)/2+5,y+2,s.done()?GOOD:BAD);y+=12;}
        int x=newsX(),w=newsW(),top=newsY();g.fill(x,top,x+w,top+38,words(mx,my)&&my<top+38?0xC4182430:Plate.BAND);var list=s.sight().news();if(s.sight().fresh()>0)right(g,Tr.of("新しい物 %s件",s.sight().fresh()),x+w-4,top+4,NEW);
        if(list.isEmpty())g.text(font,Tr.show(Tr.of("まだ何もありません")),x+4,top+16,DIM);
        // Two lines: the latest in full if it needs both, or else the latest two.
        int n=0;for(var one:list){var l=font.split(Tr.text(one.text()),w-8);if(n>0&&l.size()>1){g.text(font,cut(one.text(),w-8),x+4,top+26,one.fresh()?TEXT:DIM);break;}for(int i=0;i<l.size()&&n<2;i++)g.text(font,l.get(i),x+4,top+16+n++*10,one.fresh()?TEXT:DIM);if(n>=2)break;}
        var tip=tip();if(!tip.isEmpty()){int t=top+38+GAP;g.fill(x,t,x+w,t+tipH(),words(mx,my)&&my>=t?0xC4182430:Plate.BAND);for(int i=0;i<tip.size();i++)g.text(font,tip.get(i),x+4,t+3+i*10,GOLD);}
        superRender(g);if(menu.isEmpty())return;
        g.nextStratum();g.fill(menuX,menuY,menuX+menuW,menuY+14+menu.size()*H,MENU);g.text(font,Tr.show(title),menuX+4,menuY+3,GOLD);if(!note.isEmpty())right(g,note,menuX+menuW-4,menuY+3,DIM);for(Plate p:menu)p.extractRenderState(g);
    }
    private void superRender(GuiGraphicsExtractor g){super.extractRenderState(g);}
}
