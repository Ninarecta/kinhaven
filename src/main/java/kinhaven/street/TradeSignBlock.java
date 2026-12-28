package kinhaven.street;

import kinhaven.Tr;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

/** Where it stands in a village, merchants from other villages come to. */
public final class TradeSignBlock extends StreetContent.Decor {
    TradeSignBlock(Properties p,double[]... boxes){super(p,boxes);}
    @Override public void setPlacedBy(Level level,BlockPos pos,BlockState state,LivingEntity by,ItemStack stack){
        super.setPlacedBy(level,pos,state,by,stack);if(level instanceof ServerLevel l&&by instanceof ServerPlayer p)p.sendSystemMessage(Tr.text(Post.choose(l,pos,p)));
    }
    @Override protected InteractionResult useWithoutItem(BlockState state,Level level,BlockPos pos,Player player,BlockHitResult hit){
        if(level instanceof ServerLevel l&&player instanceof ServerPlayer p)p.sendSystemMessage(Tr.text(Post.choose(l,pos,p)));return InteractionResult.SUCCESS;
    }
}
