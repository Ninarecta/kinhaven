package kinhaven.trade;

import java.util.Map;
import java.util.TreeMap;
import net.minecraft.nbt.CompoundTag;

/** One round of a caravan. Its goods are real items which are in no chest. */
public final class Trip {
    public enum Stage {OUT,BACK,/** At home, but the goods are not all in a chest yet. */ WAIT,/** Sent again and again, and looking for goods to leave with. */ REST}
    /** A new one for each round, never used twice, even after a crash. */
    public long id,start,due;
    public final int village,to,offer;public final String sell,want;public boolean repeat;
    public Stage stage=Stage.OUT;
    /** How many to bring back; -1 for as many as the goods pay for, as caravans of older versions do. */
    public int buy=-1;/** Not on the shelf there, so it takes longer and costs more. */ public boolean order;
    /** What this round has added to the money of the village, or taken from it. */
    public long net;
    public Ride ride=Ride.WALK;
    /** What robbers take: nothing, a quarter, all, or nothing because of the guards; and on the way out or back. */
    public int fate;public boolean late;
    /** The resident who goes with it, or null in trips of older versions. Always comes home, whatever happens to the goods. */
    public java.util.UUID who;
    /** Another village of the same owner to which the goods are brought, or 0. Nothing is sold then, and nobody robs it. */
    public int own;/** Sent by itself, because of what the village is to keep. */ public boolean auto;
    /** Guards who are to go along each time, and those who do now. */
    public int escort;public final java.util.List<kinhaven.work.GuardOrder> orders=new java.util.ArrayList<>();
    /** Eaten on the way: it left the warehouse, and never comes back. */
    public final Map<String,Integer> food=new TreeMap<>();/** There was less than they wanted. */ public boolean hungry;
    /** Whether this one is on the road as a guard. */
    public boolean guarded(java.util.UUID by){return travelling()&&orders.stream().anyMatch(o->o.who().equals(by));}
    public boolean travelling(){return stage==Stage.OUT||stage==Stage.BACK;}
    /** Counts the chests this round has been unloaded into. */
    public int part;public String note="";
    public final Map<String,Integer> goods=new TreeMap<>();
    Trip(int village,int to,int offer,String sell,String want,boolean repeat){this.village=village;this.to=to;this.offer=offer;this.sell=sell;this.want=want;this.repeat=repeat;}
    public int total(){return goods.values().stream().mapToInt(i->i).sum();}
    static CompoundTag tag(Map<String,Integer> m){CompoundTag t=new CompoundTag();m.forEach(t::putInt);return t;}
    static void read(CompoundTag t,Map<String,Integer> to){to.clear();for(String k:t.keySet())to.put(k,t.getIntOr(k,0));}
    public CompoundTag save(){
        CompoundTag n=new CompoundTag();n.putLongArray("time",new long[]{id,start,due});n.putIntArray("data",new int[]{village,to,offer,repeat?1:0,stage.ordinal(),fate,late?1:0,part});
        n.putString("sell",sell);n.putString("want",want);n.putString("note",note);n.put("goods",tag(goods));if(who!=null)n.putString("who",who.toString());n.putInt("buy",buy);n.putBoolean("order",order);n.putLong("net",net);if(ride!=Ride.WALK)n.putInt("ride",ride.ordinal());if(own!=0)n.putInt("own",own);if(auto)n.putBoolean("auto",true);
        if(escort>0)n.putInt("escort",escort);if(!orders.isEmpty()){var l=new net.minecraft.nbt.ListTag();for(var o:orders)l.add(o.save());n.put("orders",l);}if(!food.isEmpty())n.put("food",tag(food));if(hungry)n.putBoolean("hungry",true);return n;
    }
    public static Trip load(CompoundTag n){
        int[] d=n.getIntArray("data").orElseThrow();long[] t=n.getLongArray("time").orElseThrow();Trip r=new Trip(d[0],d[1],d[2],n.getStringOr("sell",""),n.getStringOr("want",""),d[3]!=0);
        r.stage=Stage.values()[d[4]];r.fate=d[5];r.late=d[6]!=0;r.part=d[7];r.id=t[0];r.start=t[1];r.due=t[2];r.note=n.getStringOr("note","");r.buy=n.getIntOr("buy",-1);r.order=n.getBooleanOr("order",false);r.net=n.getLongOr("net",0);r.ride=Ride.of(n.getIntOr("ride",0));r.own=n.getIntOr("own",0);r.auto=n.getBooleanOr("auto",false);n.getString("who").ifPresent(w->r.who=java.util.UUID.fromString(w));read(n.getCompoundOrEmpty("goods"),r.goods);
        r.escort=n.getIntOr("escort",0);for(var o:n.getListOrEmpty("orders"))r.orders.add(kinhaven.work.GuardOrder.load((CompoundTag)o));read(n.getCompoundOrEmpty("food"),r.food);r.hungry=n.getBooleanOr("hungry",false);return r;
    }
}
