package kinhaven.desk;

import kinhaven.Tr;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** What a village makes for its warehouses. Items go by their number in the registry. */
public final class MakePayloads {
    private MakePayloads(){}
    /** CATALOG: also everything there is a recipe for. KEEP: {@code count} of it, or none any more. BUY: what is lacking for it. */
    public static final int LOOK=0,CATALOG=1,KEEP=2,BUY=3,FAVOURITES=4;
    public record Ask(int what,int village,int item,int count) implements CustomPacketPayload {
        public static final Type<Ask> TYPE=new Type<>(Identifier.fromNamespaceAndPath("kinhaven","make_ask"));
        public static final StreamCodec<FriendlyByteBuf,Ask> CODEC=StreamCodec.ofMember((a,b)->{b.writeByte(a.what);b.writeInt(a.village);b.writeVarInt(a.item);b.writeVarInt(a.count);},b->new Ask(b.readByte(),b.readInt(),b.readVarInt(),b.readVarInt()));
        @Override public Type<Ask> type(){return TYPE;}
    }
    /** {@code coming}: so many of them are being bought. {@code price}: of one, or 0 where nobody sells it. */
    public record Lack(int item,int count,int coming,int price){}
    /** {@code making}: so many are being made or carried. {@code can}: more can be made with what there is. {@code places}: one bit for each kind of workplace which is lacking. */
    public record Row(int item,int keep,int have,int making,int can,int places,List<Lack> lacks){}
    /** {@code village} is -1 where there is none. {@code why}: what keeps the village from making anything, or nothing. {@code catalog}: empty unless it was asked for. */
    public record State(int village,boolean mine,String why,List<Row> rows,int[] catalog,boolean done,String answer) implements CustomPacketPayload {
        public static final Type<State> TYPE=new Type<>(Identifier.fromNamespaceAndPath("kinhaven","make_state"));
        public static final StreamCodec<FriendlyByteBuf,State> CODEC=StreamCodec.ofMember(State::write,State::read);
        public static final State NONE=new State(-1,false,"",List.of(),new int[0],true,"");
        private void write(FriendlyByteBuf b){
            b.writeInt(village);b.writeBoolean(mine);b.writeUtf(why,Tr.MOST);b.writeVarInt(rows.size());
            for(Row r:rows){for(int i:new int[]{r.item,r.keep,r.have,r.making,r.can,r.places,r.lacks.size()})b.writeVarInt(i);for(Lack l:r.lacks)for(int i:new int[]{l.item,l.count,l.coming,l.price})b.writeVarInt(i);}
            b.writeVarIntArray(catalog);b.writeBoolean(done);b.writeUtf(answer,Tr.MOST);
        }
        private static int size(FriendlyByteBuf b){int n=b.readVarInt();if(n<0||n>256)throw new io.netty.handler.codec.DecoderException("Too long");return n;}
        private static State read(FriendlyByteBuf b){
            int village=b.readInt();boolean mine=b.readBoolean();String why=b.readUtf(Tr.MOST);int n=size(b);List<Row> rows=new ArrayList<>();
            for(int i=0;i<n;i++){int[] r=new int[6];for(int k=0;k<6;k++)r[k]=b.readVarInt();int m=size(b);List<Lack> l=new ArrayList<>();for(int k=0;k<m;k++)l.add(new Lack(b.readVarInt(),b.readVarInt(),b.readVarInt(),b.readVarInt()));rows.add(new Row(r[0],r[1],r[2],r[3],r[4],r[5],l));}
            return new State(village,mine,why,rows,b.readVarIntArray(8192),b.readBoolean(),b.readUtf(Tr.MOST));
        }
        @Override public Type<State> type(){return TYPE;}
        /** An answer stays until the next one, and so does the catalogue. */
        public State keeping(State old){boolean stay=answer.isEmpty()&&old.village==village;return new State(village,mine,why,rows,catalog.length==0?old.catalog:catalog,stay?old.done:done,stay?old.answer:answer);}
    }
}
