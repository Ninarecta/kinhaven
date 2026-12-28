package kinhaven.build;

import kinhaven.Tr;
import kinhaven.core.CoreVillage;
import kinhaven.core.CoreVillages;
import kinhaven.core.Warehouses;
import kinhaven.family.FamilyKeeper;
import kinhaven.work.Goods;
import kinhaven.work.Role;
import kinhaven.work.Sites.Said;
import kinhaven.work.Settler;
import kinhaven.work.VillageLife;
import kinhaven.work.WorkBoard;
import kinhaven.work.WorkState;
import kinhaven.work.WorkerBody;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

/** Finds out what a village lacks and where it could stand, within what its owner allows. The carpenters themselves are in {@link VillageLife}. */
public final class Planner {
    private Planner(){}
    /** How often it is thought about, how long a refused building is not proposed again, and how long the next search for a place waits. */
    static final int EACH=100,REFUSED=24000,NO_PLACE=6000,GUEST=6000;
    /** Plants of the fields for each resident, and how far from the core buildings may stand. */
    static final int CROPS=18;
    /** Calls so many people to a village. Answers how many come. */
    public interface Invite {int call(ServerLevel l,CoreVillage v,int n);}
    public static Invite invite=(l,v,n)->0;

    public static void tick(ServerLevel l){
        long now=l.getGameTime();for(CoreVillage v:List.copyOf(CoreVillages.get(l).all()))if(v.active&&(now+v.id*7L)%EACH==0&&l.getChunkSource().getChunkNow(v.core.getX()>>4,v.core.getZ()>>4)!=null){widen(l,v,now);think(l,v,now);}
    }
    /** A village reaches farther with each stage, as far as there is no other one in the way. */
    static void widen(ServerLevel l,CoreVillage v,long now){
        int want=Works.REACH[Works.get(l).lead(l,v.id).stage];if(v.radius()>=want||now<v.widenAt)return;v.widenAt=now+1200;
        if(CoreVillages.get(l).widen(v,want,a->kinhaven.core.CoreContent.foreign(l,a)))tell(l,v,v.radius()<want?Tr.of("村の範囲が、村コアから%sブロックまで広がりました。近くにほかの村があるので、%sブロックまでは広がりません。",v.radius(),want):Tr.of("村の範囲が、村コアから%sブロックまで広がりました。",v.radius()));
    }
    public static void tell(ServerLevel l,CoreVillage v,String text){kinhaven.News.tell(l,v,text);}
    /** Residents one village may have. */
    public static int limit(ServerLevel l,int village){int cap=Works.get(l).of(village).rule(Works.CAP);return cap>0?cap:Math.max(WorkState.get(l).limit(),Works.PEOPLE[Works.get(l).lead(l,village).stage]);}
    /** People here and on their way, and beds which are left when everybody has one. */
    private static int people(CoreVillage v,WorkBoard b){return b.settlers().size()+v.coming;}
    private static long spare(ServerLevel l,CoreVillage v,WorkBoard b){
        VillageLife life=VillageLife.get(l);long without=b.settlers().stream().map(s->life.body(s.id)).filter(w->w!=null&&w.home()==null).count();return FamilyKeeper.freeBeds(l,v)-without-v.coming;
    }

    private static void think(ServerLevel l,CoreVillage v,long now){
        WorkBoard b=WorkState.get(l).board(v.id);if(b==null||b.settlers().isEmpty()||VillageLife.alarm.test(l,v.id))return;Works works=Works.get(l);Works.Village w=works.of(v.id);VillageLife life=VillageLife.get(l);
        if(w.plan==null&&!w.plans().isEmpty()){w.step();fresh(l,v,w);works.setDirty();}guests(l,v,b,w,life,now);if(w.plan!=null){if(w.plan.design(l)==null){w.plan=null;works.setDirty();}else waits(l,v,w.plan,life);return;}
        if(w.rule(Works.MODE)==Works.OFF){w.note=Tr.of("自動の建築は止めています。下のボタンで頼めます。");return;}
        Design.Kind want=want(l,v,b,w,life);w.times=want!=null&&want==w.wanted?w.times+1:1;w.wanted=want;
        // Fields and beds which were made just now are only seen after a while.
        if(want==null)return;if(w.times<4){w.note=Tr.of("村に足りない物を調べています。");return;}
        if(w.later[want.ordinal()]>now){if(w.note.isEmpty())w.note=Tr.of("%sは、しばらくしてからまた考えます。",want.label);return;}
        Works.Plan p=propose(l,v,w,want,now);if(p==null)return;p.allowed=w.rule(Works.MODE)==Works.AUTO;
        tell(l,v,p.allowed?Tr.of("%sを建て始めます。",words(l,p)):Tr.of("%sを建てたいそうです。村の画面 (N) の「建築」で決めてください。",words(l,p)));
    }
    /** Tells the owner once when something is lacking which nobody here can make. */
    private static void waits(ServerLevel l,CoreVillage v,Works.Plan p,VillageLife life){
        if(!p.real||!p.allowed)return;var lack=life.lacks(v).stream().filter(k->k.lack()>0&&!life.makes(v,k.item())).toList();if(lack.isEmpty()){p.told=false;return;}if(p.told)return;p.told=true;
        tell(l,v,Tr.of("%sの材料が足りません: %s。村の画面 (N) の「建築」の「材料の一覧」で、買ったり、多めに掘ったりできます。",words(l,p),lacking(lack,5)));
    }
    /** The first two of each kind are built of any logs and stones, so that a village gets going. */
    static final int CHEAP=2;
    /** Decides what the building is made of. */
    static Works.Plan setup(ServerLevel l,CoreVillage v,Works.Village w,Works.Plan p){
        Design d=Design.get(l,p.design);p.real=w.rule(Works.REAL)==1&&d!=null&&(d.kind==Design.Kind.HALL||d.kind==Design.Kind.PORT||w.built[d.kind.ordinal()]>=CHEAP);p.woods=java.util.Map.of();if(p.real&&w.rule(Works.TREES)==1)p.woods=Bill.replace(d,VillageLife.get(l).supplies(v));return p;
    }
    /** What the player has set long ago is built of what is right now. */
    private static void fresh(ServerLevel l,CoreVillage v,Works.Village w){Works.Plan p=w.plan;if(p!=null&&p.chosen&&p.over.isEmpty()&&p.given.isEmpty()&&p.done.isEmpty())setup(l,v,w,p);}
    /** What a village would have to pay for what it lacks for this one, in coins. */
    private static long price(Works.Village w,Design d,java.util.function.ToIntFunction<net.minecraft.world.item.Item> stock){
        if(w.rule(Works.TREES)==1)d=d.of(Bill.replace(d,stock));long n=0;for(var k:Bill.lacks(null,d,stock,false)){var x=kinhaven.trade.Wares.of(k.item());n+=k.lack()*(x==null?1000L:x.value());}return n;
    }
    /** What is lacked most, as far as it may be built. Null when nothing is. */
    private static Design.Kind want(ServerLevel l,CoreVillage v,WorkBoard b,Works.Village w,VillageLife life){
        int n=people(v,b),plants=life.plants(v.id);double room=life.room(v);w.note="";if(plants<0)return null;List<String> full=new ArrayList<>();
        for(Design.Kind k:new Design.Kind[]{Design.Kind.STORE,Design.Kind.FIELD,Design.Kind.HOUSE}){
            boolean lacks=switch(k){case STORE->room<1/6.0;case FIELD->plants<n*CROPS;case HOUSE->spare(l,v,b)<=0&&(n<limit(l,v.id)||spare(l,v,b)<0);case HALL,PORT->false;};if(!lacks)continue;
            if(w.built[k.ordinal()]>=w.rule(Works.HOUSES+k.ordinal())){full.add(k.label);continue;}return k;
        }
        w.note=!full.isEmpty()?Tr.of("%sが足りませんが、決めた数まで建てたので待っています。",Tr.join(Tr.of("と"),full)):n>=limit(l,v.id)?Tr.of("住民が上限の%s人なので、今は何も建てません。",limit(l,v.id)):Tr.of("今は、足りない建物はありません。");return null;
    }
    private static void guests(ServerLevel l,CoreVillage v,WorkBoard b,Works.Village w,VillageLife life,long now){
        int n=people(v,b);if(w.rule(Works.GUESTS)==0||v.coming>0||n>=limit(l,v.id)||spare(l,v,b)<=0||life.meals(v)<(n+1)*2){if(w.guestAt!=0){w.guestAt=0;Works.get(l).setDirty();}return;}
        if(w.guestAt==0||w.guestAt>now+GUEST)w.guestAt=now+GUEST;else if(now>=w.guestAt){w.guestAt=0;if(invite.call(l,v,1)>0)tell(l,v,Tr.of("空いている家があると聞いて、新しい住民が1人来ます。"));}Works.get(l).setDirty();
    }

    /** Looks for a place for one of this kind. Null when there is none. */
    private static Works.Plan propose(ServerLevel l,CoreVillage v,Works.Village w,Design.Kind kind,long now){
        List<Design> of=new ArrayList<>(Design.of(l,kind));
        if(kind==Design.Kind.HOUSE){
            int chosen=w.rule(Works.STYLE);Design own=chosen<Blueprints.STYLE?null:Blueprints.get(l).design(l,chosen-Blueprints.STYLE);String style=chosen<Design.STYLES.size()?Design.STYLES.get(chosen):"";if(own!=null)of=List.of(own);else if(of.stream().anyMatch(d->d.label.equals(style)))of.removeIf(d->!d.label.equals(style));
            // One after the other; where a village has a wide choice, each house looks different from the last.
            else{of.removeIf(Design::own);java.util.Collections.rotate(of,-(w.turn%of.size()));
                // Built of what they show, those which the village has hardly anything for come last.
                if(w.rule(Works.REAL)==1&&w.built[kind.ordinal()]>=CHEAP){var stock=VillageLife.get(l).supplies(v);var price=new java.util.HashMap<Design,Long>();for(Design d:of)price.put(d,price(w,d,stock));long least=java.util.Collections.min(price.values());of.sort(java.util.Comparator.comparing(d->price.get(d)>least*3/2+20));}}
        }
        Land land=land(l,v,w);for(Design d:of){BlockPos o=land.lot(d.w,d.d);if(o==null)continue;w.plan=setup(l,v,w,new Works.Plan(d.id,o));w.note="";Works.get(l).setDirty();return w.plan;}
        w.later[kind.ordinal()]=now+NO_PLACE;Design one=of.size()==1?of.getFirst():null;w.note=Tr.of("%sを建てられる、%s平らで何もない場所が見つかりません。%s",one!=null&&one.own()?Tr.of("「%s」",one.label):kind.label,one!=null&&one.own()?Tr.of("東西%s、南北%sブロックの、",one.w,one.d):"",w.area!=null?Tr.of("測量の縄で、範囲を広げてください。"):Tr.of("村コアの近くに、土地を空けてください。"));Works.get(l).setDirty();return null;
    }
    private static Land land(ServerLevel l,CoreVillage v,Works.Village w){
        int[] a=Land.around(v.core,v.radius());if(w.area!=null)a=new int[]{Math.max(a[0],w.area[0]),Math.max(a[1],w.area[1]),Math.min(a[2],w.area[2]),Math.min(a[3],w.area[3])};
        // One more row, to look at the ground in front of the door.
        a[3]++;Land land=new Land(l,v.core,a).avoid(v).steep(Land.HILL);for(int[] r:w.refused)land.take(r[0],r[1],r[2],r[3]);lots(l,w,land);return land;
    }
    /** Keeps everything free which is planned already. */
    static void lots(ServerLevel l,Works.Village w,Land land){for(Works.Plan p:w.plans()){Design d=p.design(l);if(d!=null)land.take(p.corner.getX(),p.corner.getZ(),p.corner.getX()+d.w-1,p.corner.getZ()+d.d-1);}}
    private static void refuse(ServerLevel l,Works.Village w,Works.Plan p){Design d=p.design(l);if(d==null)return;w.refused.add(new int[]{p.corner.getX(),p.corner.getZ(),p.corner.getX()+d.w-1,p.corner.getZ()+d.d-1});if(w.refused.size()>16)w.refused.removeFirst();}
    /** Somewhere else. The permission stays. */
    private static boolean move(ServerLevel l,CoreVillage v,Works.Village w,boolean allowed){
        Works.Plan old=w.plan;refuse(l,w,old);Design d=old.design(l);w.plan=null;Works.Plan p=null;Land land=land(l,v,w);BlockPos o=d==null?null:land.lot(d.w,d.d);if(o!=null)p=w.plan=setup(l,v,w,new Works.Plan(d.id,o));else if(d!=null)p=propose(l,v,w,d.kind,l.getGameTime());
        // Every other place was looked at: the next round begins with all of them.
        if(p==null)w.refused.clear();else p.allowed=allowed;Works.get(l).setDirty();return p!=null;
    }

    // ---- while it is built ----
    /** Clears the ground when it is still free. False when somebody has used it meanwhile, or nobody finds a way: then another place is looked for. */
    public static boolean level(ServerLevel l,CoreVillage v,Works.Plan p){
        if(!p.over.isEmpty()){Halls.strip(l,v,p);p.ready=true;Works.get(l).setDirty();return true;}
        Works.Village w=Works.get(l).of(v.id);Design d=p.design(l);BlockPos o=p.corner;Land land=d.sea()!=null?null:/* A place which the player chose may be far above or below the core. */new Land(l,p.kept()?o:v.core,new int[]{o.getX(),o.getZ(),o.getX()+d.w-1,o.getZ()+d.d-1}).steep(Land.HILL);
        if(land==null){if(!Halls.floats(l,d,o)){elsewhere(l,v);return false;}p.ready=true;Works.get(l).setDirty();return true;}
        if(!land.free(o,d.w,d.d)){elsewhere(l,v);return false;}
        land.level(o,d.w,d.d,Math.max(d.high,Land.HIGH),at->VillageLife.get(l).salvage(v.id,at));p.ready=true;Works.get(l).setDirty();return true;
    }
    private static void elsewhere(ServerLevel l,CoreVillage v){
        Works.Village w=Works.get(l).of(v.id);String was=words(l,w.plan);
        if(w.plan.kept()){
            if(w.plan.chosen&&w.plan.over.isEmpty()){Works.Plan p=w.plan;boolean plan=!p.paper.isEmpty();w.step();paper(l,v,p);tell(l,v,plan?Tr.of("%sの場所が使えなくなったので、設計図を倉庫に戻しました。",was):Tr.of("%sの場所が使えなくなったので、やめました。場所を決め直してください。",was));Works.get(l).setDirty();return;}
            // The player has chosen the place: only near to it, or else the blueprint comes back.
            Works.Plan p=w.plan;p.lost=0;if(!p.over.isEmpty()){tell(l,v,Tr.of("%sへ行く道が見つかりません。",was));return;}Works.Plan then=w.next;w.plan=null;w.next=null;Design from=p.design(l);Said s=Goods.item(p.paper) instanceof PlanItem i?Halls.place(l,v,p.corner.offset(from.w/2,0,from.d/2),i):new Said(false,"");w.next=then;if(s.done()&&!w.plan.corner.equals(p.corner))tell(l,v,Tr.of("%sの場所が使えなくなりました。%s",was,s.text()));else if(!s.done()){paper(l,v,p);tell(l,v,Tr.of("%sの場所が使えなくなったので、設計図を倉庫に戻しました。",was));}Works.get(l).setDirty();return;
        }
        if(move(l,v,w,true))tell(l,v,Tr.of("%sの場所が使えなくなったので、%s に変えます。",was,place(w.plan)));else tell(l,v,Tr.of("%sは、場所が使えなくなったのでやめました。",was));
    }
    /** Told when nobody finds a way to the place. */
    public static void unreachable(ServerLevel l,CoreVillage v,Works.Plan p){
        if(++p.lost<6||p.ready)return;if(!p.kept()||!p.over.isEmpty()){elsewhere(l,v);return;}
        // A few steps to the side there is no way either: the player hears why, and gets the blueprint back.
        Works.Village w=Works.get(l).of(v.id);String was=words(l,p);w.step();boolean plan=!p.paper.isEmpty();paper(l,v,p);tell(l,v,!plan?Tr.of("%sへ、大工が歩いて行ける道がないので、やめました。階段や橋で道をつなぐか、別の場所を選んでください。",was):Tr.of("%sへ、大工が歩いて行ける道がありません。設計図を倉庫に戻しました。階段や橋で道をつなぐか、別の場所を選んでください。",was));Works.get(l).setDirty();
    }
    /** One place at the edge of the lot, to stand there. */
    public static BlockPos stand(ServerLevel l,Works.Plan p,int x,int z){
        BlockPos at=p.corner.offset(x,1,z);if(p.ready&&p.design(l).sea()==null)return at;for(int dy=Land.HILL;dy>=-Land.HILL;dy--){BlockPos q=at.above(dy);if(l.getBlockState(q.below()).isFaceSturdy(l,q.below(),net.minecraft.core.Direction.UP)&&l.getBlockState(q).getCollisionShape(l,q).isEmpty())return q;}return at;
    }
    /** Puts one piece where it belongs. 1: it stands now. 0: a player is in the way. -1: something else was built there, which stays. */
    public static int place(ServerLevel l,Works.Plan p,Design d,int i,BlockPos aside){
        Design.Piece q=d.pieces.get(i);BlockPos[] at={p.corner.offset(q.at()),q.otherAt()==null?null:p.corner.offset(q.otherAt())};var states=new net.minecraft.world.level.block.state.BlockState[]{q.state(),q.other()};
        for(BlockPos x:at)if(x!=null&&!kinhaven.work.Sites.wild(l.getBlockState(x))&&!(d.sea()!=null&&l.getBlockState(x).canBeReplaced())){p.done.set(i);return -1;}
        for(int k=0;k<2;k++){
            if(at[k]==null)continue;var shape=states[k].getCollisionShape(l,at[k]);if(shape.isEmpty())continue;var box=shape.bounds().move(at[k]);
            for(var e:l.getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class,box)){if(e instanceof net.minecraft.world.entity.player.Player)return 0;e.teleportTo(aside.getX()+.5,aside.getY(),aside.getZ()+.5);}
        }
        // Neighbours are not told: a door or a torch would fall off a house which is only half there.
        for(int k=0;k<2;k++)if(at[k]!=null)l.setBlock(at[k],states[k],Block.UPDATE_CLIENTS|Block.UPDATE_KNOWN_SHAPE);
        if(q.state().is(Blocks.WATER))l.playSound(null,at[0],net.minecraft.sounds.SoundEvents.BUCKET_EMPTY,net.minecraft.sounds.SoundSource.BLOCKS,.7F,.9F);else q.state().getSounds(l).placeSound().ifPresent(x->l.playSound(null,at[0],x.value(),net.minecraft.sounds.SoundSource.BLOCKS,.7F,.9F));p.done.set(i);return 1;
    }
    /** The last block stands. */
    public static void finish(ServerLevel l,CoreVillage v,Works.Plan p){
        Works.Village w=Works.get(l).of(v.id);Design d=p.design(l);if(d.kind==Design.Kind.STORE)for(BlockPos c:d.chests){BlockPos at=p.corner.offset(c);if(CoreVillages.get(l).ownerOfStore(at)==null)Warehouses.get(l).toggle(at,v.owner,true);}
        if(p.over.isEmpty()){w.built[d.kind.ordinal()]++;if(d.kind==Design.Kind.HOUSE)w.turn++;}if(d.kind==Design.Kind.HALL){w.hall=p.corner;w.face=d.turn;w.level=Math.max(w.level,d.better()?2:1);Works.Village lead=Works.get(l).lead(l,v.id);lead.level=Math.max(lead.level,w.level);}if(d.kind==Design.Kind.PORT)Halls.launch(l,w,p,d);Halls.clear();w.step();fresh(l,v,w);w.refused.clear();Works.get(l).setDirty();if(p.real)refund(l,v,p,d);tell(l,v,Tr.of("%sが完成しました。%s",words(l,p),d.kind==Design.Kind.HOUSE?Tr.of("ベッドは%s台です。",d.beds.size()):d.kind==Design.Kind.HALL&&w.stage<w.level?Tr.of("村の画面 (N) の「建築」で、「%s」にできます。",Halls.STAGES[w.stage+1]):d.kind==Design.Kind.PORT?Tr.of("隊商を送る時に、「運び方」で選べます。"):""));
    }

    // ---- choices of the owner; the caller has checked whose village it is ----
    public static final int ALLOW=0,ELSEWHERE=1,REFUSE=2;
    /** Tells one plan from the next; 0 without one. */
    public static int number(ServerLevel l,CoreVillage v){return number(Works.get(l).plan(v.id));}
    static int number(Works.Plan p){return p==null?0:p.corner.hashCode()*31+p.design.hashCode();}
    /** {@code rules}: all of them, and behind them, as the player saw them before. What somebody else changed meanwhile stays. */
    public static Said rules(ServerLevel l,CoreVillage v,int[] rules){
        int[] here=Works.get(l).of(v.id).rules;if(rules.length==2*here.length){int[] r=here.clone();for(int i=0;i<r.length;i++)if(rules[i]!=rules[i+r.length])r[i]=rules[i];rules=r;}
        int[] r=Works.valid(rules);if(r==null)return new Said(false,Tr.of("知らない設定です。"));Works.Village w=Works.get(l).of(v.id);int style=r[Works.STYLE];if(style>=Blueprints.STYLE&&!Blueprints.get(l).owns(v.owner,style-Blueprints.STYLE))return new Said(false,Tr.of("その家は、もう登録されていません。"));boolean other=style!=w.rule(Works.STYLE),raids=r[Works.RAIDS]!=w.rule(Works.RAIDS),away=r[Works.AWAY]!=w.rule(Works.AWAY),real=r[Works.REAL]!=w.rule(Works.REAL),trees=r[Works.TREES]!=w.rule(Works.TREES);boolean on=r[Works.MODE]!=Works.OFF&&w.rule(Works.MODE)==Works.OFF;w.rules=r;if(on)java.util.Arrays.fill(w.later,0);Works.get(l).setDirty();
        if(w.plan!=null&&!w.plan.allowed&&r[Works.MODE]==Works.AUTO)w.plan.allowed=true;
        if(raids)return new Said(true,kinhaven.raid.Might.about(l,v));
        if(away)return new Said(true,r[Works.AWAY]==1?Tr.of("あなたが離れていても、このワールドにいる間は、この村が動き続けます。同時に動くのは、1人につき%s つの村までです。",kinhaven.Away.MOST):Tr.of("あなたが離れている間、この村は止まります。近づくと、また動きます。"));
        if(real||trees){
            boolean begun=w.plan!=null&&(!w.plan.done.isEmpty()||!w.plan.given.isEmpty());if(w.plan!=null&&!begun)setup(l,v,w,w.plan);String from=begun?Tr.of(" 今建てている物の、次からです。"):"";
            if(real)return new Said(true,r[Works.REAL]==1?Tr.of("建物を、見た目と同じ種類、同じ数の材料で建てます。家、倉庫、畑のそれぞれ最初の%sつは、少ない材料で建てます。%s",CHEAP,from):Tr.of("建物を、原木と丸石だけで建てます。%s",from));
            return new Said(true,(r[Works.TREES]==1?Tr.of("足りない種類の木は、倉庫に一番多い木に変えて建てます。"):Tr.of("木は、見た目どおりの種類を使います。"))+from);
        }
        Design own=!other?null:style>=Blueprints.STYLE?Blueprints.get(l).design(l,style-Blueprints.STYLE):Design.of(l,Design.Kind.HOUSE).stream().filter(d->d.own()&&d.label.equals(Design.STYLES.get(style))).findFirst().orElse(null);return new Said(true,own==null?"":Tr.of("「%s」: %s",own.label,about(own)));
    }
    public static Said decide(ServerLevel l,CoreVillage v,int what){
        Works.Village w=Works.get(l).of(v.id);Works.Plan p=w.plan;if(p==null)return new Said(false,Tr.of("今は、建てる予定がありません。"));Works.get(l).setDirty();
        switch(what){
            case ALLOW->{if(p.allowed)return new Said(false,Tr.of("もう許可しています。"));p.allowed=true;return new Said(true,Tr.of("%sを建てることにしました。",words(l,p)));}
            case ELSEWHERE->{if(p.chosen&&p.over.isEmpty())return new Said(false,Tr.of("あなたが決めた場所に建てます。変えるには、やめてから、場所を決め直してください。"));if(p.kept())return new Said(false,p.over.isEmpty()?Tr.of("設計図で建てる物は、決めた場所に建てます。移すには、やめてから、設計図を使い直してください。"):Tr.of("今ある建物を良くするので、場所は変えられません。"));if(p.ready)return new Said(false,Tr.of("もう建て始めているので、移せません。"));boolean was=p.allowed;return move(l,v,w,was)?new Said(true,Tr.of("場所を %s に変えました。",place(w.plan))):new Said(false,Tr.of("ほかに建てられる場所が見つかりません。土地を空けるか、範囲を広げてください。"));}
            case REFUSE->{
                if(!p.over.isEmpty()&&p.ready)return new Said(false,Tr.of("もう屋根を外したので、でき上がるまで続けます。"));
                Design d=p.design(l);w.step();if(d==null)return new Said(true,Tr.of("やめました。"));if(!p.kept())w.later[d.kind.ordinal()]=l.getGameTime()+REFUSED;if(p.done.isEmpty()||!p.ready)paper(l,v,p);int back=refund(l,v,p,d);if(!p.over.isEmpty())return new Said(true,Tr.of("建物を良くするのをやめました。%s",back>0?Tr.of("残った材料%s個を倉庫に戻しました。",back):""));
                return new Said(true,Tr.of("%sを建てるのをやめました。%s%s",d.kind==Design.Kind.PORT?d.label:d.kind.label,p.done.isEmpty()?"":Tr.of("建てた所はそのまま残ります。"),back>0?Tr.of("残った材料%s個を倉庫に戻しました。",back):""));
            }
            default->{return new Said(false,Tr.of("知らない命令です。"));}
        }
    }
    /** The blueprint can be used again. */
    static void paper(ServerLevel l,CoreVillage v,Works.Plan p){if(!p.paper.isEmpty()){var i=Goods.item(p.paper);if(store(l,v,i,1)>0)Block.popResource(l,v.core.above(),new net.minecraft.world.item.ItemStack(i));p.paper="";Warehouses.get(l).refresh(v);}}
    /** What came out of a building goes to the warehouses. */
    static void give(ServerLevel l,CoreVillage v,java.util.Map<net.minecraft.world.item.Item,Integer> back,boolean ours){
        WorkBoard b=WorkState.get(l).boardOrCreate(v.id);back.forEach((i,n)->{if(ours)b.used.merge(Goods.key(i),(long)-n,Long::sum);int left=store(l,v,i,n);for(;left>0;left-=i.getDefaultMaxStackSize())Block.popResource(l,v.core.above(),new net.minecraft.world.item.ItemStack(i,Math.min(i.getDefaultMaxStackSize(),left)));});Warehouses.get(l).refresh(v);WorkState.get(l).setDirty();
    }
    /** What was brought, but not used yet. */
    private static int refund(ServerLevel l,CoreVillage v,Works.Plan p,Design d){
        WorkBoard b=WorkState.get(l).boardOrCreate(v.id);int back=0,all=Math.max(1,d.pieces.size());
        if(p.real){
            for(var e:Bill.rest(p).entrySet()){int left=e.getValue();back+=left;b.used.merge(Goods.key(e.getKey()),(long)-left,Long::sum);left=store(l,v,e.getKey(),left);for(;left>0;left-=64)Block.popResource(l,v.core.above(),new net.minecraft.world.item.ItemStack(e.getKey(),Math.min(64,left)));}
            p.paid.clear();if(back>0){Warehouses.get(l).refresh(v);WorkState.get(l).setDirty();}return back;
        }
        // Of a house of a player exactly what is not in its walls yet.
        int[] rest=d.own()?p.rest(d):null;if(rest!=null){rest[0]/=8;rest[1]/=2;}
        for(var e:p.given.entrySet()){
            int n=(int)((long)e.getValue()*(all-p.done.cardinality())/all);if(rest!=null){int k=VillageLife.kind(Goods.item(e.getKey()));n=Math.min(rest[k],e.getValue());rest[k]-=n;}int left=n;if(n<=0)continue;var item=Goods.item(e.getKey());for(var s:v.stores().values())if(left>0&&l.getChunkSource().getChunkNow(s.pos.getX()>>4,s.pos.getZ()>>4)!=null&&l.getBlockEntity(s.pos) instanceof Container c)left=Goods.put(c,item,left);
            if(left>0)Block.popResource(l,v.core.above(),new net.minecraft.world.item.ItemStack(item,left));b.used.merge(e.getKey(),(long)-n,Long::sum);back+=n;
        }
        if(back>0){Warehouses.get(l).refresh(v);WorkState.get(l).setDirty();}return back;
    }
    /** Answers how many found no room. */
    private static int store(ServerLevel l,CoreVillage v,net.minecraft.world.item.Item i,int n){for(var s:v.stores().values())if(n>0&&l.getChunkSource().getChunkNow(s.pos.getX()>>4,s.pos.getZ()>>4)!=null&&l.getBlockEntity(s.pos) instanceof Container c)n=Goods.put(c,i,n);return n;}
    /** More trees and more stone for this building than the usual goal, or not. */
    public static Said dig(ServerLevel l,CoreVillage v){
        Works.Plan p=Works.get(l).plan(v.id);if(p==null||!p.real)return new Said(false,Tr.of("今は、材料を数える建物がありません。"));Works.get(l).setDirty();if(p.dig){p.dig=false;return new Said(true,Tr.of("いつもの数までにしました。"));}p.dig=true;
        var sites=kinhaven.work.Sites.get(l);List<String> no=new ArrayList<>();for(boolean wood:new boolean[]{true,false}){var s=sites.find(v.id,wood);if(s==null||s.finished||s.paused)no.add((wood?Tr.of("伐採場"):Tr.of("採掘場"))+(s==null?Tr.of("がありません"):s.paused?Tr.of("が休みです"):Tr.of("は終わっています")));}
        return new Said(true,Tr.of("足りない原木と丸石を、いつもの数より多く集めます。%s",no.isEmpty()?"":Tr.of("%s。「生産」で決めてください。",Tr.join(Tr.of("。"),no))));
    }
    /** The player wants one now, whatever the village thinks of it. */
    public static Said order(ServerLevel l,CoreVillage v,int kind){
        if(kind<0||kind>=Design.Kind.values().length||kind>=Design.Kind.HALL.ordinal())return new Said(false,Tr.of("知らない建物です。"));Works.Village w=Works.get(l).of(v.id);if(w.plan!=null&&w.plan.allowed)return new Said(false,Tr.of("今の建築が終わってから頼んでください。"));
        Works.Plan old=w.plan;w.plan=null;Works.Plan p=propose(l,v,w,Design.Kind.values()[kind],l.getGameTime());if(p==null){w.plan=old;return new Said(false,w.note);}p.allowed=true;return new Said(true,Tr.of("%sを建てることにしました。",words(l,p)));
    }
    /** Two corners; null for anywhere. */
    public static Said area(ServerLevel l,CoreVillage v,BlockPos a,BlockPos b){
        Works.Village w=Works.get(l).of(v.id);Works.get(l).setDirty();java.util.Arrays.fill(w.later,0);w.refused.clear();boolean waits=w.plan!=null&&!w.plan.ready;
        if(a==null){w.area=null;return new Said(true,Tr.of("村の中なら、どこにでも建ててよいことにしました。"));}
        int[] n={Math.min(a.getX(),b.getX()),Math.min(a.getZ(),b.getZ()),Math.max(a.getX(),b.getX()),Math.max(a.getZ(),b.getZ())};String no=small(l,n[2]-n[0]+1,n[3]-n[1]+1);if(no!=null)return new Said(false,no);w.area=n;
        // What was planned outside of it moves in.
        if(waits){Design d=w.plan.design(l);BlockPos o=w.plan.corner;if(d!=null&&(o.getX()<n[0]||o.getZ()<n[1]||o.getX()+d.w-1>n[2]||o.getZ()+d.d-1>n[3]))move(l,v,w,w.plan.allowed);}
        return new Said(true,Tr.of("住民が家などを建ててよい範囲を、%s×%sにしました。",n[2]-n[0]+1,n[3]-n[1]+1));
    }
    /** Why an area is of no use, or null. */
    public static String small(ServerLevel l,int wx,int wz){int w=Design.all(l).stream().filter(x->x.kind!=Design.Kind.PORT).mapToInt(d->d.w).min().orElse(9),d=Design.all(l).stream().filter(x->x.kind!=Design.Kind.PORT).mapToInt(x->x.d).min().orElse(9);return wx<w||wz<d?Tr.of("建物には、東西%s、南北%sブロックは要ります。",w,d):null;}

    // ---- in words ----
    private static String place(Works.Plan p){return "X "+p.corner.getX()+" Z "+p.corner.getZ();}
    static String words(ServerLevel l,Works.Plan p){Design d=p.design(l);return d==null?Tr.of("建物"):Tr.of("%s ##建物と場所",d.kind==Design.Kind.PORT?d.label+" ("+place(p)+")":d.kind.label+" ("+(d.kind==Design.Kind.HOUSE||d.better()?Tr.of("%s、",d.label):"")+place(p)+")");}
    private static String cost(Design d){List<String> out=new ArrayList<>();if(d.cost[0]>0)out.add(Tr.of("原木%s個",d.cost[0]));if(d.cost[1]>0)out.add(Tr.of("丸石%s個",d.cost[1]));if(d.cost[2]>0)out.add(Tr.of("小麦の種%s個",d.cost[2]));if(!d.extra.isEmpty())out.add(list(d.extra));return Tr.list(out);}
    /** Most of all first; not all of them, where there are many. */
    private static String list(java.util.Map<net.minecraft.world.item.Item,Integer> m){return Tr.list(m.entrySet().stream().sorted(java.util.Map.Entry.<net.minecraft.world.item.Item,Integer>comparingByValue().reversed()).limit(8).map(e->Tr.of("%s%s個",Tr.of(new net.minecraft.world.item.ItemStack(e.getKey()).getHoverName()),e.getValue())).toList())+(m.size()>8?Tr.of("、ほか%s種類",m.size()-8):"");}
    private static String name(net.minecraft.world.item.Item i){return Tr.of(new net.minecraft.world.item.ItemStack(i).getHoverName());}
    private static String lacking(List<Bill.Lack> m,int most){return Tr.list(m.stream().limit(most).map(k->Tr.of("%sあと%s個",name(k.item()),k.lack())).toList())+(m.size()>most?Tr.of("、ほか%s種類",m.size()-most):"");}
    /** All of it, however much is there already. */
    static String cost(Works.Plan p,Design d){if(!p.real)return cost(d);var m=new java.util.HashMap<net.minecraft.world.item.Item,Integer>();for(var k:Bill.lacks(null,d,i->0,true))m.put(k.item(),k.need());return list(m);}
    /** Size, beds and material of a house. */
    public static String about(Design d){return Tr.of("広さ%s×%s、ベッド%s台。材料は%sです。",d.w-2,d.d-2,d.beds.size(),cost(d));}
    /** What goes on, for the screen. */
    public static String progress(ServerLevel l,CoreVillage v){
        Works.Village w=Works.get(l).of(v.id);Works.Plan p=w.plan;WorkBoard b=WorkState.get(l).board(v.id);if(b==null||b.settlers().isEmpty())return Tr.of("建てる住民がいません。");Design d=p==null?null:p.design(l);
        if(d==null)return w.rule(Works.MODE)==Works.OFF?Tr.of("自動の建築は止めています。下のボタンで頼めます。"):w.note.isEmpty()?Tr.of("村に足りない物を調べています。"):w.note;String what=d.kind==Design.Kind.PORT?d.label+"  "+place(p):d.kind.label+(d.kind==Design.Kind.HOUSE?Tr.of(" (%s、ベッド%s台)",d.label,d.beds.size()):d.better()?" ("+d.label+")":"")+"  "+place(p);
        if(!p.allowed)return Tr.of("%s に建てたいそうです。材料は%sです。",what,cost(p,d));VillageLife life=VillageLife.get(l);int n=b.settlers().size();
        String how=d.kind!=Design.Kind.FIELD&&life.meals(v)<n*2?Tr.of("食べ物が足りないので、収穫の合間に進めます。"):!p.ready?d.sea()!=null?Tr.of("水辺へ行きます。"):p.over.isEmpty()?Tr.of("土地をならしに行きます。"):Tr.of("今の屋根を外しに行きます。"):Tr.of("できた所 %s%%。",p.done.cardinality()*100/d.pieces.size());
        if(p.real){var lack=life.lacks(v).stream().filter(k->k.lack()>0).toList();if(!lack.isEmpty())how+=Tr.of("材料待ち: %s%s",lacking(lack,2),life.masonry(v).isEmpty()?"":Tr.of("。%s",life.masonry(v)));}
        else if(p.ready){List<String> lack=new ArrayList<>();String[] names={Tr.of("原木"),Tr.of("丸石"),Tr.of("種")};for(int i=0;i<3;i++)if(p.missing(d,i)>0&&life.stock(v,i)<=keep(w,i))lack.add(Tr.of("%sあと%s個",names[i],p.missing(d,i)));if(d.own()){var more=new java.util.HashMap<net.minecraft.world.item.Item,Integer>();for(int i=0;i<d.pieces.size();i++)if(!p.done.get(i)&&d.item(i)!=null)more.merge(d.item(i),d.count(i),Integer::sum);more.replaceAll((i,k)->k-life.stock(v,i));more.values().removeIf(k->k<=0);if(!more.isEmpty())lack.add(list(more));}if(!lack.isEmpty())how+=Tr.of("材料待ち: %s%s",Tr.list(lack),w.rule(Works.LOGS)+w.rule(Works.STONES)>0?Tr.of(" (倉庫に残す分は使いません)"):"");}
        return Tr.of("%s。%s",what,how);
    }
    public static kinhaven.desk.DeskPayloads.Growth growth(ServerLevel l,CoreVillage v){
        Works.Village w=Works.get(l).of(v.id);return new kinhaven.desk.DeskPayloads.Growth(w.rules.clone(),w.plan==null?0:!w.plan.allowed?1:!w.plan.ready?2:3,w.area!=null,progress(l,v),w.built.clone(),Blueprints.get(l).of(v.owner).stream().map(i->new kinhaven.desk.DeskPayloads.House(Blueprints.STYLE+i,Blueprints.get(l).design(l,i).label)).toList(),needs(l,v),w.plan!=null&&w.plan.dig,number(l,v));
    }
    /** The list of material, for the screen. */
    private static List<kinhaven.desk.DeskPayloads.Need> needs(ServerLevel l,CoreVillage v){
        VillageLife life=VillageLife.get(l);List<kinhaven.desk.DeskPayloads.Need> out=new ArrayList<>();for(var k:life.lacks(v)){if(out.size()>=60)break;int coming=kinhaven.trade.TradeKeeper.coming(l,v,k.item());var q=k.lack()>coming?kinhaven.trade.TradeKeeper.quote(l,v,k.item()):null;out.add(new kinhaven.desk.DeskPayloads.Need(Goods.key(k.item()),k.need(),k.lack(),coming,q==null?0:q.price(),life.makes(v,k.item())));}return out;
    }
    /** Sends a caravan for what is lacking of this. */
    public static Said buy(ServerLevel l,CoreVillage v,net.minecraft.world.item.Item i){
        for(var k:VillageLife.get(l).lacks(v))if(k.item()==i){int n=k.lack()-kinhaven.trade.TradeKeeper.coming(l,v,i);return n<=0?new Said(false,k.lack()<=0?Tr.of("もう足りています。"):Tr.of("もう買いに行っています。")):kinhaven.trade.TradeKeeper.buy(l,v,i,n);}return new Said(false,Tr.of("その材料は、もう要りません。"));
    }
    /** Two corners of what is planned, or else of where buildings may stand. Null without either. */
    public static BlockPos[] outline(ServerLevel l,int village){
        Works.Village w=Works.get(l).of(village);Design d=w.plan==null?null:w.plan.design(l);if(d!=null)return new BlockPos[]{w.plan.corner.above(),w.plan.corner.offset(d.w-1,1,d.d-1)};return w.area==null?null:new BlockPos[]{new BlockPos(w.area[0],0,w.area[1]),new BlockPos(w.area[2],0,w.area[3])};
    }
    /** How much of the material stays in the warehouses. */
    public static int keep(Works.Village w,int kind){return kind==0?w.rule(Works.LOGS):kind==1?w.rule(Works.STONES):0;}
}
