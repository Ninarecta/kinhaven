package kinhaven.mixin;

import kinhaven.work.WorkerBody;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Two residents meeting in a doorway pass each other. Pushing, neither the one going in nor the one coming out would ever get through. */
@Mixin(Entity.class)
abstract class PushMixin {
    @Inject(method="push(Lnet/minecraft/world/entity/Entity;)V",at=@At("HEAD"),cancellable=true)
    private void colony$letPass(Entity other,CallbackInfo info){if(other.entityTags().contains(WorkerBody.TAG)&&((Entity)(Object)this).entityTags().contains(WorkerBody.TAG))info.cancel();}
}
