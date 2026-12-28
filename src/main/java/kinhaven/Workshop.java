package kinhaven;

import kinhaven.core.CoreVillage;
import kinhaven.core.CoreVillages;
import kinhaven.desk.MakePayloads;
import kinhaven.desk.MakePayloads.Ask;
import kinhaven.desk.MakePayloads.Lack;
import kinhaven.desk.MakePayloads.Row;
import kinhaven.desk.MakePayloads.State;
import kinhaven.trade.TradeKeeper;
import kinhaven.work.Crafts;
import kinhaven.work.Sites;
import kinhaven.work.VillageLife;
import kinhaven.work.WorkState;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;

/** What a player has a village make. */
final class Workshop {
    private Workshop(){}
    /** Kinds of material which are named for one thing. */
    private static final int NAMED=6;
    private static final Map<UUID,Long> ASKED=new HashMap<>();
    static void init(){
        PayloadTypeRegistry.serverboundPlay().register(Ask.TYPE,Ask.CODEC);PayloadTypeRegistry.clientboundPlay().register(State.TYPE,State.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(Ask.TYPE,(a,c)->{State s=answer(c.player(),a);if(s!=null&&ServerPlayNetworking.canSend(c.player(),State.TYPE))ServerPlayNetworking.send(c.player(),s);});
        net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents.DISCONNECT.register((h,s)->ASKED.remove(h.player.getUUID()));net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STOPPED.register(s->ASKED.clear());
    }
    static int id(Item i){return BuiltInRegistries.ITEM.getId(i);}
    /** Null when it asks too often. */
    static State answer(ServerPlayer p,Ask a){
        ServerLevel l=p.level().getServer().overworld();long now=l.getGameTime();if(a.what()==MakePayloads.LOOK){Long last=ASKED.get(p.getUUID());if(last!=null&&now-last<4&&now>=last)return null;ASKED.put(p.getUUID(),now);}
        CoreVillage v=CoreVillages.get(l).byId(a.village());if(v==null||!v.active||!Desk.mayChange(v,p)&&!(p.level().dimension()==Level.OVERWORLD&&v.area().contains(p.getBlockX(),p.getBlockZ())))return State.NONE;
        Sites.Said said=a.what()==MakePayloads.LOOK||a.what()==MakePayloads.CATALOG?null:!Desk.mayChange(v,p)?new Sites.Said(false,Tr.of("この村の所有者ではないため変更できません。")):act(l,v,a);
        int[] catalog=a.what()==MakePayloads.CATALOG?Crafts.known(l).stream().mapToInt(Workshop::id).sorted().toArray():new int[0];return new State(v.id,Desk.mayChange(v,p),why(l,v),rows(l,v),catalog,said==null||said.done(),said==null?"":said.text());
    }
    static Sites.Said act(ServerLevel l,CoreVillage v,Ask a){
        VillageLife life=VillageLife.get(l);if(a.what()==MakePayloads.FAVOURITES)return life.favourites(v);
        Item i=a.item()<=0||a.item()>=BuiltInRegistries.ITEM.size()?null:BuiltInRegistries.ITEM.byId(a.item());if(i==null)return new Sites.Said(false,Tr.of("知らない品です。"));
        return switch(a.what()){case MakePayloads.KEEP->life.order(v,i,a.count());case MakePayloads.BUY->buy(l,v,i);default->new Sites.Said(false,Tr.of("知らない命令です。"));};
    }
    /** One caravan for one kind; the dearest to wait for comes first, that is, the one of which most is lacking. */
    private static Sites.Said buy(ServerLevel l,CoreVillage v,Item i){
        for(var o:VillageLife.get(l).orders(v))if(o.item()==i){
            boolean any=false;Sites.Said no=null;for(var e:o.look().missing().entrySet().stream().sorted(Map.Entry.<Item,Integer>comparingByValue(Comparator.reverseOrder())).toList()){
                int n=e.getValue()-TradeKeeper.coming(l,v,e.getKey());if(n<=0){any=true;continue;}var said=TradeKeeper.buy(l,v,e.getKey(),n);if(said.done())return said;if(no==null)no=said;}
            return no!=null?no:new Sites.Said(false,any?Tr.of("もう買いに行っています。"):Tr.of("足りない材料はありません。"));
        }
        return new Sites.Said(false,Tr.of("それは、頼まれていません。"));
    }
    private static String why(ServerLevel l,CoreVillage v){
        var b=WorkState.get(l).board(v.id);if(b==null||b.settlers().isEmpty())return Tr.of("住民がいないので、何も作れません。");if(v.stores().isEmpty())return Tr.of("倉庫がないので、何も作れません。登録札でチェストを右クリックしてください。");
        return VillageLife.get(l).meals(v)<b.settlers().size()*2?Tr.of("食べ物が少ないので、今は畑の仕事を先にしています。"):"";
    }
    private static List<Row> rows(ServerLevel l,CoreVillage v){
        List<Row> out=new ArrayList<>();Map<Item,int[]> known=new HashMap<>();
        for(var o:VillageLife.get(l).orders(v)){
            int places=0;for(var at:o.look().places())places|=1<<at.ordinal();List<Lack> lacks=new ArrayList<>();
            for(var e:o.look().missing().entrySet().stream().sorted(Map.Entry.<Item,Integer>comparingByValue(Comparator.reverseOrder())).limit(NAMED).toList()){
                int[] k=known.computeIfAbsent(e.getKey(),x->{var q=TradeKeeper.quote(l,v,x);return new int[]{TradeKeeper.coming(l,v,x),q==null?0:q.price()};});lacks.add(new Lack(id(e.getKey()),e.getValue(),k[0],k[1]));}
            out.add(new Row(id(o.item()),o.keep(),o.have(),o.making(),o.look().can(),places,lacks));
        }
        return out;
    }
}
