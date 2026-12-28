package kinhaven;

import java.util.Arrays;
import java.util.UUID;
import kinhaven.resident.Race;
import kinhaven.resident.Resident;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.Items;

/** Small persisted individual record; race definitions are shared. */
public final class ResidentProfile {
    static final String[] NAMES={"アオ","ハル","リン","ソラ","ユキ","ナギ","レン","ミナ","カイ","ルナ"};
    public final UUID id;
    public final int village;
    public final String name;
    public final Race race;
    public final int[] stats=new int[30];
    public double food=100,rest=100,safety=100;
    public long agricultureXp,activeSeconds;
    private int previousWheat;

    public ResidentProfile(UUID id,int village,int ordinal){this(id,village,ordinal,Race.of(ordinal));}
    public ResidentProfile(UUID id,int village,int ordinal,Race race){
        this.id=id;this.village=village;this.race=race;
        name=NAMES[Math.floorMod(ordinal,NAMES.length)]+"・"+(ordinal+1);
        for(int i=0;i<stats.length;i++)stats[i]=5+Math.floorMod((int)(id.getLeastSignificantBits()>>>i),16);
    }
    private ResidentProfile(CompoundTag n){
        id=UUID.fromString(n.getStringOr("id",""));village=n.getIntOr("village",0);name=n.getStringOr("name","住民");
        race=Race.of(n.getIntOr("race",0));
        int[] a=n.getIntArray("stats").orElseGet(()->new int[30]);System.arraycopy(a,0,stats,0,Math.min(a.length,30));
        food=n.getDoubleOr("food",100);rest=n.getDoubleOr("rest",100);safety=n.getDoubleOr("safety",100);
        agricultureXp=n.getLongOr("xp",0);activeSeconds=n.getLongOr("seconds",0);previousWheat=n.getIntOr("wheat",0);
    }
    public void applyRace(Resident v){
        var hp=v.getAttribute(Attributes.MAX_HEALTH);if(hp!=null)hp.setBaseValue((20+stats[0]*.25)*race.health);
        var speed=v.getAttribute(Attributes.MOVEMENT_SPEED);if(speed!=null)speed.setBaseValue(.5*race.speed);
        v.setHealth(v.getMaxHealth());
    }
    public void update(Resident v,EconomyState data){
        activeSeconds++;food=Math.max(0,food-.02);rest=Math.clamp(rest+(v.isSleeping()?.5:-.015),0,100);
        var node=data.villages.get(village);
        if(food<70&&node.stock[0]>0){node.stock[0]--;data.consumed[0]++;food=Math.min(100,food+20);}
        int wheat=0;for(int i=0;i<v.getInventory().getContainerSize();i++){var s=v.getInventory().getItem(i);if(s.is(Items.WHEAT))wheat+=s.getCount();}
        if(wheat>previousWheat)agricultureXp+=wheat-previousWheat;
        previousWheat=wheat;stats[3]=Math.min(100,5+(int)(agricultureXp/20));
    }
    public double morale(){return (food+rest+safety)/3;}
    private static String one(double n){return String.format(java.util.Locale.ROOT,"%.1f",n);}
    public String summary(){return Tr.of("%s %s STR=%s DEX=%s INT=%s 農業=%s XP=%s 食事=%s 睡眠=%s 士気=%s",race.label,name,stats[0],stats[1],stats[2],stats[3],agricultureXp,one(food),one(rest),one(morale()));}
    public CompoundTag save(){
        CompoundTag n=new CompoundTag();n.putString("id",id.toString());n.putInt("village",village);n.putString("name",name);n.putInt("race",race.ordinal());n.putIntArray("stats",stats);
        n.putDouble("food",food);n.putDouble("rest",rest);n.putDouble("safety",safety);n.putLong("xp",agricultureXp);n.putLong("seconds",activeSeconds);n.putInt("wheat",previousWheat);return n;
    }
    public static ResidentProfile load(CompoundTag n){return new ResidentProfile(n);}
}
