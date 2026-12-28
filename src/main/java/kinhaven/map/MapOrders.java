package kinhaven.map;

import kinhaven.Tr;
import kinhaven.ColonyRuntime;
import kinhaven.EconomyState;
import kinhaven.VillageRaids;
import kinhaven.map.MapPayloads.Answer;
import kinhaven.map.MapPayloads.Order;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.commands.CommandPermissionLevels;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/** Orders given on the map. Each one is checked here as if nobody had checked it before, and then does what the command does. */
public final class MapOrders {
    private MapOrders(){}
    private static final class Last {long at;boolean warned;}
    private static final Map<UUID,Last> LAST=new HashMap<>();
    static void clear(){LAST.clear();}
    public static void forget(UUID player){LAST.remove(player);}
    /** The same permission as /colony. */
    public static boolean may(ServerPlayer p){return CommandPermissionLevels.LEVEL_GAMEMASTERS.check(p.permissions());}

    /** Also used by /colony route. Returns why it is not possible, or null when it was done. */
    public static String route(EconomyState data,int from,int to){
        if(from<0||to<0||from>=data.villages.size()||to>=data.villages.size()||from==to)return Tr.of("村IDを確認してください。");
        data.villages.get(from).tradeTo=to;data.setDirty();return null;
    }
    public static void receive(ServerPlayer p,Order o,Consumer<CustomPacketPayload> out){
        long now=p.level().getServer().getTickCount();Last last=LAST.get(p.getUUID());
        if(last!=null&&now-last.at<MapRules.ORDER_GAP){if(!last.warned){last.warned=true;out.accept(new Answer(false,Tr.of("命令は0.5秒に1回までです。少し待ってください。")));}return;}
        if(last==null)LAST.put(p.getUUID(),last=new Last());last.at=now;last.warned=false;
        String no=refuse(p,o);if(no!=null){out.accept(new Answer(false,no));return;}
        ServerLevel level=p.level();EconomyState data=EconomyState.get(level);var scenes=ColonyRuntime.get(level).villageRaidScenes;String done;
        switch(o.what()){
            case MapPayloads.ROUTE->{no=route(data,o.village(),o.to());done=Tr.of("定期交易ルート %s → %s",o.village(),o.to());}
            case MapPayloads.INTERVENE->{var b=scenes.intervene(o.raid());no=b==null?Tr.of("終了済みか、実体化できる上限 (%sか所) です。",scenes.limit):null;done=Tr.of("遠隔村 %s の襲撃へ介入しました。戦場を準備しています。",o.village());}
            default->{no=scenes.withdraw(o.raid())?null:Tr.of("実体化中の襲撃がありません。");done=Tr.of("遠隔村 %s から撤退しました。続きは計算で決まります。",o.village());}
        }
        out.accept(new Answer(no==null,no==null?done:no));if(no==null)MapService.get(level).ordered(p,o.village());
    }
    /** Who, what and where, before anything is touched. */
    private static String refuse(ServerPlayer p,Order o){
        if(!may(p))return Tr.of("この命令を出す権限がありません。");
        if(p.level()!=p.level().getServer().overworld())return Tr.of("オーバーワールドで実行してください。");
        if(o.what()<MapPayloads.ROUTE||o.what()>MapPayloads.WITHDRAW)return Tr.of("知らない命令です。");
        EconomyState data=EconomyState.get(p.level());if(o.village()<0||o.village()>=data.villages.size())return Tr.of("村IDを確認してください。");
        if(o.what()==MapPayloads.ROUTE)return null;
        VillageRaids.Raid r=data.villageRaids.get(o.raid());if(r==null||r.village!=o.village())return Tr.of("その村に、その襲撃はありません。");
        return r.finished()?Tr.of("その襲撃はもう終わっています。"):null;
    }
}
