package kinhaven.realm;

import kinhaven.Tr;
import kinhaven.EconomyState;
import kinhaven.VillageRaids;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

/**
 * Realms made of remote villages, and what they think of each other. Works on the numeric ledger only: no level, no chunk.
 * There are none until somebody founds them, and everything about them is in a file of its own.
 */
public final class Realms extends SavedData implements EconomyState.Politics {
    /** Ledger ticks between two decisions, villages which may belong to realms, and realms at most, those of players included. */
    public static final int TURN=2400,MOST_VILLAGES=1000,MOST=16,NEAR=6;
    public static final int FRIENDLY=40,ALLY=50,BREAK=10,HATE=-45,TRUCE=8,ALLIES=3;
    public enum Temper {WARLIKE(Tr.of("好戦的")),TRADER(Tr.of("商売上手")),CALM(Tr.of("温厚"));public final String label;Temper(String l){label=l;}}
    public enum Bond {PEACE(Tr.of("平和")),ALLIANCE(Tr.of("同盟")),WAR(Tr.of("戦争")),TRUCE(Tr.of("休戦"));public final String label;Bond(String l){label=l;}}
    public static final String[] NAMES={"アカツキ","ミナト","コガネ","シラユキ","ミドリ","フジ","クロガネ","アオバ","ハヤテ","イズミ","カスミ","トウゲ"};
    private static final int[] COLORS={0xE5484D,0x3E8BFF,0xF2C230,0xE6EDF5,0x4CC26A,0xA56BEB,0x6B7480,0x1FB8A6,0xFF8A3D,0x7FD4FF,0xF08FC0,0xA8763E};
    public static final class Realm {
        public final int id;public final String name;public final int color;public final Temper temper;
        /** Null for a realm of the ledger. The power of a player's realm is told from outside. */
        public final UUID owner;public int capital=-1;public double power;
        Realm(int id,String name,int color,Temper temper,UUID owner){this.id=id;this.name=name;this.color=color;this.temper=temper;this.owner=owner;}
        public boolean gone(){return owner==null&&capital<0;}
    }
    public static final class Tie {
        public int opinion;public Bond bond=Bond.PEACE;
        /** Turn in which the present state began; caravans which arrived since the last turn; raids beaten off by the defender in this war. */
        public int since,trade,repelled;
        /** Turn of the last present of a player. */
        public int gift=-1;
    }
    /** {@code about} are the realms concerned, for telling players. */
    public record Entry(int turn,String text,List<Integer> about){}
    /** What happens in the world of blocks. */
    public interface Outside {
        /** A turn of war of a ledger realm against a player's. */
        void attack(Realm attacker,Realm player,int strength);
        void told(Entry e);
        /** Before the realms decide: the power of the players' realms may have changed. */
        void turn();
    }
    public Outside outside;
    /** For experiments. */
    public boolean alliances=true,calls=true;
    /** What others do about a realm with more than three tenths of all power: nothing, dislike it, or stand together without provoking it. */
    public static final int IGNORE=0,DISLIKE=1,UNITE=2;public int balance=UNITE;
    public final List<Realm> realms=new ArrayList<>();
    private Tie[][] ties=new Tie[MOST][MOST];
    private int[] of=new int[0],rest=new int[0];private int[][] near=new int[0][];
    /** Raids under way which a realm has sent. */
    private final Map<Long,Integer> armies=new TreeMap<>();
    /** Village with a core to the number of the raid on it and the realm which sent it. */
    public final Map<Integer,int[]> sieges=new TreeMap<>();
    public final ArrayDeque<Entry> chronicle=new ArrayDeque<>();
    public int turn,wars,pacts,broken,conquests,repelled,fallen;private long seed=1;
    public static final SavedDataType<Realms> TYPE=new SavedDataType<>(Identifier.fromNamespaceAndPath("kinhaven","core_realms"),Realms::new,CompoundTag.CODEC.xmap(Realms::load,Realms::save),null);
    public static Realms get(ServerLevel l){return l.getServer().overworld().getDataStorage().computeIfAbsent(TYPE);}

    /** Every world chooses for itself. Without realms, or while they rest, nothing in the game knows of them. */
    private boolean resting;
    public boolean founded(){return !realms.isEmpty();}
    public boolean on(){return founded()&&!resting;}
    /** Keeps everything as it is, but for raids under way, which end like any other. */
    public void rest(boolean yes){resting=yes;if(yes){armies.clear();sieges.clear();}setDirty();}
    public Realm of(int village){return village<0||village>=of.length||of[village]<0?null:realms.get(of[village]);}
    public Realm ofPlayer(UUID id){for(Realm r:realms)if(id.equals(r.owner))return r;return null;}
    public Tie tie(int a,int b){return a<b?ties[a][b]:ties[b][a];}
    public int[] map(){return of.clone();}
    public List<Realm> with(Realm r,Bond b){return realms.stream().filter(o->o!=r&&!o.gone()&&tie(r.id,o.id).bond==b).toList();}
    public int villages(Realm r){int n=0;for(int i:of)if(i==r.id)n++;return n;}
    public double power(EconomyState d,Realm r){if(r.owner!=null)return r.power;double p=0;for(int i=0;i<of.length;i++)if(of[i]==r.id){var v=d.villages.get(i);p+=v.population/50.0+v.tier;}return p;}
    private int random(int n){seed=seed*6364136223846793005L+1442695040888963407L;return (int)Math.floorMod(seed>>>33,(long)n);}

    // ---- founding ----
    /** Null when done, or why not. Capitals lie far apart, and every village belongs to the nearest one. */
    public String found(EconomyState d,int count,long seed){
        if(founded())return Tr.of("国はもうあります。");List<EconomyState.Village> all=d.villages.stream().filter(v->!v.physical).limit(MOST_VILLAGES).toList();
        if(count<2||count>NAMES.length)return Tr.of("国の数は2～%sです。",NAMES.length);if(all.size()<count*3)return Tr.of("遠隔村が足りません。国1つに3村は要ります (今 %s村)。/colony map villages 100 などで増やせます。",all.size());
        this.seed=seed;of=new int[d.villages.size()];Arrays.fill(of,-1);rest=new int[of.length];
        List<EconomyState.Village> capitals=new ArrayList<>(List.of(all.get(random(all.size()))));
        while(capitals.size()<count)capitals.add(all.stream().max(java.util.Comparator.comparingDouble(v->capitals.stream().mapToDouble(c->far(v,c)).min().orElse(0))).orElseThrow());
        for(int i=0;i<count;i++){Realm r=new Realm(i,NAMES[i]+"の国",COLORS[i],Temper.values()[random(3)],null);r.capital=capitals.get(i).id;add(r);}
        for(var v:all){int best=0;for(int i=1;i<count;i++)if(far(v,capitals.get(i))<far(v,capitals.get(best)))best=i;of[v.id]=best;}
        neighbours(d);tell(Tr.of("遠くの村が%sつの国に分かれました。",count),List.of());setDirty();return null;
    }
    private static double far(EconomyState.Village a,EconomyState.Village b){return Math.hypot(a.x-(double)b.x,a.z-(double)b.z);}
    private void neighbours(EconomyState d){
        near=new int[of.length][0];List<EconomyState.Village> all=d.villages.stream().filter(v->v.id<of.length&&of[v.id]>=0).toList();
        for(var v:all)near[v.id]=all.stream().filter(o->o!=v).sorted(java.util.Comparator.<EconomyState.Village>comparingDouble(o->far(v,o)).thenComparingInt(o->o.id)).limit(NEAR).mapToInt(o->o.id).toArray();
    }
    private void add(Realm r){for(Realm o:realms){Tie t=ties[o.id][r.id]=new Tie();t.opinion=r.owner!=null?0:random(41)-20;t.since=turn;}realms.add(r);}
    /** The realm of a player, made when there is none. Null when there is no room, or no realms at all. */
    public Realm join(UUID player,String name){
        Realm r=ofPlayer(player);if(r!=null||!on()||realms.size()>=MOST)return r;
        r=new Realm(realms.size(),name+"の村",0xFFD34D,Temper.CALM,player);add(r);setDirty();return r;
    }
    /** Everything about realms ends; villages stay as they are. */
    public void dissolve(){resting=false;realms.clear();ties=new Tie[MOST][MOST];of=new int[0];rest=new int[0];near=new int[0][];armies.clear();sieges.clear();chronicle.clear();turn=wars=pacts=broken=conquests=repelled=fallen=0;setDirty();}

    // ---- trade ----
    @Override public int partner(EconomyState d,EconomyState.Village v){
        if(!on()||v.id>=of.length||of[v.id]<0)return (v.id+1)%d.villages.size();
        int[] n=near[v.id];for(int i=0,k=(int)Math.floorMod(v.departure/400+v.id,(long)n.length);i<n.length;i++){int o=n[(k+i)%n.length];if(of[o]==of[v.id]||tie(of[v.id],of[o]).bond!=Bond.WAR)return o;}return -1;
    }
    @Override public void delivered(EconomyState d,EconomyState.Caravan c){if(!on())return;Realm a=of(c.origin),b=of(c.destination);if(a!=null&&b!=null&&a!=b)tie(a.id,b.id).trade++;}

    // ---- time ----
    @Override public void step(EconomyState d){
        if(!on())return;if(d.clock%20==0&&!armies.isEmpty())armies(d);if(d.clock%TURN==0)turn(d);
    }
    private void tell(String text,List<Integer> about){Entry e=new Entry(turn,text,about);chronicle.addLast(e);while(chronicle.size()>60)chronicle.removeFirst();if(outside!=null)outside.told(e);setDirty();}
    private void armies(EconomyState d){
        for(var it=armies.entrySet().iterator();it.hasNext();){
            var e=it.next();VillageRaids.Raid r=d.villageRaids.get(e.getKey());if(r!=null&&!r.finished())continue;it.remove();setDirty();if(r==null)continue;
            Realm by=realms.get(e.getValue()),to=of(r.village);if(to==null||to==by||tie(by.id,to.id).bond!=Bond.WAR)continue;
            if(r.status==VillageRaids.Status.DEFENDED){repelled++;tie(by.id,to.id).repelled++;continue;}
            of[r.village]=by.id;rest[r.village]=turn+3;conquests++;tell(Tr.of("%sが%sの村%sを奪いました。",by.name,to.name,r.village),List.of(by.id,to.id));
            if(villages(to)==0){to.capital=-1;fallen++;tell(Tr.of("%sは滅びました。",to.name),List.of(by.id,to.id));for(Realm o:realms)if(o!=to){Tie t=tie(o.id,to.id);if(t.bond!=Bond.PEACE){t.bond=Bond.PEACE;t.since=turn;}}}
            else if(to.capital==r.village){int best=-1;for(int i=0;i<of.length;i++)if(of[i]==to.id&&(best<0||d.villages.get(i).population>d.villages.get(best).population))best=i;to.capital=best;}
        }
    }
    private void turn(EconomyState d){
        turn++;if(outside!=null)outside.turn();setDirty();
        for(int i=0;i<of.length;i++)if(of[i]>=0){var v=d.villages.get(i);if(v.population<100&&v.stock[0]>0)v.population=Math.min(100,v.population+2);}
        int n=realms.size();double[] power=new double[n];double all=0;for(Realm r:realms){power[r.id]=power(d,r);all+=power[r.id];}
        int first=0;for(int i=1;i<n;i++)if(power[i]>power[first])first=i;boolean giant=balance!=IGNORE&&power[first]>all*.3;feared=giant?first:-1;
        int[][] border=new int[n][n];for(int v=0;v<near.length;v++)for(int o:near[v])if(of[v]!=of[o]){border[of[v]][of[o]]++;border[of[o]][of[v]]++;}
        for(int a=0;a<n;a++)for(int b=a+1;b<n;b++){
            Realm x=realms.get(a),y=realms.get(b);if(x.gone()||y.gone())continue;Tie t=ties[a][b];int goal=0;
            for(Realm r:List.of(x,y)){if(r.temper==Temper.WARLIKE)goal-=20;if(r.temper==Temper.TRADER)goal+=16;}if(border[a][b]>0)goal-=Math.min(28,10+border[a][b]/2);
            int more=(int)Math.round((goal-t.opinion)*.05)+Math.min(4,t.trade/6)+random(11)-5;t.trade=0;int foes=0;
            // Something happens between two realms now and then, and is not forgotten soon.
            if(random(100)<12){int luck=random(2);more+=luck==0?-25:20;if(x.owner!=null||y.owner!=null||border[a][b]>0)tell(Tr.of("%sと%s%s",x.name,y.name,luck==0?Tr.of("の間で、国境のもめごとがありました。"):Tr.of("が、互いの祭りに人を招きました。")),List.of(a,b));}
            for(Realm o:realms)if(o!=x&&o!=y&&!o.gone()){Bond p=tie(a,o.id).bond,q=tie(b,o.id).bond;if(p==Bond.WAR&&q==Bond.WAR)foes++;else if(p==Bond.WAR&&q==Bond.ALLIANCE||p==Bond.ALLIANCE&&q==Bond.WAR)more-=5;}
            more+=Math.min(2,foes)*6;if(giant)more+=a==first||b==first?balance==DISLIKE?-4:0:3;
            t.opinion=Math.clamp(t.opinion+more,-100,100);
        }
        // In an order which changes, so that no realm always decides first.
        List<int[]> pairs=new ArrayList<>();for(int a=0;a<n;a++)for(int b=a+1;b<n;b++)if(!realms.get(a).gone()&&!realms.get(b).gone())pairs.add(new int[]{a,b});
        for(int i=pairs.size()-1;i>0;i--){int k=random(i+1);var s=pairs.get(i);pairs.set(i,pairs.get(k));pairs.set(k,s);}
        for(int[] p:pairs)decide(realms.get(p[0]),realms.get(p[1]),ties[p[0]][p[1]],power,border[p[0]][p[1]]);
        for(Realm r:realms)if(!r.gone()&&r.owner==null)for(Realm o:with(r,Bond.WAR))march(d,r,o,power);
    }
    private void decide(Realm x,Realm y,Tie t,double[] power,int border){
        boolean player=x.owner!=null||y.owner!=null;
        switch(t.bond){
            case TRUCE->{if(turn-t.since>=TRUCE)set(t,Bond.PEACE);}
            case WAR->{
                int long_=turn-t.since;double weak=Math.min(power[x.id],power[y.id])/Math.max(.1,Math.max(power[x.id],power[y.id]));
                // Two whose lands do not touch any more have nothing to fight about.
                if(long_>=4&&(!player&&border==0||random(100)<8+long_*3+t.repelled*4+(weak<.25?-10:0)))peace(x,y);
            }
            case ALLIANCE->{if(t.opinion<BREAK){set(t,Bond.PEACE);broken++;tell(Tr.of("%sと%sの同盟が終わりました。",x.name,y.name),List.of(x.id,y.id));}}
            case PEACE->{
                // A player is asked, and asks, by hand.
                if(alliances&&!player&&t.opinion>=ALLY&&mayAlly(x,y)==null){ally(x,y);return;}
                if(t.opinion>HATE||border==0&&!player)return;
                Realm by=x.owner!=null?y:y.owner!=null?x:power[x.id]*(x.temper==Temper.WARLIKE?1.3:1)>=power[y.id]*(y.temper==Temper.WARLIKE?1.3:1)?x:y,to=by==x?y:x;if(by.owner!=null)return;
                double against=power[to.id];if(alliances&&calls)for(Realm o:with(to,Bond.ALLIANCE))against+=power[o.id]*.5;
                // Allies of the other side make one think twice.
                if(power[by.id]*(by.temper==Temper.WARLIKE?1.5:1.1)>=against&&with(by,Bond.WAR).size()<2)war(by,to);
            }
        }
    }
    private void set(Tie t,Bond b){t.bond=b;t.since=turn;t.repelled=0;setDirty();}
    /** Why these two cannot be allies, or null. */
    public String mayAlly(Realm x,Realm y){
        if(!alliances)return Tr.of("今は同盟を結べません");Tie t=tie(x.id,y.id);if(t.bond==Bond.WAR)return Tr.of("戦争中です");if(t.bond==Bond.ALLIANCE)return Tr.of("もう同盟しています");
        for(Realm r:List.of(x,y))if(with(r,Bond.ALLIANCE).size()>=ALLIES)return Tr.of("%sの同盟相手は、もう%sつあります",r.name,ALLIES);
        for(Realm o:with(x,Bond.ALLIANCE))if(tie(y.id,o.id).bond==Bond.WAR)return Tr.of("%sの同盟相手%sと%sが戦争中です",x.name,o.name,y.name);
        for(Realm o:with(y,Bond.ALLIANCE))if(tie(x.id,o.id).bond==Bond.WAR)return Tr.of("%sの同盟相手%sと%sが戦争中です",y.name,o.name,x.name);return null;
    }
    private void ally(Realm x,Realm y){set(tie(x.id,y.id),Bond.ALLIANCE);pacts++;tell(Tr.of("%sと%sが同盟を結びました。",x.name,y.name),List.of(x.id,y.id));}
    /** Set each turn: the realm all others fear, or -1. */
    private int feared=-1;private boolean united(Realm by){return balance==UNITE&&by.id==feared;}
    /** The attacked one calls its allies. Whoever does not come is an ally no more. */
    private void war(Realm by,Realm to){
        Tie t=tie(by.id,to.id);if(t.bond==Bond.ALLIANCE)broken++;set(t,Bond.WAR);t.opinion=Math.min(t.opinion,-60);wars++;tell(Tr.of("%sが%sに宣戦しました。",by.name,to.name),List.of(by.id,to.id));if(!calls)return;
        for(Realm o:with(to,Bond.ALLIANCE)){
            if(o==by)continue;Tie h=tie(o.id,by.id);if(o.owner!=null){tell(Tr.of("同盟相手の%sが、%sとの戦争で助けを求めています。",to.name,by.name),List.of(o.id));continue;}
            if(h.bond==Bond.WAR)continue;
            if(h.bond==Bond.ALLIANCE||h.bond==Bond.TRUCE||random(100)>=60+tie(o.id,to.id).opinion/2+(united(by)?40:0)){Tie u=tie(o.id,to.id);set(u,Bond.PEACE);u.opinion-=30;broken++;tell(Tr.of("%sは%sを助けず、同盟は終わりました。",o.name,to.name),List.of(o.id,to.id));continue;}
            set(h,Bond.WAR);h.opinion=Math.min(h.opinion,-50);tell(Tr.of("%sが%sを助けて、%sとの戦争に加わりました。",o.name,to.name,by.name),List.of(o.id,to.id,by.id));tie(o.id,to.id).opinion=Math.min(100,tie(o.id,to.id).opinion+10);
        }
    }
    private void peace(Realm x,Realm y){Tie t=tie(x.id,y.id);set(t,Bond.TRUCE);t.opinion=Math.max(t.opinion,-20);tell(Tr.of("%sと%sが休戦しました。",x.name,y.name),List.of(x.id,y.id));}
    /** Sends raids on villages at the front, the weakest first. */
    private void march(EconomyState d,Realm by,Realm to,double[] power){
        int strength=5+random(4)+(by.temper==Temper.WARLIKE?1:0)+(power[by.id]>power[to.id]*1.5?2:0);
        if(to.owner!=null){if(outside!=null)outside.attack(by,to,strength);return;}
        List<Integer> front=new ArrayList<>();for(int v=0;v<of.length;v++)if(of[v]==to.id&&rest[v]<=turn&&d.villageRaids.of(v)==null)for(int o:near[v])if(of[o]==by.id){front.add(v);break;}
        front.sort(java.util.Comparator.<Integer>comparingInt(v->d.villages.get(v).population+d.villages.get(v).tier*20).thenComparingInt(v->v));
        // Allies who fight on the same side defend the villages together.
        int help=0;for(Realm o:with(to,Bond.ALLIANCE))if(tie(o.id,by.id).bond==Bond.WAR)help++;
        for(int i=0;i<Math.min(front.size(),1+villages(by)/15);i++){var r=d.villageRaids.start(d,front.get(i),Math.min(20,strength));int more=Math.min(2,help)*50;r.defense+=more;r.initialDefense+=more;armies.put(r.id,by.id);}
    }

    // ---- players ----
    public String propose(Realm me,Realm to){
        String no=mayAlly(me,to);if(no!=null)return Tr.of("%s。",no);int o=tie(me.id,to.id).opinion;if(o<FRIENDLY)return Tr.of("%sに断られました。友好度が%sになると応じます (今 %s)。",to.name,FRIENDLY,o);ally(me,to);return null;
    }
    public String declare(Realm me,Realm to){
        Tie t=tie(me.id,to.id);if(t.bond==Bond.WAR)return Tr.of("もう戦争中です。");if(t.bond==Bond.TRUCE)return Tr.of("休戦中です。あと%s期は宣戦できません。",TRUCE-turn+t.since);
        for(Realm o:with(me,Bond.WAR))if(tie(to.id,o.id).bond==Bond.WAR&&t.bond==Bond.ALLIANCE)return Tr.of("同じ敵と戦っている同盟相手です。");
        for(Realm o:with(to,Bond.WAR))if(tie(me.id,o.id).bond==Bond.ALLIANCE){Tie u=tie(me.id,o.id);u.opinion=Math.min(100,u.opinion+20);}war(me,to);return null;
    }
    public String appease(Realm me,Realm to){
        Tie t=tie(me.id,to.id);if(t.bond==Bond.ALLIANCE){set(t,Bond.PEACE);t.opinion-=20;broken++;tell(Tr.of("%sが%sとの同盟をやめました。",me.name,to.name),List.of(me.id,to.id));return null;}
        if(t.bond!=Bond.WAR)return Tr.of("戦争中でも同盟中でもありません。");int need=3-Math.min(3,t.repelled);if(turn-t.since<need)return Tr.of("%sはまだ戦うつもりです。あと%s期待つか、襲撃を撃退すると応じます。",to.name,need-turn+t.since);peace(me,to);return null;
    }
    public void please(Realm me,Realm to,int n){Tie t=tie(me.id,to.id);t.opinion=Math.clamp(t.opinion+n,-100,100);setDirty();}
    /** A raid of this realm on a player's village was beaten off. */
    public void beaten(Realm by,Realm player){Tie t=tie(by.id,player.id);if(t.bond==Bond.WAR){t.repelled++;repelled++;setDirty();}}
    /** Allies who would come when a player's village is attacked. */
    public List<Realm> helpers(UUID player){Realm r=ofPlayer(player);return r==null?List.of():with(r,Bond.ALLIANCE);}

    // ---- saving ----
    public CompoundTag save(){
        CompoundTag n=new CompoundTag();n.putInt("schema",1);n.putLong("seed",seed);n.putBoolean("resting",resting);n.putIntArray("counts",new int[]{turn,wars,pacts,broken,conquests,repelled,fallen,alliances?1:0,calls?1:0,balance,feared});n.putIntArray("of",of.clone());n.putIntArray("rest",rest.clone());
        ListTag l=new ListTag();for(Realm r:realms){CompoundTag t=new CompoundTag();t.putString("name",r.name);t.putIntArray("data",new int[]{r.color,r.temper.ordinal(),r.capital});if(r.owner!=null)t.putString("owner",r.owner.toString());t.putDouble("power",r.power);l.add(t);}n.put("realms",l);
        ListTag k=new ListTag();for(int b=1;b<realms.size();b++)for(int a=0;a<b;a++){Tie t=ties[a][b];CompoundTag c=new CompoundTag();c.putIntArray("data",new int[]{t.opinion,t.bond.ordinal(),t.since,t.trade,t.repelled,t.gift});k.add(c);}n.put("ties",k);
        ListTag m=new ListTag();armies.forEach((i,r)->{CompoundTag c=new CompoundTag();c.putLong("raid",i);c.putInt("realm",r);m.add(c);});n.put("armies",m);
        ListTag q=new ListTag();sieges.forEach((v,x)->{CompoundTag c=new CompoundTag();c.putIntArray("data",new int[]{v,x[0],x[1]});q.add(c);});n.put("sieges",q);
        ListTag h=new ListTag();for(Entry e:chronicle){CompoundTag c=new CompoundTag();c.putInt("turn",e.turn);c.putString("text",e.text);c.putIntArray("about",e.about.stream().mapToInt(i->i).toArray());h.add(c);}n.put("chronicle",h);
        ListTag f=new ListTag();for(int[] x:near){CompoundTag c=new CompoundTag();c.putIntArray("n",x.clone());f.add(c);}n.put("near",f);return n;
    }
    public static Realms load(CompoundTag n){
        if(n.getIntOr("schema",1)!=1)throw new IllegalArgumentException("Unsupported realm schema");Realms s=new Realms();ListTag l=n.getListOrEmpty("realms");if(l.isEmpty())return s;
        s.seed=n.getLongOr("seed",1);s.resting=n.getBooleanOr("resting",false);int[] c=n.getIntArray("counts").orElseThrow();s.turn=c[0];s.wars=c[1];s.pacts=c[2];s.broken=c[3];s.conquests=c[4];s.repelled=c[5];s.fallen=c[6];s.alliances=c[7]!=0;s.calls=c[8]!=0;s.balance=c[9];s.feared=c[10];
        s.of=n.getIntArray("of").orElseThrow();s.rest=n.getIntArray("rest").orElseThrow();
        for(int i=0;i<l.size();i++){CompoundTag t=l.getCompound(i).orElseThrow();int[] d=t.getIntArray("data").orElseThrow();Realm r=new Realm(i,t.getStringOr("name",""),d[0],Temper.values()[d[1]],t.getString("owner").map(UUID::fromString).orElse(null));r.capital=d[2];r.power=t.getDoubleOr("power",0);s.realms.add(r);}
        ListTag k=n.getListOrEmpty("ties");int at=0;for(int b=1;b<l.size();b++)for(int a=0;a<b;a++){int[] d=k.getCompound(at++).orElseThrow().getIntArray("data").orElseThrow();Tie t=s.ties[a][b]=new Tie();t.opinion=d[0];t.bond=Bond.values()[d[1]];t.since=d[2];t.trade=d[3];t.repelled=d[4];t.gift=d[5];}
        for(var x:n.getListOrEmpty("armies"))s.armies.put(((CompoundTag)x).getLongOr("raid",0),((CompoundTag)x).getIntOr("realm",0));
        for(var x:n.getListOrEmpty("sieges")){int[] d=((CompoundTag)x).getIntArray("data").orElseThrow();s.sieges.put(d[0],new int[]{d[1],d[2]});}
        for(var x:n.getListOrEmpty("chronicle")){CompoundTag t=(CompoundTag)x;s.chronicle.add(new Entry(t.getIntOr("turn",0),t.getStringOr("text",""),Arrays.stream(t.getIntArray("about").orElse(new int[0])).boxed().toList()));}
        ListTag f=n.getListOrEmpty("near");s.near=new int[f.size()][];for(int i=0;i<f.size();i++)s.near[i]=f.getCompound(i).orElseThrow().getIntArray("n").orElse(new int[0]);
        for(int i:s.of)if(i<-1||i>=l.size())throw new IllegalArgumentException("Village of an unknown realm");return s;
    }
    /** Raids of realms under way. */
    public int marching(){return armies.size();}
    /** Used by tests. */
    public void check(EconomyState d){
        for(Realm r:realms){if(r.owner==null&&!r.gone()&&(of[r.capital]!=r.id))throw new IllegalStateException("Capital lost: "+r.name);if(r.owner==null&&r.gone()!=(villages(r)==0))throw new IllegalStateException("Ghost realm: "+r.name);
            if(r.gone()&&(!with(r,Bond.WAR).isEmpty()||!with(r,Bond.ALLIANCE).isEmpty()))throw new IllegalStateException("Ties of a fallen realm");if(with(r,Bond.ALLIANCE).size()>ALLIES)throw new IllegalStateException("Too many allies");}
        if(!alliances&&pacts>0)throw new IllegalStateException("Alliance in a world without");d.assertConservation();
    }
}
