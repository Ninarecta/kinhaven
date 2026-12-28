package kinhaven.desk;

import kinhaven.Tr;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Function;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** What the screen of a village shows, and what may be asked for there. */
public final class DeskPayloads {
    private DeskPayloads(){}
    /** OPEN comes from the key: it shows the village where the player is. MINE and WOOD are told apart by {@code wood}. */
    public static final int LOOK=0,OPEN=1,CALL=2,BUILD=3,PLACE=4,SET=5,PAUSE=6,REMOVE=7,SHOW=8,/** {@code set}: the ordinal of the task for {@code who}. */ ROLE=9,/** {@code set}: all rules of growth, in the order of {@link kinhaven.build.Works}. */ RULES=10,/** {@code set}: what about the building which is planned. */ DECIDE=11,/** {@code set}: the kind of building. */ ORDER=12,/** The place of the planned building, or where buildings may stand. */ SHOW_PLAN=13,CLEAR_AREA=14,/** {@code set}: the house of the player, as in the rules. */ FORGET=15,/** {@code set}: the number of the item which the building lacks. */ BUY=16,/** More trees and stone for the building, or not. */ DIG=17,/** Uses the blueprint of a hall near the player. */ HALL=18,/** The next stage of the village. */ STAGE=19,/** {@code set}: what to find out, and 1 to pay with coins. */ STUDY=20,PAUSE_STUDY=21,/** {@code set}: the kind of building to make better, and a place; without one it is that of the player. */ BETTER=22,/** The same tasks, but for those who are good at them. */ SUIT=23,/** {@code who}: a player, {@code set}: 1 to let it change the village. Only for the owner. */ HELP=24,/** {@code set}: a task, and 1 or -1. */ CREW=25,/** {@code who}: a resident, {@code set}: 1 to keep its task. */ FIX=26,/** Two people come from the first village of the owner. */ MOVE=27,/** The emeralds in the hand of the player become coins. */ GEMS=28,/** {@code set}: the lowest and the highest corner of a building in the picture, whose edge lights up. */ LIGHT=29,/** The player has read the news. */ READ=30,/** {@code set}: 1 to have the news of all villages in the chat too. */ CHAT=31;
    /** {@code set}: width and depth of a pit, or the reach of a wood and nothing; the goal; 1 for all ores. */
    /** {@code seen}: what the player saw before pressing, or {@code ANY}. When somebody else was faster, nothing happens. */
    public record Ask(int what,int village,boolean wood,int[] set,UUID who,int seen) implements CustomPacketPayload {
        public static final int ANY=Integer.MIN_VALUE;
        public Ask(int what,int village,boolean wood,int[] set){this(what,village,wood,set,NOBODY);}
        public Ask(int what,int village,boolean wood,int[] set,UUID who){this(what,village,wood,set,who,ANY);}
        private static final UUID NOBODY=new UUID(0,0);
        public static final Type<Ask> TYPE=new Type<>(Identifier.fromNamespaceAndPath("kinhaven","desk_ask"));
        public static final StreamCodec<FriendlyByteBuf,Ask> CODEC=StreamCodec.ofMember((a,b)->{b.writeByte(a.what);b.writeInt(a.village);b.writeBoolean(a.wood);b.writeVarIntArray(a.set);b.writeUUID(a.who);b.writeInt(a.seen);},b->new Ask(b.readByte(),b.readInt(),b.readBoolean(),b.readVarIntArray(64),b.readUUID(),b.readInt()));
        @Override public Type<Ask> type(){return TYPE;}
    }
    /** {@code race}: its kind, or -1 while it is not loaded. {@code comfort}: one bit each for room, light and nice things. {@code treat}: had something it likes. {@code vigor}: how much faster than usual it does its task. {@code tool}: the item it holds, or nothing. {@code left}: hundredths of it which are not worn off. */
    public record Person(UUID id,int role,String tool,int left,String name,String doing,int farming,int fullness,boolean child,int race,int comfort,boolean treat,int vigor,boolean fixed,/** What a guard wears and carries, in words. */ String gear){
        private Person(FriendlyByteBuf b){this(b.readUUID(),b.readByte(),b.readUtf(Tr.MOST),b.readByte(),b.readUtf(Tr.MOST),b.readUtf(Tr.MOST),b.readInt(),b.readInt(),b.readBoolean(),b.readByte(),b.readByte(),b.readBoolean(),b.readVarInt(),b.readBoolean(),b.readUtf(Tr.MOST));}
        private void write(FriendlyByteBuf b){b.writeUUID(id);b.writeByte(role);b.writeUtf(tool,Tr.MOST);b.writeByte(left);b.writeUtf(name,Tr.MOST);b.writeUtf(doing,Tr.MOST);b.writeInt(farming);b.writeInt(fullness);b.writeBoolean(child);b.writeByte(race);b.writeByte(comfort);b.writeBoolean(treat);b.writeVarInt(vigor);b.writeBoolean(fixed);b.writeUtf(gear,Tr.MOST);}
    }
    public record Stock(String item,int count){
        private Stock(FriendlyByteBuf b){this(b.readUtf(Tr.MOST),b.readInt());}
        private void write(FriendlyByteBuf b){b.writeUtf(item,Tr.MOST);b.writeInt(count);}
    }
    public record Place(boolean wood,int x,int y,int z,int[] set,int wx,int wz,boolean paused,boolean finished,boolean begun,String text){
        private Place(FriendlyByteBuf b){this(b.readBoolean(),b.readInt(),b.readInt(),b.readInt(),b.readVarIntArray(4),b.readVarInt(),b.readVarInt(),b.readBoolean(),b.readBoolean(),b.readBoolean(),b.readUtf(Tr.MOST));}
        private void write(FriendlyByteBuf b){b.writeBoolean(wood);b.writeInt(x);b.writeInt(y);b.writeInt(z);b.writeVarIntArray(set);b.writeVarInt(wx);b.writeVarInt(wz);b.writeBoolean(paused);b.writeBoolean(finished);b.writeBoolean(begun);b.writeUtf(text,Tr.MOST);}
    }
    public record Remote(int id,int x,int z,int far){
        private Remote(FriendlyByteBuf b){this(b.readInt(),b.readInt(),b.readInt(),b.readInt());}
        private void write(FriendlyByteBuf b){b.writeInt(id);b.writeInt(x);b.writeInt(z);b.writeInt(far);}
    }
    /** A house which the owner has built and kept. {@code style}: its number among the shapes of houses. */
    public record House(int style,String name){
        private House(FriendlyByteBuf b){this(b.readInt(),b.readUtf(Tr.MOST));}
        private void write(FriendlyByteBuf b){b.writeInt(style);b.writeUtf(name,Tr.MOST);}
    }
    /** Material of the building which is planned: how much in all, how much is lacking, and how much of that caravans are bringing. {@code price}: of one, or 0 where nobody sells it. {@code made}: the mason can make it. */
    public record Need(String item,int need,int lack,int coming,int price,boolean made){
        private Need(FriendlyByteBuf b){this(b.readUtf(Tr.MOST),b.readVarInt(),b.readVarInt(),b.readVarInt(),b.readVarInt(),b.readBoolean());}
        private void write(FriendlyByteBuf b){b.writeUtf(item,Tr.MOST);b.writeVarInt(need);b.writeVarInt(lack);b.writeVarInt(coming);b.writeVarInt(price);b.writeBoolean(made);}
    }
    /** {@code stage}: 0 nothing is planned, 1 it waits for the owner, 2 it is allowed, 3 it is being built. {@code area}: buildings are kept to a marked area. */
    public record Growth(int[] rules,int stage,boolean area,String text,int[] built,List<House> houses,List<Need> needs,boolean dig,int plan){
        public static final Growth NONE=new Growth(new int[0],0,false,"",new int[4],List.of(),List.of(),false,0);
        private Growth(FriendlyByteBuf b){this(b.readVarIntArray(32),b.readByte(),b.readBoolean(),b.readUtf(Tr.MOST),b.readVarIntArray(8),State.get(b,House::new),State.get(b,Need::new),b.readBoolean(),b.readInt());}
        private void write(FriendlyByteBuf b){b.writeVarIntArray(rules);b.writeByte(stage);b.writeBoolean(area);b.writeUtf(text,Tr.MOST);b.writeVarIntArray(built);State.put(b,houses,House::write);State.put(b,needs,Need::write);b.writeBoolean(dig);b.writeInt(plan);}
    }
    /** Another player: whether it helps here, and is in the world now. */
    public record Friend(UUID id,String name,boolean helps,boolean here){
        private Friend(FriendlyByteBuf b){this(b.readUUID(),b.readUtf(Tr.MOST),b.readBoolean(),b.readBoolean());}
        private void write(FriendlyByteBuf b){b.writeUUID(id);b.writeUtf(name,Tr.MOST);b.writeBoolean(helps);b.writeBoolean(here);}
    }
    /** The hall and what is found out there. {@code plan}: the blueprint is at hand. {@code known}: one bit for each. {@code now}: which one, or -1. {@code percent}: -1 for what was not begun. {@code have}: of the material of all of them, in order. {@code room}: the player stands in a room which can become a hall (1) or a great one (2), or nothing. {@code houses}, {@code stores}: how many can be made better, or -1 as long as nobody knows how. */
    public record Hall(int stage,int level,boolean plan,int known,int now,int[] percent,int[] price,int[] have,int houses,int stores,int room,String text){
        public static final Hall NONE=new Hall(0,0,false,0,-1,new int[0],new int[0],new int[0],-1,-1,0,"");
        private Hall(FriendlyByteBuf b){this(b.readByte(),b.readByte(),b.readBoolean(),b.readInt(),b.readByte(),b.readVarIntArray(32),b.readVarIntArray(32),b.readVarIntArray(128),b.readInt(),b.readInt(),b.readByte(),b.readUtf(Tr.MOST));}
        private void write(FriendlyByteBuf b){b.writeByte(stage);b.writeByte(level);b.writeBoolean(plan);b.writeInt(known);b.writeByte(now);b.writeVarIntArray(percent);b.writeVarIntArray(price);b.writeVarIntArray(have);b.writeInt(houses);b.writeInt(stores);b.writeByte(room);b.writeUtf(text,Tr.MOST);}
    }
    /** Another village which the player may change. {@code same}: of the same owner as the one which is shown. */
    public record Town(int id,int x,int z,int people,boolean same){
        private Town(FriendlyByteBuf b){this(b.readInt(),b.readInt(),b.readInt(),b.readVarInt(),b.readBoolean());}
        private void write(FriendlyByteBuf b){b.writeInt(id);b.writeInt(x);b.writeInt(z);b.writeVarInt(people);b.writeBoolean(same);}
    }
    /** {@code idle}: people with nothing to do. {@code crew}: how many are wanted for each task, or -1. {@code towns}: all villages which the player may change, this one too. {@code home}: the village its people come from, or 0. {@code next}: what would help it most now, or nothing. {@code page}: the page of the screen where that is done. {@code gems}: coins for the emeralds in the hand of the player. */
    public record More(int idle,int[] crew,List<Town> towns,int home,String next,int page,long gems){
        public static final More NONE=new More(0,new int[0],List.of(),0,"",0,0);
        private More(FriendlyByteBuf b){this(b.readVarInt(),b.readVarIntArray(32),State.get(b,Town::new),b.readInt(),b.readUtf(Tr.MOST),b.readByte(),b.readVarLong());}
        private void write(FriendlyByteBuf b){b.writeVarInt(idle);b.writeVarIntArray(crew);State.put(b,towns,Town::write);b.writeInt(home);b.writeUtf(next,Tr.MOST);b.writeByte(page);b.writeVarLong(gems);}
    }
    /** What can be pressed in the picture of the village: a box, who lives there, and whether it can be made better now. {@code room}: beds in it. */
    public record Building(int kind,int[] box,String label,int room,List<UUID> who,boolean better){
        public static final int HOUSE=0,STORE=1,HALL=2,PORT=3,POST=4,PLAN=5,PIT=6,WOOD=7,CORE=8,EMPTY=9;
        private Building(FriendlyByteBuf b){this(b.readByte(),b.readVarIntArray(6),b.readUtf(Tr.MOST),b.readVarInt(),State.get(b,x->x.readUUID()),b.readBoolean());}
        private void write(FriendlyByteBuf b){b.writeByte(kind);b.writeVarIntArray(box);b.writeUtf(label,Tr.MOST);b.writeVarInt(room);State.put(b,who,(u,x)->x.writeUUID(u));b.writeBoolean(better);}
    }
    /** {@code days}: how long ago it was. */
    public record Word(int days,boolean fresh,String text){
        private Word(FriendlyByteBuf b){this(b.readVarInt(),b.readBoolean(),b.readUtf(Tr.MOST));}
        private void write(FriendlyByteBuf b){b.writeVarInt(days);b.writeBoolean(fresh);b.writeUtf(text,Tr.MOST);}
    }
    /** What the first page shows. {@code food}: tenths of a day for which there is something to eat, or -1 while nobody lives there. {@code urgent}: what cannot wait, or nothing. {@code news}: the latest first. {@code chat}: the player wants them in the chat too. */
    public record Sight(int x,int y,int z,int radius,long coins,int food,String urgent,List<Word> news,int fresh,boolean chat,List<Building> buildings){
        public static final Sight NONE=new Sight(0,0,0,0,0,-1,"",List.of(),0,false,List.of());
        private Sight(FriendlyByteBuf b){this(b.readInt(),b.readInt(),b.readInt(),b.readVarInt(),b.readVarLong(),b.readInt(),b.readUtf(Tr.MOST),State.get(b,Word::new),b.readVarInt(),b.readBoolean(),State.get(b,Building::new));}
        private void write(FriendlyByteBuf b){b.writeInt(x);b.writeInt(y);b.writeInt(z);b.writeVarInt(radius);b.writeVarLong(coins);b.writeInt(food);b.writeUtf(urgent,Tr.MOST);State.put(b,news,Word::write);b.writeVarInt(fresh);b.writeBoolean(chat);State.put(b,buildings,Building::write);}
    }
    /** {@code village} is -1 where there is none. {@code mine}: may change it. {@code missing}: starter buildings which do not stand yet. {@code open}: show the screen now. */
    public record State(int village,boolean mine,String owner,int coming,int limit,int beds,int meals,boolean call,int missing,List<Person> people,List<Stock> stock,List<Place> places,List<Remote> remotes,Growth growth,Hall hall,List<Friend> friends,More more,Sight sight,List<String> lines,boolean open,boolean done,String answer) implements CustomPacketPayload {
        public static final Type<State> TYPE=new Type<>(Identifier.fromNamespaceAndPath("kinhaven","desk_state"));
        public static final StreamCodec<FriendlyByteBuf,State> CODEC=StreamCodec.ofMember(State::write,State::read);
        public static final State NONE=new State(-1,false,"",0,0,0,0,false,0,List.of(),List.of(),List.of(),List.of(),Growth.NONE,Hall.NONE,List.of(),More.NONE,Sight.NONE,List.of(),false,true,"");
        private static <T> void put(FriendlyByteBuf b,List<T> l,BiConsumer<T,FriendlyByteBuf> w){b.writeVarInt(l.size());for(T t:l)w.accept(t,b);}
        private static <T> List<T> get(FriendlyByteBuf b,Function<FriendlyByteBuf,T> r){int n=b.readVarInt();if(n<0||n>1024)throw new io.netty.handler.codec.DecoderException("Too long");List<T> l=new ArrayList<>();for(int i=0;i<n;i++)l.add(r.apply(b));return l;}
        private void write(FriendlyByteBuf b){
            b.writeInt(village);b.writeBoolean(mine);b.writeUtf(owner,Tr.MOST);for(int i:new int[]{coming,limit,beds,meals})b.writeInt(i);b.writeBoolean(call);b.writeInt(missing);
            put(b,people,Person::write);put(b,stock,Stock::write);put(b,places,Place::write);put(b,remotes,Remote::write);growth.write(b);hall.write(b);put(b,friends,Friend::write);more.write(b);sight.write(b);put(b,lines,(s,x)->x.writeUtf(s,Tr.MOST));b.writeBoolean(open);b.writeBoolean(done);b.writeUtf(answer,Tr.MOST);
        }
        private static State read(FriendlyByteBuf b){
            return new State(b.readInt(),b.readBoolean(),b.readUtf(Tr.MOST),b.readInt(),b.readInt(),b.readInt(),b.readInt(),b.readBoolean(),b.readInt(),get(b,Person::new),get(b,Stock::new),get(b,Place::new),get(b,Remote::new),new Growth(b),new Hall(b),get(b,Friend::new),new More(b),new Sight(b),get(b,x->x.readUtf(Tr.MOST)),b.readBoolean(),b.readBoolean(),b.readUtf(Tr.MOST));
        }
        @Override public Type<State> type(){return TYPE;}
        /** An answer stays until the next one. */
        public State keeping(State old){return answer.isEmpty()&&!old.answer.isEmpty()&&old.village==village&&!open?new State(village,mine,owner,coming,limit,beds,meals,call,missing,people,stock,places,remotes,growth,hall,friends,more,sight,lines,open,old.done,old.answer):this;}
        public State silent(){return new State(village,mine,owner,coming,limit,beds,meals,call,missing,people,stock,places,remotes,growth,hall,friends,more,sight,lines,false,true,"");}
        public Place place(boolean wood){for(Place p:places)if(p.wood==wood)return p;return null;}
    }
}
