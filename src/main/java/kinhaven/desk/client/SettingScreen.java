package kinhaven.desk.client;

import kinhaven.Tr;
import kinhaven.build.Works;
import kinhaven.desk.DeskPayloads;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.util.FormattedCharSequence;

/** What is seldom changed: raids, what happens while the player is away, who helps; and everything which the village has to say about itself. */
final class SettingScreen extends DeskPage {
    private Button raids,away,chat,friends;private int first;
    SettingScreen(){super(SETTINGS,Tr.of("設定"));}
    private int left(){return width*42/100;}
    @Override void build(){
        int w=left()-12,y=TOP+20;raids=button("",8,y,w,19,()->rule(Works.RAIDS,(rule(Works.RAIDS)+1)%Works.CHOICES.get(Works.RAIDS).size()));away=button("",8,y+22,w,19,()->rule(Works.AWAY,1-rule(Works.AWAY)));
        chat=button("",8,y+44,w,19,()->DeskClient.ask(DeskPayloads.CHAT,false,new int[]{state().sight().chat()?0:1}));friends=button("",8,y+66,w,19,()->minecraft.gui.setScreen(new FriendScreen()));
    }
    @Override void buttons(){
        if(raids==null)return;var s=state();boolean known=s.growth().rules().length==Works.CHOICES.size();raids.active=away.active=mine()&&known;raids.setMessage(Tr.text(Tr.of("襲撃: %s",known?kinhaven.raid.Might.NAMES[rule(Works.RAIDS)]:"")));away.setMessage(Tr.text(known&&rule(Works.AWAY)==1?Tr.of("離れている間: 動く"):Tr.of("離れている間: 止まる")));
        chat.setMessage(Tr.text(s.sight().chat()?Tr.of("ニュースをチャットにも: 出す"):Tr.of("ニュースをチャットにも: 出さない")));friends.active=!s.friends().isEmpty();friends.setMessage(Tr.text(Tr.of("手伝う人: %s人",s.friends().stream().filter(f->f.helps()).count())));
    }
    private List<FormattedCharSequence> words(){List<FormattedCharSequence> out=new ArrayList<>();for(String s:state().lines())out.addAll(font.split(Tr.text(s),width-left()-22));return out;}
    private int rows(){return Math.max(1,(bottom()-TOP-22)/10);}
    @Override public boolean mouseScrolled(double x,double y,double sideways,double up){first=Math.clamp(first-(int)Math.signum(up)*3,0,Math.max(0,words().size()-rows()));return true;}
    @Override public void extractRenderState(GuiGraphicsExtractor g){
        var s=state();int m=left();g.fill(4,TOP,m,bottom(),PANEL);g.fill(m+4,TOP,width-4,bottom(),PANEL);g.text(font,Tr.show(Tr.of("村の設定")),10,TOP+6,TEXT);g.text(font,Tr.show(Tr.of("村のようす")),m+10,TOP+6,TEXT);head(g,Tr.of("持ち主: %s",s.owner()),DIM);
        int y=TOP+112;for(String t:new String[]{Tr.of("空きベッド %s",s.beds()),Tr.of("住民の上限 %s人",s.limit())}){g.text(font,Tr.show(t),10,y,DIM);y+=11;}
        var l=words();first=Math.clamp(first,0,Math.max(0,l.size()-rows()));for(int i=0;i<rows()&&first+i<l.size();i++)g.text(font,l.get(first+i),m+10,TOP+20+i*10,DIM);bar(g,width-4,TOP+20,rows()*10,first,rows(),l.size());foot(g,"");super.extractRenderState(g);
    }
}
