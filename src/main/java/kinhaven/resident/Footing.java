package kinhaven.resident;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.PathFinder;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;

/** Residents would rather walk around than down a cliff from ledge to ledge, where a step too far is a deep fall. */
final class Footing extends GroundPathNavigation {
    /** As bad as so many more blocks on the way: a drop which hurts a little, and a drop onto a narrow ledge. */
    private static final float HURTS=4,LEDGE=24;
    /** Deeper than this below one's feet is a fall. */
    static final int DEEP=4;
    Footing(Mob m,Level l){super(m,l);}
    @Override protected PathFinder createPathFinder(int most){nodeEvaluator=new Steps();return new PathFinder(nodeEvaluator,most);}
    /** Blocks of air below this place, at most {@code most}. */
    static int depth(BlockGetter l,BlockPos.MutableBlockPos p,int x,int y,int z,int most){for(int k=0;k<most;k++){p.set(x,y-1-k,z);var s=l.getBlockState(p);if(!s.getFluidState().isEmpty()||!s.getCollisionShape(l,p).isEmpty())return k;}return most;}
    private static final class Steps extends WalkNodeEvaluator {
        private final BlockPos.MutableBlockPos at=new BlockPos.MutableBlockPos();
        @Override public int getNeighbors(Node[] out,Node from){
            int n=super.getNeighbors(out,from);for(int i=0;i<n;i++){Node to=out[i];if(tent(to)&&!tent(from)){to.costMalus=Math.max(to.costMalus,LEDGE);continue;}int drop=from.y-to.y;if(drop<2)continue;float bad=drop>=DEEP?HURTS:0;if(ledge(to))bad=LEDGE;to.costMalus=Math.max(to.costMalus,bad);}return n;
        }
        /** The cloth of a tent, which reaches the ground and is no way to go. */
        private boolean tent(Node n){var b=currentContext.level().getBlockState(at.set(n.x,n.y-1,n.z));if(b.getCollisionShape(currentContext.level(),at).isEmpty())b=currentContext.level().getBlockState(at.set(n.x,n.y,n.z));return b.is(net.minecraft.world.level.block.Blocks.WOOL_STAIRS.white())||b.is(net.minecraft.world.level.block.Blocks.WOOL_STAIRS.lightGray());}
        private boolean ledge(Node n){
            var l=currentContext.level();for(int x=-1;x<=1;x++)for(int z=-1;z<=1;z++)if((x!=0||z!=0)&&depth(l,at,n.x+x,n.y+1,n.z+z,DEEP+2)>DEEP+1)return true;return false;
        }
    }
}
