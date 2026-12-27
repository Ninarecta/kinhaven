package kinhaven.realm;

import kinhaven.EconomyState;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.stream.IntStream;

/** Lets the same worlds run with and without alliances, and compares what becomes of them. Also checks the rules on the way. */
public final class RealmExperiment {
    private static final int SIDE=14,REALMS=8;
    record Kind(String name,boolean alliances,boolean calls,int balance){}
    record Outcome(double alive,double largest,double wars,double pacts,double broken,double conquests,double repelled,double atWar,double people,double firstFall){}
    private static EconomyState world(){EconomyState d=new EconomyState();for(int z=0;z<SIDE;z++)for(int x=0;x<SIDE;x++)d.addVillage(x*512,64,z*512,false,100);return d;}
    private static Outcome run(Kind k,long seed,int turns){
        EconomyState d=world();Realms r=new Realms();r.alliances=k.alliances;r.calls=k.calls;r.balance=k.balance;d.politics=r;if(r.found(d,REALMS,seed)!=null)throw new IllegalStateException();
        double war=0;int fall=turns;for(int t=1;t<=turns;t++){
            for(int i=0;i<Realms.TURN;i++)d.step();r.check(d);if(r.fallen>0&&fall==turns)fall=t;
            for(var x:r.realms)if(!x.gone()&&!r.with(x,Realms.Bond.WAR).isEmpty())war+=1.0/turns;
        }
        int most=0;for(var x:r.realms)most=Math.max(most,r.villages(x));
        return new Outcome(r.realms.stream().filter(x->!x.gone()).count(),100.0*most/(SIDE*SIDE),r.wars,r.pacts,r.broken,r.conquests,r.repelled,war,d.villages.stream().mapToInt(v->v.population).sum(),fall);
    }
    /** Several worlds, stopped while raids are on their way as well, so that wars are among what is saved. */
    private static void resume(){
        int wars=0,taken=0,armies=0;
        for(int seed=1;seed<=8;seed++){
            EconomyState d=world();Realms r=new Realms();d.politics=r;r.found(d,REALMS,seed);for(int i=0;i<Realms.TURN*60+30;i++)d.step();int before=r.wars;armies+=r.marching();
            EconomyState e=EconomyState.load(d.save());Realms s=Realms.load(r.save());e.politics=s;
            if(!r.save().equals(s.save()))throw new IllegalStateException("Saved realms differ, world "+seed);
            for(int i=0;i<Realms.TURN*30;i++){d.step();e.step();if(i%Realms.TURN==0&&!r.save().equals(s.save()))throw new IllegalStateException("Resumed realms differ, world "+seed+" turn "+r.turn);}
            if(!d.save().equals(e.save()))throw new IllegalStateException("Resumed ledger differs, world "+seed);wars+=r.wars;taken+=r.conquests;
        }
        if(wars<8||taken<8||armies<1)throw new IllegalStateException("Too quiet to tell anything: "+wars+" wars, "+taken+" villages taken, "+armies+" raids saved");
        System.out.println("OK   8つの世界で、途中で保存して読み直しても、その後の30期はまったく同じ (宣戦"+wars+"回、奪われた村"+taken+"、保存した時に進行中の襲撃"+armies+")");
    }
    /** Without realms nothing may change, and with the most villages and realms a tick must stay short. */
    private static void quiet(){
        EconomyState a=world(),b=world();b.politics=new Realms();for(int i=0;i<Realms.TURN*10;i++){a.step();b.step();}
        if(!a.save().equals(b.save()))throw new IllegalStateException("A world without realms has changed");System.out.println("OK   国を作らなければ、交易と人口の計算は今までとまったく同じ");
        EconomyState d=new EconomyState();for(int i=0;i<Realms.MOST_VILLAGES;i++)d.addVillage(i%32*512,64,i/32*512,false,100);Realms r=new Realms();d.politics=r;long from=System.nanoTime();if(r.found(d,12,5)!=null)throw new IllegalStateException();double found=(System.nanoTime()-from)/1e6;
        List<Long> turns=new ArrayList<>();for(int t=1;t<=60;t++){for(int i=1;i<Realms.TURN;i++)d.step();long s=System.nanoTime();d.step();turns.add(System.nanoTime()-s);}turns.sort(null);r.check(d);
        System.out.printf(Locale.ROOT,"1000村、12国: 建国 %.0fms、期の変わり目の1ティック 中央 %.2fms 最大 %.2fms%n",found,turns.get(30)/1e6,turns.get(59)/1e6);
    }
    public static void main(String[] args){
        int turns=args.length>0?Integer.parseInt(args[0]):150,seeds=args.length>1?Integer.parseInt(args[1]):30;quiet();resume();
        System.out.printf("%d村、%d国、%d期、条件ごとに%d回の平均%n",SIDE*SIDE,REALMS,turns,seeds);
        System.out.println("条件 | 残った国 | 最大の国の村 | 宣戦 | 同盟 | 同盟の終わり | 奪われた村 | 撃退 | 戦争中の国 | 人口 | 最初の滅亡 | 残った国の範囲 | 1国が半分以上");
        for(Kind k:List.of(new Kind("同盟なし",false,false,0),new Kind("同盟あり、助けに行かない",true,false,0),new Kind("同盟あり、助けに行く",true,true,0),new Kind("さらに、強い国を嫌う",true,true,1),new Kind("さらに、強い国に対して団結する",true,true,2))){
            List<Outcome> all=new ArrayList<>(IntStream.range(0,seeds).parallel().mapToObj(i->run(k,1000+i,turns)).toList());java.util.function.ToDoubleFunction<java.util.function.ToDoubleFunction<Outcome>> m=f->all.stream().mapToDouble(f).average().orElse(0);
            System.out.printf(Locale.ROOT,"%s | %.1f | %.0f%% | %.1f | %.1f | %.1f | %.0f | %.0f | %.1f | %.0f | %.0f期 | %.0f-%.0f | %d/%d%n",k.name,m.applyAsDouble(Outcome::alive),m.applyAsDouble(Outcome::largest),m.applyAsDouble(Outcome::wars),m.applyAsDouble(Outcome::pacts),m.applyAsDouble(Outcome::broken),m.applyAsDouble(Outcome::conquests),m.applyAsDouble(Outcome::repelled),m.applyAsDouble(Outcome::atWar),m.applyAsDouble(Outcome::people),m.applyAsDouble(Outcome::firstFall),
                all.stream().mapToDouble(Outcome::alive).min().orElse(0),all.stream().mapToDouble(Outcome::alive).max().orElse(0),all.stream().filter(o->o.largest>=50).count(),seeds);
        }
    }
}
