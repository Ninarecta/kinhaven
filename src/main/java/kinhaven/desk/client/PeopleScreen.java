package kinhaven.desk.client;

import com.mojang.blaze3d.platform.InputConstants;
import kinhaven.Tr;
import kinhaven.desk.DeskPayloads;
import kinhaven.desk.DeskPayloads.Person;
import kinhaven.resident.Race;
import kinhaven.work.Role;
import kinhaven.work.Vigor;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.world.item.ItemStack;

/** On the left how many people have each job, on the right who they are, and under that everything about one of them. */
public final class PeopleScreen extends DeskPage {
    public static final int HEAD=17,ROW=14;private static final int ALL=-1,ONLY=-2;
    /** A job, or {@code ALL}, or {@code ONLY}: those who live in one house. */
    private static int shown=ALL;private static Set<UUID> only=Set.of();private static UUID chosen;private static String find="";
    /** Everybody again, after one house. */
    static void all(){if(shown==ONLY&&!kept)shown=ALL;kept=false;}
    private static boolean kept;
    /** Shows those who live in one house. */
    static void only(List<UUID> who){only=Set.copyOf(who);shown=ONLY;kept=true;find="";chosen=who.isEmpty()?null:who.getFirst();}
    private final Button[] less=new Button[Role.values().length],more=new Button[Role.values().length];private Button suit,all,job,fixed;private EditBox search;private int first;
    PeopleScreen(){super(PEOPLE,Tr.of("住民"));}
    private static List<Person> people(){return state().people();}
    private static boolean good(Person p){return p.race()>=0&&Vigor.gifted(Race.of(p.race()),Role.values()[p.role()]);}
    private static int count(int r){return (int)people().stream().filter(p->p.role()==r&&!p.child()).count();}
    private static int gifted(int r){return (int)people().stream().filter(p->p.role()==r&&!p.child()&&good(p)).count();}
    private List<Person> list(){return people().stream().filter(p->!find.isEmpty()?Tr.show(p.name()).toLowerCase(Locale.ROOT).contains(find):shown==ALL||(shown==ONLY?only.contains(p.id()):p.role()==shown)).toList();}
    private static Person person(){for(Person p:people())if(p.id().equals(chosen))return p;return null;}
    public int mid(){return width*43/100;}
    private int row(){return Math.clamp((bottom()-TOP-HEAD-24)/Role.values().length,13,19);}
    /** What is said about the one who is chosen. */
    private List<net.minecraft.util.FormattedCharSequence> detail(){Person p=person();if(p==null)return List.of();List<net.minecraft.util.FormattedCharSequence> out=new java.util.ArrayList<>();for(String s:words(p))out.addAll(font.split(Tr.text(s),width-mid()-20));return out;}
    /** The list ends where that begins, but never so high that nobody is left in it. */
    private int listEnd(){int n=detail().size();return n==0?bottom()-18:Math.max(bottom()-n*10-28,TOP+HEAD+14+4*ROW);}
    private int rows(){return Math.max(1,(listEnd()-TOP-HEAD-14)/ROW);}
    /** The middle of a line on the right, for tests. */
    public static int rowAt(int i){return TOP+HEAD+14+i*ROW+ROW/2;}
    @Override void build(){
        int plus=mid()-60;for(int i=1;i<less.length;i++){int k=i,y=TOP+HEAD+i*row(),h=row()-1;less[i]=button("-",plus-42,y,15,h,()->DeskClient.ask(DeskPayloads.CREW,false,new int[]{k,-1}));more[i]=button("+",plus,y,15,h,()->DeskClient.ask(DeskPayloads.CREW,false,new int[]{k,1}));}
        int w=(mid()-16)/2;suit=button(Tr.of("得意な人に任せる"),8,bottom()-21,w,18,()->{if(sure!=1){sure=1;buttons();return;}sure=-1;DeskClient.ask(DeskPayloads.SUIT,false,new int[0]);});all=button(Tr.of("全員を見る"),12+w,bottom()-21,w,18,()->show(ALL));
        int x=mid()+4,s=Math.min(90,(width-4-x)*4/10);search=addRenderableWidget(new EditBox(font,width-8-s,TOP+2,s,12,Tr.text(Tr.of("名前で探す"))));search.setHint(Tr.text(Tr.of("名前で探す")));search.setMaxLength(24);search.setValue(find);search.setResponder(t->{find=t.strip().toLowerCase(Locale.ROOT);first=0;});
        int half=(width-16-x)/2;job=button("",x+4,bottom()-19,half,16,()->turn(1));fixed=button("",x+8+half,bottom()-19,half,16,()->{Person p=person();if(p!=null)DeskClient.fix(p.id(),!p.fixed());});
    }
    private void show(int what){shown=what;first=0;if(!find.isEmpty()){find="";search.setValue("");}}
    /** The next job for the one who is chosen, or the one before. */
    private void turn(int by){Person p=person();if(p!=null)DeskClient.role(p.id(),Math.floorMod(p.role()+by,Role.values().length));}
    /** For tests. */
    public void choose(UUID who){chosen=who;buttons();}
    public void job(int role){show(role);buttons();}
    @Override void buttons(){
        if(suit==null)return;boolean mine=mine();for(int i=1;i<less.length;i++){less[i].active=mine&&count(i)>0;more[i].active=mine&&count(0)>0;}suit.active=mine&&people().size()>1;suit.setMessage(Tr.text(sure==1?Tr.of("入れ替えますか？"):Tr.of("得意な人に任せる")));all.active=shown!=ALL||!find.isEmpty();
        Person p=person();job.setVisible(p!=null);fixed.setVisible(p!=null);if(p!=null){job.active=mine&&!p.child();job.setMessage(Tr.text(Tr.of("担当: %s",Role.values()[p.role()].label)));fixed.active=mine&&!p.child();fixed.setMessage(Tr.text(p.fixed()?Tr.of("担当を固定: する"):Tr.of("担当を固定: しない")));}first=Math.clamp(first,0,Math.max(0,list().size()-rows()));
    }
    @Override public boolean mouseScrolled(double x,double y,double sideways,double up){first=Math.clamp(first-(int)Math.signum(up)*2,0,Math.max(0,list().size()-rows()));return true;}
    @Override public boolean mouseClicked(MouseButtonEvent e,boolean twice){
        if(e.button()==InputConstants.MOUSE_BUTTON_RIGHT&&job.isActive()&&job.isVisible()&&job.isMouseOver(e.x(),e.y())){click();turn(-1);return true;}if(super.mouseClicked(e,twice))return true;setFocused(null);
        int i=(int)Math.floor((e.y()-TOP-HEAD)/row());if(e.x()>=4&&e.x()<mid()&&i>=0&&i<Role.values().length){click();show(i);return true;}
        i=(int)Math.floor((e.y()-TOP-HEAD-14)/ROW);if(e.x()>=mid()+4&&e.x()<width-4&&i>=0&&i<rows()&&first+i<list().size()){click();choose(list().get(first+i).id());return true;}return false;
    }
    private static String about(Role r){return switch(r){case ANY->Tr.of("空いている仕事をします。");case FARMER->Tr.of("畑を育て、食べ物を作ります。");case WOOD->Tr.of("木を切り、苗を植えます。");case MINER->Tr.of("石と鉱石を掘ります。");case BUILDER->Tr.of("家や倉庫を建てます。");case SMITH->Tr.of("道具と、頼んだ物を作ります。");case GUARD->Tr.of("村を守り、隊商の護衛もします。");case MASON->Tr.of("建築の石とガラスを焼きます。");case SCHOLAR->Tr.of("集会所で研究をします。");case SHEPHERD->Tr.of("羊の毛を刈ります。");};}
    @Override public void extractRenderState(GuiGraphicsExtractor g){
        var s=state();int m=mid(),mx=(int)minecraft.mouseHandler.getScaledXPos(minecraft.getWindow()),my=(int)minecraft.mouseHandler.getScaledYPos(minecraft.getWindow());g.fill(4,TOP,m,bottom(),PANEL);g.fill(m+4,TOP,width-4,bottom(),PANEL);int plus=m-60,grown=(int)people().stream().filter(p->!p.child()).count();
        head(g,Tr.of("大人 %s人、今手が空いている人 %s人",grown,s.more().idle()),s.more().idle()>0?GOLD:GOOD);
        g.text(font,Tr.show(Tr.of("担当")),10,TOP+5,DIM);String t=Tr.show(Tr.of("人数"));g.text(font,t,plus-13-font.width(t)/2,TOP+5,DIM);right(g,Tr.of("得意##列"),m-6,TOP+5,DIM);String hint="";
        for(int i=0;i<less.length;i++){
            int y=TOP+HEAD+i*row(),in=y+(row()-9)/2,n=count(i),want=i<s.more().crew().length?s.more().crew()[i]:-1;if(shown==i&&find.isEmpty())g.fill(4,y,m,y+row()-1,0xFF2E4A6B);if(mx>=4&&mx<m&&my>=y&&my<y+row())hint=Role.values()[i].label+": "+about(Role.values()[i]);
            g.text(font,cut(Role.values()[i].label,plus-54),10,in,n==0?DIM:TEXT);t=want>n?n+"/"+want:Integer.toString(n);g.text(font,t,plus-13-font.width(t)/2,in,want>n?BAD:n==0?DIM:TEXT);if(i>0&&n>0)right(g,Integer.toString(gifted(i)),m-8,in,gifted(i)==n?GOOD:GOLD);
        }
        int x=m+10,w=width-10-x;var l=list();String who=!find.isEmpty()?Tr.of("見つかった人 %s人",l.size()):shown==ALL?Tr.of("全員 %s人",l.size()):shown==ONLY?Tr.of("この家に住む人 %s人",l.size()):Tr.of("%s %s人",Role.values()[shown].label,l.size());g.text(font,cut(who,search.getX()-x-4),x,TOP+5,TEXT);
        boolean roles=!find.isEmpty()||shown<0;int a=x+w*30/100,b=a+(roles?w*24/100:0),c=b+w*19/100,d=c+w*(roles?15:14)/100,y=TOP+HEAD+3;g.text(font,Tr.show(Tr.of("名前")),x,y,DIM);if(roles)g.text(font,Tr.show(Tr.of("担当")),a,y,DIM);g.text(font,Tr.show(Tr.of("道具")),b,y,DIM);g.text(font,Tr.show(Tr.of("元気")),c,y,DIM);g.text(font,Tr.show(roles?Tr.of("満腹"):Tr.of("今")),d,y,DIM);
        if(people().isEmpty())g.text(font,cut(s.coming()>0?Tr.of("もうすぐ来ます。"):Tr.of("住民はまだいません。村の画面から呼べます。"),w),x,y+14,GOLD);else if(l.isEmpty())g.text(font,Tr.show(Tr.of("だれもいません")),x,y+14,DIM);
        for(int i=0;i<rows()&&first+i<l.size();i++){
            Person p=l.get(first+i);int top=TOP+HEAD+14+i*ROW;y=top+3;if(p.id().equals(chosen))g.fill(m+4,top,width-4,top+ROW,0xFF2E4A6B);else if(mx>=m+4&&mx<width-4&&my>=top&&my<top+ROW)g.fill(m+4,top,width-4,top+ROW,0x20FFFFFF);
            g.text(font,cut(p.name(),a-x-(p.fixed()?12:4)),x,y,p.child()?DIM:TEXT);if(p.fixed())lock(g,a-10,y-2);if(roles)g.text(font,cut(p.child()?Tr.of("子供"):Role.values()[p.role()].label,b-a-3),a,y,p.role()==0||p.child()?DIM:good(p)?GOOD:GOLD);
            ItemStack tool=stack(p.tool());if(!tool.isEmpty()){g.pose().pushMatrix();g.pose().translate(b,top+1);g.pose().scale(.75F);g.fakeItem(tool,0,0);g.pose().popMatrix();if(tool.isDamageableItem())g.text(font,p.left()+"%",b+13,y,p.left()<15?BAD:DIM);}
            if(!p.child())g.text(font,"+"+p.vigor()+"%",c,y,p.vigor()>=30?GOOD:TEXT);if(roles)g.text(font,Integer.toString(p.fullness()),d,y,p.fullness()<=10?BAD:TEXT);else g.text(font,cut(p.doing(),width-10-d),d,y,DIM);
        }
        bar(g,width-4,TOP+HEAD+14,rows()*ROW,first,rows(),l.size());y=listEnd();g.fill(m+8,y,width-8,y+1,0x40FFFFFF);y+=4;Person p=person();
        if(p==null)g.text(font,cut(Tr.of("人を押すと、くわしく見られます。"),w),x,y+2,DIM);else for(var f:detail()){if(y>bottom()-29)break;g.text(font,f,x,y,TEXT);y+=10;}
        foot(g,!hint.isEmpty()?hint:Tr.of("左で人数を決め、仕事を押すと右にその人たちが出ます。決めた人数は、だれかがいなくなっても「おまかせ」の人で埋まります。"));super.extractRenderState(g);
    }
    private static List<String> words(Person p){
        Race r=p.race()<0?null:Race.of(p.race());int has=p.comfort(),n=Integer.bitCount(has);List<String> out=new java.util.ArrayList<>();out.add(Tr.of("%s: %s、満腹 %s",p.name()+(p.child()?Tr.of(" (子供)"):""),p.doing(),p.fullness()));if(r==null)return out;
        out.add(Tr.of("%s  得意: %s  寝床: %s%s%s",r.label,Vigor.jobs(r),"★".repeat(n),"☆".repeat(3-n),n==3?"":Tr.of(" (%sが足りない)",Tr.list(Stream.of((has&1)==0?Tr.of("広さ"):"",(has&2)==0?Tr.of("明かり"):"",(has&4)==0?Tr.of("飾り2種類"):"").filter(x->!x.isEmpty()).toList()))));
        if(p.role()==Role.GUARD.ordinal())out.add(p.gear().isEmpty()?Tr.of("防具と弓: なし (倉庫に入れると、自分で取りに行きます)"):Tr.of("防具と弓：%s",p.gear()));
        out.add(Tr.of("好物: %s%s",Vigor.foods(r),p.treat()?Tr.of("  今日は食べました"):""));return out;
    }
    /** A small padlock. */
    private static void lock(GuiGraphicsExtractor g,int x,int y){g.fill(x,y+4,x+8,y+10,GOLD);g.fill(x+1,y+1,x+2,y+4,GOLD);g.fill(x+2,y,x+6,y+1,GOLD);g.fill(x+6,y+1,x+7,y+4,GOLD);}
}
