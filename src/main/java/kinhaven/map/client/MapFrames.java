package kinhaven.map.client;

import net.minecraft.client.Minecraft;

/** Decides for which frames the world behind the open map is drawn. Ten times a second is enough to keep it up to date for the moment the map is closed. */
public final class MapFrames {
    private static final long GAP=100_000_000L;
    private static long last;private static boolean world=true;
    /** For measuring only: draw the world for every frame, as without the map; and the number of all frames. */
    static boolean always;static volatile int count,worlds;
    private MapFrames(){}
    public static void next(){
        count++;Minecraft m=Minecraft.getInstance();long now=System.nanoTime();
        world=always||!(m.gui.screen() instanceof MapScreen)||m.gui.overlay()!=null||now-last>=GAP;if(world){last=now;worlds++;}
    }
    public static boolean world(){return world;}
}
