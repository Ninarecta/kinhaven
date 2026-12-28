package kinhaven.trade;

import kinhaven.Tr;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

public final class TradePayloads {
    private TradePayloads(){}
    public static final int LOOK=0,SEND=1,STOP=2;
    /** Instead of a remote village, another village of the same owner: this number stands for it. */
    public static int to(int village){return -1-village;}
    /** The own village which this number stands for, or 0. */
    public static int own(int to){return to<-1?-1-to:0;}
    /** Items on one list, and results of one search. */
    /** The most caravans which a village can have at the last stage. */
    public static final int CARAVANS=4;
    /** Ticks which it takes to get what is not on the shelf. */
    public static final int ORDER=6000;
    /** For somebody who is no guard. */
    public static final int NOT=-2;
    public static final int MOST=200,FIND=24;
    /** Client to server. {@code sell} and {@code want} are names of items, or empty; {@code buy} is -1 for as many as the goods pay for; {@code find} are items which may not be on the shelf. */
    /** {@code who} travels; null when nobody was chosen. {@code village}: from there, or 0 for the one where the player is. */
    public record Ask(int what,int to,String sell,int count,String want,int buy,boolean repeat,long trip,java.util.UUID who,int ride,List<String> find,int village,/** Guards who are to go along. */ int escort) implements CustomPacketPayload {
        public static final Type<Ask> TYPE=new Type<>(Identifier.fromNamespaceAndPath("kinhaven","trade_ask"));
        public static final StreamCodec<FriendlyByteBuf,Ask> CODEC=StreamCodec.ofMember((a,b)->{b.writeByte(a.what);b.writeInt(a.to);b.writeUtf(a.sell,128);b.writeInt(a.count);b.writeUtf(a.want,128);b.writeInt(a.buy);b.writeBoolean(a.repeat);b.writeLong(a.trip);b.writeBoolean(a.who!=null);if(a.who!=null)b.writeUUID(a.who);b.writeByte(a.ride);b.writeByte(a.find.size());for(String s:a.find)b.writeUtf(s,128);b.writeInt(a.village);b.writeByte(a.escort);},
            b->new Ask(b.readByte(),b.readInt(),b.readUtf(128),b.readInt(),b.readUtf(128),b.readInt(),b.readBoolean(),b.readLong(),b.readBoolean()?b.readUUID():null,b.readByte(),names(b),b.readInt(),b.readByte()));
        private static List<String> names(FriendlyByteBuf b){List<String> l=new ArrayList<>();for(int i=Math.min(FIND,b.readByte());i>0;i--)l.add(b.readUtf(128));return l;}
        @Override public Type<Ask> type(){return TYPE;}
    }
    /** {@code count}: in the own warehouses, or how many the village lets go. {@code price}: for the first one. {@code glut}: what was sold there lately. {@code order}: not on the shelf. */
    public record Offer(String item,int count,int price,long glut,boolean order){
        private Offer(FriendlyByteBuf b){this(b.readUtf(Tr.MOST),b.readVarInt(),b.readVarInt(),b.readVarLong(),b.readBoolean());}
        private void write(FriendlyByteBuf b){b.writeUtf(item,Tr.MOST);b.writeVarInt(count);b.writeVarInt(price);b.writeVarLong(glut);b.writeBoolean(order);}
    }
    /** Somebody who could go. {@code why} tells what keeps it at home, and is empty when nothing does. {@code pace} is in hundredths. {@code armour} is that of a guard who could go along, -1 for a guard who can not, and NOT for others. */
    public record Person(java.util.UUID id,String name,String doing,int farming,int pace,int fullness,String why,int armour){
        private Person(FriendlyByteBuf b){this(b.readUUID(),b.readUtf(Tr.MOST),b.readUtf(Tr.MOST),b.readInt(),b.readInt(),b.readInt(),b.readUtf(Tr.MOST),b.readInt());}
        private void write(FriendlyByteBuf b){b.writeUUID(id);b.writeUtf(name,Tr.MOST);b.writeUtf(doing,Tr.MOST);b.writeInt(farming);b.writeInt(pace);b.writeInt(fullness);b.writeUtf(why,Tr.MOST);b.writeInt(armour);}
    }
    public record Row(long id,int to,int x,int z,int stage,int passed,int whole,boolean repeat,String text,String goods,String who){
        private Row(FriendlyByteBuf b){this(b.readLong(),b.readInt(),b.readInt(),b.readInt(),b.readByte(),b.readInt(),b.readInt(),b.readBoolean(),b.readUtf(Tr.MOST),b.readUtf(Tr.MOST),b.readUtf(Tr.MOST));}
        private void write(FriendlyByteBuf b){b.writeLong(id);b.writeInt(to);b.writeInt(x);b.writeInt(z);b.writeByte(stage);b.writeInt(passed);b.writeInt(whole);b.writeBoolean(repeat);b.writeUtf(text,Tr.MOST);b.writeUtf(goods,Tr.MOST);b.writeUtf(who,Tr.MOST);}
    }
    /** {@code village} is -1 for somebody without a village core, {@code to} when no remote village was asked about. {@code left}: what the village still spends today. */
    public record State(int village,int x,int z,int to,int culture,int seconds,long money,long left,List<Offer> have,List<Offer> shelf,List<Row> trips,List<Person> people,List<String> log,/** For each way to go, what keeps it from being taken, or nothing. */ List<String> rides,/** Guards in the village now. */ int guards,/** Caravans which it can have now. */ int most,boolean done,String answer) implements CustomPacketPayload {
        public static final Type<State> TYPE=new Type<>(Identifier.fromNamespaceAndPath("kinhaven","trade_state"));
        public static final StreamCodec<FriendlyByteBuf,State> CODEC=StreamCodec.ofMember(State::write,State::read);
        public static final State NONE=new State(-1,0,0,-1,0,0,0,0,List.of(),List.of(),List.of(),List.of(),List.of(),List.of(),0,0,true,"");
        private void write(FriendlyByteBuf b){
            for(int i:new int[]{village,x,z,to,culture,seconds})b.writeInt(i);b.writeLong(money);b.writeLong(left);for(var a:List.of(have,shelf)){b.writeVarInt(a.size());for(Offer o:a)o.write(b);}b.writeByte(trips.size());for(Row r:trips)r.write(b);b.writeVarInt(people.size());for(Person p:people)p.write(b);b.writeByte(log.size());for(String s:log)b.writeUtf(s,Tr.MOST);b.writeByte(rides.size());for(String s:rides)b.writeUtf(s,Tr.MOST);b.writeVarInt(guards);b.writeVarInt(most);b.writeBoolean(done);b.writeUtf(answer,Tr.MOST);
        }
        private static State read(FriendlyByteBuf b){
            int[] h=new int[6];for(int i=0;i<6;i++)h[i]=b.readInt();long money=b.readLong(),left=b.readLong();List<List<Offer>> a=new ArrayList<>();for(int k=0;k<2;k++){List<Offer> o=new ArrayList<>();for(int i=b.readVarInt();i>0;i--)o.add(new Offer(b));a.add(o);}
            List<Row> r=new ArrayList<>();for(int i=b.readByte();i>0;i--)r.add(new Row(b));List<Person> p=new ArrayList<>();for(int i=b.readVarInt();i>0;i--)p.add(new Person(b));List<String> l=new ArrayList<>();for(int i=b.readByte();i>0;i--)l.add(b.readUtf(Tr.MOST));List<String> w=new ArrayList<>();for(int i=b.readByte();i>0;i--)w.add(b.readUtf(Tr.MOST));return new State(h[0],h[1],h[2],h[3],h[4],h[5],money,left,a.get(0),a.get(1),r,p,l,w,b.readVarInt(),b.readVarInt(),b.readBoolean(),b.readUtf(Tr.MOST));
        }
        @Override public Type<State> type(){return TYPE;}
        State quiet(boolean done,String answer){return new State(village,x,z,to,culture,seconds,money,left,have,shelf,trips,people,log,rides,guards,most,done,answer);}
        public State keeping(State old){return answer.isEmpty()&&!old.answer.isEmpty()?quiet(old.done,old.answer):this;}
        public State silent(){return quiet(true,"");}
    }
}
