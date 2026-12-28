package kinhaven.trade;

import kinhaven.Tr;
import kinhaven.core.CoreVillage;
import kinhaven.work.Goods;
import kinhaven.work.GuardOrder;
import kinhaven.work.Role;
import kinhaven.work.Settler;
import kinhaven.work.VillageLife;
import kinhaven.work.WorkState;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.entity.ChestBlockEntity;

/** Guards who go with a caravan, and the food which everybody takes along. */
public final class Escort {
    private Escort(){}
    /** With one caravan; and so many always stay in the village. */
    public static final int MOST=2,STAY=1;
    /** What happens on the way: nothing, a quarter is lost, all is lost, or the guards drive the robbers off. */
    public static final int CALM=0,SOME=1,ALL=2,BEATEN=3;
    /** Each guard halves the danger, and where there is one, never everything is lost. */
    public static int fate(RandomSource r,int danger,int guards){return r.nextInt(danger)>0?CALM:guards==0?r.nextInt(5)>0?SOME:ALL:r.nextInt(1<<guards)>0?BEATEN:SOME;}

    // ---- who ----
    /** Guards who are in the village now, whether they are fit or not. */
    public static int present(ServerLevel l,CoreVillage v){
        var b=WorkState.get(l).board(v.id);return b==null?0:(int)b.settlers().stream().filter(x->x.role==Role.GUARD).filter(x->{var w=VillageLife.get(l).body(x.id);return w!=null&&!w.away()&&!w.child();}).count();
    }
    /** How well this one is armed when it could go with a caravan, or else -1. */
    static int ready(ServerLevel l,TradeState s,CoreVillage v,Settler x,Trip mine,boolean again){
        if(x.role!=Role.GUARD)return -1;var w=VillageLife.get(l).body(x.id);if(w==null||x.role.speed(w.tool())<=0||!w.fit()||w.quarry()!=null||TradeKeeper.unfit(l,s,v,x.id,mine,again)!=null)return -1;
        double n=0;for(var at:kinhaven.work.Gear.SLOTS)n+=kinhaven.work.Gear.armour(w.worn(at),at,false);return (int)Math.round(n);
    }
    /** Those who go. The best armed ones stay at home, because raiders are worse than robbers. Null into {@code why}, or what is missing. */
    static List<UUID> pick(ServerLevel l,TradeState s,CoreVillage v,Trip t,boolean again,String[] why){
        if(t.escort<1)return List.of();var b=WorkState.get(l).board(v.id);Settler goer=b==null||t.who==null?null:b.settler(t.who);int leaving=t.escort+(goer!=null&&goer.role==Role.GUARD?1:0),present=present(l,v);
        if(present-leaving<STAY){why[0]=Tr.of("村に衛兵が1人は残るようにするので、護衛%s人は出せません (今いる衛兵は%s人)。",t.escort,present);return List.of();}
        Map<UUID,Integer> can=new TreeMap<>();for(Settler x:b.settlers())if(!x.id.equals(t.who)){int n=ready(l,s,v,x,t,again);if(n>=0)can.put(x.id,n);}
        if(can.size()<t.escort){why[0]=Tr.of("護衛に出られる衛兵が足りません (%s人のうち%s人)。剣を持ち、けがも空腹もない衛兵だけが行けます。",t.escort,can.size());return List.of();}
        return can.entrySet().stream().sorted(Map.Entry.<UUID,Integer>comparingByValue().thenComparing(Map.Entry.comparingByKey())).limit(t.escort).map(Map.Entry::getKey).toList();
    }
    /** What this one was told to do. Null for whoever is no guard, and is not with a caravan as one. */
    public static GuardOrder order(ServerLevel l,int village,Settler x){
        for(Trip t:TradeState.get(l).trips)if(t.travelling())for(GuardOrder o:t.orders)if(o.who().equals(x.id))return o;return x.role==Role.GUARD?new GuardOrder(x.id,GuardOrder.What.WATCH,GuardOrder.Place.VILLAGE,village):null;
    }
    static String names(ServerLevel l,Trip t){
        var b=WorkState.get(l).board(t.village);List<String> out=new ArrayList<>();if(b!=null)for(GuardOrder o:t.orders){var x=b.settler(o.who());if(x!=null)out.add(x.name);}return Tr.list(out);
    }

    // ---- food ----
    /** What a journey of so many ticks takes out of a stomach. */
    static double loss(long ticks){return VillageLife.FULLNESS_PER_DAY*ticks/24000D;}
    private static int most(long ticks){return Math.max(1,(int)Math.ceil(loss(ticks)/25));}
    /** Meals of bread for somebody who leaves so full: at least one, but nothing which would not fit any more. For the screen. */
    public static int meals(double fullness,long ticks){int n=0;double f=Math.max(0,fullness-loss(ticks));while(n<most(ticks)&&f+25<=100){f+=25;n++;}return n;}
    /** Takes the food into {@code t.food} and says how full everybody will be. Nobody stays at home for want of food: then a hungry village could not send for any. {@code sold}: how many of the goods are not for eating. */
    static Map<Settler,Double> pack(ServerLevel l,Trip t,List<UUID> who,List<ChestBlockEntity> chests,Item sold,long ticks){
        t.food.clear();t.hungry=false;var b=WorkState.get(l).board(t.village);Map<Settler,Double> out=new java.util.LinkedHashMap<>();if(b==null)return out;
        Map<Item,Integer> have=new java.util.HashMap<>();for(Item f:Goods.FOOD){int n=f==sold?-t.offer:0;for(var c:chests)n+=Goods.count(c,f);have.put(f,n);}
        for(UUID id:who){
            Settler x=b.settler(id);if(x==null)continue;double full=Math.max(0,x.fullness-loss(ticks));
            for(int i=most(ticks);i>0;i--){
                // Where no bread would fit, wheat is not wasted either.
                if(full+25>100)break;Item food=null;for(Item f:Goods.FOOD)if(have.get(f)>=Goods.MEAL.get(f)){food=f;break;}if(food==null){t.hungry=true;break;}int n=Goods.MEAL.get(food);have.merge(food,-n,Integer::sum);t.food.merge(Goods.key(food),n,Integer::sum);full+=VillageLife.mealValue(food);
            }
            out.put(x,full);
        }
        return out;
    }
    /** What the caravan which has just left has with it besides its goods. */
    static String about(ServerLevel l,Trip t){
        return (t.orders.isEmpty()?"":Tr.of(" 護衛は%s。",names(l,t)))+(t.food.isEmpty()?"":Tr.of(" 旅の食料に%sを持ちました。",TradeKeeper.text(t.food)))+(t.hungry?Tr.of(" 倉庫の食べ物が足りないので、お腹を空かせて帰ります。"):"");
    }
}
