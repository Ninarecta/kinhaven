package kinhaven.core;

import kinhaven.Tr;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/** Refuses the placement itself, so that neither the block nor the item is lost. */
public final class VillageCoreItem extends BlockItem {
    public VillageCoreItem(Block block,Properties properties){super(block,properties);}
    @Override protected boolean canPlace(BlockPlaceContext context,BlockState state){
        if(!super.canPlace(context,state))return false;
        if(!(context.getLevel() instanceof ServerLevel level))return true;
        String problem=CoreContent.placementProblem(level,context.getClickedPos());if(problem==null)return true;
        if(context.getPlayer() instanceof ServerPlayer p){p.sendSystemMessage(Tr.text(problem));p.containerMenu.sendAllDataToRemote();}
        return false;
    }
}
