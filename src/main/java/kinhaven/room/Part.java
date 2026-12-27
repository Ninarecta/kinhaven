package kinhaven.room;

import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.AbstractCandleBlock;
import net.minecraft.world.level.block.AbstractSkullBlock;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.BellBlock;
import net.minecraft.world.level.block.CakeBlock;
import net.minecraft.world.level.block.CarpetBlock;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.FlowerPotBlock;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.ScaffoldingBlock;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;

/** What a block means to a room. Whole blocks only: a room is closed when no two of its faces touch the outside. */
public enum Part {
    /** Air, and things which close nothing: plants, torches, carpets, lanterns, ladders. */
    OPEN,
    /** Always closes the room, whether it stands open or not. */
    DOOR,
    /** Everything else with a collision shape: walls, glass, fences, stairs, slabs, and furniture. */
    SOLID;

    public static Part of(BlockState s){
        if(s.isAir())return OPEN;var b=s.getBlock();
        if(b instanceof DoorBlock||b instanceof TrapDoorBlock||b instanceof FenceGateBlock)return DOOR;
        if(b instanceof CarpetBlock||b instanceof SnowLayerBlock||b instanceof FlowerPotBlock||b instanceof AbstractSkullBlock||b instanceof AbstractCandleBlock||b instanceof BellBlock||b instanceof CakeBlock
            ||b instanceof LadderBlock||b instanceof ScaffoldingBlock||s.is(BlockTags.LANTERNS)||s.is(BlockTags.CHAINS))return OPEN;
        return s.getCollisionShape(EmptyBlockGetter.INSTANCE,BlockPos.ZERO).isEmpty()?OPEN:SOLID;
    }
    /** Residents open these themselves; iron doors, gates and trapdoors do not count as an entrance. */
    public static boolean entrance(BlockState s){return s.getBlock() instanceof DoorBlock&&s.is(BlockTags.MOB_INTERACTABLE_DOORS);}
    static boolean furniture(BlockState s){return s.getBlock() instanceof BedBlock||s.getBlock() instanceof ChestBlock;}
}
