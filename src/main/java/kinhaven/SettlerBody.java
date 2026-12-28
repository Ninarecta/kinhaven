package kinhaven;

import kinhaven.raid.Refugee;
import kinhaven.resident.Resident;
import kinhaven.room.Lodger;
import kinhaven.work.WorkerBody;
import java.util.UUID;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.Vec3;

/** Lets work, rooms and raids use a resident. */
final class SettlerBody implements WorkerBody,Lodger,Refugee {
    static final String TAG=WorkerBody.TAG;
    private final Resident v;private final int village;private final String name;
    SettlerBody(Resident v,int village,String name){this.v=v;this.village=village;this.name=name;}
    @Override public String name(){return name;}
    @Override public int village(){return village;}
    @Override public BlockPos blockPosition(){return v.blockPosition();}
    @Override public BlockPos home(){return v.bed();}
    @Override public boolean moveIn(BlockPos bed){return v.claim(bed);}
    @Override public void moveOut(){v.leaveBed();}
    @Override public UUID id(){return v.getUUID();}
    @Override public Vec3 position(){return v.position();}
    @Override public Container pack(){return v.getInventory();}
    @Override public boolean sleeping(){return v.isSleeping();}
    @Override public boolean ready(){return mobile()&&!v.isSleeping()&&!v.resting()&&!v.threatened()&&v.quarry()==null&&!v.listening();}
    @Override public void guard(boolean yes){v.guard(yes);}
    @Override public boolean fit(){return mobile()&&!v.away()&&v.bold();}
    @Override public void hunt(net.minecraft.world.entity.LivingEntity foe){v.hunt(foe);}
    @Override public net.minecraft.world.entity.LivingEntity quarry(){return v.quarry();}
    @Override public void post(BlockPos at){v.post(at);}
    @Override public net.minecraft.world.entity.LivingEntity threat(){return v.threat();}
    @Override public void rouse(){v.stopSleeping();}
    @Override public boolean fighting(){return v.bold()&&(v.quarry()!=null||v.post()!=null);}
    @Override public boolean away(){return v.away();}
    @Override public void away(boolean yes){Settlers.away(v,village,yes);}
    @Override public kinhaven.resident.Race race(){return v.race();}
    @Override public double pace(){return v.race().speed;}
    @Override public boolean steady(){return !v.away()&&v.onGround()&&!v.isPassenger();}
    @Override public boolean canReach(BlockPos p){return v.canReach(p,1);}
    @Override public boolean dark(){return v.dark();}
    @Override public boolean gloomy(){return v.gloomy(v.blockPosition());}
    @Override public boolean canEnter(BlockPos p){return v.canReach(p,0);}
    @Override public void walkTo(BlockPos p,double times){v.go(p,.6*times,1);}
    @Override public void hurryTo(BlockPos p,double times){v.go(p,.75*times,1);}
    @Override public void run(BlockPos p,int near){v.go(p,.8,near);}
    @Override public void dare(boolean yes){v.daring=yes;}
    @Override public void wake(){v.stopSleeping();}
    @Override public boolean mobile(){return v.isAlive()&&!v.isRemoved()&&!v.isNoAi();}
    @Override public void weak(boolean yes){v.weak(yes);}
    @Override public boolean child(){return v.isBaby();}
    @Override public boolean listening(){return v.listening();}
    @Override public void put(BlockPos p){v.getNavigation().stop();v.teleportTo(p.getX()+.5,p.getY(),p.getZ()+.5);}
    @Override public net.minecraft.world.item.ItemStack tool(){return v.tool();}
    /** Falls to the ground with the rest when it dies. */
    @Override public void tool(net.minecraft.world.item.ItemStack s){v.lower();put(net.minecraft.world.entity.EquipmentSlot.MAINHAND,s);}
    @Override public net.minecraft.world.item.ItemStack worn(net.minecraft.world.entity.EquipmentSlot at){return v.getItemBySlot(at);}
    @Override public void put(net.minecraft.world.entity.EquipmentSlot at,net.minecraft.world.item.ItemStack s){v.setItemSlot(at,s);v.setGuaranteedDrop(at);}
    @Override public net.minecraft.world.item.ItemStack bow(){return v.bow();}
    @Override public void bow(net.minecraft.world.item.ItemStack s){v.bow(s);}
    @Override public void wear(int n){v.getMainHandItem().hurtAndBreak(n,v,net.minecraft.world.entity.EquipmentSlot.MAINHAND);}
    @Override public void halt(){v.halt();}
    @Override public void gesture(BlockPos at){v.lookAt(EntityAnchorArgument.Anchor.EYES,Vec3.atCenterOf(at));v.swing(InteractionHand.MAIN_HAND,v.getMainHandItem().getInteractAnimation(),true);}
}
