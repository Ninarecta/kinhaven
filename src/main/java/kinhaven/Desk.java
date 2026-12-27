package kinhaven;

import kinhaven.build.Halls;
import kinhaven.build.Planner;
import kinhaven.build.Works;
import kinhaven.core.CoreContent;
import kinhaven.core.CoreVillage;
import kinhaven.core.CoreVillages;
import kinhaven.core.Warehouses;
import kinhaven.desk.DeskPayloads;
import kinhaven.desk.DeskPayloads.Ask;
import kinhaven.desk.DeskPayloads.Growth;
import kinhaven.desk.DeskPayloads.Person;
import kinhaven.desk.DeskPayloads.Place;
import kinhaven.desk.DeskPayloads.Remote;
import kinhaven.desk.DeskPayloads.State;
import kinhaven.desk.DeskPayloads.Stock;
import kinhaven.map.MapContent;
import kinhaven.survey.Survey;
import kinhaven.trade.TradeKeeper;
import kinhaven.work.Role;
import kinhaven.work.Sites;
import kinhaven.work.VillageLife;
import kinhaven.work.WorkState;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/** The screen of a village, and everything a player can begin there without knowing any command. */
final class Desk {
    private Desk(){}
    /** Villages to trade with, added around the first core of a world which has none. */
    static final int REMOTES=8;
    private static final int SHOWN=200;
    /** {@code kind}: 0 a pit, 1 a wood, 2 what is built or may be. */
    private record Look(int village,int kind,long until){}
    private static final Map<UUID,Long> ASKED=new HashMap<>();private static final Map<UUID,Look> LOOKS=new HashMap<>();
    static void init(){
        PayloadTypeRegistry.serverboundPlay().register(Ask.TYPE,Ask.CODEC);PayloadTypeRegistry.clientboundPlay().register(State.TYPE,State.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(Ask.TYPE,(a,c)->hear(c.player(),a));ServerPlayConnectionEvents.DISCONNECT.register((h,s)->{ASKED.remove(h.player.getUUID());LOOKS.remove(h.player.getUUID());});
        ServerLifecycleEvents.SERVER_STOPPED.register(s->{ASKED.clear();LOOKS.clear();});ServerTickEvents.END_LEVEL_TICK.register(l->{if(l.dimension()==Level.OVERWORLD&&l.getGameTime()%10==0&&!LOOKS.isEmpty())outline(l);});
        CoreContent.founded=Desk::founded;CoreContent.shown=(l,v,p)->{if(!ServerPlayNetworking.canSend(p,State.TYPE))return false;ServerPlayNetworking.send(p,state(l,v,p,true,true,""));return true;};
    }
    private static void founded(ServerLevel l,CoreVillage v,ServerPlayer p){
        int moved=Settlers.follow(l,v);if(moved>0)p.sendSystemMessage(Component.literal("前の村コアの住民"+moved+"人が、この村に移りました。前の倉庫は、登録札で登録し直してください。"));
        if(Settlers.empty(l,v)){call(l,v);p.sendSystemMessage(Component.literal("最初の住民"+Settlers.FIRST+"人が、村コアの周りに順に来ます。"));}
        for(var kind:List.of(CoreContent.TAG,Survey.ROPE))if(!p.getInventory().contains(s->s.is(kind))){ItemStack tag=new ItemStack(kind);if(!p.getInventory().add(tag))net.minecraft.world.Containers.dropItemStack(l,p.getX(),p.getY(),p.getZ(),tag);}
        // Somebody to trade with. Worlds which have such villages already keep them as they are.
        if(!kinhaven.npc.Towns.calm)kinhaven.npc.Towns.get(l).spread(l,EconomyState.get(l),v.core.getX(),v.core.getZ(),2000,REMOTES);
        else if(EconomyState.get(l).villages.stream().allMatch(x->x.physical))MapContent.surround(l,v.core.getX(),v.core.getZ(),REMOTES,ColonyPrototype::ledgerVillageIn);
    }
    private static Sites.Said call(ServerLevel l,CoreVillage v){return !Settlers.empty(l,v)?new Sites.Said(false,"この村には、もう住民がいます。"):new Sites.Said(true,"最初の住民"+Settlers.invite(l,v,Settlers.FIRST)+"人が、村コアの周りに順に来ます。");}
    static boolean mayChange(CoreVillage v,ServerPlayer p){return v.may(p.getUUID())||p.canUseGameMasterBlocks();}
    private static CoreVillage here(ServerPlayer p){
        ServerLevel l=p.level().getServer().overworld();CoreVillage v=TradeKeeper.mine(p),at=p.level().dimension()==Level.OVERWORLD?CoreVillages.get(l).activeContaining(p.blockPosition()):null;return at!=null?at:v;
    }
    private static void hear(ServerPlayer p,Ask a){State s=answer(p,a);if(s!=null&&ServerPlayNetworking.canSend(p,State.TYPE))ServerPlayNetworking.send(p,s);}
    /** Everything a player can ask of a village comes through here. Null when it asks too often. */
    static State answer(ServerPlayer p,Ask a){
        ServerLevel l=p.level().getServer().overworld();long now=l.getGameTime();if(a.what()==DeskPayloads.LOOK){Long last=ASKED.get(p.getUUID());if(last!=null&&now-last<4&&now>=last)return null;ASKED.put(p.getUUID(),now);}
        CoreVillage v=a.what()==DeskPayloads.OPEN?here(p):CoreVillages.get(l).byId(a.village());
        if(v!=null&&(!v.active||!mayChange(v,p)&&!(p.level()==l&&v.area().contains(p.getBlockX(),p.getBlockZ()))))v=null;Sites.Said said=null;
        if(a.what()!=DeskPayloads.LOOK&&a.what()!=DeskPayloads.OPEN){
            if(v==null)said=new Sites.Said(false,"村が見つかりません。");else if(a.what()==DeskPayloads.SHOW)said=show(l,v,p,a.wood());else if(a.what()==DeskPayloads.SHOW_PLAN)said=showPlan(l,v,p);else if(!mayChange(v,p))said=new Sites.Said(false,"この村の所有者ではないため変更できません。持ち主の村の画面にある「手伝う人」で選んでもらうと、変えられます。");else said=act(l,v,p,a);
        }
        return state(l,v,p,a.what()==DeskPayloads.OPEN,said==null||said.done(),said==null?"":said.text());
    }
    /** What is there now of that which this changes to and fro, or takes one step further. Two players who press at the same time would undo or double what the other did. */
    static int now(ServerLevel l,CoreVillage v,Ask a){
        return switch(a.what()){
            case DeskPayloads.DECIDE->Planner.number(l,v);case DeskPayloads.STAGE->kinhaven.build.Works.get(l).of(v.id).stage;
            case DeskPayloads.DIG->{var p=kinhaven.build.Works.get(l).plan(v.id);yield p!=null&&p.dig?1:0;}
            case DeskPayloads.PAUSE->{var s=Sites.get(l).find(v.id,a.wood());yield s!=null&&s.paused?1:0;}
            default->Ask.ANY;
        };
    }
    private static Sites.Said help(ServerLevel l,CoreVillage v,ServerPlayer p,Ask a){
        if(!v.owner.equals(p.getUUID())&&!p.canUseGameMasterBlocks())return new Sites.Said(false,"手伝う人を決められるのは、村の持ち主だけです。");
        if(a.set().length!=1||a.who().equals(v.owner))return new Sites.Said(false,"知らない人です。");boolean yes=a.set()[0]==1;var other=l.getServer().getPlayerList().getPlayer(a.who());String name=other!=null?other.getGameProfile().name():v.helpers.get(a.who());
        if(name==null)return new Sites.Said(false,"その人は、今このワールドにいません。");CoreVillages.get(l).help(v,a.who(),name,yes);
        if(other!=null)other.sendSystemMessage(Component.literal(v.ownerName+"の村 (コア村 #"+v.id+") "+(yes?"を手伝えるようになりました。村の画面 (N) で、担当や建築を決められます。":"の手伝いが終わりました。")));
        return new Sites.Said(true,name+(yes?"さんが、この村を操作できるようになりました。":"さんは、この村を操作できなくなりました。"));
    }
    private static List<DeskPayloads.Friend> friends(ServerLevel l,CoreVillage v,ServerPlayer p){
        if(!v.owner.equals(p.getUUID())&&!p.canUseGameMasterBlocks())return List.of();List<DeskPayloads.Friend> out=new ArrayList<>();
        for(var o:l.getServer().getPlayerList().getPlayers())if(!o.getUUID().equals(v.owner)&&out.size()<100)out.add(new DeskPayloads.Friend(o.getUUID(),o.getGameProfile().name(),v.helpers.containsKey(o.getUUID()),true));
        v.helpers.forEach((k,n)->{if(out.size()<200&&out.stream().noneMatch(f->f.id().equals(k)))out.add(new DeskPayloads.Friend(k,n,true,false));});return out;
    }
    static Sites.Said act(ServerLevel l,CoreVillage v,ServerPlayer p,Ask a){
        if(a.seen()!=Ask.ANY&&a.seen()!=now(l,v,a))return new Sites.Said(false,"もう変わっていました。今の様子を見て、もう一度押してください。");
        Sites.Said said=switch(a.what()){
            case DeskPayloads.CALL->call(l,v);
            case DeskPayloads.BUILD->Starter.build(l,v);
            case DeskPayloads.PLACE->p.level()!=l||!p.onGround()?new Sites.Said(false,"地面に立って押してください。"):Sites.place(l,v,p.blockPosition(),p.getDirection(),a.wood(),a.set());
            case DeskPayloads.SET->Sites.set(l,v,a.wood(),a.set());
            case DeskPayloads.PAUSE->Sites.pause(l,v,a.wood());
            case DeskPayloads.REMOVE->Sites.remove(l,v,a.wood());
            case DeskPayloads.ROLE->role(l,v,a);
            case DeskPayloads.HELP->help(l,v,p,a);
            case DeskPayloads.SUIT->kinhaven.work.VillageLife.get(l).suit(v);
            case DeskPayloads.RULES->Planner.rules(l,v,a.set());
            case DeskPayloads.DECIDE->a.set().length!=1?new Sites.Said(false,"知らない命令です。"):Planner.decide(l,v,a.set()[0]);
            case DeskPayloads.ORDER->a.set().length!=1?new Sites.Said(false,"知らない建物です。"):Planner.order(l,v,a.set()[0]);
            case DeskPayloads.FORGET->a.set().length!=1?new Sites.Said(false,"知らない家です。"):kinhaven.build.Blueprints.get(l).forget(l,v,a.set()[0]-kinhaven.build.Blueprints.STYLE);
            case DeskPayloads.BUY->a.set().length!=1?new Sites.Said(false,"知らない品です。"):Planner.buy(l,v,net.minecraft.core.registries.BuiltInRegistries.ITEM.byId(a.set()[0]));
            case DeskPayloads.DIG->Planner.dig(l,v);
            case DeskPayloads.HALL->Halls.here(l,v,p);
            case DeskPayloads.STAGE->Halls.stage(l,v);
            case DeskPayloads.STUDY->a.set().length!=2?new Sites.Said(false,"知らない研究です。"):Halls.begin(l,v,a.set()[0],a.set()[1]==1);
            case DeskPayloads.PAUSE_STUDY->Halls.pause(l,v);
            case DeskPayloads.BETTER->a.set().length!=1?new Sites.Said(false,"知らない建物です。"):Halls.better(l,v,a.set()[0],p.blockPosition());
            case DeskPayloads.CLEAR_AREA->Planner.area(l,v,null,null);
            default->new Sites.Said(false,"知らない命令です。");
        };
        if(said.done()&&(a.what()==DeskPayloads.PLACE||a.what()==DeskPayloads.SET))show(l,v,p,a.wood());if(said.done()&&(a.what()==DeskPayloads.ORDER||a.what()==DeskPayloads.HALL||a.what()==DeskPayloads.BETTER||a.what()==DeskPayloads.DECIDE&&a.set()[0]!=Planner.REFUSE))showPlan(l,v,p);return said;
    }
    private static Sites.Said role(ServerLevel l,CoreVillage v,Ask a){
        var b=WorkState.get(l).board(v.id);var s=b==null?null:b.settler(a.who());if(s==null||a.set().length!=1||a.set()[0]<0||a.set()[0]>=Role.values().length)return new Sites.Said(false,"その人は、もう村にいません。");
        s.role=Role.values()[a.set()[0]];WorkState.get(l).setDirty();return new Sites.Said(true,s.name+"の担当を「"+s.role.label+"」にしました。"+switch(s.role){case ANY->"";case FARMER->"倉庫のクワを使います。";case WOOD->"倉庫の斧を使います。";case MINER->"倉庫のツルハシを使います。";case BUILDER->"許可した建物を建てます。倉庫の斧を使います。";case SMITH->"倉庫の材料で、ほかの人の道具を作ります。";case GUARD->"村と坑道の魔物、襲撃者と戦います。倉庫の剣を使います。";case MASON->"建築に要る石とガラスを、丸石と砂からかまどで焼きます。";case SCHOLAR->"集会所で研究を進めます。";case SHEPHERD->kinhaven.build.Halls.knows(l,v.id,kinhaven.build.Study.SHEPHERD)?"村の近くの羊の毛を刈ります。":"「研究」で「羊飼い」を調べると、羊の毛を刈ります。";});
    }
    private static Sites.Said show(ServerLevel l,CoreVillage v,ServerPlayer p,boolean wood){
        if(Sites.get(l).find(v.id,wood)==null)return new Sites.Said(false,"まだ場所が決まっていません。");LOOKS.put(p.getUUID(),new Look(v.id,wood?1:0,l.getGameTime()+SHOWN));return new Sites.Said(true,SHOWN/20+"秒間、場所の境目が光ります。");
    }
    private static Sites.Said showPlan(ServerLevel l,CoreVillage v,ServerPlayer p){
        var w=Works.get(l).of(v.id);if(w.plan==null&&w.area==null)return new Sites.Said(false,"建てる予定も、決めた範囲もありません。");LOOKS.put(p.getUUID(),new Look(v.id,2,l.getGameTime()+SHOWN));return new Sites.Said(true,SHOWN/20+"秒間、"+(w.plan!=null?"建てる場所":"建ててよい範囲")+"の境目が光ります。");
    }
    private static void outline(ServerLevel l){
        long now=l.getGameTime();LOOKS.values().removeIf(k->k.until<now||k.until>now+SHOWN);
        LOOKS.forEach((id,k)->{
            if(!(l.getPlayerByUUID(id) instanceof ServerPlayer p))return;if(k.kind==2){BlockPos[] o=Planner.outline(l,k.village);if(o!=null)Survey.outline(l,p,o[0],o[1]);return;}
            var s=Sites.get(l).find(k.village,k.kind==1);if(s==null)return;BlockPos[] o=Sites.outline(s);Survey.outline(l,p,o[0],o[1]);
        });
    }

    private static Person person(kinhaven.work.Settler s,kinhaven.work.WorkerBody b,VillageLife life){
        var c=life.comfort(s.id);ItemStack t=b==null?ItemStack.EMPTY:b.tool();boolean none=t.isEmpty();return new Person(s.id,s.role.ordinal(),none?"":net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(t.getItem()).toString(),none||!t.isDamageableItem()?100:100-100*t.getDamageValue()/t.getMaxDamage(),s.name,life.doing(s.id),s.farming,(int)Math.round(s.fullness),b!=null&&b.child(),b==null||b.race()==null?-1:b.race().ordinal(),(c.wide()?1:0)|(c.light()?2:0)|(c.nice()?4:0),life.treated(s),life.vigor(s,s.role));
    }
    static State state(ServerLevel l,CoreVillage v,ServerPlayer p,boolean open,boolean done,String said){
        if(v==null)return new State(-1,false,"",0,0,0,0,false,0,List.of(),List.of(),List.of(),List.of(),Growth.NONE,DeskPayloads.Hall.NONE,List.of(),List.of(),open,done,said);
        Warehouses.get(l).refresh(v);VillageLife life=VillageLife.get(l);var board=WorkState.get(l).board(v.id);List<Person> people=new ArrayList<>();
        if(board!=null)for(var s:board.settlers()){var b=life.body(s.id);if(people.size()<100)people.add(person(s,b,life));}
        List<Stock> stock=v.stock().entrySet().stream().sorted(Map.Entry.<String,Long>comparingByValue().reversed()).limit(24).map(e->new Stock(e.getKey(),(int)Math.min(Integer.MAX_VALUE,e.getValue()))).toList();
        List<Place> places=new ArrayList<>();for(boolean wood:new boolean[]{false,true}){var s=Sites.get(l).find(v.id,wood);if(s!=null)places.add(new Place(wood,s.at.getX(),s.at.getY(),s.at.getZ(),s.chosen(),s.wx(),s.wz(),s.paused,s.finished,s.begun(),life.progress(v,s)));}
        List<Remote> remotes=EconomyState.get(l).villages.stream().filter(x->!x.physical).map(x->new Remote(x.id,x.x,x.z,(int)Math.hypot(x.x-(double)v.core.getX(),x.z-(double)v.core.getZ()))).sorted(Comparator.comparingInt(Remote::far)).limit(8).toList();
        List<String> lines=new ArrayList<>(CoreContent.details.apply(l,v));if(lines.size()>60)lines=lines.subList(0,60);
        return new State(v.id,mayChange(v,p),v.ownerName,v.coming,Planner.limit(l,v.id),(int)Settlers.freeBeds(l,v),life.meals(v),Settlers.empty(l,v),Starter.ALL&~v.built,people,stock,places,remotes,Planner.growth(l,v),Halls.state(l,v,p),friends(l,v,p),lines,open,done,said);
    }
}
