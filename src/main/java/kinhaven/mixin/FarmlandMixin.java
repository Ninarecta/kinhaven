package kinhaven.mixin;

import kinhaven.raid.RaidContent;
import kinhaven.work.WorkerBody;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.FarmlandBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A raid damages only the walls it reports, so raiders and guards do not trample fields. Nor do residents and captives: the plant they lose would leave seeds which no book knows. */
@Mixin(FarmlandBlock.class)
abstract class FarmlandMixin {
    @Inject(method="fallOn",at=@At("HEAD"),cancellable=true)
    private void colony$keepField(Level level,BlockState state,BlockPos pos,Entity entity,double distance,CallbackInfo info){if(entity instanceof Mob m&&(RaidContent.isFighter(m)||m.entityTags().contains(WorkerBody.TAG)||m.entityTags().contains(kinhaven.resident.Resident.CAPTIVE)))info.cancel();}
}
