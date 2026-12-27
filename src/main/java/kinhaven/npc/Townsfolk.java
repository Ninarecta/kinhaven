package kinhaven.npc;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import kinhaven.EconomyState;
import kinhaven.resident.Resident;
import kinhaven.talk.Nature;
import kinhaven.talk.Talk;
import kinhaven.talk.TalkPayloads;
import kinhaven.trade.TradeKeeper;
import kinhaven.trade.Wares;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Containers;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraft.world.level.block.Block;

/** What the people of remote villages say, sell and buy. Everything traded there is taken from the ledger of the village, or added to it. */
final class Townsfolk {
    private Townsfolk(){}
    /** Buying on the spot saves the way of the caravan: a part of the price at which caravans buy. And what they give, which is always less. */
    static final double ASK=.85,PAY=.9;private static final int SELLS=12,BUYS=6;
    static void init(){
        var talk=Resident.talk;Resident.talk=(r,p)->{if(People.of(r)!=null&&p instanceof ServerPlayer q)open(r,q);else talk.accept(r,p);};
        var captive=Talk.captive;Talk.captive=(r,p,topic)->{var w=People.of(r);return w==null?captive.words(r,p,topic):words(r,p,w,topic);};
        Resident.traded=(r,o)->{var w=People.of(r);if(w!=null)traded((ServerLevel)r.level(),w.town(),o);};
    }
    private static int value(){return Wares.of(Items.EMERALD).value();}
    private static void open(Resident r,ServerPlayer p){
        var w=People.of(r);ServerLevel l=(ServerLevel)r.level();
        if(r.threatened()){p.sendSystemMessage(Component.literal(w.folk().name+"「近くに魔物がいます、気をつけて！」"));return;}
        boolean seller=w.folk().job==Town.Job.MERCHANT||w.folk().job==Town.Job.MASON;
        if(seller&&!p.isShiftKeyDown()){
            if(r.isTrading()&&r.getTradingPlayer()!=p){p.sendSystemMessage(Component.literal(w.folk().name+"「今、ほかのお客さんと話しています。少しお待ちください。」"));return;}
            MerchantOffers o=offers(l,w.town(),w.folk());if(!o.isEmpty()){r.halt();r.listen(p);r.sell(o);r.setTradingPlayer(p);r.openTradingScreen(p,Component.literal(w.town().name+"の"+w.folk().job.label+" "+w.folk().name),0);return;}
        }
        var said=words(r,p,w,-1);if(ServerPlayNetworking.canSend(p,TalkPayloads.Words.TYPE)){r.listen(p);ServerPlayNetworking.send(p,said);}else p.sendSystemMessage(Component.literal(w.folk().name+"「"+said.text()+"」"));
    }

    // ---- goods ----
    private static void sell(MerchantOffers to,Town t,Item i,double price,long stock){
        int most=i.getDefaultMaxStackSize(),count=(int)Math.clamp(value()/price,1,most),money=(int)Math.ceil(price*count/value()-1e-9);while(count>1&&count<most&&money<8&&price*count/value()<money*.8){count++;money=(int)Math.ceil(price*count/value()-1e-9);}
        if(money>64||money<1)return;int left=(int)Math.min(Math.max(2,Math.min(8,128/count)),stock/count),used=t.uses.getOrDefault("s "+Ground.key(i),0);if(left<1)return;to.add(new MerchantOffer(new ItemCost(Items.EMERALD,money),java.util.Optional.empty(),new ItemStack(i,count),Math.min(used,left),left,0,0));
    }
    private static void buy(MerchantOffers to,Town t,Item i,double price,long money){
        int most=i.getDefaultMaxStackSize(),give=(int)Math.max(1,Math.floor(price/value()+1e-9)),count=(int)Math.ceil(give*value()/price-1e-9);if(count>most||give>64)return;int left=(int)Math.min(8,money/give),used=t.uses.getOrDefault("b "+Ground.key(i),0);if(left<1)return;to.add(new MerchantOffer(new ItemCost(i,count),java.util.Optional.empty(),new ItemStack(Items.EMERALD,give),Math.min(used,left),left,0,0));
    }
    static MerchantOffers offers(ServerLevel l,Town t,Town.Folk f){
        EconomyState d=EconomyState.get(l);var v=d.villages.get(t.id);long day=d.clock/24000;if(t.day!=day){t.day=day;t.uses.clear();Towns.get(l).setDirty();}MerchantOffers o=new MerchantOffers();
        if(f.job==Town.Job.MASON){for(Block b:t.palette.wares()){Wares.Ware w=Wares.of(b.asItem());if(b.asItem()!=Items.AIR)sell(o,t,b.asItem(),(w==null?30:Wares.asks(w,v.culture,false))*ASK,v.stock[1]-Wares.KEEP);}return o;}
        int which=0;for(Town.Folk q:t.folk)if(q.job==Town.Job.MERCHANT){if(q==f)break;which++;}Random r=new Random(t.seed*31+day);
        List<Wares.Ware> shelf=new ArrayList<>(TradeKeeper.shelf(l,v));shelf.removeIf(w->w.item()==Items.EMERALD);Collections.shuffle(shelf,r);int from=which*SELLS%Math.max(1,shelf.size());List<Wares.Ware> sold=new ArrayList<>(shelf.subList(from,Math.min(shelf.size(),from+SELLS)));sold.sort(java.util.Comparator.comparingInt(Wares.Ware::good));
        // First what the village wants, as in the ledger, then this and that.
        List<Wares.Ware> want=new ArrayList<>(Wares.ALL);Collections.shuffle(want,new Random(t.seed*17+day/3+which));want.removeIf(w->w.item()==Items.EMERALD||w.mixed()||shelf.contains(w)||w.value()>value()*20);want.sort(java.util.Comparator.comparingInt(w->w.good()==Wares.wants(v.culture)&&!w.treasure()?0:1));
        List<Wares.Ware> bought=new ArrayList<>();for(var w:Wares.ALL)if(List.of(Items.WHEAT,Items.COAL,Items.IRON_INGOT,Items.OAK_LOG).contains(w.item())&&!sold.contains(w)&&bought.size()<2)bought.add(w);for(var w:want)if(bought.size()<BUYS)bought.add(w);
        for(var w:bought)buy(o,t,w.item(),Wares.pays(w,v.culture,false)*PAY,v.stock[4]-Wares.KEEP);for(var w:sold)sell(o,t,w.item(),Wares.asks(w,v.culture,false)*ASK,v.stock[w.good()]-Wares.KEEP);return o;
    }
    /** Adds to the stock of a village what comes from outside of the ledger, or takes it out. Never below nothing. */
    static void move(EconomyState d,EconomyState.Village v,int good,long n){n=Math.max(n,-v.stock[good]);v.stock[good]+=n;d.external[good]+=n;d.setDirty();}
    private static int good(ItemStack s){Wares.Ware w=Wares.of(s.getItem());return w==null?1:w.good();}
    private static void traded(ServerLevel l,Town t,MerchantOffer o){
        EconomyState d=EconomyState.get(l);var v=d.villages.get(t.id);ItemStack in=o.getBaseCostA(),out=o.getResult();boolean sold=in.is(Items.EMERALD);
        move(d,v,sold?4:good(in),in.getCount());move(d,v,sold?good(out):4,-out.getCount());t.uses.merge((sold?"s ":"b ")+Ground.key(sold?out.getItem():in.getItem()),1,Integer::sum);Towns.get(l).setDirty();
    }

    // ---- words ----
    private static TalkPayloads.Words words(Resident r,ServerPlayer p,People.Who w,int topic){
        ServerLevel l=p.level().getServer().overworld();Town t=w.town();Town.Folk f=w.folk();EconomyState d=EconomyState.get(l);var v=d.villages.get(t.id);boolean child=f.job==Town.Job.CHILD;
        String text=switch(topic){case -1->hello(l,p,t,f,d,v);case TalkPayloads.CHAT->chat(l,t,f,d,v,r);case TalkPayloads.WORK->work(t,f);case TalkPayloads.VILLAGE->child?"ここは"+t.name+"だよ！ いいところでしょ。":village(t,d,v);default->"お気持ちだけで、うれしいです。";};
        return new TalkPayloads.Words(r.getId(),f.name,f.race.label,f.job.label+" / "+Nature.of(f.id).label,t.name+"に住んでいる",-1,0,false,text);
    }
    private static final String[] GOODS={"食べ物","建物の材料","燃料","部品や道具","宝石や飾り"};
    private static String hello(ServerLevel l,ServerPlayer p,Town t,Town.Folk f,EconomyState d,EconomyState.Village v){
        long c=l.getOverworldClockTime()%Resident.DAY;String day=c<4000?"おはようございます":c<11000?"こんにちは":"こんばんは";
        if(f.job==Town.Job.MAYOR&&t.welcomed.add(p.getUUID())){
            Towns.get(l).setDirty();List<Block> own=t.palette.wares();StringBuilder s=new StringBuilder();
            for(ItemStack i:List.of(new ItemStack(own.get(0),16),new ItemStack(own.getLast(),4),new ItemStack(Items.EMERALD,2+Math.min(3,v.tier)))){s.append(s.isEmpty()?"":"、").append(i.getHoverName().getString()).append(i.getCount()).append("個");move(d,v,good(i),-i.getCount());if(!p.getInventory().add(i)&&!i.isEmpty())Containers.dropItemStack(p.level(),p.getX(),p.getY(),p.getZ(),i);}
            return t.name+"へようこそ。村長の"+f.name+"です。遠くから来てくださったお礼に、"+s+"を差し上げます。";
        }
        return switch(f.job){case MAYOR->day+"。"+t.name+"は、いつでもあなたを歓迎します。";case GUARD->day+"。村の中では、安心して過ごしてください。";case CHILD->"わあ、旅の人だ！ どこから来たの？";case MERCHANT,MASON->day+"。取り引きなら、しゃがまずに話しかけてください。";default->day+"。旅の方ですね。"+t.name+"へようこそ。";};
    }
    private static String work(Town t,Town.Folk f){
        return switch(f.job){case MERCHANT->"ここで買えば、隊商に頼むより少し安いですよ。品物は毎日入れ替わります。";case MASON->"この村の家と同じ材料を売っています。あなたの村にも使ってください。";case MAYOR->"村のもめごとを聞いて、隊商の行き先を決めています。";case GUARD->"夜になると魔物が来ます。見つけたら、すぐに追い払います。";case SMITH->"朝から晩まで、鉄をたたいています。";case FARMER->"土の具合を見るのが、いちばん大事な仕事です。";case FISHER->"魚は干しておくと、冬まで食べられるんです。";
            case HERDER->"動物たちは、一頭ずつ性格が違うんですよ。";case WOODCUTTER->"切ったら、必ず苗木を植えます。";case MINER->"深いところほど、いい石が出ます。";case ARTISAN->"同じ物を作っているようで、毎日少しずつ違います。";case GARDENER->"花が咲くと、村の人の顔も明るくなります。";case SCHOLAR->"昔の本を読んで、この土地のことを調べています。";case PRIEST->"旅の無事を、毎朝お祈りしています。";case KEEPER->"疲れた人が、ゆっくり休めるようにしています。";case BREWER->"いい水と、待つことが大切です。";case CHILD->"お仕事？ かけっこなら得意だよ！";default->"手の足りないところを、あちこち手伝っています。";};
    }
    private static String village(Town t,EconomyState d,EconomyState.Village v){
        String s="ここは"+t.theme.label+"の村で、"+v.population+"人が暮らしています。"+GOODS[Wares.plenty(v.culture)]+"はたくさんありますが、"+GOODS[Wares.wants(v.culture)]+"が足りません。";return d.villageRaids.of(t.id)!=null?"今、襲撃を受けています！ 早く逃げてください！":s;
    }
    private static String chat(ServerLevel l,Town t,Town.Folk f,EconomyState d,EconomyState.Village v,Resident r){
        List<String> say=new ArrayList<>(f.job==Town.Job.CHILD?List.of("ねえねえ、外の村ってどんなところ？","大きくなったら、隊商になるんだ！"):Nature.of(f.id).chat);if(l.isRaining())say.add("よく降りますね。道がぬかるまないといいのですが。");
        EconomyState.Village other=null;double best=Double.MAX_VALUE;Towns all=Towns.get(l);for(Town q:all.all.values()){if(q==t||q.state==Town.State.NONE)continue;var o=d.villages.get(q.id);double far=Math.hypot(o.x-(double)v.x,o.z-(double)v.z);if(far<best){best=far;other=o;}}
        if(other!=null&&f.job!=Town.Job.CHILD){double a=Math.toDegrees(Math.atan2(other.z-v.z,other.x-v.x));String way=new String[]{"東","南東","南","南西","西","北西","北","北東"}[(int)Math.floorMod(Math.round(a/45),8L)];String s=way+"へ"+(int)(Math.round(best/50)*50)+"ブロックほど行くと、"+all.all.get(other.id).title()+"があります。";for(int i=0;i<3;i++)say.add(s);}
        say.add("この村の家は、"+t.palette.label+"なんです。");return say.get(r.getRandom().nextInt(say.size()));
    }
}
