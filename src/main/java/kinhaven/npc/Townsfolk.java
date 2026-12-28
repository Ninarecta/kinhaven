package kinhaven.npc;

import kinhaven.Tr;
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
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Containers;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;

/** What the people of remote villages say, sell and buy. Everything traded there is taken from the ledger of the village, or added to it. */
final class Townsfolk {
    private Townsfolk(){}
    /** Buying on the spot saves the way of the caravan: a part of the price at which caravans buy. And what they give, which is always less. */
    static final double ASK=.85,PAY=.9;private static final int SELLS=12,BUYS=6;
    static void init(){
        var talk=Resident.talk;Resident.talk=(r,p)->{if(People.of(r)!=null&&p instanceof ServerPlayer q)open(r,q);else talk.accept(r,p);};
        var captive=Talk.captive;Talk.captive=(r,p,topic)->{var w=People.of(r);return w==null?captive.words(r,p,topic):words(r,p,w,topic);};
        Stall.init();
    }
    private static void open(Resident r,ServerPlayer p){
        var w=People.of(r);ServerLevel l=(ServerLevel)r.level();
        if(r.threatened()){p.sendSystemMessage(Tr.text(Tr.of("%s「近くに魔物がいます、気をつけて！」",w.folk().name)));return;}
        boolean seller=w.folk().job==Town.Job.MERCHANT||w.folk().job==Town.Job.MASON;
        if(seller&&!p.isShiftKeyDown()){
            if(Stall.open(p,r))return;
        }
        var said=words(r,p,w,-1);if(ServerPlayNetworking.canSend(p,TalkPayloads.Words.TYPE)){r.listen(p);ServerPlayNetworking.send(p,said);}else p.sendSystemMessage(Tr.text(Tr.of("%s「%s」",w.folk().name,said.text())));
    }

    // ---- goods ----
    /** Null for anybody who sells nothing. */
    static Stall.Counter counter(Resident r){
        var w=People.of(r);if(w==null||w.folk().job!=Town.Job.MERCHANT&&w.folk().job!=Town.Job.MASON)return null;ServerLevel l=(ServerLevel)r.level();Town t=w.town();List<Stall.Line> lines=lines(l,t,w.folk());
        return new Stall.Counter(t.id,Tr.of("%sの%s %s",t.name,w.folk().job.label,w.folk().name),null,lines,t.uses,()->Towns.get(l).setDirty());
    }
    static List<Stall.Line> lines(ServerLevel l,Town t,Town.Folk f){
        EconomyState d=EconomyState.get(l);var v=d.villages.get(t.id);long day=d.clock/24000;if(t.day!=day){t.day=day;t.uses.clear();Towns.get(l).setDirty();}List<Stall.Line> o=new ArrayList<>();
        if(f.job==Town.Job.MASON){for(Block b:t.palette.wares()){Wares.Ware w=Wares.of(b.asItem());if(b.asItem()!=Items.AIR)Stall.sell(o,t.uses,b.asItem(),(w==null?30:Wares.asks(w,v.culture,false))*ASK,v.stock[1]-Wares.KEEP);}return o;}
        int which=0;for(Town.Folk q:t.folk)if(q.job==Town.Job.MERCHANT){if(q==f)break;which++;}Random r=new Random(t.seed*31+day);
        List<Wares.Ware> shelf=new ArrayList<>(TradeKeeper.shelf(l,v));shelf.removeIf(w->w.item()==Items.EMERALD);Collections.shuffle(shelf,r);int from=which*SELLS%Math.max(1,shelf.size());List<Wares.Ware> sold=new ArrayList<>(shelf.subList(from,Math.min(shelf.size(),from+SELLS)));sold.sort(java.util.Comparator.comparingInt(Wares.Ware::good));
        // First what the village wants, as in the ledger, then this and that.
        List<Wares.Ware> want=new ArrayList<>(Wares.ALL);Collections.shuffle(want,new Random(t.seed*17+day/3+which));want.removeIf(w->w.item()==Items.EMERALD||w.mixed()||shelf.contains(w)||w.value()>Stall.gem()*20);want.sort(java.util.Comparator.comparingInt(w->w.good()==Wares.wants(v.culture)&&!w.treasure()?0:1));
        List<Wares.Ware> bought=new ArrayList<>();for(var w:Wares.ALL)if(List.of(Items.WHEAT,Items.COAL,Items.IRON_INGOT,Items.OAK_LOG).contains(w.item())&&!sold.contains(w)&&bought.size()<2)bought.add(w);for(var w:want)if(bought.size()<BUYS)bought.add(w);
        bought.add(Wares.of(Items.EMERALD));for(var w:bought)Stall.buy(o,t.uses,w.item(),Wares.pays(w,v.culture,false)*PAY);for(var w:sold)Stall.sell(o,t.uses,w.item(),Wares.asks(w,v.culture,false)*ASK,v.stock[w.good()]-Wares.KEEP);return o;
    }
    /** Adds to the stock of a village what comes from outside of the ledger, or takes it out. Never below nothing. */
    static void move(EconomyState d,EconomyState.Village v,int good,long n){n=Math.max(n,-v.stock[good]);v.stock[good]+=n;d.external[good]+=n;d.setDirty();}
    private static int good(ItemStack s){Wares.Ware w=Wares.of(s.getItem());return w==null?1:w.good();}
    // ---- words ----
    private static TalkPayloads.Words words(Resident r,ServerPlayer p,People.Who w,int topic){
        ServerLevel l=p.level().getServer().overworld();Town t=w.town();Town.Folk f=w.folk();EconomyState d=EconomyState.get(l);var v=d.villages.get(t.id);boolean child=f.job==Town.Job.CHILD;
        String text=switch(topic){case -1->hello(l,p,t,f,d,v);case TalkPayloads.CHAT->chat(l,t,f,d,v,r);case TalkPayloads.WORK->work(t,f);case TalkPayloads.VILLAGE->child?Tr.of("ここは%sだよ！ いいところでしょ。",t.name):village(t,d,v);default->Tr.of("お気持ちだけで、うれしいです。");};
        return new TalkPayloads.Words(r.getId(),f.name,f.race.label,f.job.label+" / "+Nature.of(f.id).label,Tr.of("%sに住んでいる",t.name),-1,0,false,text);
    }
    private static final String[] GOODS={Tr.of("食べ物"),Tr.of("建物の材料"),Tr.of("燃料##文の中"),Tr.of("部品や道具"),Tr.of("宝石や飾り")};
    private static String hello(ServerLevel l,ServerPlayer p,Town t,Town.Folk f,EconomyState d,EconomyState.Village v){
        long c=l.getOverworldClockTime()%Resident.DAY;String day=c<4000?Tr.of("おはようございます"):c<11000?Tr.of("こんにちは"):Tr.of("こんばんは");
        if(f.job==Town.Job.MAYOR&&t.welcomed.add(p.getUUID())){
            Towns.get(l).setDirty();List<Block> own=t.palette.wares();StringBuilder s=new StringBuilder();
            for(ItemStack i:List.of(new ItemStack(own.get(0),16),new ItemStack(own.getLast(),4),new ItemStack(Items.EMERALD,2+Math.min(3,v.tier)))){s.append(s.isEmpty()?"":Tr.of("、")).append(Tr.of("%s%s個",Tr.of(i.getHoverName()),i.getCount()));move(d,v,good(i),-i.getCount());if(!p.getInventory().add(i)&&!i.isEmpty())Containers.dropItemStack(p.level(),p.getX(),p.getY(),p.getZ(),i);}
            return Tr.of("%sへようこそ。村長の%sです。遠くから来てくださったお礼に、%sを差し上げます。",t.name,f.name,s);
        }
        return switch(f.job){case MAYOR->Tr.of("%s。%sは、いつでもあなたを歓迎します。",day,t.name);case GUARD->Tr.of("%s。村の中では、安心して過ごしてください。",day);case CHILD->Tr.of("わあ、旅の人だ！ どこから来たの？");case MERCHANT,MASON->Tr.of("%s。取り引きなら、しゃがまずに話しかけてください。",day);default->Tr.of("%s。旅の方ですね。%sへようこそ。",day,t.name);};
    }
    private static String work(Town t,Town.Folk f){
        return switch(f.job){case MERCHANT->Tr.of("ここで買えば、隊商に頼むより少し安いですよ。品物は毎日入れ替わります。");case MASON->Tr.of("この村の家と同じ材料を売っています。あなたの村にも使ってください。");case MAYOR->Tr.of("村のもめごとを聞いて、隊商の行き先を決めています。");case GUARD->Tr.of("夜になると魔物が来ます。見つけたら、すぐに追い払います。");case SMITH->Tr.of("朝から晩まで、鉄をたたいています。");case FARMER->Tr.of("土の具合を見るのが、いちばん大事な仕事です。");case FISHER->Tr.of("魚は干しておくと、冬まで食べられるんです。");
            case HERDER->Tr.of("動物たちは、一頭ずつ性格が違うんですよ。");case WOODCUTTER->Tr.of("切ったら、必ず苗木を植えます。");case MINER->Tr.of("深いところほど、いい石が出ます。");case ARTISAN->Tr.of("同じ物を作っているようで、毎日少しずつ違います。");case GARDENER->Tr.of("花が咲くと、村の人の顔も明るくなります。");case SCHOLAR->Tr.of("昔の本を読んで、この土地のことを調べています。");case PRIEST->Tr.of("旅の無事を、毎朝お祈りしています。");case KEEPER->Tr.of("疲れた人が、ゆっくり休めるようにしています。");case BREWER->Tr.of("いい水と、待つことが大切です。");case CHILD->Tr.of("お仕事？ かけっこなら得意だよ！");default->Tr.of("手の足りないところを、あちこち手伝っています。");};
    }
    private static String village(Town t,EconomyState d,EconomyState.Village v){
        String s=Tr.of("ここは%sの村で、%s人が暮らしています。%sはたくさんありますが、%sが足りません。",t.theme.label,v.population,GOODS[Wares.plenty(v.culture)],GOODS[Wares.wants(v.culture)]);return d.villageRaids.of(t.id)!=null?Tr.of("今、襲撃を受けています！ 早く逃げてください！"):s;
    }
    private static String chat(ServerLevel l,Town t,Town.Folk f,EconomyState d,EconomyState.Village v,Resident r){
        List<String> say=new ArrayList<>(f.job==Town.Job.CHILD?List.of(Tr.of("ねえねえ、外の村ってどんなところ？"),Tr.of("大きくなったら、隊商になるんだ！")):Nature.of(f.id).chat);if(l.isRaining())say.add(Tr.of("よく降りますね。道がぬかるまないといいのですが。"));
        EconomyState.Village other=null;double best=Double.MAX_VALUE;Towns all=Towns.get(l);for(Town q:all.all.values()){if(q==t||q.state==Town.State.NONE)continue;var o=d.villages.get(q.id);double far=Math.hypot(o.x-(double)v.x,o.z-(double)v.z);if(far<best){best=far;other=o;}}
        if(other!=null&&f.job!=Town.Job.CHILD){double a=Math.toDegrees(Math.atan2(other.z-v.z,other.x-v.x));String way=new String[]{Tr.of("東"),Tr.of("南東"),Tr.of("南"),Tr.of("南西"),Tr.of("西"),Tr.of("北西"),Tr.of("北"),Tr.of("北東")}[(int)Math.floorMod(Math.round(a/45),8L)];String s=Tr.of("%sへ%sブロックほど行くと、%sがあります。",way,(int)(Math.round(best/50)*50),all.all.get(other.id).title());for(int i=0;i<3;i++)say.add(s);}
        say.add(Tr.of("この村の家は、%sなんです。",t.palette.label));return say.get(r.getRandom().nextInt(say.size()));
    }
}
