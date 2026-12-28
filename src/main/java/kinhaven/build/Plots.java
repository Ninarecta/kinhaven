package kinhaven.build;

import kinhaven.Tr;
import kinhaven.build.PlotPayloads.Aim;
import kinhaven.build.PlotPayloads.Ask;
import kinhaven.build.PlotPayloads.Choice;
import kinhaven.build.PlotPayloads.Choices;
import kinhaven.build.PlotPayloads.Due;
import kinhaven.build.PlotPayloads.Shape;
import kinhaven.build.PlotPayloads.View;
import kinhaven.core.CoreVillage;
import kinhaven.core.CoreVillages;
import kinhaven.work.Goods;
import kinhaven.work.Sites;
import kinhaven.work.Sites.Said;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.levelgen.Heightmap;

/** Buildings which stand exactly where the player has set them, and with their way in on the side which the player wants. Everything else is looked for by {@link Planner}. */
public final class Plots {
    private Plots(){}
    /** So far from the best level a building may be lifted, and so far from the player its place may be. */
    public static final int LIFT=5;private static final int FAR=96;
    private static final Map<UUID,Long> ASKED=new HashMap<>();
    public static void init(){
        PayloadTypeRegistry.serverboundPlay().register(Ask.TYPE,Ask.CODEC);PayloadTypeRegistry.serverboundPlay().register(Aim.TYPE,Aim.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(Choices.TYPE,Choices.CODEC);PayloadTypeRegistry.clientboundPlay().register(Shape.TYPE,Shape.CODEC);PayloadTypeRegistry.clientboundPlay().register(View.TYPE,View.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(Ask.TYPE,(a,c)->{var o=answer(c.player(),a);if(o!=null)send(c.player(),o);});
        ServerPlayNetworking.registerGlobalReceiver(Aim.TYPE,(a,c)->{View v=aim(c.player(),a);if(v!=null)send(c.player(),v);});
        ServerLifecycleEvents.SERVER_STOPPED.register(s->ASKED.clear());
    }
    private static void send(ServerPlayer p,CustomPacketPayload o){if(ServerPlayNetworking.canSend(p,o.type()))ServerPlayNetworking.send(p,o);}
    private static boolean may(CoreVillage v,ServerPlayer p){return v.may(p.getUUID())||p.canUseGameMasterBlocks();}

    // ---- what there is ----
    /** What may be asked for without a blueprint. */
    private static Design known(ServerLevel l,CoreVillage v,String id){
        Design d=Design.turn(id)==0?Design.get(l,id):null;if(d==null||d.better()||d.kind==Design.Kind.HALL||d.kind==Design.Kind.PORT)return null;
        if(!id.startsWith(Blueprints.PREFIX))return d;try{return Blueprints.get(l).owns(v.owner,Integer.parseInt(id.substring(Blueprints.PREFIX.length())))?d:null;}catch(NumberFormatException e){return null;}
    }
    public static CustomPacketPayload answer(ServerPlayer p,Ask a){
        ServerLevel l=p.level().getServer().overworld();
        if(a.what()==PlotPayloads.SHAPE){
            CoreVillage v=CoreVillages.get(l).byId(a.village());Design d=v!=null?known(l,v,a.design()):null;if(d==null)for(PlanItem i:PlanItem.ALL)if(i.design.equals(a.design())&&p.isHolding(i))d=Design.get(l,i.design);return d==null?null:shape(d);
        }
        CoreVillage v=CoreVillages.get(l).byId(a.village());if(v==null||!v.active||!may(v,p))return null;Said said=a.what()==PlotPayloads.DROP?drop(l,v,a.number()):new Said(true,"");return choices(l,v,said);
    }
    public static Shape shape(Design d){
        int n=0;for(var q:d.pieces)n+=q.otherAt()==null?1:2;int[] at=new int[n],states=new int[n];int i=0;for(var q:d.pieces){at[i]=Shape.pack(q.at());states[i++]=Block.getId(q.state());if(q.otherAt()!=null){at[i]=Shape.pack(q.otherAt());states[i++]=Block.getId(q.other());}}
        return new Shape(d.id,d.label,d.w,d.d,d.high,d.sea()!=null,at,states);
    }
    static Choices choices(ServerLevel l,CoreVillage v,Said said){
        Works.Village w=Works.get(l).of(v.id);List<Choice> all=new ArrayList<>();List<Design> of=new ArrayList<>(Design.of(l,Design.Kind.HOUSE));Blueprints own=Blueprints.get(l);for(int i:own.of(v.owner)){Design d=own.design(l,i);if(d!=null)of.add(d);}of.addAll(Design.of(l,Design.Kind.STORE));of.addAll(Design.of(l,Design.Kind.FIELD));
        for(Design d:of){Works.Plan p=Planner.setup(l,v,w,new Works.Plan(d.id,v.core));all.add(new Choice(d.id,d.label,d.kind.ordinal(),d.w,d.d,d.high,d.beds.size(),d.id.startsWith(Blueprints.PREFIX),Planner.cost(p,p.design(l))));}
        List<Due> due=new ArrayList<>();for(Works.Plan p:w.plans())if(p.allowed&&p.design(l)!=null)due.add(new Due(Planner.number(p),Planner.words(l,p),p==w.plan));return new Choices(v.id,all,due,said.done(),said.text());
    }
    /** Gives up something which is planned. */
    static Said drop(ServerLevel l,CoreVillage v,int number){
        Works.Village w=Works.get(l).of(v.id);for(Works.Plan p:w.plans())if(Planner.number(p)==number){
            if(p==w.plan)return Planner.decide(l,v,Planner.REFUSE);if(p==w.next)w.next=w.line.isEmpty()?null:w.line.removeFirst();else w.line.remove(p);
            String was=Planner.words(l,p);boolean plan=!p.paper.isEmpty();Planner.paper(l,v,p);Works.get(l).setDirty();return new Said(true,Tr.of("%sを建てるのをやめました。%s",was,plan?Tr.of("設計図を倉庫に戻しました。"):""));
        }
        return new Said(false,Tr.of("今は、建てる予定がありません。"));
    }

    // ---- where it may stand ----
    /** Looks at the place, and has it built there when that is wanted. Null when it was asked too often. */
    public static View aim(ServerPlayer p,Aim a){
        ServerLevel l=p.level().getServer().overworld();long now=l.getGameTime();Long last=ASKED.get(p.getUUID());if(!a.go()&&last!=null&&now>=last&&now-last<2)return null;ASKED.put(p.getUUID(),now);
        InteractionHand hand=null;PlanItem item=null;if(a.item())for(InteractionHand h:InteractionHand.values())if(item==null&&p.getItemInHand(h).getItem() instanceof PlanItem i&&i!=PlanItem.GREAT&&i.design.equals(a.design())){item=i;hand=h;}
        if(a.item()&&item==null)return no(a,Tr.of("設計図を手に持ってください。"));if(p.level()!=l||l.dimension()!=Level.OVERWORLD||p.blockPosition().distManhattan(a.at())>2*FAR)return no(a,Tr.of("遠すぎます。"));
        CoreVillage v=a.item()?Sites.village(l,a.at()):CoreVillages.get(l).byId(a.village());if(v!=null&&!v.active)v=null;View seen=look(l,p,v,item,a);if(!a.go()||seen.state()==View.BAD)return seen;
        Design d=design(l,v,item,a,seen.turn());Works.Plan n=new Works.Plan(d.id,seen.corner());if(item!=null)n.paper=Goods.key(item);Said said=begin(l,v,n);if(item!=null&&!p.hasInfiniteMaterials()){ItemStack held=p.getItemInHand(hand);held.shrink(1);}
        p.sendSystemMessage(Tr.text(said.text()));return new View(a.number(),seen.turn(),seen.corner(),seen.state(),said.text(),new int[0],true);
    }
    private static View no(Aim a,String why){return new View(a.number(),a.turn()&3,a.at(),View.BAD,why,new int[0],false);}
    private static Design design(ServerLevel l,CoreVillage v,PlanItem item,Aim a,int turn){
        Design d=item!=null?Design.get(l,item.design):v==null?null:known(l,v,a.design());return d==null?null:d.sea()==null?d.turned(turn):turn==0?d:Design.get(l,d.id+"_"+turn);
    }
    public static View look(ServerLevel l,ServerPlayer p,CoreVillage v,PlanItem item,Aim a){
        int turn=a.turn()&3;Design d=design(l,v,item,a,turn);if(d==null)return no(a,v==null&&item==null?Tr.of("村が見つかりません。"):Tr.of("その家は、もう登録されていません。"));
        String no=v==null?Tr.of("村コアの範囲か、そこから%sブロックまでの場所で使ってください。",Sites.MARGIN):!may(v,p)?Tr.of("この村の所有者ではないため変更できません。"):item!=null?Halls.no(l,v,item):null;
        if(no==null&&Works.get(l).of(v.id).line.size()>=Works.Village.LINE)no=Tr.of("建てる予定が、もういっぱいです。どれかができ上がるまで待ってください。");
        if(d.sea()!=null)return berth(l,item,a,d,turn,no);
        BlockPos o=a.at().offset(-d.w/2,0,-d.d/2);int x0=o.getX(),z0=o.getZ(),x1=x0+d.w-1,z1=z0+d.d-1;
        for(int x=x0-1>>4;x<=x1+1>>4;x++)for(int z=z0-1>>4;z<=z1+1>>4;z++)if(l.getChunkSource().getChunkNow(x,z)==null)return no(a,Tr.of("遠すぎます。"));
        Land land=new Land(l,a.at(),new int[]{x0-1,z0-1,x1+1,z1+1}).steep(Land.HILL);int[] h=new int[d.w*d.d];int n=0;for(int x=1;x<=d.w;x++)for(int z=1;z<=d.d;z++){int g=land.at(x,z);if(g!=Land.NONE)h[n++]=g;}
        Arrays.sort(h,0,n);int y=(n==0?a.at().getY():h[n/2])+Math.clamp(a.lift(),-LIFT,LIFT);o=o.atY(y);if(v!=null){land.avoid(v);Planner.lots(l,Works.get(l).of(v.id),land);}
        int[] kinds=new int[4];List<Integer> cells=new ArrayList<>();for(int x=0;x<d.w;x++)for(int z=0;z<d.d;z++){int k=land.wrong(x0+x,z0+z,y);kinds[k]++;if(k>0&&cells.size()<200){cells.add(x);cells.add(z);}}
        if(no==null&&item==null&&!(v.area().contains(x0,z0)&&v.area().contains(x1,z1)))no=Tr.of("村の範囲から、はみ出しています。家、倉庫、畑は、村コアから東西南北に%sブロックまでに建てます。",v.radius());
        if(no==null&&kinds[2]>0)no=Tr.of("村コアのすぐそばか、仕事場、乗り場、ほかの予定と重なっています (赤い所)。");if(no==null&&kinds[1]>0)no=Tr.of("水や、だれかが置いた物があります (赤い所)。住民は、人が作った物を壊しません。");if(no==null&&kinds[3]>0)no=Tr.of("地面との高さの差が、%sブロックを超えています (赤い所)。",Land.HILL);
        int[] at=cells.stream().mapToInt(i->i).toArray();if(no!=null)return new View(a.number(),turn,o,View.BAD,no,at,false);
        // Somewhere around it people have to be able to step onto the lot.
        boolean way=false;for(int x=x0-1;x<=x1+1&&!way;x++)for(int z=z0-1;z<=z1+1&&!way;z++)if((x<x0||x>x1)!=(z<z0||z>z1))way=Math.abs(ground(l,x,z)-y)<=1;if(!way)return new View(a.number(),turn,o,View.BAD,Tr.of("周りの地面との段差が大きくて、だれも上がれません。高さを変えてください。"),at,false);
        BlockPos door=o.offset(d.door());int step=ground(l,door.getX(),door.getZ())-y;if(Math.abs(step)>1)return new View(a.number(),turn,o,View.MIND,step>0?Tr.of("入口の前の地面が、%sブロック高くなっています。建てられますが、階段が要ります。",step):Tr.of("入口の前の地面が、%sブロック低くなっています。建てられますが、階段が要ります。",-step),at,false);
        return new View(a.number(),turn,o,View.GOOD,"",at,false);
    }
    private static int ground(ServerLevel l,int x,int z){return l.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,x,z)-1;}
    /** A dock goes to the nearest shore, turned as the player wants, or else in any other way. */
    private static View berth(ServerLevel l,PlanItem item,Aim a,Design d,int turn,String no){
        if(a.exact()){
            BlockPos o=a.at().offset(-d.w/2,0,-d.d/2);int x=o.getX(),z=o.getZ();if(no==null&&Works.get(l).berths(l).stream().anyMatch(r->x<=r[2]&&x+d.w-1>=r[0]&&z<=r[3]&&z+d.d-1>=r[1]))no=Tr.of("ほかの船の場所と重なっています。");
            if(no==null&&!Halls.floats(l,d,o))no=Tr.of("ここでは、岸と水面が合いません。岸にぴったり付け、沖の側には何もない水面が要ります。");return new View(a.number(),turn,o,no==null?View.GOOD:View.BAD,no==null?"":no,new int[0],false);
        }
        Halls.Shore s=Halls.shore(l,a.at(),14,item.design,turn);if(s==null)s=Halls.shore(l,a.at(),14,item.design);if(s==null)return no(a,no!=null?no:Tr.of("この近くには、%sと帆船が入る水辺がありません。岸から沖へ16ブロック、横に%sブロックの、何もない水面が要ります。ほかの船の場所とは重ねられません。",item.what,d.w-2));
        int way=0;for(int i=1;i<4;i++)if(s.design().id.endsWith("_"+i))way=i;return new View(a.number(),way,s.corner(),no==null?View.GOOD:View.BAD,no==null?"":no,new int[0],false);
    }
    /** After everything which the player has set before. What the village only thought about has to wait. */
    static Said begin(ServerLevel l,CoreVillage v,Works.Plan n){
        Works.Village w=Works.get(l).of(v.id);Planner.setup(l,v,w,n);n.allowed=n.chosen=true;if(w.plan==null)w.step();boolean first=w.plan==null||!w.plan.allowed;if(first){w.plan=n;w.note="";}else if(w.next==null)w.next=n;else w.line.add(n);Works.get(l).setDirty();
        Design d=n.design(l);int before=w.plans().indexOf(n);return new Said(true,Tr.of("%sを建てることにしました。",Planner.words(l,n))+(d.sea()!=null?"":Tr.of("入口は%sです。",SIDES[d.turn]))+(first?"":Tr.of(" %s番目に建てます。",before+1))+(n.real?Tr.of(" 材料は、村の画面 (N) の「建築」の「材料の一覧」で見られます。"):""));
    }
    /** By the turn of the building. */
    public static final String[] SIDES={Tr.of("南"),Tr.of("西"),Tr.of("北"),Tr.of("東")};
}
