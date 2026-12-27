package kinhaven.mixin;

import kinhaven.room.RoomContent;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The game calls this for every block state set in a level, whoever sets it. It returns early for most blocks, hence HEAD. */
@Mixin(ServerLevel.class)
abstract class BlockChangeMixin {
    @Inject(method="updatePOIOnBlockStateChange",at=@At("HEAD"))
    private void kinhaven$roomChanged(BlockPos pos,BlockState before,BlockState after,CallbackInfo info){RoomContent.blockChanged((ServerLevel)(Object)this,pos,before,after);kinhaven.raid.RaidContent.blockChanged((ServerLevel)(Object)this,pos,before,after);}
}
