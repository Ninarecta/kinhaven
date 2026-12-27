package kinhaven.desk.client;

import kinhaven.build.Design;
import kinhaven.build.Halls;
import kinhaven.build.Planner;
import kinhaven.build.Study;
import kinhaven.build.Works;
import kinhaven.desk.DeskPayloads;
import kinhaven.desk.DeskPayloads.Person;
import kinhaven.desk.DeskPayloads.Place;
import kinhaven.desk.DeskPayloads.Remote;
import kinhaven.desk.DeskPayloads.State;
import kinhaven.desk.DeskPayloads.Stock;
import kinhaven.map.client.MapScreen;
import kinhaven.trade.client.TradeScreen;
import kinhaven.work.Role;
import kinhaven.work.Sites;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;

/** Everything about one village on six pages. */
public final class DeskScreen extends Screen {
    private static final int BACK=0xFF23262D,PANEL=0xF2101216,TEXT=0xFFE8E8E8,DIM=0xFFA8ACB4,GOOD=0xFF9BE28A,BAD=0xFFFF6B5E,GOLD=0xFFFFD34D;
    public static final int VILLAGE=0,PEOPLE=1,PLACES=2,BUILDINGS=3,STUDIES=4,TRADE=5,TOP=28,ROW=16;
    private static final String[] PAGES={"村","住民","仕事場","建築","研究","交易"};
    private static int page=VILLAGE;
    /** The middle of a line of the people page. */
    public static int rowAt(int i){return TOP+22+i*ROW;}
    /** What a row says about somebody takes the place of the last answer. */
    private boolean told;
    private int first,waited,sure=-1;private final Button[] pages=new Button[6];private Button call,build,raids,suit,friends,goods;private final Half[] halves={new Half(false),new Half(true)};
    public DeskScreen(){super(Component.literal("村"));}
    private State state(){return DeskClient.state;}
    public void turn(int to){page=to;first=0;sure=-1;DeskClient.state=DeskClient.state.silent();rebuildWidgets();}
    @Override public boolean isPauseScreen(){return false;}
    @Override public boolean keyPressed(KeyEvent e){if(DeskClient.KEY.matches(e)){onClose();return true;}return super.keyPressed(e);}

    /** A pit or a wood: what is chosen here, but not sent yet. */
    private final class Half {
        final boolean wood;int[] set;boolean known;int x,w;Button[] choices=new Button[0];Button place,change,pause,remove,show;
        Half(boolean wood){this.wood=wood;set=wood?new int[]{Sites.REACH,0,Sites.LOGS,0}:new int[]{Sites.TUNNEL,48,Sites.STONES,0};}
        String name(){return wood?"伐採場":"採掘場";}
        void learn(){Place p=state().place(wood);if(p!=null&&!known){set=p.set().clone();known=true;}if(p==null){known=false;if(set[0]==0)set[0]=wood?Sites.REACH:Sites.WIDE;}}
        private Button small(String s,int column,int row,Runnable r){int half=(w-12)/2;return addRenderableWidget(Button.builder(Component.literal(s),b->r.run()).bounds(x+4+column*(half+4),TOP+64+row*21,half,19).build());}
        private void next(int i,List<Integer> of){int at=of.indexOf(set[i]);set[i]=of.get((at+1)%of.size());if(!wood&&i==0&&at==0)set[1]=Sites.DEEP;if(!wood&&set[0]==Sites.TUNNEL){if(i==0)set[1]=48;}else if(!wood&&i==0&&set[1]>Sites.deepest(set[0]))set[1]=Sites.DEPTHS.stream().filter(d->d<=Sites.deepest(set[0])).max(Integer::compare).orElse(8);sure=-1;}
        void init(){
            w=(width-12)/2;x=wood?8+w:4;
            if(wood)choices=new Button[]{small("",0,0,()->next(0,Sites.REACHES)),small("",1,0,()->next(2,Sites.LOG_GOALS))};
            else choices=new Button[]{small("",0,0,()->next(0,Sites.WAYS)),small("",1,0,()->{if(set[0]==Sites.TUNNEL){next(1,Sites.TUNNELS);return;}Place p=state().place(false);int most=set[0]==0&&p!=null?Sites.deepest(p.wx(),p.wz()):Sites.deepest(set[0]);next(1,Sites.DEPTHS.stream().filter(d->d<=most).toList());}),small("",0,1,()->next(2,Sites.STONE_GOALS)),small("",1,1,()->set[3]=1-set[3])};
            place=small("",0,2,()->{Place p=state().place(wood);int k=wood?1:0;if(p!=null&&!p.finished()&&sure!=k){sure=k;return;}sure=-1;if(set[0]==0){set[0]=wood?Sites.REACH:Sites.WIDE;if(!wood)set[1]=Math.min(set[1],Sites.deepest(set[0]));}DeskClient.ask(DeskPayloads.PLACE,wood,set);});
            change=small("設定を変える",1,2,()->DeskClient.ask(DeskPayloads.SET,wood,set));pause=small("",0,3,()->DeskClient.ask(DeskPayloads.PAUSE,wood,set));
            remove=small("",1,3,()->{int k=wood?3:2;if(sure!=k){sure=k;return;}sure=-1;known=false;DeskClient.ask(DeskPayloads.REMOVE,wood,set);});
            show=small("範囲を光らせる",0,4,()->{DeskClient.ask(DeskPayloads.SHOW,wood,set);onClose();});
        }
        private String goal(){return set[2]>=Sites.ENDLESS?"入るだけ":set[2]+"個まで";}
        void tick(){
            learn();Place p=state().place(wood);boolean mine=state().mine();String[] s=wood?new String[]{p!=null&&set[0]==0?"範囲: "+p.wx()+"×"+p.wz():"広さ: "+set[0]+"ブロック","原木: "+goal()}:new String[]{p!=null&&set[0]==0?"範囲: "+p.wx()+"×"+p.wz():set[0]==Sites.TUNNEL?"掘り方: 坑道":"広さ: "+set[0]+"×"+set[0],kinhaven.survey.client.SurveyScreen.depth(set[1]),"丸石: "+goal(),set[0]==Sites.TUNNEL||set[3]!=0?"鉱石: 全部":"鉱石: 銅・鉄・石炭"};
            for(int i=0;i<choices.length;i++){choices[i].setMessage(Component.literal(s[i]));choices[i].active=mine;}if(set[0]==0)choices[0].active=false;if(!wood&&set[0]==Sites.TUNNEL)choices[3].active=false;
            place.setMessage(Component.literal(p==null?"ここに作る":sure==(wood?1:0)?"本当に移す":"ここへ移す"));place.active=mine;change.active=mine&&p!=null&&!java.util.Arrays.equals(p.set(),set);
            pause.setMessage(Component.literal(p!=null&&p.paused()?"再開する":"休みにする"));pause.active=mine&&p!=null&&!p.finished();remove.setMessage(Component.literal(sure==(wood?3:2)?"本当にやめる":"やめる"));remove.active=mine&&p!=null;show.active=p!=null;
        }
        void draw(GuiGraphicsExtractor g){
            Place p=state().place(wood);g.fill(x,TOP,x+w,height-30,PANEL);g.text(font,name()+(p==null?"":"  "+p.x()+", "+p.y()+", "+p.z()),x+6,TOP+6,TEXT);
            String text=p!=null?p.text():wood?"測量の縄で角から角を選ぶか、森の中に立って「ここに作る」を押します。":"測量の縄で角から角を選ぶか、掘りたい方を向いて「ここに作る」を押します。";int y=TOP+20;
            for(var l:font.split(Component.literal(text),w-12)){if(y>TOP+52)break;g.text(font,l,x+6,y,p==null?DIM:p.paused()||p.finished()?GOLD:GOOD);y+=11;}
        }
    }
    /** What the carpenters are at, and how far the village may grow by itself. */
    private final class Growth {
        private static final String[] NAMES={"進め方","家","倉庫","畑","住民の上限","残す原木","残す丸石","家の形","新しい住民","手伝い","鉄の道具","材料","木の種類"};
        private static final int[] ORDER={Works.MODE,Works.REAL,Works.HOUSES,Works.STYLE,Works.STORES,Works.FIELDS,Works.LOGS,Works.STONES,Works.CAP,Works.GUESTS,Works.HELP,Works.IRON,Works.TREES};
        int[] rules=new int[0];int sent;Button allow,elsewhere,refuse,show,clear,forget,needs;final Button[] orders=new Button[3],choices=new Button[ORDER.length];int w;
        private DeskPayloads.Growth now(){return state().growth();}
        private Button small(String s,int x,int y,int wide,Runnable r){return addRenderableWidget(Button.builder(Component.literal(s),b->r.run()).bounds(x,y,wide,19).build());}
        private void decide(int what){sure=-1;DeskClient.ask(DeskPayloads.DECIDE,false,new int[]{what});}
        /** Left goes on to the next choice, right back to the one before. */
        private void change(int i,int by){if(rules.length==0)return;sure=-1;var of=new ArrayList<>(Works.CHOICES.get(i));if(i==Works.IRON&&(state().hall().known()>>Study.DIAMOND.ordinal()&1)==0){of.remove(Integer.valueOf(2));if(rules[i]==2)rules[i]=1;}if(i==Works.STYLE)for(var h:now().houses())of.add(h.style());rules[i]=of.get(Math.floorMod(of.indexOf(rules[i])+by,of.size()));sent=waited;DeskClient.ask(DeskPayloads.RULES,false,rules);tick();}
        void init(){
            w=(width-12)/2;int half=(w-12)/2,x=8,z=x+half+4,y=TOP+88;allow=small("許可する",x,y,half,()->decide(Planner.ALLOW));elsewhere=small("別の場所にする",z,y,half,()->decide(Planner.ELSEWHERE));
            refuse=small("",x,y+21,half,()->{if(now().stage()==3&&sure!=9){sure=9;return;}decide(Planner.REFUSE);});show=small("場所を光らせる",z,y+21,half,()->{DeskClient.ask(DeskPayloads.SHOW_PLAN,false,new int[0]);onClose();});
            int third=(w-16)/3;String[] names={"家を頼む","倉庫を頼む","畑を頼む"};for(int i=0;i<3;i++){int k=i;orders[i]=small(names[i],x+i*(third+4),y+42,third,()->DeskClient.ask(DeskPayloads.ORDER,false,new int[]{k}));}
            clear=small("",x,y+63,w-8,()->DeskClient.ask(DeskPayloads.CLEAR_AREA,false,new int[0]));
            for(int k=0;k<ORDER.length;k++){int i=ORDER[k];choices[k]=small("",12+w+k%2*(half+4),TOP+18+k/2*20,half,()->change(i,1));}
            needs=small("材料の一覧",16+w+half,TOP+138,half,()->minecraft.gui.setScreen(new NeedScreen()));
            forget=small("",12+w,TOP+158,w-8,()->{if(sure!=10){sure=10;return;}sure=-1;DeskClient.ask(DeskPayloads.FORGET,false,new int[]{rules[Works.STYLE]});sent=waited-31;});
        }
        private String house(int style){for(var h:now().houses())if(h.style()==style)return h.name();return null;}
        boolean back(double x,double y){for(int k=0;k<ORDER.length;k++)if(choices[k]!=null&&choices[k].active&&choices[k].isMouseOver(x,y)){change(ORDER[k],-1);return true;}return false;}
        private String word(int i){
            int n=rules[i];return switch(i){case Works.MODE->n==Works.OFF?"頼んだ物だけ":n==Works.ASK?"許可してから":"自動";case Works.REAL->n==0?"原木と丸石":"見た目どおり";case Works.TREES->n==0?"見た目どおり":"ある木で";case Works.HOUSES,Works.STORES,Works.FIELDS->n>=Works.ENDLESS?"何軒でも":"あと"+Math.max(0,n-now().built()[i-Works.HOUSES])+" (全部で"+n+")";case Works.CAP->n==0?state().limit()+"人":n+"人";case Works.LOGS,Works.STONES->n+"個";case Works.STYLE->n<Design.STYLES.size()?Design.STYLES.get(n):house(n)==null?Design.STYLES.getFirst():house(n);case Works.GUESTS->n==0?"呼ばない":"来てよい";case Works.HELP->n==0?"しない":"する";case Works.IRON->n==0?"作らない":n==1||(state().hall().known()>>Study.DIAMOND.ordinal()&1)==0?"作る":"ダイヤも作る";default->n==0?"作らない":"作る";};
        }
        void tick(){
            if(allow==null)return;var g=now();if(g.rules().length==Works.CHOICES.size()&&(rules.length==0||waited-sent>30))rules=g.rules().clone();boolean mine=state().mine();allow.active=mine&&g.stage()==1;elsewhere.active=mine&&(g.stage()==1||g.stage()==2);refuse.active=mine&&g.stage()>0;
            refuse.setMessage(Component.literal(g.stage()==1?"今はいらない":sure==9?"本当にやめる":"やめる"));show.active=g.stage()>0||g.area();needs.active=!g.needs().isEmpty();for(Button b:orders)b.active=mine&&g.stage()<2;clear.setMessage(Component.literal(g.area()?"建ててよい範囲をなくす":"範囲は測量の縄で決められます"));clear.active=mine&&g.area();
            String own=rules.length==0?null:house(rules[Works.STYLE]);forget.active=mine&&own!=null;forget.setMessage(Component.literal(own==null?"自分で建てた家は測量の縄で登録できます":sure==10?"本当に「"+own+"」の登録を消す":"「"+own+"」の登録を消す"));
            for(int k=0;k<ORDER.length;k++){choices[k].active=mine&&rules.length>0;if(rules.length>0)choices[k].setMessage(Component.literal(NAMES[ORDER[k]]+": "+word(ORDER[k])));}
        }
        void draw(GuiGraphicsExtractor g){
            g.fill(4,TOP,4+w,height-30,PANEL);g.fill(8+w,TOP,8+2*w,height-30,PANEL);g.text(font,"建築",10,TOP+6,TEXT);g.text(font,"どこまで進めてよいか",14+w,TOP+6,TEXT);int y=TOP+20,color=now().stage()==1?GOLD:now().stage()==0?DIM:GOOD;
            for(var l:font.split(Component.literal(now().text()),w-12)){if(y>TOP+76)break;g.text(font,l,10,y,color);y+=11;}
        }
    }
    private final Growth growth=new Growth();
    /** The hall, the stage of the village, and what can be found out. */
    private static Study chosen=Study.STOREYS;
    private final class Hall {
        int w;Button plan,stage,houses,stores,roads,begin,coins;final Button[] all=new Button[Study.ALL.size()];
        private DeskPayloads.Hall now(){return state().hall();}
        private Button small(String s,int x,int y,int wide,Runnable r){return addRenderableWidget(Button.builder(Component.literal(s),b->r.run()).bounds(x,y,wide,19).build());}
        private boolean known(Study s){return (now().known()>>s.ordinal()&1)!=0;}
        void init(){
            w=(width-12)/2;int half=(w-12)/2,x=8,y=TOP+76;
            plan=small("設計図を使って、この近くに建てる",x,y,w-8,()->{DeskClient.ask(DeskPayloads.HALL,false,new int[0]);});stage=small("",x,y+21,w-8,()->DeskClient.ask(DeskPayloads.STAGE,false,new int[0]));
            houses=small("",x,y+42,w-8,()->DeskClient.ask(DeskPayloads.BETTER,false,new int[]{0}));stores=small("",x,y+63,w-8,()->DeskClient.ask(DeskPayloads.BETTER,false,new int[]{1}));
            roads=small("",x,y+84,w-8,()->{int[] r=state().growth().rules().clone();if(r.length!=Works.CHOICES.size())return;r[Works.ROADS]=1-r[Works.ROADS];DeskClient.ask(DeskPayloads.RULES,false,r);});
            for(Study s:Study.ALL){int i=s.ordinal();all[i]=addRenderableWidget(Button.builder(Component.empty(),b->{chosen=s;tick();}).bounds(12+w+i%2*(half+4),TOP+17+i/2*17,half,16).build());}
            begin=small("",12+w,y+98,half,()->{if(now().now()>=0)DeskClient.ask(DeskPayloads.PAUSE_STUDY,false,new int[0]);else DeskClient.ask(DeskPayloads.STUDY,false,new int[]{chosen.ordinal(),0});});coins=small("",16+w+half,y+98,half,()->DeskClient.ask(DeskPayloads.STUDY,false,new int[]{chosen.ordinal(),1}));
        }
        private String mark(Study s){return known(s)?"済":now().now()==s.ordinal()?now().percent()[s.ordinal()]+"%":now().stage()<s.stage?Halls.STAGES[s.stage]+"で":now().percent()[s.ordinal()]>=0?"中断":"";}
        private int[] have(){int at=0;for(Study s:Study.ALL){if(s==chosen)return java.util.Arrays.copyOfRange(now().have(),at,at+s.cost.size());at+=s.cost.size();}return new int[0];}
        void tick(){
            var n=now();boolean mine=state().mine(),ready=n.percent().length==Study.ALL.size();plan.active=mine&&n.plan();boolean up=n.stage()<n.level();stage.active=mine&&up;stage.setMessage(Component.literal(up?"「"+Halls.STAGES[n.stage()+1]+"」にする":"段階: "+Halls.STAGES[n.stage()]));
            houses.active=mine&&n.houses()>0;houses.setMessage(Component.literal(n.houses()<0?"家を良くする (研究「二階建て」)":"近くの家を良くする (あと"+n.houses()+"軒)"));stores.active=mine&&n.stores()>0;stores.setMessage(Component.literal(n.stores()<0?"倉庫を良くする (研究「大きな倉庫」)":"近くの倉庫を良くする (あと"+n.stores()+"軒)"));
            int[] r=state().growth().rules();boolean on=r.length>Works.ROADS&&r[Works.ROADS]==1;roads.active=mine&&known(Study.ROADS)&&r.length>0;roads.setMessage(Component.literal(!known(Study.ROADS)?"道を作る (研究「石畳の道」)":on?"道: 作る":"道: 作らない"));
            for(Study s:Study.ALL){String m=ready?mark(s):"";all[s.ordinal()].setMessage(Component.literal(s.label+(m.isEmpty()?"":" "+m)));all[s.ordinal()].active=s!=chosen;}
            int i=chosen.ordinal();boolean may=mine&&ready&&n.now()<0&&!known(chosen)&&n.stage()>=chosen.stage,paid=ready&&n.percent()[i]>=0;boolean enough=true;int k=0;int[] have=ready?have():new int[0];if(ready)for(int need:chosen.cost.values())enough&=have[k++]>=need;
            begin.setMessage(Component.literal(n.now()>=0?"研究を中断する":paid&&!known(chosen)?"続きを始める":"材料で始める"));begin.active=n.now()>=0?mine:may&&(paid||enough);coins.setMessage(Component.literal(ready?n.price()[i]+"コインで":""));coins.active=may&&!paid;
        }
        void draw(GuiGraphicsExtractor g){
            g.fill(4,TOP,4+w,height-30,PANEL);g.fill(8+w,TOP,8+2*w,height-30,PANEL);g.text(font,"集会所",10,TOP+6,TEXT);g.text(font,"研究",14+w,TOP+6,TEXT);var n=now();int y=TOP+18;
            for(var l:font.split(Component.literal(n.text()),w-12)){if(y>TOP+66)break;g.text(font,l,10,y,n.stage()<n.level()?GOLD:GOOD);y+=11;}
            if(n.percent().length!=Study.ALL.size())return;y=TOP+106;for(var l:font.split(Component.literal(chosen.about),w-14)){if(y>TOP+138)break;g.text(font,l,14+w,y,TEXT);y+=11;}
            int x=12+w;y=TOP+141;int[] have=have();int k=0;for(var e:chosen.cost.entrySet()){int h=have[k++];g.fakeItem(new ItemStack(e.getKey()),x,y);String s=h+"/"+e.getValue();g.text(font,s,x+17,y+5,h>=e.getValue()?GOOD:BAD);x+=23+font.width(s);}
            g.text(font,"学者1人で"+chosen.days+"日ほど"+(n.stage()<chosen.stage?"。"+Halls.STAGES[chosen.stage]+"で研究できます":""),14+w,TOP+161,DIM);
        }
    }
    private final Hall hall=new Hall();
    @Override protected void init(){
        for(int i=0;i<6;i++){int k=i;pages[i]=addRenderableWidget(Button.builder(Component.literal(PAGES[i]),b->turn(k)).bounds(4+i*44,4,42,20).build());pages[i].active=i!=page;}
        addRenderableWidget(Button.builder(Component.literal("とじる"),b->onClose()).bounds(width-54,4,50,20).build());call=build=raids=suit=friends=goods=null;
        if(page==VILLAGE){
            call=addRenderableWidget(Button.builder(Component.literal("最初の住民を呼ぶ"),b->DeskClient.ask(DeskPayloads.CALL,false,new int[0])).bounds(8,TOP+34,116,20).build());
            build=addRenderableWidget(Button.builder(Component.literal("最初の建物を建てる"),b->DeskClient.ask(DeskPayloads.BUILD,false,new int[0])).bounds(128,TOP+34,116,20).build());
            friends=addRenderableWidget(Button.builder(Component.empty(),b->minecraft.gui.setScreen(new FriendScreen())).bounds(split()+8,height-94,width-split()-16,19).build());
            goods=addRenderableWidget(Button.builder(Component.literal("作る物を決める"),b->minecraft.gui.setScreen(new MakeScreen())).bounds(split()+8,height-73,width-split()-16,19).build());
            raids=addRenderableWidget(Button.builder(Component.empty(),b->{int[] r=state().growth().rules().clone();if(r.length!=Works.CHOICES.size())return;r[Works.RAIDS]=(r[Works.RAIDS]+1)%Works.CHOICES.get(Works.RAIDS).size();DeskClient.ask(DeskPayloads.RULES,false,r);}).bounds(split()+8,height-52,width-split()-16,19).build());
        }
        if(page==PEOPLE)suit=addRenderableWidget(Button.builder(Component.literal("得意な人に任せる"),b->{if(sure!=9){sure=9;b.setMessage(Component.literal("入れ替えますか？"));return;}sure=-1;b.setMessage(Component.literal("得意な人に任せる"));DeskClient.ask(DeskPayloads.SUIT,false,new int[0]);}).bounds(width-94,TOP+2,86,14).build());
        if(page==PLACES)for(Half h:halves)h.init();
        if(page==BUILDINGS)growth.init();if(page==STUDIES)hall.init();
        if(page==TRADE)addRenderableWidget(Button.builder(Component.literal("地図で選ぶ"),b->minecraft.gui.setScreen(new MapScreen())).bounds(8,height-52,80,20).build());
        buttons();
    }
    private void buttons(){
        State s=state();for(int i=1;i<6;i++)pages[i].active=i!=page&&s.village()>=0;
        if(suit!=null)suit.setVisible(s.mine()&&s.people().size()>1);
        if(call!=null){friends.setVisible(!s.friends().isEmpty());friends.setMessage(Component.literal("手伝う人: "+s.friends().stream().filter(f->f.helps()).count()+"人"));call.setVisible(s.mine()&&s.call());build.setVisible(s.mine()&&s.missing()!=0);build.setX(call.isVisible()?128:8);int[] r=s.growth().rules();boolean known=r.length==Works.CHOICES.size();raids.setVisible(s.village()>=0);goods.setVisible(s.village()>=0);raids.active=s.mine()&&known;raids.setMessage(Component.literal("襲撃: "+(known?kinhaven.raid.Might.NAMES[r[Works.RAIDS]]:"")));}if(page==PLACES&&halves[0].place!=null)for(Half h:halves)h.tick();if(page==BUILDINGS)growth.tick();if(page==STUDIES)hall.tick();
    }
    @Override public void tick(){if(++waited%20==0)DeskClient.ask(DeskPayloads.LOOK,false,new int[0]);buttons();}
    private int rows(){return Math.max(1,(height-34-TOP-16)/ROW);}
    private int length(){return page==PEOPLE?Math.max(0,state().people().size()-rows()):page==VILLAGE?Math.max(0,words().size()-(height-34-linesTop())/10):0;}
    @Override public boolean mouseScrolled(double x,double y,double sideways,double up){first=Math.clamp(first-(int)Math.signum(up)*(page==VILLAGE?3:1),0,length());return true;}
    private int roleX(){return width*27/100;}
    @Override public boolean mouseClicked(MouseButtonEvent e,boolean twice){
        if(page==PEOPLE&&state().mine()){int i=(int)Math.floor((e.y()-TOP-16)/ROW);if(i>=0&&i<rows()&&first+i<state().people().size()&&e.x()>=roleX()-3&&e.x()<roleX()+53){Person p=state().people().get(first+i);DeskClient.role(p.id(),(p.role()+(e.button()==com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_RIGHT?Role.values().length-1:1))%Role.values().length);minecraft.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK));return true;}}
        if(page==BUILDINGS&&e.button()==com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_RIGHT&&growth.back(e.x(),e.y())){minecraft.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK));return true;}
        if(page==TRADE){int i=(int)Math.floor((e.y()-TOP-30)/ROW);if(i>=0&&i<state().remotes().size()&&e.x()>=4&&e.x()<width-4&&TOP+30+i*ROW<height-56){minecraft.gui.setScreen(new TradeScreen(state().remotes().get(i).id()));return true;}}return super.mouseClicked(e,twice);
    }
    private int linesTop(){return TOP+(call!=null&&(call.isVisible()||build.isVisible())?60:34);}
    private int split(){return width*68/100;}
    private List<FormattedCharSequence> words(){List<FormattedCharSequence> out=new ArrayList<>();for(String s:state().lines())out.addAll(font.split(Component.literal(s),split()-22));return out;}
    @Override public void extractBackground(GuiGraphicsExtractor g){g.fill(0,0,width,height,BACK);}
    private void right(GuiGraphicsExtractor g,String s,int x,int y,int color){g.text(font,s,x-font.width(s),y,color);}
    @Override public void extractRenderState(GuiGraphicsExtractor g){
        State s=state();told=false;
        if(s.village()<0){int y=TOP+10;for(String t:new String[]{"ここには、まだ村がありません。","村コア (板材8枚でチェスト1個を囲んで作る) を地面に置くと、","最初の住民が来て、村が始まります。"}){g.text(font,t,12,y,TEXT);y+=14;}}
        else switch(page){
            case VILLAGE->village(g,s);
            case PEOPLE->people(g,s,(int)minecraft.mouseHandler.getScaledXPos(minecraft.getWindow()),(int)minecraft.mouseHandler.getScaledYPos(minecraft.getWindow()));
            case PLACES->{for(Half h:halves)h.draw(g);}
            case BUILDINGS->growth.draw(g);
            case STUDIES->hall.draw(g);
            default->trade(g,s);
        }
        if(!s.answer().isEmpty()&&!told){var l=font.split(Component.literal(s.answer()),width-16);for(int i=0;i<Math.min(2,l.size());i++)g.text(font,l.get(i),8,height-24+i*11,s.done()?GOOD:BAD);}super.extractRenderState(g);
    }
    private void village(GuiGraphicsExtractor g,State s){
        int mid=split();g.fill(4,TOP,mid,height-30,PANEL);g.fill(mid+4,TOP,width-4,height-30,PANEL);g.text(font,"コア村 #"+s.village()+"  "+s.owner()+"の村",10,TOP+6,TEXT);
        String people="住民 "+s.people().size()+"/"+s.limit()+"人"+(s.coming()>0?" (あと"+s.coming()+"人来ます)":"")+"  空きベッド "+s.beds()+"  食べ物 "+s.meals()+"食";g.text(font,font.plainSubstrByWidth(people,mid-16),10,TOP+20,s.people().isEmpty()&&s.coming()==0?GOLD:GOOD);
        int y=linesTop();var l=words();first=Math.min(first,length());for(int i=first;i<l.size()&&y+10<=height-32;i++,y+=10)g.text(font,l.get(i),10,y,DIM);
        g.text(font,"倉庫",mid+10,TOP+6,TEXT);y=TOP+20;if(s.stock().isEmpty())for(var t:font.split(Component.literal("倉庫の登録札でチェストを右クリックすると、倉庫になります。"),width-mid-18)){g.text(font,t,mid+10,y,DIM);y+=11;}
        for(Stock k:s.stock()){if(y+16>height-(s.friends().isEmpty()?75:96))break;Identifier id=Identifier.tryParse(k.item());var item=id==null?null:BuiltInRegistries.ITEM.getOptional(id).orElse(null);if(item==null)continue;ItemStack stack=new ItemStack(item);g.fakeItem(stack,mid+8,y-4);String n=Integer.toString(k.count());right(g,n,width-10,y,TEXT);g.text(font,font.plainSubstrByWidth(stack.getHoverName().getString(),width-mid-44-font.width(n)),mid+28,y,DIM);y+=16;}
    }
    private void people(GuiGraphicsExtractor g,State s,int mx,int my){
        g.fill(4,TOP,width-4,height-30,PANEL);int r=roleX(),a=width*53/100,b=width*61/100,c=width*69/100;g.text(font,"名前",12,TOP+5,DIM);g.text(font,"担当",r,TOP+5,DIM);g.text(font,"道具",r+58,TOP+5,DIM);g.text(font,"元気",a,TOP+5,DIM);g.text(font,"満腹",b,TOP+5,DIM);g.text(font,"今",c,TOP+5,DIM);first=Math.min(first,length());
        if(s.people().isEmpty())g.text(font,s.coming()>0?"もうすぐ来ます。":"住民はまだいません。「村」のページから呼べます。",12,TOP+20,GOLD);
        int at=(int)Math.floor((my-TOP-16)/(double)ROW);Person over=at>=0&&at<rows()&&first+at<s.people().size()&&mx>=4&&mx<width-4?s.people().get(first+at):null;
        if(over!=null&&over.race()>=0&&(s.answer().isEmpty()||mx<r-3||mx>r+53)){var race=kinhaven.resident.Race.of(over.race());told=true;int has=over.comfort(),n=Integer.bitCount(has);g.fill(4,height-28,width-4,height-2,BACK);
            g.text(font,race.label+"  得意: "+kinhaven.work.Vigor.jobs(race)+"  寝床: "+"★".repeat(n)+"☆".repeat(3-n)+(n==3?"":" ("+String.join("、",java.util.stream.Stream.of((has&1)==0?"広さ":"",(has&2)==0?"明かり":"",(has&4)==0?"飾り2種類":"").filter(x->!x.isEmpty()).toList())+"が足りない)"),8,height-25,TEXT);
            g.text(font,font.plainSubstrByWidth("好物: "+kinhaven.work.Vigor.foods(race)+(over.treat()?"  今日は食べました":"  倉庫にあれば、1日に1個食べます"),width-16),8,height-13,over.treat()?GOOD:DIM);
        }else if(s.answer().isEmpty())g.text(font,"担当を押すと変わります。人を指すと、得意な仕事と好物が出ます。緑の担当は、得意な仕事です。",8,height-24,DIM);
        for(int i=0;i<rows()&&first+i<s.people().size();i++){Person p=s.people().get(first+i);int y=TOP+20+i*ROW;g.text(font,font.plainSubstrByWidth(p.name()+(p.child()?" (子供)":""),r-18),12,y,TEXT);
            if(s.mine())g.fill(r-3,y-4,r+53,y+10,0xFF3A3F48);boolean born=p.race()>=0&&kinhaven.work.Vigor.gifted(kinhaven.resident.Race.of(p.race()),Role.values()[p.role()]);g.text(font,Role.values()[p.role()].label,r+1,y-1,p.role()==0?DIM:born?GOOD:GOLD);Identifier id=Identifier.tryParse(p.tool());var item=p.tool().isEmpty()||id==null?null:BuiltInRegistries.ITEM.getOptional(id).orElse(null);if(item!=null){g.fakeItem(new ItemStack(item),r+56,y-5);g.text(font,p.left()+"%",r+74,y,p.left()<15?BAD:DIM);}
            g.text(font,p.child()?"":"+"+p.vigor()+"%",a,y,p.vigor()>=30?GOOD:TEXT);g.text(font,Integer.toString(p.fullness()),b,y,p.fullness()<=10?BAD:TEXT);g.text(font,font.plainSubstrByWidth(p.doing(),width-c-10),c,y,DIM);}
    }
    private void trade(GuiGraphicsExtractor g,State s){
        g.fill(4,TOP,width-4,height-30,PANEL);g.text(font,"隊商を送る村を選んでください。近い順です。",12,TOP+6,TEXT);if(s.remotes().isEmpty())g.text(font,"取り引きできる村がありません。",12,TOP+30,DIM);int i=0;
        for(Remote r:s.remotes()){int y=TOP+30+i++*ROW;if(y>=height-56)break;g.fill(8,y,width-8,y+ROW-2,0x20FFFFFF);g.text(font,kinhaven.map.client.MapClient.village(r.id()),14,y+3,TEXT);g.text(font,"X "+r.x()+"  Z "+r.z(),width*35/100,y+3,DIM);right(g,r.far()+"ブロック",width-14,y+3,DIM);}
    }
}
