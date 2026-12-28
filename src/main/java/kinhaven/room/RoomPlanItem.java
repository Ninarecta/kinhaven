package kinhaven.room;

import kinhaven.Tr;
import kinhaven.core.CoreVillage;
import kinhaven.core.CoreVillages;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;

/** Use on a floor, wall or bed to have the space in front of it examined. Not consumed, open to everybody. */
public final class RoomPlanItem extends Item {
    public RoomPlanItem(Properties properties){super(properties);}
    @Override public InteractionResult useOn(UseOnContext c){
        if(c.getLevel() instanceof ServerLevel l&&c.getPlayer() instanceof ServerPlayer p){
            BlockPos clicked=c.getClickedPos();CoreVillage v=l.dimension()==Level.OVERWORLD?CoreVillages.get(l).activeContaining(clicked):null;
            if(v==null)p.sendSystemMessage(Tr.text(Tr.of("村コアの範囲の中で使ってください。")));
            else{
                BlockPos start=Part.of(l.getBlockState(clicked))==Part.OPEN?clicked:clicked.relative(c.getClickedFace());
                if(Part.of(l.getBlockState(start))!=Part.OPEN)start=clicked.above();
                BlockPos from=start;if(p.isSecondaryUseActive()&&hall.use(l,v,from,p))return InteractionResult.SUCCESS;RoomKeeper k=RoomKeeper.get(l);k.ask(v,from,a->{if(!p.isRemoved())answer(l,k,v,from,a,p);});
            }
        }
        return InteractionResult.SUCCESS;
    }
    /** Makes a room a hall. False where there is no lectern. */
    public interface Hall{boolean use(ServerLevel l,CoreVillage v,BlockPos open,ServerPlayer p);}
    public static Hall hall=(l,v,at,p)->false;
    /** What a room with a lectern still lacks to be a hall, or null for any other room. */
    public interface About{String of(ServerLevel l,CoreVillage v,BlockPos open);}
    public static About about=(l,v,at)->null;
    private static void answer(ServerLevel l,RoomKeeper k,CoreVillage v,BlockPos from,RoomKeeper.Answer a,ServerPlayer p){
        if(a.status()!=Room.Status.OK){
            p.sendSystemMessage(Tr.text(Tr.of("部屋になっていません: %s",RoomKeeper.reason(a.status(),a.at(),0))));
            if(a.at()!=null)l.sendParticles(ParticleTypes.HAPPY_VILLAGER,a.at().getX()+.5,a.at().getY()+.5,a.at().getZ()+.5,30,.3,.3,.3,0);
            return;
        }
        Room.Kind kind=!a.beds().isEmpty()?Room.Kind.BEDROOM:!a.chests().isEmpty()?Room.Kind.STORAGE:Room.Kind.EMPTY;Room known=k.roomAt(from);
        p.sendSystemMessage(Tr.text(Tr.of("%s%sです。%s%s",RoomKeeper.kindName(kind),known==null?"":" #"+known.id,RoomKeeper.contents(v,a.volume(),a.beds().size(),a.chests()),kind==Room.Kind.EMPTY?Tr.of("。ベッドを置くと寝室、チェストを置くと倉庫になります"):"")));String more=about.of(l,v,from);if(more!=null)p.sendSystemMessage(Tr.text(more));
    }
}
