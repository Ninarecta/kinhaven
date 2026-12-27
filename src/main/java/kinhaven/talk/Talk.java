package kinhaven.talk;

import kinhaven.family.Families;
import kinhaven.family.FamilyKeeper;
import kinhaven.resident.Resident;
import kinhaven.work.VillageLife;
import kinhaven.work.WorkState;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.FlowerBlock;

/** Decides what residents answer. Nothing a client sends is trusted: who, where and when are checked here. */
public final class Talk {
    private Talk(){}
    static final double FAR=6;private static final int PAUSE=4;
    private static final Map<UUID,Long> LAST=new HashMap<>();
    /** Answers for captives, who are no residents; null for everybody else. The topic is -1 when a player begins. */
    public interface Captive {TalkPayloads.Words words(Resident r,ServerPlayer p,int topic);}
    public static Captive captive=(r,p,topic)->null;
    private static boolean captive(Resident r,ServerPlayer p,int topic){
        var w=captive.words(r,p,topic);if(w==null)return false;if(ServerPlayNetworking.canSend(p,TalkPayloads.Words.TYPE)){r.listen(p);ServerPlayNetworking.send(p,w);}else p.sendSystemMessage(Component.literal("捕虜「"+w.text()+"」 "+w.doing()+" / 満腹度 "+w.fullness()));return true;
    }
    public static void init(){
        PayloadTypeRegistry.serverboundPlay().register(TalkPayloads.Say.TYPE,TalkPayloads.Say.CODEC);PayloadTypeRegistry.clientboundPlay().register(TalkPayloads.Words.TYPE,TalkPayloads.Words.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(TalkPayloads.Say.TYPE,(say,c)->hear(c.player(),say));
        ServerPlayConnectionEvents.DISCONNECT.register((h,s)->LAST.remove(h.player.getUUID()));ServerLifecycleEvents.SERVER_STOPPED.register(s->LAST.clear());
        Resident.talk=(r,p)->{if(p instanceof ServerPlayer q)open(r,q);};
    }
    public static void forget(ServerLevel l,UUID resident){Bonds.get(l).forget(resident);}
    private static long day(ServerLevel l){return l.getServer().overworld().getOverworldClockTime()/Resident.DAY;}

    private static void open(Resident r,ServerPlayer p){
        if(captive(r,p,-1))return;
        ServerLevel l=(ServerLevel)r.level();VillageLife.Facts f=VillageLife.get(l).facts(r.getUUID());
        // Nobody stands and talks while the village is attacked.
        if(f!=null&&f.alarm()||r.threatened()){p.sendSystemMessage(Component.literal(name(r,f)+"「"+(f!=null&&f.alarm()?"襲撃です、逃げてください！":"近くに魔物がいます、気をつけて！")+"」"));return;}
        Bonds b=Bonds.get(l);boolean first=b.points(r.getUUID(),p.getUUID())==0;b.greet(r.getUUID(),p.getUUID(),day(l));
        if(!answer(r,p,f,greeting(r,p,f,first)))p.sendSystemMessage(Component.literal(name(r,f)+"「"+greeting(r,p,f,first)+"」 "+(f==null?"":f.doing()+" / 満腹度 "+Math.round(f.fullness()))));
    }
    static void hear(ServerPlayer p,TalkPayloads.Say say){
        ServerLevel l=p.level();if(!(l.getEntity(say.entity()) instanceof Resident r)||!r.isAlive())return;
        if(say.topic()==TalkPayloads.END){r.listen(null);return;}
        long now=l.getGameTime();Long last=LAST.get(p.getUUID());if(last!=null&&now-last<PAUSE&&now>=last)return;LAST.put(p.getUUID(),now);
        if(p.isSpectator()||!p.isAlive()||r.isSleeping()||r.away()||r.distanceToSqr(p)>FAR*FAR)return;
        if(captive(r,p,say.topic()))return;
        VillageLife.Facts f=VillageLife.get(l).facts(r.getUUID());if(f!=null&&f.alarm()||r.threatened()){open(r,p);return;}
        String text=switch(say.topic()){case TalkPayloads.CHAT->chat(r,p,l,f);case TalkPayloads.WORK->r.isBaby()?"まだ子供だから、お仕事はないの。":work(r,f);case TalkPayloads.VILLAGE->r.isBaby()?"むずかしいことは、わかんない！ 大人に聞いてみて。":village(l,r,f);case TalkPayloads.GIFT->gift(r,p,l,f);default->null;};
        if(text!=null)answer(r,p,f,text);
    }
    private static boolean answer(Resident r,ServerPlayer p,VillageLife.Facts f,String text){
        if(!ServerPlayNetworking.canSend(p,TalkPayloads.Words.TYPE))return false;
        ServerLevel l=p.level();r.listen(p);
        ServerPlayNetworking.send(p,new TalkPayloads.Words(r.getId(),name(r,f),r.race().label,(r.isBaby()?"子供 / ":"")+Nature.of(r.getUUID()).label,f==null?"":f.doing(),f==null?-1:(int)Math.round(f.fullness()),Bonds.get(l).points(r.getUUID(),p.getUUID()),Bonds.get(l).mayGive(r.getUUID(),p.getUUID(),day(l)),text));return true;
    }
    private static String name(Resident r,VillageLife.Facts f){return f!=null?f.name():r.getCustomName()!=null?r.getCustomName().getString():"住民";}
    private static String pick(Resident r,List<String> l){return l.get(r.getRandom().nextInt(l.size()));}

    private static String greeting(Resident r,ServerPlayer p,VillageLife.Facts f,boolean first){
        if(r.isBaby())return f!=null&&f.fullness()<=0?"おなか、すいた……":first?"こんにちは！"+(f==null?"":" "+f.name().replaceAll("・.*","")+"っていうの！"):"あ、"+p.getGameProfile().name()+"さんだ！";
        if(first)return "はじめまして。"+(f==null?"":f.name().replaceAll("・.*","")+"といいます。")+"よろしくお願いします。";
        if(f!=null&&f.fullness()<=0)return "お腹が空いて、力が出ません……";
        int points=Bonds.get(p.level()).points(r.getUUID(),p.getUUID());long t=p.level().getOverworldClockTime()%Resident.DAY;String who=p.getGameProfile().name()+"さん";
        String hello=t<4000?"おはようございます":t<11000?"こんにちは":"こんばんは";
        return points>=Bonds.CLOSE?hello+"、"+who+"！ 会えてうれしいです。":points>=Bonds.FRIEND?hello+"、"+who+"。":hello+"。";
    }
    private static String chat(Resident r,ServerPlayer p,ServerLevel l,VillageLife.Facts f){
        boolean closer=Bonds.get(l).chat(r.getUUID(),p.getUUID(),day(l));if(!closer)return r.isBaby()?"いっぱいおしゃべりしたね。また明日！":"今日はたくさん話しましたね。続きは、また明日。";
        Families families=Families.get(l);var parents=families.parents(r.getUUID());
        if(r.isBaby()){
            List<String> say=new ArrayList<>(List.of("大きくなったら、畑のお仕事をするんだ！","ねえねえ、かけっこしようよ！","きょうは、ちょうちょを見たよ！"));if(f!=null&&f.fullness()<=VillageLife.EAT_AT)say.add("おなかすいた！ パン、まだかな。");
            String mother=parents==null?null:called(l,parents.a());if(mother!=null)say.add(mother+"が、早く寝なさいって言うの。");return pick(r,say);
        }
        int points=Bonds.get(l).points(r.getUUID(),p.getUUID());List<String> say=new ArrayList<>(Nature.of(r.getUUID()).chat);
        if(l.isRaining())say.add("よく降りますね。畑にはいい雨です。");
        if(f!=null&&f.fullness()<=VillageLife.EAT_AT)say.add("そろそろ、何か食べたいです。");
        if(points>=Bonds.FRIEND){say.add("あなたが来てくれるようになって、村が明るくなりました。");say.add("好きな物ですか。"+new ItemStack(Nature.of(r.getUUID()).loves.getFirst()).getHoverName().getString()+"をもらうと、うれしいです。");}
        String spouse=called(l,families.spouse(r.getUUID())),liked=spouse!=null?null:called(l,families.favourite(r.getUUID(),FamilyKeeper.WED_SOON));
        if(spouse!=null)say.add(spouse+"と一緒に暮らせて、毎日が楽しいです。");if(liked!=null)say.add("最近、"+liked+"さんとよく話すんです。");
        String kin=r.race().label,job=kinhaven.work.Vigor.jobs(r.race());say.add(kin+"は、"+job+"の仕事が得意なんですよ。");
        if(f!=null){var life=VillageLife.get(l);if(f.treated())say.add("今日は好きな物を食べたので、元気いっぱいです。");else say.add("倉庫に"+new ItemStack(kinhaven.work.Vigor.likes(r.race()).getFirst()).getHoverName().getString()+"があったら、もっとがんばれるのになあ。");String wish=r.bed()==null?"自分のベッドで、ゆっくり眠りたいです。":life.comfort(r.getUUID()).wish();say.add(wish!=null?wish:"寝室が広くて明るいので、よく眠れます。");}
        for(UUID c:families.children(r.getUUID())){String n=called(l,c);if(n!=null){say.add("うちの"+n+"には、もう会いましたか。");break;}}
        if(points>=Bonds.CLOSE)say.add("困ったことがあったら、いつでも言ってくださいね。");
        return pick(r,say);
    }
    private static String work(Resident r,VillageLife.Facts f){
        if(f==null)return "ここには決まった仕事がないんです。";
        String now=f.carrying()?"荷物を倉庫へ運ぶところでした。":"";if(f.harvested()+f.delivered()+f.baked()==0)return now+"仕事はこれから覚えます。";
        return now+"これまでに"+f.harvested()+"株を収穫して、"+f.delivered()+"個を倉庫へ運びました。"+(f.baked()>0?"パンも"+f.baked()+"個焼きましたよ。":"");
    }
    /** The name without its number, or null for somebody who is not there any more. */
    private static String called(ServerLevel l,UUID id){var b=id==null?null:WorkState.get(l).boardOf(id);return b==null?null:b.settler(id).name.replaceAll("・.*","");}
    private static String village(ServerLevel l,Resident r,VillageLife.Facts f){
        if(f==null)return "この辺りのことは、まだよく知りません。";
        if(f.hungry()>0)return "お腹を空かせて弱っている人が"+f.hungry()+"人います。食べ物が足りません。";
        if(f.stores()==0)return "使える倉庫がありません。チェストを登録札で登録してもらえると助かります。";
        if(f.meals()<f.people())return "倉庫の食べ物が残り少なくて、心配です。";
        if(!f.table())return "倉庫の近くに作業台があれば、パンを焼けるんですが。";
        String wish=FamilyKeeper.wish(l,WorkState.get(l).boardOf(r.getUUID()).village);if(wish!=null)return "子供を望んでいる夫婦がいるんですが、"+wish+"。";
        return "村には"+f.people()+"人が暮らしています。食べ物は"+f.meals()+"食分あって、落ち着いていますよ。";
    }
    private static String gift(Resident r,ServerPlayer p,ServerLevel l,VillageLife.Facts f){
        ItemStack held=p.getMainHandItem();if(held.isEmpty())return r.isBaby()?"なにもないよ？":"手に持っている物を、私に？ 何も持っていないようですが……";
        boolean food=held.has(DataComponents.FOOD),flower=held.getItem() instanceof BlockItem b&&b.getBlock() instanceof FlowerBlock,kind=kinhaven.work.Vigor.likes(r.race()).contains(held.getItem()),loved=kind||Nature.of(r.getUUID()).loves.contains(held.getItem());
        if(!food&&!flower&&!loved)return r.isBaby()?"それは、いらない。食べ物かお花がいいな！":"お気持ちだけいただきます。食べ物か花なら、うれしいです。";
        // A name somebody gave it, or anything else special, may mean that it is dear to them.
        if(!held.getComponentsPatch().isEmpty())return r.isBaby()?"それ、だいじな物でしょ？ もらえないよ。":"それは、あなたの大切な物ではありませんか。受け取れません。";
        Bonds b=Bonds.get(l);if(!b.mayGive(r.getUUID(),p.getUUID(),day(l)))return r.isBaby()?"きょうは、もうもらったよ！":"今日はもう、いただきましたよ。ありがとうございます。";
        String what=held.getHoverName().getString();b.give(r.getUUID(),p.getUUID(),day(l),loved);if(!p.hasInfiniteMaterials())held.shrink(1);
        if(food||loved&&!flower)VillageLife.get(l).feed(r.getUUID(),15);if(kind)VillageLife.get(l).treated(r.getUUID());
        l.sendParticles(ParticleTypes.HEART,r.getX(),r.getEyeY()+.4,r.getZ(),loved?6:2,.3,.2,.3,0);l.playSound(null,r.blockPosition(),SoundEvents.ITEM_PICKUP,SoundSource.NEUTRAL,.6F,1);
        if(r.isBaby())return loved?"わあ、"+what+"だ！ 大好き！":what+"、くれるの？ ありがとう！";
        return loved?what+"！ 大好きなんです。本当にありがとうございます！":what+"をくださるんですか。ありがとうございます。";
    }
}
