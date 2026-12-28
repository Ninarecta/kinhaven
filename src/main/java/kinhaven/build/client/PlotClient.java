package kinhaven.build.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.vertex.QuadInstance;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import kinhaven.Tr;
import kinhaven.build.Design;
import kinhaven.build.PlanItem;
import kinhaven.build.PlotPayloads;
import kinhaven.build.PlotPayloads.Aim;
import kinhaven.build.PlotPayloads.Ask;
import kinhaven.build.PlotPayloads.Choices;
import kinhaven.build.PlotPayloads.Shape;
import kinhaven.build.PlotPayloads.View;
import kinhaven.build.Plots;
import kinhaven.map.client.MapClient;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelSubmitContext;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.gizmos.TextGizmo;
import net.minecraft.resources.Identifier;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** The building as it will stand there, half transparent, until the player has found its place. First it follows the eyes, then it stays where it was put and can be walked around and moved. */
public final class PlotClient {
    private PlotClient(){}
    private static final double REACH=48;
    /** Outline and faces: it may stand there, there is something to know, it may not, nobody has looked yet. */
    private static final int[] EDGE={0xFF5BF49A,0xFFFFD34D,0xFFF45B5B,0xFF5BBCF4},FACE={0x185BF49A,0x18FFD34D,0x20F45B5B,0x185BBCF4};
    /** To the side which is away from the player, back, left and right, up and down. */
    private static final String[] NAMES={"turn","plot_away","plot_near","plot_left","plot_right","plot_up","plot_down"};private static final int[] USUAL={InputConstants.KEY_R,InputConstants.KEY_UP,InputConstants.KEY_DOWN,InputConstants.KEY_LEFT,InputConstants.KEY_RIGHT,InputConstants.KEY_PAGEUP,InputConstants.KEY_PAGEDOWN};
    private static final KeyMapping[] KEYS=new KeyMapping[NAMES.length];private static final int[] HELD=new int[NAMES.length];
    public static Choices choices=Choices.NONE;
    /** What is held up now, or null; whether by a blueprint in the hand. */
    private static String design;private static boolean item;private static int village;
    private static Shape shape;private static int turn,lift,number,answered,sent,ticks,wait;private static BlockPos at;private static boolean set,stale;private static View view;
    private static boolean faced;private static String said="";private static int until;

    public static void init(){
        for(int i=0;i<KEYS.length;i++)KEYS[i]=KeyMappingHelper.registerKeyMapping(new KeyMapping("key.kinhaven."+NAMES[i],InputConstants.Type.KEYBOARD,USUAL[i],MapClient.KEY.getCategory()));
        ClientPlayNetworking.registerGlobalReceiver(Choices.TYPE,(s,c)->choices=s);ClientPlayNetworking.registerGlobalReceiver(Shape.TYPE,(s,c)->{if(s.design().equals(design)){shape=s;QUADS.clear();BOXES.clear();drawn=-1;}});
        ClientPlayNetworking.registerGlobalReceiver(View.TYPE,(s,c)->learn(s));
        ClientPlayConnectionEvents.JOIN.register((h,s,m)->{stop();choices=Choices.NONE;});ClientPlayConnectionEvents.DISCONNECT.register((h,m)->m.execute(PlotClient::stop));
        ClientTickEvents.START_CLIENT_TICK.register(PlotClient::tick);LevelRenderEvents.COLLECT_SUBMITS.register(PlotClient::draw);HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("kinhaven","plot"),g->words(g));
    }
    static void ask(int what,int village,String design,int number){if(ClientPlayNetworking.canSend(Ask.TYPE))ClientPlayNetworking.send(new Ask(what,village,design,number));}
    /** From the list of buildings. */
    public static void start(int v,String what){stop();village=v;design=what;ask(PlotPayloads.SHAPE,v,what,0);}
    public static void stop(){design=null;shape=null;view=null;at=null;item=set=stale=false;turn=lift=0;wait=0;faced=false;QUADS.clear();BOXES.clear();drawn=-1;}
    /** For tests. */
    public static boolean holds(){return design!=null&&shape!=null;}
    public static boolean fixed(){return set;}
    public static View view(){return stale?null:view;}
    private static void say(String s){said=s;until=ticks+100;}
    private static void learn(View s){
        if(s.over()&&s.number()==number){stop();return;}if(design==null||s.number()!=number)return;answered=number;view=s;stale=false;
    }
    private static boolean sea(){return shape!=null&&shape.sea();}
    private static int wide(){return turn%2==0?shape.w():shape.d();}
    private static int deep(){return turn%2==0?shape.d():shape.w();}

    // ---- hands ----
    private static void tick(Minecraft m){
        ticks++;boolean[] now=new boolean[KEYS.length];for(int i=0;i<KEYS.length;i++)now[i]=pressed(i);if(m.player==null||m.level==null||!m.player.isAlive()){if(design!=null)stop();return;}
        PlanItem held=m.player.getMainHandItem().getItem() instanceof PlanItem i?i:m.player.getOffhandItem().getItem() instanceof PlanItem i?i:null;if(held==PlanItem.GREAT)held=null;
        if(item&&(held==null||!held.design.equals(design)))stop();if(held!=null&&design==null&&ticks>=wait&&m.gui.screen()==null){design=held.design;item=true;ask(PlotPayloads.SHAPE,0,design,0);wait=ticks+20;}
        if(design!=null&&shape==null&&ticks%40==0)ask(PlotPayloads.SHAPE,item?0:village,design,0);if(!holds()||m.gui.screen()!=null)return;
        if(!set&&m.player.pick(REACH,1,sea()) instanceof BlockHitResult h){BlockPos p=h.getType()==HitResult.Type.MISS?null:h.getBlockPos();Direction to=m.player.getDirection();
            // Until the player turns it, people go in on the side of the player. It stands behind the place which the player looks at, not around the player.
            if(!faced&&!sea()&&turn!=to.getOpposite().get2DDataValue()){turn=to.getOpposite().get2DDataValue();stale=true;}if(p!=null&&!sea())p=p.relative(to,(to.getAxis()==Direction.Axis.X?wide():deep())/2);if(p==null?at!=null:!p.equals(at)){at=p;stale=true;}}
        if(at!=null){
            boolean use=false,hit=false;while(m.options.keyUse.consumeClick())use=true;if(use)m.options.keyUse.setDown(false);if(!item||set){while(m.options.keyAttack.consumeClick())hit=true;if(hit||!item)m.options.keyAttack.setDown(false);}
            if(use)use();else if(hit)back();if(!holds())return;
        }
        Direction look=m.player.getDirection();if(now[0])turn(m);if(set){if(now[1])move(look);if(now[2])move(look.getOpposite());if(now[3])move(look.getCounterClockWise());if(now[4])move(look.getClockWise());}
        if(!sea()){if(now[5])lift(1);if(now[6])lift(-1);}
        if(at!=null&&(stale||ticks-sent>=20)&&(answered==number||ticks-sent>40)&&ticks-sent>=(sea()?10:3))send(false);
        boxes();
    }
    /** Once at first, and again and again when it is held down. */
    private static boolean pressed(int i){boolean hit=false;while(KEYS[i].consumeClick())hit=true;if(!KEYS[i].isDown()){HELD[i]=0;return hit;}int n=++HELD[i];return i==0?n==1:n==1||n>8&&n%3==0;}
    private static String key(int i){return Tr.of(KEYS[i].getTranslatedKeyMessage());}
    /** The other side becomes the front. A dock which was put down stays in the way it is. */
    private static void turn(Minecraft m){if(sea()&&set)return;faced=true;turn=turn+1&3;stale=true;}
    public static void turn(){turn(Minecraft.getInstance());}
    public static void move(Direction d){if(set){at=at.relative(d);stale=true;}}
    public static void lift(int by){int n=Math.clamp(lift+by,-Plots.LIFT,Plots.LIFT);if(n!=lift){lift=n;stale=true;}}
    /** First it stays there, then it is built. */
    public static void use(){
        if(!holds()||at==null)return;if(!set){if(sea()){if(stale||view==null||view.state()==View.BAD)return;turn=view.turn();at=view.corner().offset(wide()/2,0,deep()/2);}set=true;stale=true;return;}
        if(stale||view==null)return;if(view.state()==View.BAD){say(view.why());return;}send(true);
    }
    /** It follows the eyes again, or is put away. */
    public static void back(){if(set){set=false;stale=true;}else if(!item)stop();}
    private static void send(boolean go){sent=ticks;number++;if(ClientPlayNetworking.canSend(Aim.TYPE))ClientPlayNetworking.send(new Aim(number,village,design,turn,at,lift,item,set,go));stale=false;}

    // ---- what it looks like ----
    private record Face(int x,int y,int z,BakedQuad quad,int color){}
    private record Box(AABB box,int color){}
    private static final List<Face> QUADS=new ArrayList<>();private static final List<Box> BOXES=new ArrayList<>();private static int drawn=-1;
    private static int shown(){return sea()&&!set&&view!=null?view.turn():turn;}
    /** The corner of the lot as it is drawn: right away where the player looks, on the level which was found for it last. */
    private static BlockPos corner(){
        if(at==null)return null;if(sea()&&!set)return view==null||view.state()==View.BAD&&view.corner().equals(at)?null:view.corner();return at.offset(-wide()/2,view==null?lift:view.corner().getY()-at.getY(),-deep()/2);
    }
    private static float shade(Direction d){return switch(d){case UP->1;case DOWN->.55F;case NORTH,SOUTH->.82F;default->.66F;};}
    private static int times(int c,float f,int tint){return 0xFF000000|(int)((c>>16&255)*f*(tint>>16&255)/255)<<16|(int)((c>>8&255)*f*(tint>>8&255)/255)<<8|(int)((c&255)*f*(tint&255)/255);}
    private static void make(Minecraft m){
        int n=shown();if(drawn==n)return;drawn=n;QUADS.clear();BOXES.clear();Map<BlockPos,BlockState> all=new HashMap<>();
        for(int i=0;i<shape.at().length;i++)all.put(Design.turned(Shape.at(shape.at()[i]),n,shape.w(),shape.d()),Block.stateById(shape.states()[i]).rotate(Rotation.values()[n]));
        var models=m.getModelManager().getBlockStateModelSet();var colors=m.getBlockColors();RandomSource random=RandomSource.create();
        all.forEach((p,s)->{
            List<BlockStateModelPart> parts=new ArrayList<>();random.setSeed(s.getSeed(p));models.get(s).collectParts(random,parts);int before=QUADS.size();boolean some=false;
            for(var part:parts)for(int k=0;k<7;k++){
                Direction d=k<6?Direction.values()[k]:null;var quads=part.getQuads(d);some|=!quads.isEmpty();if(d!=null&&all.get(p.relative(d)) instanceof BlockState o&&!Block.shouldRenderFace(s,o,d))continue;
                for(BakedQuad q:quads){int t=q.materialInfo().tintIndex(),c=0xFFFFFF;if(t>=0&&colors.getTintSource(s,t) instanceof net.minecraft.client.color.block.BlockTintSource x)c=x.color(s);QUADS.add(new Face(p.getX(),p.getY(),p.getZ(),q,times(0xFFFFFF,shade(q.direction()),c)));}
            }
            // Chests, beds and water are not drawn like other blocks: a plain box stands for them.
            if(!some&&QUADS.size()==before){var o=s.getFluidState().isEmpty()?s.getShape(EmptyBlockGetter.INSTANCE,BlockPos.ZERO):null;if(o==null||!o.isEmpty())BOXES.add(new Box((o==null?new AABB(0,0,0,1,.9,1):o.bounds()).move(p),o==null?0x3F76E4:s.getMapColor(EmptyBlockGetter.INSTANCE,BlockPos.ZERO).col));}
        });
    }
    private static void draw(LevelSubmitContext c){
        Minecraft m=Minecraft.getInstance();BlockPos o=holds()?corner():null;if(o==null)return;make(m);Vec3 eye=c.levelState().cameraRenderState.pos;boolean bad=!stale&&view!=null&&view.state()==View.BAD;var pose=c.poseStack();
        pose.pushPose();pose.translate(o.getX()-eye.x,o.getY()-eye.y+.02,o.getZ()-eye.z);
        c.submitNodeCollector().submitCustomGeometry(pose,RenderTypes.translucentMovingBlock(),(p,to)->{
            QuadInstance q=new QuadInstance();q.setLightCoords(LightCoordsUtil.FULL_BRIGHT);q.setOverlayCoords(OverlayTexture.NO_OVERLAY);
            for(Face f:QUADS){var there=p.copy();there.translate(f.x,f.y,f.z);q.setColor((bad?times(f.color,1,0xFF8C8C):f.color)&0xFFFFFF|0xB0000000);to.putBakedQuad(there,f.quad,q);}
        });
        pose.popPose();
    }
    /** The lot and its way in; what is in the way in red, even behind a hill. */
    private static void boxes(){
        Minecraft m=Minecraft.getInstance();BlockPos o=corner();if(o==null)return;make(m);int n=shown(),w=n%2==0?shape.w():shape.d(),d=n%2==0?shape.d():shape.w(),k=stale||view==null?3:view.state();double x=o.getX(),y=o.getY()+1,z=o.getZ();
        Gizmos.cuboid(new AABB(x,y,z,x+w,y+Math.max(1,shape.high()-1),z+d).inflate(.01),GizmoStyle.strokeAndFill(EDGE[k],2.5F,FACE[k]));
        for(Box b:BOXES)Gizmos.cuboid(b.box.move(x,y-1+.02,z),GizmoStyle.fill(b.color&0xFFFFFF|0xA0000000));
        if(!stale&&view!=null){int[] c=view.cells();for(int i=0;i+1<c.length;i+=2){int h=m.level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE,o.getX()+c[i],o.getZ()+c[i+1]);Gizmos.cuboid(new AABB(x+c[i],h,z+c[i+1],x+c[i]+1,h+.15,z+c[i+1]+1),GizmoStyle.strokeAndFill(0xFFFF2020,1.5F,0x90FF2020)).setAlwaysOnTop();}}
        if(!sea()){Direction f=Direction.from2DDataValue(n);BlockPos door=Design.turned(new BlockPos(shape.w()/2,0,shape.d()),n,shape.w(),shape.d());Vec3 to=new Vec3(x+door.getX()+.5,y+.3,z+door.getZ()+.5),from=to.add(f.getStepX()*3,0,f.getStepZ()*3);Gizmos.arrow(from,to,EDGE[k],4);Gizmos.billboardText(Tr.show(Tr.of("入口")),from.add(0,.8,0),TextGizmo.Style.whiteAndCentered().withScale(.8F));}
    }

    // ---- in words ----
    private static final int WIDE=256;
    private static void words(GuiGraphicsExtractor g){
        Minecraft m=Minecraft.getInstance();if(!holds()||m.gui.screen()!=null)return;List<String> l=new ArrayList<>();List<Integer> color=new ArrayList<>();int n=shown();BlockPos o=corner();
        l.add(Tr.of("%s  東西%s×南北%s、高さ%s",shape.label(),n%2==0?shape.w():shape.d(),n%2==0?shape.d():shape.w(),shape.high()));color.add(0xFFFFFFFF);
        if(o!=null){String where="X "+o.getX()+"  Y "+o.getY()+"  Z "+o.getZ();l.add(sea()?where:Tr.of("%s  入口: %s%s",where,Plots.SIDES[n],lift==0?"":Tr.of("  高さ %s",(lift>0?"+":"")+lift)));color.add(0xFFC8CCD4);}
        if(at==null){l.add(Tr.of("建てたい地面を見てください。"));color.add(0xFFFFD34D);}else if(until>ticks&&!stale&&view!=null&&view.state()==View.BAD){l.add(said);color.add(EDGE[2]);}else if(view!=null){l.add(view.state()==View.GOOD?Tr.of("ここに建てられます。"):view.why());color.add(EDGE[view.state()]);}
        String key=key(0),high=key(5)+"・"+key(6),move=KEYS[1].isDefault()?Tr.of("矢印キー"):key(1)+" "+key(2)+" "+key(3)+" "+key(4);l.add(!set?Tr.of("右クリック: ここに置いて確かめる"):Tr.of("右クリック: ここに建てる"));color.add(0xFFFFFFFF);
        l.add(!set?sea()?Tr.of("%s: 向き",key):Tr.of("%s: 向き  %s: 高さ",key,high):sea()?Tr.of("%s: 動かす",move):Tr.of("%s: 動かす  %s: 向き  %s: 高さ",move,key,high));color.add(0xFFC8CCD4);if(!item||set){l.add(set?Tr.of("左クリック: 場所を選び直す"):Tr.of("左クリック: やめる"));color.add(0xFFC8CCD4);}
        var lines=new ArrayList<net.minecraft.util.FormattedCharSequence>();List<Integer> of=new ArrayList<>();for(int i=0;i<l.size();i++)for(var x:m.font.split(Tr.text(l.get(i)),WIDE-12)){lines.add(x);of.add(color.get(i));}
        g.fill(6,6,6+WIDE,14+lines.size()*11,0xC0101216);for(int i=0;i<lines.size();i++)g.text(m.font,lines.get(i),12,11+i*11,of.get(i));
    }
}
