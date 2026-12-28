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
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

/** The first buildings of a village, once and for nothing. They stand only where nature alone has been: nothing which anybody built is ever touched. */
final class Starter {
    private Starter(){}
    /** In the order of building. Each needs a level square with an edge of one block around it. */
    enum Part {STORE(Tr.of("倉庫"),9),HOUSE(Tr.of("家"),9),SECOND_HOUSE(Tr.of("家"),9),FIELD(Tr.of("畑"),11),SECOND_FIELD(Tr.of("畑"),11);final String label;final int size;Part(String label,int size){this.label=label;this.size=size;}}
    static final int ALL=(1<<Part.values().length)-1,/** Those of them which are fields. */ FIELDS=1<<Part.FIELD.ordinal()|1<<Part.SECOND_FIELD.ordinal(),BREAD=32,REACH=42;
    /** What the first buildings of a further village cost, for each. */
    static final int PRICE=200;

    /** For tests: why there is no place. Columns by what stands on them, and the free squares by their steepness. */
    static String why(ServerLevel l,CoreVillage v){
        Land d=new Land(l,v.core,Land.around(v.core,REACH)).avoid(v);java.util.Map<String,Integer> m=new java.util.TreeMap<>();int free=0;
        for(int x=0;x<d.wx;x++)for(int z=0;z<d.wz;z++){
            if(d.at(x,z)!=Land.NONE){free++;continue;}int wx=v.core.getX()-REACH+x,wz=v.core.getZ()-REACH+z;String w="?";
            for(int y=l.getHeight(Heightmap.Types.WORLD_SURFACE,wx,wz)-1;y>=v.core.getY()-13;y--){BlockState s=l.getBlockState(new BlockPos(wx,y,wz));if(s.is(BlockTags.LOGS)||s.is(BlockTags.SAPLINGS)||!Sites.wild(s)){w=s.getBlock().getDescriptionId();break;}if(Sites.ground(s)){w=y>v.core.getY()+11?"high":"hollow "+l.getBlockState(new BlockPos(wx,y-1,wz)).getBlock().getDescriptionId();break;}}
            m.merge(w,1,Integer::sum);
        }
        int[] steep=new int[13];for(int x=0;x+9<=d.wx;x++)for(int z=0;z+9<=d.wz;z++){int low=999,high=-999;boolean ok=true;for(int i=0;i<81&&ok;i++){int g=d.at(x+i/9,z+i%9);ok=g!=Land.NONE;low=Math.min(low,g);high=Math.max(high,g);}if(ok)steep[Math.min(12,high-low)]++;}
        return Tr.of("空き %s/%s 段差ごとの9×9 %s %s",free,d.wx*d.wz,Arrays.toString(steep),m);
    }
    /** Builds what is missing. Answers in words what stands now, and what found no place. */
    static Sites.Said build(ServerLevel l,CoreVillage v){
        if((v.built&ALL)==ALL)return new Sites.Said(false,Tr.of("最初の建物は、もう全部建っています。"));if(l.getChunkSource().getChunkNow(v.core.getX()>>4,v.core.getZ()>>4)==null)return new Sites.Said(false,Tr.of("村コアの近くで押してください。"));
        // Only the first village of somebody gets them for nothing.
        var trade=kinhaven.trade.TradeState.get(l);boolean pays=Settlers.home(l,v)!=null;if(pays&&trade.money(v.id)<PRICE*(long)(Part.values().length-Integer.bitCount(v.built&ALL)))return new Sites.Said(false,Tr.of("金庫の残高が足りません (1つ %s、残高 %s)。",kinhaven.trade.TradeKeeper.coins(PRICE),kinhaven.trade.TradeKeeper.coins(trade.money(v.id))));
        Land land=new Land(l,v.core,Land.around(v.core,REACH)).avoid(v);List<String> made=new ArrayList<>(),not=new ArrayList<>();
        for(Part p:Part.values()){
            if((v.built>>p.ordinal()&1)!=0)continue;BlockPos o=land.lot(p.size,p.size);if(o==null){not.add(p.label);continue;}land.level(o,p.size,p.size,Land.HIGH,x->{});
            switch(p){
                case STORE->Camp.store(l,o,v.owner,BREAD);
                case HOUSE,SECOND_HOUSE->Camp.tent(l,o,p==Part.SECOND_HOUSE);
                default->SampleTown.field(l,o,new ArrayList<>());
            }
            v.built|=1<<p.ordinal();if(pays)trade.pay(v.id,-PRICE);made.add(p.label);CoreVillages.get(l).setDirty();
        }
        String no=not.isEmpty()?"":Tr.of("%sは、平らで何もない場所が村コアの近くに見つかりませんでした。土地をならして、もう一度押してください。",count(not));
        return made.isEmpty()?new Sites.Said(false,no):new Sites.Said(true,Tr.of("%sを建てました。%s",count(made),no));
    }
    private static String count(List<String> names){List<String> out=new ArrayList<>();for(String n:new java.util.LinkedHashSet<>(names)){long k=names.stream().filter(n::equals).count();out.add(k>1?Tr.of("%s%sつ",n,k):n);}return Tr.join(Tr.of("と"),out);}
}
