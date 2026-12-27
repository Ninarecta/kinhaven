package kinhaven.map.client;

import kinhaven.map.MapPayloads;
import kinhaven.map.MapPayloads.Detail;
import kinhaven.map.MapPayloads.Event;
import kinhaven.map.MapPayloads.Mark;
import kinhaven.map.MapPayloads.Trip;
import kinhaven.map.MapPayloads.View;
import kinhaven.map.MapRules;
import java.util.Collection;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** What the server has told since the map was opened. */
public final class MapData {
    /** A square takes the culture of its remote village, or of the one with the lowest number. */
    public record Square(int x,int z,int culture){}
    private final Map<Long,Mark> marks=new TreeMap<>();
    private Map<Long,Square> squares;
    private Detail detail;
    private final Map<Long,Trip> trips=new HashMap<>();
    /** The clock of the ledger when it was last told, and the ticks since. The estimate waits when nothing more is heard. */
    private long clock;private boolean running;private int since;private static final int AHEAD=40;
    /** For each type the newest first. */
    private final List<List<Event>> events=List.of(new ArrayList<>(),new ArrayList<>(),new ArrayList<>());private static final int KEPT=256;
    private static long key(int kind,int id){return (long)kind<<32|id;}
    /** Changes with every village and every caravan which comes or goes. */
    private long version;public long version(){return version;}
    public void clear(){version++;marks.clear();squares=null;detail=null;trips.clear();events.forEach(List::clear);running=false;since=0;}
    public void accept(MapPayloads.Marks news){version++;for(Mark m:news.list())if(m.gone())marks.remove(key(m.kind(),m.id()));else marks.put(key(m.kind(),m.id()),m);squares=null;}
    public void accept(Detail d){detail=d;}
    public void accept(MapPayloads.Trips news){version++;for(Trip t:news.list())trips.put(t.id(),t);}
    public void accept(MapPayloads.Events news){
        for(int type=0;type<events.size();type++){
            int t=type;List<Event> fresh=news.list().stream().filter(e->e.type()==t).toList(),l=events.get(t);if(fresh.isEmpty())continue;
            Map<Long,Event> by=new HashMap<>();for(Event e:l)by.put(e.key(),e);for(Event e:fresh)by.put(e.key(),e);
            l.clear();l.addAll(by.values());l.sort(Comparator.comparingLong(Event::seq).reversed());if(l.size()>KEPT)l.subList(KEPT,l.size()).clear();
        }
    }
    /** Raids of both kinds, or attacks on caravans, the newest first. */
    public List<Event> events(boolean caravans){
        if(caravans)return events.get(MapPayloads.AMBUSH);
        List<Event> l=new ArrayList<>(events.get(MapPayloads.RAID));l.addAll(events.get(MapPayloads.CORE_RAID));l.sort(Comparator.comparingLong(Event::seq).reversed());return l;
    }
    public void accept(MapPayloads.Clock c){clock=c.clock();running=c.running();since=0;}
    /** Once per tick in which the game goes on. */
    public void tick(){if(running&&since<AHEAD)since++;if(!trips.isEmpty()){double now=clock(0);trips.values().removeIf(t->t.arrival()<=now);}}
    public double clock(double partial){return running?clock+Math.min(since+partial,AHEAD):clock;}
    public Collection<Trip> trips(){return trips.values();}
    public Collection<Mark> marks(){return marks.values();}
    public Mark mark(int kind,int id){return kind<0?null:marks.get(key(kind,id));}
    /** The details of this village, or null while they have not arrived. */
    public Detail detail(int kind,int id){return detail!=null&&detail.kind()==kind&&detail.id()==id?detail:null;}
    public Collection<Square> squares(){
        if(squares==null){
            squares=new HashMap<>();
            for(Mark m:marks.values())if(m.kind()==MapPayloads.REMOTE){int x=MapRules.cell(m.x()),z=MapRules.cell(m.z());squares.putIfAbsent((long)x<<32|z&0xffffffffL,new Square(x,z,m.culture()));}
        }
        return squares.values();
    }
    /** The visible range, widened to full squares: a square is coloured even if its village is just outside, and small moves ask nothing new. */
    public static View view(MapCamera c,int width,int height,int kind,int id,boolean trips){
        int s=MapRules.CELL;return new View(true,floor(c.worldX(0),s),floor(c.worldZ(0),s),floor(c.worldX(width),s)+s-1,floor(c.worldZ(height),s)+s-1,kind,id,trips&&c.scale<=MapRules.TRIP_SCALE);
    }
    private static int floor(double d,int s){return (int)Math.floor(d/s)*s;}
}
