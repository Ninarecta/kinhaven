package kinhaven.map.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import java.nio.ByteOrder;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.ExternalTextureProvider;
import net.minecraft.client.renderer.texture.TextureResources;
import net.minecraft.resources.Identifier;

/** A picture which the map paints itself and may paint again. */
final class LivePicture {
    private final Identifier id;private final NativeImage pixels;private final TextureResources texture;
    LivePicture(Identifier id,int size){this(id,size,size);}
    LivePicture(Identifier id,int width,int height){
        this.id=id;pixels=new NativeImage(width,height,true);texture=TextureResources.from2dImage(id::toString,pixels,RenderSystem.getSamplerCache().getRepeat(FilterMode.NEAREST));
        Minecraft.getInstance().getTextureManager().registerProvider(id,new ExternalTextureProvider(texture));
    }
    /** Points as red, green, blue and alpha bytes. */
    void paint(int[] points){
        pixels.getPixelBytes().order(ByteOrder.LITTLE_ENDIAN).asIntBuffer().put(points);pixels.writeToGpuTexture(RenderSystem.getDevice().createCommandEncoder(),texture.texture());
    }
    int point(int x,int z){return pixels.getPixelsABGR()[z*pixels.getWidth()+x];}
    /** The game does not close what somebody else has made. */
    void close(){Minecraft.getInstance().getTextureManager().release(id);texture.close();pixels.close();}
}
