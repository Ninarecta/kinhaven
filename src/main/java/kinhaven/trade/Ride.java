package kinhaven.trade;

import kinhaven.build.Study;

/** What a caravan goes with. New ones come last: trips are saved by number. */
public enum Ride {
    WALK("徒歩",1,1,4,0,null,"",""),CART("荷馬車",1,2,4,0,Study.CART,"cart_shed","荷車置き場"),SHIP("帆船",1.5,4,8,0,Study.SHIP,"dock","桟橋"),AIRSHIP("飛行船",3,2,16,8,Study.AIRSHIP,"sky_tower","発着塔");
    public final String label,design,place;public final double speed;/** How many times the load of somebody on foot. */ public final int load;/** One in so many is attacked. */ public final int danger;/** Coal for each round. */ public final int coal;public final Study study;
    Ride(String label,double speed,int load,int danger,int coal,Study study,String design,String place){this.label=label;this.speed=speed;this.load=load;this.danger=danger;this.coal=coal;this.study=study;this.design=design;this.place=place;}
    public static Ride of(int i){return i>=0&&i<values().length?values()[i]:WALK;}
    /** Which one this building is for, or null. */
    public static Ride at(String design){for(Ride r:values())if(!r.design.isEmpty()&&design.startsWith(r.design))return r;return null;}
    /** So many of this at once. */
    public int most(Wares.Ware w){return w.load()*load;}
}
