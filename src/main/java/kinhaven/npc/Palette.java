package kinhaven.npc;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import kinhaven.map.MapRegion;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Block;

/** What the houses of one kind of land are made of. */
public final class Palette {
    public final String id,label;final int[] lands;
    final String wood,stone,wall,roof,path,color,lamp,crop;
    /** Houses with flat roofs, as in dry lands. */
    final boolean flat;
    private Palette(String line){
        String[] a=line.trim().split("\\s+");id=a[0];label=kinhaven.Tr.of(a[1]);wood=a[2];stone=a[3];wall=a[4];roof=a[5];path=a[6];color=a[7];lamp=a[8];crop=a[9];flat=a[10].equals("flat");lands=new int[a.length-11];for(int i=0;i<lands.length;i++)lands[i]=land(a[i+11]);
    }
    private static int land(String s){
        return switch(s){case "sea"->MapRegion.SEA;case "beach"->MapRegion.BEACH;case "plains"->MapRegion.PLAINS;case "forest"->MapRegion.FOREST;case "taiga"->MapRegion.TAIGA;case "jungle"->MapRegion.JUNGLE;case "savanna"->MapRegion.SAVANNA;case "desert"->MapRegion.DESERT;
            case "badlands"->MapRegion.BADLANDS;case "swamp"->MapRegion.SWAMP;case "snow"->MapRegion.SNOW;case "mountain"->MapRegion.MOUNTAIN;case "peak"->MapRegion.PEAK;case "snowforest"->MapRegion.SNOW_FOREST;default->-1;};
    }
    /** Name, wood, stone (with stairs, slabs and walls), walls of houses, roof (with stairs and slabs), roads, cloth, lamps, crops, shape of roofs, lands. */
    static final List<Palette> ALL=new ArrayList<>();private static final Map<String,Palette> BY=new LinkedHashMap<>();
    static{
        for(String s:"""
            timber 白壁の木組み oak cobblestone calcite spruce_planks dirt_path red lantern wheat steep plains forest
            brick 赤れんが dark_oak bricks bricks deepslate_tiles gravel blue lantern potatoes steep plains
            plank 板張り oak stone_bricks oak_planks cobblestone dirt_path yellow lantern wheat steep plains forest beach
            birch 白樺 birch stone_bricks birch_planks dark_oak_planks dirt_path light_blue lantern carrots steep forest plains
            dark 黒い森 dark_oak cobbled_deepslate dark_oak_planks red_nether_bricks coarse_dirt red lantern beetroots steep forest
            pale 青白い森 pale_oak tuff_bricks pale_oak_planks polished_blackstone_bricks gravel gray soul_lantern beetroots steep pale forest
            cherry 桜 cherry polished_calcite_bricks calcite cherry_planks gravel pink lantern carrots steep cherry plains
            poplar ポプラ poplar granite poplar_planks bricks dirt_path orange lantern wheat steep forest plains
            spruce 丸太と板 spruce cobblestone spruce_planks dark_oak_planks dirt_path green lantern potatoes steep taiga snowforest
            mossy 苔むした石 spruce mossy_cobblestone stripped_spruce_wood cobbled_deepslate gravel brown lantern potatoes steep taiga
            snow 雪れんが spruce stone_bricks snow_bricks spruce_planks gravel light_blue lantern beetroots steep snow snowforest
            ice 氷れんが spruce packed_ice_bricks snow_bricks packed_ice_bricks gravel cyan soul_lantern beetroots steep snow peak
            jungle 密林 jungle mossy_stone_bricks bamboo_planks jungle_planks coarse_dirt lime lantern melon steep jungle
            bamboo 竹 bamboo mossy_cobblestone bamboo_mosaic bamboo_mosaic dirt_path yellow lantern melon steep jungle
            acacia アカシア acacia granite acacia_planks acacia_planks dirt_path orange lantern wheat steep savanna
            mud 土れんが acacia mud_bricks packed_mud mud_bricks coarse_dirt red lantern beetroots flat savanna desert
            sand 砂岩 acacia sandstone smooth_sandstone sandstone smooth_sandstone blue lantern wheat flat desert
            whitewash 白壁と青屋根 birch polished_calcite calcite blue_concrete sandstone light_blue lantern melon flat desert beach
            redsand 赤い砂岩 dark_oak red_sandstone terracotta red_sandstone smooth_red_sandstone yellow lantern beetroots flat badlands
            cinnabar 辰砂 mangrove cinnabar_bricks orange_terracotta cinnabar_bricks packed_mud white lantern potatoes steep badlands
            marsh 沼地 spruce mud_bricks mangrove_planks spruce_planks dirt_path green lantern pumpkin steep swamp
            mangrove マングローブ mangrove mud_bricks mangrove_planks mangrove_planks packed_mud purple lantern melon steep swamp
            slate 粘板岩 spruce deepslate_bricks andesite deepslate_tiles gravel gray lantern potatoes steep mountain
            copper 銅屋根 dark_oak tuff_bricks polished_tuff waxed_oxidized_cut_copper gravel cyan lantern carrots steep mountain plains
            sulfur 硫黄れんが spruce sulfur_bricks sulfur_bricks spruce_planks gravel yellow lantern beetroots steep mountain peak
            harbour 海の石 spruce prismarine birch_planks dark_prismarine gravel cyan lantern carrots steep sea beach
            port 港の白壁 spruce stone_bricks white_concrete red_concrete gravel red lantern potatoes steep sea beach
            """.split("\n"))if(!s.isBlank()){Palette p=new Palette(s);ALL.add(p);BY.put(p.id,p);}
    }
    static Palette of(String id){return BY.getOrDefault(id,ALL.getFirst());}
    /** One which belongs to this land. {@code biome} is the name of the place itself. */
    static Palette pick(int land,String biome,int roll){
        if(biome.contains("cherry"))return BY.get("cherry");if(biome.contains("pale"))return BY.get("pale");if(biome.contains("mangrove"))return BY.get("mangrove");if(biome.contains("dark_forest"))return BY.get("dark");if(biome.contains("bamboo"))return BY.get("bamboo");
        int k=land==MapRegion.DEEP||land==MapRegion.WATER||land==MapRegion.ICE||land==MapRegion.RIVER?MapRegion.SEA:land;
        List<Palette> fit=ALL.stream().filter(p->{for(int l:p.lands)if(l==k)return true;return false;}).filter(p->!p.id.equals("pale")&&!p.id.equals("cherry")&&!p.id.equals("dark")).toList();
        return fit.isEmpty()?ALL.get(Math.floorMod(roll,4)):fit.get(Math.floorMod(roll,fit.size()));
    }

    // ---- blocks ----
    static Block block(String name){return BuiltInRegistries.BLOCK.getOptional(Identifier.withDefaultNamespace(name)).orElseThrow(()->new IllegalStateException("No block "+name));}
    /** Stairs, slabs or walls of a block. */
    static Block form(String name,String form){String s=name.endsWith("_planks")?name.substring(0,name.length()-7):name.endsWith("bricks")||name.endsWith("tiles")?name.substring(0,name.length()-1):name;return block(s+"_"+form);}
    Block log(){return block(wood.equals("bamboo")?"bamboo_block":wood+"_log");}
    Block beam(){return block(wood.equals("bamboo")?"stripped_bamboo_block":"stripped_"+wood+"_log");}
    Block planks(){return block(wood+"_planks");}
    Block wooden(String form){return block(wood+"_"+form);}
    Block stone(){return block(stone);}
    Block cloth(String form){return block(color+"_"+form);}
    /** Blocks a mason of this land sells. */
    List<Block> wares(){
        List<Block> l=new ArrayList<>();for(Block b:List.of(stone(),form(stone,"stairs"),form(stone,"slab"),block(wall),block(roof),form(roof,"stairs"),planks(),log(),cloth("wool"),cloth("terracotta"),cloth("stained_glass"),block(lamp)))if(!l.contains(b))l.add(b);return l;
    }
}
