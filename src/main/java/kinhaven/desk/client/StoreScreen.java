package kinhaven.desk.client;

import kinhaven.Tr;
import kinhaven.desk.DeskPayloads.Building;
import kinhaven.desk.DeskPayloads.Stock;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.world.item.ItemStack;

/** Everything in the warehouses. */
final class StoreScreen extends DeskPage {
    private static final int HEAD=17,ROW=17;
    private static String find="";private int first;
    StoreScreen(){super(STORE,Tr.of("倉庫"));}
    private int right(){return width-4-Math.clamp(width*32/100,126,180);}
    private int columns(){return Math.max(1,(right()-12)/130);}
    private int rows(){return Math.max(1,(bottom()-TOP-HEAD-2)/ROW);}
    private static String name(Stock s){return stack(s.item()).getHoverName().getString();}
    private List<Stock> list(){return state().stock().stream().filter(s->!stack(s.item()).isEmpty()&&(find.isEmpty()||name(s).toLowerCase(Locale.ROOT).contains(find)||s.item().contains(find))).toList();}
    private int lines(){return (list().size()+columns()-1)/columns();}
    @Override void build(){
        EditBox search=addRenderableWidget(new EditBox(font,right()-94,TOP+2,86,12,Tr.text(Tr.of("品を探す"))));search.setHint(Tr.text(Tr.of("探す")));search.setMaxLength(32);search.setValue(find);search.setResponder(t->{find=t.strip().toLowerCase(Locale.ROOT);first=0;});
        button(Tr.of("残す数"),right()+4,bottom()-23,width-12-right(),19,()->minecraft.gui.setScreen(new KeepScreen()));
    }
    @Override public boolean mouseScrolled(double x,double y,double sideways,double up){first=Math.clamp(first-(int)Math.signum(up)*2,0,Math.max(0,lines()-rows()));return true;}
    @Override public void extractRenderState(GuiGraphicsExtractor g){
        var s=state();int r=right();g.fill(4,TOP,r-4,bottom(),PANEL);g.fill(r,TOP,width-4,bottom(),PANEL);var l=list();first=Math.clamp(first,0,Math.max(0,lines()-rows()));g.text(font,Tr.show(Tr.of("%s種類",l.size())),10,TOP+5,DIM);int w=(r-12)/columns();
        for(int i=0;i<rows()*columns()&&first*columns()+i<l.size();i++){Stock k=l.get(first*columns()+i);int x=8+i%columns()*w,y=TOP+HEAD+i/columns()*ROW;ItemStack t=stack(k.item());g.fakeItem(t,x,y);String n=String.format(Locale.ROOT,"%,d",k.count());right(g,n,x+w-8,y+5,TEXT);g.text(font,cut(name(k),w-32-font.width(n)),x+19,y+5,DIM);}
        bar(g,r-4,TOP+HEAD,rows()*ROW,first,rows(),lines());if(l.isEmpty())g.text(font,Tr.show(find.isEmpty()?Tr.of("倉庫は空です"):Tr.of("見つかりません")),10,TOP+HEAD+5,DIM);
        int food=s.sight().food(),y=TOP+6;long rooms=s.sight().buildings().stream().filter(b->b.kind()==Building.STORE).count();
        String[] t={Tr.of("食べ物 %s食",s.meals()),food<0?"":Tr.of("今の人数で、あと%s日分です。",food<100?food/10+"."+food%10:food/10),Tr.of("倉庫の部屋 %s",rooms),Tr.of("防具と弓を入れると、衛兵が自分で取りに来ます。"),Tr.of("倉庫を増やすには、倉庫の登録札でチェストを右クリックします。")};
        for(int i=0;i<t.length;i++){if(t[i].isEmpty())continue;for(var f:font.split(Tr.text(t[i]),width-14-r)){if(y>bottom()-34)break;g.text(font,f,r+6,y,i==0?TEXT:i==1?food<10?BAD:food<20?GOLD:GOOD:i==2?TEXT:DIM);y+=11;}y+=3;}
        foot(g,Tr.of("「残す数」で、使わずに残す数と、ほかの村へ送る物を決めます。"));super.extractRenderState(g);
    }
}
