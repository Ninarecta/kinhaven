package kinhaven;

import kinhaven.core.CoreVillages;
import kinhaven.npc.StallCheck;
import kinhaven.npc.StallPayloads;
import kinhaven.npc.Visitors;
import kinhaven.resident.Resident;
import kinhaven.street.Post;
import kinhaven.street.StreetContent;
import kinhaven.work.Goods;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** The trading post, the merchants who come to it, and the streets. */
public final class StreetProbe {
    @GameTest(maxTicks=40000) public void visit(GameTestHelper h){new Visit(h).start();}
    @GameTest(maxTicks=8000) public void roads(GameTestHelper h){new Roads(h).start();}
    @GameTest(maxTicks=8000) public void save(GameTestHelper h){new Save(h).start();}
    @GameTest(maxTicks=8000) public void resume(GameTestHelper h){new Resume(h).start();}

    abstract static class Base extends FirstProbe.Base {
        Base(GameTestHelper h){super(h);}
        final BlockPos post=f.offset(10,1,-14);
        @Override void write(){try{Path out=Path.of(System.getProperty("colony.probe.output"));Files.createDirectories(out);Files.write(out.resolve("street-"+name()+"-"+System.getProperty("colony.street.repeat","1")+".txt"),log);}catch(Exception e){throw new RuntimeException(e);}}
        Visitors guests(){return Visitors.get(level);}
        void hang(BlockPos at){player.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(StreetContent.SIGN));player.gameMode.useItemOn(player,level,player.getMainHandItem(),InteractionHand.MAIN_HAND,new BlockHitResult(Vec3.atCenterOf(at.below()),Direction.UP,at.below(),false));}
        /** A warehouse of one chest. */
        void store(){BlockPos c=core.offset(3,0,3);level.setBlock(c,Blocks.CHEST.defaultBlockState(),3);check(kinhaven.core.Warehouses.get(level).toggle(c,player.getUUID(),false)==kinhaven.core.Warehouses.Result.ADDED,"倉庫を登録した");}
        int visitors(){return level.getEntitiesOfClass(net.minecraft.world.entity.Mob.class,box(),e->e.entityTags().contains("colony_visitor")).size();}
        /** Residents of the village only. */
        String town(){return Tr.ja(Visitors.describe(level,village));}
    }
    static final class Visit extends Base {
        Visit(GameTestHelper h){super(h);}
        @Override String name(){return "visit";}
        Resident m;
        void start(){
            ground();place(core);step("",300,()->people().size()==6&&village.coming==0,()->{board=kinhaven.work.WorkState.get(level).board(village.id);helper.setTime(12000);for(int i=0;i<4;i++)d.addVillage(f.getX()+1500+i*600,64,f.getZ(),false,120);
                player.setPos(post.getX()+4.5,post.getY(),post.getZ()+.5);hang(post);check(level.getBlockState(post).is(StreetContent.SIGN)&&post.equals(Post.of(level,village)),"看板を置くと、そこが交易所になる: "+town());store();check(Post.look(level,village).stars()==0,"何もない交易所は、星なし");});
            step("",80,()->tick-since>60,()->{check(guests().phase(village.id)==-1,"夜には来ない: "+town());helper.setTime(24500);});
            step("朝に、商人が来る",200,()->guests().phase(village.id)==0,()->{m=guests().merchant(village.id);check(m!=null&&visitors()==3,"商人、護衛、ラマの3体: "+visitors());check(m.blockPosition().distSqr(post)>200,"離れた所から来る: "+m.blockPosition().subtract(post).toShortString());check(board.settlers().size()==6,"住民には数えない");});
            step("歩いて交易所に着いた",1300,()->guests().phase(village.id)==1,()->{say("     "+(tick-since)+"tick "+town());check(m.blockPosition().distManhattan(post)<8,"看板のそばにいる: "+m.blockPosition().subtract(post).toShortString());});
            step("",100,()->tick-since>80,()->{
                var give=StallCheck.rows(player,m,false);var take=StallCheck.rows(player,m,true);var v=StallCheck.view(player,m);check(give.size()==5&&take.size()>=4,"売る品"+give.size()+"、買う品"+take.size());check(v.kind()==StallPayloads.HOME&&v.money()==s.money(village.id),"持ち主は、村の金庫で払う");
                for(var x:v.rows())say("     "+(x.buys()?"買う ":"売る ")+x.item()+" "+x.price()+"コイン 残り"+x.left()+" 倉庫"+x.have());
                for(var a:give)for(var b:take)if(a.item().equals(b.item()))check(a.price()>b.price(),"買ってすぐ売ると損をする "+a.item());
                m.interact(player,InteractionHand.MAIN_HAND,Vec3.ZERO);check(m.listening()&&player.containerMenu==player.inventoryMenu,"話しかけると足を止め、標準の取引画面は開かない");
                // Into the warehouse, from the treasury.
                var x=give.stream().filter(q->q.left()>=2).findFirst().orElseThrow();var i=Goods.item(x.item());long had=s.money(village.id);if(had<x.price()*2L)check(StallCheck.deal(player,m,x,2).contains("残高"),"残高が足りないと買えない");s.pay(village.id,x.price()*3L-had);
                int was=in(i),hand=StallCheck.held(player,i);long stock=d.external[kinhaven.trade.Wares.of(i).good()];check(StallCheck.deal(player,m,x,2,x.price()-1).contains("値段"),"見ていた値段と違えば、取り引きしない");check(StallCheck.deal(player,m,x,x.left()+1).contains("あと"),"1日の数より多くは買えない");
                check(StallCheck.deal(player,m,x,2)==null,"2個買えた: "+x.item());check(in(i)==was+2&&StallCheck.held(player,i)==hand&&s.money(village.id)==x.price()&&d.external[kinhaven.trade.Wares.of(i).good()]==stock-2,"倉庫に2個入り、金庫から"+x.price()*2+"コインだけ減り、相手の村の在庫も2個減った");
                check(StallCheck.row(player,m,i,false).left()==x.left()-2,"残りの数が減った");check(StallCheck.deal(player,m,x,2).contains("残高"),"残高より多くは買えない");sound();
                // Out of the warehouse, into the treasury. Not the food of the residents.
                give(Items.EMERALD,10);var y=StallCheck.row(player,m,Items.EMERALD,true);had=s.money(village.id);check(y!=null&&y.have()==in(Items.EMERALD),"エメラルドは、どの商人も買う");check(StallCheck.deal(player,m,y,10)==null&&in(Items.EMERALD)==y.have()-10&&s.money(village.id)==had+10L*y.price(),"倉庫のエメラルド10個が、"+10*y.price()+"コインになった");check(StallCheck.deal(player,m,y,in(Items.EMERALD)+1).contains("足りません"),"ない物は売れない");sound();
                // No room.
                var full=new java.util.HashMap<net.minecraft.world.Container,java.util.List<ItemStack>>();for(var c:chests()){var l=new java.util.ArrayList<ItemStack>();for(int k=0;k<c.getContainerSize();k++){l.add(c.getItem(k).copy());c.setItem(k,new ItemStack(Items.DIRT,64));}full.put(c,l);}s.pay(village.id,x.price()*5L);had=s.money(village.id);check(StallCheck.deal(player,m,x,1).contains("空き")&&s.money(village.id)==had,"倉庫が満杯なら、買わずに知らせる");full.forEach((c,l)->{for(int k=0;k<l.size();k++)c.setItem(k,l.get(k));});
                // Somebody without a village, then a helper, then the owner of another village.
                var guest=helper.makeMockServerPlayerInLevel();guest.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);guest.setPos(m.getX()+1,m.getY(),m.getZ());var g=StallCheck.view(guest,m);check(g.kind()==StallPayloads.EMERALDS&&g.money()==0&&StallCheck.row(guest,m,Items.EMERALD,true)==null,"村のない人は、エメラルドで払う");
                x=StallCheck.row(guest,m,i,false);check(StallCheck.deal(guest,m,x,1).contains("エメラルド"),"エメラルドがないと買えない");guest.getInventory().add(new ItemStack(Items.EMERALD,40));had=s.money(village.id);was=in(i);int cost=(x.price()+319)/320;check(StallCheck.deal(guest,m,x,1)==null&&StallCheck.held(guest,i)==1&&StallCheck.held(guest,Items.EMERALD)==40-cost,"エメラルド"+cost+"個で1個買い、手元に入った");check(in(i)==was&&s.money(village.id)==had+Math.max(1,x.price()*5/100),"倉庫は変わらず、場所代 "+(s.money(village.id)-had)+"コインが村に入る");sound();
                CoreVillages.get(level).help(village,guest.getUUID(),"友達",true);check(StallCheck.view(guest,m).kind()==StallPayloads.HOME,"手伝う人は、村の金庫を使える");CoreVillages.get(level).help(village,guest.getUUID(),"友達",false);
                var other=CoreVillages.get(level).create(core.offset(400,0,0),guest.getUUID(),"友達");s.pay(other.id,x.price()*2L);had=s.money(village.id);check(StallCheck.view(guest,m).kind()==StallPayloads.PURSE&&StallCheck.view(guest,m).money()==x.price()*2L,"別の村の持ち主は、自分の村の金庫で払う");x=StallCheck.row(guest,m,i,false);check(x.left()<1||StallCheck.deal(guest,m,x,1)==null&&s.money(other.id)==x.price()&&StallCheck.held(guest,i)==2&&s.money(village.id)-had==Math.max(1,x.price()*5/100),"友達の金庫から払い、品は友達の手元に入った");y=StallCheck.row(guest,m,Items.EMERALD,true);long mine=s.money(other.id);int gems=StallCheck.held(guest,Items.EMERALD);check(StallCheck.deal(guest,m,y,5)==null&&StallCheck.held(guest,Items.EMERALD)==gems-5&&s.money(other.id)==mine+5L*y.price(),"手持ちのエメラルド5個が、友達の村のコインになった");sound();
                // At the treasury itself.
                player.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(Items.EMERALD,64));had=s.money(village.id);long worth=kinhaven.trade.TradeKeeper.gems(level,village,64);var sold=kinhaven.trade.TradeKeeper.sellGems(level,village,player);check(sold.done()&&player.getMainHandItem().isEmpty()&&s.money(village.id)==had+worth,"手のエメラルド64個を、金庫が"+worth+"コインで引き取った");check(worth<64L*320*80/100&&kinhaven.trade.TradeKeeper.gems(level,village,64)<worth,"続けて売ると、値が下がる");check(!kinhaven.trade.TradeKeeper.sellGems(level,village,player).done(),"手に何もなければ、何も起きない");});
            // A nicer street: roads, lamps and decoration.
            step("",40,()->tick-since>20,()->{for(int i=-8;i<=8;i++)set(post.offset(i,-1,3),Blocks.COBBLESTONE);for(int i=0;i<4;i++)set(post.offset(-6+i*4,0,5),StreetContent.LAMP);Block[] b={StreetContent.CRATE,StreetContent.SACKS,StreetContent.PLANTER,StreetContent.COUNTER};for(int i=0;i<4;i++)set(post.offset(-6+i*3,0,-3),b[i]);});
            step("道と街灯と飾りで、星が3つになる",300,()->Post.look(level,village).stars()==3,()->{say("     "+town());helper.setTime(24000+11400);});
            step("夕方に帰る",900,()->guests().phase(village.id)==-1,()->{check(visitors()==0,"だれも残らない");say("     "+town());check(guests().next(village.id)==2*24000+500,"星3つなら、次の日にまた来る: "+guests().next(village.id));helper.setTime(2*24000+600);});
            step("次の日も来た",200,()->guests().phase(village.id)==0,()->{m=guests().merchant(village.id);check(StallCheck.rows(player,m,false).size()==11,"星3つの商人は、11品を売る");});
            step("着いた",1300,()->guests().phase(village.id)==1,()->{level.setBlock(post,Blocks.AIR.defaultBlockState(),3);});
            step("看板をこわすと、帰る",100,()->guests().phase(village.id)==-1,()->{check(visitors()==0&&Post.of(level,village)==null&&town().isEmpty(),"交易所ではなくなった");hang(post);guests().soon(village.id);helper.setTime(3*24000+600);});
            step("看板を置き直すと、また来る",300,()->guests().phase(village.id)==0,()->{guests().merchant(village.id).hurtServer(level,level.damageSources().genericKill(),10000);});
            step("商人が倒れると、いなくなる",100,()->guests().phase(village.id)==-1,()->{check(guests().next(village.id)>=6*24000,"しばらく来ない: "+town());});
            step("",60,()->tick-since>40,()->{check(visitors()==0,"だれも残らない");check(people().size()==6,"住民は6人のまま");});begin();
        }
    }
    /** Steps and lamps beside roads. The ground rises in the east, by one for every three blocks. */
    static final class Roads extends Base {
        Roads(GameTestHelper h){super(h);}
        @Override String name(){return "roads";}
        int count(Block b){int n=0;for(BlockPos p:BlockPos.betweenClosed(f.offset(-45,-1,-45),f.offset(45,12,45)))if(level.getBlockState(p).is(b))n++;return n;}
        void walk(kinhaven.build.Works.Village w,int z){for(int x=-20;x<=40;x++)for(int y=8;y>=0;y--)if(level.getBlockState(f.offset(x,y,z)).is(Blocks.COBBLESTONE)){kinhaven.street.Streets.walked(level,village,board,w,f.offset(x,y,z));break;}}
        void start(){
            ground();place(core);step("",300,()->people().size()==6&&village.coming==0,()->{
                board=kinhaven.work.WorkState.get(level).board(village.id);check(Starter.build(level,village).done(),"建物が建った");var w=kinhaven.build.Works.get(level).of(village.id);player.setPos(core.getX(),core.getY()+20,core.getZ());for(var r:people())r.teleportTo(core.getX()+.5,core.getY(),core.getZ()-3.5);
                // Away from every building: the first of these rows which is still free.
                int z=0;for(int k=-40;k<=40&&z==0;k++){boolean ok=true;for(BlockPos p:BlockPos.betweenClosed(f.offset(-20,1,k-3),f.offset(24,8,k+3)))ok&=level.getBlockState(p).isAir()||kinhaven.work.Sites.wild(level.getBlockState(p));if(ok&&Math.abs(k)>5)z=k;}check(z!=0,"何もない列 "+z);
                for(int x=-20;x<=40;x++){int top=x>24?(x-22)/3:0;set(f.offset(x,top,z),Blocks.COBBLESTONE);}int bare=count(Blocks.COBBLESTONE),hung=count(Blocks.LANTERN),poles=count(Blocks.SPRUCE_FENCE);
                w.rules[kinhaven.build.Works.LAMPS]=1;walk(w,z);check(count(Blocks.COBBLESTONE_STAIRS)==6,"坂の6か所が階段になった: "+count(Blocks.COBBLESTONE_STAIRS));check(bare-count(Blocks.COBBLESTONE)==6,"丸石の数は変わらない");for(int x=25;x<=40;x+=3){var s=level.getBlockState(f.offset(x,(x-22)/3,z));check(s.is(Blocks.COBBLESTONE_STAIRS)&&s.getValue(net.minecraft.world.level.block.StairBlock.FACING)==Direction.EAST,"東へ上がる階段 "+x);}
                check(count(Blocks.TORCH)<=3&&kinhaven.street.Streets.lamps==0,"材料がない間は、街灯は立たない");give(Items.SPRUCE_LOG,20);give(Items.LANTERN,2);give(Items.COAL,10);kinhaven.street.Streets.clear();walk(w,z);int n=kinhaven.street.Streets.lamps;check(n>=3&&n<=6,"60ブロックの道に、街灯が"+n+"本");check(count(Blocks.LANTERN)==hung+2&&in(Items.LANTERN)==0&&in(Items.COAL)==10-(n-2)&&in(Items.SPRUCE_LOG)==20-n,"ランタンがなくなると、石炭でたいまつにする");check(count(Blocks.SPRUCE_FENCE)==poles+2*n,"柵の柱");
                kinhaven.street.Streets.clear();walk(w,z);check(kinhaven.street.Streets.lamps==n&&count(Blocks.COBBLESTONE_STAIRS)==6,"もう一度通っても増えない");check(kinhaven.build.Works.load(kinhaven.build.Works.get(level).save()).of(village.id).street.equals(w.street),"保存される");
                // A wall which somebody has built beside another road.
                int q=z>0?z-9:z+9;for(int x=24;x<=40;x++){int top=x>24?(x-22)/3:0;set(f.offset(x,top,q),Blocks.COBBLESTONE);set(f.offset(x,top+1,q+1),Blocks.OAK_PLANKS);}int was=count(Blocks.COBBLESTONE_STAIRS);walk(w,q);check(count(Blocks.COBBLESTONE_STAIRS)==was&&kinhaven.street.Streets.lamps==n,"そばにだれかの建てた物があると、何も変えない");
                // Room for a house where a lamp stands.
                int lx=0;for(long k:w.street){BlockPos p=BlockPos.of(k);if(level.getBlockState(p).is(Blocks.SPRUCE_FENCE)&&p.getX()<f.getX())lx=p.getX();}var land=new kinhaven.build.Land(level,village.core,kinhaven.build.Land.around(village.core,45));BlockPos lamp=null;for(long k:w.street)if(level.getBlockState(BlockPos.of(k)).is(Blocks.SPRUCE_FENCE)&&BlockPos.of(k).getX()==lx){lamp=BlockPos.of(k);break;}
                check(lamp!=null&&land.at(lamp.getX()-land.x0,lamp.getZ()-land.z0)!=kinhaven.build.Land.NONE,"街灯のある所にも、家を建てられる");});begin();
        }
    }
    static final class Save extends Base {
        Save(GameTestHelper h){super(h);}
        @Override String name(){return "save";}
        void start(){
            ground();place(core);step("",300,()->people().size()==6&&village.coming==0,()->{player.setPos(post.getX()+4.5,post.getY(),post.getZ()+.5);hang(post);store();helper.setTime(24600);});
            step("商人が着いた",1500,()->guests().phase(village.id)==1,()->{Resident m=guests().merchant(village.id);give(Items.EMERALD,3);var x=StallCheck.row(player,m,Items.EMERALD,true);check(StallCheck.deal(player,m,x,3)==null,"エメラルド3個を売った");say("     "+town());});step("",40,()->tick-since>20,()->{});begin();
        }
    }
    static final class Resume extends Base {
        Resume(GameTestHelper h){super(h);}
        @Override String name(){return "resume";}
        void start(){
            force();village=CoreVillages.get(level).all().iterator().next();board=kinhaven.work.WorkState.get(level).board(village.id);player=helper.makeMockServerPlayerInLevel();player.getAbilities().invulnerable=true;player.setPos(post.getX()+4.5,post.getY(),post.getZ()+.5);helper.setTime(26000);
            /* The land is loaded at its own speed. */step("再起動しても、商人は交易所にいる",3000,()->guests().merchant(village.id)!=null,()->{/* The player of a test is another one each time. */CoreVillages.get(level).help(village,player.getUUID(),"試験",true);check(guests().phase(village.id)==1&&visitors()==3&&guests().merchant(village.id).blockPosition().distManhattan(post)<8,"同じ所に、3体だけ: "+town());check(StallCheck.row(player,guests().merchant(village.id),Items.EMERALD,true).left()==61,"取り引きした回数も残っている");});begin();
        }
    }
}
