package kinhaven.desk.client;

import kinhaven.Tr;
import kinhaven.desk.MakePayloads;
import kinhaven.desk.MakePayloads.Ask;
import kinhaven.desk.MakePayloads.Lack;
import kinhaven.desk.MakePayloads.Row;
import kinhaven.desk.MakePayloads.State;
import kinhaven.work.Crafts;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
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

/** On the left what the village keeps ready, on the right everything it could make. */
public final class MakeScreen extends Screen {
    private static final int BACK=0xFF23262D,PANEL=0xF2101216,TEXT=0xFFE8E8E8,DIM=0xFFA8ACB4,GOOD=0xFF9BE28A,BAD=0xFFFF6B5E,GOLD=0xFFFFD34D;
    public static final int TOP=28,HEAD=18,ROW=18;
    private static final int[] KEEPS={1,2,4,8,16,32,64,128,256,512,1024};
    private static String find="";
    private int first,firstItem,waited;private int chosen;private Button less,more,stop,buy,favourites;private EditBox search;private List<Item> shown=List.of();private int[] from=new int[0];private String by="";
    public MakeScreen(){super(Tr.text(Tr.of("作る物")));}
    private static State state(){return MakeClient.state;}
    private int village(){return DeskClient.state.village();}
    private void ask(int what,int item,int count){Ask a=new Ask(what,village(),item,count);if(ClientPlayNetworking.canSend(Ask.TYPE))ClientPlayNetworking.send(a);}
    @Override public boolean isPauseScreen(){return false;}
    private int mid(){return width*56/100;}
    private int bottom(){return height-30;}
    private int detail(){return bottom()-64;}
    private int rows(){return Math.max(1,(detail()-TOP-HEAD)/ROW);}
    private int items(){return Math.max(1,(bottom()-TOP-HEAD)/ROW);}
    private Row row(){for(Row r:state().rows())if(r.item()==chosen)return r;return null;}
    /** For tests. */
    public void choose(int item){chosen=item;buttons();}
    public void seek(String text){search.setValue(text);}
    public List<Item> shown(){return shown;}
    private static Item item(int id){return BuiltInRegistries.ITEM.byId(id);}
    private static String name(int id){return new ItemStack(item(id)).getHoverName().getString();}
    @Override protected void init(){
        int x=mid()+4;search=addRenderableWidget(new EditBox(font,x+64,TOP+3,width-x-72,12,Tr.text(Tr.of("品を探す"))));search.setHint(Tr.text(Tr.of("探す")));search.setMaxLength(32);search.setValue(find);search.setResponder(s->{find=s.strip().toLowerCase(Locale.ROOT);firstItem=0;fill();});
        addRenderableWidget(Button.builder(Tr.text(Tr.of("もどる")),b->onClose()).bounds(width-54,4,50,20).build());
        favourites=addRenderableWidget(Button.builder(Tr.text(Tr.of("住民の好物を頼む")),b->ask(MakePayloads.FAVOURITES,0,0)).bounds(width-164,4,106,20).build());
        int y=bottom()-21;less=addRenderableWidget(Button.builder(Tr.text(Tr.of("減らす")),b->step(-1)).bounds(8,y,42,18).build());more=addRenderableWidget(Button.builder(Tr.text(Tr.of("増やす")),b->step(1)).bounds(52,y,42,18).build());
        stop=addRenderableWidget(Button.builder(Tr.text(Tr.of("やめる")),b->{ask(MakePayloads.KEEP,chosen,0);chosen=0;}).bounds(96,y,42,18).build());buy=addRenderableWidget(Button.builder(Tr.text(Tr.of("材料を買いに行く")),b->ask(MakePayloads.BUY,chosen,0)).bounds(140,y,Math.max(60,mid()-148),18).build());
        ask(MakePayloads.CATALOG,0,0);fill();buttons();
    }
    private void step(int by){Row r=row();if(r==null)return;int n=r.keep();if(by>0){for(int k:KEEPS)if(k>n){n=k;break;}}else for(int i=KEEPS.length-1;i>=0;i--)if(KEEPS[i]<n){n=KEEPS[i];break;}if(n!=r.keep())ask(MakePayloads.KEEP,chosen,n);}
    /** The shortest name which fits comes first, or without a search the order of the registry, where things of one kind stand together. */
    private void fill(){
        from=state().catalog();by=find;List<Item> l=new ArrayList<>(Arrays.stream(from).mapToObj(MakeScreen::item).filter(i->find.isEmpty()||new ItemStack(i).getHoverName().getString().toLowerCase(Locale.ROOT).contains(find)||BuiltInRegistries.ITEM.getKey(i).getPath().contains(find)).toList());
        if(!find.isEmpty())l.sort(Comparator.comparingInt(i->new ItemStack(i).getHoverName().getString().length()));shown=l;
    }
    private void buttons(){Row r=row();boolean mine=state().mine();favourites.active=mine;less.active=mine&&r!=null&&r.keep()>1;more.active=mine&&r!=null&&r.keep()<KEEPS[KEEPS.length-1];stop.active=mine&&r!=null;buy.active=mine&&r!=null&&r.lacks().stream().anyMatch(k->k.price()>0&&k.count()>k.coming());}
    @Override public void tick(){if(++waited%20==0)ask(state().catalog().length==0?MakePayloads.CATALOG:MakePayloads.LOOK,0,0);if(from!=state().catalog()||!by.equals(find))fill();int at=Math.max(0,state().rows().size()-rows());if(state().rows().stream().noneMatch(r->r.item()==chosen))at=Math.max(at,first);first=Math.clamp(first,0,at);buttons();}
    @Override public void onClose(){minecraft.gui.setScreen(DeskPage.page(DeskPage.WORK));}
    @Override public boolean mouseScrolled(double x,double y,double sideways,double up){int d=-(int)Math.signum(up)*3;if(x<mid())first=Math.clamp(first+d,0,Math.max(0,state().rows().size()-rows()));else firstItem=Math.clamp(firstItem+d,0,Math.max(0,shown.size()-items()));return true;}
    @Override public boolean mouseClicked(MouseButtonEvent e,boolean twice){
        int i=(int)Math.floor((e.y()-TOP-HEAD)/ROW);if(i>=0&&e.x()>=4&&e.x()<mid()&&i<rows()){setFocused(null);if(first+i<state().rows().size())choose(state().rows().get(first+i).item());return true;}
        if(i>=0&&i<items()&&e.x()>=mid()+4&&e.x()<width-4){setFocused(null);if(firstItem+i<shown.size())add(shown.get(firstItem+i));return true;}return super.mouseClicked(e,twice);
    }
    /** What is there already is only chosen. */
    public void add(Item i){int id=BuiltInRegistries.ITEM.getId(i);chosen=id;Row r=row();first=Math.max(0,(r==null?state().rows().size():state().rows().indexOf(r))-rows()+1);if(r==null&&state().mine())ask(MakePayloads.KEEP,id,i.getDefaultMaxStackSize()==1?1:16);buttons();}
    @Override public void extractBackground(GuiGraphicsExtractor g){g.fill(0,0,width,height,BACK);g.fill(4,TOP,mid(),bottom(),PANEL);g.fill(mid()+4,TOP,width-4,bottom(),PANEL);}
    private void right(GuiGraphicsExtractor g,String s,int x,int y,int color){g.text(font,Tr.show(s),x-font.width(Tr.show(s)),y,color);}
    private String word(Row r){return r.have()>=r.keep()?Tr.of("そろった"):r.making()>0?Tr.of("作業中"):r.can()>0?Tr.of("作れる"):r.places()!=0&&r.lacks().isEmpty()?Tr.of("場所がない"):Tr.of("材料不足");}
    private String about(Row r){
        if(r.have()>=r.keep())return Tr.of("倉庫にそろっています。減ると、また作ります。");List<String> l=new ArrayList<>();if(r.making()>0)l.add(Tr.of("今、%s個を作ったり運んだりしています。",r.making()));if(r.can()>0)l.add(Tr.of("今ある材料で、あと%s個%s作れます。",r.can(),r.can()>=r.keep()-r.have()-r.making()?"":Tr.of("は")));
        for(var at:Crafts.At.values())if((r.places()>>at.ordinal()&1)!=0)l.add(Tr.of("倉庫から8ブロック以内に、%sを置いてください。",at.label));
        if(!r.lacks().isEmpty())l.add(Tr.of("足りない材料: %s",Tr.list(r.lacks().stream().map((Lack k)->Tr.of("%s %s個%s",name(k.item()),k.count(),k.coming()>0?Tr.of(" (%s個を買いに行っている)",k.coming()):k.price()>0?Tr.of(" (1個 %sコイン)",k.price()):Tr.of(" (売る村がない)"))).toList())));
        return l.isEmpty()?Tr.of("順番を待っています。"):String.join("",l);
    }
    @Override public void extractRenderState(GuiGraphicsExtractor g){
        State s=state();int m=mid();g.text(font,Tr.show(Tr.of("作る物")),10,10,TEXT);g.text(font,font.plainSubstrByWidth(Tr.show(s.why()),width-230),46,10,GOLD);g.text(font,Tr.show(Tr.of("置いておく物 %s種類",s.rows().size())),10,TOP+5,DIM);right(g,Tr.of("今 / 置く数"),m-60,TOP+5,DIM);g.text(font,Tr.show(Tr.of("作れる物")),m+10,TOP+5,DIM);
        if(s.rows().isEmpty()){int y=TOP+HEAD+4;for(var t:font.split(Tr.text(Tr.of("右の一覧から、作ってほしい物を押してください。手の空いた人が、倉庫の材料と、近くの作業台、かまど、石切台で作ります。")),m-18)){g.text(font,t,10,y,DIM);y+=11;}}
        for(int i=0;i<rows()&&first+i<s.rows().size();i++){
            Row r=s.rows().get(first+i);int y=TOP+HEAD+i*ROW;if(r.item()==chosen)g.fill(4,y,m,y+ROW,0x40FFFFFF);g.fakeItem(new ItemStack(item(r.item())),8,y+1);String n=r.have()+" / "+r.keep();right(g,n,m-60,y+5,TEXT);g.text(font,font.plainSubstrByWidth(Tr.show(name(r.item())),m-60-font.width(Tr.show(n))-34),28,y+5,TEXT);
            String w=word(r);g.text(font,Tr.show(w),m-54,y+5,r.have()>=r.keep()?GOOD:r.making()>0||r.can()>0?GOLD:BAD);
        }
        Row r=row();g.fill(8,detail(),m-4,detail()+1,0x40FFFFFF);if(r!=null){int y=detail()+4;for(var t:font.split(Tr.text(name(r.item())+": "+about(r)),m-18)){if(y>bottom()-31)break;g.text(font,t,10,y,TEXT);y+=10;}}
        for(int i=0;i<items()&&firstItem+i<shown.size();i++){Item x=shown.get(firstItem+i);int y=TOP+HEAD+i*ROW;g.fakeItem(new ItemStack(x),m+8,y+1);int id=BuiltInRegistries.ITEM.getId(x);boolean has=s.rows().stream().anyMatch(k->k.item()==id);g.text(font,font.plainSubstrByWidth(Tr.show(new ItemStack(x).getHoverName().getString()),width-m-40),m+28,y+5,has?GOOD:TEXT);}
        if(shown.size()>items()){int h=items()*ROW,b=Math.max(8,h*items()/shown.size()),y=TOP+HEAD+(h-b)*firstItem/Math.max(1,shown.size()-items());g.fill(width-7,y,width-5,y+b,0x80FFFFFF);}
        if(shown.isEmpty()&&from.length>0)g.text(font,Tr.show(Tr.of("見つかりません")),m+10,TOP+HEAD+5,DIM);
        if(!s.answer().isEmpty()){var l=font.split(Tr.text(s.answer()),width-16);for(int i=0;i<Math.min(2,l.size());i++)g.text(font,l.get(i),8,height-24+i*11,s.done()?GOOD:BAD);}super.extractRenderState(g);
    }
}
