package kinhaven.build;

import kinhaven.Tr;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** For setting a building where the player wants it: what there is to choose from, what it looks like, and whether it may stand there. */
public final class PlotPayloads {
    private PlotPayloads(){}
    private static Identifier id(String s){return Identifier.fromNamespaceAndPath("kinhaven",s);}
    /** LIST: what may be chosen in this village. SHAPE: what {@code design} looks like. DROP: the planned building of this {@code number} is not wanted any more. */
    public static final int LIST=0,SHAPE=1,DROP=2;
    public record Ask(int what,int village,String design,int number) implements CustomPacketPayload {
        public static final Type<Ask> TYPE=new Type<>(id("plot_ask"));
        public static final StreamCodec<FriendlyByteBuf,Ask> CODEC=StreamCodec.ofMember((a,b)->{b.writeByte(a.what);b.writeInt(a.village);b.writeUtf(a.design,64);b.writeInt(a.number);},b->new Ask(b.readByte(),b.readInt(),b.readUtf(64),b.readInt()));
        @Override public Type<Ask> type(){return TYPE;}
    }
    /** {@code cost}: in words. */
    public record Choice(String design,String label,int kind,int w,int d,int high,int beds,boolean own,String cost){
        private Choice(FriendlyByteBuf b){this(b.readUtf(64),b.readUtf(Tr.MOST),b.readByte(),b.readVarInt(),b.readVarInt(),b.readVarInt(),b.readVarInt(),b.readBoolean(),b.readUtf(Tr.MOST));}
        private void write(FriendlyByteBuf b){b.writeUtf(design,64);b.writeUtf(label,Tr.MOST);b.writeByte(kind);b.writeVarInt(w);b.writeVarInt(d);b.writeVarInt(high);b.writeVarInt(beds);b.writeBoolean(own);b.writeUtf(cost,Tr.MOST);}
    }
    /** What will be built, the first one first. {@code begun}: it is being built now. */
    public record Due(int number,String text,boolean begun){
        private Due(FriendlyByteBuf b){this(b.readInt(),b.readUtf(Tr.MOST),b.readBoolean());}
        private void write(FriendlyByteBuf b){b.writeInt(number);b.writeUtf(text,Tr.MOST);b.writeBoolean(begun);}
    }
    public record Choices(int village,List<Choice> all,List<Due> due,boolean done,String answer) implements CustomPacketPayload {
        public static final Type<Choices> TYPE=new Type<>(id("plot_choices"));
        public static final Choices NONE=new Choices(-1,List.of(),List.of(),true,"");
        public static final StreamCodec<FriendlyByteBuf,Choices> CODEC=StreamCodec.ofMember(Choices::write,Choices::read);
        private static Choices read(FriendlyByteBuf b){int v=b.readInt();List<Choice> all=new ArrayList<>();for(int i=Math.min(256,b.readVarInt());i>0;i--)all.add(new Choice(b));List<Due> due=new ArrayList<>();for(int i=Math.min(256,b.readVarInt());i>0;i--)due.add(new Due(b));return new Choices(v,all,due,b.readBoolean(),b.readUtf(Tr.MOST));}
        private void write(FriendlyByteBuf b){b.writeInt(village);b.writeVarInt(all.size());all.forEach(x->x.write(b));b.writeVarInt(due.size());due.forEach(x->x.write(b));b.writeBoolean(done);b.writeUtf(answer,Tr.MOST);}
        @Override public Type<Choices> type(){return TYPE;}
    }
    /** The building as it was drawn, not turned yet. {@code sea}: it stands in the water, and finds its place there by itself. {@code at}: x + 64 z + 4096 y of each block, {@code states}: which block. */
    public record Shape(String design,String label,int w,int d,int high,boolean sea,int[] at,int[] states) implements CustomPacketPayload {
        public static final Type<Shape> TYPE=new Type<>(id("plot_shape"));
        public static final StreamCodec<FriendlyByteBuf,Shape> CODEC=StreamCodec.ofMember((s,b)->{b.writeUtf(s.design,64);b.writeUtf(s.label,Tr.MOST);b.writeVarInt(s.w);b.writeVarInt(s.d);b.writeVarInt(s.high);b.writeBoolean(s.sea);b.writeVarIntArray(s.at);b.writeVarIntArray(s.states);},b->new Shape(b.readUtf(64),b.readUtf(Tr.MOST),b.readVarInt(),b.readVarInt(),b.readVarInt(),b.readBoolean(),b.readVarIntArray(20000),b.readVarIntArray(20000)));
        public static int pack(BlockPos p){return p.getX()+64*p.getZ()+4096*p.getY();}
        public static BlockPos at(int k){return new BlockPos(k&63,k>>12,k>>6&63);}
        @Override public Type<Shape> type(){return TYPE;}
    }
    /** Whether it may stand there, or to build it there ({@code go}). {@code at}: the middle of the lot, on the ground. {@code lift}: above the level which suits the ground best. {@code item}: with the blueprint in the hand. {@code exact}: a dock stands right there, and not where it suits best nearby. {@code number} comes back with the answer. */
    public record Aim(int number,int village,String design,int turn,BlockPos at,int lift,boolean item,boolean exact,boolean go) implements CustomPacketPayload {
        public static final Type<Aim> TYPE=new Type<>(id("plot_aim"));
        public static final StreamCodec<FriendlyByteBuf,Aim> CODEC=StreamCodec.ofMember((a,b)->{b.writeInt(a.number);b.writeInt(a.village);b.writeUtf(a.design,64);b.writeByte(a.turn);b.writeBlockPos(a.at);b.writeByte(a.lift);b.writeBoolean(a.item);b.writeBoolean(a.exact);b.writeBoolean(a.go);},b->new Aim(b.readInt(),b.readInt(),b.readUtf(64),b.readByte(),b.readBlockPos(),b.readByte(),b.readBoolean(),b.readBoolean(),b.readBoolean()));
        @Override public Type<Aim> type(){return TYPE;}
    }
    /** {@code state}: 0 it may stand there, 1 it may but there is something to know, 2 it may not. {@code why}: in words. {@code cells}: x and z of what is in the way, from the corner. {@code over}: it is going to be built. */
    public record View(int number,int turn,BlockPos corner,int state,String why,int[] cells,boolean over) implements CustomPacketPayload {
        public static final int GOOD=0,MIND=1,BAD=2;
        public static final Type<View> TYPE=new Type<>(id("plot_view"));
        public static final StreamCodec<FriendlyByteBuf,View> CODEC=StreamCodec.ofMember((v,b)->{b.writeInt(v.number);b.writeByte(v.turn);b.writeBlockPos(v.corner);b.writeByte(v.state);b.writeUtf(v.why,Tr.MOST);b.writeVarIntArray(v.cells);b.writeBoolean(v.over);},b->new View(b.readInt(),b.readByte(),b.readBlockPos(),b.readByte(),b.readUtf(Tr.MOST),b.readVarIntArray(256),b.readBoolean()));
        @Override public Type<View> type(){return TYPE;}
    }
}
