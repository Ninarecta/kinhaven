package kinhaven.core;

/** Inclusive horizontal rectangle. Villages cover the full world height. */
public record VillageArea(int minX,int minZ,int maxX,int maxZ) {
    /** 97 x 97 blocks around the core. */
    public static final int CORE_RADIUS=48;
    public static VillageArea around(int x,int z,int radius){return new VillageArea(x-radius,z-radius,x+radius,z+radius);}
    public boolean contains(int x,int z){return x>=minX&&x<=maxX&&z>=minZ&&z<=maxZ;}
    public boolean overlaps(VillageArea o){return minX<=o.maxX&&maxX>=o.minX&&minZ<=o.maxZ&&maxZ>=o.minZ;}
    @Override public String toString(){return "X "+minX+"～"+maxX+" / Z "+minZ+"～"+maxZ;}
}
