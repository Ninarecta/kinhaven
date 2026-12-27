package kinhaven.mixin;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Lets the map hand over many rectangles as one element. One by one, the game compares each with all others, which is slow for a thousand villages. */
@Mixin(GuiGraphicsExtractor.class)
public interface MapGuiMixin {
    @Accessor("guiRenderState") GuiRenderState colony$guiRenderState();
}
