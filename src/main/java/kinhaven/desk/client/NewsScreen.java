package kinhaven.desk.client;

import kinhaven.Tr;
import kinhaven.desk.DeskPayloads;
import kinhaven.desk.DeskPayloads.Word;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.util.FormattedCharSequence;

/** What has happened in the village, the latest first. Opening it counts as having read it. */
final class NewsScreen extends DeskPage {
    private record Line(FormattedCharSequence text,int color,String day){}
    private int first;/** So many were new when it was opened. They stay bright until it is closed. */ private int fresh=-1;private final Word top;
    NewsScreen(){super(NEWS,Tr.of("ニュース"));var n=state().sight().news();top=n.isEmpty()?null:n.getFirst();}
    @Override void build(){if(fresh<0){fresh=state().sight().fresh();DeskClient.ask(DeskPayloads.READ,false,new int[0]);}}
    private int rows(){return Math.max(1,(bottom()-TOP-22)/11);}
    private List<Line> lines(){
        List<Line> out=new ArrayList<>();var all=state().sight().news();int later=0;for(int i=0;i<all.size();i++)if(top!=null&&all.get(i).text().equals(top.text())){later=i;break;}int day=-1;
        for(int i=0;i<all.size();i++){Word w=all.get(i);String when=w.days()==day?"":w.days()==0?Tr.of("今日"):w.days()==1?Tr.of("昨日"):Tr.of("%s日前",w.days());day=w.days();for(var f:font.split(Tr.text(w.text()),width-76)){out.add(new Line(f,i<later+fresh?TEXT:DIM,when));when="";}}return out;
    }
    @Override public boolean mouseScrolled(double x,double y,double sideways,double up){first=Math.clamp(first-(int)Math.signum(up)*3,0,Math.max(0,lines().size()-rows()));return true;}
    @Override public void extractRenderState(GuiGraphicsExtractor g){
        g.fill(4,TOP,width-4,bottom(),PANEL);g.text(font,Tr.show(Tr.of("ニュース")),10,TOP+6,TEXT);var l=lines();first=Math.clamp(first,0,Math.max(0,l.size()-rows()));if(l.isEmpty())g.text(font,Tr.show(Tr.of("村で何かが起きると、ここに残ります。")),10,TOP+20,DIM);
        for(int i=0;i<rows()&&first+i<l.size();i++){Line x=l.get(first+i);int y=TOP+20+i*11;if(!x.day.isEmpty())g.text(font,Tr.show(x.day),10,y,GOLD);g.text(font,x.text,58,y,x.color);}bar(g,width-4,TOP+20,rows()*11,first,rows(),l.size());foot(g,"");super.extractRenderState(g);
    }
}
