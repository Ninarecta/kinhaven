package kinhaven.survey;

import kinhaven.Tr;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** What the measuring rope found between two corners, and what the player makes of it. */
public final class SurveyPayloads {
    private SurveyPayloads(){}
    public static final int CHECK=0,BEGIN=1,CANCEL=2,/** Buildings of the residents are kept to this area. */ AREA=3,/** The house which stands there is kept, for residents to build it again. */ HOUSE=4;
    /** {@code pitWhy} and {@code woodWhy}: why it can not be one, or nothing. {@code pit}, {@code wood}: settings to begin with. {@code open}: show it now. {@code over}: it was begun. */
    public record Offer(int wx,int wz,int trees,String pitWhy,String woodWhy,String areaWhy,String houseWhy,String house,int[] pit,int[] wood,boolean hasPit,boolean hasWood,boolean open,boolean over,String answer) implements CustomPacketPayload {
        public static final Type<Offer> TYPE=new Type<>(Identifier.fromNamespaceAndPath("kinhaven","survey_offer"));
        public static final StreamCodec<FriendlyByteBuf,Offer> CODEC=StreamCodec.ofMember(Offer::write,Offer::new);
        private Offer(FriendlyByteBuf b){this(b.readVarInt(),b.readVarInt(),b.readVarInt(),b.readUtf(Tr.MOST),b.readUtf(Tr.MOST),b.readUtf(Tr.MOST),b.readUtf(Tr.MOST),b.readUtf(Tr.MOST),b.readVarIntArray(4),b.readVarIntArray(4),b.readBoolean(),b.readBoolean(),b.readBoolean(),b.readBoolean(),b.readUtf(Tr.MOST));}
        private void write(FriendlyByteBuf b){b.writeVarInt(wx);b.writeVarInt(wz);b.writeVarInt(trees);b.writeUtf(pitWhy,Tr.MOST);b.writeUtf(woodWhy,Tr.MOST);b.writeUtf(areaWhy,Tr.MOST);b.writeUtf(houseWhy,Tr.MOST);b.writeUtf(house,Tr.MOST);b.writeVarIntArray(pit);b.writeVarIntArray(wood);for(boolean x:new boolean[]{hasPit,hasWood,open,over})b.writeBoolean(x);b.writeUtf(answer,Tr.MOST);}
        @Override public Type<Offer> type(){return TYPE;}
    }
    /** {@code name}: of a house. */
    public record Pick(int what,boolean wood,int[] set,String name) implements CustomPacketPayload {
        public Pick(int what,boolean wood,int[] set){this(what,wood,set,"");}
        public static final Type<Pick> TYPE=new Type<>(Identifier.fromNamespaceAndPath("kinhaven","survey_pick"));
        public static final StreamCodec<FriendlyByteBuf,Pick> CODEC=StreamCodec.ofMember((p,b)->{b.writeByte(p.what);b.writeBoolean(p.wood);b.writeVarIntArray(p.set);b.writeUtf(p.name,64);},b->new Pick(b.readByte(),b.readBoolean(),b.readVarIntArray(4),b.readUtf(64)));
        @Override public Type<Pick> type(){return TYPE;}
    }
}
