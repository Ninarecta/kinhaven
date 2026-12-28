package kinhaven;

import kinhaven.core.CoreContent;
import kinhaven.core.CoreVillage;
import kinhaven.core.CoreVillages;
import kinhaven.core.VillageArea;
import kinhaven.core.Warehouses;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.storage.loot.BuiltInLootTables;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Stage 1 in two server runs on one world: "write" plays with a village through the player's own
 * interactions, "read" starts a new server process and compares the record with the real chests.
 */
public final class VillageCoreProbe {
    /** Far from the test structure and the mock players, so that only this test decides which chunks are loaded. */
    static final BlockPos CORE=new BlockPos(5000,100,5000),FAR=CORE.offset(-48,0,-48);
    static Path expectedFile(){return Path.of("core-expected.txt").toAbsolutePath();}
    @GameTest(maxTicks=3000) public void write(GameTestHelper helper){new Writer(helper).start();}
    @GameTest(maxTicks=1000) public void read(GameTestHelper helper){new Reader(helper).start();}

    abstract static class Base {
        final GameTestHelper helper;final ServerLevel level;final List<String> log=new ArrayList<>();
        Base(GameTestHelper h){helper=h;level=h.getLevel();}
        void check(boolean ok,String text){text=kinhaven.Tr.ja(text);log.add((ok?"OK   ":"FAIL ")+text);System.out.println("[VillageCoreProbe] "+log.getLast());if(!ok)throw helper.assertionException(Component.literal(text));}
        void force(BlockPos p,int radius,boolean on){for(int x=-radius;x<=radius;x++)for(int z=-radius;z<=radius;z++)level.setChunkForced((p.getX()>>4)+x,(p.getZ()>>4)+z,on);}
        boolean isLoaded(BlockPos p){return level.getChunkSource().getChunkNow(p.getX()>>4,p.getZ()>>4)!=null;}
        /** Independent of the code under test: adds up the real slots. Reading an unopened loot chest would open it. */
        Map<String,Long> real(BlockPos... at){
            Map<String,Long> n=new TreeMap<>();
            for(BlockPos p:at)if(level.getBlockEntity(p) instanceof ChestBlockEntity c&&c.getLootTable()==null)for(int i=0;i<27;i++){ItemStack s=c.getItem(i);if(!s.isEmpty())n.merge(BuiltInRegistries.ITEM.getKey(s.getItem()).toString(),(long)s.getCount(),Long::sum);}
            return n;
        }
    }

    static final class Writer extends Base {
        final CoreVillages data;final Warehouses houses;final EconomyState ledger;ServerPlayer owner,stranger;CoreVillage village;
        long[] ledgerBefore;int ledgerVillages,tick,unloadedAt=-1;
        final BlockPos single=CORE.offset(4,0,0),left=CORE.offset(8,0,0),loot=CORE.offset(0,0,8);
        Writer(GameTestHelper h){super(h);data=CoreVillages.get(level);houses=Warehouses.get(level);ledger=EconomyState.get(level);}
        void start(){
            check(data.all().isEmpty()&&ledger.villages.isEmpty(),"新しいワールドである");
            ledger.enabled=false;ledger.addRemote(3,0,0);ledger.addVillage(9000,100,9000,true,20);
            ledgerBefore=ledger.totals();ledgerVillages=ledger.villages.size();
            owner=player();stranger=player();
            force(CORE,3,true);force(CORE.offset(97,0,0),1,true);force(new BlockPos(9000,100,9000),1,true);
            helper.onEachTick(this::tick);
        }
        ServerPlayer player(){var p=helper.makeMockServerPlayerInLevel();p.setGameMode(GameType.SURVIVAL);return p;}
        void hold(ServerPlayer p,ItemStack s){p.setItemInHand(InteractionHand.MAIN_HAND,s);}
        /** The same server entry point as a real right click on the top face of the block. */
        void click(ServerPlayer p,BlockPos on,boolean sneak){
            p.setShiftKeyDown(sneak);p.gameMode.useItemOn(p,level,p.getMainHandItem(),InteractionHand.MAIN_HAND,new BlockHitResult(Vec3.atCenterOf(on),Direction.UP,on,false));p.setShiftKeyDown(false);
        }
        void placeCore(ServerPlayer p,BlockPos at){level.setBlockAndUpdate(at.below(),Blocks.STONE.defaultBlockState());hold(p,new ItemStack(CoreContent.CORE_ITEM,2));click(p,at.below(),false);}
        void tag(ServerPlayer p,BlockPos at){hold(p,new ItemStack(CoreContent.TAG));click(p,at,true);}
        void put(BlockPos at,int slot,Item item,int count){((Container)level.getBlockEntity(at)).setItem(slot,new ItemStack(item,count));}
        void chest(BlockPos at,ChestType type){level.setBlockAndUpdate(at,Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING,Direction.NORTH).setValue(ChestBlock.TYPE,type));}
        long stock(Item i){return Warehouses.get(level).inspect(village).stock().getOrDefault(BuiltInRegistries.ITEM.getKey(i).toString(),0L);}
        long recorded(Item i){return village.stock().getOrDefault(BuiltInRegistries.ITEM.getKey(i).toString(),0L);}

        void tick(){
            tick++;
            if(tick==40){cores();chests();}
            if(tick==60){background();}
            if(tick==100)check(recorded(Items.COBBLESTONE)==33,"確認操作なしでも、数tick後に変化が在庫の記録へ反映される");
            if(tick==120){
                // The last change happens in the same tick in which the chunk loses its ticket.
                // A forced chunk also keeps the two chunks around it loaded, so only the core's own chunk stays forced.
                put(FAR,1,Items.GOLD_INGOT,7);force(CORE,3,false);force(CORE,0,true);
            }
            if(tick>120&&unloadedAt<0){
                if(!isLoaded(FAR))unloadedAt=tick;else if(tick>1500)check(false,"遠いチャンクが未読込にならない");
            }
            if(unloadedAt>0&&tick==unloadedAt+40)unloaded();
        }
        void cores(){
            placeCore(owner,CORE);village=data.activeAtCore(CORE);
            check(level.getBlockState(CORE).is(CoreContent.CORE)&&village!=null&&village.owner.equals(owner.getUUID()),"村コアを置くと、所有者つきの村が1つできる");
            check(village.area().equals(new VillageArea(4952,4952,5048,5048)),"範囲はコアから前後左右48ブロック");
            check(owner.getMainHandItem().getCount()==1,"設置で村コアを1個使う");
            BlockPos near=CORE.offset(96,0,0),next=CORE.offset(97,0,0);
            placeCore(owner,near);check(level.getBlockState(near).isAir()&&owner.getMainHandItem().getCount()==2&&data.all().size()==1,"範囲が1ブロックでも重なると置けず、アイテムも減らない");
            placeCore(stranger,next);CoreVillage second=data.activeAtCore(next);check(second!=null&&second.id!=village.id,"重ならなければ隣に別の村ができる");
            chest(next.offset(3,0,0),ChestType.SINGLE);put(next.offset(3,0,0),0,Items.APPLE,5);tag(stranger,next.offset(3,0,0));
            stranger.gameMode.destroyBlock(next);check(!second.active&&data.ownerOfStore(next.offset(3,0,0))==null,"コアを壊すと村は止まり、倉庫の登録も外れる");
            check(real(next.offset(3,0,0)).equals(Map.of("minecraft:apple",5L)),"コアを壊してもチェストと中身は残る");
            placeCore(stranger,next);check(data.activeAtCore(next)==second&&second.stores().size()==1&&Warehouses.get(level).inspect(second).stock().equals(Map.of("minecraft:apple",5L)),"同じ所有者が同じ場所へ置き直すと、村IDと倉庫が戻る");
            level.setBlock(next,Blocks.AIR.defaultBlockState(),2|16);
            BlockPos demo=new BlockPos(9000,102,9000);placeCore(owner,demo);check(level.getBlockState(demo).isAir()&&data.activeAtCore(demo)==null,"検証村と重なる場所には置けない");
            check(ledger.villages.size()==ledgerVillages&&Arrays.equals(ledger.totals(),ledgerBefore),"コア村は5資源の台帳と隊商交易に加わらない");
        }
        void chests(){
            chest(single,ChestType.SINGLE);tag(stranger,single);check(village.stores().isEmpty(),"所有者以外は倉庫を登録できない");
            tag(owner,single);check(village.stores().size()==1,"所有者は札でチェストを登録できる");
            hold(owner,new ItemStack(Items.WHEAT,40));click(owner,single,false);var menu=owner.containerMenu;
            check(menu!=owner.inventoryMenu,"登録したチェストは普段どおり開ける");
            int hand=27;while(hand<menu.slots.size()&&!menu.getSlot(hand).getItem().is(Items.WHEAT))hand++;
            menu.clicked(hand,0,ContainerInput.QUICK_MOVE,owner);check(stock(Items.WHEAT)==40,"手で入れた40個が在庫に出る");
            int inChest=0;while(!menu.getSlot(inChest).getItem().is(Items.WHEAT))inChest++;
            menu.clicked(inChest,1,ContainerInput.PICKUP,owner);check(stock(Items.WHEAT)==20,"手で半分取り出すと在庫が20個になる");
            menu.setCarried(ItemStack.EMPTY);owner.closeContainer();

            // Facing north, the left half connects to its clockwise neighbour (east).
            chest(left,ChestType.LEFT);BlockPos right=ChestBlock.getConnectedBlockPos(left,level.getBlockState(left));chest(right,ChestType.RIGHT);
            put(left,0,Items.IRON_INGOT,10);put(right,0,Items.IRON_INGOT,5);tag(owner,left);
            var s=houses.inspect(village);check(stock(Items.IRON_INGOT)==15&&s.chests()==2,"ラージチェストは1か所で、中身も一度だけ数える (15個)");
            tag(owner,right);check(stock(Items.IRON_INGOT)==0&&village.stores().size()==1,"反対側を札で触ると、両側の登録が外れる");
            tag(owner,right);check(stock(Items.IRON_INGOT)==15,"登録し直すと同じ数に戻る");
            level.destroyBlock(right,true);check(stock(Items.IRON_INGOT)==10&&real(left).equals(Map.of("minecraft:iron_ingot",10L)),"片側を壊すと、残った側の10個だけになる");
            chest(left,ChestType.LEFT);chest(right,ChestType.RIGHT);put(right,3,Items.COAL,8);
            check(stock(Items.COAL)==8&&houses.inspect(village).chests()==2,"登録済みチェストに足した側も、同じ倉庫として数える");

            BlockPos broken=CORE.offset(-4,0,0);chest(broken,ChestType.SINGLE);put(broken,0,Items.DIAMOND,3);tag(owner,broken);check(stock(Items.DIAMOND)==3,"壊す前は3個");
            owner.gameMode.destroyBlock(broken);check(recorded(Items.DIAMOND)==0&&data.ownerOfStore(broken)==null,"チェストを壊すと、その分が在庫から消えて登録も外れる");
            check(village.stock().equals(real(single,left,right)),"壊した後の在庫が、残ったチェストの実物と一致する");

            chest(loot,ChestType.SINGLE);var lootChest=(ChestBlockEntity)level.getBlockEntity(loot);lootChest.setLootTable(BuiltInLootTables.SIMPLE_DUNGEON);tag(owner,loot);
            check(data.ownerOfStore(loot)==village&&lootChest.getLootTable()!=null,"未開封の戦利品チェストは、数えるだけでは開封されない");
            BlockPos outside=CORE.offset(0,0,49);force(outside,0,true);chest(outside,ChestType.SINGLE);tag(owner,outside);check(data.ownerOfStore(outside)==null,"範囲の外のチェストは登録できない");
            chest(FAR,ChestType.SINGLE);put(FAR,0,Items.GOLD_INGOT,12);tag(owner,FAR);check(stock(Items.GOLD_INGOT)==12,"範囲の端のチェストも登録できる");
            check(Arrays.equals(ledger.totals(),ledgerBefore),"倉庫の実アイテムは5資源の台帳に二重計上されない");
            check(CoreVillages.load(data.save()).save().equals(data.save()),"保存形式の往復で内容が変わらない");
        }
        long scannedBefore;int scanStart;
        void background(){
            check(data.activeAtCore(CORE.offset(97,0,0))==null,"通知の出ない方法でコアが消えても、村が止まる");
            put(single,5,Items.COBBLESTONE,33);scannedBefore=houses.scanned;scanStart=tick;
            helper.runAfterDelay(30,()->check(houses.scanned-scannedBefore<=31L*Warehouses.SCAN_BUDGET,"1tickに読むチェストは"+Warehouses.SCAN_BUDGET+"個までに収まる"));
        }
        void unloaded(){
            var s=houses.inspect(village);
            check(s.stock().getOrDefault("minecraft:gold_ingot",0L)==19&&s.unloadedChests()==1,"未読込の倉庫は、読込が外れる直前の数 (19個) を保つ");
            check(!isLoaded(FAR),"在庫を確かめても、未読込のチャンクを読み込まない");
            try{
                List<String> lines=new ArrayList<>();lines.add("id="+village.id);lines.add("owner="+village.owner);lines.add("stores="+village.stores().keySet());lines.add("stock="+village.stock());
                Files.write(expectedFile(),lines);report("write");
            }catch(Exception e){throw new RuntimeException(e);}
            helper.succeed();
        }
        void report(String phase)throws Exception{VillageCoreProbe.report(phase,log);}
    }

    static final class Reader extends Base {
        int tick;CoreVillage village;List<String> expected;
        Reader(GameTestHelper h){super(h);}
        List<String> state(){return List.of("id="+village.id,"owner="+village.owner,"stores="+village.stores().keySet(),"stock="+village.stock());}
        void start(){
            var data=CoreVillages.get(level);try{expected=Files.readAllLines(expectedFile());}catch(Exception e){throw new RuntimeException(e);}
            village=data.activeAtCore(CORE);check(village!=null,"再起動後も村が残っている");
            check(state().equals(expected),"再起動後の村ID・所有者・倉庫・在庫が、終了前と一致する");
            check(!isLoaded(FAR),"確認のためにチャンクを読み込んでいない");
            check(data.all().stream().filter(v->v.active).count()==1&&data.all().size()==2,"コアを失った村は止まったまま残っている");
            force(CORE,3,true);helper.onEachTick(this::tick);
        }
        void tick(){
            if(++tick!=60)return;
            check(isLoaded(FAR)&&level.getBlockState(CORE).is(CoreContent.CORE),"再起動後もコアのブロックがある");
            var s=Warehouses.get(level).inspect(village);
            BlockPos[] at=village.stores().values().stream().map(x->x.pos).toArray(BlockPos[]::new);
            System.out.println("[VillageCoreProbe] stock="+s.stock()+" real="+real(at)+" unloaded="+s.unloadedChests());
            check(level.getBlockEntity(CORE.offset(0,0,8)) instanceof ChestBlockEntity c&&c.getLootTable()!=null,"戦利品チェストは再起動後も未開封のまま");
            check(s.unloadedChests()==0&&s.stock().equals(real(at)),"再読込した実物のチェストと在庫が一致する");
            check(state().equals(expected),"実物を数え直しても、終了前の記録と同じ");
            try{VillageCoreProbe.report("read",log);}catch(Exception e){throw new RuntimeException(e);}
            helper.succeed();
        }
    }
    static void report(String phase,List<String> log)throws Exception{
        Path out=Path.of(System.getProperty("colony.probe.output"));Files.createDirectories(out);
        Files.write(out.resolve("village-core-"+System.getProperty("colony.core.repeat","1")+"-"+phase+".txt"),log);
    }
}
