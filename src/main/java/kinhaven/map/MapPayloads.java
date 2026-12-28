package kinhaven.map;

import kinhaven.Tr;
import io.netty.handler.codec.DecoderException;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** What the client asks for and what it is told. Nothing received here is trusted before {@link MapService} has checked it. */
public final class MapPayloads {
    private MapPayloads(){}
    /** Village of the remote ledger, test village of the ledger with real houses, village with a core. */
    public static final int NONE=-1,REMOTE=0,DEMO=1,CORE=2;
    private static <T extends CustomPacketPayload> CustomPacketPayload.Type<T> type(String path){return new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("kinhaven",path));}

    /** Client to server: the visible range, the selected village and whether single caravans are shown, or that the map was closed. Fixed size. */
    public record View(boolean open,int minX,int minZ,int maxX,int maxZ,int kind,int id,boolean trips) implements CustomPacketPayload {
        public static final Type<View> TYPE=MapPayloads.type("map_view");
        public static final StreamCodec<FriendlyByteBuf,View> CODEC=StreamCodec.ofMember(View::write,View::new);
        public static final View CLOSED=new View(false,0,0,0,0,NONE,0,false);
        private View(FriendlyByteBuf b){this(b.readBoolean(),b.readInt(),b.readInt(),b.readInt(),b.readInt(),b.readByte(),b.readInt(),b.readBoolean());}
        private void write(FriendlyByteBuf b){b.writeBoolean(open);b.writeInt(minX);b.writeInt(minZ);b.writeInt(maxX);b.writeInt(maxZ);b.writeByte(kind);b.writeInt(id);b.writeBoolean(trips);}
        @Override public Type<View> type(){return TYPE;}
        boolean contains(int x,int z){return x>=minX&&x<=maxX&&z>=minZ&&z<=maxZ;}
    }
    /** Where the caravans of a village go next. {@code to} is -1 without a destination, {@code set} is true for a route somebody has set. */
    public record Route(int to,int x,int z,boolean set){public static final Route NONE=new Route(-1,0,0,false);}
    /** One village on the map. Values which the player may not know are -1. {@code gone} takes the village off the map. */
    public record Mark(int kind,int id,int x,int y,int z,int culture,int tier,int population,boolean raided,boolean mine,boolean gone,String owner,Route route){
        private Mark(FriendlyByteBuf b){this(b.readByte(),b.readVarInt(),b.readInt(),b.readInt(),b.readInt(),b.readByte(),b.readByte(),b.readInt(),b.readBoolean(),b.readBoolean(),b.readBoolean(),b.readUtf(Tr.MOST),b.readBoolean()?new Route(b.readVarInt(),b.readInt(),b.readInt(),b.readBoolean()):Route.NONE);}
        private void write(FriendlyByteBuf b){b.writeByte(kind);b.writeVarInt(id);b.writeInt(x);b.writeInt(y);b.writeInt(z);b.writeByte(culture);b.writeByte(tier);b.writeInt(population);b.writeBoolean(raided);b.writeBoolean(mine);b.writeBoolean(gone);b.writeUtf(owner,Tr.MOST);b.writeBoolean(route.to>=0);if(route.to>=0){b.writeVarInt(route.to);b.writeInt(route.x);b.writeInt(route.z);b.writeBoolean(route.set);}}
    }
    public record Marks(List<Mark> list) implements CustomPacketPayload {
        public static final Type<Marks> TYPE=MapPayloads.type("map_marks");
        public static final StreamCodec<FriendlyByteBuf,Marks> CODEC=StreamCodec.ofMember(Marks::write,b->new Marks(MapPayloads.read(b,MapRules.MARKS_PER_PACKET,Mark::new)));
        private void write(FriendlyByteBuf b){b.writeVarInt(list.size());for(Mark m:list)m.write(b);}
        @Override public Type<Marks> type(){return TYPE;}
    }
    /** A caravan on its way, told once. Where it is follows from the clock of the ledger. */
    public record Trip(long id,int from,int to,int x0,int z0,int x1,int z1,long start,int travel){
        private Trip(FriendlyByteBuf b){this(b.readVarLong(),b.readVarInt(),b.readVarInt(),b.readInt(),b.readInt(),b.readInt(),b.readInt(),b.readVarLong(),b.readVarInt());}
        private void write(FriendlyByteBuf b){b.writeVarLong(id);b.writeVarInt(from);b.writeVarInt(to);b.writeInt(x0);b.writeInt(z0);b.writeInt(x1);b.writeInt(z1);b.writeVarLong(start);b.writeVarInt(travel);}
        public long arrival(){return start+travel;}
        /** Part of the way done at this time, 0 to 1. */
        public double part(double clock){return Math.clamp((clock-start)/Math.max(1,travel),0,1);}
    }
    public record Trips(List<Trip> list) implements CustomPacketPayload {
        public static final Type<Trips> TYPE=MapPayloads.type("map_trips");
        public static final StreamCodec<FriendlyByteBuf,Trips> CODEC=StreamCodec.ofMember(Trips::write,b->new Trips(MapPayloads.read(b,MapRules.TRIPS_PER_PACKET,Trip::new)));
        private void write(FriendlyByteBuf b){b.writeVarInt(list.size());for(Trip t:list)t.write(b);}
        @Override public Type<Trips> type(){return TYPE;}
    }
    /** Once on joining: a number which tells two worlds at the same address apart, and from which the seed cannot be worked out. Until 26.3 the game itself sent it. */
    public record World(long id) implements CustomPacketPayload {
        public static final Type<World> TYPE=MapPayloads.type("map_world");
        public static final StreamCodec<FriendlyByteBuf,World> CODEC=StreamCodec.ofMember((w,b)->b.writeLong(w.id),b->new World(b.readLong()));
        @Override public Type<World> type(){return TYPE;}
    }
    /** The clock of the ledger, once per second. It stands still while the ledger does. */
    public record Clock(long clock,boolean running) implements CustomPacketPayload {
        public static final Type<Clock> TYPE=MapPayloads.type("map_clock");
        public static final StreamCodec<FriendlyByteBuf,Clock> CODEC=StreamCodec.ofMember(Clock::write,b->new Clock(b.readVarLong(),b.readBoolean()));
        private void write(FriendlyByteBuf b){b.writeVarLong(clock);b.writeBoolean(running);}
        @Override public Type<Clock> type(){return TYPE;}
    }
    /** Raid on a remote village, raid on a village with a core, attack on a caravan. */
    public static final int RAID=0,CORE_RAID=1,AMBUSH=2;
    /** How a raid on a remote village or an attack on a caravan ended. For villages with a core it is the number of the {@code Raid.Result}. */
    public static final int DEFENDED=0,SACKED=1;
    /** Something that happened. {@code ended} is -1 while it goes on. Times are those of the world, not of the ledger. {@code to} is the destination of a caravan. */
    public record Event(int type,long key,long seq,int village,int to,int x,int z,long began,long ended,int result,int dead,long lost,int broken){
        private Event(FriendlyByteBuf b){this(b.readByte(),b.readLong(),b.readVarLong(),b.readVarInt(),b.readInt(),b.readInt(),b.readInt(),b.readLong(),b.readLong(),b.readByte(),b.readVarInt(),b.readVarLong(),b.readVarInt());}
        private void write(FriendlyByteBuf b){b.writeByte(type);b.writeLong(key);b.writeVarLong(seq);b.writeVarInt(village);b.writeInt(to);b.writeInt(x);b.writeInt(z);b.writeLong(began);b.writeLong(ended);b.writeByte(result);b.writeVarInt(dead);b.writeVarLong(lost);b.writeVarInt(broken);}
    }
    public record Events(List<Event> list) implements CustomPacketPayload {
        public static final Type<Events> TYPE=MapPayloads.type("map_events");
        public static final StreamCodec<FriendlyByteBuf,Events> CODEC=StreamCodec.ofMember(Events::write,b->new Events(MapPayloads.read(b,MapRules.MARKS_PER_PACKET,Event::new)));
        private void write(FriendlyByteBuf b){b.writeVarInt(list.size());for(Event e:list)e.write(b);}
        @Override public Type<Events> type(){return TYPE;}
    }
    /** Raids on remote villages since the last message, for everybody. {@code village} is -1 unless it was exactly one. */
    public record News(int began,int defended,int sacked,int village,int x,int z,int dead) implements CustomPacketPayload {
        public static final Type<News> TYPE=MapPayloads.type("map_news");
        public static final StreamCodec<FriendlyByteBuf,News> CODEC=StreamCodec.ofMember(News::write,b->new News(b.readVarInt(),b.readVarInt(),b.readVarInt(),b.readInt(),b.readInt(),b.readInt(),b.readVarInt()));
        private void write(FriendlyByteBuf b){b.writeVarInt(began);b.writeVarInt(defended);b.writeVarInt(sacked);b.writeInt(village);b.writeInt(x);b.writeInt(z);b.writeVarInt(dead);}
        @Override public Type<News> type(){return TYPE;}
    }
    /** Client to server: do this ({@code what}) at this village. {@code to} is the destination of a route, {@code raid} the raid which was seen. Who asks is known from the connection. */
    public static final int ROUTE=0,INTERVENE=1,WITHDRAW=2;
    public record Order(int what,int village,int to,long raid) implements CustomPacketPayload {
        public static final Type<Order> TYPE=MapPayloads.type("map_order");
        public static final StreamCodec<FriendlyByteBuf,Order> CODEC=StreamCodec.ofMember(Order::write,b->new Order(b.readByte(),b.readInt(),b.readInt(),b.readLong()));
        private void write(FriendlyByteBuf b){b.writeByte(what);b.writeInt(village);b.writeInt(to);b.writeLong(raid);}
        @Override public Type<Order> type(){return TYPE;}
    }
    /** What became of an order. */
    public record Answer(boolean done,String text) implements CustomPacketPayload {
        public static final Type<Answer> TYPE=MapPayloads.type("map_answer");
        public static final StreamCodec<FriendlyByteBuf,Answer> CODEC=StreamCodec.ofMember(Answer::write,b->new Answer(b.readBoolean(),b.readUtf(Tr.MOST)));
        private void write(FriendlyByteBuf b){b.writeBoolean(done);b.writeUtf(text,Tr.MOST);}
        @Override public Type<Answer> type(){return TYPE;}
    }
    /** Client to server: the tiles of rough land in view, or that they are no longer wanted. {@code fresh} when the client has none left. */
    public record Land(boolean open,boolean fresh,int level,int minX,int minZ,int maxX,int maxZ) implements CustomPacketPayload {
        public static final Type<Land> TYPE=MapPayloads.type("map_land");
        public static final StreamCodec<FriendlyByteBuf,Land> CODEC=StreamCodec.ofMember(Land::write,b->new Land(b.readBoolean(),b.readBoolean(),b.readByte(),b.readInt(),b.readInt(),b.readInt(),b.readInt()));
        public static final Land CLOSED=new Land(false,false,0,0,0,0,0);
        private void write(FriendlyByteBuf b){b.writeBoolean(open);b.writeBoolean(fresh);b.writeByte(level);b.writeInt(minX);b.writeInt(minZ);b.writeInt(maxX);b.writeInt(maxZ);}
        @Override public Type<Land> type(){return TYPE;}
    }
    /** One tile, packed; see {@link MapRegion}. {@code level} is -1 when this world has none. */
    public record LandTile(int level,int x,int z,byte[] packed) implements CustomPacketPayload {
        public static final Type<LandTile> TYPE=MapPayloads.type("map_land_tile");
        public static final StreamCodec<FriendlyByteBuf,LandTile> CODEC=StreamCodec.ofMember(LandTile::write,b->new LandTile(b.readByte(),b.readInt(),b.readInt(),b.readByteArray(8192)));
        private void write(FriendlyByteBuf b){b.writeByte(level);b.writeInt(x);b.writeInt(z);b.writeByteArray(packed);}
        @Override public Type<LandTile> type(){return TYPE;}
    }
    public record Stack(String item,long count){}
    /**
     * The selected village. Ledger villages have five numbers in {@code stock}; core villages have real items in {@code items}.
     * {@code allowed} is false when the player may not see inside. Without a raid {@code attackFull} is 0.
     * {@code raid} is the number of the raid on a remote village or 0, {@code fought} whether it is fought in the world, {@code orders} whether the player may give orders.
     */
    public record Detail(int kind,int id,boolean allowed,List<Long> stock,int tradeTo,int attack,int attackFull,int defense,int defenseFull,int kinds,long total,List<Stack> items,long raid,boolean fought,boolean orders) implements CustomPacketPayload {
        public static final Type<Detail> TYPE=MapPayloads.type("map_detail");
        public static final StreamCodec<FriendlyByteBuf,Detail> CODEC=StreamCodec.ofMember(Detail::write,Detail::new);
        private Detail(FriendlyByteBuf b){this(b.readByte(),b.readVarInt(),b.readBoolean(),MapPayloads.read(b,5,FriendlyByteBuf::readVarLong),b.readInt(),b.readVarInt(),b.readVarInt(),b.readVarInt(),b.readVarInt(),b.readVarInt(),b.readVarLong(),MapPayloads.read(b,MapRules.MAX_STACKS,x->new Stack(x.readUtf(Tr.MOST),x.readVarLong())),b.readVarLong(),b.readBoolean(),b.readBoolean());}
        private void write(FriendlyByteBuf b){
            b.writeByte(kind);b.writeVarInt(id);b.writeBoolean(allowed);b.writeVarInt(stock.size());stock.forEach(b::writeVarLong);b.writeInt(tradeTo);
            b.writeVarInt(attack);b.writeVarInt(attackFull);b.writeVarInt(defense);b.writeVarInt(defenseFull);b.writeVarInt(kinds);b.writeVarLong(total);
            b.writeVarInt(items.size());for(Stack s:items){b.writeUtf(s.item,Tr.MOST);b.writeVarLong(s.count);}b.writeVarLong(raid);b.writeBoolean(fought);b.writeBoolean(orders);
        }
        @Override public Type<Detail> type(){return TYPE;}
    }
    private static <T> List<T> read(FriendlyByteBuf b,int most,java.util.function.Function<FriendlyByteBuf,T> one){
        int n=b.readVarInt();if(n<0||n>most)throw new DecoderException("Too many map values: "+n);
        List<T> out=new ArrayList<>(n);for(int i=0;i<n;i++)out.add(one.apply(b));return out;
    }
}
