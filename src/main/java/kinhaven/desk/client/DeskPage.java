package kinhaven.desk.client;

import kinhaven.Tr;
import kinhaven.desk.DeskPayloads;
import kinhaven.desk.DeskPayloads.State;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;

/** One of the pages behind the picture of the village. All have the same row of buttons above, and one or two lines of words below. */
public abstract class DeskPage extends Screen {
    static final int BACK=0xFF23262D,PANEL=0xF2101216,TEXT=0xFFE8E8E8,DIM=0xFFA8ACB4,GOOD=0xFF9BE28A,BAD=0xFFFF6B5E,GOLD=0xFFFFD34D,NEW=0xFF9CC8FF;
    /** The numbers of the pages, which the server names too when it says what to do next. */
    public static final int VILLAGE=0,PEOPLE=1,BUILDINGS=2,WORK=3,TRADE=4,STORE=5,STUDIES=6,SETTINGS=7,HALL=8,NEWS=9;
    public static final int TOP=28;
    static final String[] NAMES={Tr.of("村"),Tr.of("住民##みんな"),Tr.of("建築"),Tr.of("生産"),Tr.of("交易"),Tr.of("倉庫##入口"),Tr.of("研究"),Tr.of("設定")};
    /** Those with a button of their own on the first page. */
    static final int LAST=STUDIES;
    public static Screen page(int which){return switch(which){case PEOPLE->new PeopleScreen();case BUILDINGS->new BuildScreen(false);case HALL->new BuildScreen(true);case WORK->new WorkScreen();case TRADE->new GoalScreen();case STORE->new StoreScreen();case STUDIES->new StudyScreen();case SETTINGS->new SettingScreen();case NEWS->new NewsScreen();default->new DeskScreen();};}

    private final int page;int waited;/** What was pressed once and has to be pressed again. */ int sure=-1;/** Room for more words in the row above ends here, and starts there. */ int from,to;
    DeskPage(int page,String title){super(Tr.text(title));this.page=page;}
    static State state(){return DeskClient.state;}
    static boolean mine(){return state().mine();}
    void go(int to){if(to==PEOPLE)PeopleScreen.all();DeskClient.state=DeskClient.state.silent();minecraft.gui.setScreen(page(to));}
    @Override public boolean isPauseScreen(){return false;}
    @Override public void onClose(){go(VILLAGE);}
    @Override public boolean keyPressed(KeyEvent e){if(DeskClient.KEY.matches(e)&&!(getFocused() instanceof net.minecraft.client.gui.components.EditBox)){minecraft.gui.setScreen(null);return true;}return super.keyPressed(e);}
    Button button(String s,int x,int y,int w,int h,Runnable r){return addRenderableWidget(Button.builder(Tr.text(s),b->r.run()).bounds(x,y,w,h).build());}
    int wide(String s){return font.width(Tr.show(s));}
    /** Whatever fits into so much room. */
    String cut(String s,int w){return font.plainSubstrByWidth(Tr.show(s),w);}
    void right(GuiGraphicsExtractor g,String s,int x,int y,int color){g.text(font,Tr.show(s),x-wide(s),y,color);}
    void click(){minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK));}
    int bottom(){return height-30;}
    @Override protected void init(){
        Plate back=addRenderableWidget(new Plate(4,5,Plate.wide(Tr.show(NAMES[0]),false,false)+9,18,Tr.text(NAMES[0]),b->go(VILLAGE)).arrow(2));back.back=0xFF3A3F48;int x=back.getX()+back.getWidth()+4;
        for(int i=PEOPLE;i<=LAST;i++){int k=i;boolean here=i==page;Plate p=new Plate(x,5,here?Plate.wide(Tr.show(NAMES[i]),true,false):19,18,Tr.text(NAMES[i]),b->go(k)).icon(i);p.small=!here;p.chosen=here;p.active=!here;p.back=0xFF3A3F48;if(!here)p.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Tr.text(NAMES[i])));addRenderableWidget(p);x+=p.getWidth()+2;}
        String close=Tr.of("とじる");int w=wide(close)+12;button(close,width-4-w,4,w,20,()->minecraft.gui.setScreen(null));from=x+6;to=width-10-w;build();buttons();
    }
    abstract void build();
    void buttons(){}
    @Override public void tick(){if(++waited%5==0&&!DeskClient.waits()&&waited%20==0)DeskClient.ask(DeskPayloads.LOOK,false,new int[0]);if(state().village()<0&&page!=VILLAGE){minecraft.gui.setScreen(new DeskScreen());return;}buttons();}
    @Override public void extractBackground(GuiGraphicsExtractor g){g.fill(0,0,width,height,BACK);}
    /** The answer to what was pressed last, or else {@code hint}, or else what to do next. */
    void foot(GuiGraphicsExtractor g,String hint){
        State s=state();String t=!s.answer().isEmpty()?s.answer():!hint.isEmpty()?hint:s.more().next();if(t.isEmpty())return;var l=font.split(Tr.text(t),width-16);for(int i=0;i<Math.min(2,l.size());i++)g.text(font,l.get(i),8,height-24+i*11,!s.answer().isEmpty()?s.done()?GOOD:BAD:hint.isEmpty()?GOLD:DIM);
    }
    /** Words in the row above, up to the button which closes. */
    void head(GuiGraphicsExtractor g,String s,int color){String t=cut(s,to-from);g.text(font,t,to-font.width(t),10,color);}
    void bar(GuiGraphicsExtractor g,int x,int y,int h,int first,int rows,int all){if(all<=rows)return;int b=Math.max(8,h*rows/all),at=y+(h-b)*first/Math.max(1,all-rows);g.fill(x-3,at,x-1,at+b,0x80FFFFFF);}
    /** For tests: whether this button shows less than all of its words by intention. */
    public static boolean own(Object b){return b instanceof Plate p&&p.small||b instanceof StudyScreen.Node;}
    static net.minecraft.world.item.ItemStack stack(String id){var k=id.isEmpty()?null:net.minecraft.resources.Identifier.tryParse(id);var i=k==null?null:net.minecraft.core.registries.BuiltInRegistries.ITEM.getOptional(k).orElse(null);return i==null?net.minecraft.world.item.ItemStack.EMPTY:new net.minecraft.world.item.ItemStack(i);}
    static Component none(){return Component.empty();}
    /** Changes one rule of the village and sends them all. */
    static void rule(int which,int to){int[] r=state().growth().rules().clone();if(r.length!=kinhaven.build.Works.CHOICES.size())return;r[which]=to;DeskClient.ask(DeskPayloads.RULES,false,r);}
    static int rule(int which){int[] r=state().growth().rules();return which<r.length?r[which]:0;}
}
