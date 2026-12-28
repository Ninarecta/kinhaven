package kinhaven.npc;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;
import kinhaven.EconomyState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** Looks into the villages for the tests. */
public final class TownsCheck {
    private final ServerLevel l;private final List<String> log;private final Map<BlockPos,BlockState> hut=new HashMap<>();
    public TownsCheck(ServerLevel l,List<String> log){this.l=l;this.log=log;}
    public static int shapes(ServerLevel l,BlockPos at,List<String> log){
        int bad=0,n=0;Set<String> said=new HashSet<>();
        for(Palette p:Palette.ALL){p.wares();for(String k:Builds.KINDS)for(int i=0;i<24;i++){
            n++;try{Shape s=Builds.make(k,p,i*7919L+k.hashCode());for(int t=0;t<4;t++){Shape q=s.turn(t);String b=q.broken();if(b!=null&&said.add(b)){bad++;log.add("FAIL "+p.id+" "+b);}for(BlockPos o:q.posts){for(int y=0;y<2;y++){BlockState x=q.blocks.get(o.above(y));if(x!=null&&!x.getCollisionShape(l,at).isEmpty()&&x.getCollisionShape(l,at).max(net.minecraft.core.Direction.Axis.Y)>.2&&said.add("post "+k)){bad++;log.add("FAIL "+p.id+" "+k+" 立つ場所に物がある "+o+" "+x);}}}
                    for(BlockPos o:q.beds){boolean ok=false;for(var dir:net.minecraft.core.Direction.Plane.HORIZONTAL)for(int far=1;far<=2;far++){BlockPos m=o.relative(dir,far);boolean free=true;for(int y=0;y<2;y++){BlockState x=q.blocks.get(m.above(y));free&=x==null||x.getCollisionShape(l,at).isEmpty();}ok|=free;}if(!ok&&said.add("bed "+k)){bad++;log.add("FAIL "+k+" ベッドの横に立てない "+o);}}}
            }catch(RuntimeException e){if(said.add(k+e.getMessage())){bad++;log.add("FAIL "+p.id+" "+k+" "+e);}}
        }for(Theme t:Theme.values())for(int i=0;i<6;i++)Builds.centre(p,t,i);}
        log.add("     "+n+"軒を描いた");
        // Set up, so that the blocks themselves can say whether they hold.
        int k=0;for(Palette p:Palette.ALL)for(String kind:Builds.KINDS){BlockPos o=at.offset(40,0,40);Shape s=Builds.make(kind,p,k++*31L);
            for(int x=-2;x<18;x++)for(int z=-2;z<18;z++)for(int y=-4;y<20;y++)l.setBlock(o.offset(x,y,z),y<0?Blocks.DIRT.defaultBlockState():Shape.AIR,18);
            s.blocks.forEach((q,b)->l.setBlock(o.offset(q),b,18));for(var e:s.blocks.entrySet()){BlockState b=e.getValue();if(!(b.getBlock() instanceof net.minecraft.world.level.block.CropBlock)&&!b.canSurvive(l,o.offset(e.getKey()))&&said.add(kind+b.getBlock())){bad++;log.add("FAIL "+p.id+" "+kind+" 落ちる物 "+e.getKey().toShortString()+" "+b);}}}
        return bad;
    }
    /** The nearest village of this size. */
    public int choose(int tier){EconomyState d=EconomyState.get(l);return Towns.get(l).all.values().stream().filter(t->d.villages.get(t.id).tier==tier).min(java.util.Comparator.comparingDouble(t->Math.hypot(t.ox,t.oz))).orElseThrow().id;}
    public boolean built(int id){return Towns.get(l).all.get(id).state==Town.State.BUILT;}
    /** Chests, beds, doors and bricks around a place, which residents at work do not change from one minute to the next. */
    public static String print(ServerLevel l,int[] at){int n=0;long sum=0;for(BlockPos p:BlockPos.betweenClosed(at[0]-80,at[1]-20,at[2]-80,at[0]+80,at[1]+30,at[2]+80)){BlockState s=l.getBlockState(p);if(s.isAir()||Ground.wild(s)||!(s.is(net.minecraft.tags.BlockTags.PLANKS)||s.is(net.minecraft.tags.BlockTags.STAIRS)||s.is(net.minecraft.tags.BlockTags.BEDS)||s.is(Blocks.CHEST)||s.is(net.minecraft.tags.BlockTags.DOORS)))continue;n++;sum=sum*31+p.asLong()+Block.getId(s.getBlock().defaultBlockState());}return n+"個 "+Long.toHexString(sum);}
    public boolean half(int id){Town t=Towns.get(l).all.get(id);return t.state==Town.State.BUILDING&&t.done>t.places.length/3;}
    public String left(int id){Town t=Towns.get(l).all.get(id);return t.done+"/"+t.places.length;}
    public int halfBuilt(){return Towns.get(l).all.values().stream().filter(t->t.state==Town.State.BUILDING&&t.places.length>0).mapToInt(t->t.id).findFirst().orElse(-1);}
    public void hut(BlockPos f){for(int x=0;x<5;x++)for(int z=0;z<5;z++)for(int y=0;y<4;y++)if(x==0||z==0||x==4||z==4||y==3){BlockPos p=f.offset(x,y,z);l.setBlock(p,Blocks.OAK_PLANKS.defaultBlockState(),3);hut.put(p,Blocks.OAK_PLANKS.defaultBlockState());}BlockPos c=f.offset(2,0,2);l.setBlock(c,Blocks.CHEST.defaultBlockState(),3);hut.put(c,l.getBlockState(c));}
    public boolean hutStands(){return hut.entrySet().stream().allMatch(e->l.getBlockState(e.getKey())==e.getValue());}
    public void standing(int id,BiConsumer<Boolean,String> check){
        Town t=Towns.get(l).all.get(id);var v=EconomyState.get(l).villages.get(id);int beds=0,lamps=0,falling=0,all=0;
        for(BlockPos p:BlockPos.betweenClosed(v.x-t.reach,v.y-6,v.z-t.reach,v.x+t.reach,v.y+24,v.z+t.reach)){BlockState s=l.getBlockState(p);if(s.isAir()||s.is(Blocks.WATER)||s.is(Blocks.LAVA))continue;all++;if(s.getBlock() instanceof net.minecraft.world.level.block.BedBlock)beds++;if(s.is(net.minecraft.tags.BlockTags.LANTERNS))lamps++;if(!s.canSurvive(l,p)&&!(s.getBlock() instanceof net.minecraft.world.level.block.CropBlock)){falling++;if(falling<6)log.add("     落ちる物 "+p.toShortString()+" "+s);}}
        log.add("     "+t.title()+" "+t.palette.label+" 大きさ"+v.tier+" ベッド"+beds/2+" 灯り"+lamps+" 道"+t.streets.size()+" 住民"+t.folk.stream().map(f->f.job.label).toList());check.accept(beds>=8&&lamps>=8,"家と灯りがある");check.accept(falling==0,"支えのない物が"+falling+"個");
        check.accept(t.folk.stream().filter(f->f.bed!=null).allMatch(f->l.getBlockState(f.bed).getBlock() instanceof net.minecraft.world.level.block.BedBlock),"住民のベッドが、その場所にある");
    }
    public void people(int id,ServerPlayer p,BiConsumer<Boolean,String> check){
        Town t=Towns.get(l).all.get(id);EconomyState d=EconomyState.get(l);var v=d.villages.get(id);long here=t.folk.stream().filter(f->People.body(f.id)!=null).count();check.accept(here==t.folk.size(),"住民が全員いる "+here+"/"+t.folk.size());check.accept(t.seen.contains(p.getUUID()),"着いたことが分かる");
        for(Town.Folk f:t.folk)if(f.job==Town.Job.MERCHANT||f.job==Town.Job.MASON){
            var o=Townsfolk.lines(l,t,f);log.add("     "+f.job.label+" "+o.stream().map(q->(q.buys()?"買う ":"売る ")+name(new ItemStack(q.item(),1))+" "+q.price()+"コイン×"+q.left()).toList());check.accept(o.size()>=(f.job==Town.Job.MASON?5:10),f.job.label+"の品が"+o.size()+"つ");
            // Nobody gets rich by buying and selling in one place.
            for(var a:o)for(var b:o)if(!a.buys()&&b.buys()&&a.item()==b.item())check.accept(a.price()>b.price(),"買ってすぐ売ると損をする: "+name(new ItemStack(a.item())));
            var body=People.body(f.id);if(body==null)continue;p.teleportTo(body.getX()+1,body.getY(),body.getZ());var s=kinhaven.trade.TradeState.get(l);
            // Without a village: emeralds from hand to hand.
            var v0=StallCheck.view(p,body);check.accept(v0.kind()==StallPayloads.EMERALDS,"村のない人は、エメラルドで払う");var x=v0.rows().stream().filter(q->!q.buys()&&q.left()>=2).findFirst().orElseThrow();var i=kinhaven.work.Goods.item(x.item());p.getInventory().add(new ItemStack(net.minecraft.world.item.Items.EMERALD,64));int gems=StallCheck.held(p,net.minecraft.world.item.Items.EMERALD),had=StallCheck.held(p,i),cost=(2*x.price()+319)/320;long[] before=v.stock.clone();
            check.accept(StallCheck.deal(p,body,x,2)==null&&StallCheck.held(p,i)==had+2&&StallCheck.held(p,net.minecraft.world.item.Items.EMERALD)==gems-cost,"エメラルド"+cost+"個で2個買った: "+x.item());d.assertConservation();check.accept(!java.util.Arrays.equals(before,v.stock),"取り引きが帳簿に載る");check.accept(StallCheck.row(p,body,i,false).left()==x.left()-2,"売れた数を覚えている");
            // With one: from its treasury into the hands.
            var home=kinhaven.core.CoreVillages.get(l).create(new BlockPos(v.x+3000,64,v.z+3000),p.getUUID(),"試験");s.pay(home.id,100000-s.money(home.id));var y=StallCheck.view(p,body);check.accept(y.kind()==StallPayloads.PURSE&&y.money()==100000,"村のある人は、自分の村の金庫で払う");gems=StallCheck.held(p,net.minecraft.world.item.Items.EMERALD);had=StallCheck.held(p,i);x=StallCheck.row(p,body,i,false);
            if(x.left()>0)check.accept(StallCheck.deal(p,body,x,1)==null&&s.money(home.id)==100000-x.price()&&StallCheck.held(p,i)==had+1&&StallCheck.held(p,net.minecraft.world.item.Items.EMERALD)==gems,"金庫の"+x.price()+"コインで買い、手元に入った");
            var e=StallCheck.row(p,body,net.minecraft.world.item.Items.EMERALD,true);if(f.job==Town.Job.MERCHANT){long was=s.money(home.id);check.accept(e!=null&&StallCheck.deal(p,body,e,5)==null&&s.money(home.id)==was+5L*e.price()&&StallCheck.held(p,net.minecraft.world.item.Items.EMERALD)==gems-5,"エメラルド5個を売って、金庫に入った");}
            d.assertConservation();kinhaven.core.CoreVillages.get(l).dissolve(home);p.getInventory().clearContent();
        }
        int walls=0;for(Town.Folk f:t.folk){var b=People.body(f.id);if(b!=null&&b.isInWall())walls++;}check.accept(walls==0,"壁に埋まった住民"+walls+"人");
        Town.Folk m=t.folk.stream().filter(f->f.job==Town.Job.MAYOR).findFirst().orElseThrow();var b=People.body(m.id);if(b!=null){int had=p.getInventory().countItem(net.minecraft.world.item.Items.EMERALD);b.halt();p.teleportTo(b.getX()+1,b.getY(),b.getZ());kinhaven.resident.Resident.talk.accept(b,p);kinhaven.resident.Resident.talk.accept(b,p);int got=p.getInventory().countItem(net.minecraft.world.item.Items.EMERALD)-had;check.accept(got>=2&&got<=5,"村長のお礼は1回だけ: エメラルド"+got);d.assertConservation();}
    }
    private void visit(int id,ServerPlayer p,Town.Job job){for(Town.Folk f:Towns.get(l).all.get(id).folk){var b=People.body(f.id);if(f.job!=job||b==null)continue;p.teleportTo(b.getX()+1.5,b.getY(),b.getZ()+1);kinhaven.resident.Resident.talk.accept(b,p);return;}}
    public void shop(int id,ServerPlayer p){visit(id,p,Town.Job.MERCHANT);}
    public void chat(int id,ServerPlayer p){visit(id,p,Town.Job.MAYOR);}
    private final Map<BlockPos,Block> before=new HashMap<>();
    public void remember(int id){Town t=Towns.get(l).all.get(id);var v=EconomyState.get(l).villages.get(id);for(BlockPos p:BlockPos.betweenClosed(v.x-20,v.y-3,v.z-20,v.x+20,v.y+12,v.z+20))before.put(p.immutable(),l.getBlockState(p).getBlock());}
    /** Leaves fall and grass grows by themselves. */
    public long changed(){return before.entrySet().stream().filter(e->{Block b=l.getBlockState(e.getKey()).getBlock();return b!=e.getValue()&&!Ground.wild(e.getValue().defaultBlockState());}).count();}
    private static String name(ItemStack s){return s.getHoverName().getString()+s.getCount();}
    public void asleep(int id,BiConsumer<Boolean,String> check){
        Town t=Towns.get(l).all.get(id);long n=0,all=0;for(Town.Folk f:t.folk)if(f.bed!=null){all++;var b=People.body(f.id);if(b!=null&&b.isSleeping())n++;else log.add("     起きている "+f.job.label+" "+(b==null?"いない":b.blockPosition().toShortString())+" ベッド "+f.bed.toShortString());}check.accept(n>=all*.7,"夜は寝る "+n+"/"+all);
    }
    public boolean gone(int id){Town t=Towns.get(l).all.get(id);return t.folk.stream().allMatch(f->People.body(f.id)==null&&l.getEntity(f.id)==null);}
    public void saved(BiConsumer<Boolean,String> check){
        Towns s=Towns.get(l);boolean same=true;for(Town t:s.all.values()){var n=t.save();same&=Town.load(n,BuiltInRegistries.BLOCK).save().equals(n);}check.accept(same,"保存して読み直しても同じ ("+s.all.size()+"村)");
    }
}
