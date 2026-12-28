package kinhaven.raid;

import java.util.UUID;
import net.minecraft.core.BlockPos;

/** A loaded resident, as far as its escape is concerned. The only link from raids to the entity mod is an implementation of this. */
public interface Refugee {
    UUID id();
    String name();
    int village();
    BlockPos blockPosition();
    /** Bed head it regards as its own, or null. */
    BlockPos home();
    boolean sleeping();
    void wake();
    /** Able to walk at all, so that waiting for it makes sense. */
    boolean mobile();
    boolean steady();
    /** With a caravan, and so not in the village. */
    default boolean away(){return false;}
    /** Goes for the raiders instead of hiding. */
    default boolean fighting(){return false;}
    /** One route query, to the very place: one step beside it may be the far side of a wall. Callers must budget it. */
    boolean canEnter(BlockPos target);
    /** Whether it jumps down farther than it would by itself, at the price of a bruise. */
    default void dare(boolean yes){}
    void run(BlockPos target,int near);
    void halt();
}
