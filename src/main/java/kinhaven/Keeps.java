package kinhaven;

import kinhaven.core.CoreVillage;
import kinhaven.core.CoreVillages;
import kinhaven.core.Warehouses;
import kinhaven.desk.KeepPayloads;
import kinhaven.desk.KeepPayloads.Ask;
import kinhaven.desk.KeepPayloads.Row;
import kinhaven.desk.KeepPayloads.State;
import kinhaven.desk.KeepPayloads.Stock;
import kinhaven.trade.Broker;
import kinhaven.trade.TradeKeeper;
import kinhaven.trade.TradeState;
import kinhaven.trade.Wares;
import kinhaven.work.Goods;
import kinhaven.work.Sites;
import kinhaven.work.VillageLife;
import kinhaven.work.WorkState;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/** What a player wants to stay in the warehouses. The caravans for it are sent by {@link Broker}. */
final class Keeps {
    private Keeps(){}
    /** Kinds in one village, the largest number, and what stays when a player asks for many kinds at once. */
    static final int KINDS=120,MOST=100_000,USUAL=512,/** Of ores, in a village which was founded from another one. */ FEW=64;
    private static final Map<UUID,Long> ASKED=new HashMap<>();
    static void init(){
        PayloadTypeRegistry.serverboundPlay().register(Ask.TYPE,Ask.CODEC);PayloadTypeRegistry.clientboundPlay().register(State.TYPE,State.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(Ask.TYPE,(a,c)->{State s=answer(c.player(),a);if(s!=null&&ServerPlayNetworking.canSend(c.player(),State.TYPE))ServerPlayNetworking.send(c.player(),s);});
        net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents.DISCONNECT.register((h,s)->ASKED.remove(h.player.getUUID()));net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STOPPED.register(s->ASKED.clear());
    }
    /** Null when it asks too often. */
    static State answer(ServerPlayer p,Ask a){
        ServerLevel l=p.level().getServer().overworld();long now=l.getGameTime();if(a.what()==KeepPayloads.LOOK){Long last=ASKED.get(p.getUUID());if(last!=null&&now-last<4&&now>=last)return null;ASKED.put(p.getUUID(),now);}
        CoreVillage v=CoreVillages.get(l).byId(a.village());if(v==null||!v.active||!Desk.mayChange(v,p)&&!(p.level().dimension()==Level.OVERWORLD&&v.area().contains(p.getBlockX(),p.getBlockZ())))return State.NONE;
        Sites.Said said=a.what()==KeepPayloads.LOOK?null:!Desk.mayChange(v,p)?new Sites.Said(false,Tr.of("この村の所有者ではないため変更できません。")):act(l,v,a);return state(l,v,Desk.mayChange(v,p),said==null||said.done(),said==null?"":said.text());
    }
    static Sites.Said act(ServerLevel l,CoreVillage v,Ask a){
        var b=WorkState.get(l).boardOrCreate(v.id);if(a.what()==KeepPayloads.STONES||a.what()==KeepPayloads.WOODS||a.what()==KeepPayloads.ORES)return many(l,v,a.what());
        Item i=a.item()<=0||a.item()>=BuiltInRegistries.ITEM.size()?null:BuiltInRegistries.ITEM.byId(a.item());if(i==null)return new Sites.Said(false,Tr.of("知らない品です。"));String key=Goods.key(i),name=Wares.label(i);WorkState.get(l).setDirty();
        if(a.what()==KeepPayloads.FORGET)return b.limits.remove(key)==null?new Sites.Said(false,Tr.of("それは、決めていません。")):new Sites.Said(true,Tr.of("%sの数を決めるのをやめます。",name));
        if(a.what()!=KeepPayloads.SET)return new Sites.Said(false,Tr.of("知らない命令です。"));if(Wares.of(i)==null)return new Sites.Said(false,Tr.of("%sは、交易で扱っていません。",name));if(!b.limits.containsKey(key)&&b.limits.size()>=KINDS)return new Sites.Said(false,Tr.of("決められるのは%s種類までです。",KINDS));
        int low=Math.clamp(a.low(),0,MOST),high=a.high()<0?-1:Math.clamp(a.high(),low,MOST),to=a.to();if(to!=0&&towns(l,v).stream().noneMatch(x->x.id==to))return new Sites.Said(false,Tr.of("その村へは運べません。"));
        b.limits.put(key,new int[]{low,high,to});return new Sites.Said(true,say(l,v,name,low,high,to));
    }
    static String say(ServerLevel l,CoreVillage v,String name,int low,int high,int to){
        String less=low>0?towns(l,v).isEmpty()?Tr.of("%s個より減ると、買いに行きます。",low):Tr.of("%s個より減ると、ほかの自分の村から届けます。なければ買いに行きます。",low):"",more=high<0?"":to==0?Tr.of("%s個より増えると、余りを売りに行きます。",high):Tr.of("%s個より増えると、余りを自分の村 #%s へ運びます。",high,to);return Tr.of("%s: %s",name,less.isEmpty()&&more.isEmpty()?Tr.of("まだ何もしません。"):less+more);
    }
    /** Whatever lies there and is of this kind, unless its numbers have been chosen already. */
    private static Sites.Said many(ServerLevel l,CoreVillage v,int what){
        CoreVillage home=Settlers.home(l,v);if(home!=null&&!home.owner.equals(v.owner))home=null;int to=home==null?0:home.id,most=what==KeepPayloads.ORES&&to!=0?FEW:USUAL;
        var b=WorkState.get(l).boardOrCreate(v.id);int n=0;for(Item i:stock(l,v).keySet()){String key=Goods.key(i);if(b.limits.containsKey(key)||b.limits.size()>=KINDS||Wares.of(i)==null||!(what==KeepPayloads.WOODS?wood(i):what==KeepPayloads.ORES?ORES.contains(BuiltInRegistries.ITEM.getKey(i).getPath()):stone(i)))continue;b.limits.put(key,new int[]{0,most,to});n++;}
        if(n==0)return new Sites.Said(false,what==KeepPayloads.ORES?Tr.of("倉庫に、まだ決めていない鉱石はありません。"):what==KeepPayloads.WOODS?Tr.of("倉庫に、まだ決めていない木材はありません。"):Tr.of("倉庫に、まだ決めていない石材はありません。"));WorkState.get(l).setDirty();return new Sites.Said(true,to==0?Tr.of("%s種類を、%s個ずつ残して売ることにしました。",n,USUAL):Tr.of("%s種類を、%s個ずつ残して、自分の村 #%s へ運ぶことにしました。",n,most,to));
    }
    private static boolean wood(Item i){ItemStack s=new ItemStack(i);return s.is(ItemTags.LOGS)||s.is(ItemTags.PLANKS);}
    private static final java.util.Set<String> STONES=java.util.Set.of("cobblestone","stone","andesite","diorite","granite","deepslate","cobbled_deepslate","tuff","gravel","dirt","calcite","flint");
    private static final java.util.Set<String> ORES=java.util.Set.of("coal","raw_iron","iron_ingot","raw_copper","copper_ingot","raw_gold","gold_ingot","redstone","lapis_lazuli","diamond","emerald","amethyst_shard","quartz");
    private static boolean stone(Item i){return STONES.contains(BuiltInRegistries.ITEM.getKey(i).getPath());}
    private static List<CoreVillage> towns(ServerLevel l,CoreVillage v){return CoreVillages.get(l).all().stream().filter(x->x.active&&x!=v&&x.owner.equals(v.owner)).toList();}
    private static Map<Item,Integer> stock(ServerLevel l,CoreVillage v){Warehouses.get(l).refresh(v);Map<Item,Integer> m=new LinkedHashMap<>();v.stock().forEach((k,n)->{Item i=Goods.item(k);if(i!=null)m.put(i,(int)Math.min(Integer.MAX_VALUE,n));});return m;}
    static State state(ServerLevel l,CoreVillage v,boolean mine,boolean done,String said){
        List<Row> rows=new ArrayList<>();var b=WorkState.get(l).board(v.id);VillageLife life=VillageLife.get(l);
        if(b!=null)b.limits.forEach((k,n)->{Item i=Goods.item(k);rows.add(new Row(BuiltInRegistries.ITEM.getId(i),n[0],n[1],n[2],life.stock(v,i),Broker.surplus(l,v,i,n[1]),TradeKeeper.coming(l,v,i)));});
        List<Stock> stock=stock(l,v).entrySet().stream().filter(e->Wares.of(e.getKey())!=null).sorted(Map.Entry.<Item,Integer>comparingByValue().reversed()).limit(1000).map(e->new Stock(BuiltInRegistries.ITEM.getId(e.getKey()),e.getValue())).toList();
        return new State(v.id,mine,rows,stock,towns(l,v).stream().mapToInt(x->x.id).toArray(),TradeState.get(l).of(v.id).stream().filter(t->t.auto).findFirst().map(t->TradeKeeper.about(l,t)).orElse(""),done,said);
    }
}
