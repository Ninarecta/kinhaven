package kinhaven.build;

import kinhaven.Tr;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

/** What a village can find out in its hall. New ones come last: screens and old worlds count on the order. */
public enum Study {
    STOREYS(Field.BUILDING,Tr.of("二階建て"),1,1,Tr.of("「家を良くする」で、小屋と長屋を二階建てにできます。ベッドが8台から9台になります。"),Items.LAPIS_LAZULI,8,Items.COAL,16),
    ROADS(Field.BUILDING,Tr.of("石畳の道"),1,1,Tr.of("住民がよく通る所に、丸石で道を作ります。道の上では、住民が速く歩きます。"),Items.LAPIS_LAZULI,4,Items.COBBLESTONE,64),
    SHEPHERD(Field.TOOL,Tr.of("羊飼い"),1,1,Tr.of("担当「羊飼い」が、村の近くの羊の毛を刈って、羊毛を集めます。"),Items.LAPIS_LAZULI,4,Items.WHEAT,32),
    STORES(Field.BUILDING,Tr.of("大きな倉庫"),2,2,Tr.of("「倉庫を良くする」で、倉庫を二階建てにできます。チェストが4個から10個になります。"),Items.LAPIS_LAZULI,16,Items.RAW_GOLD,8),
    DIAMOND(Field.TOOL,Tr.of("ダイヤの道具"),2,3,Tr.of("道具職人が、倉庫のダイヤモンドで道具を作ります。「建築」の「鉄の道具」で止められます。"),Items.DIAMOND,3,Items.RAW_GOLD,8,Items.LAPIS_LAZULI,16),
    TEMPER(Field.TOOL,Tr.of("強化"),2,2,Tr.of("住民が使う道具が、2倍長持ちします。"),Items.REDSTONE,32,Items.RAW_IRON,16,Items.LAPIS_LAZULI,16),
    CART(Field.VEHICLE,Tr.of("荷馬車"),1,1,Tr.of("設計図 (板材4、原木4、鉄インゴット1) で、荷車置き場を建てます。荷は徒歩の2倍です。"),Items.LAPIS_LAZULI,4,Items.IRON_INGOT,8),
    SHIP(Field.VEHICLE,Tr.of("造船"),1,2,Tr.of("設計図 (板材4、原木4、コンパス1) で、岸に桟橋を建てます。速さ1.5倍、荷は4倍です。"),Items.LAPIS_LAZULI,8,Items.RAW_COPPER,32),
    AIRSHIP(Field.VEHICLE,Tr.of("飛行船"),2,3,Tr.of("設計図 (石レンガ4、羊毛4、コンパス1) で、発着塔を建てます。速さ3倍、荷は2倍、毎回石炭8個。"),Items.LAPIS_LAZULI,16,Items.REDSTONE,32,Items.RAW_GOLD,8),
    WATCH(Field.DEFENCE,Tr.of("見張り台"),2,2,Tr.of("設計図 (丸石4、原木4、ランタン1) で、見張り台を建てます。襲撃が60秒前に分かり、守備隊が1体増えます。"),Items.LAPIS_LAZULI,8,Items.REDSTONE,16,Items.RAW_COPPER,32);
    /** The branches of what can be found out. A branch without anything in it is not shown. */
    public enum Field {BUILDING(Tr.of("建物##分野")),TOOL(Tr.of("道具##分野")),VEHICLE(Tr.of("乗り物")),DEFENCE(Tr.of("守り"));public final String label;Field(String label){this.label=label;}}
    public final Field field;public final String label,about;
    /** What the village has to be, and the days it takes one scholar. */
    public final int stage,days;public final Map<Item,Integer> cost=new LinkedHashMap<>();
    Study(Field field,String label,int stage,int days,String about,Object... cost){this.field=field;this.label=label;this.stage=stage;this.days=days;this.about=about;for(int i=0;i<cost.length;i+=2)this.cost.put((Item)cost[i],(Integer)cost[i+1]);}
    /** Ticks at the table which make a day. */
    public static final int DAY=6000;
    public static final List<Study> ALL=List.of(values());
    static Study of(String name){for(Study s:ALL)if(s.name().equals(name))return s;return null;}
}
