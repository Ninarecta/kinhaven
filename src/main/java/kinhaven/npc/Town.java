package kinhaven.npc;

import kinhaven.Tr;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import kinhaven.resident.Race;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderGetter;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/** What makes a remote village a place: its look, its people, and how far it has been built. Goods and population are in the ledger. */
public final class Town {
    /** NEW: nobody has been there. NONE: there is no room, so it stays in the ledger only. */
    public enum State {NEW,BUILDING,BUILT,NONE}
    enum Job {MERCHANT(Tr.of("商人")),MAYOR(Tr.of("村長")),GUARD(Tr.of("衛兵")),MASON(Tr.of("石工")),SMITH(Tr.of("鍛冶屋")),FARMER(Tr.of("農夫")),FISHER(Tr.of("漁師")),HERDER(Tr.of("牧童")),WOODCUTTER(Tr.of("木こり")),MINER(Tr.of("鉱夫")),ARTISAN(Tr.of("職人")),GARDENER(Tr.of("庭師")),SCHOLAR(Tr.of("学者")),PRIEST(Tr.of("祈り手")),KEEPER(Tr.of("宿の主人")),BREWER(Tr.of("酒造り")),PEASANT(Tr.of("村人")),CHILD(Tr.of("子供"));
        final String label;Job(String label){this.label=label;}}
    public static boolean isJob(String s){return java.util.Arrays.stream(Job.values()).anyMatch(j->kinhaven.Tr.ja(j.label).equals(s));}
    static final class Folk {
        final UUID id;final String name;final Race race;final boolean female;final int look;final Job job;final BlockPos bed,post;/** Gone until this time of the ledger. */ long gone;
        Folk(UUID id,String name,Race race,boolean female,int look,Job job,BlockPos bed,BlockPos post){this.id=id;this.name=name;this.race=race;this.female=female;this.look=look;this.job=job;this.bed=bed;this.post=post;}
        CompoundTag save(){CompoundTag n=new CompoundTag();n.putString("id",id.toString());n.putString("name",name);n.putIntArray("data",new int[]{race.ordinal(),female?1:0,look,job.ordinal()});n.putLongArray("at",new long[]{bed==null?Long.MIN_VALUE:bed.asLong(),post.asLong(),gone});return n;}
        static Folk load(CompoundTag n){int[] d=n.getIntArray("data").orElseThrow();long[] a=n.getLongArray("at").orElseThrow();Folk f=new Folk(UUID.fromString(n.getStringOr("id","")),n.getStringOr("name","住民"),Race.of(d[0]),d[1]!=0,d[2],Job.values()[Math.floorMod(d[3],Job.values().length)],a[0]==Long.MIN_VALUE?null:BlockPos.of(a[0]),BlockPos.of(a[1]));f.gone=a[2];return f;}
    }
    public final int id;/** Where it was first; its goods follow from this place, also when it is built a little further away. */ final int ox,oz;final long seed;
    public final Theme theme;public final Palette palette;public final String name;final boolean wet;
    public State state=State.NEW;int tries,reach;
    final List<BlockPos> streets=new ArrayList<>();final List<Folk> folk=new ArrayList<>();final List<String[]> animals=new ArrayList<>();
    /** Players who were here, and those who got a present. */ final Set<UUID> seen=new HashSet<>(),welcomed=new HashSet<>();
    /** Uses of offers today. */ long day=-1;final java.util.Map<String,Integer> uses=new java.util.HashMap<>();
    /** What is left to be built. */ long[] places={};int[] acts={};int done;List<BlockState> states=new ArrayList<>();
    Town(int id,int ox,int oz,long seed,Theme theme,Palette palette,String name,boolean wet){this.id=id;this.ox=ox;this.oz=oz;this.seed=seed;this.theme=theme;this.palette=palette;this.name=name;this.wet=wet;}
    /** For the map. */
    public String title(){return Tr.known(name)+" ("+theme.label+")";}

    CompoundTag save(){
        CompoundTag n=new CompoundTag();n.putIntArray("data",new int[]{id,ox,oz,state.ordinal(),tries,reach,wet?1:0});n.putLong("seed",seed);n.putString("theme",theme.name());n.putString("palette",palette.id);n.putString("name",name);if(state==State.NEW)return n;
        n.putLongArray("streets",streets.stream().mapToLong(BlockPos::asLong).toArray());ListTag l=new ListTag();for(Folk f:folk)l.add(f.save());n.put("folk",l);
        n.putLongArray("seen",ids(seen));n.putLongArray("welcomed",ids(welcomed));n.putLong("day",day);CompoundTag u=new CompoundTag();uses.forEach(u::putInt);n.put("uses",u);
        if(state==State.BUILDING){n.putLongArray("places",java.util.Arrays.copyOfRange(places,done,places.length));n.putIntArray("acts",java.util.Arrays.copyOfRange(acts,done,acts.length));ListTag s=new ListTag();for(BlockState b:states)s.add(NbtUtils.writeBlockState(b));n.put("states",s);ListTag a=new ListTag();for(String[] q:animals){CompoundTag c=new CompoundTag();c.putString("a",q[0]);c.putString("at",q[1]);a.add(c);}n.put("animals",a);}
        return n;
    }
    static Town load(CompoundTag n,HolderGetter<Block> blocks){
        int[] d=n.getIntArray("data").orElseThrow();Theme theme=Theme.MARKET;for(Theme t:Theme.values())if(t.name().equals(n.getStringOr("theme","")))theme=t;
        Town t=new Town(d[0],d[1],d[2],n.getLongOr("seed",0),theme,Palette.of(n.getStringOr("palette","")),n.getStringOr("name","村"),d[6]!=0);t.state=State.values()[d[3]];t.tries=d[4];t.reach=d[5];
        for(long p:n.getLongArray("streets").orElse(new long[0]))t.streets.add(BlockPos.of(p));ListTag l=n.getListOrEmpty("folk");for(int i=0;i<l.size();i++)t.folk.add(Folk.load(l.getCompound(i).orElseThrow()));
        uuids(n.getLongArray("seen").orElse(new long[0]),t.seen);uuids(n.getLongArray("welcomed").orElse(new long[0]),t.welcomed);t.day=n.getLongOr("day",-1);CompoundTag u=n.getCompoundOrEmpty("uses");for(String k:u.keySet())t.uses.put(k,u.getIntOr(k,0));
        if(t.state==State.BUILDING){t.places=n.getLongArray("places").orElse(new long[0]);t.acts=n.getIntArray("acts").orElse(new int[0]);ListTag s=n.getListOrEmpty("states");for(int i=0;i<s.size();i++)t.states.add(NbtUtils.readBlockState(blocks,s.getCompound(i).orElseThrow()));ListTag a=n.getListOrEmpty("animals");for(int i=0;i<a.size();i++){CompoundTag c=a.getCompound(i).orElseThrow();t.animals.add(new String[]{c.getStringOr("a","sheep"),c.getStringOr("at","0")});}}
        return t;
    }
    private static long[] ids(Set<UUID> s){long[] a=new long[s.size()*2];int i=0;for(UUID u:s){a[i++]=u.getMostSignificantBits();a[i++]=u.getLeastSignificantBits();}return a;}
    private static void uuids(long[] a,Set<UUID> to){for(int i=0;i+1<a.length;i+=2)to.add(new UUID(a[i],a[i+1]));}
}
