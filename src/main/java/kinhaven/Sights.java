package kinhaven;

import kinhaven.build.Design;
import kinhaven.build.Halls;
import kinhaven.build.Study;
import kinhaven.build.Works;
import kinhaven.core.CoreVillage;
import kinhaven.desk.DeskPayloads.Building;
import kinhaven.desk.DeskPayloads.Sight;
import kinhaven.raid.Raid;
import kinhaven.raid.RaidState;
import kinhaven.room.Room;
import kinhaven.room.RoomKeeper;
import kinhaven.room.RoomState;
import kinhaven.work.Sites;
import kinhaven.work.VillageLife;
import kinhaven.work.WorkState;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/** What the picture of a village on its first page needs to know: what stands where, and what cannot wait. */
final class Sights {
    private Sights(){}
    /** One building while it is put together: its rooms may stand on top of each other. */
    private static final class Box {
        int kind;final int[] at;String label="";int beds;final List<UUID> who=new ArrayList<>();boolean better;
        Box(int kind,BlockPos a,BlockPos b,String label){this.kind=kind;this.label=label;at=new int[]{a.getX(),a.getY(),a.getZ(),b.getX(),b.getY(),b.getZ()};}
        private static int common(int a0,int a1,int b0,int b1){return Math.max(0,Math.min(a1,b1)-Math.max(a0,b0)+1);}
        int common(int[] b){return common(at[0],at[3],b[0],b[3])*common(at[2],at[5],b[2],b[5]);}
        static int size(int[] b){return (b[3]-b[0]+1)*(b[5]-b[2]+1);}
        boolean same(int[] b){return common(b)*2>Math.min(size(at),size(b));}
        void join(int[] b){for(int i=0;i<3;i++){at[i]=Math.min(at[i],b[i]);at[i+3]=Math.max(at[i+3],b[i+3]);}}
        boolean has(BlockPos p){return p.getX()>=at[0]&&p.getX()<=at[3]&&p.getY()>=at[1]&&p.getY()<=at[4]&&p.getZ()>=at[2]&&p.getZ()<=at[5];}
        Building done(){return new Building(kind,at,label,beds,List.copyOf(who),better);}
    }
    private static Box lot(int kind,BlockPos o,Design d,String label){return new Box(kind,o,o.offset(d.w-1,d.high-1,d.d-1),label);}
    static Sight of(ServerLevel l,CoreVillage v,ServerPlayer p){
        News n=News.get(l);var b=WorkState.get(l).board(v.id);int people=b==null?0:b.settlers().size();VillageLife life=VillageLife.get(l);int meals=life.meals(v);
        double eaten=people*VillageLife.FULLNESS_PER_DAY/VillageLife.mealValue(net.minecraft.world.item.Items.BREAD);
        return new Sight(v.core.getX(),v.core.getY(),v.core.getZ(),v.radius(),kinhaven.trade.TradeState.get(l).money(v.id),people==0?-1:(int)Math.min(99999,meals*10/eaten),urgent(l,v,p,people,meals),n.of(l,v.id,p.getUUID()),n.fresh(v.id,p.getUUID()),n.chats(p.getUUID()),buildings(l,v));
    }
    private static String urgent(ServerLevel l,CoreVillage v,ServerPlayer p,int people,int meals){
        Raid r=RaidState.get(l).of(v.id);if(r!=null&&r.active()){int n=r.seconds();return r.phase==Raid.Phase.FIGHTING?Tr.of("襲撃を受けています"):n>=0?Tr.of("襲撃が来ます あと%s秒",n):Tr.of("襲撃者が村へ向かっています");}
        // A raid on another village of the same player is said here too.
        if(v.may(p.getUUID()))for(CoreVillage x:kinhaven.core.CoreVillages.get(l).all())if(x!=v&&x.active&&x.may(p.getUUID())){Raid o=RaidState.get(l).of(x.id);if(o!=null&&o.active())return Tr.of("村 #%s: %s",x.id,urgent(l,x,p,0,0));}
        return people>0&&meals==0&&!v.stores().isEmpty()?Tr.of("倉庫に食べ物がありません"):"";
    }
    static List<Building> buildings(ServerLevel l,CoreVillage v){
        List<Box> all=new ArrayList<>();Works.Village w=Works.get(l).of(v.id);Halls.Found hall=Halls.hall(l,v);if(hall!=null)all.add(lot(Building.HALL,hall.corner(),hall.design(),Tr.of("集会所")));
        Map<BlockPos,UUID> who=new HashMap<>();RoomState.get(l).beds().forEach((k,x)->who.put(x,k));
        for(Room r:RoomKeeper.get(l).rooms()){
            if(r.village!=v.id||!r.ok())continue;BlockPos a=r.low(),z=r.high();int[] at={a.getX(),a.getY(),a.getZ(),z.getX(),z.getY(),z.getZ()};Box is=null;for(Box x:all)if(x.same(at)){is=x;break;}
            int kind=switch(r.kind()){case BEDROOM->Building.HOUSE;case STORAGE->Building.STORE;case EMPTY->Building.EMPTY;};
            if(is==null)all.add(is=new Box(kind,a,z,""));else{is.join(at);if(is.kind!=Building.HALL)is.kind=Math.min(is.kind,kind);}
            is.beds+=r.beds.size();for(BlockPos x:r.beds)if(who.containsKey(x))is.who.add(who.get(x));if(w.lectern!=null&&is.has(w.lectern))is.kind=Building.HALL;
        }
        for(Box x:all)x.label=switch(x.kind){case Building.HOUSE->Tr.of("家");case Building.STORE->Tr.of("倉庫");case Building.HALL->Tr.of("集会所");default->Tr.of("空き部屋");};
        for(int k:new int[]{Building.HOUSE,Building.STORE})if(Halls.knows(l,v.id,k==Building.HOUSE?Study.STOREYS:Study.STORES))for(var f:Halls.better(l,v,k==Building.HOUSE?Design.Kind.HOUSE:Design.Kind.STORE)){int[] at=lot(k,f.corner(),f.design(),"").at;for(Box x:all)if(x.kind==k&&x.same(at))x.better=true;}
        for(Works.Port q:w.ports.values()){Design d=Halls.port(l,q);if(d!=null)all.add(lot(Building.PORT,q.corner(),d,d.label));}
        BlockPos post=kinhaven.street.Post.of(l,v);if(post!=null)all.add(new Box(Building.POST,post.offset(-1,0,-1),post.offset(1,2,1),Tr.of("交易所")));
        for(Works.Plan q:w.plans()){Design d=q.design(l);if(d!=null)all.addFirst(lot(Building.PLAN,q.corner,d,q.allowed&&q==w.plan?Tr.of("建築中: %s",d.label):Tr.of("建てる予定: %s",d.label)));}
        for(boolean wood:new boolean[]{false,true}){var s=Sites.get(l).find(v.id,wood);if(s==null)continue;BlockPos[] o=Sites.outline(s);all.add(new Box(wood?Building.WOOD:Building.PIT,new BlockPos(Math.min(o[0].getX(),o[1].getX()),o[0].getY(),Math.min(o[0].getZ(),o[1].getZ())),new BlockPos(Math.max(o[0].getX(),o[1].getX()),o[0].getY(),Math.max(o[0].getZ(),o[1].getZ())),wood?Tr.of("伐採場"):Tr.of("採掘場")));}
        all.add(new Box(Building.CORE,v.core,v.core,Tr.of("村コア")));return all.stream().limit(1000).map(Box::done).toList();
    }
}
