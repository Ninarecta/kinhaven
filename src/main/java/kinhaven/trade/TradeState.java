package kinhaven.trade;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.LongArrayTag;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

/** Caravans of villages with a core, and an account of every item which left or entered a chest because of them. */
public final class TradeState extends SavedData {
    public static final SavedDataType<TradeState> TYPE=new SavedDataType<>(Identifier.fromNamespaceAndPath("kinhaven","core_trade"),TradeState::new,CompoundTag.CODEC.xmap(TradeState::load,TradeState::save),null);
    public static TradeState get(ServerLevel l){ServerLevel o=l.getServer().overworld();TradeState s=o.getDataStorage().computeIfAbsent(TYPE);if(s.purse==null){var all=kinhaven.core.CoreVillages.get(o);s.purse=all::root;}return s;}
    /** Villages which belong together have one treasury. */
    private java.util.function.IntUnaryOperator purse;
    private int purse(int village){return purse==null?village:purse.applyAsInt(village);}
    public record Entry(int village,String text){}
    public final List<Trip> trips=new ArrayList<>();
    /** Rounds which are over, for as long as a chest may still remember them. */
    final ArrayDeque<Long> over=new ArrayDeque<>();
    public final ArrayDeque<Entry> log=new ArrayDeque<>();
    public final Map<String,Long> taken=new TreeMap<>(),given=new TreeMap<>(),sold=new TreeMap<>(),bought=new TreeMap<>(),lost=new TreeMap<>();
    /** What each village has in its treasury. There are no coins: it is a number, which can neither be stolen nor lost. */
    private final Map<Integer,Long> money=new TreeMap<>();
    public long money(int village){return money.getOrDefault(purse(village),0L);}
    public void pay(int village,long n){if(n!=0){money.merge(purse(village),n,Long::sum);setDirty();}}
    /** What was sold to a remote village lately, in value, and what it spent today. */
    private static final class Market{long day,spent;final Map<String,Long> glut=new TreeMap<>();}
    private final Map<Integer,Market> markets=new TreeMap<>();
    /** Among the markets, the number which stands for the treasury of a village itself. */
    int counter(int village){return -1-purse(village);}
    private Market market(int remote,long day){
        Market m=markets.get(remote);if(m==null)return new Market();if(m.day!=day){long n=Math.clamp(day-m.day,1,40);m.glut.replaceAll((k,x)->x>>n);m.glut.values().removeIf(x->x<=0);m.day=day;m.spent=0;if(m.glut.isEmpty())markets.remove(remote);setDirty();}return m;
    }
    public long glut(int remote,String key,long day){return market(remote,day).glut.getOrDefault(key,0L);}
    public long left(int remote,long day){return Math.max(0,Wares.BUDGET-market(remote,day).spent);}
    void sold(int remote,String key,long value,long paid,long day){market(remote,day);Market m=markets.computeIfAbsent(remote,k->new Market());m.day=day;m.glut.merge(key,value,Long::sum);m.spent+=paid;setDirty();}
    private List<Map<String,Long>> accounts(){return List.of(taken,given,sold,bought,lost);}
    public List<Trip> of(int village){return trips.stream().filter(t->t.village==village).toList();}
    Trip byId(long id){for(Trip t:trips)if(t.id==id)return t;return null;}
    void ended(long id){over.addLast(id);while(over.size()>512)over.removeFirst();setDirty();}
    void note(int village,String text){log.addLast(new Entry(village,text));while(log.size()>60)log.removeFirst();setDirty();}
    /** Everything taken from chests or bought is in a chest again, sold, lost, or on the road. */
    public void check(){
        Map<String,Long> sum=new TreeMap<>();taken.forEach((k,n)->sum.merge(k,n,Long::sum));bought.forEach((k,n)->sum.merge(k,n,Long::sum));for(var m:List.of(given,sold,lost))m.forEach((k,n)->sum.merge(k,-n,Long::sum));
        for(Trip t:trips)t.goods.forEach((k,n)->{if(n<=0)throw new IllegalStateException("Empty goods");sum.merge(k,-(long)n,Long::sum);});sum.forEach((k,n)->{if(n!=0)throw new IllegalStateException("Trade account "+k+" "+n);});
    }
    public CompoundTag save(){
        CompoundTag n=new CompoundTag();n.putInt("schema",1);ListTag l=new ListTag();for(Trip t:trips)l.add(t.save());n.put("trips",l);n.put("over",new LongArrayTag(over.stream().mapToLong(i->i).toArray()));
        ListTag h=new ListTag();for(Entry e:log){CompoundTag c=new CompoundTag();c.putInt("village",e.village);c.putString("text",e.text);h.add(c);}n.put("log",h);
        ListTag a=new ListTag();for(var m:accounts()){CompoundTag c=new CompoundTag();m.forEach(c::putLong);a.add(c);}n.put("accounts",a);
        CompoundTag c=new CompoundTag();money.forEach((k,x)->c.putLong(Integer.toString(k),x));n.put("money",c);ListTag ms=new ListTag();markets.forEach((k,m)->{CompoundTag x=new CompoundTag();x.putInt("to",k);x.putLong("day",m.day);x.putLong("spent",m.spent);CompoundTag g=new CompoundTag();m.glut.forEach(g::putLong);x.put("glut",g);ms.add(x);});n.put("markets",ms);return n;
    }
    public static TradeState load(CompoundTag n){
        if(n.getIntOr("schema",1)!=1)throw new IllegalArgumentException("Unsupported trade schema");TradeState s=new TradeState();
        for(var t:n.getListOrEmpty("trips"))s.trips.add(Trip.load((CompoundTag)t));for(long i:n.getLongArray("over").orElse(new long[0]))s.over.add(i);
        for(var t:n.getListOrEmpty("log"))s.log.add(new Entry(((CompoundTag)t).getIntOr("village",0),((CompoundTag)t).getStringOr("text","")));
        ListTag a=n.getListOrEmpty("accounts");for(int i=0;i<a.size()&&i<5;i++){CompoundTag c=a.getCompound(i).orElseThrow();for(String k:c.keySet())s.accounts().get(i).put(k,c.getLongOr(k,0));}
        CompoundTag c=n.getCompoundOrEmpty("money");for(String k:c.keySet())s.money.put(Integer.parseInt(k),c.getLongOr(k,0));
        for(var t:n.getListOrEmpty("markets")){CompoundTag x=(CompoundTag)t;Market m=new Market();m.day=x.getLongOr("day",0);m.spent=x.getLongOr("spent",0);CompoundTag g=x.getCompoundOrEmpty("glut");for(String k:g.keySet())m.glut.put(k,g.getLongOr(k,0));s.markets.put(x.getIntOr("to",0),m);}return s;
    }
}
