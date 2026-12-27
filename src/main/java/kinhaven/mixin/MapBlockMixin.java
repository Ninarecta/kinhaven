package kinhaven.mixin;

import kinhaven.map.client.TerrainRecorder;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Tells the map where the client has seen a block change. */
@Mixin(ClientLevel.class)
abstract class MapBlockMixin {
    @Inject(method="setBlocksDirty",at=@At("HEAD"))
    private void colony$map(BlockPos pos,BlockState before,BlockState after,CallbackInfo info){TerrainRecorder.changed((ClientLevel)(Object)this,pos);}
}
