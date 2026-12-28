package kinhaven.work;

import java.util.Collection;
import java.util.Collections;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

/** Saved work boards, one per core village with residents. */
public final class WorkState extends SavedData {
    public static final SavedDataType<WorkState> TYPE=new SavedDataType<>(Identifier.fromNamespaceAndPath("kinhaven","core_work"),WorkState::new,CompoundTag.CODEC.xmap(WorkState::load,WorkState::save),null);
    /** Residents per village: the usual number, and the most that tests may ask for. */
    public static final int USUAL=20,MOST=200;
    private final Map<Integer,WorkBoard> boards=new TreeMap<>();
    private int limit=USUAL;
    /** Residents one village may have in this world. */
    public int limit(){return limit;}
    public void limit(int n){limit=Math.clamp(n,USUAL,MOST);setDirty();}
    public static WorkState get(ServerLevel level){return level.getDataStorage().computeIfAbsent(TYPE);}
    public Collection<WorkBoard> all(){return Collections.unmodifiableCollection(boards.values());}
    public WorkBoard board(int village){return boards.get(village);}
    public WorkBoard boardOrCreate(int village){return boards.computeIfAbsent(village,k->{setDirty();return new WorkBoard(k);});}
    public WorkBoard boardOf(UUID settler){for(WorkBoard b:boards.values())if(b.settler(settler)!=null)return b;return null;}
    public CompoundTag save(){CompoundTag n=new CompoundTag();n.putInt("schema",1);n.putInt("limit",limit);ListTag l=new ListTag();for(WorkBoard b:boards.values())l.add(b.save());n.put("boards",l);return n;}
    public static WorkState load(CompoundTag n){
        if(n.getIntOr("schema",1)!=1)throw new IllegalArgumentException("Unsupported work schema");WorkState s=new WorkState();s.limit=Math.clamp(n.getIntOr("limit",USUAL),USUAL,MOST);ListTag l=n.getListOrEmpty("boards");
        for(int i=0;i<l.size();i++){WorkBoard b=WorkBoard.load(l.getCompound(i).orElseThrow());s.boards.put(b.village,b);}return s;
    }
}
