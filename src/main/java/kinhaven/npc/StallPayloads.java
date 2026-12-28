package kinhaven.npc;

import kinhaven.Tr;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** Buying and selling face to face with a merchant. */
public final class StallPayloads {
    private StallPayloads(){}
    /** Who pays, and where the goods go. HOME: treasury and warehouses of the village where the merchant is a guest. PURSE: the treasury of the player's village, and the player's own hands. EMERALDS: for somebody without a village. */
    public static final int HOME=0,PURSE=1,EMERALDS=2;
    /** {@code buys}: the merchant buys it. {@code count}: 0 only to look. {@code price}: what the player saw, so that nobody pays another one. */
    public record Ask(int entity,String item,boolean buys,int count,int price) implements CustomPacketPayload {
        public static final Type<Ask> TYPE=new Type<>(Identifier.fromNamespaceAndPath("kinhaven","stall_ask"));
        public static final StreamCodec<FriendlyByteBuf,Ask> CODEC=StreamCodec.ofMember((a,b)->{b.writeInt(a.entity);b.writeUtf(a.item,128);b.writeBoolean(a.buys);b.writeInt(a.count);b.writeInt(a.price);},b->new Ask(b.readInt(),b.readUtf(128),b.readBoolean(),b.readInt(),b.readInt()));
        @Override public Type<Ask> type(){return TYPE;}
    }
    /** {@code price}: of one, in coins. {@code left}: how many more today. {@code have}: how many the player could sell. */
    public record Row(String item,boolean buys,int price,int left,int have){
        private Row(FriendlyByteBuf b){this(b.readUtf(128),b.readBoolean(),b.readVarInt(),b.readVarInt(),b.readVarInt());}
        private void write(FriendlyByteBuf b){b.writeUtf(item,128);b.writeBoolean(buys);b.writeVarInt(price);b.writeVarInt(left);b.writeVarInt(have);}
    }
    /** {@code entity} is -1 when the merchant is gone. {@code open}: show the screen now. {@code money} and {@code budget} are in coins, also when emeralds are paid: what the player has, and what the merchant still spends today. {@code gem}: coins for one emerald. */
    public record View(int entity,boolean open,int kind,String title,long money,long budget,int gem,List<Row> rows,boolean done,String answer) implements CustomPacketPayload {
        public static final Type<View> TYPE=new Type<>(Identifier.fromNamespaceAndPath("kinhaven","stall_view"));
        public static final StreamCodec<FriendlyByteBuf,View> CODEC=StreamCodec.ofMember(View::write,View::read);
        public static final View GONE=new View(-1,false,0,"",0,0,1,List.of(),true,"");
        private void write(FriendlyByteBuf b){b.writeInt(entity);b.writeBoolean(open);b.writeByte(kind);b.writeUtf(title,Tr.MOST);b.writeLong(money);b.writeLong(budget);b.writeInt(gem);b.writeByte(rows.size());for(Row r:rows)r.write(b);b.writeBoolean(done);b.writeUtf(answer,Tr.MOST);}
        private static View read(FriendlyByteBuf b){int e=b.readInt();boolean open=b.readBoolean();int kind=b.readByte();String title=b.readUtf(Tr.MOST);long money=b.readLong(),budget=b.readLong();int gem=b.readInt();List<Row> rows=new ArrayList<>();for(int i=b.readByte();i>0;i--)rows.add(new Row(b));return new View(e,open,kind,title,money,budget,gem,rows,b.readBoolean(),b.readUtf(Tr.MOST));}
        @Override public Type<View> type(){return TYPE;}
        /** An answer stays until the next one. */
        public View keeping(View old){return answer.isEmpty()&&!open&&old.entity==entity?new View(entity,open,kind,title,money,budget,gem,rows,old.done,old.answer):this;}
    }
    /** What so many cost, or bring in. In emeralds nobody gets change. */
    public static long emeralds(long coins,int gem,boolean buys){return buys?coins/gem:(coins+gem-1)/gem;}
    /** The most of one row which can change hands now, apart from room for it. */
    public static int most(View v,Row r){return (int)Math.max(0,Math.min(r.left,r.buys?Math.min(r.have,v.budget/r.price):v.money/r.price));}
}
