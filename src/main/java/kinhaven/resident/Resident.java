package kinhaven.resident;

import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import net.minecraft.core.BlockPos;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.SlotAccess;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.npc.villager.VillagerData;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;

/**
 * An inhabitant of a village. It walks where it is sent, goes to its own bed at night, opens and closes doors, runs from monsters
 * and hits back when cornered. What it works, eats and where it hides is decided elsewhere.
 * It is an AbstractVillager only so that raiders and zombies regard it as prey.
 */
public final class Resident extends AbstractVillager {
    /** Ticks of the day. */
    public static final int BEDTIME=12000,DAY=24000;
    static final int PACK=27,REACH=96;
    private static final EntityDataAccessor<Integer> RACE=SynchedEntityData.defineId(Resident.class,EntityDataSerializers.INT),LOOK=SynchedEntityData.defineId(Resident.class,EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> AWAY=SynchedEntityData.defineId(Resident.class,EntityDataSerializers.BOOLEAN);
    /** What a player hears who speaks to a resident. */
    public static BiConsumer<Resident,Player> talk=(r,p)->{};

    /** Told when a child is grown up. */
    public static java.util.function.Consumer<Resident> grown=r->{};

    private final SimpleContainer pack=new SimpleContainer(PACK);
    private final Set<BlockPos> doors=new HashSet<>();
    private BlockPos bed;
    /** Whether somebody else decides where to hide. */
    BooleanSupplier alarm=()->false;
    Errand errand;LivingEntity threat;long wokenAt=-1000;private long struckAt;
    /** A route found by a query is walked without searching again. */
    private Path found;private BlockPos foundTo,foundFrom;private int foundNear;private long foundAt;
    /** Set while a villager of MCA Reborn is read which never belonged to a colony. */
    Origin origin;
    record Origin(Optional<VillagerData> data,int xp){}
    record Errand(BlockPos to,double speed,int near){}

    public Resident(EntityType<? extends Resident> type,Level level){super(type,level);setPersistenceRequired();}
    public static AttributeSupplier.Builder attributes(){return Mob.createMobAttributes().add(Attributes.MAX_HEALTH,20).add(Attributes.MOVEMENT_SPEED,.5).add(Attributes.ATTACK_DAMAGE,3);}
    @Override protected void registerGoals(){
        goalSelector.addGoal(0,new FloatGoal(this));
        goalSelector.addGoal(1,new ResidentGoals.Fight(this));
        goalSelector.addGoal(2,new ResidentGoals.Hunt(this));
        goalSelector.addGoal(2,new ResidentGoals.Flee(this));
        goalSelector.addGoal(3,new ResidentGoals.Listen(this));
        goalSelector.addGoal(4,new ResidentGoals.Go(this));
        goalSelector.addGoal(5,new ResidentGoals.Rest(this));
        goalSelector.addGoal(8,new ResidentGoals.Stroll(this));
        goalSelector.addGoal(9,new LookAtPlayerGoal(this,Player.class,6));
        goalSelector.addGoal(10,new RandomLookAroundGoal(this));
    }
    @Override protected PathNavigation createNavigation(Level level){var n=new GroundPathNavigation(this,level);n.setCanOpenDoors(true);n.setCanFloat(true);n.setRequiredPathLength(REACH);return n;}

    // ---- looks ----
    @Override protected void defineSynchedData(SynchedEntityData.Builder b){super.defineSynchedData(b);b.define(RACE,0);b.define(LOOK,0);b.define(AWAY,false);}
    public Race race(){return Race.of(entityData.get(RACE));}
    public boolean female(){return (entityData.get(LOOK)&1)!=0;}
    /** Hair and clothes. */
    public int variant(){return entityData.get(LOOK)>>1;}
    public void look(Race race,boolean female,int variant){entityData.set(RACE,race.ordinal());entityData.set(LOOK,variant<<1|(female?1:0));}
    public static int variantOf(java.util.UUID id){return Math.floorMod(id.hashCode(),4);}

    /** A captive is no part of the village: it neither works nor hides, and nobody takes it for an enemy or prey. */
    public static final String CAPTIVE="colony_captive";
    public boolean captive(){return entityTags().contains(CAPTIVE);}
    /** Travels with a caravan. It keeps its place in the world, so that it can never be lost or doubled, but nobody sees, meets or hurts it there. */
    public boolean away(){return entityData.get(AWAY);}
    public void away(boolean yes){
        entityData.set(AWAY,yes);setNoAi(yes);if(!yes)return;
        if(isSleeping())stopSleeping();halt();partner=null;threat=null;setLastHurtByMob(null);getNavigation().stop();setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
    }
    @Override public void onSyncedDataUpdated(EntityDataAccessor<?> key){super.onSyncedDataUpdated(key);if(AWAY.equals(key))blocksBuilding=!away();}
    @Override public boolean isPickable(){return !away()&&super.isPickable();}
    @Override public boolean isPushable(){return !away()&&super.isPushable();}
    @Override public boolean isAttackable(){return !away()&&super.isAttackable();}
    @Override public boolean isIgnoringBlockTriggers(){return away()||super.isIgnoringBlockTriggers();}
    /** Raiders shoot past it at others, and it has little health left: what mobs fight out among themselves does it no harm. */
    @Override public boolean isInvulnerableTo(ServerLevel l,DamageSource source){return away()&&!source.is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY)||captive()&&source.getEntity() instanceof Mob||super.isInvulnerableTo(l,source);}
    @Override public boolean canBeSeenAsEnemy(){return !captive()&&!away()&&super.canBeSeenAsEnemy();}

    // ---- orders ----
    public void alarm(BooleanSupplier alarm){this.alarm=alarm;}
    public boolean resting(){long now=level().getOverworldClockTime()%DAY;return now>=BEDTIME||!guard&&lurking&&now<LATE&&isSleeping();}
    /** Monsters of the night still stand about in the morning: whoever sleeps stays in bed until they are gone, but not forever. */
    private static final int LATE=3000;private boolean lurking;
    private boolean lurking(ServerLevel l){return !l.getEntitiesOfClass(Mob.class,getBoundingBox().inflate(24,8,24),m->m instanceof Enemy&&m.isAlive()&&!(m instanceof net.minecraft.world.entity.monster.Creeper)&&l.canSeeSky(m.blockPosition())).isEmpty();}
    /** A tree may grow where somebody stands. */
    private void free(ServerLevel l){
        for(BlockPos p:BlockPos.withinManhattan(blockPosition(),2))if(l.getBlockState(p.below()).isFaceSturdy(l,p.below(),net.minecraft.core.Direction.UP)&&l.noCollision(this,getDimensions(getPose()).makeBoundingBox(p.getX()+.5,p.getY(),p.getZ()+.5))){teleportTo(p.getX()+.5,p.getY(),p.getZ()+.5);getNavigation().stop();return;}
    }
    /** Not saved: whoever keeps the records says it again. */
    public void weak(boolean yes){
        var speed=getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED);if(speed==null||yes==speed.hasModifier(WEAK))return;
        if(yes)speed.addTransientModifier(new net.minecraft.world.entity.ai.attributes.AttributeModifier(WEAK,-.4,net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));else speed.removeModifier(WEAK);
    }
    public boolean weak(){var speed=getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED);return speed!=null&&speed.hasModifier(WEAK);}
    private static final net.minecraft.resources.Identifier WEAK=net.minecraft.resources.Identifier.fromNamespaceAndPath("kinhaven","hungry");
    public boolean threatened(){return threat!=null;}
    /** Whoever it is talking with, for a few seconds after the last word. Danger ends a talk. */
    Player partner;private long heardAt;
    public void listen(Player p){partner=p;heardAt=level().getGameTime();}
    public boolean listening(){
        if(partner==null)return false;
        if(!partner.isAlive()||partner.isRemoved()||level().getGameTime()-heardAt>200||distanceToSqr(partner)>49||threat!=null||foe()!=null||alarm.getAsBoolean())partner=null;return partner!=null;
    }
    /** The next stop on the way to a place which is too far for one search; the place itself for all others. */
    public interface Guide{BlockPos next(ServerLevel l,net.minecraft.world.phys.Vec3 from,BlockPos to);}
    public static Guide guide=(l,from,to)->to;
    BlockPos next(BlockPos to){return level() instanceof ServerLevel l?guide.next(l,position(),to):to;}
    /** One route search, to be budgeted by the caller. */
    public boolean canReach(BlockPos goal,int close){
        BlockPos to=next(goal);int near=to.equals(goal)?close:0;
        // While a path is walked the game may hand out that one instead of searching.
        getNavigation().stop();Path p=getNavigation().createPath(to,near);if(p==null||!p.canReach())return false;
        found=p;foundTo=to.immutable();foundNear=near;foundFrom=blockPosition();foundAt=level().getGameTime();return true;
    }
    Path route(BlockPos to,int near){
        Path p=found;found=null;
        // When a door moves, the game searches again for the last place it was asked about, which has to be this one.
        if(p!=null&&p.getTarget().equals(getNavigation().getTargetPos())&&to.equals(foundTo)&&near==foundNear&&blockPosition().equals(foundFrom)&&level().getGameTime()-foundAt<=20)return p;
        getNavigation().stop();return getNavigation().createPath(to,near);
    }
    public void go(BlockPos to,double speed,int near){if(errand==null||!errand.to.equals(to)||errand.near!=near||errand.speed!=speed)errand=new Errand(to.immutable(),speed,near);}
    public void halt(){errand=null;}
    @Override public void stopSleeping(){if(isSleeping())wokenAt=level().getGameTime();super.stopSleeping();}

    // ---- bed ----
    public BlockPos bed(){return bed;}
    /** Makes this bed its own and gives up the old one. False when somebody else holds it. */
    public boolean claim(BlockPos at){
        if(at.equals(bed))return true;if(!(level() instanceof ServerLevel l)||l.getPoiManager().take(t->t.is(PoiTypes.HOME),(t,p)->p.equals(at),at,1).isEmpty())return false;
        leaveBed();bed=at.immutable();return true;
    }
    /** For a place which was taken for this resident already. */
    public void ownBed(BlockPos at){bed=at.immutable();}
    public void leaveBed(){
        if(bed!=null&&level() instanceof ServerLevel l&&l.getPoiManager().getType(bed).filter(t->t.is(PoiTypes.HOME)).isPresent())l.getPoiManager().release(bed);
        bed=null;
    }
    @Override public void die(DamageSource source){super.die(source);if(isDeadOrDying())leaveBed();}
    @Override public void remove(RemovalReason reason){if(reason.shouldDestroy())leaveBed();super.remove(reason);}

    // ---- every tick ----
    @Override protected void customServerAiStep(ServerLevel l){
        super.customServerAiStep(l);long now=l.getGameTime();int turn=Math.floorMod(now+getId(),20);
        if(turn==0)lurking=isSleeping()&&lurking(l);else if(turn==10&&!isSleeping()&&!isPassenger()&&isInWall())free(l);
        if(isSleeping())threat=null;else{if(turn==0)watch(l);doors(l,turn%4==0);strike(l,now);}
        if(turn==0&&Math.floorMod(now/20+getId(),5)==0&&getHealth()<getMaxHealth()&&!weak())heal(1);
    }
    private void watch(ServerLevel l){
        LivingEntity worst=null;if(captive()){threat=null;return;}
        for(Mob m:l.getEntitiesOfClass(Mob.class,getBoundingBox().inflate(threat==null?8:12,4,threat==null?8:12),m->m instanceof Enemy&&m.isAlive()))if((worst==null||m.distanceToSqr(this)<worst.distanceToSqr(this))&&(m==threat||getSensing().hasLineOfSight(m)))worst=m;
        threat=worst;
    }
    // ---- guard ----
    private boolean guard,tired;private LivingEntity quarry;
    private static final net.minecraft.resources.Identifier COAT=net.minecraft.resources.Identifier.fromNamespaceAndPath("kinhaven","guard");
    /** A coat from before the mod had its name; else a guard would get a second one over it. */
    private void renamed(){var was=kinhaven.Renamed.old("guard");for(var a:java.util.List.of(Attributes.MAX_HEALTH,Attributes.ARMOR)){var x=getAttribute(a);var m=x==null?null:x.getModifier(was);if(m==null)continue;x.removeModifier(was);if(!x.hasModifier(COAT))x.addPermanentModifier(new net.minecraft.world.entity.ai.attributes.AttributeModifier(COAT,m.amount(),m.operation()));}}
    /** A guard wears a thick coat, and can take twice as much as it could before. What it was born with stays as it is. */
    public void guard(boolean yes){
        guard=yes;if(!yes)quarry=null;var life=getAttribute(Attributes.MAX_HEALTH);if(life==null||life.hasModifier(COAT)==yes)return;var coat=getAttribute(Attributes.ARMOR);
        if(yes){life.addPermanentModifier(new net.minecraft.world.entity.ai.attributes.AttributeModifier(COAT,1,net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADD_MULTIPLIED_BASE));if(coat!=null)coat.addPermanentModifier(new net.minecraft.world.entity.ai.attributes.AttributeModifier(COAT,10,net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADD_VALUE));}
        else{life.removeModifier(COAT);if(coat!=null)coat.removeModifier(COAT);if(getHealth()>getMaxHealth())setHealth(getMaxHealth());}
    }
    public void hunt(LivingEntity foe){quarry=foe;}
    public LivingEntity quarry(){return quarry!=null&&quarry.isAlive()&&!quarry.isRemoved()?quarry:null;}
    public LivingEntity threat(){return threat;}
    /** A guard who can fight. Badly hurt it withdraws, until most of it has healed. */
    public boolean bold(){float h=getHealth()/getMaxHealth();if(h<.4F)tired=true;else if(h>=.75F)tired=false;return guard&&!tired&&!weak()&&!isBaby()&&!captive();}
    /** Whoever hurt it lately, unless that was a player or another resident. The game forgets after five seconds. */
    LivingEntity foe(){LivingEntity e=getLastHurtByMob();if((e==null||!e.isAlive())&&quarry()!=null&&bold()&&distanceToSqr(quarry)<=144&&getSensing().hasLineOfSight(quarry))return quarry;return e==null||captive()||e instanceof Player||e instanceof Resident||!e.isAlive()?null:e;}
    /** Hits back at whoever hit it. */
    private void strike(ServerLevel l,long now){
        LivingEntity foe=foe();
        if(foe==null||isBaby()||now-struckAt<20||!isWithinMeleeAttackRange(foe)||!getSensing().hasLineOfSight(foe))return;
        struckAt=now;getLookControl().setLookAt(foe,30,30);swingForAttack(InteractionHand.MAIN_HAND);boolean born=guard&&kinhaven.work.Vigor.gifted(race(),kinhaven.work.Role.GUARD);var arm=getAttribute(Attributes.ATTACK_DAMAGE);
        if(born)arm.addOrUpdateTransientModifier(new net.minecraft.world.entity.ai.attributes.AttributeModifier(COAT,kinhaven.work.Vigor.GIFT/100.0,net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));doHurtTarget(l,foe);if(born)arm.removeModifier(COAT);
    }
    /** Opens doors on the way in time and closes them behind the last one. */
    private void doors(ServerLevel l,boolean close){
        Path p=getNavigation().getPath();
        if(p!=null&&!p.isDone())for(int i=Math.max(0,p.getNextNodeIndex()-1);i<=Math.min(p.getNextNodeIndex()+1,p.getNodeCount()-1);i++){
            BlockPos at=p.getNodePos(i);if(at.distToCenterSqr(position().add(0,.5,0))>3||!DoorBlock.isWoodenDoor(l,at))continue;
            BlockState s=l.getBlockState(at);if(!s.getValue(DoorBlock.OPEN))((DoorBlock)s.getBlock()).setOpen(this,l,s,at,true);doors.add(at.immutable());
        }
        if(close&&!doors.isEmpty())doors.removeIf(at->{
            double d=at.distToCenterSqr(position().add(0,.5,0));if(d<1.7)return false;
            // Whoever stands there or is about to pass closes it.
            if(d<64&&!l.getEntitiesOfClass(LivingEntity.class,new AABB(at).inflate(.7),e->e!=this&&!(e instanceof net.minecraft.world.entity.monster.Enemy)).isEmpty())return false;
            BlockState s=l.getBlockState(at);if(DoorBlock.isWoodenDoor(l,at)&&s.getValue(DoorBlock.OPEN))((DoorBlock)s.getBlock()).setOpen(this,l,s,at,false);return true;
        });
    }

    // ---- pack ----
    @Override public SimpleContainer getInventory(){return pack;}
    @Override public SlotAccess getSlot(int slot){int i=slot-300;return i>=0&&i<PACK?pack.getSlot(i):super.getSlot(slot);}
    @Override protected void dropEquipment(ServerLevel l){super.dropEquipment(l);for(ItemStack s:pack.removeAllItems())spawnAtLocation(l,s);}

    // ---- saving ----
    @Override protected void addAdditionalSaveData(ValueOutput out){
        super.addAdditionalSaveData(out);out.putInt("colony_race",race().ordinal());out.putInt("colony_look",entityData.get(LOOK));out.storeNullable("colony_bed",BlockPos.CODEC,bed);if(away())out.putBoolean("colony_away",true);
    }
    @Override protected void readAdditionalSaveData(ValueInput in){
        super.readAdditionalSaveData(in);renamed();setPersistenceRequired();setCanPickUpLoot(false);bed=in.read("colony_bed",BlockPos.CODEC).orElse(null);entityData.set(AWAY,in.getBooleanOr("colony_away",false));
        int race=in.getIntOr("colony_race",-1);
        if(race>=0){entityData.set(RACE,race);entityData.set(LOOK,in.getIntOr("colony_look",0));return;}
        // Saved by MCA Reborn. Tags, name, health, pack and place have the game's own names and are read already.
        var mca=in.child("MCAData");if(mca.isEmpty())return;
        String name=getCustomName()==null?"":getCustomName().getString();Race r=Race.HUMAN;for(Race x:Race.values())if(name.startsWith("["+x.label+"]"))r=x;
        look(r,mca.get().getIntOr("Gender",1)==2,variantOf(getUUID()));
        bed=in.child("Brain").flatMap(b->b.child("memories")).flatMap(m->m.child("minecraft:home")).flatMap(h->h.child("value"))
            .filter(v->v.getStringOr("dimension","").equals("minecraft:overworld")).flatMap(v->v.read("pos",BlockPos.CODEC)).orElse(null);
        origin=new Origin(in.read("VillagerData",VillagerData.CODEC),in.getIntOr("Xp",0));
    }

    // ---- what a villager would do ----
    @Override public InteractionResult mobInteract(Player player,InteractionHand hand){
        if(hand!=InteractionHand.MAIN_HAND||!isAlive()||isSleeping())return super.mobInteract(player,hand);
        if(!level().isClientSide()){getLookControl().setLookAt(player);talk.accept(this,player);}return InteractionResult.SUCCESS;
    }
    @Override protected void ageBoundaryReached(){super.ageBoundaryReached();if(!isBaby()&&!level().isClientSide())grown.accept(this);}
    @Override protected void updateTrades(ServerLevel level){}
    @Override protected void rewardTradeXp(MerchantOffer offer){traded.accept(this,offer);}
    /** Told when somebody has traded with a resident; and what it has to offer. Not saved. */
    public static BiConsumer<Resident,MerchantOffer> traded=(r,o)->{};
    public void sell(net.minecraft.world.item.trading.MerchantOffers o){offers=o;}
    @Override public AgeableMob getBreedOffspring(ServerLevel level,AgeableMob other){return null;}
    @Override public boolean removeWhenFarAway(double distance){return false;}
    @Override protected SoundEvent getHurtSound(DamageSource source){return SoundEvents.PLAYER_HURT;}
    @Override protected SoundEvent getDeathSound(){return SoundEvents.PLAYER_DEATH;}
}
