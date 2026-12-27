package kinhaven.mixin;

import kinhaven.raid.RaidContent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Mob;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Raiders and guards come from nowhere, so they leave nothing but what they took. */
@Mixin(Mob.class)
abstract class FighterLootMixin {
    @Inject(method="dropFromLootTable",at=@At("HEAD"),cancellable=true)
    private void colony$noLoot(ServerLevel level,DamageSource source,boolean byPlayer,CallbackInfo info){if(RaidContent.isFighter((Mob)(Object)this))info.cancel();}
}
