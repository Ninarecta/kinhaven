package kinhaven.mixin;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import kinhaven.map.client.MapFrames;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.extract.LevelExtractor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The open map covers the whole window, so the world behind it needs not be drawn for every frame. Everything else of a frame stays as it is. */
@Mixin(GameRenderer.class)
abstract class MapWorldMixin {
    @Inject(method="extract",at=@At("HEAD")) private void colony$frame(DeltaTracker d,boolean advance,CallbackInfo i){MapFrames.next();}
    @WrapWithCondition(method="extract",at=@At(value="INVOKE",target="Lnet/minecraft/client/renderer/extract/LevelExtractor;extract(Lnet/minecraft/client/DeltaTracker;Lnet/minecraft/client/Camera;F)V"))
    private boolean colony$look(LevelExtractor l,DeltaTracker d,Camera c,float part){return MapFrames.world();}
    @WrapWithCondition(method="render",at=@At(value="INVOKE",target="Lnet/minecraft/client/renderer/GameRenderer;renderLevel()V"))
    private boolean colony$draw(GameRenderer r){return MapFrames.world();}
    /** The picture of the world in the list of worlds must not be taken from a frame without the world. */
    @WrapWithCondition(method="render",at=@At(value="INVOKE",target="Lnet/minecraft/client/renderer/GameRenderer;tryTakeScreenshotIfNeeded()V"))
    private boolean colony$icon(GameRenderer r){return MapFrames.world();}
}
