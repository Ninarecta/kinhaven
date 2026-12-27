package kinhaven.resident;

import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.MobCategory;

/** Registers residents, and takes over those which older versions saved as villagers of MCA Reborn. */
public final class ResidentContent {
    private ResidentContent(){}
    public static final Identifier ID=Identifier.fromNamespaceAndPath("kinhaven","resident");
    public static final EntityType<Resident> TYPE=Registry.register(BuiltInRegistries.ENTITY_TYPE,ID,
        EntityType.Builder.<Resident>of(Resident::new,MobCategory.MISC).sized(.6F,1.8F).eyeHeight(1.62F).clientTrackingRange(10).noLootTable().build(ResourceKey.create(Registries.ENTITY_TYPE,ID)));
    private static final List<Resident> STRAYS=new ArrayList<>();
    public static void init(java.util.function.Predicate<Entity> ours){
        FabricDefaultAttributeRegistry.register(TYPE,Resident.attributes());
        // With MCA installed its villagers stay what they are.
        if(FabricLoader.getInstance().isModLoaded("mca"))return;
        for(String id:List.of("male_villager","female_villager"))BuiltInRegistries.ENTITY_TYPE.addAlias(Identifier.fromNamespaceAndPath("mca",id),ID);
        ServerEntityEvents.ENTITY_LOAD.register((e,l)->{if(e instanceof Resident r&&r.origin!=null){if(ours.test(r))r.origin=null;else STRAYS.add(r);}});
        ServerTickEvents.END_LEVEL_TICK.register(l->{if(!STRAYS.isEmpty()){for(Resident r:List.copyOf(STRAYS))if(r.level()==l){STRAYS.remove(r);if(!r.isRemoved())villager(l,r);}}});
        ServerLifecycleEvents.SERVER_STOPPED.register(s->STRAYS.clear());
    }
    /** MCA had made these out of ordinary villagers, so they become ordinary villagers again. */
    private static void villager(ServerLevel l,Resident r){
        var v=EntityTypes.VILLAGER.create(l,EntitySpawnReason.CONVERSION);if(v==null)return;
        v.snapTo(r.getX(),r.getY(),r.getZ(),r.getYRot(),r.getXRot());v.setAge(r.getAge());v.setCustomName(r.getCustomName());v.setCustomNameVisible(r.isCustomNameVisible());v.setPersistenceRequired();
        r.origin.data().ifPresent(d->{v.setVillagerData(d);v.setVillagerDataFinalized(true);});v.setVillagerXp(r.origin.xp());
        for(var s:r.getInventory().removeAllItems()){var rest=v.getInventory().addItem(s);if(!rest.isEmpty())r.spawnAtLocation(l,rest);}
        if(l.addFreshEntity(v))r.discard();
    }
    public static Resident spawn(ServerLevel l,BlockPos at,Race race,boolean female){return spawn(l,at.getX()+.5,at.getY(),at.getZ()+.5,race,female);}
    public static Resident spawn(ServerLevel l,double x,double y,double z,Race race,boolean female){
        Resident r=TYPE.create(l,EntitySpawnReason.COMMAND);if(r==null)throw new IllegalStateException("Resident factory failed");
        r.snapTo(x,y,z,l.getRandom().nextFloat()*360,0);r.look(race,female,Resident.variantOf(r.getUUID()));
        if(!l.addFreshEntity(r))throw new IllegalStateException("Resident spawn failed");return r;
    }
}
