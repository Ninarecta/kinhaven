package kinhaven.map.client;

import kinhaven.map.MapRules;

/** Converts between places in the world and places on the screen. Everything on the map goes through here, so that nothing can drift apart. */
public final class MapCamera {
    /** Blocks per screen unit, closest and farthest. */
    public static final double CLOSEST=.25,FARTHEST=256,STEP=Math.sqrt(2);
    /** The middle of the screen in the world. */
    public double x,z,scale=8;
    private int width=1,height=1;
    public void size(int width,int height){this.width=Math.max(1,width);this.height=Math.max(1,height);limit();}
    public void look(double x,double z){this.x=x;this.z=z;limit();}
    public double screenX(double worldX){return (worldX-x)/scale+width/2.0;}
    public double screenY(double worldZ){return (worldZ-z)/scale+height/2.0;}
    public double worldX(double screenX){return x+(screenX-width/2.0)*scale;}
    public double worldZ(double screenY){return z+(screenY-height/2.0)*scale;}
    /** Whole screen units. Two areas which touch in the world get the same number here, and so touch on the screen. */
    public int edgeX(double worldX){return whole(screenX(worldX));}
    public int edgeY(double worldZ){return whole(screenY(worldZ));}
    private static int whole(double d){return (int)Math.floor(Math.clamp(d,-1e6,1e6)+.5);}
    public void drag(double dx,double dy){look(x-dx*scale,z-dy*scale);}
    /** The place under the pointer stays under the pointer. */
    public void zoom(double steps,double screenX,double screenY){
        double wx=worldX(screenX),wz=worldZ(screenY);scale*=Math.pow(STEP,-steps);limit();
        look(wx-(screenX-width/2.0)*scale,wz-(screenY-height/2.0)*scale);
    }
    /** The whole view, widened to full squares, has to stay below what the server answers. */
    private void limit(){
        double widest=(MapRules.MAX_SPAN-2.0*MapRules.CELL)/Math.max(width,height);
        scale=Math.clamp(scale,CLOSEST,Math.min(FARTHEST,widest));x=Math.clamp(x,-MapRules.EDGE,MapRules.EDGE);z=Math.clamp(z,-MapRules.EDGE,MapRules.EDGE);
    }
    /** Distance between two lines of the grid: a power of two, and at least so many screen units wide. */
    public int grid(int least){int n=16;while(n/scale<least&&n<1<<22)n*=2;return n;}
}
