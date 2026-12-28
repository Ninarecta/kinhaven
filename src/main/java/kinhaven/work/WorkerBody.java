package kinhaven.work;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.world.Container;
import net.minecraft.world.phys.Vec3;

/** Everything the work system needs from a loaded resident. The only link to the entity mod is an implementation of this. */
public interface WorkerBody {
    /** Entity tag of every resident of a core village. */
    String TAG="colony_settler";
    UUID id();
    Vec3 position();
    Container pack();
    boolean sleeping();
    /** Awake, unharmed and not on the entity's own rest schedule. */
    boolean ready();
    /** Standing, so that a route query is meaningful. */
    boolean steady();
    /** One route query. Callers must budget it. */
    boolean canReach(BlockPos target);
    /** Whether it stands in a dark cave. */
    default boolean gloomy(){return false;}
    /** Whether the way of the last {@link #canReach} leads through a dark cave. */
    default boolean dark(){return false;}
    default void walkTo(BlockPos target){walkTo(target,1);}
    /** So many times as fast as usual. */
    void walkTo(BlockPos target,double times);
    void halt();
    /** The same on a road. */
    default void hurryTo(BlockPos target,double times){walkTo(target,times);}
    /** Moves it there at once. Only for somebody who can not walk away. */
    void put(BlockPos target);
    void gesture(BlockPos at);
    /** Whether it fights for the village; told again and again. */
    default void guard(boolean yes){}
    /** Well enough to fight. */
    default boolean fit(){return false;}
    default void hunt(net.minecraft.world.entity.LivingEntity foe){}
    default net.minecraft.world.entity.LivingEntity quarry(){return null;}
    /** Where it waits for the other guards while it has nobody to fight, or null; told again and again. */
    default void post(BlockPos at){}
    /** The monster it is afraid of. */
    default net.minecraft.world.entity.LivingEntity threat(){return null;}
    /** Gets out of bed. */
    default void rouse(){}
    /** Nothing left in the stomach: slower, and wounds do not close. Told again every second. */
    void weak(boolean yes);
    default boolean near(BlockPos p){
        Vec3 v=position();double dx=p.getX()+.5-v.x,dz=p.getZ()+.5-v.z;return dx*dx+dz*dz<=2.2*2.2&&Math.abs(p.getY()-v.y)<=1.6;
    }
    default double distanceTo(BlockPos p){return Math.sqrt(p.distToCenterSqr(position()));}
    /** What it holds to work with. */
    default net.minecraft.world.item.ItemStack tool(){return net.minecraft.world.item.ItemStack.EMPTY;}
    default void tool(net.minecraft.world.item.ItemStack s){}
    /** So many blocks more; a tool breaks in the end. */
    default void wear(int n){}
    /** What it wears there, of {@link Gear#SLOTS}. */
    default net.minecraft.world.item.ItemStack worn(net.minecraft.world.entity.EquipmentSlot at){return net.minecraft.world.item.ItemStack.EMPTY;}
    default void put(net.minecraft.world.entity.EquipmentSlot at,net.minecraft.world.item.ItemStack s){}
    /** Carried besides the tool, and in its hands only while it shoots. */
    default net.minecraft.world.item.ItemStack bow(){return net.minecraft.world.item.ItemStack.EMPTY;}
    default void bow(net.minecraft.world.item.ItemStack s){}
    /** Its bed, or null. */
    default BlockPos home(){return null;}
    /** Talking with a player. */
    default boolean listening(){return false;}
    /** Eats and sleeps, but does not work yet. */
    default boolean child(){return false;}
    /** Which kind of people it belongs to, or null. */
    default kinhaven.resident.Race race(){return null;}
    /** With a caravan: still in the world, but not to be seen, hurt or spoken to. */
    default boolean away(){return false;}
    /** Alive, and not stopped by anything. */
    default boolean mobile(){return true;}
    /** Told again and again. Whoever comes back stands near the village core. */
    default void away(boolean yes){}
    /** How fast it travels, compared with others. */
    default double pace(){return 1;}
}
