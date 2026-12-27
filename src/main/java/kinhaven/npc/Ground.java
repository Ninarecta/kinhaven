package kinhaven.npc;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;

/** The land around a place, looked at once. Where anything stands which nature has not made, and close to it, nothing is ever built. */
final class Ground {
    static final byte LAND=0,WATER=1,TAKEN=2;
    /** Somebody has spent so many ticks in this part of the world that it is a home. */
    private static final long HOME=36000;
    final int x0,z0,n;/** Highest block of the ground, or the water; and the bed below the water. */ final int[] top,bed;final byte[] kind;final boolean[] trunk;final BlockState[] skin;/** Above the trees. */ final int[] over;
    Ground(int cx,int cz,int r){x0=cx-r;z0=cz-r;n=2*r+1;top=new int[n*n];bed=new int[n*n];over=new int[n*n];kind=new byte[n*n];trunk=new boolean[n*n];skin=new BlockState[n*n];}
    int at(int x,int z){return (x-x0)*n+z-z0;}
    boolean in(int x,int z){return x>=x0&&z>=z0&&x<x0+n&&z<z0+n;}
    boolean loaded(ServerLevel l){for(int x=x0>>4;x<=x0+n-1>>4;x++)for(int z=z0>>4;z<=z0+n-1>>4;z++)if(l.getChunkSource().getChunkNow(x,z)==null)return false;return true;}

    private static final Set<Block> SOIL=new HashSet<>(),PLANT=new HashSet<>();
    static{
        for(String s:"grass_block dirt coarse_dirt podzol mycelium rooted_dirt mud muddy_mangrove_roots clay gravel sand red_sand sandstone red_sandstone stone granite diorite andesite deepslate tuff calcite dripstone_block snow_block powder_snow ice packed_ice blue_ice moss_block pale_moss_block smooth_basalt basalt magma_block obsidian sulfur cinnabar suspicious_sand suspicious_gravel terracotta white_terracotta orange_terracotta yellow_terracotta brown_terracotta red_terracotta light_gray_terracotta amethyst_block budding_amethyst mossy_cobblestone".split(" "))SOIL.add(Palette.block(s));
        for(String s:"short_grass tall_grass fern large_fern bush dead_bush short_dry_grass tall_dry_grass firefly_bush red_shrub leaf_litter snow vine glow_lichen sugar_cane cactus cactus_flower bamboo bamboo_sapling lily_pad seagrass tall_seagrass kelp kelp_plant sweet_berry_bush pink_petals wildflowers moss_carpet pale_moss_carpet pale_hanging_moss hanging_roots mangrove_roots mangrove_propagule azalea flowering_azalea brown_mushroom red_mushroom brown_mushroom_block red_mushroom_block mushroom_stem bee_nest cocoa creaking_heart shelf_mushroom lilac rose_bush peony sunflower pumpkin melon big_dripleaf big_dripleaf_stem small_dripleaf spore_blossom resin_clump icicle pointed_dripstone sulfur_spike sea_pickle closed_eyeblossom open_eyeblossom".split(" "))PLANT.add(Palette.block(s));
    }
    static boolean soil(BlockState s){return SOIL.contains(s.getBlock())||s.is(BlockTags.BASE_STONE_OVERWORLD)||s.is(BlockTags.ORES);}
    static boolean plant(BlockState s){return PLANT.contains(s.getBlock())||s.is(BlockTags.LEAVES)&&!(s.hasProperty(LeavesBlock.PERSISTENT)&&s.getValue(LeavesBlock.PERSISTENT))||s.is(BlockTags.SMALL_FLOWERS)||s.is(BlockTags.SAPLINGS)||s.is(BlockTags.OVERWORLD_NATURAL_LOGS)||s.is(BlockTags.CORALS)||s.is(BlockTags.CORAL_PLANTS)||s.is(BlockTags.WALL_CORALS);}
    /** What may be replaced: nature, air and water. */
    static boolean wild(BlockState s){return s.isAir()||s.is(Blocks.WATER)||s.is(Blocks.BUBBLE_COLUMN)||soil(s)||plant(s);}

    /** Looks at one row; a whole village at once would take too long for one tick. */
    void look(ServerLevel l,int ix){
        BlockPos.MutableBlockPos p=new BlockPos.MutableBlockPos();
        for(int iz=0;iz<n;iz++){
            int x=x0+ix,z=z0+iz,i=ix*n+iz;LevelChunk c=l.getChunkSource().getChunkNow(x>>4,z>>4);if(c==null||c.getInhabitedTime()>HOME){kind[i]=TAKEN;continue;}
            int y=c.getHeight(Heightmap.Types.WORLD_SURFACE,x&15,z&15);over[i]=y;boolean log=false,leaves=false;BlockState s=c.getBlockState(p.set(x,y,z));
            while(y>l.getMinY()+8&&(s.isAir()||plant(s))&&!s.getFluidState().is(FluidTags.WATER)){log|=s.is(BlockTags.LOGS);leaves|=s.is(BlockTags.LEAVES)||s.is(Blocks.BROWN_MUSHROOM_BLOCK)||s.is(Blocks.RED_MUSHROOM_BLOCK);s=c.getBlockState(p.set(x,--y,z));}
            top[i]=bed[i]=y;trunk[i]=log;skin[i]=s;
            if(s.getFluidState().is(FluidTags.WATER)){int b=y;while(b>y-40&&(s.getFluidState().is(FluidTags.WATER)))s=c.getBlockState(p.set(x,--b,z));bed[i]=b;kind[i]=wild(s)?WATER:TAKEN;}
            else if(!soil(s)||y>l.getSeaLevel()+150)kind[i]=TAKEN;
            if(leaves)over[i]=-Math.abs(over[i])-10000;
        }
    }
    /** After all rows: takes out posts without a crown, and everything close to what people have made. */
    void finish(ServerLevel l){
        boolean[] crown=new boolean[n*n];for(int i=0;i<n*n;i++)if(over[i]<=-10000){crown[i]=true;over[i]=-over[i]-10000;}
        for(int x=0;x<n;x++)for(int z=0;z<n;z++)if(trunk[x*n+z]){boolean tree=false;for(int a=Math.max(0,x-2);a<=Math.min(n-1,x+2)&&!tree;a++)for(int b=Math.max(0,z-2);b<=Math.min(n-1,z+2);b++)if(crown[a*n+b]){tree=true;break;}if(!tree)kind[x*n+z]=TAKEN;}
        for(int x=x0>>4;x<=x0+n-1>>4;x++)for(int z=z0>>4;z<=z0+n-1>>4;z++){LevelChunk c=l.getChunkSource().getChunkNow(x,z);if(c!=null)for(BlockPos p:c.getBlockEntitiesPos())if(in(p.getX(),p.getZ())&&p.getY()>=bed[at(p.getX(),p.getZ())]-4&&!c.getBlockState(p).is(Blocks.BEE_NEST)&&!c.getBlockState(p).is(Blocks.CREAKING_HEART))kind[at(p.getX(),p.getZ())]=TAKEN;}
        byte[] old=kind.clone();for(int x=0;x<n;x++)for(int z=0;z<n;z++)if(old[x*n+z]==TAKEN)for(int a=Math.max(0,x-3);a<=Math.min(n-1,x+3);a++)for(int b=Math.max(0,z-3);b<=Math.min(n-1,z+3);b++)kind[a*n+b]=TAKEN;
    }
    /** All logs of a tree and the leaves around them; empty when it is none. */
    static List<BlockPos> tree(ServerLevel l,BlockPos from){
        List<BlockPos> logs=new ArrayList<>();Set<BlockPos> seen=new HashSet<>();ArrayDeque<BlockPos> next=new ArrayDeque<>();
        for(int y=0;y<24&&next.isEmpty();y++)if(l.getBlockState(from.above(y)).is(BlockTags.OVERWORLD_NATURAL_LOGS)){next.add(from.above(y));seen.add(from.above(y));}
        while(!next.isEmpty()&&logs.size()<220){BlockPos p=next.poll();logs.add(p);for(BlockPos q:BlockPos.betweenClosed(p.offset(-1,-1,-1),p.offset(1,1,1)))if(l.hasChunkAt(q)&&!seen.contains(q)&&l.getBlockState(q).is(BlockTags.OVERWORLD_NATURAL_LOGS)&&Math.abs(q.getX()-from.getX())<9&&Math.abs(q.getZ()-from.getZ())<9){BlockPos k=q.immutable();seen.add(k);next.add(k);}}
        Set<BlockPos> all=new HashSet<>();boolean crown=false;
        for(BlockPos p:logs)for(BlockPos q:BlockPos.betweenClosed(p.offset(-2,-1,-2),p.offset(2,2,2)))if(l.hasChunkAt(q)){BlockState s=l.getBlockState(q);if((s.is(BlockTags.LEAVES)||s.is(Blocks.VINE)||s.is(Blocks.SNOW)||s.is(Blocks.COCOA)||s.is(Blocks.BEE_NEST)||s.is(Palette.block("pale_hanging_moss")))&&plant(s)){all.add(q.immutable());crown|=s.is(BlockTags.LEAVES);}}
        // Vines which hang from what goes.
        for(BlockPos p:List.copyOf(all))for(BlockPos q:List.of(p.north(),p.south(),p.east(),p.west(),p.below()))for(BlockPos v=q;l.hasChunkAt(v)&&(l.getBlockState(v).is(Blocks.VINE)||l.getBlockState(v).is(Palette.block("pale_hanging_moss")));v=v.below())if(!all.add(v))break;
        if(!crown)return List.of();all.addAll(logs);return new ArrayList<>(all);
    }
    static String key(net.minecraft.world.item.Item i){return BuiltInRegistries.ITEM.getKey(i).getPath();}
    static String name(Block b){return BuiltInRegistries.BLOCK.getKey(b).getPath();}
}
