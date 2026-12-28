package kinhaven.work;

import kinhaven.Tr;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;

/** What a guard has been told: who, what, and where. Whatever else is to command guards one day needs only these three. {@code id}: of the village or town. */
public record GuardOrder(UUID who,What what,Place place,int id){
    /** WATCH is what every guard does who was told nothing else, and is not saved. */
    public enum What {WATCH,ESCORT}
    /** VILLAGE has a core, TOWN is one of the ledger. */
    public enum Place {VILLAGE,TOWN}
    public CompoundTag save(){CompoundTag n=new CompoundTag();n.putString("who",who.toString());n.putString("what",what.name());n.putString("place",place.name());n.putInt("id",id);return n;}
    public static GuardOrder load(CompoundTag n){return new GuardOrder(UUID.fromString(n.getString("who").orElseThrow()),What.valueOf(n.getStringOr("what",What.WATCH.name())),Place.valueOf(n.getStringOr("place",Place.VILLAGE.name())),n.getIntOr("id",0));}
    public String text(){return what==What.WATCH?Tr.of("村を見張っている"):Tr.of("%sへ行く隊商を護衛している",place==Place.TOWN?Tr.of("村%s",id):Tr.of("自分の村 #%s",id));}
}
