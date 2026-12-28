package kinhaven;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import kinhaven.build.Halls;
import kinhaven.build.Works;
import kinhaven.core.CoreVillage;
import kinhaven.core.CoreVillages;
import kinhaven.raid.Might;
import kinhaven.raid.RaidKeeper;
import kinhaven.raid.RaidState;
import kinhaven.resident.Resident;
import kinhaven.room.RoomKeeper;
import kinhaven.work.Role;
import kinhaven.work.WorkState;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.GameType;

/** Raids on a copy of a village which was played (run/tests/siege-run-N/world), one after the other: who dies, and where. As fast as the computer can. */
public class SiegeTestProbe {
    private final List<String> dead=new ArrayList<>();private final Map<String,Integer> sum=new TreeMap<>();private final Map<UUID,String> seen=new HashMap<>();
    private final Map<UUID,Float> health=new HashMap<>();private final Map<UUID,Integer> dark=new HashMap<>();private double lost;private int looks,alone;private int tick,wait=600,raid,late,most;private boolean on,came;private long begun;private int before;
    private static void say(String s){System.out.println("[SiegeProbe] "+Tr.ja(s));}
    private String where(ServerLevel l,CoreVillage v,Resident r){
        var k=RaidKeeper.get(l);var x=WorkState.get(l).board(v.id).settler(r.getUUID());String s=x!=null&&x.role==Role.GUARD?"衛兵 ":"";
        return s+(RoomKeeper.get(l).roomAt(r.blockPosition())!=null||r.isSleeping()?"家の中":k.shelterless(r.getUUID())?"外で部屋なし":"外で逃げる途中")+(r.isUnderWater()||r.blockPosition().getY()<v.core.getY()-6?" (地下)":"");
    }
    /** The only way down is a cliff with a ledge, one block wide, every three blocks: nobody steps too far. And where there is a way around, it is taken. */
    @GameTest(maxTicks=1600) public void ledge(GameTestHelper h){
        ServerLevel l=h.getLevel();var o=h.absolutePos(net.minecraft.core.BlockPos.ZERO).offset(0,1,0);var stone=net.minecraft.world.level.block.Blocks.STONE.defaultBlockState();var none=net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();
        for(int x=-3;x<=2;x++)for(int z=-3;z<=6;z++)l.setChunkForced((o.getX()>>4)+x,(o.getZ()>>4)+z,true);
        for(int k=0;k<2;k++){int s=k*40;for(int x=-6;x<=14;x++)for(int z=-3;z<=3+(k==1?22:0);z++)for(int y=-1;y<=26;y++){int top=x<0?20:x<5?18-3*(x+1):0;if(x<0&&k==0)top=18;if(k==1&&z>3)top=x<0?Math.max(0,20-(z-3)):0;l.setBlock(o.offset(x,y,z+s),y<top||y<0?stone:none,2);}}
        List<Resident> all=new ArrayList<>();List<Float> lost=new ArrayList<>();for(int i=0;i<8;i++){Resident r=kinhaven.resident.ResidentContent.TYPE.create(l,net.minecraft.world.entity.EntitySpawnReason.COMMAND);boolean around=i>=4;r.snapTo(o.getX()-3.5,o.getY()+(around?20:18),o.getZ()+(i%4)-1.5+(around?40:0),0,0);l.addFreshEntity(r);all.add(r);lost.add(0F);}
        ServerLivingEntityEvents.AFTER_DAMAGE.register((e,cause,base,taken,blocked)->{int i=all.indexOf(e);if(i>=0){lost.set(i,lost.get(i)+taken);say("段 "+i+" "+e.position().subtract(net.minecraft.world.phys.Vec3.atLowerCornerOf(o))+" 傷 "+taken);}});
        int[] t={0};h.onEachTick(()->{t[0]++;for(int i=0;i<8;i++)all.get(i).go(o.offset(11,0,i>=4?40:0),.6,1);boolean there=all.stream().allMatch(r->r.isAlive()&&r.blockPosition().getY()==o.getY()&&r.getX()>o.getX()+8);
            if(there||t[0]>1500){say("段 "+t[0]+" tick 傷 "+lost+" 高さ "+all.stream().map(r->r.blockPosition().subtract(o).toShortString()).toList());for(int i=0;i<8;i++)if(!all.get(i).isAlive()||lost.get(i)>0)throw h.assertionException(Component.literal("fell: "+i+" "+lost.get(i)));if(!there)throw h.assertionException(Component.literal("stuck"));t[0]=Integer.MIN_VALUE;h.succeed();}});
    }
    /** The last two seconds of everybody, to see how somebody fell. */
    private final Map<UUID,java.util.ArrayDeque<String>> steps=new HashMap<>();private int falls;private final Map<UUID,String> busy=new HashMap<>();
    private void watch(ServerLevel l,CoreVillage v){
        for(var e:l.getAllEntities())if(e instanceof Resident r&&r.isAlive()&&!r.away()){
            var q=steps.computeIfAbsent(r.getUUID(),k->new java.util.ArrayDeque<>());if(q.size()>=45)q.removeFirst();var path=r.getNavigation().getPath();var p=r.position().subtract(net.minecraft.world.phys.Vec3.atLowerCornerOf(v.core));
            if(l.getGameTime()%20==0)busy.put(r.getUUID(),Tr.ja(String.valueOf(kinhaven.work.VillageLife.get(l).doing(r.getUUID())))+" 行き先 "+(path==null?"-":path.getTarget().subtract(v.core).toShortString()));String next="-";if(path!=null&&!path.isDone()){next="";for(int i=Math.max(0,path.getNextNodeIndex()-1);i<Math.min(path.getNodeCount(),path.getNextNodeIndex()+3);i++)next+=path.getNodePos(i).subtract(v.core).toShortString()+"/";}
            // Who goes down into a cave, and what for.
            if(l.getGameTime()%20==0){boolean in=r.blockPosition().getY()<v.core.getY()-12&&l.getBrightness(net.minecraft.world.level.LightLayer.SKY,r.blockPosition())==0&&l.getBrightness(net.minecraft.world.level.LightLayer.BLOCK,r.blockPosition())==0;if(!in)dark.remove(r.getUUID());else if(dark.merge(r.getUUID(),1,Integer::sum)==1||dark.get(r.getUUID())%30==0)say("洞窟 "+r.getName().getString()+" "+dark.get(r.getUUID())+"秒 "+r.blockPosition().subtract(v.core).toShortString()+" "+busy.get(r.getUUID())+" 体力 "+r.getHealth()+" 襲撃中 "+on);}
            q.add(String.format("%.2f %.2f %.2f 落下%.1f 地面%s 下=%s 道 %s",p.x,p.y,p.z,(float)r.fallDistance,r.onGround()?"○":"×",l.getBlockState(r.blockPosition().below()).getBlock().getName().getString(),next));
        }
    }
    private void fell(ServerLevel l,CoreVillage v,Resident r,float hurt){
        falls++;say("落下 "+r.getName().getString()+" 傷 "+hurt+" 残り "+r.getHealth()+" していたこと "+Tr.ja(String.valueOf(kinhaven.work.VillageLife.get(l).doing(r.getUUID())))+" 襲撃から "+(l.getGameTime()-begun)/20+"秒 "+on);
        String was="";int n=0;for(String s:steps.getOrDefault(r.getUUID(),new java.util.ArrayDeque<>())){if(!s.equals(was)&&n%2==0)System.out.println("[Fall]   "+s);was=s;n++;}
    }
    /** As many guards as asked for, also after some fell. */
    private static void guards(ServerLevel l,CoreVillage v){
        int want=Integer.getInteger("colony.siege.guards",0);var b=WorkState.get(l).board(v.id);long have=b.settlers().stream().filter(x->x.role==kinhaven.work.Role.GUARD).count();
        for(var x:b.settlers())if(have<want&&x.role!=kinhaven.work.Role.GUARD&&l.getEntity(x.id) instanceof Resident r&&!r.isBaby()&&!r.away()){x.role=kinhaven.work.Role.GUARD;have++;}
    }
    @GameTest(maxTicks=400000) public void run(GameTestHelper h){
        ServerLevel l=h.getLevel();final int raids=Integer.getInteger("colony.siege.raids",10);boolean tower=!"false".equals(System.getProperty("colony.siege.tower"));CoreVillage best=null;for(var v:CoreVillages.get(l).all())if(v.active&&WorkState.get(l).board(v.id)!=null&&(best==null||WorkState.get(l).board(v.id).settlers().size()>WorkState.get(l).board(best.id).settlers().size()))best=v;
        if(best==null)throw h.assertionException(Component.literal("no village"));CoreVillage v=best;Works.calm=false;if(!tower)Works.get(l).of(v.id).ports.remove(Halls.WATCH);
        for(int x=-8;x<=8;x++)for(int z=-8;z<=8;z++)l.setChunkForced((v.core.getX()>>4)+x,(v.core.getZ()>>4)+z,true);var p=h.makeMockServerPlayerInLevel();p.setGameMode(GameType.SPECTATOR);p.setPos(v.core.getX(),v.core.getY()+40,v.core.getZ());l.getServer().getCommands().performPrefixedCommand(l.getServer().createCommandSourceStack(),"difficulty normal");
        ServerLivingEntityEvents.AFTER_DEATH.register((e,cause)->{if(e instanceof Resident r&&e.level()==l)say("死亡 "+r.getName().getString()+" "+r.blockPosition().subtract(v.core).toShortString()+" "+cause.getMsgId()+" "+(cause.getEntity()==null?"":Tr.ja(Tr.of(cause.getEntity().getName())))+" していたこと "+busy.get(r.getUUID())+" 襲撃中 "+on);if(e instanceof Resident r&&e.level()==l&&cause.is(net.minecraft.tags.DamageTypeTags.IS_FALL))fell(l,v,r,99);if(!(e instanceof Resident r)||e.level()!=l||WorkState.get(l).boardOf(r.getUUID())==null&&!seen.containsKey(r.getUUID()))return;String s=seen.getOrDefault(r.getUUID(),"不明");sum.merge(s,1,Integer::sum);dead.add(s+" コアから"+(int)Math.sqrt(r.blockPosition().distSqr(v.core))+" "+(l.getGameTime()-begun)/20+"秒 "+cause.getMsgId());});
        ServerLivingEntityEvents.AFTER_DAMAGE.register((e,cause,base,taken,blocked)->{if(e instanceof Resident r&&e.level()==l&&cause.is(net.minecraft.tags.DamageTypeTags.IS_FALL))fell(l,v,r,taken);});
        // So many sets of iron armour and bows in the warehouse, for its guards to fetch.
        guards(l,v);int gear=Integer.getInteger("colony.siege.gear",0);if(gear>0){int[] left={gear*5};String[] sets={"iron_helmet","iron_chestplate","iron_leggings","iron_boots","bow"};
            for(var c:v.stores().values())if(l.getBlockEntity(c.pos) instanceof net.minecraft.world.Container box)for(int k=0;k<box.getContainerSize()&&left[0]>0;k++)if(box.getItem(k).isEmpty())box.setItem(k,new net.minecraft.world.item.ItemStack(kinhaven.work.Goods.item("minecraft:"+sets[--left[0]%5])));
            wait=1500;say("倉庫に入れた防具と弓 "+(gear*5-left[0]));}
        h.onEachTick(()->{
            tick++;watch(l,v);var r=RaidState.get(l).of(v.id);
            if(!on){
                if(--wait>0)return;
                for(var e:l.getAllEntities())if(e instanceof Resident x)x.setHealth(x.getMaxHealth());int people=RaidKeeper.get(l).people(v.id);Might.Force f=Might.force(3,2,people,Might.assets(l,v));begun=l.getGameTime();before=dead.size();late=most=0;came=false;
                say("衛兵 "+WorkState.get(l).board(v.id).settlers().stream().filter(x->x.role==kinhaven.work.Role.GUARD).map(x->l.getEntity(x.id) instanceof Resident g?"守り"+g.getArmorValue()+(g.bow().isEmpty()?"":"+弓"):"?").toList());String no=RaidKeeper.get(l).start(v,f,2,false);if(no!=null&&!no.isEmpty()&&RaidState.get(l).of(v.id)==null){say(no);wait=200;return;}for(var e:l.getAllEntities())if(e instanceof Resident x&&!x.away()&&x.blockPosition().getY()<v.core.getY()-6)say("    低い所: "+x.getName().getString()+" "+x.blockPosition().subtract(v.core).toShortString()+" 空="+l.canSeeSky(x.blockPosition())+" していたこと "+busy.get(x.getUUID())+" 役 "+(WorkState.get(l).board(v.id).settler(x.getUUID())==null?"?":WorkState.get(l).board(v.id).settler(x.getUUID()).role)+" 体力 "+x.getHealth());on=true;say((no==null?"":no+" ")+"襲撃 "+(raid+1)+" "+people+"人の村へ "+f+" 時刻 "+l.getOverworldClockTime()%24000);return;
            }
            if(r!=null&&r.active()&&r.count(true)>0){
                // What the raid costs the guards, and how far each is from the nearest of the others.
                List<Resident> g=new ArrayList<>();for(var x:WorkState.get(l).board(v.id).settlers())if(x.role==Role.GUARD&&l.getEntity(x.id) instanceof Resident y&&!y.away())g.add(y);
                for(Resident x:g){Float was=health.put(x.getUUID(),x.getHealth());if(was!=null&&was>x.getHealth())lost+=was-x.getHealth();if(x.bold()&&tick%10==0){looks++;if(g.stream().noneMatch(y->y!=x&&y.distanceTo(x)<=12)&&l.getEntitiesOfClass(net.minecraft.world.entity.animal.golem.IronGolem.class,x.getBoundingBox().inflate(12)).isEmpty())alone++;}}
            }
            if(tick%5!=0&&r!=null&&r.active())return;
            if(r!=null&&r.active()&&l.getGameTime()-begun<12000){
                int out=0;for(var e:l.getAllEntities())if(e instanceof Resident x&&x.isAlive()&&!x.away()){String w=where(l,v,x);if(w.contains("部屋なし")&&!w.equals(seen.get(x.getUUID())))say("    部屋なし: "+x.getName().getString()+" "+x.blockPosition().subtract(v.core).toShortString()+" 下 "+l.getBlockState(x.blockPosition().below()).getBlock()+" 中 "+l.getBlockState(x.blockPosition()).getBlock()+" "+(l.getGameTime()-begun)/20+"秒 地面 "+x.onGround()+" 役 "+(WorkState.get(l).board(v.id).settler(x.getUUID())==null?"?":WorkState.get(l).board(v.id).settler(x.getUUID()).role)+" 前 "+seen.get(x.getUUID()));seen.put(x.getUUID(),w);if(!w.contains("家の中")&&!w.startsWith("衛兵"))out++;}
                if(r.count(true)>0){if(!came){came=true;late=out;for(var e:l.getAllEntities())if(e instanceof Resident x&&x.isAlive()&&!x.away()&&!where(l,v,x).contains("家の中"))say("    外: "+x.blockPosition().subtract(v.core).toShortString()+" "+where(l,v,x)+" 眠り="+x.isSleeping()+" 安全="+RaidKeeper.get(l).safe(x.getUUID())+" 空="+l.canSeeSky(x.blockPosition())+" 時刻 "+l.getOverworldClockTime()%24000);}most=Math.max(most,out);}return;
            }
            on=false;raid++;wait=1200;guards(l,v);say("  【衛兵】減った体力 "+Math.round(lost)+"、1人だった割合 "+alone*100/Math.max(1,looks)+"%、かかった秒 "+(l.getGameTime()-begun)/20);lost=0;looks=alone=0;health.clear();say("  現れた時に外にいた人 "+late+" / "+RaidKeeper.get(l).describe(v).stream().map(Tr::ja).filter(s->s.startsWith("前の")).toList());for(String s:dead.subList(before,dead.size()))say("    "+s);
            // By turns while people work, and in the evening, when raids come by themselves.
            l.getServer().getCommands().performPrefixedCommand(l.getServer().createCommandSourceStack(),"time set "+(raid%2==0?3000:10000));
            if(raid>=raids){say("洞窟などから戻した人 "+kinhaven.work.VillageLife.get(l).rescued);say("合計 襲撃 "+raid+"回、亡くなった人 "+dead.size()+" "+sum);h.succeed();raid=Integer.MIN_VALUE;wait=Integer.MAX_VALUE;}
        });
    }
}
