package kinhaven.realm;

import kinhaven.Tr;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

public final class RealmPayloads {
    private RealmPayloads(){}
    public static final int LOOK=0,ALLY=1,WAR=2,PEACE=3,GIFT=4;
    /** Client to server. */
    public record Ask(int what,int realm) implements CustomPacketPayload {
        public static final Type<Ask> TYPE=new Type<>(Identifier.fromNamespaceAndPath("kinhaven","realm_ask"));
        public static final StreamCodec<FriendlyByteBuf,Ask> CODEC=StreamCodec.ofMember((a,b)->{b.writeByte(a.what);b.writeInt(a.realm);},b->new Ask(b.readByte(),b.readInt()));
        @Override public Type<Ask> type(){return TYPE;}
    }
    /** {@code bond} and {@code opinion} are towards the player who asks; allies and foes are masks of realm numbers. */
    public record Row(int id,String name,int color,String temper,int villages,int power,int opinion,int bond,boolean gift,int allies,int foes){
        private Row(FriendlyByteBuf b){this(b.readByte(),b.readUtf(Tr.MOST),b.readInt(),b.readUtf(Tr.MOST),b.readVarInt(),b.readVarInt(),b.readByte(),b.readByte(),b.readBoolean(),b.readInt(),b.readInt());}
        private void write(FriendlyByteBuf b){b.writeByte(id);b.writeUtf(name,Tr.MOST);b.writeInt(color);b.writeUtf(temper,Tr.MOST);b.writeVarInt(villages);b.writeVarInt(power);b.writeByte(opinion);b.writeByte(bond);b.writeBoolean(gift);b.writeInt(allies);b.writeInt(foes);}
    }
    /** Everything the screen shows. {@code me} is -1 for somebody without a village core, {@code lands} has the realm of each remote village or -1. */
    public record State(int turn,int seconds,int me,List<Row> rows,byte[] lands,List<String> chronicle,boolean done,String answer) implements CustomPacketPayload {
        public static final Type<State> TYPE=new Type<>(Identifier.fromNamespaceAndPath("kinhaven","realm_state"));
        public static final StreamCodec<FriendlyByteBuf,State> CODEC=StreamCodec.ofMember(State::write,State::read);
        public static final State NONE=new State(0,0,-1,List.of(),new byte[0],List.of(),true,"");
        private void write(FriendlyByteBuf b){b.writeVarInt(turn);b.writeVarInt(seconds);b.writeByte(me);b.writeByte(rows.size());for(Row r:rows)r.write(b);b.writeByteArray(lands);b.writeByte(chronicle.size());for(String s:chronicle)b.writeUtf(s,Tr.MOST);b.writeBoolean(done);b.writeUtf(answer,Tr.MOST);}
        private static State read(FriendlyByteBuf b){
            int turn=b.readVarInt(),seconds=b.readVarInt(),me=b.readByte(),n=b.readByte();List<Row> rows=new ArrayList<>();for(int i=0;i<n;i++)rows.add(new Row(b));byte[] lands=b.readByteArray(65536);
            int m=b.readByte();List<String> c=new ArrayList<>();for(int i=0;i<m;i++)c.add(b.readUtf(Tr.MOST));return new State(turn,seconds,me,rows,lands,c,b.readBoolean(),b.readUtf(Tr.MOST));
        }
        @Override public Type<State> type(){return TYPE;}
        public Row row(int id){for(Row r:rows)if(r.id==id)return r;return null;}
        public Row of(int village){return village<0||village>=lands.length||lands[village]<0?null:row(lands[village]);}
    }
}
