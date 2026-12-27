package kinhaven.raid;

import kinhaven.build.Halls;
import kinhaven.build.Works;
import kinhaven.core.CoreVillage;
import kinhaven.trade.TradeKeeper;
import kinhaven.trade.TradeState;
import kinhaven.trade.Wares;
import net.minecraft.server.level.ServerLevel;

/** How strong the raids are which come by themselves: the more a village has, the more come for it, up to a limit which only rises with its stage. */
public final class Might {
    private Might(){}
    public static final String[] NAMES={"来ない","弱め","普通","きつめ"};
    /** By what was chosen, and by the stage of the village. */
    static final int[][] MOST={{2,2,2},{3,6,8},{4,8,12},{5,10,12}};
    private static final double[] SHARE={0,.6,1,1.5};
    /** One evening in so many. */
    static final int[] EVERY={0,4,3,2};
    /** Residents without whom nobody comes, and value which draws one raider more. */
    public static final int PEOPLE=8,WORTH=100000;
    /** For each raider who falls, and for the captain. */
    public static final int REWARD=100,CAPTAIN=1000;
    /** {@code axes}: of the raiders, those who carry an axe. */
    public record Force(int raiders,int axes,boolean captain){}

    public static int level(ServerLevel l,CoreVillage v){return Works.get(l).of(v.id).rule(Works.RAIDS);}
    /** Goods in the warehouses, at what they are worth, and the money. */
    public static long assets(ServerLevel l,CoreVillage v){
        long n=TradeState.get(l).money(v.id);for(var e:v.stock().entrySet()){Wares.Ware w=Wares.of(e.getKey());if(w!=null)n+=w.value()*e.getValue();}return n;
    }
    public static Force force(int level,int stage,int people,long assets){
        stage=Math.clamp(stage,0,2);int n=Math.clamp(Math.round((2+people/8+assets/(double)WORTH)*SHARE[level]),2,MOST[level][stage]);return new Force(n,stage==0?0:stage==1?n/4:n/3,stage==2&&level>1&&n>=8);
    }
    public static Force force(ServerLevel l,CoreVillage v,int people){return force(level(l,v),Works.get(l).of(v.id).stage,people,assets(l,v));}
    /** Iron golems which come to help. More than four raiders for each are for guards of the village. */
    static int golems(ServerLevel l,CoreVillage v,Force f){return (f.raiders<8?1:2)+(Halls.watched(l,v)?1:0);}
    static String words(Force f){return "襲撃者"+f.raiders+"人"+(f.axes>0||f.captain?" ("+(f.axes>0?"斧"+f.axes+"人":"")+(f.axes>0&&f.captain?"、":"")+(f.captain?"隊長1人":"")+"を含む)":"");}
    /** What to expect, for the owner. */
    public static String about(ServerLevel l,CoreVillage v){
        int level=level(l,v);if(level==0)return "襲撃は、自動では来ません。";int people=RaidKeeper.get(l).people(v.id);
        String start="襲撃「"+NAMES[level]+"」: あなたが村にいる夕方、"+EVERY[level]+"日に1回ほど来ます。";if(people<PEOPLE)return start+"住民が"+PEOPLE+"人になるまでは来ません。";
        Force f=force(l,v,people);int golems=golems(l,v,f),want=Math.max(0,f.raiders-4*golems);var b=kinhaven.work.WorkState.get(l).board(v.id);long guards=b==null?0:b.settlers().stream().filter(s->s.role==kinhaven.work.Role.GUARD).count();
        return start+"今の村の資産は"+TradeKeeper.coins(assets(l,v))+"分で、来るのは"+words(f)+"です。鉄の守備隊が"+golems+"体助けに来ます。"+(want>guards?"衛兵が"+want+"人ほど要ります (今は"+guards+"人)。":"今の守りで足りそうです。");
    }
}
