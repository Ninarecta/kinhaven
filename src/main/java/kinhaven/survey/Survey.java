package kinhaven.survey;

import kinhaven.build.Blueprints;
import kinhaven.build.Planner;
import kinhaven.core.CoreVillage;
import kinhaven.core.CoreVillages;
import kinhaven.survey.SurveyPayloads.Offer;
import kinhaven.survey.SurveyPayloads.Pick;
import kinhaven.work.Sites;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

/** The measuring rope: from corner to corner around a place where residents shall work. */
public final class Survey {
    private Survey(){}
    private static final Identifier ID=Identifier.fromNamespaceAndPath("kinhaven","measuring_rope");
    public static final Item ROPE=Registry.register(BuiltInRegistries.ITEM,ID,new Rope(new Item.Properties().setId(ResourceKey.create(Registries.ITEM,ID)).stacksTo(1)));
    /** Holding the button down clicks again and again: those are no second corner. */
    private static final int PAUSE=6;private static final double LOOK=48;
    private static final class Marks {BlockPos a,b;long at;}
    private static final Map<UUID,Marks> MARKS=new HashMap<>();
    public static void init(){
        PayloadTypeRegistry.serverboundPlay().register(Pick.TYPE,Pick.CODEC);PayloadTypeRegistry.clientboundPlay().register(Offer.TYPE,Offer.CODEC);
        CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.FUNCTIONAL_BLOCKS).register(o->o.accept(ROPE));
        ServerPlayNetworking.registerGlobalReceiver(Pick.TYPE,(k,c)->{Offer o=pick(c.player(),k);if(o!=null)send(c.player(),o);});
        ServerPlayConnectionEvents.DISCONNECT.register((h,s)->MARKS.remove(h.player.getUUID()));ServerLifecycleEvents.SERVER_STOPPED.register(s->MARKS.clear());
        ServerTickEvents.END_LEVEL_TICK.register(l->{if(l.dimension()==Level.OVERWORLD&&l.getGameTime()%8==0)for(ServerPlayer p:l.players())if(p.isHolding(ROPE))draw(l,p);});
    }
    private static final class Rope extends Item {
        Rope(Properties p){super(p);}
        @Override public InteractionResult useOn(UseOnContext c){if(c.getLevel() instanceof ServerLevel l&&c.getPlayer() instanceof ServerPlayer p){if(c.isSecondaryUseActive())forget(p);else click(l,p,c.getClickedPos());}return InteractionResult.SUCCESS;}
        @Override public InteractionResult use(Level l,Player p,InteractionHand hand){if(!p.isSecondaryUseActive())return InteractionResult.PASS;if(p instanceof ServerPlayer s)forget(s);return InteractionResult.SUCCESS;}
    }
    private static void say(ServerPlayer p,String s){p.sendOverlayMessage(Component.literal(s));}
    private static void forget(ServerPlayer p){MARKS.remove(p.getUUID());say(p,"角の選択をやめました。");}
    /** The village whose place this is and which this player may change; says why not. */
    private static CoreVillage village(ServerLevel l,ServerPlayer p,BlockPos at){
        CoreVillage v=l.dimension()==Level.OVERWORLD?Sites.village(l,at):null;
        if(v==null)say(p,"村コアの範囲か、そこから"+Sites.MARGIN+"ブロックまでの場所で使ってください。");else if(!v.may(p.getUUID())&&!p.canUseGameMasterBlocks()){say(p,"この村の所有者ではないため変更できません。");return null;}return v;
    }
    private static void click(ServerLevel l,ServerPlayer p,BlockPos at){
        Marks m=MARKS.computeIfAbsent(p.getUUID(),k->new Marks());long now=l.getGameTime(),since=now-m.at;m.at=now;if(since>=0&&since<=PAUSE)return;
        CoreVillage v=village(l,p,at);if(v==null)return;
        if(m.a==null||m.b!=null||Sites.village(l,m.a)!=v){m.a=at.immutable();m.b=null;say(p,"1つ目の角を決めました。反対側の角を右クリックしてください (しゃがんで右クリックでやめる)。");return;}
        int wx=Math.abs(at.getX()-m.a.getX())+1,wz=Math.abs(at.getZ()-m.a.getZ())+1;
        if(Math.min(wx,wz)<Sites.WOOD_NARROW||Math.max(wx,wz)>Sites.MINE_SIDE){say(p,wx+"×"+wz+" は"+(Math.max(wx,wz)>Sites.MINE_SIDE?"広すぎます。どちらの辺も"+Sites.MINE_SIDE+"ブロックまでです。":"狭すぎます。斜め向かいの角を選んでください。"));return;}
        m.b=at.immutable();say(p,wx+"×"+wz+" の範囲を選びました。");send(p,offer(l,v,m,first(l,v,m,false),first(l,v,m,true),true,false,""));
    }
    /** Settings of the site in use, or the usual ones, as far as they suit the area. */
    private static int[] first(ServerLevel l,CoreVillage v,Marks m,boolean wood){
        var s=Sites.get(l).find(v.id,wood);int[] set=s!=null?s.chosen():new int[]{wood?0:Sites.TUNNEL,wood?0:48,wood?Sites.LOGS:Sites.STONES,0};if(!wood&&set[0]==Sites.TUNNEL)return set;set[0]=0;
        int most=Sites.deepest(Math.abs(m.a.getX()-m.b.getX())+1,Math.abs(m.a.getZ()-m.b.getZ())+1);if(!wood&&set[1]>most)set[1]=Sites.DEPTHS.stream().filter(d->d<=most).max(Integer::compare).orElse(Sites.DEPTHS.getFirst());return set;
    }
    private static String cut(String s){return s==null?"":s.length()>250?s.substring(0,250):s;}
    /** What a house there would be, in words. */
    private static String house(ServerLevel l,Blueprints.Found f){return f.why().isEmpty()?Planner.about(Blueprints.sketch(f))+f.note():"";}
    private static String wide(String s){return s.length()>500?s.substring(0,500):s;}
    private static Offer offer(ServerLevel l,CoreVillage v,Marks m,int[] pit,int[] wood,boolean open,boolean over,String answer){
        Sites.Plan n=Sites.plan(l,v,m.a,m.b,pit);var x=Sites.get(l).find(v.id,false);var y=Sites.get(l).find(v.id,true);var f=Blueprints.read(l,v,m.a,m.b);
        return new Offer(n.wx(),n.wz(),n.trees(),cut(n.pit()),cut(n.wood()),cut(Planner.small(l,n.wx(),n.wz())),wide(f.why()),wide(house(l,f)),pit,wood,x!=null&&!x.finished,y!=null,open,over,cut(answer));
    }
    private static void send(ServerPlayer p,Offer o){if(ServerPlayNetworking.canSend(p,Offer.TYPE))ServerPlayNetworking.send(p,o);}
    /** What the player wants. Null when there is nothing to answer. */
    public static Offer pick(ServerPlayer p,Pick k){
        Marks m=MARKS.get(p.getUUID());if(m==null||m.b==null)return null;if(k.what()==SurveyPayloads.CANCEL){MARKS.remove(p.getUUID());return null;}
        ServerLevel l=p.level().getServer().overworld();if(k.set().length!=4||p.level()!=l)return null;CoreVillage v=village(l,p,m.a);if(v==null||Sites.village(l,m.b)!=v)return null;
        int[] pit=k.wood()?first(l,v,m,false):k.set(),wood=k.wood()?k.set():first(l,v,m,true);
        if(k.what()!=SurveyPayloads.BEGIN&&k.what()!=SurveyPayloads.AREA&&k.what()!=SurveyPayloads.HOUSE)return offer(l,v,m,pit,wood,false,false,"");
        Sites.Said said=k.what()==SurveyPayloads.HOUSE?Blueprints.keep(l,v,m.a,m.b,k.name()):k.what()==SurveyPayloads.AREA?Planner.area(l,v,m.a,m.b):Sites.mark(l,v,m.a,m.b,k.wood(),k.set());if(!said.done())return offer(l,v,m,pit,wood,false,false,said.text());
        MARKS.remove(p.getUUID());p.sendSystemMessage(Component.literal(said.text()));return new Offer(0,0,0,"","","","","",pit,wood,true,true,false,true,said.text());
    }
    /** From the first corner to where the player looks; or else the places which there are already. */
    private static void draw(ServerLevel l,ServerPlayer p){
        Marks m=MARKS.get(p.getUUID());
        if(m!=null&&m.a!=null){
            BlockPos b=m.b;if(b==null&&p.pick(LOOK,1,false) instanceof BlockHitResult h&&h.getType()==HitResult.Type.BLOCK)b=h.getBlockPos();if(b==null)b=m.a;
            int wx=Math.abs(b.getX()-m.a.getX())+1,wz=Math.abs(b.getZ()-m.a.getZ())+1;if(m.b==null&&l.getGameTime()-m.at>40)say(p,wx+"×"+wz);if(Math.max(wx,wz)<=Sites.MINE_SIDE)outline(l,p,m.a,b);else outline(l,p,m.a,m.a);return;
        }
        CoreVillage v=Sites.village(l,p.blockPosition());if(v!=null)for(var s:Sites.get(l).of(v.id)){BlockPos[] o=Sites.outline(s);outline(l,p,o[0],o[1]);}
    }
    /** Sparks along the edge, on the ground, for this player alone. */
    public static void outline(ServerLevel l,ServerPlayer p,BlockPos a,BlockPos b){
        int x0=Math.min(a.getX(),b.getX()),z0=Math.min(a.getZ(),b.getZ()),x1=Math.max(a.getX(),b.getX())+1,z1=Math.max(a.getZ(),b.getZ())+1;
        for(int i=0;i<=x1-x0;i++){spark(l,p,x0+i,z0);spark(l,p,x0+i,z1);}for(int i=1;i<z1-z0;i++){spark(l,p,x0,z0+i);spark(l,p,x1,z0+i);}
    }
    private static void spark(ServerLevel l,ServerPlayer p,int x,int z){if(l.getChunkSource().getChunkNow(x>>4,z>>4)!=null)l.sendParticles(p,ParticleTypes.HAPPY_VILLAGER,true,false,x,l.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,x,z)+.3,z,1,0,0,0,0);}
}
