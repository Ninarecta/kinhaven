package kinhaven.room;

import java.util.UUID;
import net.minecraft.core.BlockPos;

/** A loaded resident, as far as its bed is concerned. The only link from rooms to the entity mod is an implementation of this. */
public interface Lodger {
    UUID id();
    String name();
    int village();
    boolean sleeping();
    BlockPos blockPosition();
    /** Bed head it regards as its own, or null. */
    BlockPos home();
    /** Makes this bed its own. False when somebody else holds it. */
    boolean moveIn(BlockPos bed);
    /** Its bed no longer exists. */
    void moveOut();
}
