package kinhaven.build;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

/** How each village may grow, as its owner wants it, and what is being built. */
public final class Works extends SavedData {
    /** Places in the list of choices. */
    public static final int MODE=0,HOUSES=1,STORES=2,FIELDS=3,CAP=4,LOGS=5,STONES=6,STYLE=7,GUESTS=8,HELP=9,IRON=10,/** Buildings take exactly the blocks they show, or any logs and stones. */ REAL=11,/** Whether other trees may be used where one is lacked. */ TREES=12,/** Residents may lay roads, once they know how. */ ROADS=13,/** Whether raiders come by themselves, and how many. */ RAIDS=14,/** Whether the village goes on while its owner is somewhere else. */ AWAY=15,/** Whether residents put lamps beside their roads. */ LAMPS=16;
    /** Kinds of trees. */
    public static final List<String> WOODS=Bill.WOODS;
    /** MODE: nothing is begun without an order; the owner is asked; or it goes on by itself. */
    public static final int OFF=0,ASK=1,AUTO=2,ENDLESS=1000;
    /** By the stage of the village: how far it reaches from its core, and how many people live there unless the owner chooses. */
    public static final int[] REACH={kinhaven.core.VillageArea.CORE_RADIUS,64,kinhaven.core.VillageArea.WIDEST},PEOPLE={20,60,100};
    /** What may be chosen, by the places above. */
    public static final List<List<Integer>> CHOICES=List.of(List.of(OFF,ASK,AUTO),List.of(0,1,2,3,4,6,8,12,ENDLESS),List.of(0,1,2,3,4,ENDLESS),List.of(0,1,2,3,4,6,8,ENDLESS),List.of(0,6,8,10,15,20,30,40,50,60,80,100,150,200),List.of(0,16,32,64,128),List.of(0,16,32,64,128),java.util.stream.IntStream.range(0,Design.STYLES.size()).boxed().toList(),List.of(0,1),List.of(0,1),/* 2: of diamonds too, once they know how. */ List.of(0,1,2),List.of(0,1),List.of(0,1),List.of(0,1),List.of(0,1,2,3),List.of(0,1),List.of(0,1));
    /** Villages begin without any growth of their own. For the tests of everything else, which count residents and items. */
    public static boolean calm=Boolean.parseBoolean(System.getProperty("colony.calm",Boolean.toString(System.getProperty("colony.probe.output")!=null)));
    static int[] usual(){return calm?new int[]{OFF,4,1,2,0,16,32,0,0,0,1,0,0,1,0,0,0}:new int[]{ASK,4,1,2,0,16,32,0,1,1,1,1,0,1,1,1,1};}
    /** A choice which this version knows, or null. */
    static int[] valid(int[] r){/* Villages of older versions go on as they are used to. */ int n=r.length;if(n==11||n==ROADS||n==RAIDS||n==AWAY||n==LAMPS){r=java.util.Arrays.copyOf(r,CHOICES.size());if(n<=ROADS)r[ROADS]=1;if(n<=AWAY)r[AWAY]=calm?0:1;r[LAMPS]=calm?0:1;}if(r.length!=CHOICES.size())return null;for(int i=0;i<r.length;i++)if(!CHOICES.get(i).contains(r[i])&&!(i==STYLE&&r[i]>=Blueprints.STYLE))return null;return r.clone();}

    /** One building, from the first idea to the last block. */
    public static final class Plan {
        public final String design;public final BlockPos corner;
        /** {@code allowed}: may be built. {@code ready}: the ground is level. */
        public boolean allowed,ready;
        /** Logs, stones and seeds which were brought; and exactly which, to give the rest back. */
        public final int[] have=new int[3];final Map<String,Integer> given=new TreeMap<>();
        public final BitSet done=new BitSet();
        /** Built of exactly what it shows; what was brought for that and is not in the walls yet, in the units of {@link Bill}; and trees which are used in place of others. */
        public boolean real,/** The owner wants more trees felled and more stone dug for it than the usual goal. */ dig;public final Map<String,Integer> paid=new TreeMap<>();Map<String,String> woods=Map.of();/** The owner knows that it waits for material. */ transient boolean told;
        /** How often nobody found a way there. */
        transient int lost;
        /** The design of the building which stands there and is made better, or nothing; and the blueprint this came from. */
        public String over="",paper="";/** The player has set it exactly there: it is never moved. */ public boolean chosen;
        /** Its place was chosen by the player, or stands already. */
        boolean kept(){return chosen||!over.isEmpty()||!paper.isEmpty();}
        /** What stands already needs no logs and stones. */
        void credit(Design d){
            if(d.own()){int w=0,s=0;for(int i=done.nextSetBit(0);i>=0;i=done.nextSetBit(i+1)){w+=d.wood(i);s+=d.stone(i);}have[0]=Math.min(d.cost[0],(w+7)/8);have[1]=Math.min(d.cost[1],(s+1)/2);}
            else for(int k=0;k<3;k++)have[k]=d.cost[k]*done.cardinality()/d.pieces.size();
        }
        /** Nor does what was taken out of the old building. */
        void credit(Design d,Design old,List<Integer> gone){
            int[] n=new int[3];if(old.own()){for(int i:gone){n[0]+=old.wood(i);n[1]+=old.stone(i);}n[0]/=8;n[1]/=2;}else for(int k=0;k<3;k++)n[k]=old.cost[k]*gone.size()/old.pieces.size();for(int k=0;k<3;k++)have[k]=Math.min(d.cost[k],have[k]+n[k]);
        }
        Plan(String design,BlockPos corner){this.design=design;this.corner=corner.immutable();}
        public Design design(ServerLevel l){Design d=Design.get(l,design);return d==null?null:d.of(woods);}
        /** So many pieces the material which was brought is enough for. */
        public int may(Design d){int all=d.units(),n=0;for(int h:have)n+=h;return all==0?d.pieces.size():(int)((long)d.pieces.size()*n/all);}
        /** What is left of the logs and stones for a house of a player: eighths of a log, halves of a stone. */
        public int[] rest(Design d){int[] n={have[0]*8,have[1]*2};for(int i=done.nextSetBit(0);i>=0&&i<d.pieces.size();i=done.nextSetBit(i+1)){n[0]-=d.wood(i);n[1]-=d.stone(i);}return n;}
        /** Takes this piece off the rest, if it is enough. */
        public static boolean pay(int[] rest,Design d,int i){if(rest[0]<d.wood(i)||rest[1]<d.stone(i))return false;rest[0]-=d.wood(i);rest[1]-=d.stone(i);return true;}
        /** Takes this piece off what was brought, if it is enough. */
        public static boolean pay(Map<String,Integer> paid,Design d,int i){for(var s:d.shares(i))if(paid.getOrDefault(s.of(),0)<s.units())return false;for(var s:d.shares(i))paid.merge(s.of(),-s.units(),Integer::sum);return true;}
        /** Whether what was brought is enough for one more piece, this one. */
        public boolean affords(Design d,int i){return i<0||(real?pay(new TreeMap<>(paid),d,i):d.own()?pay(rest(d),d,i):done.cardinality()<may(d));}
        public boolean complete(Design d){return done.cardinality()>=d.pieces.size();}
        public int missing(Design d,int kind){return Math.max(0,d.cost[kind]-have[kind]);}
        public void brought(String item,int n){given.merge(item,n,Integer::sum);}
        public void bring(int kind,String item,int n){have[kind]+=n;given.merge(item,n,Integer::sum);}
        CompoundTag save(){
            CompoundTag n=new CompoundTag();n.putString("design",design);n.putLong("corner",corner.asLong());n.putBoolean("allowed",allowed);n.putBoolean("ready",ready);n.putIntArray("have",have);n.putLongArray("done",done.toLongArray());CompoundTag g=new CompoundTag();given.forEach(g::putInt);n.put("given",g);if(!over.isEmpty())n.putString("over",over);if(!paper.isEmpty())n.putString("paper",paper);if(chosen)n.putBoolean("chosen",true);
            if(real){n.putBoolean("real",true);n.putBoolean("dig",dig);CompoundTag q=new CompoundTag();paid.forEach(q::putInt);n.put("paid",q);}if(!woods.isEmpty()){CompoundTag q=new CompoundTag();woods.forEach(q::putString);n.put("woods",q);}return n;
        }
        static Plan load(CompoundTag n){
            Plan p=new Plan(n.getString("design").orElseThrow(),BlockPos.of(n.getLong("corner").orElseThrow()));p.allowed=n.getBooleanOr("allowed",false);p.ready=n.getBooleanOr("ready",false);p.over=n.getStringOr("over","");p.paper=n.getStringOr("paper","");p.chosen=n.getBooleanOr("chosen",false);int[] h=n.getIntArray("have").orElseGet(()->new int[3]);System.arraycopy(h,0,p.have,0,Math.min(3,h.length));
            p.done.or(BitSet.valueOf(n.getLongArray("done").orElseGet(()->new long[0])));CompoundTag g=n.getCompoundOrEmpty("given");for(String k:g.keySet())p.given.put(k,g.getIntOr(k,0));
            p.real=n.getBooleanOr("real",false);p.dig=n.getBooleanOr("dig",false);CompoundTag q=n.getCompoundOrEmpty("paid");for(String k:q.keySet())p.paid.put(k,q.getIntOr(k,0));CompoundTag t=n.getCompoundOrEmpty("woods");Map<String,String> m=new TreeMap<>();for(String k:t.keySet())m.put(k,t.getStringOr(k,k));p.woods=m;return p;
        }
    }
    /** Where a cart or a ship stands, built of these trees. */
    public record Port(String design,BlockPos corner,Map<String,String> woods){}
    public static final class Village {
        public final int id;public int[] rules=usual();
        /** Smallest and largest x and z of where the player wants buildings, or null for anywhere in the village. */
        public int[] area;
        public Plan plan,/** Comes right after it. */ next;/** And what the player has set after that, in order. */ public final List<Plan> line=new ArrayList<>();
        public static final int LINE=8;
        /** All of them, the one which is built now first. */
        public List<Plan> plans(){List<Plan> all=new ArrayList<>();if(plan!=null)all.add(plan);if(next!=null)all.add(next);all.addAll(line);return all;}
        /** The first one is done or given up. */
        void step(){plan=next;next=line.isEmpty()?null:line.removeFirst();if(plan==null&&next!=null)step();}
        /** 0 to 2, as in {@link Halls#STAGES}; the corner of the hall, and how large that is: 0 where there was none yet. */
        public int stage,level;public BlockPos hall;/** How that was turned. */ public int face;/** The lectern of a hall which the player has built, or null. */ public BlockPos lectern;/** The sign of the trading post, or null. */ public BlockPos post;/** Lamps and steps of the roads which residents have made: what is not on this list belongs to somebody else. */ public final java.util.Set<Long> street=new java.util.TreeSet<>();
        /** What was found out, what is looked into now, and ticks spent on what was paid for. */
        public final java.util.Set<String> known=new java.util.TreeSet<>();public Study study;public final Map<String,Integer> studied=new TreeMap<>();
        /** From before there were stages: whatever it could do then it still can. */
        public boolean open=calm;
        /** Stations which were built, by the name of what leaves from there. */
        public final Map<String,Port> ports=new TreeMap<>();
        /** How many the owner wants for each task, or -1 where only names were chosen. */
        public final int[] crew=crew();private static int[] crew(){int[] n=new int[kinhaven.work.Role.values().length];java.util.Arrays.fill(n,-1);return n;}
        /** Finished ones, by kind. */
        public final int[] built=new int[Design.Kind.values().length];
        /** Places which the player did not want: smallest and largest x and z. */
        final List<int[]> refused=new ArrayList<>();
        /** Nothing is proposed before this time: for each kind, because it was refused or found no place. */
        final long[] later=new long[Design.Kind.values().length];
        long guestAt;public int turn;
        /** What the carpenters think, when they do not build. */
        transient String note="";
        /** What seemed to be lacking last time, and how often in a row. */
        transient Design.Kind wanted;transient int times;
        Village(int id){this.id=id;}
        public int rule(int i){return rules[i];}
        CompoundTag save(){
            CompoundTag n=new CompoundTag();n.putInt("id",id);n.putIntArray("rules",rules);if(area!=null)n.putIntArray("area",area);if(plan!=null)n.put("plan",plan.save());n.putIntArray("built",built);n.putLongArray("later",later);n.putLong("guest",guestAt);n.putInt("turn",turn);if(java.util.Arrays.stream(crew).anyMatch(x->x>=0))n.putIntArray("crew",crew);
            if(next!=null)n.put("next",next.save());if(!line.isEmpty()){ListTag x=new ListTag();for(Plan p:line)x.add(p.save());n.put("line",x);}if(face!=0)n.putInt("face",face);n.putInt("stage",stage);n.putInt("level",level);if(hall!=null)n.putLong("hall",hall.asLong());if(lectern!=null)n.putLong("lectern",lectern.asLong());if(post!=null)n.putLong("post",post.asLong());if(!street.isEmpty())n.putLongArray("street",street.stream().mapToLong(x->x).toArray());n.putString("known",String.join(" ",known));if(study!=null)n.putString("study",study.name());CompoundTag s=new CompoundTag();studied.forEach(s::putInt);n.put("studied",s);n.putBoolean("open",open);CompoundTag h=new CompoundTag();ports.forEach((k,p)->{CompoundTag x=new CompoundTag();x.putString("design",p.design);x.putLong("corner",p.corner.asLong());CompoundTag t=new CompoundTag();p.woods.forEach(t::putString);x.put("woods",t);h.put(k,x);});if(!ports.isEmpty())n.put("ports",h);
            n.putIntArray("refused",refused.stream().flatMapToInt(java.util.Arrays::stream).toArray());return n;
        }
        static Village load(CompoundTag n){
            Village v=new Village(n.getInt("id").orElseThrow());n.getIntArray("rules").map(Works::valid).ifPresent(r->v.rules=r);v.area=n.getIntArray("area").filter(a->a.length==4).orElse(null);v.plan=n.getCompound("plan").map(Plan::load).orElse(null);
            int[] b=n.getIntArray("built").orElseGet(()->new int[3]);System.arraycopy(b,0,v.built,0,Math.min(v.built.length,b.length));long[] t=n.getLongArray("later").orElseGet(()->new long[3]);System.arraycopy(t,0,v.later,0,Math.min(v.later.length,t.length));n.getIntArray("crew").ifPresent(c->System.arraycopy(c,0,v.crew,0,Math.min(c.length,v.crew.length)));v.guestAt=n.getLongOr("guest",0);v.turn=n.getIntOr("turn",0);
            v.next=n.getCompound("next").map(Plan::load).orElse(null);ListTag q=n.getListOrEmpty("line");for(int i=0;i<q.size();i++)v.line.add(Plan.load(q.getCompoundOrEmpty(i)));v.face=n.getIntOr("face",0)&3;v.stage=n.getIntOr("stage",0);v.level=n.getIntOr("level",0);n.getLong("hall").ifPresent(h->v.hall=BlockPos.of(h));n.getLong("lectern").ifPresent(h->v.lectern=BlockPos.of(h));n.getLong("post").ifPresent(h->v.post=BlockPos.of(h));for(long k:n.getLongArray("street").orElse(new long[0]))v.street.add(k);for(String k:n.getStringOr("known","").split(" "))if(!k.isEmpty())v.known.add(k);v.study=Study.of(n.getStringOr("study",""));CompoundTag s=n.getCompoundOrEmpty("studied");for(String k:s.keySet())v.studied.put(k,s.getIntOr(k,0));v.open=n.getBooleanOr("open",true);CompoundTag h=n.getCompoundOrEmpty("ports");for(String k:h.keySet()){CompoundTag x=h.getCompoundOrEmpty(k),wood=x.getCompoundOrEmpty("woods");Map<String,String> m=new TreeMap<>();for(String i:wood.keySet())m.put(i,wood.getStringOr(i,""));v.ports.put(k,new Port(x.getStringOr("design",""),BlockPos.of(x.getLongOr("corner",0)),m));}
            int[] r=n.getIntArray("refused").orElseGet(()->new int[0]);for(int i=0;i+3<r.length;i+=4)v.refused.add(java.util.Arrays.copyOfRange(r,i,i+4));return v;
        }
    }
    public static final SavedDataType<Works> TYPE=new SavedDataType<>(Identifier.fromNamespaceAndPath("kinhaven","core_works"),Works::new,CompoundTag.CODEC.xmap(Works::load,Works::save),null);
    public static Works get(ServerLevel l){return l.getServer().overworld().getDataStorage().computeIfAbsent(TYPE);}
    private final Map<Integer,Village> all=new TreeMap<>();
    public Village of(int village){return all.computeIfAbsent(village,k->{setDirty();return new Village(k);});}
    /** Whose stage and research this village goes by: those of the village its people came from, or its own. */
    public Village lead(ServerLevel l,int village){return of(kinhaven.core.CoreVillages.get(l.getServer().overworld()).root(village));}
    public Plan plan(int village){Village v=all.get(village);return v==null?null:v.plan;}
    /** The same, without what is only planned. */
    List<int[]> stations(ServerLevel l){List<int[]> out=new java.util.ArrayList<>();for(Village v:all.values())for(Port p:v.ports.values())berth(l,out,p.design(),p.corner());return out;}
    /** Smallest and largest x and z of every station, there and planned, of all villages. */
    List<int[]> berths(ServerLevel l){
        List<int[]> out=stations(l);for(Village v:all.values()){for(Plan p:v.plans())if(p.allowed)berth(l,out,p.design,p.corner);}return out;
    }
    private static void berth(ServerLevel l,List<int[]> to,String design,BlockPos o){Design d=Design.get(l,design);if(d!=null&&d.kind==Design.Kind.PORT)to.add(new int[]{o.getX(),o.getZ(),o.getX()+d.w-1,o.getZ()+d.d-1});}
    /** Part of a lamp or a step of a road which residents have made, as long as it is there. */
    boolean street(BlockPos p,net.minecraft.world.level.block.state.BlockState s){long k=p.asLong();if(!s.is(net.minecraft.tags.BlockTags.WOODEN_FENCES)&&!s.is(net.minecraft.world.level.block.Blocks.LANTERN)&&!s.is(net.minecraft.world.level.block.Blocks.TORCH)&&!s.is(net.minecraft.world.level.block.Blocks.COBBLESTONE_STAIRS))return false;return all.values().stream().anyMatch(v->v.street.contains(k));}
    /** Whether any village builds or plans this. */
    boolean uses(String design){return all.values().stream().flatMap(v->v.plans().stream()).anyMatch(p->Design.base(p.design).equals(design));}
    void unstyle(int style){for(Village v:all.values())if(v.rules[STYLE]==style){v.rules[STYLE]=0;setDirty();}}
    /** The core was moved, and everybody with it. */
    public void move(int from,int to){Village o=all.remove(from);if(o==null)return;Village n=of(to);n.rules=o.rules.clone();for(int i=0;i<n.built.length;i++)n.built[i]+=o.built[i];n.turn=o.turn;System.arraycopy(o.crew,0,n.crew,0,n.crew.length);n.stage=o.stage;n.level=o.level;n.hall=o.hall;n.face=o.face;n.lectern=o.lectern;n.post=o.post;n.street.addAll(o.street);n.known.addAll(o.known);n.study=o.study;n.studied.putAll(o.studied);n.open=o.open;n.ports.putAll(o.ports);setDirty();}
    public CompoundTag save(){CompoundTag n=new CompoundTag();n.putInt("schema",1);ListTag l=new ListTag();for(Village v:all.values())l.add(v.save());n.put("villages",l);return n;}
    public static Works load(CompoundTag n){
        if(n.getIntOr("schema",1)!=1)throw new IllegalArgumentException("Unsupported works schema");Works w=new Works();ListTag l=n.getListOrEmpty("villages");for(int i=0;i<l.size();i++){Village v=Village.load(l.getCompoundOrEmpty(i));w.all.put(v.id,v);}return w;
    }
}
