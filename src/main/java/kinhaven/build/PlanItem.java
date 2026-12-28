package kinhaven.build;

import kinhaven.Tr;
import kinhaven.survey.Survey;
import kinhaven.work.Sites;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;

/** A blueprint. Used on the ground it is where the building will stand; the one of the large hall makes the hall larger. */
public final class PlanItem extends Item {
    public static final PlanItem HALL=make("hall_plan","hall",Tr.of("集会所"),null),GREAT=make("great_hall_plan","hall",Tr.of("集会所"),null),CART=make("cart_shed_plan","cart_shed",Tr.of("荷車置き場"),kinhaven.trade.Ride.CART),DOCK=make("dock_plan","dock",Tr.of("桟橋"),kinhaven.trade.Ride.SHIP),TOWER=make("sky_tower_plan","sky_tower",Tr.of("発着塔"),kinhaven.trade.Ride.AIRSHIP),WATCH=make("watch_tower_plan","watch_tower",Tr.of("見張り台"),null),
        /* A ship or an airship more, without a building. */MOORING=make("mooring_plan","mooring",Tr.of("係留杭"),kinhaven.trade.Ride.SHIP),PAD=make("air_pad_plan","air_pad",Tr.of("発着マーカー"),kinhaven.trade.Ride.AIRSHIP),MARKET=make("trade_post_plan","trade_post",Tr.of("交易所"),null);
    public static final java.util.List<PlanItem> ALL=java.util.List.of(HALL,GREAT,CART,DOCK,TOWER,WATCH,MOORING,PAD,MARKET);
    public final String design,what;/** What leaves from there, or null. */ public final kinhaven.trade.Ride ride;/** What has to be known first, and under which name the building is kept. Null and nothing for halls. */ public final Study study;public final String mark;
    private PlanItem(Properties p,String design,String what,kinhaven.trade.Ride ride){super(p);this.design=design;this.what=what;this.ride=ride;boolean watch=design.equals("watch_tower");study=ride!=null?ride.study:watch?Study.WATCH:null;mark=ride!=null?ride.name():watch?Halls.WATCH:"";}
    boolean hall(){return design.equals("hall");}
    /** Stands in the water. */
    boolean sea(){return ride==kinhaven.trade.Ride.SHIP;}
    private static PlanItem make(String id,String design,String what,kinhaven.trade.Ride ride){Identifier i=Identifier.fromNamespaceAndPath("kinhaven",id);return Registry.register(BuiltInRegistries.ITEM,i,new PlanItem(new Properties().setId(ResourceKey.create(Registries.ITEM,i)).stacksTo(16),design,what,ride));}
    public static void init(){
        Halls.init();
        CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.FUNCTIONAL_BLOCKS).register(o->{ALL.forEach(o::accept);});
        ServerTickEvents.END_LEVEL_TICK.register(l->{if(l.dimension()==Level.OVERWORLD&&l.getGameTime()%8==0)for(ServerPlayer p:l.players()){PlanItem i=p.getMainHandItem().getItem() instanceof PlanItem x?x:p.getOffhandItem().getItem() instanceof PlanItem x?x:null;if(i!=null&&i!=GREAT&&!net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.canSend(p,PlotPayloads.View.TYPE)&&p.pick(24,1,i.sea()) instanceof BlockHitResult h&&!l.getBlockState(h.getBlockPos()).isAir()){BlockPos at=h.getBlockPos();if(i.sea()){if(l.getGameTime()%16==0&&Halls.shore(l,at,14,i.design) instanceof Halls.Shore s)Survey.outline(l,p,s.corner(),s.corner().offset(s.design().w-1,0,s.design().d-1));continue;}Design d=Design.get(l,i.design);Survey.outline(l,p,at.offset(-d.w/2,0,-d.d/2),at.offset(-d.w/2+d.w-1,0,-d.d/2+d.d-1));}}});
    }
    @Override public InteractionResult useOn(UseOnContext c){return c.getLevel() instanceof ServerLevel l&&c.getPlayer() instanceof ServerPlayer p?use(l,p,c.getClickedPos(),c.getItemInHand()):InteractionResult.SUCCESS;}
    /** A dock is pointed at from the shore: water does not count as ground, and may be some way off. */
    @Override public InteractionResult use(Level level,net.minecraft.world.entity.player.Player player,net.minecraft.world.InteractionHand hand){
        if(!sea()||!(player.pick(24,1,true) instanceof BlockHitResult h)||level.getBlockState(h.getBlockPos()).isAir())return InteractionResult.PASS;return level instanceof ServerLevel l&&player instanceof ServerPlayer p?use(l,p,h.getBlockPos(),player.getItemInHand(hand)):InteractionResult.SUCCESS;
    }
    private InteractionResult use(ServerLevel l,ServerPlayer p,BlockPos at,net.minecraft.world.item.ItemStack held){
        var said=Halls.place(l,p,at,this);if(said.done()&&!p.hasInfiniteMaterials())held.shrink(1);p.sendSystemMessage(Tr.text(said.text()));return InteractionResult.SUCCESS;
    }
}
