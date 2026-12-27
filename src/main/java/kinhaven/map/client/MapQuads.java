package kinhaven.map.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import kinhaven.mixin.MapGuiMixin;
import java.util.Arrays;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import net.minecraft.resources.Identifier;

/** Many shapes with four corners of one kind, drawn as a single element, in the order they were added. */
final class MapQuads implements GuiElementRenderState {
    private final GuiPipeline pipeline;private final TextureSetup texture;private final boolean textured;private final ScreenRectangle bounds;private float[] corners=new float[512];private int[] colors=new int[64];private int size;
    private MapQuads(GuiPipeline pipeline,TextureSetup texture,boolean textured,int width,int height){this.pipeline=pipeline;this.texture=texture;this.textured=textured;bounds=new ScreenRectangle(0,0,width,height);}
    static MapQuads plain(int width,int height){return new MapQuads(GuiPipeline.DEFAULT,TextureSetup.noTexture(),false,width,height);}
    /** Each rectangle shows the whole picture. */
    static MapQuads picture(Identifier id,int width,int height){var t=Minecraft.getInstance().getTextureManager().getTexture(id);return new MapQuads(GuiPipeline.TEXTURED,TextureSetup.singleTexture(t.textureView(),t.sampler()),true,width,height);}
    int size(){return size;}
    void add(int x0,int y0,int x1,int y1,int color){add(x0,y0,x0,y1,x1,y1,x1,y0,color);}
    /** Corners against the clock, as the game wants them. */
    private void add(double ax,double ay,double bx,double by,double cx,double cy,double dx,double dy,int color){
        if(size==colors.length){colors=Arrays.copyOf(colors,size*2);corners=Arrays.copyOf(corners,size*16);}
        int i=size*8;corners[i]=(float)ax;corners[i+1]=(float)ay;corners[i+2]=(float)bx;corners[i+3]=(float)by;corners[i+4]=(float)cx;corners[i+5]=(float)cy;corners[i+6]=(float)dx;corners[i+7]=(float)dy;colors[size++]=color;
    }
    void outline(int x0,int y0,int x1,int y1,int color){add(x0,y0,x1,y0+1,color);add(x0,y1-1,x1,y1,color);add(x0,y0+1,x0+1,y1-1,color);add(x1-1,y0+1,x1,y1-1,color);}
    void icon(double x,double y,int s,int color){int left=(int)Math.floor(x-s/2.0+.5),top=(int)Math.floor(y-s/2.0+.5);add(left,top,left+s,top+s,color);}
    void line(double ax,double ay,double bx,double by,double wide,int color){double dx=bx-ax,dy=by-ay,l=Math.hypot(dx,dy);if(l<1e-6)return;double nx=dy/l*wide/2,ny=-dx/l*wide/2;add(ax+nx,ay+ny,ax-nx,ay-ny,bx-nx,by-ny,bx+nx,by+ny,color);}
    /** An arrowhead whose middle is at x, y, pointing along dx, dy (length 1). */
    void arrow(double x,double y,double dx,double dy,double s,int color){add(x+dx*s,y+dy*s,x-dx*s*.8+dy*s*.75,y-dy*s*.8-dx*s*.75,x-dx*s*.35,y-dy*s*.35,x-dx*s*.8-dy*s*.75,y-dy*s*.8+dx*s*.75,color);}
    void draw(GuiGraphicsExtractor g){if(size>0)((MapGuiMixin)g).colony$guiRenderState().addGuiElement(this);}
    @Override public void buildVertices(VertexConsumer v){long from=System.nanoTime();for(int q=0;q<size;q++){int i=q*8,c=colors[q];point(v,i,0,0,c);point(v,i+2,0,1,c);point(v,i+4,1,1,c);point(v,i+6,1,0,c);}if(MapScreen.spent!=null)MapScreen.spent[4]+=System.nanoTime()-from;}
    private void point(VertexConsumer v,int i,int tx,int ty,int color){v.addVertex(corners[i],corners[i+1],0);if(textured)v.setUv(tx,ty);v.setColor(color);}
    @Override public GuiPipeline pipeline(){return pipeline;}
    @Override public TextureSetup textureSetup(){return texture;}
    @Override public ScreenRectangle scissorArea(){return null;}
    @Override public ScreenRectangle bounds(){return bounds;}
}
