package kinhaven;

import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import kinhaven.core.CoreContent;
import kinhaven.core.CoreVillages;
import kinhaven.core.VillageArea;
import kinhaven.map.MapContent;
import kinhaven.map.MapOrders;
import kinhaven.raid.RaidContent;
import kinhaven.family.FamilyKeeper;
import kinhaven.raid.RaidKeeper;
import kinhaven.room.RoomContent;
import kinhaven.realm.RealmKeeper;
import kinhaven.realm.RealmPayloads;
import kinhaven.realm.Realms;
import kinhaven.room.RoomKeeper;
import kinhaven.trade.TradeKeeper;
import kinhaven.work.VillageLife;
import kinhaven.work.WorkState;
import net.minecraft.commands.arguments.IntegerArgument;
import net.minecraft.commands.arguments.LongArgument;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.minecraft.commands.arguments.StringArgument;
import com.mojang.brigadier.context.CommandContext;
import kinhaven.resident.Resident;
import kinhaven.resident.ResidentContent;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.CommandPermissionLevels;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Containers;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;

/** Commands and low-frequency server HUD; no custom client or renderer is required. */
public final class ColonyPrototype implements ModInitializer {
    private static final Set<UUID> MONITORS=new HashSet<>();
    @Override public void onInitialize(){
        VillageRaidScenes.initTickets();ResidentContent.init(e->e.entityTags().contains(SettlerBody.TAG)||e.entityTags().contains("colony_resident"));CoreContent.init(ColonyPrototype::ledgerVillageIn);Settlers.init();kinhaven.build.Plots.init();RoomContent.init();RaidContent.init();MapContent.init();RealmKeeper.init();TradeKeeper.init();Desk.init();kinhaven.npc.Towns.init();Workshop.init();Keeps.init();Away.init();kinhaven.survey.Survey.init();kinhaven.build.PlanItem.init();kinhaven.street.StreetContent.init();kinhaven.npc.Visitors.init();kinhaven.resident.Resident.guide=(l,from,to)->l.dimension()==net.minecraft.world.level.Level.OVERWORLD?kinhaven.work.Tunnel.way(l,from,to).to():to;kinhaven.core.WarehouseTagItem.other=(l,at,player,operator)->{String s=kinhaven.work.Sites.toggle(l,at,player,operator);return s!=null?s:kinhaven.captive.CaptiveKeeper.toggle(l,at,player,operator);};
        CoreContent.details=(level,village)->{var lines=new java.util.ArrayList<>(RaidKeeper.get(level).describe(village));lines.addAll(VillageLife.get(level).describe(village,false));lines.addAll(kinhaven.captive.CaptiveKeeper.describe(level,village));lines.addAll(TradeKeeper.describe(level,village));String post=kinhaven.npc.Visitors.describe(level,village);if(!post.isEmpty())lines.add(post);lines.addAll(RoomKeeper.get(level).describe(village,false));return lines;};
        ServerEntityEvents.ENTITY_LOAD.register((entity,level)->{
            if(level.dimension()!=Level.OVERWORLD)return;
            if(entity.entityTags().contains("colony_transient_actor")){entity.discard();return;}
            if(entity instanceof Resident v&&v.entityTags().contains("colony_resident"))ColonyRuntime.get(level).attach(v);
        });
        ServerEntityEvents.ENTITY_UNLOAD.register((entity,level)->{if(level.dimension()==Level.OVERWORLD&&entity instanceof Resident)ColonyRuntime.get(level).detach(entity.getUUID());});
        ServerTickEvents.END_LEVEL_TICK.register(level->{
            if(level.dimension()!=Level.OVERWORLD)return;
            ColonyRuntime runtime=ColonyRuntime.get(level);runtime.tick();
            if(runtime.ticks%20==0){
                EconomyState data=EconomyState.get(level);
                PerformanceSnapshot.Sample sample=PerformanceSnapshot.publish(level,runtime,data);
                for(ServerPlayer player:level.players())if(MONITORS.contains(player.getUUID()))player.sendSystemMessage(Tr.text(Tr.of("Colony | %s ms/tick · p95 %s | 村 %s / NPC %s / 隊商 %s / 交戦 %s / 村襲撃 %s",String.format(Locale.ROOT,"%.2f",sample.meanMs()),String.format(Locale.ROOT,"%.2f",sample.p95Ms()),data.villages.size(),runtime.loaded.size(),data.caravans.size(),sample.scenes(),data.villageRaids.active.size())),true);
            }
        });
        ServerLifecycleEvents.SERVER_STOPPING.register(server->ColonyRuntime.shutdown());
        ServerLifecycleEvents.SERVER_STOPPED.register(server->{ColonyRuntime.clear();MONITORS.clear();PerformanceSnapshot.clear();});
        Renamed.init();
        CommandRegistrationCallback.EVENT.register((dispatcher,access,environment)->dispatcher.register(
            Commands.literal("colony").requires(Commands.hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS))
            .executes(c->reply(c,"/colony demo 100 | neighbor 100 | remote 1000 | status | resident | monitor | raid | route <from> <to> | buy <food/material/fuel/parts> <amount>"))
            .then(Commands.literal("demo").then(Commands.argument("population",IntegerArgument.integer(1,100)).executes(c->demo(c,false))))
            .then(Commands.literal("neighbor").then(Commands.argument("population",IntegerArgument.integer(1,100)).executes(c->demo(c,true))))
            .then(Commands.literal("remote").then(Commands.argument("count",IntegerArgument.integer(1,10000)).executes(c->{ServerLevel l=world(c);EconomyState d=EconomyState.get(l);int n=IntegerArgument.getInteger(c,"count");d.addRemote(n,BlockPos.containing(c.getSource().getPosition()).getX(),BlockPos.containing(c.getSource().getPosition()).getZ());return reply(c,Tr.of("遠隔村を%s追加。実チャンクや住民は生成しません。合計=%s",n,d.villages.size()));})))
            .then(Commands.literal("map").then(Commands.literal("villages").then(Commands.argument("count",IntegerArgument.integer(1,1000)).executes(c->{ServerLevel l=world(c);BlockPos at=BlockPos.containing(c.getSource().getPosition());int n=MapContent.surround(l,at.getX(),at.getZ(),IntegerArgument.getInteger(c,"count"),ColonyPrototype::ledgerVillageIn);return reply(c,Tr.of("地図の試験用に、遠隔村を%sか所、周りの区画に1つずつ追加しました。建物や住民は生成しません。合計=%s",n,EconomyState.get(l).villages.size()));}))))
            .then(Commands.literal("route").then(Commands.argument("from",IntegerArgument.integer(0)).then(Commands.argument("to",IntegerArgument.integer(0)).executes(c->{var d=EconomyState.get(world(c));int from=IntegerArgument.getInteger(c,"from"),to=IntegerArgument.getInteger(c,"to");String no=MapOrders.route(d,from,to);return reply(c,no!=null?no:Tr.of("定期交易ルート %s → %s",from,to));}))))
            .then(Commands.literal("towns").executes(c->{ServerLevel l=world(c);for(String s:kinhaven.npc.Towns.get(l).describe(l,BlockPos.containing(c.getSource().getPosition())))reply(c,s);return 1;}))
            .then(Commands.literal("status").executes(ColonyPrototype::status))
            .then(villageRaidCommands())
            .then(realmCommands())
            .then(Commands.literal("core").executes(c->{var l=world(c);var all=CoreVillages.get(l).all();if(all.isEmpty())return reply(c,Tr.of("コア村はまだありません。"));for(var v:all)for(Component line:CoreContent.describe(l,v))c.getSource().sendSuccess(()->line,false);return 1;})
                .then(Commands.literal("settle").executes(c->settle(c,10)).then(Commands.argument("count",IntegerArgument.integer(1,WorkState.MOST)).executes(c->settle(c,IntegerArgument.getInteger(c,"count")))))
                .then(Commands.literal("people").executes(ColonyPrototype::people))
                .then(Commands.literal("rooms").executes(c->{var v=coreHere(c);if(v==null)return reply(c,Tr.of("村コアの範囲の中で実行してください。"));for(String s:RoomKeeper.get(world(c)).describe(v,true))reply(c,s);return 1;}))
                .then(Commands.literal("raid").executes(c->coreRaid(c,4,-1))
                    .then(Commands.literal("status").executes(c->{var v=coreHere(c);if(v==null)return reply(c,Tr.of("村コアの範囲の中で実行してください。"));var lines=RaidKeeper.get(world(c)).describe(v);if(lines.isEmpty())return reply(c,Tr.of("この村はまだ襲撃を受けていません。"));for(String s:lines)reply(c,s);return 1;}))
                    .then(Commands.literal("stop").executes(c->{var v=coreHere(c);return v==null?reply(c,Tr.of("村コアの範囲の中で実行してください。")):reply(c,RaidKeeper.get(world(c)).stop(v)?Tr.of("襲撃を中止しました。"):Tr.of("襲撃は起きていません。"));}))
                    .then(Commands.literal("auto").then(Commands.literal("on").executes(c->autoRaid(c,true))).then(Commands.literal("off").executes(c->autoRaid(c,false))))
                    .then(Commands.argument("raiders",IntegerArgument.integer(1,RaidKeeper.MAX_RAIDERS)).executes(c->coreRaid(c,IntegerArgument.getInteger(c,"raiders"),-1))
                        .then(Commands.argument("guards",IntegerArgument.integer(0,RaidKeeper.MAX_GUARDS)).executes(c->coreRaid(c,IntegerArgument.getInteger(c,"raiders"),IntegerArgument.getInteger(c,"guards"))))))
                .then(Commands.literal("family").executes(c->{var v=coreHere(c);if(v==null)return reply(c,Tr.of("村コアの範囲の中で実行してください。"));for(String s:FamilyKeeper.describe(world(c),v))reply(c,s);return 1;})
                    .then(Commands.literal("wed").executes(c->{var v=coreHere(c);return reply(c,v==null?Tr.of("村コアの範囲の中で実行してください。"):FamilyKeeper.wedNow(world(c),v));}))
                    .then(Commands.literal("birth").executes(c->{var v=coreHere(c);return reply(c,v==null?Tr.of("村コアの範囲の中で実行してください。"):FamilyKeeper.birthNow(world(c),v));}))
                    .then(Commands.literal("grow").executes(c->{var v=coreHere(c);return reply(c,v==null?Tr.of("村コアの範囲の中で実行してください。"):FamilyKeeper.growNow(world(c),v));})))
                .then(Commands.literal("houses").executes(ColonyPrototype::houses))
                .then(Commands.literal("limit").executes(c->reply(c,Tr.of("住民の上限は1つの村に%s人です。",WorkState.get(world(c)).limit())))
                    .then(Commands.argument("count",IntegerArgument.integer(WorkState.USUAL,WorkState.MOST)).executes(c->{WorkState.get(world(c)).limit(IntegerArgument.getInteger(c,"count"));return reply(c,Tr.of("このワールドの住民の上限を、1つの村に%s人にしました。%s",WorkState.get(world(c)).limit(),Tr.of("村の段階で決まる上限 (集落%s、村%s、町%s人) のほうが多ければ、そちらになります。",kinhaven.build.Works.PEOPLE[0],kinhaven.build.Works.PEOPLE[1],kinhaven.build.Works.PEOPLE[2])));})))
                .then(Commands.literal("town").then(Commands.argument("people",IntegerArgument.integer(10,WorkState.MOST)).executes(ColonyPrototype::town)))
                .then(Commands.literal("captive").executes(c->{var v=coreHere(c);return reply(c,v==null?Tr.of("村コアの範囲の中で実行してください。"):kinhaven.captive.CaptiveKeeper.add(world(c),v,BlockPos.containing(c.getSource().getPosition())));}))
                .then(Commands.literal("sites").executes(c->{var v=coreHere(c);return reply(c,v==null?Tr.of("村コアの範囲の中で実行してください。"):SampleVillage.sites(world(c),v.core.below(),v.owner));}))
                .then(Commands.literal("sample").executes(ColonyPrototype::sample)))
            .then(Commands.literal("resident").executes(ColonyPrototype::resident))
            .then(Commands.literal("monitor").executes(c->{ServerPlayer p=c.getSource().getPlayerOrException();if(!MONITORS.add(p.getUUID()))MONITORS.remove(p.getUUID());return reply(c,Tr.of("負荷モニター %s",MONITORS.contains(p.getUUID())?"ON":"OFF"));}))
            .then(Commands.literal("raid").executes(c->{var l=world(c);var d=EconomyState.get(l);var v=nearest(l,BlockPos.containing(c.getSource().getPosition()));if(v==null)return reply(c,Tr.of("先に /colony demo 100 を実行してください。"));if(d.villages.size()<2)d.addRemote(1,v.x,v.z);var s=ColonyRuntime.get(l).encounter(v.id);return reply(c,s==null?Tr.of("同時実体化の上限です。"):Tr.of("隊商 #%s への襲撃を開始しました。",s.caravan.id));}))
            .then(Commands.literal("buy").then(Commands.argument("good",StringArgument.word()).then(Commands.argument("amount",IntegerArgument.integer(1,64)).executes(ColonyPrototype::buy))))
            .then(Commands.literal("supplies").executes(c->{give(c.getSource().getPlayerOrException(),new ItemStack(Items.EMERALD,64));return reply(c,Tr.of("試験用エメラルド64個。"));}))
        ));
    }
    private static LiteralArgumentBuilder<CommandSourceStack> realmCommands(){
        var root=Commands.literal("realm").executes(c->{for(String s:RealmKeeper.describe(world(c)))reply(c,s);return 1;})
            .then(Commands.literal("on").executes(c->{Realms r=RealmKeeper.attach(world(c));if(r.on())return reply(c,Tr.of("国と同盟は、もうオンです。"));if(!r.founded())return found(c,6);r.rest(false);return reply(c,Tr.of("国と同盟をオンにしました。止めた時の続きから始まります。"));}))
            .then(Commands.literal("off").executes(c->{Realms r=RealmKeeper.attach(world(c));if(!r.on())return reply(c,Tr.of("国と同盟は、もうオフです。"));r.rest(true);return reply(c,Tr.of("国と同盟をオフにしました。記録は残り、/colony realm on で続きから始まります。"));}))
            .then(Commands.literal("found").then(Commands.argument("count",IntegerArgument.integer(2,12)).executes(c->found(c,IntegerArgument.getInteger(c,"count")))))
            .then(Commands.literal("run").then(Commands.argument("turns",IntegerArgument.integer(1,50)).executes(c->{int n=IntegerArgument.getInteger(c,"turns");if(!Realms.get(world(c)).on())return reply(c,Tr.of("国と同盟はオフです。"));RealmKeeper.hurry(world(c),n);return reply(c,Tr.of("国の時間を%s期進めました。",n));})))
            .then(Commands.literal("dissolve").executes(c->{Realms.get(world(c)).dissolve();return reply(c,Tr.of("国をなくしました。村はそのまま残ります。"));}));
        String[] names={"","ally","war","peace","gift"};
        for(int i=RealmPayloads.ALLY;i<=RealmPayloads.GIFT;i++){int what=i;root.then(Commands.literal(names[i]).then(Commands.argument("realm",IntegerArgument.integer(0)).executes(c->reply(c,RealmKeeper.act(c.getSource().getPlayerOrException(),what,IntegerArgument.getInteger(c,"realm"))[1]))));}
        return root;
    }
    /** Twelve remote villages for each realm, added around the place when there are fewer. */
    private static int found(CommandContext<CommandSourceStack> c,int count){
        ServerLevel l=world(c);Realms r=RealmKeeper.attach(l);if(r.founded())return reply(c,r.on()?Tr.of("国はもうあります。"):Tr.of("国はもうあります。/colony realm on で続きから始まります。"));BlockPos at=BlockPos.containing(c.getSource().getPosition());
        int present=(int)EconomyState.get(l).villages.stream().filter(v->!v.physical).count(),added=present>=count*12?0:MapContent.surround(l,at.getX(),at.getZ(),count*12-present,ColonyPrototype::ledgerVillageIn);
        String no=r.found(EconomyState.get(l),count,l.getRandom().nextLong());return reply(c,no!=null?no:Tr.of("遠くの村を%sつの国に分けました。%s地図 (M) の「国」で見られます。",count,added>0?Tr.of("計算上の村を%sか所、周りに加えました (建物はありません)。",added):""));
    }
    private static LiteralArgumentBuilder<CommandSourceStack> villageRaidCommands(){
        return Commands.literal("village-raid").executes(ColonyPrototype::raidStatus)
            .then(Commands.literal("status").executes(ColonyPrototype::raidStatus).then(Commands.argument("id",LongArgument.longArg(1)).executes(c->describeRaid(c,EconomyState.get(world(c)).villageRaids.get(LongArgument.getLong(c,"id"))))))
            .then(Commands.literal("start").then(Commands.argument("village",IntegerArgument.integer(0)).executes(c->startRaid(c,4)).then(Commands.argument("strength",IntegerArgument.integer(1,20)).executes(c->startRaid(c,IntegerArgument.getInteger(c,"strength"))))))
            .then(Commands.literal("wave").then(Commands.argument("count",IntegerArgument.integer(1,10000)).executes(c->raidWave(c,4)).then(Commands.argument("strength",IntegerArgument.integer(1,20)).executes(c->raidWave(c,IntegerArgument.getInteger(c,"strength"))))))
            .then(Commands.literal("test").then(Commands.argument("count",IntegerArgument.integer(1,4)).executes(ColonyPrototype::raidTest)))
            .then(Commands.literal("intervene").then(Commands.argument("id",LongArgument.longArg(1)).executes(c->{var r=ColonyRuntime.get(world(c)).villageRaidScenes.intervene(LongArgument.getLong(c,"id"));return r==null?reply(c,Tr.of("終了済み・対象不明・実体化上限4のいずれかです。")):describeRaid(c,r.raid);})))
            .then(Commands.literal("withdraw").then(Commands.argument("id",LongArgument.longArg(1)).executes(c->reply(c,ColonyRuntime.get(world(c)).villageRaidScenes.withdraw(LongArgument.getLong(c,"id"))?Tr.of("数値戦闘へ戻しました。専用チャンクチケットを解放しました。"):Tr.of("実体化中の襲撃がありません。")))));
    }
    private static int startRaid(CommandContext<CommandSourceStack> c,int strength){
        var d=EconomyState.get(world(c));int id=IntegerArgument.getInteger(c,"village");
        if(id>=d.villages.size()||d.villages.get(id).physical)return reply(c,Tr.of("遠隔村のIDを指定してください。"));
        return describeRaid(c,d.villageRaids.start(d,id,strength));
    }
    private static int raidWave(CommandContext<CommandSourceStack> c,int strength){var d=EconomyState.get(world(c));int n=d.villageRaids.wave(d,IntegerArgument.getInteger(c,"count"),strength);return reply(c,Tr.of("遠隔村%sか所の襲撃を開始。チャンクはロードしません。/colony village-raid status",n));}
    private static int raidTest(CommandContext<CommandSourceStack> c){
        var l=world(c);var d=EconomyState.get(l);int n=IntegerArgument.getInteger(c,"count");var scenes=ColonyRuntime.get(l).villageRaidScenes;
        int available=(int)d.villages.stream().filter(v->!v.physical).count();if(available<n)d.addRemote(n-available,BlockPos.containing(c.getSource().getPosition()).getX(),BlockPos.containing(c.getSource().getPosition()).getZ());
        int made=0;for(var v:d.villages){if(made>=n||scenes.battles.size()>=scenes.limit)break;if(v.physical)continue;var r=d.villageRaids.start(d,v.id,4);if(scenes.battles.containsKey(r.id))continue;if(scenes.intervene(r.id)!=null){made++;describeRaid(c,r);}}
        return reply(c,Tr.of("遠隔戦場%sか所を準備中。33×33の試験床と守備隊・襲撃者を生成します。表示座標へ /tp で移動できます。",made));
    }
    private static int raidStatus(CommandContext<CommandSourceStack> c){
        var d=EconomyState.get(world(c));var s=ColonyRuntime.get(world(c)).villageRaidScenes;var r=d.villageRaids;
        reply(c,Tr.of("村襲撃: 進行=%s 完了=%s 防衛=%s 陥落=%s 実体戦=%s 準備=%s 専用チケット=%s 最大遅延=%stick",r.active.size(),r.completed,r.defended,r.sacked,s.fightingCount(),s.preparingCount(),s.ownedTicketChunks(),r.maxDelay));
        r.active.values().stream().sorted(Comparator.comparingLong(a->a.id)).limit(4).forEach(a->describeRaid(c,a));return 1;
    }
    private static int describeRaid(CommandContext<CommandSourceStack> c,VillageRaids.Raid r){
        if(r==null)return reply(c,Tr.of("襲撃IDがありません。直近256件まで保持します。"));var v=EconomyState.get(world(c)).villages.get(r.village);
        return reply(c,Tr.of("襲撃 #%s 村ID=%s %s 攻=%s/%s 守=%s/%s 人口被害=%s 損失=%s | /tp @s %s %s %s",r.id,r.village,r.status,r.attack,r.initialAttack,r.defense,r.initialDefense,r.casualties,Arrays.toString(r.lost),v.x,v.y+6,v.z));
    }
    private static kinhaven.core.CoreVillage coreHere(CommandContext<CommandSourceStack> c){return CoreVillages.get(world(c)).activeContaining(BlockPos.containing(c.getSource().getPosition()));}
    /** A negative number of guards means as many as fit the raid. */
    private static int coreRaid(CommandContext<CommandSourceStack> c,int raiders,int guards){
        var v=coreHere(c);if(v==null)return reply(c,Tr.of("村コアの範囲の中で実行してください。"));String problem=RaidKeeper.get(world(c)).start(v,raiders,guards<0?RaidKeeper.guardsFor(raiders):guards);
        return reply(c,problem==null?Tr.of("コア村 #%s への襲撃を始めました。/colony core raid status で様子を見られます。",v.id):problem);
    }
    private static int autoRaid(CommandContext<CommandSourceStack> c,boolean on){
        var v=coreHere(c);if(v==null)return reply(c,Tr.of("村コアの範囲の中で実行してください。"));RaidKeeper.get(world(c)).automatic(v,on?2:0);
        return reply(c,on?Tr.of("コア村 #%s では、所有者が村にいる夕方に、5日に1回ほど襲撃が起きます。強さは村の画面で変えられます。",v.id):Tr.of("コア村 #%s では、襲撃は自動で起きません。",v.id));
    }
    private static int settle(CommandContext<CommandSourceStack> c,int count){
        var l=world(c);var v=coreHere(c);if(v==null)return reply(c,Tr.of("村コアの範囲の中で実行してください。"));
        long beds=Settlers.freeBeds(l,v);int n=Settlers.invite(l,v,count);if(n==0)return reply(c,Tr.of("住民は1つの村に%s人までです。",kinhaven.build.Planner.limit(l,v.id)));
        return reply(c,Tr.of("コア村 #%s に住民%s人が順に来ます。%s",v.id,n,beds<n?Tr.of("空きベッドが%s台しかないため、残りの人は寝る場所がありません。",beds):""));
    }
    private static int people(CommandContext<CommandSourceStack> c){var v=coreHere(c);if(v==null)return reply(c,Tr.of("村コアの範囲の中で実行してください。"));var lines=VillageLife.get(world(c)).describe(v,true);if(lines.isEmpty())return reply(c,Tr.of("住民はまだいません。/colony core settle 10"));for(String s:lines)reply(c,s);return 1;}
    private static int sample(CommandContext<CommandSourceStack> c) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer p=c.getSource().getPlayerOrException();if(p.level().dimension()!=Level.OVERWORLD)return reply(c,Tr.of("オーバーワールドで実行してください。"));
        var l=world(c);BlockPos floor=p.blockPosition().below();String problem=CoreContent.placementProblem(l,floor.above());if(problem!=null)return reply(c,problem);
        var v=SampleVillage.build(l,floor,p.getUUID(),p.getGameProfile().name());SampleVillage.vary(l,floor);SampleVillage.spare(l,floor);p.teleportTo(floor.getX()+4.5,floor.getY()+1,floor.getZ()+.5);Settlers.invite(l,v,10);
        return reply(c,Tr.of("コア村 #%s の見本を45×45の範囲に作りました。住民10人が順に来ます。/colony core people で様子を見られます。",v.id));
    }
    private static int houses(CommandContext<CommandSourceStack> c) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer p=c.getSource().getPlayerOrException();if(p.level().dimension()!=Level.OVERWORLD)return reply(c,Tr.of("オーバーワールドで実行してください。"));
        var l=world(c);BlockPos floor=p.blockPosition().below();String problem=CoreContent.placementProblem(l,floor.above());if(problem!=null)return reply(c,problem);
        var v=SampleHouses.build(l,floor,p.getUUID(),p.getGameProfile().name());p.teleportTo(floor.getX()+2.5,floor.getY()+1,floor.getZ()+.5);Settlers.invite(l,v,10);
        return reply(c,Tr.of("コア村 #%s に、形の違う家5軒と倉庫、部屋にならない例3つを%s四方に作りました。/colony core rooms で判定を見られます。",v.id,SampleHouses.RADIUS*2+1));
    }
    private static int town(CommandContext<CommandSourceStack> c) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer p=c.getSource().getPlayerOrException();if(p.level().dimension()!=Level.OVERWORLD)return reply(c,Tr.of("オーバーワールドで実行してください。"));
        var l=world(c);int people=IntegerArgument.getInteger(c,"people");if(people>WorkState.get(l).limit())return reply(c,Tr.of("住民の上限は%s人です。先に /colony core limit %s を実行してください。",WorkState.get(l).limit(),people));
        BlockPos floor=p.blockPosition().below();String problem=CoreContent.placementProblem(l,floor.above());if(problem!=null)return reply(c,problem);
        var t=SampleTown.build(l,floor,p.getUUID(),p.getGameProfile().name(),people);p.teleportTo(floor.getX()+4.5,floor.getY()+1,floor.getZ()+.5);Settlers.invite(l,t.village(),people);
        return reply(c,Tr.of("コア村 #%s に、%s人用の試験村を97×97の範囲に作りました。家%s軒、畑%s株、倉庫%s棟。住民が順に来ます。",t.village().id,people,t.beds().size()/4,t.plants().size(),t.chests().size()/2));
    }
    /** Ledger villages a core must not overlap: the demo village's built area, or a remote village's battlefield. */
    static String ledgerVillageIn(ServerLevel level,VillageArea area){
        for(var v:EconomyState.get(level).villages)if((v.physical?demoArea(v.x,v.z):VillageArea.around(v.x,v.z,kinhaven.npc.Towns.reach(level,v.id))).overlaps(area)){String name=v.physical?"":kinhaven.npc.Towns.name(level,v.id);return !name.isEmpty()?name:(v.physical?Tr.of("検証村 ID "):Tr.of("遠隔村 ID "))+v.id;}
        return null;
    }
    static VillageArea demoArea(int x,int z){return new VillageArea(x-56,z-50,x+54,z+44);}
    private static ServerLevel world(CommandContext<CommandSourceStack> c){return c.getSource().getServer().overworld();}
    private static int reply(CommandContext<CommandSourceStack> c,String text){c.getSource().sendSuccess(()->Tr.text(text),false);return 1;}
    private static int demo(CommandContext<CommandSourceStack> c,boolean neighbor) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer p=c.getSource().getPlayerOrException();if(p.level().dimension()!=Level.OVERWORLD)return reply(c,Tr.of("オーバーワールドで実行してください。"));
        ServerLevel l=world(c);var d=EconomyState.get(l);int n=IntegerArgument.getInteger(c,"population");BlockPos center;
        if(neighbor&&!d.physicalVillages.isEmpty()){var first=d.physicalVillages.getFirst();int index=d.physicalVillages.size();center=new BlockPos(first.x+index%4*256,first.y,first.z+index/4*256);}else center=p.blockPosition().below();
        if(d.physicalVillages.stream().anyMatch(v->center.distSqr(new BlockPos(v.x,v.y,v.z))<160*160))return reply(c,Tr.of("この近くには既に検証村があります。負荷表示は /colony monitor、追加村は /colony neighbor 100 を使ってください。"));
        // Building the demo would overwrite real chests, so it is refused only where a core village stands.
        var core=CoreVillages.get(l).activeOverlapping(demoArea(center.getX(),center.getZ()));
        if(core!=null)return reply(c,Tr.of("コア村 #%s と重なるため検証村を作れません。離れた場所で実行してください。",core.id));
        var built=VillageBuilder.terrain(l,center,n,false);ColonyRuntime.get(l).queueVillage(built);
        if(d.villages.size()==1)d.addRemote(100,center.getX(),center.getZ());
        return reply(c,Tr.of("村ID=%s 床の中心=%s。住民%s人を5秒後に配置します。新しい平坦な検証用ワールド向けです。",built.node.id,center.toShortString(),n));
    }
    private static EconomyState.Village nearest(ServerLevel l,BlockPos at){return EconomyState.get(l).physicalVillages.stream().min(Comparator.comparingDouble(v->at.distSqr(new BlockPos(v.x,v.y,v.z)))).orElse(null);}
    private static int status(CommandContext<CommandSourceStack> c){
        var l=world(c);var d=EconomyState.get(l);var r=ColonyRuntime.get(l);d.assertConservation();
        reply(c,Tr.of("村=%s 実村=%s ロード住民=%s 保存個体=%s 移動隊商=%s 配送=%s 襲撃=%s 解決=%s 最大イベント遅延=%stick",d.villages.size(),d.physicalVillages.size(),r.loaded.size(),d.residents.size(),d.caravans.size(),d.delivered,d.attacks,d.resolved,d.maxEventDelay));
        for(var v:d.physicalVillages)reply(c,"ID "+v.id+" @ "+v.x+","+v.y+","+v.z+" stock="+Arrays.toString(v.stock)+" route="+v.tradeTo);
        return 1;
    }
    private static int resident(CommandContext<CommandSourceStack> c){var l=world(c);var r=ColonyRuntime.get(l);var v=r.loaded.values().stream().filter(e->e.isAlive()).min(Comparator.comparingDouble(e->e.position().distanceToSqr(c.getSource().getPosition()))).orElse(null);return reply(c,v==null?Tr.of("近くに検証住民がいません。"):EconomyState.get(l).residents.get(v.getUUID()).summary()+String.format(Locale.ROOT," HP=%.1f/%.1f",v.getHealth(),v.getMaxHealth()));}
    private static int buy(CommandContext<CommandSourceStack> c) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer p=c.getSource().getPlayerOrException();var l=world(c);var d=EconomyState.get(l);var v=nearest(l,p.blockPosition());
        if(v==null||p.blockPosition().distSqr(new BlockPos(v.x,v.y,v.z))>80*80)return reply(c,Tr.of("村の近くで取引してください。"));
        String good=StringArgument.getString(c,"good");int g=-1;for(int i=0;i<4;i++)if(EconomyState.GOODS[i].equals(good))g=i;
        if(g<0)return reply(c,Tr.of("商品は food / material / fuel / parts です。"));int amount=IntegerArgument.getInteger(c,"amount"),emeralds=0;
        var inventory=p.getInventory();for(int i=0;i<inventory.getContainerSize();i++){var s=inventory.getItem(i);if(s.is(Items.EMERALD))emeralds+=s.getCount();}
        if(emeralds<amount||v.stock[g]<amount)return reply(c,Tr.of("エメラルドまたは村の在庫が不足しています。"));
        int left=amount;for(int i=0;i<inventory.getContainerSize()&&left>0;i++){var s=inventory.getItem(i);if(s.is(Items.EMERALD)){int take=Math.min(left,s.getCount());s.shrink(take);left-=take;}}
        var item=switch(g){case 0->Items.BREAD;case 1->Items.IRON_INGOT;case 2->Items.COAL;default->Items.REDSTONE;};give(p,new ItemStack(item,amount));
        v.stock[g]-=amount;v.stock[4]+=amount;d.external[g]-=amount;d.external[4]+=amount;d.setDirty();d.assertConservation();return reply(c,Tr.of("%s ×%s をエメラルド%s個で購入しました。",good,amount,amount));
    }
    private static void give(ServerPlayer p,ItemStack s){if(!p.getInventory().add(s))Containers.dropItemStack(p.level(),p.getX(),p.getY(),p.getZ(),s);}
}
