package kinhaven.work;

import java.util.List;
import java.util.Map;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Tools which a resident can make, the best first. Raw metal is smelted on the way, for which there has to be a furnace and one coal. Those of diamond need what was found out in the hall. */
record Smithy(Role role,Item tool,Item head,int heads,boolean fire){
    static final List<Smithy> ALL=List.of(
        new Smithy(Role.GUARD,Items.DIAMOND_SWORD,Items.DIAMOND,2,false),new Smithy(Role.WOOD,Items.DIAMOND_AXE,Items.DIAMOND,3,false),new Smithy(Role.MINER,Items.DIAMOND_PICKAXE,Items.DIAMOND,3,false),new Smithy(Role.FARMER,Items.DIAMOND_HOE,Items.DIAMOND,2,false),
        new Smithy(Role.GUARD,Items.IRON_SWORD,Items.RAW_IRON,2,true),new Smithy(Role.WOOD,Items.IRON_AXE,Items.RAW_IRON,3,true),new Smithy(Role.MINER,Items.IRON_PICKAXE,Items.RAW_IRON,3,true),new Smithy(Role.FARMER,Items.IRON_HOE,Items.RAW_IRON,2,true),
        new Smithy(Role.GUARD,Items.COPPER_SWORD,Items.RAW_COPPER,2,true),new Smithy(Role.WOOD,Items.COPPER_AXE,Items.RAW_COPPER,3,true),new Smithy(Role.MINER,Items.COPPER_PICKAXE,Items.RAW_COPPER,3,true),new Smithy(Role.FARMER,Items.COPPER_HOE,Items.RAW_COPPER,2,true),
        new Smithy(Role.GUARD,Items.STONE_SWORD,Items.COBBLESTONE,2,false),new Smithy(Role.WOOD,Items.STONE_AXE,Items.COBBLESTONE,3,false),new Smithy(Role.MINER,Items.STONE_PICKAXE,Items.COBBLESTONE,3,false),new Smithy(Role.FARMER,Items.STONE_HOE,Items.COBBLESTONE,2,false),
        new Smithy(Role.GUARD,Items.WOODEN_SWORD,null,0,false),new Smithy(Role.WOOD,Items.WOODEN_AXE,null,0,false),new Smithy(Role.MINER,Items.WOODEN_PICKAXE,null,0,false),new Smithy(Role.FARMER,Items.WOODEN_HOE,null,0,false));
    static Smithy of(String key){for(Smithy s:ALL)if(Goods.key(s.tool).equals(key))return s;return null;}
    double speed(){return role.speed(new ItemStack(tool));}
    /** Carpenters use axes as well. */
    boolean serves(Role r){return r==role||role==Role.WOOD&&r==Role.BUILDER;}
    /** One log makes the handle, and with wooden tools the head too. */
    Map<Item,Integer> goods(Item log){Map<Item,Integer> m=Goods.map();m.put(log,1);if(head!=null)m.put(head,heads);if(fire)m.put(Items.COAL,1);return m;}
}
