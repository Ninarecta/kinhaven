package kinhaven.desk.client;

import kinhaven.Tr;
import kinhaven.build.Halls;
import kinhaven.build.Study;
import kinhaven.desk.DeskPayloads;
import kinhaven.work.Role;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.world.item.ItemStack;

/** What can be found out: branches on the left, what each stage of the village allows in columns, and one of them in full on the right. There is room for many more. */
final class StudyScreen extends DeskPage {
    private static final int HEAD=16,NODE=26,STEP=30;
    private static Study chosen=Study.STOREYS;private static Study.Field field=Study.Field.BUILDING;
    /** One study in the tree: its name, and under it how far it is. */
    final class Node extends Button {
        final Study study;private String mark="";
        Node(Study s,int x,int y,int w){super(x,y,w,NODE,none(),b->{chosen=s;StudyScreen.this.buttons();},DEFAULT_NARRATION);study=s;}
        @Override protected void extractContents(GuiGraphicsExtractor g){
            int x=getX(),y=getY(),w=getWidth(),h=getHeight();boolean known=known(study),now=now().now()==study.ordinal(),closed=now().stage()<study.stage;int edge=study==chosen?0xFFFFFFFF:known?0xFF4C7A3E:now?0xFF6C96D8:isHighlighted()?0xFF8A909A:0xFF4A4F58;
            g.fill(x,y,x+w,y+h,edge);g.fill(x+1,y+1,x+w-1,y+h-1,known?0xFF1D2A1B:now?0xFF24395A:closed?0xFF191B20:0xFF2C3038);String a=cut(study.label,w-6);g.text(font,a,x+(w-font.width(a))/2,y+4,closed?0xFF8A909A:TEXT);String b=cut(mark.isEmpty()?Tr.of("始められます"):mark,w-6);g.text(font,b,x+(w-font.width(b))/2,y+14,known?GOOD:now?GOLD:closed?0xFF8A909A:DIM);
            if(now){int p=now().percent()[study.ordinal()];g.fill(x+1,y+h-2,x+1+(w-2)*p/100,y+h-1,GOLD);}
        }
    }
    private final List<Node> nodes=new ArrayList<>();private final List<Plate> fields=new ArrayList<>();private Button begin,coins;private int first;
    StudyScreen(){super(STUDIES,Tr.of("研究"));}
    private static DeskPayloads.Hall now(){return state().hall();}
    private static boolean known(Study s){return (now().known()>>s.ordinal()&1)!=0;}
    private static List<Study> of(Study.Field f){return Study.ALL.stream().filter(s->s.field==f).toList();}
    private static int icon(Study.Field f){return switch(f){case BUILDING->BUILDINGS;case TOOL->8;case VEHICLE->9;case DEFENCE->7;};}
    private int left(){int w=Math.clamp(width*22/100,86,120);for(Study.Field f:Study.Field.values())w=Math.max(w,Plate.wide(Tr.show(f.label)+" 0/00",true,false)+14);return w;}
    private int right(){return width-4-Math.clamp(width*32/100,130,190);}
    /** Every stage which the branch needs, at least the first two, so that the columns stay where they are. */
    private int columns(){int n=2;for(Study s:Study.ALL)n=Math.max(n,s.stage);return n;}
    private int columnW(){return (right()-left()-12-(columns()-1)*4)/columns();}
    private int rows(){return Math.max(1,(bottom()-TOP-HEAD-2)/STEP);}
    private int length(){int most=0;for(int c=1;c<=columns();c++){int k=c;most=Math.max(most,(int)of(field).stream().filter(s->s.stage==k).count());}return most;}
    @Override void build(){
        nodes.clear();fields.clear();if(chosen.field!=field)field=chosen.field;int y=TOP+4;for(Study.Field f:Study.Field.values()){if(of(f).isEmpty())continue;Plate p=addRenderableWidget(new Plate(8,y,left()-12,20,none(),b->{field=f;first=0;chosen=of(f).getFirst();rebuildWidgets();}).icon(icon(f)));p.back=0xFF3A3F48;p.chosen=f==field;fields.add(p);y+=23;}
        int[] at=new int[columns()+1];for(Study s:of(field)){int row=at[s.stage]++-first;if(row<0||row>=rows())continue;nodes.add(addRenderableWidget(new Node(s,left()+8+(s.stage-1)*(columnW()+4),TOP+HEAD+row*STEP,columnW())));}
        int x=right()+4,w=width-8-x;begin=button("",x,bottom()-44,w,19,()->{if(now().now()>=0)DeskClient.ask(DeskPayloads.PAUSE_STUDY,false,new int[0]);else DeskClient.ask(DeskPayloads.STUDY,false,new int[]{chosen.ordinal(),0});});coins=button("",x,bottom()-23,w,19,()->DeskClient.ask(DeskPayloads.STUDY,false,new int[]{chosen.ordinal(),1}));
    }
    @Override public boolean mouseScrolled(double x,double y,double sideways,double up){int to=Math.clamp(first-(int)Math.signum(up),0,Math.max(0,length()-rows()));if(to!=first){first=to;rebuildWidgets();}return true;}
    private static String mark(Study s){var n=now();if(n.percent().length!=Study.ALL.size())return "";int p=n.percent()[s.ordinal()];return known(s)?Tr.of("済"):n.now()==s.ordinal()?Tr.of("研究中 %s%%",p):n.stage()<s.stage?Tr.of("%sで##段階",Halls.STAGES[s.stage]):p>=0?Tr.of("中断"):"";}
    private int[] have(){int at=0;for(Study s:Study.ALL){if(s==chosen)return Arrays.copyOfRange(now().have(),at,at+s.cost.size());at+=s.cost.size();}return new int[0];}
    @Override void buttons(){
        if(begin==null)return;var n=now();int k=0;for(Study.Field f:Study.Field.values())if(!of(f).isEmpty()&&k<fields.size())fields.get(k++).setMessage(Tr.text(Tr.of("%s %s",f.label,of(f).stream().filter(StudyScreen::known).count()+"/"+of(f).size())));
        for(Node x:nodes){x.mark=mark(x.study);x.setMessage(Tr.text(x.study.label+(x.mark.isEmpty()?"":" "+x.mark)));}
        boolean ready=n.percent().length==Study.ALL.size(),mine=mine();int i=chosen.ordinal();boolean may=mine&&ready&&n.now()<0&&!known(chosen)&&n.stage()>=chosen.stage,paid=ready&&n.percent()[i]>=0,enough=true;int[] have=ready?have():new int[0];k=0;if(ready)for(int need:chosen.cost.values())enough&=have[k++]>=need;
        boolean other=n.now()>=0&&n.now()!=i;begin.setVisible(!known(chosen)||n.now()>=0);begin.setMessage(Tr.text(n.now()>=0?other?Tr.of("「%s」を中断する",Study.ALL.get(n.now()).label):Tr.of("研究を中断する"):paid?Tr.of("続きを始める"):Tr.of("材料で始める")));begin.active=n.now()>=0?mine:may&&(paid||enough);
        coins.setVisible(ready&&!known(chosen)&&!paid&&n.now()<0);coins.setMessage(Tr.text(ready?Tr.of("%sコインで",n.price()[i]):""));coins.active=may&&!paid;
    }
    @Override public void extractRenderState(GuiGraphicsExtractor g){
        var n=now();g.fill(4,TOP,left(),bottom(),PANEL);g.fill(left()+4,TOP,right()-4,bottom(),PANEL);g.fill(right(),TOP,width-4,bottom(),PANEL);
        for(int c=1;c<=columns();c++){boolean open=n.stage()>=c;String t=c<Halls.STAGES.length?Tr.of("%sから##段階",Halls.STAGES[c]):Tr.of("その先");g.text(font,cut(t,columnW()),left()+10+(c-1)*(columnW()+4),TOP+5,open?GOLD:DIM);}bar(g,right()-5,TOP+HEAD,rows()*STEP,first,rows(),length());
        long wise=state().people().stream().filter(p->p.role()==Role.SCHOLAR.ordinal()).count();head(g,Tr.of("学者 %s人",wise),wise==0&&n.now()>=0?BAD:DIM);
        int x=right()+6,w=width-10-x,y=TOP+6;g.text(font,cut(chosen.label,w),x,y,TEXT);y+=13;
        if(n.percent().length==Study.ALL.size()){
            int end=bottom()-(begin.isVisible()?coins.isVisible()?48:48:6),p=n.percent()[chosen.ordinal()],need=chosen.cost.size()*17+(p>=0&&!known(chosen)?24:13);
            for(var l:font.split(Tr.text(chosen.about),w)){if(y+11>end-need)break;g.text(font,l,x,y,DIM);y+=11;}y+=3;
            if(known(chosen))g.text(font,Tr.show(Tr.of("研究は終わっています")),x,y,GOOD);
            else{
                if(p>=0){g.fill(x,y,x+w,y+5,0xFF3C4048);g.fill(x,y,x+w*p/100,y+5,GOLD);y+=9;}
                g.text(font,cut(n.stage()<chosen.stage?Tr.of("%sで研究できます",Halls.STAGES[chosen.stage]):Tr.of("学者1人で%s日ほど",chosen.days),w),x,y,n.stage()<chosen.stage?GOLD:DIM);y+=12;
                if(p<0){int[] have=have();int k=0;for(var e:chosen.cost.entrySet()){int h=have[k++];if(y+16>end+2)break;ItemStack s=new ItemStack(e.getKey());g.fakeItem(s,x-1,y);String t=h+"/"+e.getValue();right(g,t,x+w,y+5,h>=e.getValue()?GOOD:BAD);g.text(font,font.plainSubstrByWidth(s.getHoverName().getString(),w-22-font.width(t)),x+18,y+5,TEXT);y+=17;}}
            }
        }
        foot(g,n.level()==0?Tr.of("研究には集会所が要ります。「建築」の「集会所と段階」で、作り方を見られます。"):n.stage()==0?Tr.of("村が「%s」になると、研究を始められます。「建築」の「集会所と段階」で進めます。",Halls.STAGES[1]):wise==0&&n.now()>=0?Tr.of("研究を進める人がいません。「住民」で、だれかの担当を学者にします。"):Tr.of("左で分野を選び、中央で研究を選び、右で中身を見て始めます。"));super.extractRenderState(g);
    }
}
