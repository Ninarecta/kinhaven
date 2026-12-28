package kinhaven.desk;

import kinhaven.Tr;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** How much of each thing stays in the warehouses. Items go by their number in the registry. */
public final class KeepPayloads {
    private KeepPayloads(){}
    /** SET: the two numbers and the village for one item. FORGET: nothing is said about it any more. STONES, WOODS and ORES: all of such things which lie in the warehouses. */
    public static final int LOOK=0,SET=1,FORGET=2,STONES=3,WOODS=4,ORES=5;
    public record Ask(int what,int village,int item,int low,int high,int to) implements CustomPacketPayload {
        public static final Type<Ask> TYPE=new Type<>(Identifier.fromNamespaceAndPath("kinhaven","keep_ask"));
        public static final StreamCodec<FriendlyByteBuf,Ask> CODEC=StreamCodec.ofMember((a,b)->{b.writeByte(a.what);for(int i:new int[]{a.village,a.item,a.low,a.high,a.to})b.writeInt(i);},b->new Ask(b.readByte(),b.readInt(),b.readInt(),b.readInt(),b.readInt(),b.readInt()));
        @Override public Type<Ask> type(){return TYPE;}
    }
    /** {@code low}: bought below this, 0 for never. {@code high}: brought away above this, -1 for never. {@code to}: the own village it goes to, or 0 to be sold. {@code more}: too much of it now. {@code coming}: being bought, or brought from another village. */
    public record Row(int item,int low,int high,int to,int have,int more,int coming){}
    public record Stock(int item,int have){}
    /** {@code village} is -1 where there is none. {@code towns}: other villages of the same owner. {@code trip}: the caravan which left by itself, or nothing. */
    public record State(int village,boolean mine,List<Row> rows,List<Stock> stock,int[] towns,String trip,boolean done,String answer) implements CustomPacketPayload {
        public static final Type<State> TYPE=new Type<>(Identifier.fromNamespaceAndPath("kinhaven","keep_state"));
        public static final StreamCodec<FriendlyByteBuf,State> CODEC=StreamCodec.ofMember(State::write,State::read);
        public static final State NONE=new State(-1,false,List.of(),List.of(),new int[0],"",true,"");
        private void write(FriendlyByteBuf b){
            b.writeInt(village);b.writeBoolean(mine);b.writeVarInt(rows.size());for(Row r:rows)for(int i:new int[]{r.item,r.low,r.high,r.to,r.have,r.more,r.coming})b.writeInt(i);b.writeVarInt(stock.size());for(Stock s:stock){b.writeVarInt(s.item);b.writeVarInt(s.have);}
            b.writeVarIntArray(towns);b.writeUtf(trip,Tr.MOST);b.writeBoolean(done);b.writeUtf(answer,Tr.MOST);
        }
        private static int size(FriendlyByteBuf b){int n=b.readVarInt();if(n<0||n>4096)throw new io.netty.handler.codec.DecoderException("Too long");return n;}
        private static State read(FriendlyByteBuf b){
            int village=b.readInt();boolean mine=b.readBoolean();List<Row> rows=new ArrayList<>();for(int i=size(b);i>0;i--)rows.add(new Row(b.readInt(),b.readInt(),b.readInt(),b.readInt(),b.readInt(),b.readInt(),b.readInt()));List<Stock> stock=new ArrayList<>();for(int i=size(b);i>0;i--)stock.add(new Stock(b.readVarInt(),b.readVarInt()));
            return new State(village,mine,rows,stock,b.readVarIntArray(256),b.readUtf(Tr.MOST),b.readBoolean(),b.readUtf(Tr.MOST));
        }
        @Override public Type<State> type(){return TYPE;}
        /** An answer stays until the next one. */
        public State keeping(State old){return answer.isEmpty()&&old.village==village?new State(village,mine,rows,stock,towns,trip,old.done,old.answer):this;}
    }
}
