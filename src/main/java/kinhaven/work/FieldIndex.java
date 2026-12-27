package kinhaven.work;

import kinhaven.core.CoreVillage;
import kinhaven.core.VillageArea;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;

/** Ripe crops of one village, found once for everybody, and how many plants there are at all. One call reads one loaded 16-block section at most. */
final class FieldIndex {
    private final CoreVillage village;private final Map<Long,List<BlockPos>> ripe=new HashMap<>();private final Map<Long,Integer> plants=new HashMap<>();private int cursor;private boolean whole,gap;
    FieldIndex(CoreVillage v){village=v;}
    void scan(ServerLevel level){
        VillageArea a=village.area();int x0=a.minX()>>4,z0=a.minZ()>>4,nx=(a.maxX()>>4)-x0+1,nz=(a.maxZ()>>4)-z0+1,y0=(village.core.getY()>>4)-1,total=nx*nz*3;
        if(cursor>0&&cursor%total==0){whole|=!gap;gap=false;}int i=cursor++%total,cx=x0+i/3%nx,cz=z0+i/3/nx,cy=y0+i%3;long key=SectionPos.asLong(cx,cy,cz);
        LevelChunk chunk=level.getChunkSource().getChunkNow(cx,cz);int index=level.getSectionIndexFromSectionY(cy);
        if(chunk==null||index<0||index>=chunk.getSections().length){ripe.remove(key);if(chunk==null)gap=true;else plants.remove(key);return;}
        LevelChunkSection s=chunk.getSection(index);
        // The palette test rejects sections without crops without reading their blocks.
        if(s.hasOnlyAir()||!s.maybeHas(x->Crop.of(x)!=null)){ripe.remove(key);plants.remove(key);return;}
        List<BlockPos> found=new ArrayList<>();int n=0;
        for(int y=0;y<16;y++)for(int z=0;z<16;z++)for(int x=0;x<16;x++){var b=s.getBlockState(x,y,z);if(Crop.of(b)==null||!a.contains((cx<<4)+x,(cz<<4)+z))continue;n++;if(Crop.isRipe(b))found.add(new BlockPos((cx<<4)+x,(cy<<4)+y,(cz<<4)+z));}
        plants.put(key,n);
        if(found.isEmpty())ripe.remove(key);else ripe.put(key,found);
    }
    /** All plants, ripe or not; -1 until everything was looked at once. Those in unloaded chunks are remembered. */
    int plants(){return whole?plants.values().stream().mapToInt(Integer::intValue).sum():-1;}
    void remove(BlockPos p){List<BlockPos> l=ripe.get(SectionPos.asLong(p.getX()>>4,p.getY()>>4,p.getZ()>>4));if(l!=null)l.remove(p);}
    Iterable<BlockPos> all(){List<BlockPos> out=new ArrayList<>();ripe.values().forEach(out::addAll);return out;}
    int size(){int n=0;for(var l:ripe.values())n+=l.size();return n;}
}
