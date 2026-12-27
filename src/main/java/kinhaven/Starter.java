package kinhaven;

import kinhaven.build.Land;
import kinhaven.core.CoreVillage;
import kinhaven.core.CoreVillages;
import kinhaven.work.Sites;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

/** The first buildings of a village, once and for nothing. They stand only where nature alone has been: nothing which anybody built is ever touched. */
final class Starter {
    private Starter(){}
    /** In the order of building. Each needs a level square with an edge of one block around it. */
    enum Part {STORE("倉庫",9),HOUSE("家",9),SECOND_HOUSE("家",9),FIELD("畑",11),SECOND_FIELD("畑",11);final String label;final int size;Part(String label,int size){this.label=label;this.size=size;}}
    static final int ALL=(1<<Part.values().length)-1,BREAD=32,REACH=42;

    /** For tests: why there is no place. Columns by what stands on them, and the free squares by their steepness. */
    static String why(ServerLevel l,CoreVillage v){
        Land d=new Land(l,v.core,Land.around(v.core,REACH)).avoid(v);java.util.Map<String,Integer> m=new java.util.TreeMap<>();int free=0;
        for(int x=0;x<d.wx;x++)for(int z=0;z<d.wz;z++){
            if(d.at(x,z)!=Land.NONE){free++;continue;}int wx=v.core.getX()-REACH+x,wz=v.core.getZ()-REACH+z;String w="?";
            for(int y=l.getHeight(Heightmap.Types.WORLD_SURFACE,wx,wz)-1;y>=v.core.getY()-13;y--){BlockState s=l.getBlockState(new BlockPos(wx,y,wz));if(s.is(BlockTags.LOGS)||s.is(BlockTags.SAPLINGS)||!Sites.wild(s)){w=s.getBlock().getDescriptionId();break;}if(Sites.ground(s)){w=y>v.core.getY()+11?"high":"hollow "+l.getBlockState(new BlockPos(wx,y-1,wz)).getBlock().getDescriptionId();break;}}
            m.merge(w,1,Integer::sum);
        }
        int[] steep=new int[13];for(int x=0;x+9<=d.wx;x++)for(int z=0;z+9<=d.wz;z++){int low=999,high=-999;boolean ok=true;for(int i=0;i<81&&ok;i++){int g=d.at(x+i/9,z+i%9);ok=g!=Land.NONE;low=Math.min(low,g);high=Math.max(high,g);}if(ok)steep[Math.min(12,high-low)]++;}
        return "空き "+free+"/"+d.wx*d.wz+" 段差ごとの9×9 "+Arrays.toString(steep)+" "+m;
    }
    /** Builds what is missing. Answers in words what stands now, and what found no place. */
    static Sites.Said build(ServerLevel l,CoreVillage v){
        if((v.built&ALL)==ALL)return new Sites.Said(false,"最初の建物は、もう全部建っています。");if(l.getChunkSource().getChunkNow(v.core.getX()>>4,v.core.getZ()>>4)==null)return new Sites.Said(false,"村コアの近くで押してください。");
        Land land=new Land(l,v.core,Land.around(v.core,REACH)).avoid(v);List<String> made=new ArrayList<>(),not=new ArrayList<>();
        for(Part p:Part.values()){
            if((v.built>>p.ordinal()&1)!=0)continue;BlockPos o=land.lot(p.size,p.size);if(o==null){not.add(p.label);continue;}land.level(o,p.size,p.size,Land.HIGH,x->{});
            switch(p){
                case STORE->{SampleTown.store(l,o.offset(-1,0,-1),v.owner,BREAD);torch(l,o);}
                case HOUSE,SECOND_HOUSE->{SampleTown.house(l,o.offset(-1,0,-1),2,SampleTown.PER_HOUSE,new ArrayList<>());torch(l,o);}
                default->SampleTown.field(l,o,new ArrayList<>());
            }
            v.built|=1<<p.ordinal();made.add(p.label);CoreVillages.get(l).setDirty();
        }
        String no=not.isEmpty()?"":count(not)+"は、平らで何もない場所が村コアの近くに見つかりませんでした。土地をならして、もう一度押してください。";
        return made.isEmpty()?new Sites.Said(false,no):new Sites.Said(true,count(made)+"を建てました。"+no);
    }
    private static void torch(ServerLevel l,BlockPos o){BlockPos p=o.offset(6,1,4);l.setBlock(p,Blocks.TORCH.defaultBlockState(),3);}
    private static String count(List<String> names){List<String> out=new ArrayList<>();for(String n:new java.util.LinkedHashSet<>(names)){long k=names.stream().filter(n::equals).count();out.add(k>1?n+k+"つ":n);}return String.join("と",out);}
}
