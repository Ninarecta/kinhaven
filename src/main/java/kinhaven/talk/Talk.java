package kinhaven.talk;

import kinhaven.Tr;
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
        var w=captive.words(r,p,topic);if(w==null)return false;if(ServerPlayNetworking.canSend(p,TalkPayloads.Words.TYPE)){r.listen(p);ServerPlayNetworking.send(p,w);}else p.sendSystemMessage(Tr.text(Tr.of("捕虜「%s」 %s / 満腹度 %s",w.text(),w.doing(),w.fullness())));return true;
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
        if(f!=null&&f.alarm()||r.threatened()){p.sendSystemMessage(Tr.text(Tr.of("%s「%s」",name(r,f),f!=null&&f.alarm()?Tr.of("襲撃です、逃げてください！"):Tr.of("近くに魔物がいます、気をつけて！"))));return;}
        Bonds b=Bonds.get(l);boolean first=b.points(r.getUUID(),p.getUUID())==0;b.greet(r.getUUID(),p.getUUID(),day(l));
        if(!answer(r,p,f,greeting(r,p,f,first)))p.sendSystemMessage(Tr.text(Tr.of("%s「%s」 %s",name(r,f),greeting(r,p,f,first),f==null?"":Tr.of("%s / 満腹度 %s",f.doing(),Math.round(f.fullness())))));
    }
    static void hear(ServerPlayer p,TalkPayloads.Say say){
        ServerLevel l=p.level();if(!(l.getEntity(say.entity()) instanceof Resident r)||!r.isAlive())return;
        if(say.topic()==TalkPayloads.END){r.listen(null);return;}
        long now=l.getGameTime();Long last=LAST.get(p.getUUID());if(last!=null&&now-last<PAUSE&&now>=last)return;LAST.put(p.getUUID(),now);
        if(p.isSpectator()||!p.isAlive()||r.isSleeping()||r.away()||r.distanceToSqr(p)>FAR*FAR)return;
        if(captive(r,p,say.topic()))return;
        VillageLife.Facts f=VillageLife.get(l).facts(r.getUUID());if(f!=null&&f.alarm()||r.threatened()){open(r,p);return;}
        String text=switch(say.topic()){case TalkPayloads.CHAT->chat(r,p,l,f);case TalkPayloads.WORK->r.isBaby()?Tr.of("まだ子供だから、お仕事はないの。"):work(r,f);case TalkPayloads.VILLAGE->r.isBaby()?Tr.of("むずかしいことは、わかんない！ 大人に聞いてみて。"):village(l,r,f);case TalkPayloads.GIFT->gift(r,p,l,f);default->null;};
        if(text!=null)answer(r,p,f,text);
    }
    private static boolean answer(Resident r,ServerPlayer p,VillageLife.Facts f,String text){
        if(!ServerPlayNetworking.canSend(p,TalkPayloads.Words.TYPE))return false;
        ServerLevel l=p.level();r.listen(p);
        ServerPlayNetworking.send(p,new TalkPayloads.Words(r.getId(),name(r,f),r.race().label,(r.isBaby()?Tr.of("子供 / "):"")+Nature.of(r.getUUID()).label,f==null?"":f.doing(),f==null?-1:(int)Math.round(f.fullness()),Bonds.get(l).points(r.getUUID(),p.getUUID()),Bonds.get(l).mayGive(r.getUUID(),p.getUUID(),day(l)),text));return true;
    }
    private static String name(Resident r,VillageLife.Facts f){return f!=null?f.name():r.getCustomName()!=null?Tr.of(r.getCustomName()):Tr.of("住民");}
    private static String pick(Resident r,List<String> l){return l.get(r.getRandom().nextInt(l.size()));}

    private static String greeting(Resident r,ServerPlayer p,VillageLife.Facts f,boolean first){
        if(r.isBaby())return f!=null&&f.fullness()<=0?Tr.of("おなか、すいた……"):first?Tr.of("こんにちは！%s",f==null?"":Tr.of(" %sっていうの！",f.name().replaceAll("・.*",""))):Tr.of("あ、%sさんだ！",p.getGameProfile().name());
        if(first)return Tr.of("はじめまして。%sよろしくお願いします。",f==null?"":Tr.of("%sといいます。",f.name().replaceAll("・.*","")));
        if(f!=null&&f.fullness()<=0)return Tr.of("お腹が空いて、力が出ません……");
        int points=Bonds.get(p.level()).points(r.getUUID(),p.getUUID());long t=p.level().getOverworldClockTime()%Resident.DAY;String who=Tr.of("%sさん",p.getGameProfile().name());
        String hello=t<4000?Tr.of("おはようございます"):t<11000?Tr.of("こんにちは"):Tr.of("こんばんは");
        return points>=Bonds.CLOSE?Tr.of("%s、%s！ 会えてうれしいです。",hello,who):points>=Bonds.FRIEND?Tr.of("%s、%s。",hello,who):Tr.of("%s。",hello);
    }
    private static String chat(Resident r,ServerPlayer p,ServerLevel l,VillageLife.Facts f){
        boolean closer=Bonds.get(l).chat(r.getUUID(),p.getUUID(),day(l));if(!closer)return r.isBaby()?Tr.of("いっぱいおしゃべりしたね。また明日！"):Tr.of("今日はたくさん話しましたね。続きは、また明日。");
        Families families=Families.get(l);var parents=families.parents(r.getUUID());
        if(r.isBaby()){
            List<String> say=new ArrayList<>(List.of(Tr.of("大きくなったら、畑のお仕事をするんだ！"),Tr.of("ねえねえ、かけっこしようよ！"),Tr.of("きょうは、ちょうちょを見たよ！")));if(f!=null&&f.fullness()<=VillageLife.EAT_AT)say.add(Tr.of("おなかすいた！ パン、まだかな。"));
            String mother=parents==null?null:called(l,parents.a());if(mother!=null)say.add(Tr.of("%sが、早く寝なさいって言うの。",mother));return pick(r,say);
        }
        int points=Bonds.get(l).points(r.getUUID(),p.getUUID());List<String> say=new ArrayList<>(Nature.of(r.getUUID()).chat);
        if(l.isRaining())say.add(Tr.of("よく降りますね。畑にはいい雨です。"));
        if(f!=null&&f.fullness()<=VillageLife.EAT_AT)say.add(Tr.of("そろそろ、何か食べたいです。"));
        if(points>=Bonds.FRIEND){say.add(Tr.of("あなたが来てくれるようになって、村が明るくなりました。"));say.add(Tr.of("好きな物ですか。%sをもらうと、うれしいです。",Tr.of(new ItemStack(Nature.of(r.getUUID()).loves.getFirst()).getHoverName())));}
        String spouse=called(l,families.spouse(r.getUUID())),liked=spouse!=null?null:called(l,families.favourite(r.getUUID(),FamilyKeeper.WED_SOON));
        if(spouse!=null)say.add(Tr.of("%sと一緒に暮らせて、毎日が楽しいです。",spouse));if(liked!=null)say.add(Tr.of("最近、%sさんとよく話すんです。",liked));
        String kin=r.race().label,job=kinhaven.work.Vigor.jobs(r.race());say.add(Tr.of("%sは、%sの仕事が得意なんですよ。",kin,job));
        if(f!=null){var life=VillageLife.get(l);if(f.treated())say.add(Tr.of("今日は好きな物を食べたので、元気いっぱいです。"));else say.add(Tr.of("倉庫に%sがあったら、もっとがんばれるのになあ。",Tr.of(new ItemStack(kinhaven.work.Vigor.likes(r.race()).getFirst()).getHoverName())));String wish=r.bed()==null?Tr.of("自分のベッドで、ゆっくり眠りたいです。"):life.comfort(r.getUUID()).wish();say.add(wish!=null?wish:Tr.of("寝室が広くて明るいので、よく眠れます。"));}
        for(UUID c:families.children(r.getUUID())){String n=called(l,c);if(n!=null){say.add(Tr.of("うちの%sには、もう会いましたか。",n));break;}}
        if(points>=Bonds.CLOSE)say.add(Tr.of("困ったことがあったら、いつでも言ってくださいね。"));
        return pick(r,say);
    }
    private static String work(Resident r,VillageLife.Facts f){
        if(f==null)return Tr.of("ここには決まった仕事がないんです。");
        String now=f.carrying()?Tr.of("荷物を倉庫へ運ぶところでした。"):"";if(f.harvested()+f.delivered()+f.baked()==0)return Tr.of("%s仕事はこれから覚えます。",now);
        return Tr.of("%sこれまでに%s株を収穫して、%s個を倉庫へ運びました。%s",now,f.harvested(),f.delivered(),f.baked()>0?Tr.of("パンも%s個焼きましたよ。",f.baked()):"");
    }
    /** The name without its number, or null for somebody who is not there any more. */
    private static String called(ServerLevel l,UUID id){var b=id==null?null:WorkState.get(l).boardOf(id);return b==null?null:b.settler(id).name.replaceAll("・.*","");}
    private static String village(ServerLevel l,Resident r,VillageLife.Facts f){
        if(f==null)return Tr.of("この辺りのことは、まだよく知りません。");
        if(f.hungry()>0)return Tr.of("お腹を空かせて弱っている人が%s人います。食べ物が足りません。",f.hungry());
        if(f.stores()==0)return Tr.of("使える倉庫がありません。チェストを登録札で登録してもらえると助かります。");
        if(f.meals()<f.people())return Tr.of("倉庫の食べ物が残り少なくて、心配です。");
        if(!f.table())return Tr.of("倉庫の近くに作業台があれば、パンを焼けるんですが。");
        String wish=FamilyKeeper.wish(l,WorkState.get(l).boardOf(r.getUUID()).village);if(wish!=null)return Tr.of("子供を望んでいる夫婦がいるんですが、%s。",wish);
        return Tr.of("村には%s人が暮らしています。食べ物は%s食分あって、落ち着いていますよ。",f.people(),f.meals());
    }
    private static String gift(Resident r,ServerPlayer p,ServerLevel l,VillageLife.Facts f){
        ItemStack held=p.getMainHandItem();if(held.isEmpty())return r.isBaby()?Tr.of("なにもないよ？"):Tr.of("手に持っている物を、私に？ 何も持っていないようですが……");
        boolean food=held.has(DataComponents.FOOD),flower=held.getItem() instanceof BlockItem b&&b.getBlock() instanceof FlowerBlock,kind=kinhaven.work.Vigor.likes(r.race()).contains(held.getItem()),loved=kind||Nature.of(r.getUUID()).loves.contains(held.getItem());
        if(!food&&!flower&&!loved)return r.isBaby()?Tr.of("それは、いらない。食べ物かお花がいいな！"):Tr.of("お気持ちだけいただきます。食べ物か花なら、うれしいです。");
        // A name somebody gave it, or anything else special, may mean that it is dear to them.
        if(!held.getComponentsPatch().isEmpty())return r.isBaby()?Tr.of("それ、だいじな物でしょ？ もらえないよ。"):Tr.of("それは、あなたの大切な物ではありませんか。受け取れません。");
        Bonds b=Bonds.get(l);if(!b.mayGive(r.getUUID(),p.getUUID(),day(l)))return r.isBaby()?Tr.of("きょうは、もうもらったよ！"):Tr.of("今日はもう、いただきましたよ。ありがとうございます。");
        String what=Tr.of(held.getHoverName());b.give(r.getUUID(),p.getUUID(),day(l),loved);if(!p.hasInfiniteMaterials())held.shrink(1);
        if(food||loved&&!flower)VillageLife.get(l).feed(r.getUUID(),15);if(kind)VillageLife.get(l).treated(r.getUUID());
        l.sendParticles(ParticleTypes.HEART,r.getX(),r.getEyeY()+.4,r.getZ(),loved?6:2,.3,.2,.3,0);l.playSound(null,r.blockPosition(),SoundEvents.ITEM_PICKUP,SoundSource.NEUTRAL,.6F,1);
        if(r.isBaby())return loved?Tr.of("わあ、%sだ！ 大好き！",what):Tr.of("%s、くれるの？ ありがとう！",what);
        return loved?Tr.of("%s！ 大好きなんです。本当にありがとうございます！",what):Tr.of("%sをくださるんですか。ありがとうございます。",what);
    }
}
