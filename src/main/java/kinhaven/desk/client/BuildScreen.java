package kinhaven.desk.client;

import com.mojang.blaze3d.platform.InputConstants;
import kinhaven.Tr;
import kinhaven.build.Design;
import kinhaven.build.Halls;
import kinhaven.build.Planner;
import kinhaven.build.Study;
import kinhaven.build.Works;
import kinhaven.desk.DeskPayloads;
import java.util.ArrayList;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.input.MouseButtonEvent;

/** What the carpenters build; and on its second half the hall, the stage of the village, and what can be made better. */
final class BuildScreen extends DeskPage {
    private static final int P=TOP+19;
    private final boolean second;
    BuildScreen(boolean second){super(BUILDINGS,Tr.of("建築"));this.second=second;}
    /** What the carpenters are at, and how far the village may grow by itself. */
    private final class Growth {
        private static final String[] NAMES={Tr.of("進め方"),Tr.of("家"),Tr.of("倉庫##短い"),Tr.of("畑"),Tr.of("住民の上限"),Tr.of("残す原木"),Tr.of("残す丸石"),Tr.of("家の形"),Tr.of("新しい住民"),Tr.of("手伝い"),Tr.of("鉄の道具"),Tr.of("材料"),Tr.of("木材")};
        private static final int[] ORDER={Works.MODE,Works.REAL,Works.HOUSES,Works.STYLE,Works.STORES,Works.FIELDS,Works.LOGS,Works.STONES,Works.CAP,Works.GUESTS,Works.HELP,Works.IRON,Works.TREES};
        int[] rules=new int[0];int sent;Button allow,elsewhere,refuse,show,clear,set,forget,needs;final Button[] orders=new Button[3],choices=new Button[ORDER.length];int w;
        private DeskPayloads.Growth now(){return state().growth();}
        private Button small(String s,int x,int y,int wide,Runnable r){return button(s,x,y,wide,19,r);}
        private void decide(int what){sure=-1;DeskClient.ask(DeskPayloads.DECIDE,false,new int[]{what});}
        /** Left goes on to the next choice, right back to the one before. */
        private void change(int i,int by){if(rules.length==0)return;sure=-1;var of=new ArrayList<>(Works.CHOICES.get(i));if(i==Works.IRON&&(state().hall().known()>>Study.DIAMOND.ordinal()&1)==0){of.remove(Integer.valueOf(2));if(rules[i]==2)rules[i]=1;}if(i==Works.STYLE)for(var h:now().houses())of.add(h.style());rules[i]=of.get(Math.floorMod(of.indexOf(rules[i])+by,of.size()));sent=waited;DeskClient.ask(DeskPayloads.RULES,false,rules);tick();}
        void init(){
            w=(width-12)/2;int half=(w-12)/2,x=8,z=x+half+4,y=P+88;allow=small(Tr.of("許可する"),x,y,half,()->decide(Planner.ALLOW));elsewhere=small(Tr.of("別の場所にする"),z,y,half,()->decide(Planner.ELSEWHERE));
            refuse=small("",x,y+21,half,()->{if(now().stage()==3&&sure!=9){sure=9;return;}decide(Planner.REFUSE);});show=small(Tr.of("場所を光らせる"),z,y+21,half,()->{DeskClient.ask(DeskPayloads.SHOW_PLAN,false,new int[0]);minecraft.gui.setScreen(null);});
            int third=(w-16)/3;String[] names={Tr.of("家を頼む"),Tr.of("倉庫を頼む"),Tr.of("畑を頼む")};for(int i=0;i<3;i++){int k=i;orders[i]=small(names[i],x+i*(third+4),y+42,third,()->DeskClient.ask(DeskPayloads.ORDER,false,new int[]{k}));}
            set=small(Tr.of("場所を決めて建てる"),x,y+63,half,()->minecraft.gui.setScreen(new kinhaven.build.client.PlotScreen(state().village())));clear=small("",z,y+63,half,()->DeskClient.ask(DeskPayloads.CLEAR_AREA,false,new int[0]));
            for(int k=0;k<ORDER.length;k++){int i=ORDER[k];choices[k]=small("",12+w+k%2*(half+4),P+18+k/2*20,half,()->change(i,1));}
            needs=small(Tr.of("材料の一覧"),16+w+half,P+138,half,()->minecraft.gui.setScreen(new NeedScreen()));
            forget=small("",12+w,P+158,w-8,()->{if(sure!=10){sure=10;return;}sure=-1;DeskClient.ask(DeskPayloads.FORGET,false,new int[]{rules[Works.STYLE]});sent=waited-31;});
        }
        private String house(int style){for(var h:now().houses())if(h.style()==style)return h.name();return null;}
        boolean back(double x,double y){for(int k=0;k<ORDER.length;k++)if(choices[k]!=null&&choices[k].active&&choices[k].isMouseOver(x,y)){change(ORDER[k],-1);return true;}return false;}
        private String word(int i){
            int n=rules[i];return switch(i){case Works.MODE->n==Works.OFF?Tr.of("頼んだ物だけ"):n==Works.ASK?Tr.of("許可してから"):Tr.of("自動");case Works.REAL->n==0?Tr.of("原木と丸石"):Tr.of("見た目どおり");case Works.TREES->n==0?Tr.of("見た目どおり"):Tr.of("ある木で");case Works.HOUSES,Works.STORES,Works.FIELDS->n>=Works.ENDLESS?Tr.of("何軒でも"):Tr.of("あと%s (全部で%s)",Math.max(0,n-now().built()[i-Works.HOUSES]),n);case Works.CAP->n==0?Tr.of("%s人",state().limit()):Tr.of("%s人",n);case Works.LOGS,Works.STONES->Tr.of("%s個",n);case Works.STYLE->n<Design.STYLES.size()?Design.STYLES.get(n):house(n)==null?Design.STYLES.getFirst():house(n);case Works.GUESTS->n==0?Tr.of("呼ばない"):Tr.of("来てよい");case Works.HELP->n==0?Tr.of("しない"):Tr.of("する");case Works.IRON->n==0?Tr.of("作らない"):n==1||(state().hall().known()>>Study.DIAMOND.ordinal()&1)==0?Tr.of("作る"):Tr.of("ダイヤも作る");default->n==0?Tr.of("作らない"):Tr.of("作る");};
        }
        void tick(){
            if(allow==null)return;var g=now();if(g.rules().length==Works.CHOICES.size()&&(rules.length==0||waited-sent>30))rules=g.rules().clone();boolean mine=mine();allow.active=mine&&g.stage()==1;elsewhere.active=mine&&(g.stage()==1||g.stage()==2);refuse.active=mine&&g.stage()>0;
            refuse.setMessage(Tr.text(g.stage()==1?Tr.of("今はいらない"):sure==9?Tr.of("本当にやめる"):Tr.of("やめる")));show.active=g.stage()>0||g.area();needs.active=!g.needs().isEmpty();for(Button b:orders)b.active=mine&&g.stage()<2;clear.setMessage(Tr.text(g.area()?Tr.of("範囲をなくす"):Tr.of("範囲: 測量の縄で")));clear.active=mine&&g.area();set.active=mine;
            String own=rules.length==0?null:house(rules[Works.STYLE]);forget.active=mine&&own!=null;forget.setMessage(Tr.text(own==null?Tr.of("自分で建てた家は測量の縄で登録できます"):sure==10?Tr.of("本当に「%s」の登録を消す",own):Tr.of("「%s」の登録を消す",own)));
            for(int k=0;k<ORDER.length;k++){choices[k].active=mine&&rules.length>0;if(rules.length>0)choices[k].setMessage(Tr.text(NAMES[ORDER[k]]+": "+word(ORDER[k])));}
        }
        void draw(GuiGraphicsExtractor g){
            g.fill(4,P,4+w,bottom(),PANEL);g.fill(8+w,P,8+2*w,bottom(),PANEL);g.text(font,Tr.show(Tr.of("建築")),10,P+6,TEXT);g.text(font,Tr.show(Tr.of("どこまで進めてよいか")),14+w,P+6,TEXT);int y=P+20,color=now().stage()==1?GOLD:now().stage()==0?DIM:GOOD;
            for(var l:font.split(Tr.text(now().text()),w-12)){if(y>P+76)break;g.text(font,l,10,y,color);y+=11;}
        }
    }
    private final Growth growth=new Growth();
    /** The hall, the stage of the village, and what stands already and can be made better. */
    private final class Hall {
        int w;Button plan,stage,houses,stores,roads,lamps;
        private DeskPayloads.Hall now(){return state().hall();}
        private boolean known(Study s){return (now().known()>>s.ordinal()&1)!=0;}
        void init(){
            w=(width-12)/2;int y=bottom()-46,x=12+w;
            plan=button(Tr.of("設計図を使って、この近くに建てる"),8,y,w-8,19,()->DeskClient.ask(DeskPayloads.HALL,false,new int[0]));stage=button("",8,y+22,w-8,19,()->DeskClient.ask(DeskPayloads.STAGE,false,new int[0]));
            houses=button("",x,P+22,w-8,19,()->DeskClient.ask(DeskPayloads.BETTER,false,new int[]{0}));stores=button("",x,P+44,w-8,19,()->DeskClient.ask(DeskPayloads.BETTER,false,new int[]{1}));
            roads=button("",x,P+84,w-8,19,()->rule(Works.ROADS,1-rule(Works.ROADS)));lamps=button("",x,P+106,w-8,19,()->rule(Works.LAMPS,1-rule(Works.LAMPS)));
        }
        void tick(){
            var n=now();boolean mine=mine(),up=n.stage()<n.level();plan.active=mine&&(n.plan()||n.room()>0);plan.setMessage(Tr.text(n.room()==2?Tr.of("今いる部屋を、大きな集会所にする"):n.room()==1?Tr.of("今いる部屋を、集会所にする"):Tr.of("設計図を使って、この近くに建てる")));stage.active=mine&&up;stage.setMessage(Tr.text(up?Tr.of("「%s」にする",Halls.STAGES[n.stage()+1]):Tr.of("段階: %s",Halls.STAGES[n.stage()])));
            houses.active=mine&&n.houses()>0;houses.setMessage(Tr.text(n.houses()<0?Tr.of("家を良くする (研究「二階建て」)"):Tr.of("近くの家を良くする (あと%s軒)",n.houses())));stores.active=mine&&n.stores()>0;stores.setMessage(Tr.text(n.stores()<0?Tr.of("倉庫を良くする (研究「大きな倉庫」)"):Tr.of("近くの倉庫を良くする (あと%s軒)",n.stores())));
            boolean on=rule(Works.ROADS)==1;roads.active=mine&&known(Study.ROADS);roads.setMessage(Tr.text(!known(Study.ROADS)?Tr.of("道を作る (研究「石畳の道」)"):on?Tr.of("道: 作る"):Tr.of("道: 作らない")));lamps.setVisible(known(Study.ROADS));lamps.active=mine&&on;lamps.setMessage(Tr.text(rule(Works.LAMPS)==1?Tr.of("街灯: 立てる"):Tr.of("街灯: 立てない")));
        }
        void draw(GuiGraphicsExtractor g){
            var n=now();g.fill(4,P,4+w,bottom(),PANEL);g.fill(8+w,P,8+2*w,bottom(),PANEL);g.text(font,Tr.show(Tr.of("集会所")),10,P+6,TEXT);g.text(font,Tr.show(Tr.of("建物を良くする")),14+w,P+8,TEXT);g.text(font,Tr.show(Tr.of("道と街灯")),14+w,P+70,TEXT);int y=P+20;
            for(var l:font.split(Tr.text(n.text()),w-12)){if(y>bottom()-58)break;g.text(font,l,10,y,n.stage()<n.level()?GOLD:GOOD);y+=11;}
            y=P+(known(Study.ROADS)?131:109);for(var l:font.split(Tr.text(Tr.of("村の図で建物を押しても、その建物を良くできます。")),w-12)){if(y>bottom()-10)break;g.text(font,l,14+w,y,DIM);y+=11;}
        }
    }
    private final Hall hall=new Hall();
    @Override void build(){
        String[] names={Tr.of("建てる"),Tr.of("集会所と段階")};int x=4;for(int i=0;i<2;i++){boolean here=second==(i==1);int to=i==0?BUILDINGS:HALL;Plate p=addRenderableWidget(new Plate(x,TOP,wide(names[i])+12,16,Tr.text(names[i]),b->go(to)));p.chosen=here;p.active=!here;p.back=0xFF3A3F48;x+=p.getWidth()+4;}
        if(second)hall.init();else growth.init();
    }
    @Override void buttons(){if(second){if(hall.plan!=null)hall.tick();}else growth.tick();}
    @Override public boolean mouseClicked(MouseButtonEvent e,boolean twice){if(!second&&e.button()==InputConstants.MOUSE_BUTTON_RIGHT&&growth.back(e.x(),e.y())){click();return true;}return super.mouseClicked(e,twice);}
    @Override public void extractRenderState(GuiGraphicsExtractor g){if(second)hall.draw(g);else growth.draw(g);foot(g,"");super.extractRenderState(g);}
}
