package kinhaven.npc;

import kinhaven.EconomyState;
import kinhaven.Tr;
import kinhaven.core.CoreVillage;
import kinhaven.npc.StallPayloads.Ask;
import kinhaven.npc.StallPayloads.Row;
import kinhaven.npc.StallPayloads.View;
import kinhaven.resident.Resident;
import kinhaven.trade.TradeKeeper;
import kinhaven.trade.TradeState;
import kinhaven.trade.Wares;
import kinhaven.work.Goods;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Containers;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Trade face to face with a merchant: of a remote village, or one who has come to the player's. All prices are in coins, which only treasuries have; whoever has no village pays with emeralds. */
public final class Stall {
    private Stall(){}
    /** {@code buys}: the merchant buys it. {@code price}: of one. {@code left}: how many more today. */
    record Line(Item item,boolean buys,int price,int left){}
    /** {@code uses}: how many of each were traded today. {@code host}: the village where the merchant is a guest, or null at home. */
    record Counter(int town,String title,CoreVillage host,List<Line> lines,Map<String,Integer> uses,Runnable changed){}
    /** So many of one thing at most in a day, and the hundredths of a trade with strangers which go to the village where the merchant is a guest. */
    private static final int SELLS=128,BUYS=512,GEMS=64,FEE=5;
    private static final Map<UUID,Long> ASKED=new HashMap<>();
    static void init(){
        PayloadTypeRegistry.serverboundPlay().register(Ask.TYPE,Ask.CODEC);PayloadTypeRegistry.clientboundPlay().register(View.TYPE,View.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(Ask.TYPE,(a,c)->hear(c.player(),a));
        ServerPlayConnectionEvents.DISCONNECT.register((h,s)->ASKED.remove(h.player.getUUID()));ServerLifecycleEvents.SERVER_STOPPED.register(s->ASKED.clear());
    }
    static int gem(){return Wares.of(Items.EMERALD).value();}

    // ---- what is on the counter ----
    /** The cheaper a thing is, the more of it. */
    static void sell(List<Line> to,Map<String,Integer> uses,Item i,double price,long stock){
        int one=(int)Math.max(1,Math.ceil(price-1e-9)),most=(int)Math.min(Math.min(SELLS,8*Math.clamp((long)(gem()/price),1,i.getDefaultMaxStackSize())),stock);if(most>0)to.add(new Line(i,false,one,Math.max(0,most-uses.getOrDefault(key(i,false),0))));
    }
    static void buy(List<Line> to,Map<String,Integer> uses,Item i,double price){
        int one=(int)Math.floor(price+1e-9),most=i==Items.EMERALD?GEMS:(int)Math.min(BUYS,8*Math.ceil(gem()/price));if(one>0)to.add(new Line(i,true,one,Math.max(0,most-uses.getOrDefault(key(i,true),0))));
    }
    private static String key(Item i,boolean buys){return (buys?"b ":"s ")+Ground.key(i);}
    private static Counter counter(Resident r){Counter c=Townsfolk.counter(r);return c==null?Visitors.counter(r):c;}

    // ---- who pays ----
    /** Only the owner and those who help may use the treasury of a village. */
    static int kind(ServerPlayer p,CoreVillage host){return host!=null&&host.may(p.getUUID())?StallPayloads.HOME:TradeKeeper.mine(p)!=null?StallPayloads.PURSE:StallPayloads.EMERALDS;}
    /** What is worn or held in the other hand is not for sale. */
    static int held(ServerPlayer p,Item i){int n=0;for(ItemStack s:p.getInventory().getNonEquipmentItems())if(Goods.plain(s,i))n+=s.getCount();return n;}
    private static void take(ServerPlayer p,Item i,int n){for(ItemStack s:p.getInventory().getNonEquipmentItems())if(n>0&&Goods.plain(s,i)){int k=Math.min(n,s.getCount());s.shrink(k);n-=k;}p.getInventory().setChanged();}
    private static void give(ServerPlayer p,Item i,int n){while(n>0){ItemStack s=new ItemStack(i,Math.min(n,i.getDefaultMaxStackSize()));n-=s.getCount();if(!p.getInventory().add(s)&&!s.isEmpty())Containers.dropItemStack(p.level(),p.getX(),p.getY(),p.getZ(),s);}}
    /** What the village of the merchant still spends today, in coins. */
    private static long budget(ServerLevel l,int town,int kind){return kind==StallPayloads.EMERALDS?Math.max(0,EconomyState.get(l).villages.get(town).stock[4]-Wares.KEEP)*gem():TradeKeeper.budget(l,town);}

    // ---- the screen ----
    /** Null when there is nothing to trade. */
    static View view(ServerPlayer p,Resident r,boolean open,boolean done,String said){
        Counter c=counter(r);if(c==null)return null;ServerLevel l=(ServerLevel)r.level();int kind=kind(p,c.host);List<Row> rows=new ArrayList<>();
        for(Line x:c.lines)if(kind!=StallPayloads.EMERALDS||x.item!=Items.EMERALD)rows.add(new Row(Goods.key(x.item),x.buys,x.price,x.left,!x.buys?0:kind==StallPayloads.HOME?TradeKeeper.stored(l,c.host,x.item):held(p,x.item)));
        return new View(r.getId(),open,kind,c.title,kind==StallPayloads.EMERALDS?(long)held(p,Items.EMERALD)*gem():TradeState.get(l).money(kind==StallPayloads.HOME?c.host.id:TradeKeeper.mine(p).id),budget(l,c.town,kind),gem(),rows,done,said);
    }
    /** False when there is nothing to trade. */
    static boolean open(ServerPlayer p,Resident r){View v=view(p,r,true,true,"");if(v==null||v.rows().isEmpty())return false;r.halt();r.listen(p);if(ServerPlayNetworking.canSend(p,View.TYPE))ServerPlayNetworking.send(p,v);return true;}
    private static void hear(ServerPlayer p,Ask a){
        long now=p.level().getGameTime();if(a.count()==0){Long last=ASKED.get(p.getUUID());if(last!=null&&now-last<4&&now>=last)return;ASKED.put(p.getUUID(),now);}
        View v=View.GONE;if(p.isAlive()&&p.level().getEntity(a.entity()) instanceof Resident r&&r.isAlive()&&!r.threatened()&&r.distanceToSqr(p)<64&&counter(r)!=null){
            r.listen(p);String no=null,yes="";if(a.count()!=0){String[] said=deal(p,r,a);no=said[0];yes=said[1];}v=view(p,r,false,no==null,no==null?yes:no);
        }
        if(ServerPlayNetworking.canSend(p,View.TYPE))ServerPlayNetworking.send(p,v);
    }
    /** Why not, or null; and what was done. */
    static String[] deal(ServerPlayer p,Resident r,Ask a){
        Counter c=counter(r);Line x=c==null?null:c.lines.stream().filter(q->q.buys==a.buys()&&Goods.key(q.item).equals(a.item())).findFirst().orElse(null);if(x==null)return no(Tr.of("その品は扱っていません。"));if(x.price!=a.price())return no(Tr.of("値段が変わりました。もう一度押してください。"));
        ServerLevel l=(ServerLevel)r.level();TradeState s=TradeState.get(l);int n=a.count(),kind=kind(p,c.host);if(n<1)return no(Tr.of("いくつ買うかを選んでください。"));if(n>x.left)return no(Tr.of("今日は、あと%s個までです。",x.left));String name=Wares.label(x.item);
        long coins=(long)n*x.price,gems=StallPayloads.emeralds(coins,gem(),x.buys);CoreVillage mine=kind==StallPayloads.PURSE?TradeKeeper.mine(p):c.host;boolean gem=kind==StallPayloads.EMERALDS;if(gem&&x.item==Items.EMERALD)return no(Tr.of("その品は扱っていません。"));
        if(x.buys&&coins>budget(l,c.town,kind))return no(Tr.of("相手の村は、今日はもう%sを買えません。日が変わると、また買います。",name));
        if(kind==StallPayloads.HOME){String why=TradeKeeper.counter(l,mine,c.town,x.item,n,x.price,x.buys);if(why!=null)return no(why);}
        else{
            if(x.buys&&held(p,x.item)<n)return no(Tr.of("%sが足りません (手持ちに%s個)。",name,held(p,x.item)));if(gem&&x.buys&&gems<1)return no(Tr.of("その数では、エメラルド1個になりません。"));if(!x.buys&&gem&&held(p,Items.EMERALD)<gems)return no(Tr.of("エメラルドが足りません (%s個必要)。",gems));if(!x.buys&&!gem&&s.money(mine.id)<coins)return no(Tr.of("金庫の残高が足りません (残高 %s)。",TradeKeeper.coins(s.money(mine.id))));
            if(x.buys)take(p,x.item,n);else if(gem)take(p,Items.EMERALD,(int)gems);
            if(!gem){s.pay(mine.id,x.buys?coins:-coins);if(x.buys)TradeKeeper.spent(l,c.town,x.item,n,coins);}else if(x.buys)give(p,Items.EMERALD,(int)gems);
            if(!x.buys)give(p,x.item,n);if(c.host!=null)s.pay(c.host.id,Math.max(1,coins*FEE/100));
        }
        // The ledger of the village where the merchant comes from.
        EconomyState d=EconomyState.get(l);var v=d.villages.get(c.town);Wares.Ware w=Wares.of(x.item);int good=w==null?1:w.good();Townsfolk.move(d,v,good,x.buys?n:-n);if(gem)Townsfolk.move(d,v,4,x.buys?-gems:gems);c.uses.merge(key(x.item,x.buys),n,Integer::sum);c.changed.run();
        String paid=gem?Tr.of("エメラルド%s個",gems):TradeKeeper.coins(coins);return new String[]{null,x.buys?Tr.of("%s%s個を、%sで売りました。",name,n,paid):kind==StallPayloads.HOME?Tr.of("%s%s個を%sで買い、倉庫に入れました。",name,n,paid):Tr.of("%s%s個を、%sで買いました。",name,n,paid)};
    }
    private static String[] no(String why){return new String[]{why,""};}
}
