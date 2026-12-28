package kinhaven.street;

import kinhaven.Tr;
import kinhaven.build.PlanItem;
import kinhaven.core.CoreContent;
import kinhaven.room.RoomContent;
import kinhaven.survey.Survey;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.creativetab.v1.FabricCreativeModeTab;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.sounds.BlockSoundSet;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Things which stand in the streets of a village, and what counts as decoration. Their files are made by {@code tools/make-blocks.py}. */
public final class StreetContent {
    private StreetContent(){}
    private static Identifier id(String path){return Identifier.fromNamespaceAndPath("kinhaven",path);}
    /** One block which looks at whoever put it there. */
    static class Decor extends HorizontalDirectionalBlock {
        private final Map<Direction,VoxelShape> shapes=new EnumMap<>(Direction.class);
        /** The boxes are those of the block which looks north, in sixteenths. */
        Decor(Properties p,double[]... boxes){
            super(p);registerDefaultState(stateDefinition.any().setValue(FACING,Direction.NORTH));
            for(Direction d:Direction.Plane.HORIZONTAL){VoxelShape s=Shapes.empty();for(double[] b:boxes)s=Shapes.or(s,turned(b,d));shapes.put(d,s);}
        }
        private static VoxelShape turned(double[] b,Direction d){
            double x0=b[0],z0=b[2],x1=b[3],z1=b[5];return switch(d){case EAST->Block.box(16-z1,b[1],x0,16-z0,b[4],x1);case SOUTH->Block.box(16-x1,b[1],16-z1,16-x0,b[4],16-z0);case WEST->Block.box(z0,b[1],16-x1,z1,b[4],16-x0);default->Block.box(x0,b[1],z0,x1,b[4],z1);};
        }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){b.add(FACING);}
        @Override public BlockState getStateForPlacement(BlockPlaceContext c){return defaultBlockState().setValue(FACING,c.getHorizontalDirection().getOpposite());}
        @Override protected VoxelShape getShape(BlockState s,BlockGetter l,BlockPos p,CollisionContext c){return shapes.get(s.getValue(FACING));}
        /** Nobody tries to walk through it. */
        @Override protected boolean isPathfindable(BlockState s,PathComputationType t){return false;}
    }
    public static final List<Block> ALL=new ArrayList<>();
    private static BlockBehaviour.Properties like(String id,ResourceKey<BlockSoundSet> sound){return BlockBehaviour.Properties.of().setId(ResourceKey.create(Registries.BLOCK,id(id))).strength(1.5F,3).sound(sound).noOcclusion();}
    private static <T extends Block> T add(String id,T b){
        Registry.register(BuiltInRegistries.BLOCK,id(id),b);Registry.register(BuiltInRegistries.ITEM,id(id),new BlockItem(b,new Item.Properties().setId(ResourceKey.create(Registries.ITEM,id(id))).useBlockDescriptionPrefix()));ALL.add(b);return b;
    }
    private static double[] b(double... all){return all;}
    public static final TradeSignBlock SIGN=add("trade_sign",new TradeSignBlock(like("trade_sign",BlockSoundSets.WOOD),b(7,0,8,9,16,10),b(0,3,5.5,16,15.5,8.5)));
    public static final Block COUNTER=add("market_counter",new Decor(like("market_counter",BlockSoundSets.WOOD),b(0,0,.5,16,15,16),b(1.5,15,4,14.5,19,11))),
        AWNING=add("awning",new Decor(like("awning",BlockSoundSets.WOOL),b(0,8,0,16,10,4),b(0,10,4,16,12,8),b(0,12,8,16,14,12),b(0,14,12,16,16,16))),
        LAMP=add("street_lamp",new Decor(like("street_lamp",BlockSoundSets.WOOD).lightLevel(s->15),b(6.5,0,6.5,9.5,4,9.5),b(4,4,4,12,14,12))),
        CRATE=add("crate",new Decor(like("crate",BlockSoundSets.WOOD),b(1,0,1,15,10,15))),
        SACKS=add("sacks",new Decor(like("sacks",BlockSoundSets.WOOL),b(1,0,3,8,11,10),b(8,0,5.5,15.5,7,13))),
        SIGNPOST=add("signpost",new Decor(like("signpost",BlockSoundSets.WOOD),b(6.5,0,6.5,9.5,16,9.5),b(1,6,6,15,13.5,10))),
        PLANTER=add("planter",new Decor(like("planter",BlockSoundSets.WOOD),b(0,0,4,16,7,12)));

    // ---- decoration ----
    private static TagKey<Block> tag(String s){return TagKey.create(Registries.BLOCK,id("decor_"+s));}
    /** Data packs can add blocks to these. */
    public static final List<TagKey<Block>> DECOR=List.of(tag("light"),tag("furniture"),tag("art"));
    private static final List<String> WORDS=List.of(Tr.of("村の飾り: 明かり"),Tr.of("村の飾り: 家具"),Tr.of("村の飾り: 彩り"));
    /** Which of these lists it is on, or -1. */
    public static int decor(BlockState s){for(int i=0;i<DECOR.size();i++)if(s.is(DECOR.get(i)))return i;return -1;}
    /** Under the name of an item, or null. */
    public static String about(ItemStack s){if(!(s.getItem() instanceof BlockItem i))return null;int k=decor(i.getBlock().defaultBlockState());return k<0?null:WORDS.get(k);}

    /** Everything of this mod in one place, and some of the things of the game which make a village nicer. */
    public static void init(){
        Registry.register(BuiltInRegistries.CREATIVE_MODE_TAB,id("kinhaven"),FabricCreativeModeTab.builder().title(Component.literal("Kinhaven")).icon(()->new ItemStack(CoreContent.CORE_ITEM)).displayItems((c,o)->{
            o.accept(CoreContent.CORE_ITEM);o.accept(CoreContent.TAG);o.accept(Survey.ROPE);o.accept(RoomContent.PLAN);PlanItem.ALL.forEach(o::accept);ALL.forEach(o::accept);
            for(Item i:List.of(Items.LANTERN,Items.CANDLE,Items.CAMPFIRE,Items.BOOKSHELF,Items.LECTERN,Items.BARREL,Items.FLOWER_POT,Items.DECORATED_POT))o.accept(i);
        }).build());
    }
}
