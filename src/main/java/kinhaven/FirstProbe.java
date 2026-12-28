package kinhaven;

import kinhaven.core.CoreContent;
import kinhaven.core.CoreVillage;
import kinhaven.core.CoreVillages;
import kinhaven.core.Warehouses;
import kinhaven.family.Families;
import kinhaven.raid.RaidKeeper;
import kinhaven.resident.Resident;
import kinhaven.room.RoomKeeper;
import kinhaven.trade.TradeKeeper;
import kinhaven.trade.Trip;
import kinhaven.work.Goods;
import kinhaven.work.Settler;
import kinhaven.work.Sites;
import kinhaven.work.Tunnel;
import kinhaven.work.WorkState;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SaplingBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** A village from nothing but its core: residents, buildings, a pit with settings, and somebody chosen for the caravan. */
public final class FirstProbe {
    @GameTest(maxTicks=60000) public void run(GameTestHelper h){new Run(h).start();}
    @GameTest(maxTicks=8000) public void save(GameTestHelper h){new Save(h).start();}
    @GameTest(maxTicks=8000) public void resume(GameTestHelper h){new Resume(h).start();}

    /** Galleries through a cave, water, lava and gravel, and past a cellar with a chest. */
    @GameTest(maxTicks=80000) public void mine(GameTestHelper h){new Mine(h,32).start();}
    /** As deep as there is anything, through the void below the test ground. */
    @GameTest(maxTicks=80000) public void deep(GameTestHelper h){new Mine(h,Sites.ENDLESS).start();}
    @GameTest(maxTicks=80000) public void edge(GameTestHelper h){new Mine(h,16).start();}
    static final class Mine extends Base {
        final int deep;final BlockPos b;Mine(GameTestHelper h,int deep){super(h);this.deep=deep;a=f.offset(deep==16?-66:-28,0,6);b=deep==32?f.offset(-8,0,26):a.offset(4,0,4);}
        @Override String name(){return deep==32?"mine":deep==16?"edge":"deep";}
        @Override AABB box(){return new AABB(f).inflate(80,170,50);}
        Sites.Site mine;final BlockPos a;boolean again;final Map<BlockPos,BlockState> around=new HashMap<>();String path(Resident r){var p=r.getNavigation().createPath(Tunnel.way(level,r.position(),a.above()).to(),0);if(p==null)return "道なし 地面 "+r.onGround()+" y "+r.getY();StringBuilder s=new StringBuilder("届く "+p.canReach()+" 地面 "+r.onGround()+" 始め "+r.position()+": ");for(int i=0;i<p.getNodeCount();i++)s.append(p.getNodePos(i).subtract(a).toShortString()).append(" / ");return s.toString();}
        Map<UUID,String> last=new HashMap<>();final java.util.Set<BlockPos> stuck=new java.util.HashSet<>();int out;boolean dumped;long seen=-1;BlockPos chest;
        void morning(){if(level.getOverworldClockTime()%24000>11000)helper.setTime(1000);}
        void fill(int x0,int y0,int z0,int x1,int y1,int z1,Block x){for(BlockPos p:BlockPos.betweenClosed(a.offset(x0,y0,z0),a.offset(x1,y1,z1)))level.setBlock(p,x.defaultBlockState(),2);}
        void click(BlockPos at){player.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(kinhaven.survey.Survey.ROPE));player.gameMode.useItemOn(player,level,player.getMainHandItem(),InteractionHand.MAIN_HAND,new BlockHitResult(Vec3.atCenterOf(at),Direction.UP,at,false));}
        kinhaven.survey.SurveyPayloads.Offer pick(int what,int... set){return kinhaven.survey.Survey.pick(player,new kinhaven.survey.SurveyPayloads.Pick(what,false,set));}
        @Override void write(){if(mine!=null&&!dumped){dumped=true;say("     "+life.progress(village,mine)+" "+board.outcomes+" 持ち上げ "+life.lifted+" 助け "+life.rescued);for(Resident r:people())say("     "+r.blockPosition().subtract(a).toShortString()+" "+life.doing(r.getUUID()));}super.write();}
        void start(){
            ground();if(deep==16){for(int x=-6;x<=-1;x++)for(int z=-2;z<=3;z++)level.setChunkForced((f.getX()>>4)+x,(f.getZ()>>4)+z,true);for(int x=-80;x<-50;x++)for(int z=-20;z<=40;z++)for(int y=-34;y<=12;y++)set(f.offset(x,y,z),y>-1?Blocks.AIR:y==-1?Blocks.GRASS_BLOCK:y>-4?Blocks.DIRT:Blocks.STONE);}
            place(core);
            step("6人がそろった",200,()->people().size()==6&&village.coming==0&&tick>120,()->{board=WorkState.get(level).board(village.id);check(Starter.build(level,village).done(),"建物が建った");give(Items.BREAD,400);
                if(deep==16)for(BlockPos p:BlockPos.betweenClosed(a.offset(-4,0,-4),b.offset(4,0,4)))set(p,Blocks.GRASS_BLOCK);
                fill(-4,1,-4,b.getX()-a.getX()+4,10,b.getZ()-a.getZ()+4,Blocks.AIR);if(deep==32){
                    fill(-4,-44,-4,24,-3,24,Blocks.STONE);
                    // A cave across the stair, a lake and lava beside the galleries, gravel above, and somebody's cellar.
                    fill(1,-9,0,12,-5,8,Blocks.AIR);fill(0,-16,10,6,-12,14,Blocks.WATER);fill(12,-16,1,18,-13,4,Blocks.LAVA);fill(8,-14,14,20,-11,20,Blocks.GRAVEL);fill(9,-34,9,16,-28,16,Blocks.AIR);fill(0,-32,2,4,-30,3,Blocks.DIAMOND_ORE);
                    fill(14,-17,8,18,-12,12,Blocks.OAK_PLANKS);fill(15,-16,9,17,-13,11,Blocks.AIR);chest=a.offset(16,-16,10);set(chest,Blocks.CHEST);
                }
                for(BlockPos p:BlockPos.betweenClosed(a.offset(-6,-44,-6),b.offset(6,-1,6)))if(p.getX()<a.getX()-4||p.getX()>b.getX()+(deep==32?1:4)||p.getZ()<a.getZ()-(deep==32?1:4)||p.getZ()>b.getZ()+(deep==32?1:4)||p.closerThan(chest==null?a.below(200):chest,2.5))around.put(p.immutable(),level.getBlockState(p));
                click(a);});
            step("",30,()->tick-since>12,()->{click(b);var o=pick(0,Sites.TUNNEL,deep,1024,0);check(o!=null&&o.pitWhy().isEmpty(),"縄で坑道を選べる: "+(o==null?"":o.wx()+"×"+o.wz()+" "+o.pitWhy()));o=pick(1,Sites.TUNNEL,deep,1024,0);mine=Sites.get(level).find(village.id,false);check(o.over()&&mine!=null&&mine.tunnel(),o.answer());check(level.getBlockState(mine.at).is(Blocks.STONECUTTER),"石切台は "+mine.at.subtract(a).toShortString());
                var t=Sites.load(Sites.get(level).save()).find(village.id,false);check(t.tunnel()&&t.wx()==mine.wx()&&java.util.Arrays.equals(Tunnel.shaft(t),Tunnel.shaft(mine)),"坑道は保存される");
                if(deep==Sites.ENDLESS){set(Tunnel.step(mine,20).above(),Blocks.BIRCH_LOG);for(int y=0;y<3;y++)set(Tunnel.step(mine,28).above(y),Blocks.STONE_BRICKS);for(int y=0;y<2;y++)set(Tunnel.step(mine,29).above(y),Blocks.STONE_BRICKS);}
                for(Resident r:people())Desk.act(level,village,player,new kinhaven.desk.DeskPayloads.Ask(kinhaven.desk.DeskPayloads.ROLE,village.id,false,new int[]{kinhaven.work.Role.MINER.ordinal()},r.getUUID()));for(int i=0;i<6;i++){ItemStack s=new ItemStack(Items.NETHERITE_PICKAXE);for(Container c:chests())for(int k=0;k<c.getContainerSize();k++)if(!s.isEmpty()&&c.getItem(k).isEmpty()){c.setItem(k,s);s=ItemStack.EMPTY;}}helper.setTime(1000);});
            if(deep==Sites.ENDLESS){
                step("壁の前で待つ",20000,()->{morning();return mine.hollow;},()->{say("     "+life.progress(village,mine));check(!mine.finished&&life.progress(village,mine).contains(Tunnel.step(mine,28).toShortString()),"何があるかを知らせて待つ");check(count(Items.BIRCH_LOG)==1,"原木1つは、よけて倉庫へ "+count(Items.BIRCH_LOG));});
                step("",2000,()->tick-since>400,()->{check(mine.hollow&&level.getBlockState(Tunnel.step(mine,28)).is(Blocks.STONE_BRICKS),"壁は壊さない");
                    // As the version before left it.
                    mine.finished=true;var all=Sites.get(level).all;Sites.Site t=Sites.load(Sites.get(level).save()).find(village.id,false);all.replaceAll(s->s==mine?t:s);mine=t;check(!mine.finished,"前の版で終わった坑道も、続きを待つ");
                    for(int y=0;y<3;y++)for(int i=28;i<30;i++)if(level.getBlockState(Tunnel.step(mine,i).above(y)).is(Blocks.STONE_BRICKS))set(Tunnel.step(mine,i).above(y),Blocks.AIR);});
            }
            step("掘り終えた",70000,()->{morning();
                // Half way, the mine is what a saved world would give back.
                if(!again&&mine.done>(deep==16?40:200)){again=true;var all=Sites.get(level).all;Sites.Site t=Sites.load(Sites.get(level).save()).find(village.id,false);all.replaceAll(s->s==mine?t:s);check(all.contains(t)&&t.done==mine.done&&t.layer==mine.layer,"途中で保存して読み直した "+t.done);mine=t;}
                if(tick%200==0){for(Container c:chests())for(int i=0;i<c.getContainerSize();i++)if(c.getItem(i).is(Items.COBBLESTONE)||c.getItem(i).is(Items.COBBLED_DEEPSLATE))c.setItem(i,ItemStack.EMPTY);}var here=new java.util.HashMap<UUID,String>();for(Resident r:people())here.put(r.getUUID(),r.blockPosition().subtract(a).toShortString()+" "+life.doing(r.getUUID())+" 体力 "+(int)r.getHealth());last.forEach((k,x)->{if(!here.containsKey(k)){var e=level.getEntity(k);say("     いなくなった "+(tick-since)+" "+x+" "+(e==null?"なし":e.isAlive()+" "+(e instanceof Resident r&&r.getLastDamageSource()!=null?r.getLastDamageSource().getMsgId():"")+" "+e.blockPosition().subtract(a).toShortString()));}});last=here;if(life.lifted!=out){out=life.lifted;say("     持ち上げ "+out+" "+(tick-since));}for(Resident r:people()){var j=board.jobOf(r.getUUID());if(j==null&&a.getY()-r.getY()>2&&!kinhaven.Tr.ja(life.doing(r.getUUID())).contains("運搬")&&!r.canReach(a.above(),1)&&stuck.add(r.blockPosition()))say("     出られない "+r.blockPosition().subtract(a).toShortString()+" 次 "+Tunnel.way(level,r.position(),a.above()).to().subtract(a).toShortString()+" "+path(r));}if(mine.layer!=seen){seen=mine.layer;say("     "+(tick-since)+"tick 段 "+seen+" 掘った数 "+mine.done);}return mine.finished;},()->{
                List<String> no=new java.util.ArrayList<>(Tunnel.faults(level,mine));if(mine.hollow)say("     "+Tunnel.block(level,mine));if(chest!=null)no.removeIf(marked->{String t=kinhaven.Tr.ja(marked);String[] q=t.substring(t.indexOf(' ')+1).replace(",","").split(" ");return chest.closerThan(new BlockPos(Integer.parseInt(q[0]),Integer.parseInt(q[1]),Integer.parseInt(q[2])),5);});check(no.isEmpty(),"床、壁、天井がそろい、水も溶岩もない "+no.size()+" "+no.stream().limit(8).toList());check(!mine.hollow,"途中で終わっていない");long bad=around.entrySet().stream().filter(e->!level.getBlockState(e.getKey()).equals(e.getValue())&&e.getValue().getFluidState().isEmpty()&&level.getBlockState(e.getKey()).getFluidState().isEmpty()&&!level.getBlockState(e.getKey()).isAir()).count();check(bad==0,"範囲の外と、人の地下室は変わっていない "+bad);
                int fence=0,torch=0;for(BlockPos p:BlockPos.betweenClosed(a.offset(-1,deep==32?-40:-150,-1),b.offset(1,0,1))){if(level.getBlockState(p).is(Blocks.OAK_FENCE))fence++;if(level.getBlockState(p).is(Blocks.WALL_TORCH))torch++;}say("     支柱 "+fence+" たいまつ "+torch);
                if(deep==32){check(count(Items.DIAMOND)>0,"ダイヤモンドも倉庫へ "+count(Items.DIAMOND));check(level.getBlockState(chest).is(Blocks.CHEST),"チェストは無事");}check(life.lifted==0&&life.rescued==0,"だれも閉じ込められなかった "+life.lifted+" "+life.rescued);check(people().size()==6,"6人とも無事");});
            step("全員が、坑道から出て来た",4000,()->{morning();return people().stream().allMatch(r->a.getY()-r.getY()<2);},()->{check(life.lifted==0&&life.rescued==0,"歩いて出た");board.assertConsistent();}); step("",400,()->tick-since>250,()->{int fence=0,torch=0;for(BlockPos p:BlockPos.betweenClosed(a.offset(-1,deep==32?-40:-150,-1),b.offset(1,0,1))){if(level.getBlockState(p).is(Blocks.OAK_FENCE))fence++;if(level.getBlockState(p).is(Blocks.WALL_TORCH))torch++;}check(deep==16?fence>1&&torch>1:fence>8&&torch>8,"支柱 "+fence+" たいまつ "+torch);check(mine.finished,"待っている支柱 "+mine.waiting());check(mine.waiting()==0,"支柱は全部できた");
                if(deep==32){check(Sites.set(level,village,false,new int[]{Sites.TUNNEL,48,1024,0}).done()&&!mine.finished,"深さを増やすと、続きを掘る");}});begin();
        }
        int count(net.minecraft.world.item.Item i){int n=0;for(Container c:chests())n+=kinhaven.work.Goods.count(c,i);return n;}
    }
    /** The same galleries in a world where monsters come by themselves: who meets them, where, and how it ends. */
    @GameTest(maxTicks=130000) public void guard(GameTestHelper h){new Guard(h).start();}
    static final class Guard extends Base {
        Guard(GameTestHelper h){super(h);}
        static final int DAYS=Integer.getInteger("colony.guard.days",4),GUESTS=Integer.getInteger("colony.guard.guests",0),GUARDS=Integer.getInteger("colony.guard.guards",0);int guests,most,shut;
        @Override String name(){return "guard";}
        @Override AABB box(){return new AABB(f).inflate(80,170,50);}
        final BlockPos a=f.offset(-34,0,2),b=f.offset(-8,0,30);Sites.Site mine;final java.util.Set<UUID> met=new HashSet<>(),known=new HashSet<>();final Map<UUID,Resident> alive=new HashMap<>();int born,came,dark,darkMost,looks,dead,deadBelow;long done;
        void click(BlockPos at){player.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(kinhaven.survey.Survey.ROPE));player.gameMode.useItemOn(player,level,player.getMainHandItem(),InteractionHand.MAIN_HAND,new BlockHitResult(Vec3.atCenterOf(at),Direction.UP,at,false));}
        kinhaven.survey.SurveyPayloads.Offer pick(int what,int... set){return kinhaven.survey.Survey.pick(player,new kinhaven.survey.SurveyPayloads.Pick(what,false,set));}
        void watch(){
            // A player who only stands there in a test is not noticed by the part of the game which lets monsters appear.
            if(tick%100==0)level.getChunkSource().move(player);
            for(var m:level.getEntitiesOfClass(net.minecraft.world.entity.Mob.class,box(),m->m instanceof net.minecraft.world.entity.monster.Enemy)){
                boolean below=Tunnel.within(mine,m.position());if(below&&met.add(m.getUUID())){boolean here=!known.contains(m.getUUID());if(here)born++;else came++;say("     坑道に"+m.getType().toShortString()+(here?"が湧いた ":"が入って来た ")+m.blockPosition().subtract(a).toShortString()+" 段 "+mine.layer+" 時刻 "+level.getOverworldClockTime());}known.add(m.getUUID());
            }
            for(Resident r:people())alive.put(r.getUUID(),r);
            for(Resident r:List.copyOf(alive.values()))if(r.isDeadOrDying()){alive.remove(r.getUUID());dead++;boolean below=Tunnel.within(mine,r.position());if(below)deadBelow++;say("     倒された "+(below?"坑道 ":"地上 ")+r.blockPosition().subtract(a).toShortString()+" "+(r.getLastDamageSource()==null?"":r.getLastDamageSource().getMsgId())+" 時刻 "+level.getOverworldClockTime());}
            // Now and then one comes down the stair.
            if(GUESTS>0&&tick%GUESTS==0&&mine.layer>0&&level.getEntitiesOfClass(net.minecraft.world.entity.Mob.class,box(),m->m instanceof net.minecraft.world.entity.monster.Enemy&&Tunnel.within(mine,m.position())).size()<4){var kind=List.of(net.minecraft.world.entity.EntityTypes.ZOMBIE,net.minecraft.world.entity.EntityTypes.SKELETON,net.minecraft.world.entity.EntityTypes.SPIDER,net.minecraft.world.entity.EntityTypes.CREEPER).get(guests++%4);
                if(kind.spawn(level,Tunnel.guest(mine),net.minecraft.world.entity.EntitySpawnReason.COMMAND) instanceof net.minecraft.world.entity.Mob m)m.setPersistenceRequired();}
            if(tick%100==0){if(kinhaven.Tr.ja(life.progress(village,mine)).contains("魔物"))shut++;int n=Tunnel.dark(level,mine);dark+=n;looks++;darkMost=Math.max(darkMost,n);}
        }
        void start(){
            ground();for(int x=-50;x<=0;x++)for(int z=-10;z<=45;z++)for(int y=-60;y<-34;y++)set(f.offset(x,y,z),Blocks.STONE);
            // The meadow is lit, so that this is about the mine.
            for(int x=-48;x<=48;x+=6)for(int z=-48;z<=48;z+=6)for(int y=1;y<=10;y+=3)if(level.getBlockState(f.offset(x,y,z)).isAir()){set(f.offset(x,y,z),Blocks.LIGHT);break;}
            place(core);
            step("6人がそろった",200,()->people().size()==6&&village.coming==0&&tick>120,()->{board=WorkState.get(level).board(village.id);check(Starter.build(level,village).done(),"建物が建った");give(Items.BREAD,600);click(a);});
            step("",30,()->tick-since>12,()->{click(b);var o=pick(1,Sites.TUNNEL,48,Sites.ENDLESS,0);mine=Sites.get(level).find(village.id,false);check(mine!=null&&mine.tunnel(),"坑道を始めた "+(o==null?"":o.answer()));
                for(Resident r:people().subList(0,4))Desk.act(level,village,player,new kinhaven.desk.DeskPayloads.Ask(kinhaven.desk.DeskPayloads.ROLE,village.id,false,new int[]{kinhaven.work.Role.MINER.ordinal()},r.getUUID()));give(Items.STONE_PICKAXE,1);give(Items.STONE_PICKAXE,1);
                for(int i=0;i<GUARDS;i++){Desk.act(level,village,player,new kinhaven.desk.DeskPayloads.Ask(kinhaven.desk.DeskPayloads.ROLE,village.id,false,new int[]{kinhaven.work.Role.GUARD.ordinal()},people().get(5-i).getUUID()));give(Items.STONE_SWORD,1);}
                level.getServer().setDifficulty(net.minecraft.world.Difficulty.NORMAL,true);var rules=level.getGameRules();rules.set(GameRules.SPAWN_MOBS,true,level.getServer());rules.set(GameRules.SPAWN_MONSTERS,true,level.getServer());helper.setTime(1000);});
            step(DAYS+"日たった",DAYS*24000+2000,()->{watch();if(tick%200==0)for(Container c:chests())for(int i=0;i<c.getContainerSize();i++)if(c.getItem(i).is(Items.COBBLESTONE)||c.getItem(i).is(Items.COBBLED_DEEPSLATE))c.setItem(i,ItemStack.EMPTY);return tick-since>DAYS*24000;},()->{
                say("     坑道で湧いた "+born+" / 上から入った "+came+" / 倒された "+dead+" (坑道 "+deadBelow+") / 暗い列 平均 "+dark/Math.max(1,looks)+" 最大 "+darkMost+" / 入った敵 "+guests+" / 止まった割合 "+shut*100/Math.max(1,looks)+"% / 掘った数 "+mine.done+" 段 "+mine.layer+" / "+life.progress(village,mine));
                if(!Boolean.getBoolean("colony.guard.look")){check(dark/Math.max(1,looks)==0&&born==0,"坑道の中に、暗い所が残らず、魔物が湧かない");check(deadBelow==0,"坑道で倒された人がいない");}check(mine.done>400,"掘るのは続いている "+mine.done);board.assertConsistent();});begin();
        }
    }
    /** A monster outside the door in the morning, a tree where somebody stands, and names of those who are gone. */
    @GameTest(maxTicks=12000) public void safe(GameTestHelper h){new Safe(h).start();}
    static final class Safe extends Base {
        Safe(GameTestHelper h){super(h);}
        @Override String name(){return "safe";}
        net.minecraft.world.entity.Mob husk;Resident one;final java.util.Set<String> names=new HashSet<>();
        long asleep(){return people().stream().filter(Resident::isSleeping).count();}
        void start(){
            ground();place(core);
            step("6人がそろった",200,()->people().size()==6&&village.coming==0&&tick>120,()->{board=WorkState.get(level).board(village.id);check(Starter.build(level,village).done(),"建物が建った");give(Items.BREAD,64);});
            step("",400,()->tick-since>200,()->helper.setTime(13000));
            step("みんな寝た",3000,()->asleep()==6,()->{husk=(net.minecraft.world.entity.Mob)net.minecraft.world.entity.EntityTypes.HUSK.spawn(level,core.offset(4,0,4),net.minecraft.world.entity.EntitySpawnReason.COMMAND);husk.setNoAi(true);husk.setPersistenceRequired();});
            step("",100,()->tick-since>40,()->helper.setTime(24000));
            step("",300,()->tick-since>200,()->{check(asleep()==6,"外に魔物がいる朝は、起きて行かない "+asleep());husk.discard();});
            step("魔物がいなくなると、みんな起きた",200,()->asleep()==0,()->{one=people().getFirst();for(int y=0;y<3;y++)set(one.blockPosition().above(y),Blocks.OAK_LOG);check(one.isInWall(),"木が、立っている所に生えた");});
            step("木から抜け出した",60,()->!one.isInWall(),()->{check(one.getHealth()>one.getMaxHealth()/2,"体力 "+one.getHealth());for(Resident r:people())names.add(r.getCustomName().getString());for(Resident r:people().subList(4,6))r.kill(level);kinhaven.build.Works.get(level).of(village.id).rules[kinhaven.build.Works.CAP]=6;});
            step("",400,()->tick-since>40&&board.settlers().size()==4,()->{var o=village.coming;village.coming=2;CoreVillages.get(level).setDirty();});
            step("代わりの人が来た",2000,()->people().size()==6,()->{long same=people().stream().filter(r->names.contains(r.getCustomName().getString())).count();check(same==4,"新しい人の名前は、いなくなった人と重ならない "+people().stream().map(r->r.getCustomName().getString()).toList());board.assertConsistent();});begin();
        }
    }
    /** Two guards: one goes down for a monster, the other stays; both come for one in the village; and they meet raiders. */
    @GameTest(maxTicks=20000) public void watch(GameTestHelper h){new Watch(h).start();}
    static final class Watch extends Base {
        Watch(GameTestHelper h){super(h);}
        @Override String name(){return "watch";}
        @Override AABB box(){return new AABB(f).inflate(80,170,50);}
        final BlockPos a=f.offset(-34,0,2),b=f.offset(-8,0,30);Sites.Site mine;final List<Resident> two=new java.util.ArrayList<>();net.minecraft.world.entity.Mob foe,other;boolean both,miner;
        void click(BlockPos at){player.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(kinhaven.survey.Survey.ROPE));player.gameMode.useItemOn(player,level,player.getMainHandItem(),InteractionHand.MAIN_HAND,new BlockHitResult(Vec3.atCenterOf(at),Direction.UP,at,false));}
        void role(Resident r,kinhaven.work.Role x){Desk.act(level,village,player,new kinhaven.desk.DeskPayloads.Ask(kinhaven.desk.DeskPayloads.ROLE,village.id,false,new int[]{x.ordinal()},r.getUUID()));}
        net.minecraft.world.entity.Mob husk(BlockPos p){var m=(net.minecraft.world.entity.Mob)net.minecraft.world.entity.EntityTypes.HUSK.spawn(level,p,net.minecraft.world.entity.EntitySpawnReason.COMMAND);m.setPersistenceRequired();return m;}
        long hunting(net.minecraft.world.entity.Mob m){return two.stream().filter(r->r.quarry()==m).count();}
        void start(){
            ground();for(int x=-40;x<=0;x++)for(int z=-4;z<=36;z++)for(int y=-40;y<0;y++)set(f.offset(x,y,z),y==-1?Blocks.GRASS_BLOCK:Blocks.STONE);place(core);
            step("6人がそろった",200,()->people().size()==6&&village.coming==0&&tick>120,()->{board=WorkState.get(level).board(village.id);check(Starter.build(level,village).done(),"建物が建った");give(Items.BREAD,64);give(Items.IRON_SWORD,1);give(Items.IRON_SWORD,1);give(Items.WOODEN_SWORD,1);
                level.getServer().setDifficulty(net.minecraft.world.Difficulty.NORMAL,true);helper.setTime(1000);two.addAll(people().subList(0,2));two.forEach(r->role(r,kinhaven.work.Role.GUARD));click(a);});
            step("",30,()->tick-since>12,()->{click(b);kinhaven.survey.Survey.pick(player,new kinhaven.survey.SurveyPayloads.Pick(1,false,new int[]{Sites.TUNNEL,48,Sites.ENDLESS,0}));mine=Sites.get(level).find(village.id,false);check(mine!=null&&mine.tunnel(),"坑道がある");Tunnel.all(level,mine,120);});
            step("衛兵が、良いほうの剣を持った",2000,()->two.stream().allMatch(r->r.getMainHandItem().is(Items.IRON_SWORD)),()->{role(people().stream().filter(r->!two.contains(r)).findFirst().orElseThrow(),kinhaven.work.Role.MINER);foe=husk(Tunnel.guest(mine));});
            step("",200,()->tick-since>45,()->{check(hunting(foe)==1,"1人だけが坑道へ行く "+hunting(foe));check(kinhaven.Tr.ja(life.progress(village,mine)).contains("魔物"),life.progress(village,mine));check(board.jobs().stream().noneMatch(j->j.kind==kinhaven.work.Job.Kind.MINE),"その間は掘りに行かない");});
            step("",400,()->two.stream().anyMatch(r->Tunnel.within(mine,r.position()))||!foe.isAlive(),()->other=husk(core.offset(5,0,5)));
            step("村の魔物を倒した",800,()->{both|=hunting(other)==2;return !other.isAlive();},()->{check(both,"坑道に行った人も、村の魔物を先にする");});
            step("坑道の魔物を倒した",2400,()->!foe.isAlive(),()->check(people().size()==6,"みんな無事 "+people().size()));
            step("また掘りに行く",3000,()->board.jobs().stream().anyMatch(j->j.kind==kinhaven.work.Job.Kind.MINE),()->{for(Resident r:two)r.setHealth(r.getMaxHealth());String no=kinhaven.raid.RaidKeeper.get(level).start(village,2,0);check(no==null,"襲撃 "+no);});
            step("襲撃が終わった",3000,()->{miner|=two.stream().anyMatch(r->r.quarry() instanceof net.minecraft.world.entity.monster.illager.Pillager);return !kinhaven.raid.RaidState.get(level).alarmed(village.id);},()->{var r=kinhaven.raid.RaidState.get(level).of(village.id);check(miner,"衛兵は隠れず、襲撃者へ向かう");check(r.result==kinhaven.raid.Raid.Result.DEFENDED,"守りきった "+r.result+" 残った人 "+people().size());board.assertConsistent();});begin();
        }
    }
    /** Areas from corner to corner, tasks and tools. */
    @GameTest(maxTicks=60000) public void rope(GameTestHelper h){new Rope(h).start();}
    static final class Rope extends Base {
        Rope(GameTestHelper h){super(h);}
        @Override String name(){return "rope";}
        final Map<BlockPos,BlockState> around=new HashMap<>();Sites.Site pit,wood;UUID miner,feller,farmer;long from;double bare,quick;int trees;BlockPos far;
        final BlockPos a=f.offset(-26,0,8),b=f.offset(-18,0,12);
        void click(ServerPlayer p,BlockPos at,boolean sneak){p.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(kinhaven.survey.Survey.ROPE));p.setShiftKeyDown(sneak);p.gameMode.useItemOn(p,level,p.getMainHandItem(),InteractionHand.MAIN_HAND,new BlockHitResult(Vec3.atCenterOf(at),Direction.UP,at,false));p.setShiftKeyDown(false);}
        kinhaven.survey.SurveyPayloads.Offer pick(int what,boolean w,int... set){return kinhaven.survey.Survey.pick(player,new kinhaven.survey.SurveyPayloads.Pick(what,w,set));}
        String role(UUID who,kinhaven.work.Role r){return Desk.act(level,village,player,new kinhaven.desk.DeskPayloads.Ask(kinhaven.desk.DeskPayloads.ROLE,village.id,false,new int[]{r.ordinal()},who)).text();}
        int tools(){int n=0;for(Container c:chests())for(int i=0;i<c.getContainerSize();i++)if(c.getItem(i).isDamageableItem())n++;for(Resident r:people())if(!r.getMainHandItem().isEmpty())n++;return n;}
        void put(ItemStack s){for(Container c:chests())for(int i=0;i<c.getContainerSize();i++)if(c.getItem(i).isEmpty()){c.setItem(i,s);return;}throw new IllegalStateException("full");}
        ItemStack hand(UUID who){return resident(who).getMainHandItem();}
        void morning(){if(level.getOverworldClockTime()%24000>11000)helper.setTime(1000);}
        void tree(BlockPos p){set(p,Blocks.OAK_SAPLING);for(int i=0;i<40&&level.getBlockState(p).getBlock() instanceof SaplingBlock s;i++)s.advanceTree(level,p,level.getBlockState(p),level.getRandom());if(level.getBlockState(p).is(Blocks.OAK_LOG)){trees++;planted.add(p);}else set(p,Blocks.AIR);}
        void start(){
            ground();place(core);
            step("6人がそろった",200,()->people().size()==6&&village.coming==0&&tick>120,()->{board=WorkState.get(level).board(village.id);check(Starter.build(level,village).done(),"建物が建った");give(Items.BREAD,400);check(player.getInventory().contains(x->x.is(kinhaven.survey.Survey.ROPE)),"測量の縄を1本もらえる");
                for(int x=-28;x<=-16;x++)for(int z=5;z<=15;z++)for(int y=1;y<=12;y++)set(f.offset(x,y,z),Blocks.AIR);for(int x=-26;x<=-18;x++)for(int z=8;z<=12;z++)for(int y=0;y>=-9;y--)set(f.offset(x,y,z),y==0?Blocks.GRASS_BLOCK:y>-3?Blocks.DIRT:Blocks.STONE);
                check(pick(1,false,0,8,1024,0)==null,"角を選ぶ前は、何も始まらない");click(player,a,false);});
            step("",20,()->tick-since>2,()->click(player,b,false));
            step("",30,()->tick-since>12,()->{check(pick(0,false,0,8,1024,0)==null,"押しっぱなしの2回目は、角に数えない");click(player,b,false);var o=pick(0,false,0,8,1024,0);check(o!=null&&o.wx()==9&&o.wz()==5&&o.pitWhy().isEmpty()&&o.woodWhy().isEmpty(),"角から角で9×5になった: "+(o==null?"":o.pitWhy()));});
            step("",30,()->tick-since>12,()->{
                check(kinhaven.Tr.ja(pick(0,false,0,48,1024,0).pitWhy()).contains("深さ24まで"),"9×5では深さ24まで: "+pick(0,false,0,48,1024,0).pitWhy());var no=pick(1,false,0,48,1024,0);check(!no.over()&&!no.answer().isEmpty()&&Sites.get(level).find(village.id,false)==null,"できない深さでは始まらない");
                var o=pick(1,false,0,8,1024,0);pit=Sites.get(level).find(village.id,false);check(o.over()&&pit!=null&&pit.marked()&&pit.wx()==9&&pit.wz()==5&&pit.deep==8,"採掘場になった: "+o.answer());check(level.getBlockState(pit.at).is(Blocks.STONECUTTER),"石切台が範囲の外に立った "+pit.at.subtract(f).toShortString());
                check(pick(1,false,0,8,1024,0)==null,"もう一度押しても、二重には始まらない");Sites.pause(level,village,false);var t=Sites.load(Sites.get(level).save()).find(village.id,false);check(t.marked()&&t.wx()==9&&t.wz()==5&&t.paused&&Sites.outline(t)[0].equals(a.above())&&Sites.outline(t)[1].equals(b.above()),"範囲は保存される");
                check(!Sites.set(level,village,false,new int[]{0,48,1024,0}).done()&&Sites.set(level,village,false,new int[]{0,8,1024,0}).done(),"設定の画面からも、深さを変えられる");
                for(BlockPos p:BlockPos.betweenClosed(a.offset(-2,-12,-2),b.offset(2,3,2)))if(p.getX()<a.getX()||p.getX()>b.getX()||p.getZ()<a.getZ()||p.getZ()>b.getZ()||p.getY()<=f.getY()-8)around.put(p.immutable(),level.getBlockState(p));
                List<Resident> all=people();miner=all.get(0).getUUID();feller=all.get(1).getUUID();farmer=all.get(2).getUUID();check(kinhaven.Tr.ja(role(new UUID(3,3),kinhaven.work.Role.MINER)).contains("いません"),"知らない人の担当は変えられない");say("     "+role(miner,kinhaven.work.Role.MINER));
                Settler x=board.settler(miner);check(x.role==kinhaven.work.Role.MINER,"鉱夫にした");Sites.pause(level,village,false);helper.setTime(1000);});
            step("素手で掘り始めた",6000,()->{morning();return pit.done>=4;},()->{from=pit.done;});
            // One job at a time: how long eight blocks take, from the first to the last.
            step("",6000,()->{morning();return timed();},()->{bare=last;check(hand(miner).isEmpty(),"道具がなくても働く。1ブロック "+bare+"tick");
                check(board.jobs().stream().filter(j->j.kind==kinhaven.work.Job.Kind.MINE).allMatch(j->j.worker.equals(miner))&&board.settlers().stream().filter(s->s.mined>0).allMatch(s->s.id.equals(miner)),"鉱夫がいると、ほかの人は掘りに行かない");
                ItemStack named=new ItemStack(Items.DIAMOND_PICKAXE);named.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME,net.minecraft.network.chat.Component.literal("宝物"));put(named);put(new ItemStack(Items.STONE_PICKAXE));put(new ItemStack(Items.IRON_AXE));count=tools();});
            step("鉱夫が、倉庫の石のツルハシを取りに行った",3000,()->{morning();return hand(miner).is(Items.STONE_PICKAXE);},()->{check(tools()==count,"道具は増えも減りもしない ("+count+")");check(people().stream().filter(r->!r.getMainHandItem().isEmpty()).count()==1,"おまかせの人は、道具を持って行かない");put(new ItemStack(Items.IRON_PICKAXE));count++;});
            step("もっと良い鉄のツルハシに取り替えた",3000,()->{morning();return hand(miner).is(Items.IRON_PICKAXE);},()->{check(tools()==count,"石のツルハシは倉庫に戻った");times.clear();lastDone=0;});
            step("",6000,()->{morning();return timed();},()->{quick=last;check(quick<bare*.65,"鉄のツルハシでは速い。1ブロック "+bare+" → "+quick+"tick");check(hand(miner).getDamageValue()>0,"使うと減る ("+hand(miner).getDamageValue()+")");hand(miner).setDamageValue(hand(miner).getMaxDamage()-2);});
            step("ツルハシが壊れると、倉庫の次の物を使う",3000,()->{morning();return hand(miner).is(Items.STONE_PICKAXE);},()->{count--;check(tools()==count,"壊れた1本だけがなくなった");say("     "+role(miner,kinhaven.work.Role.ANY));});
            step("担当をやめると、道具を倉庫に返す",3000,()->{morning();return hand(miner).isEmpty();},()->{check(tools()==count,"返した道具は倉庫にある");for(UUID x:List.of(miner,farmer))role(x,kinhaven.work.Role.MINER);});
            step("範囲を底まで掘り終えた",30000,()->{morning();return pit.finished;},()->{
                check(!pit.hollow,"空洞には当たっていない");check(around.entrySet().stream().allMatch(e->level.getBlockState(e.getKey()).equals(e.getValue())||e.getValue().is(Blocks.GRASS_BLOCK)||e.getValue().is(Blocks.DIRT)),"範囲の外と、その下は変わっていない");
                int left=0,stair=0;for(int x=0;x<9;x++)for(int z=0;z<5;z++)for(int y=0;y<8;y++){int r=Sites.ring(x,z,9,5);boolean solid=!level.getBlockState(a.offset(x,-y,z)).isAir();if(r>=0&&r<=y){if(solid)stair++;}else if(solid)left++;}check(left==0,"階段のほかは、全部掘った (残り "+left+")");check(stair==36,"階段が8段とも残っている ("+stair+")");});
            step("掘っていた人は、穴から出て来られる",3000,()->{morning();return people().stream().allMatch(r->Sites.outline(pit)[0].getY()-r.getY()<1.5);},()->{check(life.lifted==0,"持ち上げて助けた回数 "+life.lifted);
                for(int x=0;x<3;x++)for(int z=0;z<2;z++)tree(f.offset(-40+x*7,1,-40+z*7));far=f.offset(-12,1,-40);set(far,Blocks.AIR);tree(far);check(trees>=4&&level.getBlockState(far).is(Blocks.OAK_LOG),"木 "+trees+"本");planted.remove(far);for(UUID x:List.of(miner,farmer))role(x,kinhaven.work.Role.ANY);say("     "+role(feller,kinhaven.work.Role.WOOD));say("     "+role(farmer,kinhaven.work.Role.FARMER));put(new ItemStack(Items.WOODEN_HOE));});
            step("",30,()->tick-since>12,()->click(player,f.offset(-43,0,-43),false));step("",30,()->tick-since>12,()->click(player,f.offset(-20,0,-30),false));
            step("",30,()->tick-since>12,()->{var o=pick(0,true,0,0,512,0);check(o.wx()==24&&o.wz()==14&&o.trees()==trees-1,"24×14の範囲に、木が"+o.trees()+"本");o=pick(1,true,0,0,512,0);wood=Sites.get(level).find(village.id,true);check(o.over()&&wood!=null&&level.getBlockState(wood.at).is(Blocks.FLETCHING_TABLE),o.answer());});
            step("木こりが斧を、農民がクワを持った",4000,()->{morning();return hand(feller).is(Items.IRON_AXE)&&hand(farmer).is(Items.WOODEN_HOE);},()->{});
            step("範囲の中の木を、全部切った",20000,()->{morning();String d=wood.done+"本 "+life.doing(feller)+" 満腹 "+(int)board.settler(feller).fullness;if(felled.isEmpty()||!felled.getLast().endsWith(d))felled.add((tick-since)+": "+d);planted.removeIf(p->!level.getBlockState(p).is(Blocks.OAK_LOG));return planted.isEmpty();},()->{check(level.getBlockState(far).is(Blocks.OAK_LOG),"範囲の外の木は切らない");check(board.settlers().stream().allMatch(s->s.felled==0||s.id.equals(feller)),"切ったのは木こりだけ");check(hand(feller).getDamageValue()>10,"斧が減った ("+hand(feller).getDamageValue()+")");
                var c=kinhaven.work.WorkState.TYPE;resident(feller).hurtServer(level,level.damageSources().genericKill(),1000);});
            step("",60,()->tick-since>20,()->{check(level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,box()).stream().anyMatch(e->e.getItem().is(Items.IRON_AXE)),"亡くなった人の斧は、その場に落ちる");board.assertConsistent();});begin();
        }
        @Override void write(){if(wood!=null&&!dumped){dumped=true;dump();}super.write();}boolean dumped;
        void dump(){say("     伐採場 "+wood.done+" "+life.progress(village,wood)+" 時刻 "+level.getOverworldClockTime()%24000);for(BlockPos p:BlockPos.betweenClosed(f.offset(-43,1,-43),f.offset(-10,2,-30)))if(level.getBlockState(p).is(net.minecraft.tags.BlockTags.LOGS)&&level.getBlockState(p.below()).is(net.minecraft.tags.BlockTags.DIRT))say("     木 "+p.subtract(f).toShortString()+" "+Sites.why(level,p)+" "+life.felling(village,feller,p));for(int i=0;i<felled.size();i++)say("     "+felled.get(i));for(Container c:chests()){int n=0;for(int i=0;i<c.getContainerSize();i++)if(c.getItem(i).isEmpty())n++;say("     倉庫の空き "+n+"/"+c.getContainerSize());}for(Settler x:board.settlers())say("     "+x.name+" "+x.role+" "+life.doing(x.id)+" "+(level.getEntity(x.id)==null?"":resident(x.id).blockPosition().subtract(f).toShortString())+" 切った "+x.felled);say("     "+board.outcomes);}
        final java.util.List<BlockPos> planted=new java.util.ArrayList<>();final java.util.List<String> felled=new java.util.ArrayList<>();int count;double last;long lastDone;final java.util.List<Long> times=new java.util.ArrayList<>();
        /** Ticks between neighbouring blocks, without the ways in between. */
        boolean timed(){if(pit.done!=lastDone){if(lastDone!=0&&pit.done==lastDone+1)times.add(level.getGameTime());lastDone=pit.done;}if(times.size()<20)return false;var d=new java.util.ArrayList<Long>();for(int i=1;i<times.size();i++)d.add(times.get(i)-times.get(i-1));java.util.Collections.sort(d);last=d.subList(0,d.size()/2).stream().mapToLong(x->x).average().orElse(0);return true;}
    }
    /** A copy of a world which was played before: its village without residents starts now. */
    @GameTest(maxTicks=9000) public void old(GameTestHelper h){new Old(h).start();}
    /** The same for a world whose mine had ended too early. */
    @GameTest(maxTicks=30000) public void over(GameTestHelper h){new Over(h).start();}
    static final class Over extends Base {
        Over(GameTestHelper h){super(h);}
        @Override String name(){return "over";}
        int count(net.minecraft.world.item.Item i){int n=0;for(Container c:chests())n+=kinhaven.work.Goods.count(c,i);return n;}
        void start(){
            village=CoreVillages.get(level).all().stream().filter(v->v.active).findFirst().orElseThrow();for(int a=-4;a<=4;a++)for(int b=-4;b<=4;b++)level.setChunkForced((village.core.getX()>>4)+a,(village.core.getZ()>>4)+b,true);board=WorkState.get(level).board(village.id);
            Sites.Site mine=Sites.get(level).find(village.id,false);long[] from={0};int[] floor={0},logs={0};
            step("",400,()->tick>100,()->{say("     "+life.progress(village,mine));BlockPos w=Tunnel.wall(level,mine);say("     止まった所 "+(w==null?"なし":w.toShortString()+" "+level.getBlockState(w))+" 段 "+mine.layer);check(!mine.finished,"終わりではなくなった");from[0]=mine.done;floor[0]=mine.layer;logs[0]=count(Items.BIRCH_LOG);});
            step("次の段まで掘った",25000,()->{if(level.getOverworldClockTime()%24000>11000)helper.setTime(1000);return mine.layer>floor[0]||mine.finished;},()->{say("     "+life.progress(village,mine)+" 掘った数 "+from[0]+" → "+mine.done+" 原木 "+logs[0]+" → "+count(Items.BIRCH_LOG));check(!mine.finished&&mine.done>from[0]+40,"続きを掘った");List<String> no=Tunnel.faults(level,mine);say("     "+no.size()+" "+no.stream().limit(5).toList());check(life.lifted==0,"だれも閉じ込められていない");board.assertConsistent();});begin();
        }
    }
    /** For the client test: a village in land which nobody has prepared. */
    public static String natural(net.minecraft.server.level.ServerLevel l,ServerPlayer p,int x,int z){
        for(int a=-3;a<=3;a++)for(int b=-3;b<=3;b++)l.getChunk((x>>4)+a,(z>>4)+b);int y=l.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,x,z);BlockPos at=new BlockPos(x,y,z);
        p.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(CoreContent.CORE_ITEM));l.setBlock(at,CoreContent.CORE.defaultBlockState(),3);CoreVillage v=CoreVillages.get(l).activeAtCore(at);
        if(v==null){p.setGameMode(GameType.CREATIVE);p.gameMode.useItemOn(p,l,ItemStack.EMPTY,InteractionHand.MAIN_HAND,new BlockHitResult(Vec3.atCenterOf(at),Direction.UP,at,false));p.setGameMode(GameType.SPECTATOR);v=CoreVillages.get(l).activeAtCore(at);}
        if(v==null)return at.toShortString()+" 村にならない";String why=Starter.why(l,v);long from=System.nanoTime();var said=Starter.build(l,v);return at.toShortString()+" "+l.getBiome(at).getRegisteredName()+" "+Integer.bitCount(v.built)+"/5 "+(System.nanoTime()-from)/1000000+"ms "+said.text()+" | "+why+" | "+mines(l,v);
    }
    /** Of places all over a village: how many could be a mine, with galleries and as an open pit. */
    static String mines(net.minecraft.server.level.ServerLevel l,CoreVillage v){
        int all=0,old=0,now=0;String no="";for(int x=-40;x<=40;x+=20)for(int z=-40;z<=40;z+=20){BlockPos a=v.core.offset(x-6,0,z-6);a=a.atY(l.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,a.getX(),a.getZ())-1);BlockPos b=v.core.offset(x+6,0,z+6);b=b.atY(l.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,b.getX(),b.getZ())-1);
            all++;if(Sites.plan(l,v,a,b,new int[]{0,16,256,0}).pit()==null)old++;String t=Sites.plan(l,v,a,b,new int[]{Sites.TUNNEL,Sites.ENDLESS,256,0}).pit();if(t==null)now++;else no=t;}
        return "採掘場 露天"+old+" 坑道"+now+" /"+all+" "+no;
    }
    static final class Old extends Base {
        Old(GameTestHelper h){super(h);}
        @Override String name(){return "old";}
        void start(){
            village=CoreVillages.get(level).all().stream().filter(v->v.active).findFirst().orElseThrow();for(int a=-4;a<=4;a++)for(int b=-4;b<=4;b++)level.setChunkForced((village.core.getX()>>4)+a,(village.core.getZ()>>4)+b,true);int remotes=d.villages.size();player=helper.makeMockServerPlayerInLevel();
            step("",400,()->tick>100,()->{
                check(village.coming==0&&village.built==0&&Settlers.empty(level,village),"住民のいない村コア "+village.core.toShortString()+"、倉庫"+village.stores().size());var state=Desk.state(level,village,player,false,true,"");check(state.call()&&state.missing()==Starter.ALL,"住民と建物のボタンが出る");
                Map<BlockPos,BlockState> all=new HashMap<>();for(BlockPos p:BlockPos.betweenClosed(village.core.offset(-46,-1,-46),village.core.offset(46,30,46))){var b=level.getBlockState(p);if(!b.isAir()&&!Sites.wild(b))all.put(p.immutable(),b);}
                check(Desk.act(level,village,player,new kinhaven.desk.DeskPayloads.Ask(kinhaven.desk.DeskPayloads.CALL,village.id,false,new int[0])).done(),"住民を呼んだ");var said=Starter.build(level,village);check(village.built!=0,said.text());
                var lost=all.entrySet().stream().filter(e->level.getBlockState(e.getKey()).getBlock()!=e.getValue().getBlock()).toList();lost.stream().limit(5).forEach(e->say("     違う "+e.getKey().toShortString()+" "+e.getValue()));check(lost.isEmpty(),"前からあった"+all.size()+"ブロックは、そのまま");
                var mine=Sites.place(level,village,village.core.offset(3,0,3),Direction.SOUTH,false,new int[]{9,16,256,0});say("     採掘場: "+mine.text());check(d.villages.size()==remotes,"遠隔村は"+remotes+"のまま");});
            step("6人がそろった",400,()->WorkState.get(level).board(village.id)!=null&&WorkState.get(level).board(village.id).settlers().size()==6&&village.coming==0,()->board=WorkState.get(level).board(village.id));
            step("働き始めた",6000,()->{if(level.getOverworldClockTime()%24000>11000)helper.setTime(1000);return !board.jobs().isEmpty();},()->board.assertConsistent());begin();
        }
    }
    abstract static class Base extends TradeProbe.Base {
        final BlockPos f=VillageLifeProbe.FLOOR,core=f.above();ServerPlayer player;
        Base(GameTestHelper h){super(h);}
        @Override void write(){try{Path out=Path.of(System.getProperty("colony.probe.output"));Files.createDirectories(out);Files.write(out.resolve("first-"+name()+"-"+System.getProperty("colony.first.repeat","1")+".txt"),log);}catch(Exception e){throw new RuntimeException(e);}}
        @Override List<Container> chests(){return village.stores().values().stream().map(s->(Container)level.getBlockEntity(s.pos)).toList();}
        @Override AABB box(){return new AABB(f).inflate(50,40,50);}
        void set(BlockPos p,Block b){level.setBlock(p,b.defaultBlockState(),2);}
        void place(BlockPos at){
            player.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(CoreContent.CORE_ITEM));player.gameMode.useItemOn(player,level,player.getMainHandItem(),InteractionHand.MAIN_HAND,new BlockHitResult(Vec3.atCenterOf(at.below()),Direction.UP,at.below(),false));village=CoreVillages.get(level).activeAtCore(at);
        }
        /** Hills of stone with grass on them. */
        void ground(){
            level.getGameRules().set(GameRules.SPAWN_MOBS,false,level.getServer());force();helper.setTime(1000);
            for(int x=-50;x<=50;x++)for(int z=-50;z<=50;z++){int top=x>24?(x-22)/3:x<-30?-1:0;for(int y=-34;y<=12;y++)set(f.offset(x,y,z),y>top?Blocks.AIR:y==top?Blocks.GRASS_BLOCK:y>top-3?Blocks.DIRT:Blocks.STONE);}
            player=helper.makeMockServerPlayerInLevel();player.setGameMode(GameType.SURVIVAL);player.getAbilities().invulnerable=true;player.setPos(core.getX()+1.5,core.getY(),core.getZ()+.5);
        }
        List<Resident> settled(){return people();}
        Resident resident(UUID id){return (Resident)level.getEntity(id);}
        String go(UUID who,Item sell,int n,Item want,boolean repeat,int fate,boolean late){String no=TradeKeeper.send(level,village,near(),Goods.key(sell),n,Goods.key(want),repeat,who);if(no==null){s.trips.getLast().fate=fate;s.trips.getLast().late=late;}return no;}
        int near(){return d.villages.stream().filter(v->!v.physical).findFirst().orElseThrow().id;}
    }
    static final class Run extends Base {
        Run(GameTestHelper h){super(h);}
        @Override String name(){return "run";}
        final Map<BlockPos,BlockState> built=new HashMap<>(),around=new HashMap<>();Sites.Site pit;UUID who,other;double full;int count;Vec3 stood;long dug;BlockPos diamond;
        Sites.Said site(boolean wood,int... set){return Sites.place(level,village,f.offset(-20,1,20),Direction.NORTH,wood,set);}
        void start(){
            ground();
            // What a player has built before, and trees in the way.
            for(int x=-3;x<=3;x++)for(int z=-3;z<=3;z++)for(int y=1;y<=4;y++)if(Math.abs(x)==3||Math.abs(z)==3||y==4)put(f.offset(12+x,y,z),Blocks.COBBLESTONE);put(f.offset(12,1,0),Blocks.CHEST);for(int z=-20;z<=20;z++)put(f.offset(-9,0,z),Blocks.DIRT_PATH);put(f.offset(0,1,10),Blocks.OAK_SAPLING);for(int y=1;y<4;y++)put(f.offset(4,y,-12),Blocks.OAK_LOG);
            int trees=0;for(int x=-28;x<=20;x+=8)for(int z=-28;z<=28;z+=14){BlockPos p=f.offset(x,1,z);if(!level.getBlockState(p).isAir()||!level.getBlockState(p.below()).is(Blocks.GRASS_BLOCK))continue;set(p,Blocks.OAK_SAPLING);for(int i=0;i<40&&level.getBlockState(p).getBlock() instanceof SaplingBlock s;i++)s.advanceTree(level,p,level.getBlockState(p),level.getRandom());if(level.getBlockState(p).is(Blocks.OAK_LOG))trees++;else set(p,Blocks.AIR);}
            say("     木 "+trees+"本");place(core);check(village!=null&&village.coming==Settlers.FIRST,"村コアを置くと、最初の住民"+Settlers.FIRST+"人が来ることになる");
            check(player.getInventory().contains(x->x.is(CoreContent.TAG)),"倉庫の登録札を1枚もらえる");check(d.villages.stream().filter(v->!v.physical).count()==Desk.REMOTES,"取り引きする遠隔村が"+Desk.REMOTES+"か所できる");
            step("命令を使わずに、住民6人がそろった",200,()->people().size()==6&&village.coming==0,()->{board=WorkState.get(level).board(village.id);check(people().stream().allMatch(r->r.distanceToSqr(Vec3.atCenterOf(core))<400),"みんな村コアの近くにいる");});
            step("",200,()->tick>100,()->{
                long from=System.nanoTime();var said=Starter.build(level,village);say("     "+said.text()+" ("+(System.nanoTime()-from)/1000000+"ms)");check(said.done()&&(village.built&Starter.ALL)==Starter.ALL,"最初の建物が5つとも建った");
                built.forEach((p,b)->{if(level.getBlockState(p).getBlock()!=b.getBlock())say("     違う "+p.subtract(f).toShortString()+" "+b+" -> "+level.getBlockState(p));});check(built.entrySet().stream().allMatch(e->level.getBlockState(e.getKey()).getBlock()==e.getValue().getBlock()),"先に建ててあった小屋、チェスト、道、苗木、丸太の柱はそのまま");
                check(village.stores().size()==2&&in(Items.BREAD)==Starter.BREAD,"倉庫が登録済みで、パン"+in(Items.BREAD)+"個が入っている");check(!Starter.build(level,village).done()&&in(Items.BREAD)==Starter.BREAD,"2回目は建たない");
                int beds=0;for(BlockPos p:BlockPos.betweenClosed(f.offset(-45,-3,-45),f.offset(45,12,45)))if(level.getBlockState(p).getBlock() instanceof BedBlock)beds++;check(beds==16,"ベッドが8台ある");
                for(BlockPos p:BlockPos.betweenClosed(f.offset(-48,-14,-48),f.offset(48,14,48)))if(level.getBlockState(p).is(Blocks.FIRE))check(false,"火事");});
            step("6人とも、部屋のベッドを自分の物にした",2400,()->people().stream().allMatch(r->r.bed()!=null&&RoomKeeper.get(level).roomOfBed(r.bed())!=null),()->give(Items.BREAD,200));
            step("畑の収穫が倉庫に届いた",6000,()->in(Items.WHEAT)>0||board.baked>0,()->{});
            step("",10,()->true,()->{
                check(!site(false,5,32,64,0).done(),"狭くて深すぎる穴は断る: "+site(false,5,32,64,0).text());check(!site(false,8,16,64,0).done()&&!site(false,7,16,65,0).done()&&!site(false,7,16).done(),"選べない数は断る");
                check(!Sites.place(level,village,f.offset(-200,1,0),Direction.NORTH,false,new int[]{7,16,64,0}).done(),"村の外は断る");
                for(int x=-24;x<=-16;x++)for(int z=9;z<=21;z++)for(int y=1;y<=12;y++)set(f.offset(x,y,z),Blocks.AIR);diamond=f.offset(-20,-4,15);set(diamond,Blocks.DIAMOND_ORE);
                var said=site(false,7,16,64,0);check(said.done(),"目の前に採掘場ができた: "+said.text());pit=Sites.get(level).find(village.id,false);check(level.getBlockState(pit.at).is(Blocks.STONECUTTER)&&pit.at.equals(f.offset(-20,1,19)),"石切台が、立っている所の前に置かれた");
                BlockPos[] o=Sites.outline(pit);check(o[1].getX()-o[0].getX()==6&&o[1].getZ()==f.getZ()+17,"選んだ7×7が、石切台の先にある: "+o[0].toShortString()+" ～ "+o[1].toShortString());
                for(BlockPos p:BlockPos.betweenClosed(o[0].offset(-2,-20,-2),o[1].offset(2,3,2)))if(p.getX()<o[0].getX()||p.getX()>o[1].getX()||p.getZ()<o[0].getZ()||p.getZ()>o[1].getZ()||p.getY()<f.getY()-15)around.put(p.immutable(),level.getBlockState(p));});
            step("掘り始めた",6000,()->pit.done>=30,()->{check(!Sites.set(level,village,false,new int[]{9,16,64,0}).done(),"掘り始めた穴の広さは変えられない");check(Sites.pause(level,village,false).done()&&pit.paused,"休みにした");});
            step("",100,()->tick-since>60,()->dug=pit.done);
            step("休みの間は掘らない",700,()->tick-since>600,()->{check(pit.done==dug,"掘った数は"+dug+"個のまま: "+life.progress(village,pit));Sites.pause(level,village,false);helper.setTime(1000);});
            step("丸石が目標の64個になった",12000,()->in(Items.COBBLESTONE)>=64,()->{helper.setTime(1000);count=in(Items.COBBLESTONE);});
            step("",1300,()->tick-since>1200,()->{check(in(Items.COBBLESTONE)<=64+24,"そこで待つ ("+in(Items.COBBLESTONE)+"個): "+life.progress(village,pit));check(level.getBlockState(diamond).is(Blocks.DIAMOND_ORE)&&in(Items.DIAMOND)==0,"ふつうの設定では、ダイヤモンド鉱石は残す");check(Sites.set(level,village,false,new int[]{7,24,256,1}).done()&&pit.deep==24&&pit.every&&pit.goal==256,"深さ24、256個、全部の鉱石に変えた");pit.layer=Math.min(pit.layer,3);helper.setTime(1000);});
            step("ダイヤモンドも掘って倉庫に入れた",20000,()->{if(level.getOverworldClockTime()%24000>11000)helper.setTime(1000);return in(Items.DIAMOND)==1;},()->{
                around.forEach((p,b)->{if(!level.getBlockState(p).equals(b))say("     変わった "+p.subtract(f).toShortString()+" "+b+" -> "+level.getBlockState(p));});check(around.entrySet().stream().allMatch(e->level.getBlockState(e.getKey()).equals(e.getValue())||e.getValue().is(Blocks.GRASS_BLOCK)||e.getValue().is(Blocks.DIRT)),"穴の外は、何も変わっていない");var t=Sites.load(Sites.get(level).save()).find(village.id,false);check(t.wide==7&&t.deep==24&&t.goal==256&&t.every&&t.placed&&!t.paused,"設定は保存される");
                RaidKeeper.get(level);check(!Goods.LOOT.contains(Items.DIAMOND)&&Goods.LOOT.size()==15,"襲撃者が持ち去る品は、今まで通り");check(Sites.remove(level,village,false).done()&&level.getBlockState(f.offset(-20,1,19)).isAir()&&Sites.get(level).of(village.id).isEmpty(),"やめると、石切台もなくなる");
                var w=Sites.place(level,village,f.offset(20,1,20),Direction.WEST,true,new int[]{24,0,64,0});check(w.done()&&Sites.get(level).find(village.id,true).reach==24,"伐採場も作れる: "+w.text());Sites.pause(level,village,true);});
            step("",3000,()->{if(level.getOverworldClockTime()%24000>11000)helper.setTime(1000);return people().stream().filter(r->life.body(r.getUUID()).ready()).count()>=2;},()->{
                List<Resident> free=people().stream().filter(r->life.body(r.getUUID()).ready()).toList();who=free.get(0).getUUID();other=free.get(1).getUUID();give(Items.IRON_INGOT,192);
                check(kinhaven.Tr.ja(go(UUID.randomUUID(),Items.IRON_INGOT,16,Items.COAL,false,0,false)).contains("もう村にいない"),"知らない人は送れない");resident(other).setAge(-1000);check(kinhaven.Tr.ja(go(other,Items.IRON_INGOT,16,Items.COAL,false,0,false)).contains("まだ子供"),"子供は送れない");resident(other).setAge(0);
                Settler x=board.settler(who);full=x.fullness;stood=resident(who).position();check(go(who,Items.IRON_INGOT,16,Items.COAL,false,0,false)==null&&resident(who).away(),x.name+"が隊商と一緒に出かけた");check(!s.trips.getLast().food.isEmpty()||full>80,"旅の食料を持った: "+s.trips.getLast().food+" 満腹度 "+full+" → "+x.fullness);full=x.fullness;check(kinhaven.Tr.ja(go(who,Items.IRON_INGOT,16,Items.COAL,false,0,false)).contains("出かけている"),"同じ人は、もう1つの隊商に出せない");
                check(board.jobOf(who)==null&&kinhaven.Tr.ja(life.doing(who)).contains("隊商"),"村の仕事から外れた: "+life.doing(who));});
            step("",400,()->tick-since>300,()->{Resident r=resident(who);check(r.isNoAi()&&!r.isPickable()&&!r.canBeSeenAsEnemy()&&!r.isPushable()&&r.position().distanceTo(stood)<1,"村では見えず、さわれず、ねらわれない");r.hurtServer(level,level.damageSources().generic(),100);check(r.getHealth()>0,"傷つかない");
                check(board.settler(who).fullness==full&&board.jobOf(who)==null,"出かけている間は、お腹も減らず、仕事も割り当てられない");speed=20;});
            step("隊商が帰った",1500,()->s.trips.isEmpty(),()->speed=1);
            step("",40,()->tick-since>20,()->{Resident r=resident(who);check(!r.away()&&!r.isNoAi()&&r.isPickable()&&r.distanceToSqr(Vec3.atCenterOf(core))<200,"同じ人が、村コアの近くに戻った");check(in(Items.COAL)>0,"石炭"+in(Items.COAL)+"個を買ってきた");check(people().size()==6,"6人のまま");});
            step("",2000,()->ready(who),()->{check(go(who,Items.IRON_INGOT,16,Items.COAL,false,2,false)==null,"もう一度送り出した");speed=20;});
            step("行きに全部失った隊商も、手ぶらで帰る",1500,()->s.trips.isEmpty(),()->speed=1);
            step("",40,()->tick-since>20,()->{check(!resident(who).away()&&resident(who).isAlive(),"送った人は無事に帰った");for(String l:s.log.stream().map(e->e.text()).toList())say("     "+l);});
            step("",3000,()->ready(who),()->{check(go(who,Items.IRON_INGOT,16,Items.COAL,true,0,false)==null,"くり返しで送り出した");speed=20;});
            step("くり返しは、同じ人で出発し直す",6000,()->{for(Trip t:s.trips)t.fate=0;if(level.getOverworldClockTime()%24000>11000)helper.setTime(1000);return s.log.stream().filter(e->kinhaven.Tr.ja(e.text()).contains("帰り、")).count()>=4&&s.trips.getFirst().travelling();},()->{check(s.trips.getFirst().who.equals(who),"行く人は同じ");
                level.setBlock(core,Blocks.AIR.defaultBlockState(),3);});
            step("村コアを壊すと、出かけていた人も戻る",200,()->!village.active&&!resident(who).away(),()->{speed=1;CoreVillage old=village;BlockPos chest=village.stores().values().iterator().next().pos;BlockPos next=core.offset(5,0,3);people().getLast().teleportTo(next.getX()+.5,next.getY(),next.getZ()+.5);place(next);check(village==null,"住民が立っている所には、村コアを置けない");
                // Nor could it be put there if somebody else happened to stand on the spot.
                for(Resident r:people())if(r.getBoundingBox().intersects(new AABB(next)))r.teleportTo(core.getX()-3.5,core.getY(),core.getZ()+.5);place(next);say("     置き直した村 "+(village==null?"なし":village.id+" あと"+village.coming)+" 前 "+old.id+" 近くの人 "+people().stream().map(r->r.blockPosition().subtract(core.offset(5,0,3)).toShortString()).toList());check(village!=null&&village!=old&&village.coming==0,"少しずらして置き直しても、新しい住民は増えない");
                var b=WorkState.get(level).board(village.id);check(b.settlers().size()==6&&WorkState.get(level).board(old.id).settlers().isEmpty()&&life.body(who)!=null&&life.body(who).away()==false,"6人とも、新しい村の住民になった");check(!Starter.build(level,village).done(),"最初の建物を、もう一度もらうことはできない");Warehouses.get(level).toggle(chest,village.owner,true);check(village.stores().size()==2,"前の倉庫を登録し直せる");board=b;});
            step("新しい村でも働く",3000,()->{if(level.getOverworldClockTime()%24000>11000)helper.setTime(1000);return !board.jobs().isEmpty();},()->board.assertConsistent());begin();
        }
        boolean ready(UUID id){if(level.getOverworldClockTime()%24000>11000)helper.setTime(1000);return life.body(id).ready();}
        void put(BlockPos p,Block b){level.setBlock(p,b.defaultBlockState(),2);built.put(p.immutable(),b.defaultBlockState());}
    }
    static final class Save extends Base {
        Save(GameTestHelper h){super(h);}
        @Override String name(){return "save";}
        void start(){
            ground();place(core);
            step("3人来たところで終了する",200,()->people().size()==3,()->{});
            step("",10,()->true,()->{check(village.coming==3,"あと3人");Starter.build(level,village);give(Items.IRON_INGOT,32);});
            // The others are held back until the restart.
            step("",1200,()->tick-since>60&&life.body(people().getFirst().getUUID()).steady(),()->{Resident r=people().getFirst();check(TradeKeeper.send(level,village,near(),"minecraft:iron_ingot",16,"minecraft:coal",false,r.getUUID())==null&&r.away(),"1人が隊商で出かけた");s.trips.getFirst().fate=0;s.trips.getFirst().due=d.clock+2500;village.coming=3;CoreVillages.get(level).setDirty();check(true,"住民 "+people().size()+"人、あと"+village.coming+"人");});begin();
        }
    }
    static final class Resume extends Base {
        Resume(GameTestHelper h){super(h);}
        @Override String name(){return "resume";}
        int before;UUID who;
        void start(){
            force();village=CoreVillages.get(level).all().iterator().next();board=WorkState.get(level).board(village.id);before=board.settlers().size();who=s.trips.getFirst().who;check(who!=null&&village.coming>0&&(village.built&Starter.ALL)!=0,"行く人、来る途中の"+village.coming+"人、建物の記録が残っている ("+before+"人から)");int all=before+village.coming;
            step("",400,()->tick>100&&level.getEntity(who)!=null,()->check(resident(who).away()&&resident(who).isNoAi(),"再起動しても、出かけている人は出かけたまま"));
            step("残りの人も来た",400,()->board.settlers().size()==all&&village.coming==0,()->speed=20);step("隊商が帰った",3000,()->s.trips.isEmpty(),()->speed=1);
            step("",60,()->tick-since>30,()->{check(!resident(who).away()&&!resident(who).isNoAi(),"出かけていた人が戻って動き出した");check(in(Items.COAL)>0,"石炭が届いた");});begin();
        }
    }
}
