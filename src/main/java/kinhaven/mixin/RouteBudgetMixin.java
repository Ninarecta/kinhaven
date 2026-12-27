package kinhaven.mixin;

import kinhaven.work.WorkerBody;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Every door which opens or closes makes all residents with a way through it plan that way again, in the same tick.
 * Here only a few do so at once; the others go on along the old way and plan again in one of the next ticks, as the game does itself
 * for somebody who planned less than a second ago.
 */
@Mixin(PathNavigation.class)
abstract class RouteBudgetMixin {
    @Unique private static final int COLONY$PER_TICK=4;
    @Unique private static long colony$tick=-1;
    @Unique private static int colony$used;
    @Shadow @Final protected Mob mob;
    @Shadow @Final protected Level level;
    @Shadow protected boolean hasDelayedRecomputation;
    @Shadow protected long timeLastRecompute;
    @Inject(method="recomputePath",at=@At("HEAD"),cancellable=true)
    private void colony$takeTurns(CallbackInfo info){
        if(level.isClientSide()||!mob.entityTags().contains(WorkerBody.TAG)||level.getGameTime()-timeLastRecompute<=20)return;
        if(colony$tick!=level.getGameTime()){colony$tick=level.getGameTime();colony$used=0;}
        if(colony$used<COLONY$PER_TICK){colony$used++;return;}
        hasDelayedRecomputation=true;info.cancel();
    }
}
