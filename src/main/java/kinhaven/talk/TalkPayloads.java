package kinhaven.talk;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** A talk between a player and a resident. */
public final class TalkPayloads {
    private TalkPayloads(){}
    public static final int CHAT=0,WORK=1,VILLAGE=2,GIFT=3,END=4;
    /** Client to server: what the player says to whom. */
    public record Say(int entity,int topic) implements CustomPacketPayload {
        public static final Type<Say> TYPE=new Type<>(Identifier.fromNamespaceAndPath("kinhaven","talk_say"));
        public static final StreamCodec<FriendlyByteBuf,Say> CODEC=StreamCodec.ofMember((s,b)->{b.writeVarInt(s.entity);b.writeByte(s.topic);},b->new Say(b.readVarInt(),b.readByte()));
        @Override public Type<Say> type(){return TYPE;}
    }
    /** Server to client: the resident and its words. {@code fullness} is -1 for somebody who belongs to no village with a core. */
    public record Words(int entity,String name,String race,String nature,String doing,int fullness,int bond,boolean gift,String text) implements CustomPacketPayload {
        public static final Type<Words> TYPE=new Type<>(Identifier.fromNamespaceAndPath("kinhaven","talk_words"));
        public static final StreamCodec<FriendlyByteBuf,Words> CODEC=StreamCodec.ofMember(Words::write,b->new Words(b.readVarInt(),b.readUtf(128),b.readUtf(32),b.readUtf(32),b.readUtf(128),b.readInt(),b.readVarInt(),b.readBoolean(),b.readUtf(512)));
        private void write(FriendlyByteBuf b){b.writeVarInt(entity);b.writeUtf(name,128);b.writeUtf(race,32);b.writeUtf(nature,32);b.writeUtf(doing,128);b.writeInt(fullness);b.writeVarInt(bond);b.writeBoolean(gift);b.writeUtf(text,512);}
        @Override public Type<Words> type(){return TYPE;}
    }
}
