package kinhaven.core;
import kinhaven.Tr;

/** Inclusive horizontal rectangle. Villages cover the full world height. */
public record VillageArea(int minX,int minZ,int maxX,int maxZ) {
    /** What a new village has around its core, 97 x 97 blocks, and the most it can grow to. */
    public static final int CORE_RADIUS=48,WIDEST=80;
    public static VillageArea around(int x,int z,int radius){return new VillageArea(x-radius,z-radius,x+radius,z+radius);}
    public boolean contains(int x,int z){return x>=minX&&x<=maxX&&z>=minZ&&z<=maxZ;}
    public boolean overlaps(VillageArea o){return minX<=o.maxX&&maxX>=o.minX&&minZ<=o.maxZ&&maxZ>=o.minZ;}
    @Override public String toString(){return Tr.of("X %s～%s / Z %s～%s",minX,maxX,minZ,maxZ);}
}
