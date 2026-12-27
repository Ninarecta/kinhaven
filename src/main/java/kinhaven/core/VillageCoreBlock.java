package kinhaven.core;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

public final class VillageCoreBlock extends Block {
    public VillageCoreBlock(Properties properties){super(properties);}
    @Override public void setPlacedBy(Level level,BlockPos pos,BlockState state,LivingEntity by,ItemStack stack){
        super.setPlacedBy(level,pos,state,by,stack);
        if(level instanceof ServerLevel server&&by instanceof ServerPlayer player)CoreContent.found(server,pos,player);
    }
    @Override protected InteractionResult useWithoutItem(BlockState state,Level level,BlockPos pos,Player player,BlockHitResult hit){
        if(level instanceof ServerLevel server&&player instanceof ServerPlayer p){
            CoreVillage v=CoreVillages.get(server).activeAtCore(pos);
            // A core put down by a command has no village yet; the first player to use it founds one.
            if(v==null)CoreContent.found(server,pos,p);else if(!CoreContent.shown.show(server,v,p))CoreContent.describe(server,v).forEach(p::sendSystemMessage);
        }
        return InteractionResult.SUCCESS;
    }
    @Override protected void affectNeighborsAfterRemoval(BlockState state,ServerLevel level,BlockPos pos,boolean moved){
        super.affectNeighborsAfterRemoval(state,level,pos,moved);
        CoreVillages data=CoreVillages.get(level);CoreVillage v=data.activeAtCore(pos);if(v!=null)data.dissolve(v);
    }
}
