package kinhaven.work;

import kinhaven.Tr;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

/** What a resident does first, and the tool for it. Everybody still helps elsewhere when there is nothing to do. */
public enum Role {
    ANY(Tr.of("おまかせ"),null,null),FARMER(Tr.of("農民"),ItemTags.HOES,Blocks.HAY_BLOCK),WOOD(Tr.of("木こり"),ItemTags.AXES,Blocks.OAK_LOG),MINER(Tr.of("鉱夫"),ItemTags.PICKAXES,Blocks.STONE),BUILDER(Tr.of("大工"),ItemTags.AXES,Blocks.OAK_PLANKS),/** Makes tools for the others and needs none. */ SMITH(Tr.of("道具職人"),null,null),/** Goes for monsters in the village and in the mine. */ GUARD(Tr.of("衛兵"),ItemTags.SWORDS,null),/** Burns stone and glass for buildings, and needs no tool. */ MASON(Tr.of("石工"),null,null),/** Finds something out in the hall. */ SCHOLAR(Tr.of("学者"),null,null),/** Shears sheep, once the village knows how. */ SHEPHERD(Tr.of("羊飼い"),null,null);
    public final String label;final TagKey<Item> tools;private final Block sample;
    Role(String label,TagKey<Item> tools,Block sample){this.label=label;this.tools=tools;this.sample=sample;}
    static Role of(Job.Kind k){return switch(k){case HARVEST->FARMER;case FELL->WOOD;case MINE->MINER;case BUILD->BUILDER;case CRAFT,MAKE->SMITH;default->ANY;};}
    /** Zero for what is no tool of this kind. One with a name or an enchantment belongs to the player. */
    public double speed(ItemStack s){
        if(tools==null||s.isEmpty()||!s.is(tools)||!s.isDamageableItem())return 0;
        ItemStack plain=new ItemStack(s.getItem());plain.setDamageValue(s.getDamageValue());return !ItemStack.isSameItemSameComponents(s,plain)?0:sample==null?1+harm(plain):s.getDestroySpeed(sample.defaultBlockState());
    }
    private static double harm(ItemStack s){double[] n={0};s.forEachModifier(net.minecraft.world.entity.EquipmentSlot.MAINHAND,(a,m)->{if(a.equals(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE))n[0]+=m.amount();});return n[0];}
    /** Ticks for something which takes so long with bare hands: wood 0.83, stone 0.63, iron 0.5, diamond 0.42 of it. */
    int time(ItemStack tool,int bare){double v=speed(tool);return v<=1?bare:(int)Math.max(5,Math.round(bare*5/(4+v)));}
}
