package kinhaven.trade;

import kinhaven.EconomyState;
import kinhaven.core.CoreVillage;
import kinhaven.core.CoreVillages;
import kinhaven.raid.RaidState;
import kinhaven.realm.Realms;
import kinhaven.work.Goods;
import kinhaven.work.VillageLife;
import kinhaven.work.WorkState;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;

/** Keeps the warehouses between the two numbers which the owner has chosen for an item: what is too much is sold or goes to another village, what is lacking is bought. Never more than half of the caravans, so that the others stay for the player. */
public final class Broker {
    private Broker(){}
    /** The least which is worth a journey, unless one load is less. */
    private static final int LOT=32;
    private record Sale(Wares.Ware ware,int count,int to,CoreVillage own,Ride ride,double worth){}
    /** So many are more than enough. What the building needs which is planned now stays too. */
    public static int surplus(ServerLevel l,CoreVillage v,Item i,int high){
        if(high<0)return 0;VillageLife life=VillageLife.get(l);int kept=high;for(var k:life.lacks(v))if(k.item()==i)kept+=k.need();return Math.max(0,life.free(v,i)-kept);
    }
    static void look(ServerLevel l,TradeState s,CoreVillage v){
        var b=WorkState.get(l).board(v.id);if(b==null||s.of(v.id).size()>=TradeKeeper.most(l,v)||s.of(v.id).stream().filter(t->t.auto).count()>=TradeKeeper.most(l,v)/2||!TradeKeeper.loaded(l,v)||RaidState.get(l).alarmed(v.id))return;
        List<CoreVillage> near=towns(l,v);if(near.isEmpty()&&b.limits.isEmpty())return;
        UUID who=TradeKeeper.free(l,s,v);if(who==null)return;VillageLife life=VillageLife.get(l);for(CoreVillage to:near)if(help(l,s,v,to,who))return;if(b.limits.isEmpty())return;
        for(var e:b.limits.entrySet()){
            Item i=Goods.item(e.getKey());int low=e.getValue()[0];if(low<=0||b.orders.containsKey(e.getKey()))continue;int n=low-life.stock(v,i)-TradeKeeper.coming(l,v,i);
            if(n>=Math.max(1,low/4)&&near.stream().noneMatch(x->gives(l,x,i,n))&&TradeKeeper.buy(l,v,i,n,true).done())return;
        }
        EconomyState d=EconomyState.get(l);Sale best=null;
        for(var e:b.limits.entrySet()){
            Item i=Goods.item(e.getKey());Wares.Ware w=Wares.of(i);int more=w==null?0:surplus(l,v,i,e.getValue()[1]);if(more<Math.min(LOT,w==null?1:w.load()))continue;
            if(e.getValue()[2]!=0){CoreVillage to=CoreVillages.get(l).byId(e.getValue()[2]);if(to==null||!to.active||full(l,to))continue;Ride r=ride(l,s,v,to,w,more);Sale x=new Sale(w,Math.min(more,r.most(w)),0,to,r,.05);if(best==null||x.worth>best.worth)best=x;continue;}
            if(!d.enabled)continue;
            for(var to:d.villages.stream().filter(x->!x.physical).sorted(Comparator.comparingDouble(x->Math.hypot(x.x-(double)v.core.getX(),x.z-(double)v.core.getZ()))).limit(8).toList()){
                if(TradeKeeper.bond(l,v,to.id)==Realms.Bond.WAR)continue;Ride r=ride(l,s,v,to,w,more);int n=Math.min(more,r.most(w));long day=TradeKeeper.day(d);
                var q=Wares.deal(w,n,Wares.pays(w,to.culture,TradeKeeper.ally(l,v,to.id)),s.glut(to.id,w.key(),day),s.left(to.id,day),null,0,0,0,0,r.load);
                // What a village does not buy any more today would only be carried to and fro.
                if(q.sold()<Math.min(LOT,w.load()))continue;Sale x=new Sale(w,q.sold(),to.id,null,r,q.earned()/(1200D+TradeKeeper.travel(v,to)/r.speed));if(best==null||x.worth>best.worth)best=x;
            }
        }
        if(best==null)return;String no=best.own!=null?TradeKeeper.carry(l,s,v,best.own,best.ware.item(),best.count,who,best.ride,true):TradeKeeper.send(l,v,best.to,best.ware.key(),best.count,"",0,false,who,best.ride);
        if(no==null&&best.own==null)s.trips.getLast().auto=true;
    }
    /** Whether hardly anything would fit there. Unknown while it is not loaded. */
    static boolean full(ServerLevel l,CoreVillage to){return to.stores().isEmpty()||TradeKeeper.loaded(l,to)&&VillageLife.get(l).room(to)<.05;}
    /** On foot, as long as that is enough; else with the smallest which carries it all, or the largest there is. */
    private static Ride ride(Wares.Ware w,int n,Predicate<Ride> may){Ride best=Ride.WALK;for(Ride r:new Ride[]{Ride.CART,Ride.SHIP})if(n>best.most(w)&&may.test(r))best=r;return best;}
    private static Ride ride(ServerLevel l,TradeState s,CoreVillage v,EconomyState.Village to,Wares.Ware w,int n){return ride(w,n,r->Rides.no(l,s,v,to,r,null)==null);}
    private static Ride ride(ServerLevel l,TradeState s,CoreVillage v,CoreVillage to,Wares.Ware w,int n){return ride(w,n,r->Rides.over(l,s,v,to,r,null)==null);}

    // ---- villages of one owner help each other ----
    /** Meals for each resident below which food is sent, up to which it is sent, and which the sending village keeps. */
    private static final int HUNGRY=4,FED=10,OWN=6;
    /** The others of the same owner which are loaded and in peace now. */
    private static List<CoreVillage> towns(ServerLevel l,CoreVillage v){return CoreVillages.get(l).all().stream().filter(x->x.active&&x!=v&&x.owner.equals(v.owner)&&!x.stores().isEmpty()&&TradeKeeper.loaded(l,x)&&!RaidState.get(l).alarmed(x.id)).toList();}
    private static int people(ServerLevel l,CoreVillage v){var b=WorkState.get(l).board(v.id);return b==null?0:b.settlers().size();}
    /** What this village can do without: above its own number, or half of it where none was chosen. */
    static int spare(ServerLevel l,CoreVillage v,Item i){
        VillageLife life=VillageLife.get(l);int[] k=WorkState.get(l).boardOrCreate(v.id).limits.get(Goods.key(i));int n=surplus(l,v,i,k==null?life.stock(v,i)/2:k[1]>=0?k[1]:k[0]);
        Integer meal=Goods.MEAL.get(i);return meal==null?n:Math.min(n,Math.max(0,life.meals(v)-people(l,v)*OWN)*meal);
    }
    /** Whether that village is going to bring it, so that nobody has to buy it. */
    private static boolean gives(ServerLevel l,CoreVillage from,Item i,int n){return people(l,from)>0&&spare(l,from,i)>=Math.min(n,LOT);}
    /** Brings food to hungry people, and whatever else has become less than the owner wants there. */
    private static boolean help(ServerLevel l,TradeState s,CoreVillage v,CoreVillage to,UUID who){
        var b=WorkState.get(l).board(to.id);int people=people(l,to);if(b==null||people==0||full(l,to))return false;VillageLife life=VillageLife.get(l);
        int meals=life.meals(to);for(Item f:Goods.FOOD)meals+=TradeKeeper.coming(l,to,f)/Goods.MEAL.get(f);if(meals<people*HUNGRY)for(Item f:Goods.FOOD)if(bring(l,s,v,to,f,(people*FED-meals)*Goods.MEAL.get(f),who))return true;
        for(var e:b.limits.entrySet()){Item i=Goods.item(e.getKey());int low=e.getValue()[0];if(i==null||low<=0)continue;int n=low-life.stock(to,i)-TradeKeeper.coming(l,to,i);if(n>=Math.max(1,low/4)&&bring(l,s,v,to,i,n,who))return true;}return false;
    }
    private static boolean bring(ServerLevel l,TradeState s,CoreVillage v,CoreVillage to,Item i,int n,UUID who){
        Wares.Ware w=Wares.of(i);int may=Math.min(n,spare(l,v,i));if(w==null||may<Math.min(Math.min(n,LOT),w.load()))return false;Ride r=ride(l,s,v,to,w,may);return TradeKeeper.carry(l,s,v,to,i,Math.min(may,r.most(w)),who,r,true)==null;
    }
}
