package kinhaven;

import kinhaven.core.CoreVillage;
import kinhaven.desk.DeskPayloads.Word;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

/** What has happened in each village, kept for its screen instead of the chat. */
public final class News extends SavedData {
    /** So many are kept for one village, and so many are shown. */
    private static final int KEPT=120,SHOWN=80,DAY=24000;
    private record Entry(long number,long time,String text){}
    private final Map<Integer,ArrayDeque<Entry>> all=new HashMap<>();
    /** The last one which a player has read, by village and player. */
    private final Map<String,Long> read=new HashMap<>();private final Set<UUID> chat=new HashSet<>();private long last;
    public static final SavedDataType<News> TYPE=new SavedDataType<>(Identifier.fromNamespaceAndPath("kinhaven","core_news"),News::new,CompoundTag.CODEC.xmap(News::load,News::save),null);
    public static News get(ServerLevel l){return l.getServer().overworld().getDataStorage().computeIfAbsent(TYPE);}

    /** Written down only. */
    public static void add(ServerLevel l,CoreVillage v,String text){
        News n=get(l);var q=n.all.computeIfAbsent(v.id,k->new ArrayDeque<>());q.addFirst(new Entry(++n.last,l.getServer().overworld().getOverworldClockTime(),text));while(q.size()>KEPT)q.removeLast();n.setDirty();
    }
    /** Written down, and said to those who want to hear it at once. */
    public static void tell(ServerLevel l,CoreVillage v,String text){
        add(l,v,text);News n=get(l);if(!n.chat.isEmpty())for(var p:l.getServer().getPlayerList().getPlayers())if(v.may(p.getUUID())&&n.chat.contains(p.getUUID()))p.sendSystemMessage(Tr.text(Tr.of("コア村 #%s: %s",v.id,text)));
    }
    private static String key(int village,UUID who){return village+" "+who;}
    void read(int village,UUID who){var q=all.get(village);if(q==null||q.isEmpty())return;Long was=read.put(key(village,who),q.getFirst().number);if(was==null||was!=q.getFirst().number)setDirty();}
    void chat(UUID who,boolean yes){if(yes?chat.add(who):chat.remove(who))setDirty();}
    boolean chats(UUID who){return chat.contains(who);}
    int fresh(int village,UUID who){long seen=read.getOrDefault(key(village,who),0L);var q=all.get(village);return q==null?0:(int)q.stream().filter(e->e.number>seen).count();}
    /** The latest first. */
    List<Word> of(ServerLevel l,int village,UUID who){
        long seen=read.getOrDefault(key(village,who),0L),today=Math.floorDiv(l.getOverworldClockTime(),(long)DAY);var q=all.get(village);if(q==null)return List.of();
        return q.stream().limit(SHOWN).map(e->new Word((int)Math.max(0,today-Math.floorDiv(e.time,(long)DAY)),e.number>seen,e.text)).toList();
    }

    private CompoundTag save(){
        CompoundTag n=new CompoundTag();n.putLong("last",last);ListTag l=new ListTag();all.forEach((v,q)->{CompoundTag c=new CompoundTag();c.putInt("village",v);ListTag words=new ListTag();for(Entry e:q){CompoundTag w=new CompoundTag();w.putLong("number",e.number);w.putLong("time",e.time);w.putString("text",e.text);words.add(w);}c.put("news",words);l.add(c);});n.put("villages",l);
        CompoundTag r=new CompoundTag();read.forEach(r::putLong);n.put("read",r);CompoundTag c=new CompoundTag();for(UUID u:chat)c.putBoolean(u.toString(),true);n.put("chat",c);return n;
    }
    private static News load(CompoundTag n){
        News s=new News();s.last=n.getLongOr("last",0);for(var x:n.getListOrEmpty("villages")){CompoundTag c=(CompoundTag)x;var q=new ArrayDeque<Entry>();for(var y:c.getListOrEmpty("news")){CompoundTag w=(CompoundTag)y;q.addLast(new Entry(w.getLongOr("number",0),w.getLongOr("time",0),w.getStringOr("text","")));}s.all.put(c.getIntOr("village",0),q);}
        CompoundTag r=n.getCompoundOrEmpty("read");for(String k:new ArrayList<>(r.keySet()))s.read.put(k,r.getLongOr(k,0));for(String k:n.getCompoundOrEmpty("chat").keySet())s.chat.add(UUID.fromString(k));return s;
    }
}
