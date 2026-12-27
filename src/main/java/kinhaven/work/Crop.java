package kinhaven.work;

import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockState;

/** The plants residents harvest and replant. */
enum Crop {
    WHEAT(Blocks.WHEAT,Items.WHEAT,Items.WHEAT_SEEDS,1),
    CARROT(Blocks.CARROTS,Items.CARROT,Items.CARROT,4),
    POTATO(Blocks.POTATOES,Items.POTATO,Items.POTATO,4),
    BEETROOT(Blocks.BEETROOTS,Items.BEETROOT,Items.BEETROOT_SEEDS,1);
    final CropBlock block;final Item fruit,seed;
    /** The most fruit one plant leaves after replanting. */
    final int most;
    Crop(Block block,Item fruit,Item seed,int most){this.block=(CropBlock)block;this.fruit=fruit;this.seed=seed;this.most=most;}
    /** Whether the seed is something else than the fruit. */
    boolean seeds(){return seed!=fruit;}
    static Crop of(BlockState s){for(Crop c:values())if(s.is(c.block))return c;return null;}
    static boolean isRipe(BlockState s){Crop c=of(s);return c!=null&&c.block.isMaxAge(s);}
}
