package kinhaven.trade;

import kinhaven.Tr;
import kinhaven.build.Study;

/** What a caravan goes with. New ones come last: trips are saved by number. */
public enum Ride {
    WALK(Tr.of("徒歩"),1,1,4,0,null,"",""),CART(Tr.of("荷馬車"),1,2,4,0,Study.CART,"cart_shed",Tr.of("荷車置き場")),SHIP(Tr.of("帆船"),1.5,4,8,0,Study.SHIP,"dock",Tr.of("桟橋")),AIRSHIP(Tr.of("飛行船"),3,2,16,8,Study.AIRSHIP,"sky_tower",Tr.of("発着塔"));
    public final String label,design,place;public final double speed;/** How many times the load of somebody on foot. */ public final int load;/** One in so many is attacked. */ public final int danger;/** Coal for each round. */ public final int coal;public final Study study;
    Ride(String label,double speed,int load,int danger,int coal,Study study,String design,String place){this.label=label;this.speed=speed;this.load=load;this.danger=danger;this.coal=coal;this.study=study;this.design=design;this.place=place;}
    public static Ride of(int i){return i>=0&&i<values().length?values()[i]:WALK;}
    /** Which one this building is for, or null. */
    public static Ride at(String design){if(design.startsWith("mooring"))return SHIP;if(design.startsWith("air_pad"))return AIRSHIP;for(Ride r:values())if(!r.design.isEmpty()&&design.startsWith(r.design))return r;return null;}
    /** Out of the name under which a village keeps a station: the second ship is SHIP#2. Null for other buildings. */
    public static Ride key(String s){int i=s.indexOf('#');String k=i<0?s:s.substring(0,i);for(Ride r:values())if(r.name().equals(k))return r;return null;}
    /** So many of this at once. */
    public int most(Wares.Ware w){return w.load()*load;}
}
