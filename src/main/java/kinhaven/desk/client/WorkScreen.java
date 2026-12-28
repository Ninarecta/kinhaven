package kinhaven.desk.client;

import kinhaven.Tr;
import kinhaven.desk.DeskPayloads;
import kinhaven.desk.DeskPayloads.Place;
import kinhaven.work.Sites;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;

/** Where stone, ore and wood come from. What is made of them is one step further. */
final class WorkScreen extends DeskPage {
    /** Where the two halves begin: under the row which leads to what is made. */
    private static final int P=TOP+19;
    private final Half[] halves={new Half(false),new Half(true)};
    WorkScreen(){super(WORK,Tr.of("生産"));}
    /** A pit or a wood: what is chosen here, but not sent yet. */
    private final class Half {
        final boolean wood;int[] set;boolean known;int x,w;Button[] choices=new Button[0];Button place,change,pause,remove,show;
        Half(boolean wood){this.wood=wood;set=wood?new int[]{Sites.REACH,0,Sites.LOGS,0}:new int[]{Sites.TUNNEL,48,Sites.STONES,0};}
        String name(){return wood?Tr.of("伐採場"):Tr.of("採掘場");}
        void learn(){Place p=state().place(wood);if(p!=null&&!known){set=p.set().clone();known=true;}if(p==null){known=false;if(set[0]==0)set[0]=wood?Sites.REACH:Sites.WIDE;}}
        private Button small(String s,int column,int row,Runnable r){int half=(w-12)/2;return addRenderableWidget(Button.builder(Tr.text(s),b->r.run()).bounds(x+4+column*(half+4),P+64+row*21,half,19).build());}
        private void next(int i,List<Integer> of){int at=of.indexOf(set[i]);set[i]=of.get((at+1)%of.size());if(!wood&&i==0&&at==0)set[1]=Sites.DEEP;if(!wood&&set[0]==Sites.TUNNEL){if(i==0)set[1]=48;}else if(!wood&&i==0&&set[1]>Sites.deepest(set[0]))set[1]=Sites.DEPTHS.stream().filter(d->d<=Sites.deepest(set[0])).max(Integer::compare).orElse(8);sure=-1;}
        void init(){
            w=(width-12)/2;x=wood?8+w:4;
            if(wood)choices=new Button[]{small("",0,0,()->next(0,Sites.REACHES)),small("",1,0,()->next(2,Sites.LOG_GOALS))};
            else choices=new Button[]{small("",0,0,()->next(0,Sites.WAYS)),small("",1,0,()->{if(set[0]==Sites.TUNNEL){next(1,Sites.TUNNELS);return;}Place p=state().place(false);int most=set[0]==0&&p!=null?Sites.deepest(p.wx(),p.wz()):Sites.deepest(set[0]);next(1,Sites.DEPTHS.stream().filter(d->d<=most).toList());}),small("",0,1,()->next(2,Sites.STONE_GOALS)),small("",1,1,()->set[3]=1-set[3])};
            place=small("",0,2,()->{Place p=state().place(wood);int k=wood?1:0;if(p!=null&&!p.finished()&&sure!=k){sure=k;return;}sure=-1;if(set[0]==0){set[0]=wood?Sites.REACH:Sites.WIDE;if(!wood)set[1]=Math.min(set[1],Sites.deepest(set[0]));}DeskClient.ask(DeskPayloads.PLACE,wood,set);});
            change=small(Tr.of("設定を変える"),1,2,()->DeskClient.ask(DeskPayloads.SET,wood,set));pause=small("",0,3,()->DeskClient.ask(DeskPayloads.PAUSE,wood,set));
            remove=small("",1,3,()->{int k=wood?3:2;if(sure!=k){sure=k;return;}sure=-1;known=false;DeskClient.ask(DeskPayloads.REMOVE,wood,set);});
            show=small(Tr.of("範囲を光らせる"),0,4,()->{DeskClient.ask(DeskPayloads.SHOW,wood,set);minecraft.gui.setScreen(null);});
        }
        private String goal(){return set[2]>=Sites.ENDLESS?Tr.of("入るだけ"):Tr.of("%s個まで",set[2]);}
        void tick(){
            learn();Place p=state().place(wood);boolean mine=mine();String[] s=wood?new String[]{p!=null&&set[0]==0?Tr.of("範囲: %s×%s",p.wx(),p.wz()):Tr.of("広さ: %sブロック",set[0]),Tr.of("原木: %s",goal())}:new String[]{p!=null&&set[0]==0?Tr.of("範囲: %s×%s",p.wx(),p.wz()):set[0]==Sites.TUNNEL?Tr.of("掘り方: 坑道"):Tr.of("広さ: %s×%s",set[0],set[0]),kinhaven.survey.client.SurveyScreen.depth(set[1]),Tr.of("丸石: %s",goal()),set[0]==Sites.TUNNEL||set[3]!=0?Tr.of("鉱石: 全部"):Tr.of("鉱石: 銅・鉄・石炭")};
            for(int i=0;i<choices.length;i++){choices[i].setMessage(Tr.text(s[i]));choices[i].active=mine;}if(set[0]==0)choices[0].active=false;if(!wood&&set[0]==Sites.TUNNEL)choices[3].active=false;
            place.setMessage(Tr.text(p==null?Tr.of("ここに作る"):sure==(wood?1:0)?Tr.of("本当に移す"):Tr.of("ここへ移す")));place.active=mine;change.active=mine&&p!=null&&!java.util.Arrays.equals(p.set(),set);
            pause.setMessage(Tr.text(p!=null&&p.paused()?Tr.of("再開する"):Tr.of("休みにする")));pause.active=mine&&p!=null&&!p.finished();remove.setMessage(Tr.text(sure==(wood?3:2)?Tr.of("本当にやめる"):Tr.of("やめる")));remove.active=mine&&p!=null;show.active=p!=null;
        }
        void draw(GuiGraphicsExtractor g){
            Place p=state().place(wood);g.fill(x,P,x+w,bottom(),PANEL);g.text(font,Tr.show(name()+(p==null?"":"  "+p.x()+", "+p.y()+", "+p.z())),x+6,P+6,TEXT);
            String text=p!=null?p.text():wood?Tr.of("測量の縄で角から角を選ぶか、森の中に立って「ここに作る」を押します。"):Tr.of("測量の縄で角から角を選ぶか、掘りたい方を向いて「ここに作る」を押します。");int y=P+20;
            for(var l:font.split(Tr.text(text),w-12)){if(y>P+52)break;g.text(font,l,x+6,y,p==null?DIM:p.paused()||p.finished()?GOLD:GOOD);y+=11;}
        }
    }
    @Override void build(){
        String a=Tr.of("採掘場と伐採場"),b=Tr.of("作る物");Plate here=addRenderableWidget(new Plate(4,TOP,wide(a)+12,16,Tr.text(a),x->{}));here.chosen=true;here.active=false;Plate make=addRenderableWidget(new Plate(8+wide(a)+12,TOP,wide(b)+12,16,Tr.text(b),x->minecraft.gui.setScreen(new MakeScreen())));make.back=0xFF3A3F48;for(Half h:halves)h.init();
    }
    @Override void buttons(){if(halves[0].place!=null)for(Half h:halves)h.tick();}
    @Override public void extractRenderState(GuiGraphicsExtractor g){for(Half h:halves)h.draw(g);foot(g,"");super.extractRenderState(g);}
}
