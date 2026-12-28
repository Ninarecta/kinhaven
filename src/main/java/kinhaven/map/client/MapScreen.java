package kinhaven.map.client;

import kinhaven.Tr;
import com.mojang.blaze3d.platform.InputConstants;
import kinhaven.map.MapPayloads;
import kinhaven.map.MapPayloads.Detail;
import kinhaven.map.MapPayloads.Event;
import kinhaven.map.MapPayloads.Mark;
import kinhaven.realm.RealmPayloads;
import kinhaven.realm.client.RealmClient;
import kinhaven.realm.client.RealmScreen;
import kinhaven.trade.client.TradeClient;
import kinhaven.trade.client.TradeScreen;
import kinhaven.map.MapPayloads.Order;
import kinhaven.map.MapPayloads.View;
import kinhaven.map.MapRules;
import kinhaven.raid.Raid;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;

/** The map. The game goes on behind it. */
public final class MapScreen extends Screen {
    private static final int[] CULTURES={0xE9A93B,0x4C8DEB,0xB56BE0,0x35BFA3,0xF08FB4};
    private static final String[] GOODS={Tr.of("食料"),Tr.of("資材"),Tr.of("燃料"),Tr.of("部品"),Tr.of("富")};
    private static final int BACK=0xFF23262D,PANEL=0xF2101216,LINE=0x28FFFFFF,TEXT=0xFFE8E8E8,DIM=0xFFA8ACB4,RED=0xFFFF6B5E,PANEL_WIDTH=164;
    private static final Identifier REMOTE=icon("remote"),CORE=icon("core"),RAID=icon("raid"),OVER=icon("raid_over"),PLAYER=icon("player");
    private static Identifier icon(String n){return Identifier.fromNamespaceAndPath("kinhaven","textures/gui/map/"+n+".png");}
    /** Kept while the game runs, so that the map opens at the size it was left at. */
    private static double lastScale=24;static boolean terrain=true,trade=true,region=true;
    /** For measuring only: parts which are left out. 1 terrain, 2 squares and grid, 4 marks, 8 writing and buttons, 16 rough land, 64 squares and grid, 128 routes and caravans. */
    static int without;
    /** For measuring only: time spent on terrain, squares and lines, marks, writing, and on handing the shapes to the game. Null when not wanted. */
    static long[] spent;
    private static void spent(int part,long from){if(spent!=null)spent[part]+=System.nanoTime()-from;}

    public final MapCamera camera=new MapCamera();final TerrainView land=new TerrainView();final RegionView wide=new RegionView();
    private int kind=MapPayloads.NONE,id;
    private View asked;private int sinceAsked;private boolean answered=true,placed,pressed,moved;private double pressX,pressY;

    public MapScreen(){super(Tr.text(Tr.of("戦略マップ")));camera.scale=lastScale;}
    @Override public boolean isPauseScreen(){return false;}
    @Override protected void init(){
        camera.size(width,height);if(!placed){placed=true;home();}
        addRenderableWidget(Button.builder(Tr.text(Tr.of("自分の位置へ")),b->home()).bounds(width-66,height-24,62,20).build());
        addRenderableWidget(Button.builder(terrainText(),b->{terrain=!terrain;b.setMessage(terrainText());}).bounds(narrow()?4:width-114,narrow()?14:height-24,47,20).build());
        addRenderableWidget(Button.builder(regionText(),b->{region=!region;b.setMessage(regionText());}).bounds(narrow()?148:width-162,narrow()?14:height-24,47,20).build());
        addRenderableWidget(Button.builder(tradeText(),b->{trade=!trade;b.setMessage(tradeText());ask();}).bounds(narrow()?52:width-210,narrow()?14:height-24,47,20).build());
        addRenderableWidget(Button.builder(Tr.text(Tr.of("出来事")),b->{list=!list;from=0;}).bounds(narrow()?100:width-258,narrow()?14:height-24,47,20).build());
        nations=addRenderableWidget(Button.builder(Tr.text(Tr.of("国")),b->minecraft.gui.setScreen(new RealmScreen())).bounds(narrow()?196:width-258,narrow()?14:height-46,Math.max(28,font.width(Tr.show(Tr.of("国")))+8),20).build());RealmClient.ask(RealmPayloads.LOOK,-1);TradeClient.look(-1);
        orderButtons();ask();
    }
    // ---- orders ----
    private Button route,raid,yes,no,caravan,nations;
    /** The village whose destination is being chosen, or -1; and an order which waits for a yes, with the text of the question. */
    private int picking=-1;private Order asking;private List<FormattedCharSequence> question=List.of();
    private String said="";private boolean saidDone;private long saidAt=-1;
    void say(String text,boolean done){said=text;saidDone=done;saidAt=System.nanoTime();}
    private Button hidden(String text,Button.OnPress press,int x,int y,int w){Button b=Button.builder(Tr.text(text),press).bounds(x,y,w,18).build();b.setVisible(false);return addRenderableWidget(b);}
    private void orderButtons(){
        route=hidden(Tr.of("交易先を決める"),b->{Mark m=selected();if(m!=null)picking=m.id();},width-PANEL_WIDTH+3,height-51,PANEL_WIDTH-14);
        raid=hidden("",b->raid(),width-PANEL_WIDTH+3,height-72,PANEL_WIDTH-14);
        caravan=hidden(Tr.of("自分の村から隊商を送る"),b->{Mark m=selected();if(m!=null)minecraft.gui.setScreen(new TradeScreen(m.id()));},width-PANEL_WIDTH+3,height-93,PANEL_WIDTH-14);
        yes=hidden(Tr.of("介入する"),b->{if(asking!=null)MapClient.order(asking);asking=null;buttons();},width/2-84,height/2+34,80);no=hidden(Tr.of("やめる"),b->{asking=null;buttons();},width/2+4,height/2+34,80);buttons();
    }
    private Detail chosen(){Mark m=selected();return m==null?null:MapClient.DATA.detail(m.kind(),m.id());}
    /** Which buttons there are follows from the selected village alone. The server checks again. */
    private void buttons(){
        nations.setVisible(!RealmClient.state.rows().isEmpty());
        Detail d=chosen();boolean free=asking==null&&picking<0&&d!=null&&d.orders()&&d.kind()!=MapPayloads.CORE;
        Mark at=selected();caravan.setVisible(asking==null&&picking<0&&at!=null&&at.kind()==MapPayloads.REMOTE&&TradeClient.state.village()>=0);if(caravan.isVisible())caravan.setY(free?d.raid()>0?height-93:height-72:height-51);
        route.setVisible(free);raid.setVisible(free&&d.raid()>0);if(raid.isVisible())raid.setMessage(Tr.text(d.fought()?Tr.of("襲撃から撤退する"):Tr.of("襲撃に介入する")));yes.setVisible(asking!=null);no.setVisible(asking!=null);
    }
    private void raid(){
        Detail d=chosen();Mark m=selected();if(d==null||d.raid()<=0)return;
        if(d.fought()){MapClient.order(new Order(MapPayloads.WITHDRAW,d.id(),-1,d.raid()));return;}
        asking=new Order(MapPayloads.INTERVENE,d.id(),-1,d.raid());
        question=font.split(Tr.text(Tr.of("%s (X %s、Z %s) の土地を読み込み、守備隊と襲撃者を出します。\n村がもう建っていれば、広場で戦い、建物は壊しません。まだ建っていなければ、高さ%sに石レンガの戦場 (33×33) を作り、そこにある地形は元に戻りません。",name(m),m.x(),m.z(),m.y())),QUESTION-20);buttons();
    }
    private static final int QUESTION=270;
    private void question(GuiGraphicsExtractor g){
        if(picking>=0)banner(g,Tr.of("%s の交易先の村を押してください (Escで取り消し)",MapClient.village(picking)),TEXT);
        else if(saidAt>=0&&System.nanoTime()-saidAt<5_000_000_000L)banner(g,said,saidDone?0xFF9BE28A:RED);
        if(asking==null)return;int x=width/2-QUESTION/2,y=height/2-52;g.fill(0,0,width,height,0x90000000);g.fill(x,y,x+QUESTION,height/2+58,0xFF1A1D24);
        g.text(font,Tr.show(Tr.of("襲撃への介入")),x+10,y+8,0xFFFFFFFF);int at=y+24;for(var l:question){g.text(font,l,x+10,at,TEXT);at+=11;}
    }
    private void banner(GuiGraphicsExtractor g,String s,int color){int w=font.width(Tr.show(s)),free=selected()==null?width:width-PANEL_WIDTH-4,x=Math.max(4,(free-w)/2-6);g.fill(x,14,x+w+12,30,PANEL);g.text(font,Tr.show(s),x+6,18,color);}
    /** True when the click has ended the choice of a destination. */
    private boolean answered(MouseButtonEvent e){
        if(picking<0||onList(e.x(),e.y()))return false;
        if(e.button()!=InputConstants.MOUSE_BUTTON_LEFT){picking=-1;buttons();return true;}return false;
    }
    private void picked(Mark to){
        int from=picking;picking=-1;if(to==null||to.kind()==MapPayloads.CORE){say(to==null?Tr.of("そこに村はありません。取り消しました。"):Tr.of("コア村との取り引きは、遠隔村を選んで「自分の村から隊商を送る」から始めます。"),false);buttons();return;}
        if(to.id()==from){say(Tr.of("同じ村は選べません。"),false);buttons();return;}MapClient.order(new Order(MapPayloads.ROUTE,from,to.id(),0));buttons();
    }

    // ---- list of what happened ----
    private static final int LIST=196,ROW=23;static boolean list,caravans;private int from;
    private int listTop(){return narrow()?38:14;}
    private int rows(){return Math.max(1,(height-42-listTop()-18)/ROW);}
    private boolean onList(double x,double y){return list&&x>=4&&x<4+LIST&&y>=listTop()&&y<height-42;}
    private List<Event> events(){return MapClient.DATA.events(caravans);}
    private void clickList(double x,double y){
        double in=y-listTop();if(in<16){boolean c=x>=4+LIST/2;if(c!=caravans){caravans=c;from=0;}return;}
        int i=from+(int)((in-18)/ROW);var l=events();if(in<18||i>=l.size()||i>=from+rows())return;Event e=l.get(i);
        camera.look(e.x(),e.z());if(camera.scale>MapRules.TRIP_SCALE)camera.scale=20;
        kind=e.type()==MapPayloads.AMBUSH?MapPayloads.NONE:e.type()==MapPayloads.RAID?MapPayloads.REMOTE:MapPayloads.CORE;id=kind==MapPayloads.NONE?0:e.village();ask();
    }
    static String ago(long ticks){long s=Math.max(0,ticks/20);return s<60?Tr.of("%s秒前",s):s<3600?Tr.of("%s分前",s/60):s<86400?Tr.of("%s時間前",s/3600):Tr.of("%s日前",s/86400);}
    static String title(Event e){
        if(e.type()==MapPayloads.AMBUSH)return Tr.of("隊商 村%s→村%s%s",e.village(),e.to(),e.result()==MapPayloads.SACKED?Tr.of(" 全滅"):Tr.of(" 突破"));
        String v=e.type()==MapPayloads.RAID?MapClient.village(e.village()):Tr.of("コア村 #%s",e.village());
        return v+(e.ended()<0?Tr.of(" 襲撃中"):e.type()==MapPayloads.RAID?e.result()==MapPayloads.DEFENDED?Tr.of(" 撃退"):Tr.of(" 略奪された"):switch(Raid.Result.values()[Math.clamp(e.result(),0,Raid.Result.values().length-1)]){case DEFENDED->Tr.of(" 撃退");case SACKED->Tr.of(" 守りきれず");case TIMEOUT->Tr.of(" 時間切れ");case NO_ENTRY->Tr.of(" 現れず");case STOPPED->Tr.of(" 中止");});
    }
    private static String harm(Event e){return e.ended()<0?"":e.type()==MapPayloads.AMBUSH?Tr.of("  失った荷 %s",e.lost()):Tr.of("  死者 %s  被害 %s%s",e.dead(),e.lost(),e.broken()>0?Tr.of("  壁 %s",e.broken()):"");}
    private void list(GuiGraphicsExtractor g){
        if(!list)return;int y=listTop();var l=events();from=Math.clamp(from,0,Math.max(0,l.size()-rows()));g.fill(4,y,4+LIST,height-42,PANEL);
        g.fill(caravans?4+LIST/2:4,y,caravans?4+LIST:4+LIST/2,y+15,0x40FFFFFF);g.text(font,Tr.show(Tr.of("襲撃")),12,y+4,caravans?DIM:TEXT);g.text(font,Tr.show(Tr.of("隊商")),12+LIST/2,y+4,caravans?TEXT:DIM);
        if(l.isEmpty())g.text(font,Tr.show(Tr.of("まだ何も起きていません。")),12,y+22,DIM);long now=minecraft.level.getGameTime();
        for(int i=0;i<rows()&&from+i<l.size();i++){Event e=l.get(from+i);int at=y+20+i*ROW;g.text(font,Tr.show(title(e)),12,at,e.ended()<0?RED:TEXT);g.text(font,Tr.show((e.ended()<0?Tr.of("%sから",ago(now-e.began())):ago(now-e.ended()))+harm(e)),12,at+10,DIM);}
        if(l.size()>rows()){int h=height-42-y-18,size=Math.max(8,h*rows()/l.size()),at=y+18+(h-size)*from/(l.size()-rows());g.fill(2+LIST,at,4+LIST,at+size,0x80FFFFFF);}
    }
    /** Where raids ended in the last five minutes: blue when they were beaten off, brown when not. */
    private int aftermath(MapQuads q,int size){
        int n=0;long now=minecraft.level.getGameTime();
        for(Event e:MapClient.DATA.events(false)){
            if(e.ended()<0||now-e.ended()>=MapRules.AFTERMATH_TICKS)continue;Mark m=MapClient.DATA.mark(e.type()==MapPayloads.RAID?MapPayloads.REMOTE:MapPayloads.CORE,e.village());if(m!=null&&m.raided())continue;
            double x=camera.screenX(e.x()+.5),y=camera.screenY(e.z()+.5);if(x<-20||y<-20||x>width+20||y>height+20)continue;
            boolean core=e.type()==MapPayloads.CORE_RAID;q.icon(x+(core?8:size*.6),y-(core?8:size*.6),Math.max(7,size),e.result()==0?0xFF8FB7E8:0xFFC08A5E);n++;
        }
        return n;
    }
    int shownAftermath;
    /** Where the whole sentence is too long for the button, the colour says whether it is on. */
    private static Component onOff(String all,String name,boolean on){var f=net.minecraft.client.Minecraft.getInstance().font;return f.width(Tr.show(all))<=45?Tr.text(all):Tr.text(name).withStyle(on?net.minecraft.ChatFormatting.GREEN:net.minecraft.ChatFormatting.GRAY);}
    private static Component terrainText(){return onOff(Tr.of("地形: %s",terrain?"ON":"OFF"),Tr.of("地形"),terrain);}
    private static Component regionText(){return onOff(Tr.of("地方: %s",region?"ON":"OFF"),Tr.of("地方"),region);}
    private static Component tradeText(){return onOff(Tr.of("交易: %s",trade?"ON":"OFF"),Tr.of("交易"),trade);}
    /** No room for all buttons beside the box in the corner. */
    private boolean narrow(){return width<426;}
    private void home(){if(minecraft.player!=null)camera.look(minecraft.player.getX(),minecraft.player.getZ());}
    @Override public void tick(){
        if(minecraft.level==null||minecraft.level.dimension()!=Level.OVERWORLD){onClose();return;}
        buttons();if(!minecraft.isPaused())MapClient.DATA.tick();sinceAsked++;if(++open%100==0)RealmClient.ask(RealmPayloads.LOOK,-1);if(open%100==50)TradeClient.look(-1);if(sinceAsked>=MapRules.VIEW_GAP)ask();if(region)wide.ask(camera,width,height);else wide.stop();
    }
    private int open;
    View asked(){return asked;}
    /** Asks only for something new. The server keeps sending what changes until the map is closed. */
    private void ask(){View v=MapData.view(camera,width,height,kind,id,trade);if(v.equals(asked))return;asked=v;sinceAsked=0;answered=MapClient.send(v);}
    @Override public void removed(){land.close();wide.close();lastScale=camera.scale;MapClient.send(View.CLOSED);}

    // ---- input ----
    private boolean onPanel(double x,double y){return selected()!=null&&x>=width-PANEL_WIDTH-4&&y<height-28;}
    @Override public boolean keyPressed(KeyEvent e){
        if((asking!=null||picking>=0)&&e.key()==InputConstants.KEY_ESCAPE){asking=null;picking=-1;buttons();return true;}
        if(MapClient.KEY.matches(e)){onClose();return true;}return super.keyPressed(e);}
    @Override public boolean mouseClicked(MouseButtonEvent e,boolean twice){
        // Nothing but an answer while there is a question.
        if(asking!=null){if(!yes.mouseClicked(e,twice))no.mouseClicked(e,twice);return true;}
        if(super.mouseClicked(e,twice)){setFocused(null);return true;}
        if(answered(e))return true;
        if(onList(e.x(),e.y())){if(e.button()==InputConstants.MOUSE_BUTTON_LEFT)clickList(e.x(),e.y());return true;}
        if(e.button()!=InputConstants.MOUSE_BUTTON_LEFT||onPanel(e.x(),e.y()))return false;
        pressed=true;moved=false;pressX=e.x();pressY=e.y();return true;
    }
    @Override public boolean mouseDragged(MouseButtonEvent e,double dx,double dy){
        if(!pressed)return super.mouseDragged(e,dx,dy);
        // A click with an unsteady hand is still a click.
        if(!moved&&Math.hypot(e.x()-pressX,e.y()-pressY)<3)return true;
        if(!moved){moved=true;dx=e.x()-pressX;dy=e.y()-pressY;}camera.drag(dx,dy);return true;
    }
    @Override public boolean mouseReleased(MouseButtonEvent e){
        if(!pressed)return super.mouseReleased(e);pressed=false;if(!moved)choose(e.x(),e.y());return true;
    }
    @Override public boolean mouseScrolled(double x,double y,double sx,double sy){if(sy==0)return false;if(onList(x,y)){from=Math.max(0,from-(int)Math.signum(sy)*2);return true;}camera.zoom(sy,x,y);return true;}
    private void choose(double x,double y){
        Mark best=null;double near=9;
        for(Mark m:MapClient.DATA.marks()){double d=Math.hypot(camera.screenX(m.x()+.5)-x,camera.screenY(m.z()+.5)-y)-(m.kind()==MapPayloads.CORE?2:0);if(d<near){near=d;best=m;}}
        if(picking>=0){picked(best);return;}
        kind=best==null?MapPayloads.NONE:best.kind();id=best==null?0:best.id();buttons();ask();
    }
    public Mark selected(){return MapClient.DATA.mark(kind,id);}

    // ---- drawing ----
    @Override public void extractBackground(GuiGraphicsExtractor g){g.fill(0,0,width,height,BACK);}
    @Override public void extractRenderState(GuiGraphicsExtractor g){
        int mx=g.mouseX(),my=g.mouseY();
        long t=System.nanoTime();if(region&&(without&16)==0)wide.draw(g,camera,width,height,MapRules.CELL/camera.scale>=80);if(terrain&&(without&1)==0)land.draw(g,camera,width,height);spent(0,t);t=System.nanoTime();
        if((without&2)==0){still().draw(g);if(trade&&(without&128)==0){MapQuads q=MapQuads.plain(width,height);caravans(q);q.draw(g);}}spent(1,t);t=System.nanoTime();
        if((without&4)==0)marks(g);player(g);g.nextStratum();spent(2,t);t=System.nanoTime();
        if((without&8)!=0)return;labels(g);corner(g,mx,my);list(g);panel(g);question(g);if(asking!=null)g.nextStratum();super.extractRenderState(g);spent(3,t);
    }
    private record Seen(double x,double z,double scale,int width,int height,long version,Mark chosen,boolean trade,boolean region,int without){}
    private Seen seen;private MapQuads still;
    /** Squares, grid and routes, put together anew only when the view or the villages have changed. */
    private MapQuads still(){
        Seen now=new Seen(camera.x,camera.z,camera.scale,width,height,MapClient.DATA.version(),selected(),trade,region,without);if(now.equals(seen))return still;
        seen=now;still=MapQuads.plain(width,height);if((without&64)==0){squares(still);grid(still);}if(trade&&(without&128)==0)routes(still);return still;
    }
    private void squares(MapQuads q){
        for(var s:MapClient.DATA.squares()){
            int x0=camera.edgeX((double)s.x()*MapRules.CELL),x1=camera.edgeX((s.x()+1.0)*MapRules.CELL),y0=camera.edgeY((double)s.z()*MapRules.CELL),y1=camera.edgeY((s.z()+1.0)*MapRules.CELL);
            if(x1<=0||y1<=0||x0>=width||y0>=height)continue;int c=culture(s.culture());q.add(x0,y0,x1,y1,(region?0x16000000:0x28000000)|c);
            // From afar two sides are enough: the neighbours bring the others.
            if(x1-x0>=40)q.outline(x0,y0,x1,y1,0x50000000|c);else if(x1-x0>=12){q.add(x0,y0,x1,y0+1,0x70000000|c);q.add(x0,y0+1,x0+1,y1,0x70000000|c);}
        }
    }
    static int culture(int c){return CULTURES[Math.floorMod(c,CULTURES.length)];}
    private int step(){return camera.grid(64);}
    private void grid(MapQuads q){
        int n=step();for(long x=first(camera.worldX(0),n);camera.edgeX(x)<width;x+=n)q.add(camera.edgeX(x),0,camera.edgeX(x)+1,height,LINE);
        for(long z=first(camera.worldZ(0),n);camera.edgeY(z)<height;z+=n)q.add(0,camera.edgeY(z),width,camera.edgeY(z)+1,LINE);
    }
    private static final int ROUTE=0x60F2E3B0,SET_ROUTE=0xB0FFD86B,CHOSEN_ROUTE=0xF0FFFFFF,ARROWS=1500;
    /** Lines from every village to where its caravans go next. */
    private void routes(MapQuads q){
        double thin=MapRules.CELL/camera.scale<20?.5:1;Mark chosen=selected();
        for(Mark m:MapClient.DATA.marks()){var r=m.route();if(r.to()<0)continue;line(q,m.x(),m.z(),r.x(),r.z(),m==chosen?1.5:thin,m==chosen?CHOSEN_ROUTE:r.set()?SET_ROUTE:ROUTE);}
        if(camera.scale>MapRules.TRIP_SCALE)return;
        // The caravans of a village outside the view have a line too, as far as they are known.
        var ways=new HashSet<Long>();for(var t:MapClient.DATA.trips()){Mark m=MapClient.DATA.mark(MapPayloads.REMOTE,t.from());if(m==null)m=MapClient.DATA.mark(MapPayloads.DEMO,t.from());if((m==null||m.route().to()!=t.to())&&ways.add((long)t.from()<<32|t.to()))line(q,t.x0(),t.z0(),t.x1(),t.z1(),thin,ROUTE);}
    }
    /** The caravans under way. */
    private void caravans(MapQuads q){
        shownTrips=0;if(camera.scale>MapRules.TRIP_SCALE)return;double now=clock(),size=MapRules.CELL/camera.scale>=60?4:3;
        for(var t:MapClient.DATA.trips()){
            double part=t.part(now);if(part>=1||part<=0)continue;double x=camera.screenX(t.x0()+(t.x1()-t.x0())*part+.5),y=camera.screenY(t.z0()+(t.z1()-t.z0())*part+.5);
            if(x<-5||y<-5||x>width+5||y>height+5)continue;if(shownTrips>=ARROWS)break;shownTrips++;
            double dx=t.x1()-t.x0(),dy=t.z1()-t.z0(),l=Math.max(1e-6,Math.hypot(dx,dy));q.arrow(x,y,dx/l,dy/l,size+1.5,0xE0101216);q.arrow(x,y,dx/l,dy/l,size,0xFFFFE9A0);
        }
    }
    int shownTrips;
    private double clock(){return MapClient.DATA.clock(minecraft.isPaused()?0:minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false));}
    private void line(MapQuads q,double wx0,double wz0,double wx1,double wz1,double wide,int color){
        double x0=camera.screenX(wx0+.5),y0=camera.screenY(wz0+.5),x1=camera.screenX(wx1+.5),y1=camera.screenY(wz1+.5);
        if(Math.max(x0,x1)<0||Math.min(x0,x1)>width||Math.max(y0,y1)<0||Math.min(y0,y1)>height)return;q.line(x0,y0,x1,y1,wide,color);
    }
    private static long first(double from,int n){return (long)Math.ceil(from/n)*n;}
    private void labels(GuiGraphicsExtractor g){
        int n=step();g.fill(0,0,width,11,0xA0101216);
        for(long x=first(camera.worldX(0),n);camera.edgeX(x)<width;x+=n)if(camera.edgeX(x)>40)g.text(font,Long.toString(x),camera.edgeX(x)+2,2,DIM);
        for(long z=first(camera.worldZ(0),n);camera.edgeY(z)<height;z+=n)if(camera.edgeY(z)>12&&camera.edgeY(z)<height-52)g.text(font,Long.toString(z),2,camera.edgeY(z)+2,DIM);
        g.text(font,"X→ Z↓",2,2,DIM);
    }
    private void marks(GuiGraphicsExtractor g){
        double square=MapRules.CELL/camera.scale;int size=square>=48?11:square>=20?9:square>=12?7:5;Mark chosen=selected();
        MapQuads frame=MapQuads.plain(width,height),remotes=MapQuads.picture(REMOTE,width,height),cores=MapQuads.picture(CORE,width,height),raids=MapQuads.picture(RAID,width,height);
        // The square of a village shows the colour of its realm.
        var state=RealmClient.state;if(!state.rows().isEmpty()){MapQuads realms=MapQuads.plain(width,height);for(Mark m:MapClient.DATA.marks()){var r=m.kind()==MapPayloads.REMOTE?state.of(m.id()):null;if(r==null)continue;
            int cx=MapRules.cell(m.x())*MapRules.CELL,cz=MapRules.cell(m.z())*MapRules.CELL,x0=(int)Math.floor(camera.screenX(cx)),y0=(int)Math.floor(camera.screenY(cz)),x1=(int)Math.floor(camera.screenX(cx+MapRules.CELL)),y1=(int)Math.floor(camera.screenY(cz+MapRules.CELL));
            if(x1>0&&y1>0&&x0<width&&y0<height)realms.add(x0,y0,x1,y1,0x60000000|r.color());}realms.draw(g);}
        List<Mark> named=new ArrayList<>();
        for(Mark m:MapClient.DATA.marks()){
            boolean core=m.kind()==MapPayloads.CORE;
            double x=camera.screenX(m.x()+.5),y=camera.screenY(m.z()+.5);if(x<-20||y<-20||x>width+20||y>height+20)continue;
            if(m==chosen){int r=(core?15:size)/2+3,cx=(int)Math.floor(x+.5),cy=(int)Math.floor(y+.5);frame.outline(cx-r,cy-r,cx+r,cy+r,0xFFFFFFFF);}
            if(core)cores.icon(x,y,15,m.mine()?0xFFFFD34D:0xFFC9D3E0);else remotes.icon(x,y,size,0xFF000000|(m.kind()==MapPayloads.DEMO?0xE8E8E8:culture(m.culture())));
            if(m.raided())raids.icon(x+(core?8:size*.6),y-(core?8:size*.6),Math.max(7,size),-1);
            if(square>=80)named.add(m);
        }
        // Names give way to each other: first the chosen one, the villages of players and those under attack, then the larger ones.
        named.sort(java.util.Comparator.comparingInt((Mark m)->m==chosen?0:m.kind()==MapPayloads.CORE?1:m.raided()?2:3+5-m.tier()));List<int[]> taken=new ArrayList<>();
        for(Mark m:named){String s=name(m);int w=font.width(Tr.show(s)),x=(int)Math.floor(camera.screenX(m.x()+.5)+.5)-w/2,y=(int)Math.floor(camera.screenY(m.z()+.5)+.5)+(m.kind()==MapPayloads.CORE?10:size/2+3);
            if(taken.stream().anyMatch(t->x<t[1]+3&&x+w>t[0]-3&&y<t[2]+10&&y+10>t[2]))continue;taken.add(new int[]{x,x+w,y});g.text(font,Tr.show(s),x,y,TEXT);}
        // The caravans of the player's own village.
        var trade=TradeClient.state;if(!trade.trips().isEmpty()){MapQuads own=MapQuads.plain(width,height);double hx=camera.screenX(trade.x()+.5),hy=camera.screenY(trade.z()+.5);for(var r:trade.trips()){
            double tx=camera.screenX(r.x()+.5),ty=camera.screenY(r.z()+.5),l=Math.hypot(tx-hx,ty-hy),way=TradeClient.way(r);if(l<1)continue;own.line(hx,hy,tx,ty,2,0xC0FFD34D);if(way>=0){double s=r.stage()==0?1:-1;own.arrow(hx+(tx-hx)*way,hy+(ty-hy)*way,(tx-hx)/l*s,(ty-hy)/l*s,8,0xFF000000);own.arrow(hx+(tx-hx)*way,hy+(ty-hy)*way,(tx-hx)/l*s,(ty-hy)/l*s,6,0xFFFFD34D);}}own.draw(g);}
        MapQuads over=MapQuads.picture(OVER,width,height);shownAftermath=aftermath(over,size);over.draw(g);remotes.draw(g);cores.draw(g);raids.draw(g);frame.draw(g);
    }
    private void player(GuiGraphicsExtractor g){
        var p=minecraft.player;if(p==null)return;g.pose().pushMatrix();g.pose().translate((float)camera.screenX(p.getX()),(float)camera.screenY(p.getZ()));
        // Yaw 0 looks along +Z, which is down on the map; the picture points up.
        g.pose().rotate((float)Math.toRadians(p.getYRot()+180));g.blit(GuiPipeline.TEXTURED,PLAYER,-6,-6,0,0,12,12,12,12,-1);g.pose().popMatrix();
    }
    static String name(Mark m){return switch(m.kind()){case MapPayloads.REMOTE->m.owner().isEmpty()?Tr.of("遠隔村 %s",m.id()):m.owner();case MapPayloads.DEMO->Tr.of("検証村 %s",m.id());default->Tr.of("コア村 #%s",m.id());};}

    private void corner(GuiGraphicsExtractor g,int mx,int my){
        String at="X "+(long)Math.floor(camera.worldX(mx))+"  Z "+(long)Math.floor(camera.worldZ(my));int bar=camera.grid(40);String far=Tr.of("%sブロック",bar);int length=(int)Math.round(bar/camera.scale);
        int w=Math.max(Math.max(font.width(Tr.show(at)),font.width(Tr.show(far))+length+6),150)+8,x=8,y=height-37;g.fill(x-4,y-4,x+w,height,PANEL);
        g.text(font,Tr.show(at),x,y,TEXT);g.fill(x,y+16,x+length,y+17,TEXT);g.fill(x,y+13,x+1,y+17,TEXT);g.fill(x+length-1,y+13,x+length,y+17,TEXT);g.text(font,Tr.show(far),x+length+5,y+11,DIM);
        g.text(font,Tr.show(Tr.of("文化")),x,y+23,DIM);int c=x+Math.max(24,font.width(Tr.show(Tr.of("文化")))+4),step=24-(c-x-24)/4;for(int i=0;i<CULTURES.length;i++){g.fill(c+i*step,y+23,c+8+i*step,y+31,0xFF000000|CULTURES[i]);g.text(font,Integer.toString(i),c+11+i*step,y+23,DIM);}
        if(!answered){String s=Tr.of("このサーバーに村MODがないため、村は表示できません。");g.fill(4,14,12+font.width(Tr.show(s)),28,PANEL);g.text(font,Tr.show(s),8,17,RED);}
    }
    private int row;
    private void row(GuiGraphicsExtractor g,String label,String value,int color){int x=width-PANEL_WIDTH+2;g.text(font,Tr.show(label),x,row,DIM);g.text(font,Tr.show(value),width-10-font.width(Tr.show(value)),row,color);row+=11;}
    private void panel(GuiGraphicsExtractor g){
        Mark m=selected();if(m==null)return;boolean core=m.kind()==MapPayloads.CORE;Detail d=MapClient.DATA.detail(m.kind(),m.id());
        int x=width-PANEL_WIDTH-4;g.fill(x,14,width-4,height-28,PANEL);g.fill(x,14,x+3,height-28,0xFF000000|(core?0xFFD34D:m.kind()==MapPayloads.DEMO?0xE8E8E8:culture(m.culture())));
        row=20;g.text(font,Tr.show(name(m)),x+6,row,0xFFFFFFFF);row+=14;
        row(g,Tr.of("位置"),m.x()+", "+m.z(),TEXT);if(minecraft.player!=null)row(g,Tr.of("距離"),String.format(Locale.ROOT,"%,d",Math.round(Math.hypot(m.x()-minecraft.player.getX(),m.z()-minecraft.player.getZ()))),TEXT);
        if(core)row(g,Tr.of("所有者"),m.owner(),TEXT);else{row(g,Tr.of("文化"),Integer.toString(m.culture()),TEXT);row(g,Tr.of("ティア"),Integer.toString(m.tier()),TEXT);}
        var realm=m.kind()==MapPayloads.REMOTE?RealmClient.state.of(m.id()):null;if(realm!=null)row(g,Tr.of("国"),realm.name(),0xFF000000|realm.color());
        if(m.population()>=0)row(g,core?Tr.of("住民"):Tr.of("人口"),Tr.of("%s人",m.population()),TEXT);
        if(d==null){row+=4;g.text(font,Tr.show(Tr.of("読み込み中…")),x+6,row,DIM);return;}
        if(!d.allowed()){row+=4;for(String s:new String[]{Tr.of("中のようすは、村コアの"),Tr.of("そばまで行くと見られます。")}){g.text(font,Tr.show(s),x+6,row,DIM);row+=11;}return;}
        if(d.attackFull()>0){row(g,Tr.of("襲撃中 攻め手"),d.attack()+" / "+d.attackFull(),RED);row(g,Tr.of("　　　 守り手"),d.defense()+" / "+d.defenseFull(),RED);}else row(g,Tr.of("襲撃"),Tr.of("なし"),TEXT);
        if(!core){
            if(m.route().to()>=0)row(g,m.route().set()?Tr.of("定期交易"):Tr.of("交易 (自動)"),Tr.of("村 %s へ",m.route().to()),TEXT);
            row+=4;g.text(font,Tr.show(Tr.of("在庫 (計算上の数)")),x+6,row,DIM);row+=12;for(int i=0;i<d.stock().size()&&i<GOODS.length;i++)row(g,GOODS[i],String.format(Locale.ROOT,"%,d",d.stock().get(i)),TEXT);return;
        }
        row+=4;g.text(font,Tr.show(Tr.of("倉庫 (実アイテム) %s個",d.total())),x+6,row,DIM);row+=12;int shown=0;
        for(var s:d.items()){
            if(row>height-50)break;Identifier key=Identifier.tryParse(s.item());var item=key==null?Items.AIR:BuiltInRegistries.ITEM.getValue(key);shown++;
            g.fakeItem(new ItemStack(item),x+6,row-4);String n="×"+s.count();g.text(font,font.plainSubstrByWidth(Tr.show(item==Items.AIR?s.item():Component.translatable(item.getDescriptionId()).getString()),PANEL_WIDTH-44-font.width(Tr.show(n))),x+25,row,TEXT);g.text(font,Tr.show(n),width-10-font.width(Tr.show(n)),row,TEXT);row+=15;
        }
        if(d.kinds()>shown)g.text(font,Tr.show(Tr.of("ほか %s種類",d.kinds()-shown)),x+6,row,DIM);
    }
}
