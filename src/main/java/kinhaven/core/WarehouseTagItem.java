package kinhaven.core;

import kinhaven.Tr;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.UseOnContext;

/** Sneak and use on a chest to register or unregister it. Not consumed. */
public final class WarehouseTagItem extends Item {
    /** Other blocks which can be registered. Answers in words, or null when it is none of them. */
    public interface Other {String toggle(ServerLevel level,net.minecraft.core.BlockPos at,java.util.UUID player,boolean operator);}
    public static Other other=(level,at,player,operator)->null;
    public WarehouseTagItem(Properties properties){super(properties);}
    @Override public InteractionResult useOn(UseOnContext context){
        if(context.getLevel() instanceof ServerLevel level&&context.getPlayer() instanceof ServerPlayer p){String said=other.toggle(level,context.getClickedPos(),p.getUUID(),p.canUseGameMasterBlocks());if(said!=null){p.sendSystemMessage(Tr.text(said));return InteractionResult.SUCCESS;}}
        if(!Warehouses.isChest(context.getLevel().getBlockState(context.getClickedPos())))return InteractionResult.PASS;
        if(context.getLevel() instanceof ServerLevel level&&context.getPlayer() instanceof ServerPlayer p){
            var result=Warehouses.get(level).toggle(context.getClickedPos(),p.getUUID(),p.canUseGameMasterBlocks());
            p.sendSystemMessage(Tr.text(switch(result){
                case ADDED->Tr.of("このチェストを倉庫に登録しました。");
                case REMOVED->Tr.of("倉庫の登録を外しました。中身はそのままです。");
                case NOT_CHEST->Tr.of("チェストではありません。");
                case OUTSIDE->Tr.of("村コアの範囲の外です。");
                case NOT_OWNER->Tr.of("この村の所有者ではないため変更できません。");
                case OTHER_VILLAGE->Tr.of("別の村の倉庫です。");
            }));
        }
        return InteractionResult.SUCCESS;
    }
}
