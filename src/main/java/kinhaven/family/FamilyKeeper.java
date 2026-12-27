package kinhaven.family;

import kinhaven.core.CoreVillage;
import kinhaven.core.CoreVillages;
import kinhaven.resident.Resident;
import kinhaven.work.Settler;
import kinhaven.work.VillageLife;
import kinhaven.work.WorkBoard;
import kinhaven.work.WorkState;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;

/** Residents who are often near each other marry, and have children when the village has a bed and food for them. */
public final class FamilyKeeper {
    private FamilyKeeper(){}
    static final int EVERY=200,NEAR=5,CHILDREN=2;
    /** Between the wedding or a birth and the next birth, and until a child is grown up. */
    public static final int WAIT=2*Resident.DAY,GROWING=3*Resident.DAY;
    /** Only tests change it: everything goes so many times faster. */
    public static int haste=1;
    /** Brings a child into the world beside its mother. Null when nobody more may live there. */
    public interface Midwife {Resident born(ServerLevel l,CoreVillage v,Resident mother,Resident father,int growing);}
    public static Midwife midwife=(l,v,m,f,n)->null;

    public static void tick(ServerLevel l){
        long now=l.getGameTime();for(WorkBoard b:WorkState.get(l).all()){
            if((now+b.village*7L)%EVERY!=0)continue;CoreVillage v=CoreVillages.get(l).byId(b.village);
            if(v==null||!v.active||VillageLife.alarm.test(l,v.id))continue;widow(l,b);meet(l,v,b,now);births(l,v,b,now);
        }
    }
    private static Resident of(ServerLevel l,UUID id){return l.getEntity(id) instanceof Resident r&&r.isAlive()?r:null;}
    private static boolean free(Resident r){return !r.isNoAi()&&!r.isSleeping()&&!r.threatened();}
    /** Somebody who died while the world was open in a version without families is still written down as married. */
    private static void widow(ServerLevel l,WorkBoard b){Families f=Families.get(l);for(Settler s:b.settlers()){UUID o=f.spouse(s.id);if(o!=null&&WorkState.get(l).boardOf(o)==null)f.lost(o);}}
    private static List<Resident> single(ServerLevel l,WorkBoard b){
        Families f=Families.get(l);List<Resident> out=new ArrayList<>();for(Settler s:b.settlers()){Resident r=f.spouse(s.id)!=null?null:of(l,s.id);if(r!=null&&!r.isBaby())out.add(r);}return out;
    }
    private static void meet(ServerLevel l,CoreVillage v,WorkBoard b,long now){
        Families f=Families.get(l);List<Resident> all=single(l,b);long day=l.getOverworldClockTime()*haste/Resident.DAY;
        for(Resident x:all)if(!x.female()&&free(x)&&!x.resting())for(Resident y:all){
            if(!y.female()||!free(y)||x.distanceToSqr(y)>NEAR*NEAR||!f.mayMarry(x.getUUID(),y.getUUID()))continue;
            if(f.meet(x.getUUID(),y.getUUID(),day,haste)){wed(l,v,b,x,y,now);break;}
        }
    }
    private static void wed(ServerLevel l,CoreVillage v,WorkBoard b,Resident x,Resident y,long now){
        Families.get(l).wed(x.getUUID(),y.getUUID(),now);hearts(l,x);hearts(l,y);tell(l,v,name(b,x.getUUID())+"と"+name(b,y.getUUID())+"が結婚しました。");
    }
    private static void hearts(ServerLevel l,Resident r){l.sendParticles(ParticleTypes.HEART,r.getX(),r.getEyeY()+.4,r.getZ(),6,.4,.3,.4,0);}
    private static void births(ServerLevel l,CoreVillage v,WorkBoard b,long now){
        // At most one at a time, so that two families never count on the same bed.
        var due=couples(l,b).stream().filter(c->now-c.since>=WAIT/haste).toList();if(due.isEmpty()||lacking(l,v,b)!=null)return;for(var c:due)if(birth(l,v,b,c,now)==null)return;
    }
    /** Couples of this village, those who waited longest first. */
    private static List<Families.Couple> couples(ServerLevel l,WorkBoard b){return Families.get(l).couples().stream().filter(c->b.settler(c.pair.a())!=null).sorted(java.util.Comparator.<Families.Couple>comparingLong(c->c.since).thenComparing(c->c.pair.a())).toList();}
    private static boolean young(ServerLevel l,UUID id){Resident r=of(l,id);return r!=null&&r.isBaby();}
    /** What the village lacks for one more, or null. */
    private static String lacking(ServerLevel l,CoreVillage v,WorkBoard b){
        int n=b.settlers().size();int most=kinhaven.build.Planner.limit(l,v.id);if(n>=most)return "住民が上限の"+most+"人に達しています";
        if(freeBeds(l,v)==0)return "空いているベッドがありません";
        return VillageLife.get(l).meals(v)<(n+1)*2?"倉庫の食べ物が足りません":null;
    }
    public static long freeBeds(ServerLevel l,CoreVillage v){return l.getPoiManager().getInRange(t->t.is(net.minecraft.world.entity.ai.village.poi.PoiTypes.HOME),v.core,64,net.minecraft.world.entity.ai.village.poi.PoiManager.Occupancy.HAS_SPACE).filter(p->v.area().contains(p.getPos().getX(),p.getPos().getZ())).count();}
    /** Null when a child was born, or else why not. */
    private static String birth(ServerLevel l,CoreVillage v,WorkBoard b,Families.Couple c,long now){
        Resident x=of(l,c.pair.a()),y=of(l,c.pair.b());if(x==null||y==null)return "2人が近くにいません";
        if(Families.get(l).children(x.getUUID()).stream().filter(i->young(l,i)).count()>=CHILDREN)return "まだ小さい子供が"+CHILDREN+"人います";
        Resident mother=x.female()?x:y,father=mother==x?y:x;if(!free(mother)||!mother.onGround()||!free(father))return "2人とも起きている時に生まれます";
        Resident child=midwife.born(l,v,mother,father,GROWING/haste);if(child==null)return "これ以上は住めません";
        Families.get(l).born(child.getUUID(),c,now);hearts(l,child);tell(l,v,name(b,father.getUUID())+"と"+name(b,mother.getUUID())+"に子供が生まれました。名前は"+name(b,child.getUUID())+"です。");return null;
    }
    public static void grown(Resident r){
        if(!(r.level() instanceof ServerLevel l))return;WorkBoard b=WorkState.get(l).boardOf(r.getUUID());CoreVillage v=b==null?null:CoreVillages.get(l).byId(b.village);
        if(v!=null)tell(l,v,name(b,r.getUUID())+"が大人になりました。");
    }
    private static String name(WorkBoard b,UUID id){Settler s=b.settler(id);return s==null?"亡くなった人":s.name;}
    private static void tell(ServerLevel l,CoreVillage v,String text){for(var p:l.players())if(v.may(p.getUUID())||v.area().contains(p.getBlockX(),p.getBlockZ()))p.sendSystemMessage(Component.literal("コア村 #"+v.id+": "+text));}

    /** What keeps a couple who waited long enough from having a child, or null. For talks. */
    public static String wish(ServerLevel l,int village){
        WorkBoard b=WorkState.get(l).board(village);CoreVillage v=CoreVillages.get(l).byId(village);if(b==null||v==null||couples(l,b).stream().noneMatch(c->l.getGameTime()-c.since>=WAIT/haste))return null;return lacking(l,v,b);
    }
    public static List<String> describe(ServerLevel l,CoreVillage v){
        List<String> out=new ArrayList<>();WorkBoard b=WorkState.get(l).board(v.id);if(b==null||b.settlers().isEmpty()){out.add("住民はまだいません。");return out;}
        Families f=Families.get(l);var couples=couples(l,b);if(couples.isEmpty())out.add("結婚した人はまだいません。よく近くにいる男女が、3日ほどで結婚します。");
        for(var c:couples){
            var kids=f.children(c.pair.a()).stream().filter(i->b.settler(i)!=null).map(i->name(b,i)+(young(l,i)?"(子供)":"")).toList();long left=c.since+WAIT/haste-l.getGameTime();
            out.add(name(b,c.pair.a())+"と"+name(b,c.pair.b())+" 子供: "+(kids.isEmpty()?"なし":String.join("、",kids))+(left>0?String.format(java.util.Locale.ROOT," / 次に生まれるのは%.1f日後から",(double)left/Resident.DAY):""));
        }
        for(Resident r:single(l,b)){UUID o=r.female()?null:f.favourite(r.getUUID(),WED_SOON);if(o!=null)out.add(name(b,r.getUUID())+"と"+name(b,o)+"は仲が良い ("+f.fondness(r.getUUID(),o)+"/"+Families.WED+")");}
        String lacking=lacking(l,v,b);out.add(lacking==null?"子供が生まれる用意は整っています。":"今は子供が生まれません: "+lacking+"。"+(lacking.contains("上限")?"村の画面の「建築」で増やせます。":""));return out;
    }
    public static final int WED_SOON=15;

    // ---- without waiting, for trying it out ----
    public static String wedNow(ServerLevel l,CoreVillage v){
        WorkBoard b=WorkState.get(l).boardOrCreate(v.id);Families f=Families.get(l);Resident bx=null,by=null;double best=0;
        for(Resident x:single(l,b))if(!x.female())for(Resident y:single(l,b))if(y.female()&&f.mayMarry(x.getUUID(),y.getUUID())){double d=f.fondness(x.getUUID(),y.getUUID())*1e6-x.distanceToSqr(y);if(bx==null||d>best){best=d;bx=x;by=y;}}
        if(bx==null)return "結婚できる2人がいません。";wed(l,v,b,bx,by,l.getGameTime());return name(b,bx.getUUID())+"と"+name(b,by.getUUID())+"を結婚させました。";
    }
    public static String birthNow(ServerLevel l,CoreVillage v){
        WorkBoard b=WorkState.get(l).boardOrCreate(v.id);String why=lacking(l,v,b);if(why!=null)return "子供は生まれません: "+why+"。";why="結婚した2人がいません";
        for(var c:couples(l,b)){why=birth(l,v,b,c,l.getGameTime());if(why==null)return "子供が生まれました。";}return "子供は生まれません: "+why+"。";
    }
    public static String growNow(ServerLevel l,CoreVillage v){
        int n=0;for(Settler s:List.copyOf(WorkState.get(l).boardOrCreate(v.id).settlers())){Resident r=of(l,s.id);if(r!=null&&r.isBaby()){r.setAge(0);n++;}}return n==0?"子供がいません。":"子供"+n+"人が大人になりました。";
    }
}
