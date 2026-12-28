package kinhaven.build;

import kinhaven.Tr;
import kinhaven.room.RoomKeeper;
import kinhaven.work.Vigor;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.AbstractBannerBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChiseledBookShelfBlock;
import net.minecraft.world.level.block.LecternBlock;
import net.minecraft.world.level.block.state.BlockState;

/** A room which a player has built, as a hall. Its shape does not matter, only what is in it; and it becomes one only when the player says so. */
public final class OwnHall {
    private OwnHall(){}
    /** By size: a hall, and a great one. */
    private static final int SHELVES=4;private static final int[] FLOOR={40,80},NICE={2,4};
    /** What was found around a lectern. {@code why}: what keeps the place from being a room, or empty. {@code seats}: where scholars stand. */
    public record Look(BlockPos lectern,String why,int shelves,int banners,int lapis,int floor,int nice,List<BlockPos> seats){
        /** 2 for a great hall, 1 for a hall, 0 for neither. */
        public int level(){return !why.isEmpty()||shelves<SHELVES||banners<1||floor<FLOOR[0]||nice<NICE[0]?0:lapis<1||floor<FLOOR[1]||nice<NICE[1]?1:2;}
        /** What this size takes, and how much of it is there. */
        public String count(boolean great){
            if(!why.isEmpty())return Tr.of("部屋になっていません: %s",why);int k=great?1:0;List<String> l=new ArrayList<>(List.of(Tr.of("書見台 %s","1/1"),part(Tr.of("本棚"),shelves,SHELVES),part(Tr.of("旗"),banners,1),part(Tr.of("床"),floor,FLOOR[k])));
            if(great)l.add(part(Tr.of("ラピスラズリブロック"),lapis,1));l.add(Tr.of("飾り %s種類",nice+"/"+NICE[k]));return Tr.list(l);
        }
        private static String part(String what,int has,int need){return Tr.of("%s %s",what,has+"/"+need);}
    }
    /** The room around this open place, or null where there is no lectern. */
    public static Look at(ServerLevel l,BlockPos open){
        RoomKeeper.Look r=RoomKeeper.space(l,open);for(BlockPos p:r.walls())if(l.getBlockState(p).getBlock() instanceof LecternBlock)return look(l,p,r);return null;
    }
    /** The room around this lectern, or null when that is gone. */
    public static Look around(ServerLevel l,BlockPos lectern){return l.getBlockState(lectern).getBlock() instanceof LecternBlock?look(l,lectern,RoomKeeper.look(l,lectern)):null;}
    private static Look look(ServerLevel l,BlockPos lectern,RoomKeeper.Look r){
        int shelves=0,banners=0,lapis=0,floor=0;Set<Object> nice=new HashSet<>();Set<BlockPos> cells=new HashSet<>(r.cells());
        for(List<BlockPos> all:List.of(r.cells(),r.walls()))for(BlockPos p:all){
            BlockState s=l.getBlockState(p);if(s.isAir())continue;var b=s.getBlock();if(b==Blocks.BOOKSHELF||b instanceof ChiseledBookShelfBlock)shelves++;else if(b instanceof AbstractBannerBlock)banners++;else if(b==Blocks.LAPIS_BLOCK)lapis++;
            // Books and banners are asked for by themselves already.
            Object k=Vigor.kind(s);if(k!=null&&!k.equals("book")&&!k.equals("banner"))nice.add(k);
        }
        for(BlockPos p:r.cells())if(!cells.contains(p.below())&&!l.getBlockState(p.below()).isAir())floor++;
        List<BlockPos> seats=new ArrayList<>();Direction d=l.getBlockState(lectern).getValue(LecternBlock.FACING);BlockPos front=lectern.relative(d);
        for(BlockPos p:new BlockPos[]{front,front.relative(d.getClockWise()),front.relative(d.getCounterClockWise()),front.relative(d),lectern.relative(d.getClockWise()),lectern.relative(d.getCounterClockWise())})if(seats.size()<2&&cells.contains(p)&&cells.contains(p.above())&&l.getBlockState(p.below()).isFaceSturdy(l,p.below(),Direction.UP))seats.add(p);
        return new Look(lectern.immutable(),r.ok()?"":r.why(),shelves,banners,lapis,floor,nice.size(),List.copyOf(seats));
    }
}
