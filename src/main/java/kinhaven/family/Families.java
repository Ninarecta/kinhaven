package kinhaven.family;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

/** Who likes whom, who is married, and whose child is whose. In a file of its own, like {@link kinhaven.talk.Bonds}. */
public final class Families extends SavedData {
    /** Points at which two marry, and the most they gain in one day. */
    public static final int WED=45,PER_DAY=15;
    /** The smaller number comes first, so that both orders mean the same two. */
    public record Pair(UUID a,UUID b){
        public static Pair of(UUID x,UUID y){return x.compareTo(y)<0?new Pair(x,y):new Pair(y,x);}
        boolean has(UUID id){return a.equals(id)||b.equals(id);}
        public UUID other(UUID id){return a.equals(id)?b:a;}
    }
    private static final class Fondness {int points,today;long day=-1;}
    /** {@code since}: the wedding or the latest birth, in game time. */
    public static final class Couple {public final Pair pair;public long since;Couple(Pair p,long since){pair=p;this.since=since;}}
    private final Map<Pair,Fondness> fond=new HashMap<>();
    private final Map<UUID,Couple> couples=new HashMap<>();
    /** Child to its two parents. Stays when it is grown up, so that relatives never marry. */
    private final Map<UUID,Pair> parents=new HashMap<>();
    public static final SavedDataType<Families> TYPE=new SavedDataType<>(Identifier.fromNamespaceAndPath("kinhaven","core_families"),Families::new,CompoundTag.CODEC.xmap(Families::load,Families::save),null);
    public static Families get(ServerLevel l){return l.getServer().overworld().getDataStorage().computeIfAbsent(TYPE);}

    public Collection<Couple> couples(){return Collections.unmodifiableCollection(new java.util.LinkedHashSet<>(couples.values()));}
    public UUID spouse(UUID id){Couple c=couples.get(id);return c==null?null:c.pair.other(id);}
    public Pair parents(UUID id){return parents.get(id);}
    public List<UUID> children(UUID id){List<UUID> l=new ArrayList<>();parents.forEach((c,p)->{if(p.has(id))l.add(c);});l.sort(null);return l;}
    public int fondness(UUID x,UUID y){Fondness f=fond.get(Pair.of(x,y));return f==null?0:f.points;}
    /** Whoever an unmarried one likes best, or null. */
    public UUID favourite(UUID id,int least){
        UUID best=null;int most=least-1;for(var e:fond.entrySet())if(e.getKey().has(id)&&e.getValue().points>most){most=e.getValue().points;best=e.getKey().other(id);}return best;
    }
    public boolean related(UUID x,UUID y){
        Pair p=parents.get(x),q=parents.get(y);return p!=null&&p.has(y)||q!=null&&q.has(x)||p!=null&&q!=null&&(p.has(q.a)||p.has(q.b));
    }
    public boolean mayMarry(UUID x,UUID y){return !x.equals(y)&&!couples.containsKey(x)&&!couples.containsKey(y)&&!related(x,y);}
    /** Two who may marry spent a while together. True when they like each other enough now. */
    public boolean meet(UUID x,UUID y,long day,int n){
        Fondness f=fond.computeIfAbsent(Pair.of(x,y),k->new Fondness());if(f.day!=day){f.day=day;f.today=0;}
        int more=Math.min(n,PER_DAY-f.today);if(more>0){f.today+=more;f.points=Math.min(WED,f.points+more);setDirty();}return f.points>=WED;
    }
    public void wed(UUID x,UUID y,long now){
        if(!mayMarry(x,y))throw new IllegalStateException("May not marry");Couple c=new Couple(Pair.of(x,y),now);couples.put(x,c);couples.put(y,c);
        fond.keySet().removeIf(p->p.has(x)||p.has(y));setDirty();
    }
    public void born(UUID child,Couple c,long now){if(parents.putIfAbsent(child,c.pair)!=null)throw new IllegalStateException("Born already");c.since=now;setDirty();}
    /** Died. The other one is free again; children still know who their parents were. */
    public void lost(UUID id){
        boolean changed=fond.keySet().removeIf(p->p.has(id));Couple c=couples.remove(id);if(c!=null){couples.remove(c.pair.other(id));changed=true;}
        if(parents.remove(id)!=null)changed=true;if(changed)setDirty();
    }
    public CompoundTag save(){
        CompoundTag n=new CompoundTag();n.putInt("schema",1);ListTag f=new ListTag(),c=new ListTag(),p=new ListTag();
        fond.entrySet().stream().sorted(java.util.Comparator.comparing(e->e.getKey().toString())).forEach(e->{CompoundTag t=pair(e.getKey());t.putLongArray("data",new long[]{e.getValue().points,e.getValue().today,e.getValue().day});f.add(t);});
        couples().stream().sorted(java.util.Comparator.comparing(x->x.pair.toString())).forEach(x->{CompoundTag t=pair(x.pair);t.putLong("since",x.since);c.add(t);});
        parents.entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(e->{CompoundTag t=pair(e.getValue());t.putString("child",e.getKey().toString());p.add(t);});
        n.put("fond",f);n.put("couples",c);n.put("parents",p);return n;
    }
    private static CompoundTag pair(Pair p){CompoundTag t=new CompoundTag();t.putString("a",p.a.toString());t.putString("b",p.b.toString());return t;}
    private static Pair pair(CompoundTag t){return Pair.of(id(t,"a"),id(t,"b"));}
    private static UUID id(CompoundTag t,String k){return UUID.fromString(t.getString(k).orElseThrow());}
    public static Families load(CompoundTag n){
        Families s=new Families();
        for(var x:n.getListOrEmpty("fond")){CompoundTag t=(CompoundTag)x;long[] d=t.getLongArray("data").orElseThrow();Fondness f=new Fondness();f.points=Math.clamp((int)d[0],0,WED);f.today=(int)d[1];f.day=d[2];s.fond.put(pair(t),f);}
        for(var x:n.getListOrEmpty("couples")){CompoundTag t=(CompoundTag)x;Couple c=new Couple(pair(t),t.getLongOr("since",0));if(s.couples.putIfAbsent(c.pair.a,c)!=null||s.couples.putIfAbsent(c.pair.b,c)!=null)throw new IllegalArgumentException("Married twice");}
        for(var x:n.getListOrEmpty("parents")){CompoundTag t=(CompoundTag)x;s.parents.put(id(t,"child"),pair(t));}
        return s;
    }
}
