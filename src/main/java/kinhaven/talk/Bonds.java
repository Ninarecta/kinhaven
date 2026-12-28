package kinhaven.talk;

import kinhaven.Tr;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

/** How well residents know players. In a file of its own: a version of this mod which does not know it leaves it alone. */
public final class Bonds extends SavedData {
    public static final int MOST=100,FRIEND=30,CLOSE=60,CHATS=3;
    static final class Bond {int points,chats;long day=-1;boolean greeted,gift;}
    private record Pair(UUID resident,UUID player){}
    private final Map<Pair,Bond> bonds=new HashMap<>();
    public static final SavedDataType<Bonds> TYPE=new SavedDataType<>(Identifier.fromNamespaceAndPath("kinhaven","core_bonds"),Bonds::new,CompoundTag.CODEC.xmap(Bonds::load,Bonds::save),null);
    public static Bonds get(ServerLevel l){return l.getServer().overworld().getDataStorage().computeIfAbsent(TYPE);}
    /** Null for two who never spoke. */
    private Bond today(UUID resident,UUID player,long day){Bond b=bonds.computeIfAbsent(new Pair(resident,player),k->new Bond());if(b.day!=day){b.day=day;b.chats=0;b.greeted=b.gift=false;}return b;}
    private void add(Bond b,int n){b.points=Math.clamp(b.points+n,0,MOST);setDirty();}
    public int points(UUID resident,UUID player){Bond b=bonds.get(new Pair(resident,player));return b==null?0:b.points;}
    void greet(UUID r,UUID p,long day){Bond b=today(r,p,day);if(!b.greeted){b.greeted=true;add(b,1);}}
    /** True when they came closer by it. */
    boolean chat(UUID r,UUID p,long day){Bond b=today(r,p,day);if(b.chats>=CHATS)return false;b.chats++;add(b,2);return true;}
    boolean mayGive(UUID r,UUID p,long day){return !today(r,p,day).gift;}
    void give(UUID r,UUID p,long day,boolean loved){Bond b=today(r,p,day);b.gift=true;add(b,loved?10:5);}
    void forget(UUID resident){if(bonds.keySet().removeIf(k->k.resident.equals(resident)))setDirty();}
    public static String level(int points){return points>=CLOSE?Tr.of("親友"):points>=FRIEND?Tr.of("友だち"):points>=10?Tr.of("顔見知り"):Tr.of("知り合ったばかり");}
    public CompoundTag save(){
        CompoundTag n=new CompoundTag();n.putInt("schema",1);ListTag l=new ListTag();
        bonds.forEach((k,b)->{if(b.points==0)return;CompoundTag t=new CompoundTag();t.putString("resident",k.resident.toString());t.putString("player",k.player.toString());t.putLongArray("data",new long[]{b.points,b.day,b.chats,b.greeted?1:0,b.gift?1:0});l.add(t);});
        n.put("bonds",l);return n;
    }
    public static Bonds load(CompoundTag n){
        Bonds s=new Bonds();ListTag l=n.getListOrEmpty("bonds");
        for(int i=0;i<l.size();i++){CompoundTag t=l.getCompound(i).orElseThrow();long[] d=t.getLongArray("data").orElseThrow();Bond b=new Bond();b.points=Math.clamp((int)d[0],0,MOST);b.day=d[1];b.chats=(int)d[2];b.greeted=d[3]!=0;b.gift=d[4]!=0;s.bonds.put(new Pair(UUID.fromString(t.getString("resident").orElseThrow()),UUID.fromString(t.getString("player").orElseThrow())),b);}
        return s;
    }
}
