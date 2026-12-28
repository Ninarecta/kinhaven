package kinhaven;

import kinhaven.build.Halls;
import kinhaven.build.Study;
import kinhaven.build.Works;
import kinhaven.core.CoreVillage;
import kinhaven.desk.DeskPayloads;
import kinhaven.desk.DeskPayloads.Place;
import kinhaven.work.Role;
import kinhaven.work.VillageLife;
import kinhaven.work.WorkState;
import java.util.List;
import net.minecraft.server.level.ServerLevel;

/** One line for the owner: what would help the village most now. The first which holds is said, so what keeps the village alive comes before what makes it bigger. */
final class Advice {
    private Advice(){}
    /** {@code page}: of the screen of the village, where that is done. The numbers are those of the screen. */
    record Tip(String text,int page){static final Tip NONE=new Tip("",0);}
    private static final int VILLAGE=0,PEOPLE=1,BUILDINGS=2,PLACES=3,STUDIES=6,HALLS=8;
    /** From so many people on somebody should watch, and a hall can be built. */
    static final int WATCH=8,HALL=10;
    private static Tip tip(int page,String text){return new Tip(text,page);}
    static Tip next(ServerLevel l,CoreVillage v,DeskPayloads.Hall hall,DeskPayloads.Growth growth,List<Place> places){
        CoreVillage home=Settlers.home(l,v);var b=WorkState.get(l).board(v.id);int people=b==null?0:b.settlers().size();boolean first=home==null;
        if(v.moving>0)return tip(VILLAGE,Tr.of("次：元の村から来る%s人を待ちます。",v.moving));if(people==0&&v.coming==0)return tip(VILLAGE,!first?Tr.of("次：下のボタンで、元の村から人を呼びます。"):Tr.of("次：下のボタンで、最初の住民を呼びます。"));
        // The first buildings bring a store, beds and fields at once.
        boolean hungry=people>0&&VillageLife.get(l).meals(v)<people*2,gift=first&&(v.built&Starter.ALL)!=Starter.ALL;
        if(v.stores().isEmpty())return tip(VILLAGE,!first?Tr.of("次：チェストを置き、倉庫の登録札で右クリックして、倉庫にします。最初の建物は、金庫のコインでも建てられます。"):v.built==0?Tr.of("次：「最初の建物を建てる」を押します。倉庫と家と畑が、ただで建ちます。"):Tr.of("次：チェストを置き、倉庫の登録札で右クリックして、倉庫にします。"));
        if(hungry)return !first?tip(VILLAGE,Tr.of("次：食べ物が足りません。畑を増やすか、元の村の「残す数」で、食べ物をこの村へ送ります。")):gift&&(v.built&Starter.FIELDS)!=Starter.FIELDS?tip(VILLAGE,Tr.of("次：食べ物が足りません。「最初の建物を建てる」で、畑がただで作れます。")):tip(BUILDINGS,Tr.of("次：食べ物が足りません。畑を増やすか、「交易」で買います。"));
        if(places.stream().noneMatch(Place::wood))return tip(PLACES,Tr.of("次：「生産」で、伐採場を決めます。"));if(places.stream().allMatch(Place::wood))return tip(PLACES,Tr.of("次：「生産」で、採掘場を決めます。"));
        if(growth.stage()==1)return tip(BUILDINGS,Tr.of("次：大工が、建ててよいか聞いています。「建築」で許可します。"));
        if(growth.stage()>1){var lack=growth.needs().stream().filter(n->n.lack()>n.coming()).toList();if(!lack.isEmpty())return tip(BUILDINGS,Tr.of("次：建物の材料が%s種類足りません。「建築」の「材料の一覧」で、集め方を見ます。",lack.size()));}
        for(Place p:places)if(p.finished())return tip(PLACES,p.wood()?Tr.of("次：伐採場の仕事が終わっています。「生産」で、ほかの場所へ移します。"):Tr.of("次：採掘場を掘り終えています。「生産」で、ほかの場所へ移します。"));
        if(hall.stage()<hall.level())return tip(HALLS,Tr.of("次：「建築」の「集会所と段階」で、「%s」に進めます。",Halls.STAGES[hall.stage()+1]));
        int[] rules=Works.get(l).of(v.id).rules;boolean stopped=rules[Works.MODE]==Works.OFF&&growth.stage()==0;
        if(stopped&&v.coming==0&&Settlers.freeBeds(l,v)<=0&&people<HALL)return tip(BUILDINGS,Tr.of("次：空きベッドがありません。「建築」で家を頼むと、人が増えます。"));
        if(people>=WATCH&&rules[Works.RAIDS]!=0&&b.settlers().stream().noneMatch(s->s.role==Role.GUARD))return tip(PEOPLE,Tr.of("次：村を守る人がいません。「住民」で、だれかの担当を衛兵にします。"));
        if(hall.level()==0&&people>=HALL)return tip(HALLS,Tr.of("次：集会所を用意すると、「村」に進めます。やり方は「建築」の「集会所と段階」にあります。"));
        if(hall.level()>0&&b!=null&&Study.ALL.stream().anyMatch(s->(hall.known()>>s.ordinal()&1)==0&&s.stage<=hall.stage())){
            if(hall.now()<0)return tip(STUDIES,Tr.of("次：「研究」で、次に調べることを選びます。"));if(b.settlers().stream().noneMatch(s->s.role==Role.SCHOLAR))return tip(PEOPLE,Tr.of("次：研究を進める人がいません。「住民」で、だれかの担当を学者にします。"));}
        if(people>=6&&kinhaven.EconomyState.get(l).enabled&&kinhaven.street.Post.of(l,v)==null)return tip(VILLAGE,Tr.of("次：「交易所の看板」を作って村に置くと、ほかの村の商人が来ます (板材5、エメラルド1、棒1)。"));
        return Tip.NONE;
    }
}
