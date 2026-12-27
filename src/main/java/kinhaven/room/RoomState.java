package kinhaven.room;

import java.util.Collection;
import java.util.Collections;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

/** Saved rooms of all core villages, and which resident sleeps in which bed. */
public final class RoomState extends SavedData {
    public static final SavedDataType<RoomState> TYPE=new SavedDataType<>(Identifier.fromNamespaceAndPath("kinhaven","core_rooms"),RoomState::new,CompoundTag.CODEC.xmap(RoomState::load,RoomState::save),null);
    final Map<Integer,Room> rooms=new TreeMap<>();
    /** Resident to bed head. Each bed appears once at most. */
    final Map<UUID,BlockPos> beds=new TreeMap<>();
    private int nextId=1;
    public static RoomState get(ServerLevel level){return level.getDataStorage().computeIfAbsent(TYPE);}
    public Collection<Room> rooms(){return Collections.unmodifiableCollection(rooms.values());}
    public Map<UUID,BlockPos> beds(){return Collections.unmodifiableMap(beds);}
    Room add(int village,BlockPos source){Room r=new Room(nextId++,village,source);rooms.put(r.id,r);setDirty();return r;}
    public CompoundTag save(){
        CompoundTag n=new CompoundTag();n.putInt("schema",1);n.putInt("next",nextId);ListTag l=new ListTag();for(Room r:rooms.values())l.add(r.save());n.put("rooms",l);
        CompoundTag b=new CompoundTag();beds.forEach((k,v)->b.putLong(k.toString(),v.asLong()));n.put("beds",b);return n;
    }
    public static RoomState load(CompoundTag n){
        if(n.getIntOr("schema",1)!=1)throw new IllegalArgumentException("Unsupported room schema");RoomState s=new RoomState();s.nextId=n.getIntOr("next",1);
        ListTag l=n.getListOrEmpty("rooms");for(int i=0;i<l.size();i++){Room r=Room.load(l.getCompound(i).orElseThrow());if(r.id>=s.nextId||s.rooms.put(r.id,r)!=null)throw new IllegalArgumentException("Invalid room id "+r.id);}
        CompoundTag b=n.getCompoundOrEmpty("beds");for(String k:b.keySet())s.beds.put(UUID.fromString(k),BlockPos.of(b.getLongOr(k,0)));
        if(s.beds.values().stream().distinct().count()!=s.beds.size())throw new IllegalArgumentException("Bed assigned twice");return s;
    }
}
