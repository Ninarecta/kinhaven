package kinhaven.map;

/** Every number which decides how much the map sends, and how often. */
public final class MapRules {
    private MapRules(){}
    /** Side of one coloured square, equal to the spacing of remote villages. */
    public static final int CELL=2048;
    /** Up to these distances from the player (blocks), a village is looked at again after so many ticks. */
    public static final int NEAR=8000,MIDDLE=32000;
    public static final int NEAR_TICKS=20,MIDDLE_TICKS=100,FAR_TICKS=600;
    /** Villages are gone through once per second, and sooner after the view moved, but not more often than this. */
    public static final int SWEEP_TICKS=20,VIEW_GAP=4;
    /** Per player and tick at most. What is left over follows in the next tick. */
    public static final int SCAN_PER_TICK=4000,MARKS_PER_PACKET=400;
    /** Caravans told in one message, and known to one player at a time. */
    public static final int TRIPS_PER_PACKET=400,TRIPS_PER_PLAYER=4000;
    /** Blocks per screen unit up to which single caravans are shown. Farther out there are only the lines of the routes. */
    public static final int TRIP_SCALE=100;
    /** Ticks between two messages about remote raids to those without an open map, and for which a finished raid stays on the map. */
    public static final int NEWS_TICKS=100,AFTERMATH_TICKS=6000;
    /** Ticks between two orders of one player. */
    public static final int ORDER_GAP=10;
    /** Widest range a player may ask for, and the farthest coordinate. */
    public static final int MAX_SPAN=400_000,EDGE=30_000_000;
    /** Kinds of items listed for one core village. */
    public static final int MAX_STACKS=12;

    public static int interval(double distance){return distance<=NEAR?NEAR_TICKS:distance<=MIDDLE?MIDDLE_TICKS:FAR_TICKS;}
    public static int cell(int block){return Math.floorDiv(block,CELL);}
}
