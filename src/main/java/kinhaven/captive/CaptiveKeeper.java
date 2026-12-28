package kinhaven.captive;

import kinhaven.Tr;
import kinhaven.core.CoreVillage;
import kinhaven.core.CoreVillages;
import kinhaven.raid.Raid;
import kinhaven.raid.RaidKeeper;
import kinhaven.raid.RaidState;
import kinhaven.resident.Race;
import kinhaven.resident.Resident;
import kinhaven.resident.ResidentContent;
import kinhaven.talk.Talk;
import kinhaven.talk.TalkPayloads;
import kinhaven.work.VillageLife;
import kinhaven.work.WorkState;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Some raiders give up instead of dying, when the village has a place for captives. They stay there, eat from the warehouse, and join
 * the village once they are willing. Hungry ones leave, and so do all when raiders win or their place is taken away.
 */
public final class CaptiveKeeper {
    private CaptiveKeeper(){}
    public static final int MOST=3,WILLING=100,/** Points a day from food alone, for a talk, and for a gift. */ PER_DAY=10,TALK=10,GIFT=15,TALKS=2;
    /** Hunger at which it is given a meal; what a day costs; and ticks without food until it leaves. */
    static final int HUNGRY=50,COST=50,PATIENCE=24000;
    /** One of so many fallen raiders gives up. Smaller, and time running faster, in tests. */
    public static int oneIn=3,haste=1;
    /** Makes a captive a resident, or answers why not. */
    public interface Welcome {String join(ServerLevel l,CoreVillage v,Resident r);}
    public static Welcome welcome=(l,v,r)->"";

    public static void init(){
        RaidKeeper.fallen=CaptiveKeeper::fallen;RaidKeeper.over=CaptiveKeeper::over;Talk.captive=CaptiveKeeper::words;
        ServerEntityEvents.ENTITY_LOAD.register((e,l)->{if(!(e instanceof Resident r)||!r.captive()||Captives.get(l).all.containsKey(r.getUUID()))return;
            // After a crash the world may be older than the records, in which it is a resident already.
            if(WorkState.get(l).boardOf(r.getUUID())!=null){r.removeTag(Resident.CAPTIVE);r.addTag(kinhaven.work.WorkerBody.TAG);}else r.discard();});
        ServerLivingEntityEvents.AFTER_DEATH.register((e,cause)->{
            if(!(e.level() instanceof ServerLevel l)||!(e instanceof Resident r)||!r.captive())return;Captives s=Captives.get(l);var c=s.all.remove(r.getUUID());s.setDirty();
            CoreVillage v=c==null?null:CoreVillages.get(l).byId(c.village);if(v!=null)RaidKeeper.get(l).tell(v,Tr.of("捕虜が1人、亡くなりました。"));
        });
        ServerTickEvents.END_LEVEL_TICK.register(l->{if(l.dimension()==Level.OVERWORLD&&l.getGameTime()%20==0)tick(l);});
    }
    /** What the warehouse tag does on a hay bale, or null for other blocks. */
    public static String toggle(ServerLevel l,BlockPos at,UUID player,boolean operator){
        if(!l.getBlockState(at).is(Blocks.HAY_BLOCK))return null;CoreVillage v=l.dimension()==Level.OVERWORLD?CoreVillages.get(l).activeContaining(at):null;if(v==null)return Tr.of("村コアの範囲の外です。");
        if(!operator&&!v.may(player))return Tr.of("この村の所有者ではないため変更できません。");Captives s=Captives.get(l);BlockPos old=s.places.get(v.id);
        if(at.equals(old)){int n=s.of(v.id).size();s.places.remove(v.id);s.setDirty();free(l,v,Tr.of("捕虜の寝床がなくなったので、"));return Tr.of("捕虜の寝床の登録を外しました。%s",n>0?Tr.of("捕虜%s人を逃がしました。",n):"");}
        if(old!=null)return Tr.of("捕虜の寝床は、1つの村に1か所までです (今は %s)。",old.toShortString());if(stand(l,at)==null)return Tr.of("干し草のすぐ隣に、人が立てる場所がありません。");
        s.places.put(v.id,at.immutable());s.setDirty();return Tr.of("捕虜の寝床に登録しました。これからは、倒した襲撃者の%s人に1人が降参し、ここで暮らします (%s人まで)。",oneIn,MOST);
    }
    private static BlockPos stand(ServerLevel l,BlockPos bale){
        for(int dy:new int[]{0,-1,1})for(Direction d:Direction.Plane.HORIZONTAL){BlockPos p=bale.relative(d).above(dy);BlockState g=l.getBlockState(p.below());if(g.isFaceSturdy(l,p.below(),Direction.UP)&&l.getBlockState(p).getCollisionShape(l,p).isEmpty()&&l.getBlockState(p.above()).getCollisionShape(l,p.above()).isEmpty()&&l.getFluidState(p).isEmpty())return p;}return null;
    }
    /** True when this one gave up. It carries nothing any more. */
    private static boolean fallen(ServerLevel l,int village,Mob m){
        Captives s=Captives.get(l);CoreVillage v=CoreVillages.get(l).byId(village);if(v==null||!v.active||!s.places.containsKey(village)||s.of(village).size()>=MOST||l.getRandom().nextInt(oneIn)!=0)return false;
        take(l,v,m.blockPosition());RaidKeeper.get(l).tell(v,Tr.of("【襲撃】襲撃者が1人、降参しました。捕虜の寝床へ向かいます。"));return true;
    }
    /** For trials and tests. */
    public static String add(ServerLevel l,CoreVillage v,BlockPos at){
        Captives s=Captives.get(l);if(!s.places.containsKey(v.id))return Tr.of("捕虜の寝床がありません。干し草の俵を、倉庫の登録札で登録してください。");if(s.of(v.id).size()>=MOST)return Tr.of("捕虜は1つの村に%s人までです。",MOST);take(l,v,at);return Tr.of("捕虜が1人来ました。");
    }
    private static void take(ServerLevel l,CoreVillage v,BlockPos at){
        var random=l.getRandom();Resident r=ResidentContent.TYPE.create(l,net.minecraft.world.entity.EntitySpawnReason.CONVERSION);if(r==null)return;
        r.snapTo(at.getX()+.5,at.getY(),at.getZ()+.5,random.nextFloat()*360,0);r.look(Race.of(random.nextInt(5)),random.nextBoolean(),Resident.variantOf(r.getUUID()));r.addTag(Resident.CAPTIVE);r.setHealth(6);r.setCustomName(Tr.text(Tr.of("[捕虜] %s",r.race().label)));r.setCustomNameVisible(true);
        // The record comes first, because an entity without one is taken away.
        Captives s=Captives.get(l);s.all.put(r.getUUID(),new Captives.Captive(r.getUUID(),v.id,at));s.setDirty();if(!l.addFreshEntity(r))s.all.remove(r.getUUID());
    }
    private static void over(ServerLevel l,CoreVillage v,Raid.Result result){if(v!=null&&result==Raid.Result.SACKED)free(l,v,Tr.of("襲撃者が村を荒らし、"));}
    private static void free(ServerLevel l,CoreVillage v,String why){
        Captives s=Captives.get(l);List<Captives.Captive> gone=s.of(v.id);if(gone.isEmpty())return;for(var c:gone)leave(l,s,c);RaidKeeper.get(l).tell(v,Tr.of("%s捕虜%s人が逃げました。",why,gone.size()));
    }
    /** Whoever is not loaded now goes when it is read again. */
    private static void leave(ServerLevel l,Captives s,Captives.Captive c){
        s.all.remove(c.id);s.setDirty();if(l.getEntity(c.id) instanceof Resident r){l.sendParticles(ParticleTypes.POOF,r.getX(),r.getY()+1,r.getZ(),12,.3,.5,.3,.02);r.discard();}
    }

    private static void tick(ServerLevel l){
        Captives s=Captives.get(l);if(s.places.isEmpty()&&s.all.isEmpty())return;CoreVillages villages=CoreVillages.get(l);
        for(var e:List.copyOf(s.places.entrySet())){
            CoreVillage v=villages.byId(e.getKey());BlockPos at=e.getValue();if(v==null||!v.active||l.getChunkSource().getChunkNow(at.getX()>>4,at.getZ()>>4)==null||l.getBlockState(at).is(Blocks.HAY_BLOCK))continue;
            s.places.remove(v.id);s.setDirty();free(l,v,Tr.of("捕虜の寝床がなくなったので、"));
        }
        for(var c:List.copyOf(s.all.values())){
            CoreVillage v=villages.byId(c.village);BlockPos bale=s.places.get(c.village);if(v==null||!v.active||bale==null)continue;
            if(!(l.getEntity(c.id) instanceof Resident r)){if(l.getChunkSource().getChunkNow(c.last.getX()>>4,c.last.getZ()>>4)!=null&&l.areEntitiesLoaded(ChunkPos.pack(c.last))&&++c.missing>=10){s.all.remove(c.id);s.setDirty();}continue;}
            c.missing=0;c.last=r.blockPosition();s.setDirty();live(l,s,v,c,r,bale);
        }
    }
    private static void live(ServerLevel l,Captives s,CoreVillage v,Captives.Captive c,Resident r,BlockPos bale){
        // It walks there by itself, and is brought when it finds no way within a minute.
        if(r.blockPosition().distManhattan(bale)<=2)c.astray=0;else{r.go(bale,.6,1);if(++c.astray>=60){c.astray=0;BlockPos p=stand(l,bale);if(p!=null){r.getNavigation().stop();r.teleportTo(p.getX()+.5,p.getY(),p.getZ()+.5);}}}
        if(!l.isPositionEntityTicking(v.core))return;
        c.food=Math.max(0,c.food-COST*haste/1200.0);boolean calm=!RaidState.get(l).alarmed(v.id);
        // Residents come first: a captive gets something only when a meal for each of them is left.
        if(calm&&c.food<=HUNGRY)c.food=Math.min(100,c.food+VillageLife.get(l).serve(v));
        if(c.food<=0){c.starved+=20*haste;if(c.starved>=PATIENCE){leave(l,s,c);RaidKeeper.get(l).tell(v,Tr.of("捕虜が1人、お腹を空かせて逃げました。"));}return;}
        c.starved=0;if(calm)c.will=Math.min(WILLING,c.will+PER_DAY*haste/1200.0);if(c.will<WILLING||!calm||r.listening())return;
        if(welcome.join(l,v,r)!=null)return;s.all.remove(c.id);r.halt();
        l.sendParticles(ParticleTypes.HAPPY_VILLAGER,r.getX(),r.getY()+1.2,r.getZ(),10,.4,.5,.4,0);RaidKeeper.get(l).tell(v,Tr.of("捕虜だった%sが、村の住民になりました。",WorkState.get(l).boardOf(r.getUUID()).settler(r.getUUID()).name));
    }

    // ---- talk ----
    /** The answer of a captive to a player, or null for anybody else. A topic of -1 is the first word. */
    private static TalkPayloads.Words words(Resident r,ServerPlayer p,int topic){
        if(!r.captive())return null;ServerLevel l=p.level();Captives s=Captives.get(l);var c=s.all.get(r.getUUID());if(c==null)return null;
        long day=l.getServer().overworld().getOverworldClockTime()/Resident.DAY;if(c.day!=day){c.day=day;c.talks=c.gifts=0;}
        String text=switch(topic){
            case TalkPayloads.CHAT->{if(c.talks>=TALKS)yield Tr.of("……今日は、もう話すことはない。");c.talks++;c.will=Math.min(WILLING,c.will+TALK);yield c.will<40?Tr.of("……俺に話しかけるなんて、変わった人だ。"):c.will<80?Tr.of("襲うほかに、食べていく方法を知らなかったんだ。"):Tr.of("この村は、いい所だな。");}
            case TalkPayloads.WORK->c.will<40?Tr.of("働けと言うのか。まだ、そんな気にはなれない。"):Tr.of("畑仕事なら、昔やったことがある。");
            case TalkPayloads.VILLAGE->state(l,c);
            case TalkPayloads.GIFT->gift(l,p,c);
            default->c.food<=0?Tr.of("……何か、食べる物をくれないか。"):c.will<40?Tr.of("……何の用だ。"):c.will<80?Tr.of("また来たのか。"):Tr.of("やあ、待っていたよ。");
        };
        s.setDirty();return new TalkPayloads.Words(r.getId(),Tr.of("捕虜"),r.race().label,CAPTIVE,Tr.of("村に加わる気持ち %s/%s",(int)c.will,WILLING),(int)Math.round(c.food),(int)c.will,c.gifts==0,text);
    }
    /** Stands where others have their nature. */
    public static final String CAPTIVE=Tr.of("捕虜");
    private static String state(ServerLevel l,Captives.Captive c){
        if(c.will<WILLING)return c.will<40?Tr.of("俺たちの仲間は、また来るかもしれないぞ。"):Tr.of("ここの連中は、俺にも飯を分けてくれる。");
        var b=WorkState.get(l).board(c.village);return b!=null&&b.settlers().size()>=kinhaven.build.Planner.limit(l,c.village)?Tr.of("仲間に入れてほしいが、村はもういっぱいのようだ。"):Tr.of("仲間に入れてくれないか。");
    }
    private static String gift(ServerLevel l,ServerPlayer p,Captives.Captive c){
        ItemStack held=p.getMainHandItem();if(!held.has(DataComponents.FOOD))return Tr.of("食べ物なら、もらう。");if(!held.getComponentsPatch().isEmpty())return Tr.of("それは、あんたの大切な物だろう。受け取れない。");if(c.gifts>0)return Tr.of("今日は、もうもらった。");
        c.gifts++;c.will=Math.min(WILLING,c.will+GIFT);c.food=Math.min(100,c.food+15);if(!p.hasInfiniteMaterials())held.shrink(1);return c.will<40?Tr.of("……いいのか。すまない。"):Tr.of("ありがとう。助かるよ。");
    }
    public static List<String> describe(ServerLevel l,CoreVillage v){
        Captives s=Captives.get(l);List<String> out=new ArrayList<>();BlockPos at=s.places.get(v.id);if(at==null)return out;var b=WorkState.get(l).board(v.id);boolean full=b!=null&&b.settlers().size()>=kinhaven.build.Planner.limit(l,v.id);
        out.add(Tr.of("捕虜 %s/%s人 (寝床 %s)",s.of(v.id).size(),MOST,at.toShortString()));for(var c:s.of(v.id))out.add(Tr.of("  気持ち %s/%s 満腹度 %s%s",(int)c.will,WILLING,Math.round(c.food),c.will>=WILLING&&full?Tr.of(" 加わりたいが、住民が上限の%s人に達している",kinhaven.build.Planner.limit(l,v.id)):""));return out;
    }
}
