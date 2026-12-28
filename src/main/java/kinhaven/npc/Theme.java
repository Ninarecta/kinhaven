package kinhaven.npc;

import kinhaven.Tr;
import java.util.List;
import java.util.Random;

/** What a village lives on. Decides which buildings stand there, besides houses. */
public enum Theme {
    FARM(Tr.of("農業"),0,"farm farm barn mill"),FISHING(Tr.of("漁業"),0,"dock drying store drying"),RANCH(Tr.of("牧畜"),0,"pen barn pen farm"),ORCHARD(Tr.of("果樹園"),0,"orchard orchard barn garden"),HONEY(Tr.of("養蜂"),0,"apiary garden apiary inn"),
    WOOD(Tr.of("林業"),1,"sawmill logyard logyard orchard"),STONE(Tr.of("石切り"),1,"quarry quarry smithy store"),POTTERY(Tr.of("焼き物"),1,"kiln workshop kiln stall"),
    CHARCOAL(Tr.of("炭焼き"),2,"kiln logyard kiln store"),SPRING(Tr.of("湯治"),2,"bath inn bath garden"),
    MINE(Tr.of("鉱山"),3,"mine smithy quarry store"),SMITH(Tr.of("鍛冶"),3,"smithy smithy kiln store"),CRAFT(Tr.of("職人##産業"),3,"workshop workshop stall library"),FORT(Tr.of("砦"),3,"barracks tower smithy tower"),
    MARKET(Tr.of("市場"),4,"stall stall inn stall store"),SCHOOL(Tr.of("学問"),4,"library library garden chapel"),FLOWERS(Tr.of("花作り"),4,"garden greenhouse garden apiary"),NOMADS(Tr.of("遊牧"),0,"pen camp pen stall"),
    INN(Tr.of("宿場"),4,"inn pen stall inn"),PORT(Tr.of("港"),4,"dock store stall dock"),BREWERY(Tr.of("酒造り##産業"),2,"brewery farm brewery inn"),PRAYER(Tr.of("祈り"),4,"chapel graveyard garden library");
    public final String label;/** What it has plenty of, as in the ledger. */ public final int culture;final List<String> works;
    Theme(String label,int culture,String works){this.label=label;this.culture=culture;this.works=List.of(works.split(" "));}
    boolean sea(){return this==FISHING||this==PORT;}
    /** One which fits the place. {@code culture} is -1 when it is still open. */
    static Theme pick(Random r,int culture,int land,boolean shore){
        List<Theme> fit=new java.util.ArrayList<>();
        for(Theme t:values()){
            if(culture>=0&&t.culture!=culture)continue;if(t.sea()&&!shore)continue;
            boolean dry=land==kinhaven.map.MapRegion.DESERT||land==kinhaven.map.MapRegion.BADLANDS,high=land==kinhaven.map.MapRegion.MOUNTAIN||land==kinhaven.map.MapRegion.PEAK,open=land==kinhaven.map.MapRegion.PLAINS||land==kinhaven.map.MapRegion.SAVANNA||dry||land==kinhaven.map.MapRegion.SNOW;
            int n=switch(t){case MINE,STONE->high?4:1;case WOOD,CHARCOAL->dry||high?0:2;case NOMADS->open?3:0;case HONEY,FLOWERS,ORCHARD->dry||high||land==kinhaven.map.MapRegion.SNOW?0:1;case FISHING,PORT->4;case FARM->dry?1:2;default->1;};
            for(int i=0;i<n;i++)fit.add(t);
        }
        return fit.isEmpty()?MARKET:fit.get(r.nextInt(fit.size()));
    }

    public static final String[] FIRST="朝霧 夕凪 白樺 若葉 青葉 赤松 黒岩 月見 星見 風見 雪待 花咲 水鏡 霧雨 夜明 日向 小鹿 大鷲 狐火 蛍火 琥珀 翡翠 銀杏 紅葉 山吹 藤波 千草 八雲 玉響 鈴鳴 石灯 古井 金雀 時雨 春日 秋津 冬木 夏草 鶴舞 亀石 竜胆 露草 麦笛 糸車".split(" "),
        SECOND="谷 川 丘 浜 原 峰 沢 森 野 崎 坂 池 橋 辻 瀬 台".split(" "),BEFORE=" 上 下 新 古 奥 本 北 南 東 西".split(" ",-1);
    /** The same number always gives the same name, and different numbers rarely do. */
    static String name(long seed,int n,int tier){
        int all=FIRST.length*SECOND.length,k=(int)Math.floorMod(seed+n*389L,(long)all);return BEFORE[n/all%BEFORE.length]+FIRST[k/SECOND.length]+SECOND[k%SECOND.length]+(tier<=2?"村":tier<=4?"町":"の都");
    }
}
