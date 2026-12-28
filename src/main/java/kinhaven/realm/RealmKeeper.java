package kinhaven.realm;

import kinhaven.Tr;
import kinhaven.EconomyState;
import kinhaven.core.CoreVillage;
import kinhaven.core.CoreVillages;
import kinhaven.raid.Raid;
import kinhaven.raid.RaidKeeper;
import kinhaven.raid.RaidState;
import kinhaven.realm.RealmPayloads.Ask;
import kinhaven.realm.RealmPayloads.Row;
import kinhaven.realm.RealmPayloads.State;
import kinhaven.realm.Realms.Bond;
import kinhaven.realm.Realms.Realm;
import kinhaven.work.WorkState;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;

/** Realms in a running world: players' own realms, their diplomacy, and what war and alliance mean for their villages. */
public final class RealmKeeper implements Realms.Outside {
    /** Between two attacks on the villages of one player, in game ticks; and between two requests. */
    static final int CALM=12000,PAUSE=4;
    private static final Map<UUID,Long> ASKED=new HashMap<>(),ATTACKED=new HashMap<>();
    private final ServerLevel level;
    private RealmKeeper(ServerLevel level){this.level=level;}
    public static void init(){
        PayloadTypeRegistry.serverboundPlay().register(Ask.TYPE,Ask.CODEC);PayloadTypeRegistry.clientboundPlay().register(State.TYPE,State.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(Ask.TYPE,(a,c)->hear(c.player(),a));
        ServerPlayConnectionEvents.DISCONNECT.register((h,s)->ASKED.remove(h.player.getUUID()));ServerLifecycleEvents.SERVER_STOPPED.register(s->{ASKED.clear();ATTACKED.clear();});
        ServerTickEvents.END_LEVEL_TICK.register(l->{if(l.dimension()!=Level.OVERWORLD)return;Realms r=attach(l);if(r.on()&&l.getGameTime()%20==0)sieges(l,r);});
        RaidKeeper.aid=(l,v)->{Realms r=Realms.get(l);return r.on()?r.helpers(v.owner).stream().map(o->o.name).toList():List.of();};
    }
    public static Realms attach(ServerLevel l){Realms r=Realms.get(l);if(r.outside==null)r.outside=new RealmKeeper(l);EconomyState d=EconomyState.get(l);if(d.politics!=r)d.politics=r;return r;}

    // ---- the world ----
    private static List<CoreVillage> villages(ServerLevel l,UUID owner){List<CoreVillage> out=new ArrayList<>();for(CoreVillage v:CoreVillages.get(l).all())if(v.active&&v.owner.equals(owner))out.add(v);return out;}
    private static int people(ServerLevel l,CoreVillage v){var b=WorkState.get(l).board(v.id);return b==null?0:b.settlers().size();}
    @Override public void turn(){for(Realm r:Realms.get(level).realms)if(r.owner!=null){r.power=0;for(CoreVillage v:villages(level,r.owner))r.power+=2+people(level,v)/3.0;}}
    @Override public void told(Realms.Entry e){
        Realms r=Realms.get(level);for(int i:e.about()){Realm x=r.realms.get(i);if(x.owner!=null){var own=villages(level,x.owner);ServerPlayer p=level.getServer().getPlayerList().getPlayer(x.owner);if(!own.isEmpty())kinhaven.News.tell(level,own.getFirst(),Tr.of("【国】%s",e.text()));else if(p!=null)p.sendSystemMessage(Tr.text(Tr.of("【国】%s",e.text())));}}
    }
    /** As with raids at dusk: only while the owner is there to see it, and not again and again. */
    @Override public void attack(Realm by,Realm player,int strength){
        long now=level.getGameTime();ServerPlayer p=level.getServer().getPlayerList().getPlayer(player.owner);if(p==null||p.level()!=level||now-ATTACKED.getOrDefault(player.owner,-(long)CALM)<CALM)return;
        for(CoreVillage v:villages(level,player.owner)){
            int people=people(level,v);if(people<3||!v.area().contains(p.getBlockX(),p.getBlockZ())||RaidState.get(level).alarmed(v.id))continue;
            int raiders=Math.clamp(Math.min(strength/3,people/2),2,4);if(RaidKeeper.get(level).start(v,raiders,1)!=null)continue;
            ATTACKED.put(player.owner,now);Realms r=Realms.get(level);r.sieges.put(v.id,new int[]{RaidState.get(level).of(v.id).number,by.id});r.setDirty();p.sendSystemMessage(Tr.text(Tr.of("【国】%sの軍勢です。",by.name)));return;
        }
    }
    private static void sieges(ServerLevel l,Realms r){
        for(var it=r.sieges.entrySet().iterator();it.hasNext();){
            var e=it.next();Raid raid=RaidState.get(l).of(e.getKey());CoreVillage v=CoreVillages.get(l).byId(e.getKey());if(raid!=null&&raid.number==e.getValue()[0]&&raid.active())continue;
            it.remove();r.setDirty();Realm by=r.realms.get(e.getValue()[1]),me=v==null?null:r.ofPlayer(v.owner);if(raid!=null&&raid.number==e.getValue()[0]&&raid.result==Raid.Result.DEFENDED&&me!=null)r.beaten(by,me);
        }
    }

    // ---- diplomacy ----
    /** The realm of whoever has a village core. */
    static Realm mine(ServerPlayer p){ServerLevel l=p.level();return l.dimension()!=Level.OVERWORLD||villages(l,p.getUUID()).isEmpty()?null:attach(l).join(p.getUUID(),p.getGameProfile().name());}
    /** Used by the screen and by the commands. */
    public static String[] act(ServerPlayer p,int what,int id){
        Realms r=attach(p.level().getServer().overworld());if(!r.on())return no(r.founded()?Tr.of("国と同盟は、このワールドでは止めてあります。"):Tr.of("国はまだありません。"));Realm me=mine(p);if(me==null)return no(Tr.of("外交をするには、オーバーワールドに自分の村コアが必要です。"));
        if(id<0||id>=r.realms.size()||r.realms.get(id)==me||r.realms.get(id).gone())return no(Tr.of("その国はありません。"));Realm to=r.realms.get(id);
        if(to.owner!=null)return no(Tr.of("プレイヤーどうしの外交は、まだできません。"));
        return switch(what){
            case RealmPayloads.ALLY->answer(r.propose(me,to),Tr.of("%sと同盟を結びました。",to.name));case RealmPayloads.WAR->answer(r.declare(me,to),Tr.of("%sに宣戦しました。",to.name));
            case RealmPayloads.PEACE->answer(r.appease(me,to),Tr.of("%sとの関係を平時に戻しました。",to.name));case RealmPayloads.GIFT->gift(p,r,me,to);default->no(Tr.of("知らない命令です。"));
        };
    }
    private static String[] no(String s){return new String[]{null,s};}
    private static String[] answer(String why,String done){return why==null?new String[]{"",done}:no(why);}
    private static double worth(ItemStack s){return s.is(Items.DIAMOND)?5:s.is(Items.EMERALD)?2:s.is(Items.GOLD_INGOT)?1.5:s.is(Items.IRON_INGOT)?.75:s.has(DataComponents.FOOD)?.5:0;}
    /** Takes no more than the realm is glad of. */
    private static String[] gift(ServerPlayer p,Realms r,Realm me,Realm to){
        var t=r.tie(me.id,to.id);if(t.bond==Bond.WAR)return no(Tr.of("戦争中の国は贈り物を受け取りません。"));if(t.gift==r.turn)return no(Tr.of("贈り物は、1つの国に1期に1回までです。"));
        ItemStack held=p.getMainHandItem();double each=worth(held);if(each==0)return no(Tr.of("手に、食べ物、鉄、金、エメラルド、ダイヤモンドのどれかを持ってください。"));if(!held.getComponentsPatch().isEmpty())return no(Tr.of("名前の付いた物などは贈れません。"));
        int most=20,n=Math.min(held.getCount(),(int)Math.ceil(most/each)),glad=(int)Math.min(most,n*each);if(glad<1)return no(Tr.of("少なすぎます。"));String what=kinhaven.trade.Wares.label(held.getItem());
        if(!p.hasInfiniteMaterials())held.shrink(n);t.gift=r.turn;r.please(me,to,glad);return new String[]{"",Tr.of("%sに%sを%s個贈りました。友好度 +%s (今 %s)",to.name,what,n,glad,t.opinion)};
    }
    private static void hear(ServerPlayer p,Ask a){
        long now=p.level().getGameTime();Long last=ASKED.get(p.getUUID());if(last!=null&&now-last<PAUSE&&now>=last)return;ASKED.put(p.getUUID(),now);
        String[] said=a.what()==RealmPayloads.LOOK?new String[]{"",""}:act(p,a.what(),a.realm());if(ServerPlayNetworking.canSend(p,State.TYPE))ServerPlayNetworking.send(p,state(p,said[0]!=null,said[1]));
    }
    static State state(ServerPlayer p,boolean done,String said){
        ServerLevel l=p.level().getServer().overworld();Realms r=attach(l);if(!r.on())return new State(0,0,-1,List.of(),new byte[0],List.of(),done,said);
        EconomyState d=EconomyState.get(l);Realm me=mine(p);List<Row> rows=new ArrayList<>();
        for(Realm x:r.realms){
            if(x.gone())continue;var t=me==null||me==x?null:r.tie(me.id,x.id);int allies=0,foes=0;for(Realm o:r.with(x,Bond.ALLIANCE))allies|=1<<o.id;for(Realm o:r.with(x,Bond.WAR))foes|=1<<o.id;
            rows.add(new Row(x.id,x.name,x.color,x.owner!=null?Tr.of("プレイヤー"):x.temper.label,x.owner!=null?villages(l,x.owner).size():r.villages(x),(int)Math.round(r.power(d,x)),t==null?0:t.opinion,t==null?-1:t.bond.ordinal(),t!=null&&x.owner==null&&t.bond!=Bond.WAR&&t.gift!=r.turn,allies,foes));
        }
        int[] of=r.map();byte[] lands=new byte[of.length];for(int i=0;i<of.length;i++)lands[i]=(byte)of[i];
        List<String> log=new ArrayList<>();var it=r.chronicle.descendingIterator();while(it.hasNext()&&log.size()<30){var e=it.next();log.add(Tr.of("%s期 ",e.turn())+e.text());}
        return new State(r.turn,(int)(Realms.TURN-d.clock%Realms.TURN)/20,me==null?-1:me.id,rows,lands,log,done,said);
    }
    public static List<String> describe(ServerLevel l){
        Realms r=attach(l);List<String> out=new ArrayList<>();if(!r.on()){out.add(r.founded()?Tr.of("国と同盟: オフ (記録は残っています)。/colony realm on で続きから始まります。"):Tr.of("国と同盟: オフ。/colony realm on で、このワールドの遠くの村が6つの国に分かれます。"));return out;}
        out.add(Tr.of("%s期 (1期は2分) / 宣戦 %s 同盟 %s 奪われた村 %s 滅んだ国 %s",r.turn,r.wars,r.pacts,r.conquests,r.fallen));EconomyState d=EconomyState.get(l);
        for(Realm x:r.realms)if(!x.gone())out.add(Tr.of("  %s %s (%s) 村%s 力%s%s%s",x.id,x.name,x.owner!=null?Tr.of("プレイヤー"):x.temper.label,x.owner!=null?villages(l,x.owner).size():r.villages(x),Math.round(r.power(d,x)),names(Tr.of(" 同盟: "),r.with(x,Bond.ALLIANCE)),names(Tr.of(" 戦争: "),r.with(x,Bond.WAR))));return out;
    }
    private static String names(String head,List<Realm> l){return l.isEmpty()?"":head+Tr.list(l.stream().map(x->x.name).toList());}
    /** Lets the ledger run ahead, for trying it out. Nothing else in the world gets older. */
    public static void hurry(ServerLevel l,int turns){attach(l);EconomyState d=EconomyState.get(l);if(!d.enabled)return;for(int i=0;i<turns*Realms.TURN;i++)d.step();}
}
