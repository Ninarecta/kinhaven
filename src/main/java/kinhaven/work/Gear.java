package kinhaven.work;

import java.util.List;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** What a guard wears, and the bow it carries besides its sword. As with tools, anything with a name, an enchantment or a trim belongs to the player. */
public final class Gear {
    private Gear(){}
    public static final List<EquipmentSlot> SLOTS=List.of(EquipmentSlot.HEAD,EquipmentSlot.CHEST,EquipmentSlot.LEGS,EquipmentSlot.FEET);
    private static boolean plain(ItemStack s){ItemStack p=new ItemStack(s.getItem());p.setDamageValue(s.getDamageValue());return ItemStack.isSameItemSameComponents(s,p);}
    /** Points of armour. {@code tough}: with what tells diamond from netherite. */
    public static double armour(ItemStack s,EquipmentSlot at,boolean tough){
        double[] n={0};if(!s.isEmpty())s.forEachModifier(at,(a,m)->{if(a.equals(Attributes.ARMOR)||tough&&a.equals(Attributes.ARMOR_TOUGHNESS))n[0]+=m.amount();});return n[0];
    }
    /** How good this is there; zero for what is not worn there. */
    static double worth(ItemStack s,EquipmentSlot at){var e=s.get(DataComponents.EQUIPPABLE);return e==null||e.slot()!=at||!s.isDamageableItem()||!plain(s)?0:armour(s,at,true);}
    static boolean bow(ItemStack s){return s.is(Items.BOW)&&plain(s);}
}
