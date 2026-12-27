package kinhaven;

import java.util.Arrays;
import net.minecraft.nbt.CompoundTag;

/** Deterministic checks of raid accounting, queue catch-up, and interrupted-battle saves. */
public final class VillageRaidLogicCheck {
    public static void main(String[] args){
        EconomyState data=new EconomyState();data.addRemote(10,0,0);
        var weak=data.villageRaids.start(data,0,1);var strong=data.villageRaids.start(data,1,20);
        require(data.villageRaids.start(data,0,20)==weak,"Duplicate raid started");
        for(int i=0;i<40;i++)data.step();
        require(weak.attack<weak.initialAttack&&weak.defense<weak.initialDefense,"No numeric damage");
        EconomyState copy=EconomyState.load(data.save());
        for(int i=0;i<700;i++){data.step();copy.step();}
        require(data.villageRaids.defended>0&&data.villageRaids.sacked>0,"Both outcomes were not exercised");
        require(data.save().equals(copy.save()),"Resumed numeric simulation differs");
        long[] before=data.totals();int population=data.villages.get(0).population;
        data.villageRaids.finish(data,weak,false);
        require(Arrays.equals(before,data.totals())&&population==data.villages.get(0).population,"Losses applied twice");
        var interrupted=data.villageRaids.start(data,2,4);data.villageRaids.materialize(data,interrupted);
        interrupted.attack=27;interrupted.defense=35;
        EconomyState restored=EconomyState.load(data.save());var resumed=restored.villageRaids.get(interrupted.id);
        require(resumed.status==VillageRaids.Status.ACTIVE&&resumed.attack==27&&resumed.defense==35,"Reload healed or lost combat state");
        data.villageRaids.resume(data,interrupted);
        for(int i=0;i<1000;i++){data.step();restored.step();}
        require(data.villageRaids.get(interrupted.id).status==resumed.status&&Arrays.equals(data.totals(),restored.totals()),"Physical handoff accounting differs");
        CompoundTag legacy=data.save();legacy.remove("village_raids");require(EconomyState.load(legacy).villageRaids.started==0,"Old save incompatible");
        EconomyState burst=new EconomyState();burst.addRemote(10000,0,0);burst.eventBudget=128;
        require(burst.villageRaids.wave(burst,10000,4)==10000,"Wave count differs");
        for(int i=0;i<1600;i++)burst.step();
        require(burst.villageRaids.active.isEmpty()&&burst.villageRaids.completed==10000,"Burst did not finish");
        require(burst.villageRaids.maxDelay>0&&burst.villageRaids.history.size()==256,"Budget delay or bounded history missing");
        EconomyState concurrent=new EconomyState();concurrent.addRemote(10000,0,0);
        for(int i=0;i<30000;i++)concurrent.depart(i%10000,(i+1)%10000,1200);
        concurrent.scheduleBurst(concurrent.caravans.size());concurrent.villageRaids.wave(concurrent,10000,4);
        for(int i=0;i<1800;i++){concurrent.step();require(concurrent.lastDueProcessed<=128,"Shared event budget exceeded");}
        require(concurrent.villageRaids.completed==10000&&concurrent.resolved>=30000&&concurrent.delivered>=30000,"Concurrent caravan and village raids stalled");
        require(concurrent.villageRaids.maxDelay>78,"Concurrent backlog was not exercised");
        data.assertConservation();restored.assertConservation();burst.assertConservation();concurrent.assertConservation();
        System.out.println("Village raids verified: both outcomes, duplicate prevention, exactly-once losses, numeric and physical-save recovery, legacy saves, 10000 simultaneous raids, shared budget, conservation.");
        System.out.println("10000-raid deterministic queue max delay ticks="+burst.villageRaids.maxDelay);
        System.out.println("Concurrent 10000 village raids + 30000 caravan ambushes verified; shared budget <=128, conservation, eventual completion; village delay ticks="+concurrent.villageRaids.maxDelay);
    }
    private static void require(boolean value,String message){if(!value)throw new IllegalStateException(message);}
}
