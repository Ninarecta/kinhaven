package kinhaven.build;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

/** What a village can find out in its hall. New ones come last: screens and old worlds count on the order. */
public enum Study {
    STOREYS("二階建て",1,1,"「家を良くする」で、小屋と長屋を二階建てにできます。ベッドが8台から9台になります。",Items.LAPIS_LAZULI,8,Items.COAL,16),
    ROADS("石畳の道",1,1,"住民がよく通る所に、丸石で道を作ります。道の上では、住民が速く歩きます。",Items.LAPIS_LAZULI,4,Items.COBBLESTONE,64),
    SHEPHERD("羊飼い",1,1,"担当「羊飼い」が、村の近くの羊の毛を刈って、羊毛を集めます。",Items.LAPIS_LAZULI,4,Items.WHEAT,32),
    STORES("大きな倉庫",2,2,"「倉庫を良くする」で、倉庫を二階建てにできます。チェストが4個から10個になります。",Items.LAPIS_LAZULI,16,Items.RAW_GOLD,8),
    DIAMOND("ダイヤの道具",2,3,"道具職人が、倉庫のダイヤモンドで道具を作ります。「建築」の「鉄の道具」で止められます。",Items.DIAMOND,3,Items.RAW_GOLD,8,Items.LAPIS_LAZULI,16),
    TEMPER("強化",2,2,"住民が使う道具が、2倍長持ちします。",Items.REDSTONE,32,Items.RAW_IRON,16,Items.LAPIS_LAZULI,16),
    CART("荷馬車",1,1,"設計図 (板材4、原木4、鉄インゴット1) で、荷車置き場を建てます。荷は徒歩の2倍です。",Items.LAPIS_LAZULI,4,Items.IRON_INGOT,8),
    SHIP("造船",1,2,"設計図 (板材4、原木4、コンパス1) で、岸に桟橋を建てます。速さ1.5倍、荷は4倍です。",Items.LAPIS_LAZULI,8,Items.RAW_COPPER,32),
    AIRSHIP("飛行船",2,3,"設計図 (石レンガ4、羊毛4、コンパス1) で、発着塔を建てます。速さ3倍、荷は2倍、毎回石炭8個。",Items.LAPIS_LAZULI,16,Items.REDSTONE,32,Items.RAW_GOLD,8),
    WATCH("見張り台",2,2,"設計図 (丸石4、原木4、ランタン1) で、見張り台を建てます。襲撃が60秒前に分かり、守備隊が1体増えます。",Items.LAPIS_LAZULI,8,Items.REDSTONE,16,Items.RAW_COPPER,32);
    public final String label,about;
    /** What the village has to be, and the days it takes one scholar. */
    public final int stage,days;public final Map<Item,Integer> cost=new LinkedHashMap<>();
    Study(String label,int stage,int days,String about,Object... cost){this.label=label;this.stage=stage;this.days=days;this.about=about;for(int i=0;i<cost.length;i+=2)this.cost.put((Item)cost[i],(Integer)cost[i+1]);}
    /** Ticks at the table which make a day. */
    public static final int DAY=6000;
    public static final List<Study> ALL=List.of(values());
    static Study of(String name){for(Study s:ALL)if(s.name().equals(name))return s;return null;}
}
