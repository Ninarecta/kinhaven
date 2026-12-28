package kinhaven;

import kinhaven.core.Warehouses;
import kinhaven.resident.Resident;
import kinhaven.work.Goods;
import kinhaven.work.Settler;
import kinhaven.work.Sites;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.Container;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.SaplingBlock;
import net.minecraft.world.level.block.StonecutterBlock;
import net.minecraft.world.level.block.state.BlockState;

/** Residents fell trees and dig a pit. Every block around is compared with a picture taken before. */
public final class GatherProbe {
    @GameTest(maxTicks=80000) public void run(GameTestHelper h){new Run(h).start();}

    static final class Run extends VillageLifeProbe.Base {
        record Step(String text,int limit,BooleanSupplier when,Runnable then){}
        final List<Step> steps=new ArrayList<>();int at,since,worked,worked2;Resident first;boolean capped;final BlockPos f=VillageLifeProbe.FLOOR,cutter=f.offset(-8,1,0),table=f.offset(14,1,0);
        final List<BlockPos> trees=new ArrayList<>();final Map<BlockPos,BlockState> before=new HashMap<>();Sites.Site pit,wood;long stones,used;
        Run(GameTestHelper h){super(h);}
        @Override String name(){return "gather";}
        /** The pit is deeper than the box of the other tests. */
        @Override net.minecraft.world.phys.AABB box(){return super.box().inflate(0,20,0);}
        @Override void write(){try{Path out=Path.of(System.getProperty("colony.probe.output"));Files.createDirectories(out);Files.write(out.resolve("gather-run-"+System.getProperty("colony.gather.repeat","1")+".txt"),log);}catch(Exception e){throw new RuntimeException(e);}}
        void step(String text,int limit,BooleanSupplier when,Runnable then){steps.add(new Step(text,limit,when,then));}
        void hold(String text,int ticks,Runnable then){int[] n={0};step(text,ticks+10,()->++n[0]>=ticks,then);}
        void set(BlockPos p,Block b){level.setBlock(p,b.defaultBlockState(),3);}
        String tag(BlockPos p,UUID who){return Sites.toggle(level,p,who,false);}
        /** Is this block one of the steps which may be dug? */
        boolean inPit(BlockPos p){int x=p.getX()-f.getX()+18,z=p.getZ()-f.getZ()+4,k=f.getY()-p.getY();if(k<0||k>=Sites.DEEP||x<0||z<0||x>=Sites.WIDE||z>=Sites.WIDE)return false;int r=Sites.ring(x,z);return r<0||r>k;}
        void grow(BlockPos p){for(int i=0;i<40&&level.getBlockState(p).is(BlockTags.SAPLINGS);i++)((SaplingBlock)level.getBlockState(p).getBlock()).advanceTree(level,p,level.getBlockState(p),level.getRandom());}
        long standing(){return trees.stream().filter(p->level.getBlockState(p).is(BlockTags.LOGS)).count();}
        void start(){
            build(9);
            for(int x=-22;x<=-8;x++)for(int z=-7;z<=7;z++)for(int y=-20;y<=-1;y++)set(f.offset(x,y,z),y==-1?Blocks.DIRT:Blocks.STONE);SampleVillage.ground(level,f);
            set(f.offset(-15,-2,0),Blocks.IRON_ORE);set(f.offset(-14,-2,1),Blocks.COPPER_ORE);set(f.offset(-16,-3,0),Blocks.COAL_ORE);set(f.offset(-13,-2,2),Blocks.GOLD_ORE);set(f.offset(-17,-3,-2),Blocks.WATER);set(f.offset(-13,-3,-1),Blocks.GRAVEL);
            level.setBlock(cutter,Blocks.STONECUTTER.defaultBlockState().setValue(StonecutterBlock.FACING,Direction.WEST),3);set(table,Blocks.FLETCHING_TABLE);
            for(int x:new int[]{9,14,19})for(int z:new int[]{-5,5}){BlockPos p=f.offset(x,1,z);set(p,x==9?Blocks.BIRCH_SAPLING:Blocks.OAK_SAPLING);grow(p);if(!level.getBlockState(p).is(BlockTags.LOGS))set(p,Blocks.AIR);else trees.add(p);}
            check(trees.size()>=4,"木が"+trees.size()+"本育った");
            // Things which only look like trees: a hut of logs with real leaves on it, and a post with leaves put there by a player.
            for(int y=1;y<=3;y++){set(f.offset(17,y,0),Blocks.OAK_LOG);set(f.offset(18,y,0),Blocks.OAK_PLANKS);}for(int x=15;x<=19;x++)for(int z=-1;z<=1;z++)level.setBlock(f.offset(x,4,z),Blocks.OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.DISTANCE,1),2);
            for(int y=1;y<=4;y++)set(f.offset(11,y,0),Blocks.OAK_LOG);for(int x=10;x<=12;x++)for(int z=-1;z<=1;z++)level.setBlock(f.offset(x,5,z),Blocks.OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT,true),2);
            UUID owner=village.owner;check(kinhaven.Tr.ja(tag(cutter,new UUID(9,9))).contains("所有者ではない"),"ほかの人は登録できない");
            set(f.offset(-15,1,2),Blocks.OAK_PLANKS);check(kinhaven.Tr.ja(tag(cutter,owner)).contains("掘ってはいけない"),"掘る場所に建てた物があると、登録できない");set(f.offset(-15,1,2),Blocks.AIR);
            String x1=tag(cutter,owner),x2=tag(table,owner);check(kinhaven.Tr.ja(x1).contains("登録しました")&&kinhaven.Tr.ja(x2).contains("登録しました"),"採掘場と伐採場を登録した: "+x1+" "+x2);check(Sites.toggle(level,chest,owner,false)==null,"チェストは今まで通り、倉庫の札として扱う");
            for(BlockPos p:trees)say("     木 "+p.subtract(f)+" 根元の下 "+level.getBlockState(p.below())+" "+Sites.why(level,p));pit=Sites.get(level).of(village.id).get(0);wood=Sites.get(level).of(village.id).get(1);
            // Built after the pit was registered.
            set(f.offset(-13,1,3),Blocks.OAK_FENCE);
            for(BlockPos p:BlockPos.betweenClosed(f.offset(-30,-22,-30),f.offset(30,14,30)))before.put(p.immutable(),level.getBlockState(p));
            stones=before.entrySet().stream().filter(e->inPit(e.getKey())&&e.getValue().is(Blocks.STONE)).count();
            hold("食べ物が足りないうちは、木も石も取らない",1200,()->{check(pit.done==0&&wood.done==0||life.meals(village)>=18,"食べ物 "+life.meals(village)+"食分、掘った数 "+pit.done);Goods.put((Container)level.getBlockEntity(chest),Items.BREAD,64);initial.merge(Items.BREAD,64L,Long::sum);Warehouses.get(level).refresh(village);worked=tick;});
            step("木を1本切り、苗を植え直した",6000,()->wood.done>=1&&trees.stream().anyMatch(p->level.getBlockState(p).is(BlockTags.SAPLINGS)),()->{});
            step("木を全部切った",24000,()->standing()==0,()->{/* A new sapling may have grown up already. */check(wood.done>=trees.size(),"切ったのは"+wood.done+"本だけ (原木 "+logs()+"個)");});
            step("丸石が256個になった",30000,()->present(Items.COBBLESTONE)>=Sites.STONES,()->{});
            hold("",1500,()->{long n=pit.done;check(present(Items.COBBLESTONE)<=Sites.STONES+24,"それ以上は掘らずに待つ ("+present(Items.COBBLESTONE)+"個)");worked2=tick;capped=true;});
            step("採掘場を掘り終えた",60000,()->pit.finished,()->{
                say("     働き始めてから"+(tick-worked)+"tick 、丸石を使い続けた後半は"+(tick-worked2)+"tick。丸石 "+(present(Items.COBBLESTONE)+used)+"個、鉄の原石 "+present(Items.RAW_IRON)+"、銅の原石 "+present(Items.RAW_COPPER)+"、石炭 "+present(Items.COAL));
                long left=before.entrySet().stream().filter(e->inPit(e.getKey())&&level.getBlockState(e.getKey()).is(Blocks.STONE)).count();check(present(Items.COBBLESTONE)+used==stones-left,"なくなった石"+(stones-left)+"個と、丸石の数が同じ (残した石 "+left+"個)");
                check(present(Items.RAW_IRON)==1&&present(Items.COAL)==1&&present(Items.RAW_COPPER)>=2,"鉱石も集めた");check(level.getBlockState(f.offset(-13,-2,2)).is(Blocks.GOLD_ORE),"金鉱石は残した");
                check(level.getBlockState(f.offset(-17,-3,-2)).is(Blocks.WATER)&&BlockPos.betweenClosedStream(f.offset(-20,-18,-6),f.offset(-9,0,6)).filter(p->!level.getFluidState(p).isEmpty()).count()==1,"水の隣は掘らず、水は流れ出していない");
                check(level.getBlockState(f.offset(-13,0,3)).is(Blocks.GRASS_BLOCK)&&level.getBlockState(f.offset(-13,1,3)).is(Blocks.OAK_FENCE),"後から建てた柵と、その下の土は残した");untouched();
                for(BlockPos p:trees)grow(p);check(standing()>=1,"植え直した苗が"+standing()+"本の木に育った");wood.done=0;});
            step("育った木を、また切った",12000,()->wood.done>=1,()->{});
            step("",10,()->true,()->{var r=first=people().getFirst();r.stopSleeping();r.teleportTo(f.getX()-16.5,f.getY()-2,f.getZ()-2.5);say("     水の隣に残った柱の上に、1人を立たせた");});
            step("柱の上に立った人は、穴から出た",3000,()->first.getY()>=f.getY()+.9,()->say("     "+(life.lifted>0?"出る道がなく、縁へ移した":"自分で下りて、歩いて出た")));
            step("",10,()->true,()->{var r=first;BlockPos h=f.offset(-6,0,-14);for(BlockPos q:BlockPos.betweenClosed(h.offset(-1,-3,-1),h.offset(1,-1,1)))level.setBlock(q,Blocks.STONE.defaultBlockState(),3);for(int i=0;i<3;i++)level.setBlock(h.below(i),Blocks.AIR.defaultBlockState(),3);r.stopSleeping();r.teleportTo(h.getX()+.5,h.getY()-2,h.getZ()+.5);kinhaven.work.WorkState.get(level).boardOf(r.getUUID()).settler(r.getUUID()).fullness=30;say("     深さ3のくぼみに、お腹の空いた1人を落とした");});
            step("くぼみから助け出され、食事をした",3000,()->life.rescued>=1&&kinhaven.work.WorkState.get(level).boardOf(first.getUUID()).settler(first.getUUID()).fullness>40,()->{});
            step("夜になる前に、全員が穴から出て倉庫へ行ける",3000,()->tick%20==0&&people().stream().allMatch(r->r.isSleeping()||r.getY()>=f.getY()+.9&&r.canReach(chest,2)),()->{
                set(cutter,Blocks.AIR);set(table,Blocks.AIR);});
            hold("",250,()->{check(Sites.get(level).all.isEmpty(),"石切台と矢細工台を壊すと、登録もなくなる");check(Sites.load(Sites.get(level).save()).save().equals(Sites.get(level).save()),"記録を保存して読み直せる");
                check(board.settlers().stream().allMatch(s->s.fullness>0),"空腹で弱った人はいない (最低 "+Math.round(board.settlers().stream().mapToDouble(s->s.fullness).min().orElse(0))+")");for(Settler s:board.settlers())say("     "+s.name+" 収穫"+s.harvested+" 伐採"+s.felled+" 採掘"+s.mined+" 納入"+s.delivered);say("     仕事の結果 "+board.outcomes);});
            helper.onEachTick(this::tick);
        }
        long logs(){return present(Items.OAK_LOG)+present(Items.BIRCH_LOG);}
        /** Everything but the pit, the trees and the fields is as it was. */
        void untouched(){
            int n=0;for(var e:before.entrySet()){
                BlockPos p=e.getKey();BlockState a=e.getValue(),b=level.getBlockState(p);if(a.getBlock()==b.getBlock())continue;if(inPit(p)&&b.isAir())continue;
                boolean tree=(a.is(BlockTags.LOGS)&&trees.stream().anyMatch(t->t.closerThan(p,16)&&Math.abs(t.getX()-p.getX())<=4&&Math.abs(t.getZ()-p.getZ())<=4)&&!(p.getZ()==f.getZ()))||a.is(BlockTags.LEAVES)&&!a.getValue(LeavesBlock.PERSISTENT)||trees.contains(p)||trees.contains(p.above());
                // A sapling which was put back may have grown up by itself meanwhile, and been felled again but for its last leaves.
                tree|=a.isAir()&&(b.is(BlockTags.LEAVES)&&!b.getValue(LeavesBlock.PERSISTENT)||b.is(BlockTags.LOGS))&&trees.stream().anyMatch(t->Math.abs(t.getX()-p.getX())<=6&&Math.abs(t.getZ()-p.getZ())<=6);
                if(tree)continue;if(a.is(Blocks.GRASS_BLOCK)&&b.is(Blocks.DIRT)||a.is(Blocks.DIRT)&&b.is(Blocks.GRASS_BLOCK))continue;if(p.getY()==f.getY()+1&&p.getZ()>=f.getZ()+8)continue;if(n++<5)say("     変わったブロック "+p.subtract(f)+" "+a+" → "+b);
            }
            check(n==0,"採掘場、切った木、畑のほかは、1ブロックも変わっていない");
        }
        void tick(){
            if(over)return;tick++;if(tick%20==0)balance();if(tick>100&&level.getOverworldClockTime()%24000>11000)helper.setTime(1000);if(tick%3000==0)ripen();if(tick%200==0&&capped&&!pit.finished)for(BlockPos p:List.of(chest,chest.east())){Container c=(Container)level.getBlockEntity(p);int n=Goods.count(c,Items.COBBLESTONE);if(n>0){Goods.take(c,Items.COBBLESTONE,n);used+=n;initial.merge(Items.COBBLESTONE,(long)-n,Long::sum);}}
            Step s=steps.get(at);if(s.when.getAsBoolean()){if(!s.text.isEmpty())check(true,s.text+" ("+(tick-since)+"tick)");s.then.run();at++;since=tick;if(at==steps.size())done();}
            else if(tick-since>s.limit){for(String l:life.describe(village,true))say("     "+l);say("     "+board.outcomes);for(Resident r:people())say("     "+r.blockPosition().subtract(f));check(false,"時間切れ: "+s.text);}
        }
    }
}
