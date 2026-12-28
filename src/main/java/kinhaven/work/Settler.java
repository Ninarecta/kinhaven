package kinhaven.work;

import java.util.UUID;
import net.minecraft.nbt.CompoundTag;

/** Persistent record of one resident of a core village. */
public final class Settler {
    public final UUID id;public final String name;
    /** 5 to 20. Decides who farms first and how many plants one trip covers. */
    public final int farming;
    /** Chosen by the player. */
    public Role role=Role.ANY;
    /** Keeps its task whatever is asked of the others. */
    public boolean fixed;
    public double fullness=75;
    /** When it last had something it likes, by the clock of the world; or -1. */
    public long treat=-1;
    public long meals,harvested,delivered,sleptTicks,baked;
    /** Trees felled and blocks dug. */
    public long felled,mined;
    /** Pieces of buildings and tools. */
    public long built,crafted;
    public Settler(UUID id,String name,int farming){this.id=id;this.name=name;this.farming=farming;}
    CompoundTag save(){CompoundTag n=new CompoundTag();n.putString("id",id.toString());n.putString("name",name);n.putInt("farming",farming);n.putDouble("fullness",fullness);if(treat>=0)n.putLong("treat",treat);if(role!=Role.ANY)n.putString("role",role.name());if(fixed)n.putBoolean("fixed",true);n.putLongArray("counts",new long[]{meals,harvested,delivered,sleptTicks,baked,felled,mined,built,crafted});return n;}
    static Settler load(CompoundTag n){
        Settler s=new Settler(UUID.fromString(n.getString("id").orElseThrow()),n.getStringOr("name",""),n.getIntOr("farming",5));s.fullness=n.getDoubleOr("fullness",75);s.treat=n.getLongOr("treat",-1);s.fixed=n.getBooleanOr("fixed",false);n.getString("role").ifPresent(r->{for(Role x:Role.values())if(x.name().equals(r))s.role=x;});
        long[] c=n.getLongArray("counts").orElseGet(()->new long[4]);if(c.length>=4){s.meals=c[0];s.harvested=c[1];s.delivered=c[2];s.sleptTicks=c[3];if(c.length>4)s.baked=c[4];if(c.length>6){s.felled=c[5];s.mined=c[6];}if(c.length>8){s.built=c[7];s.crafted=c[8];}}return s;
    }
}
