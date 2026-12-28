package kinhaven.raid;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;

/** The current or last raid of one village. Whether residents hide follows from {@link #active()} alone and is stored nowhere else. */
public final class Raid {
    public enum Phase {/** Looking for a place to come from. */ GATHERING,/** On their way, seen from the watchtower or heard. */ SEEN,FIGHTING,OVER}
    public enum Result {DEFENDED,SACKED,TIMEOUT,NO_ENTRY,STOPPED}
    public enum Condition {ALIVE,DEAD,/** Removed without a fight. */ GONE}
    public static final class Fighter {
        public final UUID id;public final boolean raider;public Condition condition=Condition.ALIVE;
        /** Last seen here. Only when this place is loaded does absence mean anything. */
        BlockPos last;
        transient int missing,blind,work;transient BlockPos goal;/** No way was found; not asked again before this time. */ transient long rest;
        Fighter(UUID id,boolean raider,BlockPos last){this.id=id;this.raider=raider;this.last=last.immutable();}
        public boolean alive(){return condition==Condition.ALIVE;}
    }
    /** A block taken out of a room's wall, until something solid stands there again. */
    public record Damage(BlockPos pos,String block,int room){}

    public final int village,number,raiders,guards;
    public Phase phase=Phase.GATHERING;public Result result;
    /** Ticks for which the raid really went on, and the tick at which it ends at the latest. */
    public int age,deadline;
    /** Of the raiders, those with an axe, and whether one more of them leads. {@code watched}: there is a watchtower. {@code own}: it came by itself. */
    public int axes;public boolean captain,watched,own;/** The tick at which they were seen. */ int seen;/** Of the world, when it began; -1 for one of an older version. */ public long day=-1;
    int tries;BlockPos entry;boolean fallen;
    public final List<Fighter> fighters=new ArrayList<>();
    public final List<Damage> damage=new ArrayList<>();
    /** Blocks broken by this raid; unlike {@link #damage} not reduced by repairs. */
    public int broken;
    /** Of the raiders counted as dead, those who gave up. */
    public int captured;
    /** Taken out of chests by this raid, and the most it may take. */
    public final Map<String,Long> taken=new TreeMap<>(),quota=new TreeMap<>();
    public final List<String> victims=new ArrayList<>();
    transient long pausedSince=-1;
    Raid(int village,int number,int raiders,int guards,int deadline){this.village=village;this.number=number;this.raiders=raiders;this.guards=guards;this.deadline=deadline;}
    /** Seconds until they are here, as long as they are on their way, or -1. */
    public int seconds(){return phase==Phase.SEEN?Math.max(0,warning()-(age-seen))/20:-1;}
    public boolean active(){return phase!=Phase.OVER;}
    /** Ticks from when they are noticed until they come. */
    int warning(){return watched?RaidKeeper.WARNING:RaidKeeper.notice;}
    /** Whether residents have to hide by now. With a watchtower they go on working for a while. */
    public boolean alarm(){return active()&&(!watched||phase==Phase.FIGHTING||phase==Phase.SEEN&&age-seen>=RaidKeeper.WARNING-RaidKeeper.HIDE);}
    public long count(boolean raider){return fighters.stream().filter(f->f.raider==raider).count();}
    public long alive(boolean raider){return fighters.stream().filter(f->f.raider==raider&&f.alive()).count();}
    Fighter fighter(UUID id){for(Fighter f:fighters)if(f.id.equals(id))return f;return null;}
    long brokenIn(int room){return damage.stream().filter(d->d.room==room).count();}

    CompoundTag save(){
        CompoundTag n=new CompoundTag();n.putInt("village",village);n.putInt("number",number);n.putInt("raiders",raiders);n.putInt("guards",guards);n.putString("phase",phase.name());if(result!=null)n.putString("result",result.name());
        n.putInt("age",age);n.putInt("deadline",deadline);n.putInt("tries",tries);n.putBoolean("fallen",fallen);n.putInt("broken",broken);n.putInt("captured",captured);n.putInt("axes",axes);n.putInt("seen",seen);n.putLong("day",day);n.putBoolean("captain",captain);n.putBoolean("watched",watched);n.putBoolean("own",own);if(entry!=null)n.putLong("entry",entry.asLong());
        ListTag a=new ListTag();for(Fighter f:fighters){CompoundTag t=new CompoundTag();t.putString("id",f.id.toString());t.putBoolean("raider",f.raider);t.putString("condition",f.condition.name());t.putLong("last",f.last.asLong());a.add(t);}n.put("fighters",a);
        ListTag b=new ListTag();for(Damage d:damage){CompoundTag t=new CompoundTag();t.putLong("pos",d.pos.asLong());t.putString("block",d.block);t.putInt("room",d.room);b.add(t);}n.put("damage",b);
        n.put("taken",RaidState.tag(taken));n.put("quota",RaidState.tag(quota));ListTag c=new ListTag();for(String s:victims){CompoundTag t=new CompoundTag();t.putString("name",s);c.add(t);}n.put("victims",c);return n;
    }
    static Raid load(CompoundTag n){
        Raid r=new Raid(n.getInt("village").orElseThrow(),n.getIntOr("number",1),n.getIntOr("raiders",1),n.getIntOr("guards",0),n.getIntOr("deadline",0));
        r.phase=Phase.valueOf(n.getString("phase").orElseThrow());r.result=n.getString("result").map(Result::valueOf).orElse(null);r.age=n.getIntOr("age",0);r.tries=n.getIntOr("tries",0);r.fallen=n.getBooleanOr("fallen",false);r.broken=n.getIntOr("broken",0);r.captured=n.getIntOr("captured",0);r.axes=n.getIntOr("axes",0);r.seen=n.getIntOr("seen",0);r.day=n.getLongOr("day",-1);r.captain=n.getBooleanOr("captain",false);r.watched=n.getBooleanOr("watched",false);r.own=n.getBooleanOr("own",false);r.entry=n.getLong("entry").map(BlockPos::of).orElse(null);
        ListTag a=n.getListOrEmpty("fighters");for(int i=0;i<a.size();i++){CompoundTag t=a.getCompound(i).orElseThrow();Fighter f=new Fighter(UUID.fromString(t.getString("id").orElseThrow()),t.getBooleanOr("raider",true),BlockPos.of(t.getLongOr("last",0)));f.condition=Condition.valueOf(t.getString("condition").orElseThrow());r.fighters.add(f);}
        ListTag b=n.getListOrEmpty("damage");for(int i=0;i<b.size();i++){CompoundTag t=b.getCompound(i).orElseThrow();r.damage.add(new Damage(BlockPos.of(t.getLongOr("pos",0)),t.getStringOr("block",""),t.getIntOr("room",0)));}
        RaidState.read(n,"taken",r.taken);RaidState.read(n,"quota",r.quota);ListTag c=n.getListOrEmpty("victims");for(int i=0;i<c.size();i++)r.victims.add(c.getCompound(i).orElseThrow().getStringOr("name",""));return r;
    }
    /** Everything a restart has to preserve. */
    public String signature(){return save().toString();}
}
