package kinhaven.npc;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Random;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** Lays out a remote village on the land as it is: a square, buildings each on its own level, and roads which follow the slopes. Only decides; {@link Works} builds. */
final class Plan {
    /** How far villages of each size reach, and how many houses and other buildings they have. */
    static final int[] REACH={0,30,37,45,54,64},HOUSES={0,4,6,9,13,19},OTHERS={0,2,4,6,9,12},FOLK={0,6,9,13,18,24};
    static final int MARGIN=24;
    static final int CLEAR=-1,TREE=-2,FORM=-3,FILL=-10;
    static final class Lot {final Shape s;final int x,z,y,turn;Lot(Shape s,int x,int z,int y,int turn){this.s=s;this.x=x;this.z=z;this.y=y;this.turn=turn;}}
    final Ground g;final Palette p;final Theme theme;final int tier,reach;final Random r;final boolean wet;
    int cx,cz,cy,plaza;final List<Lot> lots=new ArrayList<>();
    /** Order of the work: places, and what to do there. A number of a state means to place it. */
    final List<long[]> work=new ArrayList<>();final List<BlockState> states=new ArrayList<>();private final Map<BlockState,Integer> index=new HashMap<>();
    /** Standing places on roads and the square, in the open. */
    final List<BlockPos> streets=new ArrayList<>();
    private final byte[] used;private static final byte LOT=1,ROAD=2,NEAR=3;private final Map<Long,BlockState> planned=new HashMap<>();private final List<BlockPos> forms=new ArrayList<>();private final int[] road;
    Plan(Ground g,Palette p,Theme theme,int tier,boolean wet,long seed){this.g=g;this.p=p;this.theme=theme;this.tier=tier;this.wet=wet;reach=REACH[tier];r=new Random(seed);r.nextInt();used=new byte[g.n*g.n];road=new int[g.n*g.n];Arrays.fill(road,Integer.MIN_VALUE);}

    private boolean free(int i){return used[i]==0&&(g.kind[i]==Ground.LAND||wet&&g.kind[i]==Ground.WATER);}
    /** The level on which people would walk here. Over water that is one above it. */
    private int level(int i){return g.kind[i]==Ground.WATER?g.top[i]+1:g.top[i];}

    /** The best middle within the margin, or false when there is no room for a village. */
    boolean settle(){
        double best=-1;int half=g.n/2,mx=g.x0+half,mz=g.z0+half;
        for(int dx=-MARGIN;dx<=MARGIN;dx+=6)for(int dz=-MARGIN;dz<=MARGIN;dz+=6){
            int x=mx+dx,z=mz+dz,i=g.at(x,z);if(!free(i))continue;int good=0,all=0,y=level(i);long rough=0;
            for(int a=-reach;a<=reach;a+=3)for(int b=-reach;b<=reach;b+=3){if(a*a+b*b>reach*reach)continue;all++;int k=g.at(x+a,z+b);if(!free(k))continue;int h=Math.abs(level(k)-y);if(h>14)continue;good++;rough+=Math.min(h,10)+3*Math.abs(level(k)-level(g.at(Math.min(x+a+3,g.x0+g.n-1),z+b)));}
            boolean middle=true;int lo=y,hi=y;for(int a=-7;a<=7&&middle;a+=2)for(int b=-7;b<=7;b+=2){int k=g.at(x+a,z+b);if(!free(k)){middle=false;break;}lo=Math.min(lo,level(k));hi=Math.max(hi,level(k));}
            if(!middle||hi-lo>9||good<all*.45)continue;double score=good/(double)all-rough/(double)Math.max(1,good)*.03-(hi-lo)*.03+1;if(score>best){best=score;cx=x;cz=z;}
        }
        return best>=0;
    }
    boolean lay(){
        square();List<String> want=wanted();int layout=r.nextInt(5);double turn=r.nextDouble()*Math.PI;
        for(String kind:want){Lot q=find(kind,layout,turn);if(q!=null){lots.add(q);take(q);}}
        long houses=lots.stream().filter(q->!q.s.beds.isEmpty()).count();if(houses<2)return false;
        List<Lot> order=new ArrayList<>(lots);order.sort(Comparator.comparingDouble(q->Math.hypot(q.x+q.s.w/2.0-cx,q.z+q.s.d/2.0-cz)));
        for(Lot q:order){roads(q);build(q);}gates();lights();if(theme==Theme.FORT)wall();for(BlockPos b:forms)work.add(new long[]{b.asLong(),FORM});return true;
    }
    private List<String> wanted(){
        List<String> l=new ArrayList<>();l.add("stall");if(tier>=2)l.add("hall");if(tier>=4)l.add("stall");List<String> own=theme.works;int n=OTHERS[tier];for(int i=0;i<n;i++)l.add(i<own.size()+2?own.get(i%own.size()):List.of("farm","store","workshop","library","garden","tower","inn","smithy","chapel","pen").get(r.nextInt(10)));
        if(tier>=3&&!l.contains("tower"))l.add("tower");if(tier==5){l.add("tower");l.add("chapel");}
        // Houses and the others take turns, so that both are near and far.
        int h=HOUSES[tier];List<String> all=new ArrayList<>();int k=0;for(int i=0;i<h;i++){all.add(theme==Theme.NOMADS&&r.nextInt(6)>0?"tent":"house");for(;k<l.size()*(i+1)/h;k++)all.add(l.get(k));}while(k<l.size())all.add(l.get(k++));
        all.remove("stall");all.addFirst("stall");return all;
    }

    // ---- where ----
    private static final int[][] SIDES={{0,1},{-1,0},{0,-1},{1,0}};
    private Lot find(String kind,int layout,double angle){
        Shape s=Builds.make(kind,p,r.nextLong());boolean dock=kind.equals("dock"),open=!kind.equals("house")&&s.beds.isEmpty();double best=Double.MAX_VALUE;int bx=0,bz=0,bt=0,by=0;double ca=Math.cos(angle),sa=Math.sin(angle);long salt=r.nextLong();
        for(int x=cx-reach;x<=cx+reach;x+=2)for(int z=cz-reach;z<=cz+reach;z+=2){
            int dx=x-cx,dz=z-cz;double far=Math.hypot(dx,dz);if(far>reach||far<plaza+3)continue;double along=dx*ca+dz*sa,across=-dx*sa+dz*ca,score;int turn;
            // Which way the front looks: to the square, or to the street.
            double lx=-dx,lz=-dz;
            score=switch(layout){case 0->Math.min(Math.abs(far-plaza-9),Math.min(Math.abs(far-plaza-24)+4,Math.abs(far-plaza-40)+9));case 1->Math.abs(Math.abs(across)-9)*1.5+Math.abs(along)*.22;
                case 2->{double a=Math.abs(Math.abs(across)-9),b=Math.abs(Math.abs(along)-9);yield Math.min(a,b)*1.4+far*.25;}case 3->Math.floorMod(((x*73428767L)^(z*912931L))+salt,17)*.9+far*.3;default->(Math.abs(Math.IEEEremainder(dx,17))+Math.abs(Math.IEEEremainder(dz,17)))*.8+far*.35;};
            if(layout==1||layout==2&&Math.abs(across)<Math.abs(along)){lx=across>0?sa:-sa;lz=across>0?-ca:ca;}else if(layout==2){lx=along>0?-ca:ca;lz=along>0?-sa:sa;}
            turn=Math.abs(lz)>=Math.abs(lx)?lz>0?0:2:lx<0?1:3;if(kind.equals("stall"))score=far;if(open&&!kind.equals("stall")&&!kind.equals("hall")&&!dock)score+=2;if(kind.equals("tower"))score=reach*.8-far*.5;
            if(!dock){if(score>=best)continue;int y=fits(s,x,z,turn,kind.equals("farm")||kind.equals("pen")||kind.equals("orchard")?3:5);if(y==Integer.MIN_VALUE)continue;score+=rough;if(score<best){best=score;bx=x;bz=z;bt=turn;by=y;}}
            else for(int t=0;t<4;t++){score=far*.4;if(score>=best)continue;int y=pier(s,x,z,t);if(y==Integer.MIN_VALUE)continue;best=score;bx=x;bz=z;bt=t;by=y;}
        }
        if(best==Double.MAX_VALUE)return null;Shape t=s.turn(bt);return new Lot(t,bx-t.w/2,bz-t.d/2,by,bt);
    }
    private double rough;
    /** Level of the floor if the building may stand with its middle here. */
    private int fits(Shape s,int x,int z,int turn,int steep){
        int w=turn%2==0?s.w:s.d,d=turn%2==0?s.d:s.w,ax=x-w/2,az=z-d/2,lo=Integer.MAX_VALUE,hi=Integer.MIN_VALUE;long sum=0;if(!g.in(ax-2,az-2)||!g.in(ax+w+1,az+d+1))return Integer.MIN_VALUE;
        for(int a=ax-1;a<=ax+w;a++)for(int b=az-1;b<=az+d;b++){int i=g.at(a,b);if(!free(i))return Integer.MIN_VALUE;int h=level(i);lo=Math.min(lo,h);hi=Math.max(hi,h);if(hi-lo>steep)return Integer.MIN_VALUE;sum+=h;}
        rough=(hi-lo)*1.5;int y=Math.round(sum/(float)((w+2)*(d+2)));int[] f=Shape.front(s.w,s.d,s.door,turn);int i=g.at(Math.clamp(ax+f[0],g.x0,g.x0+g.n-1),Math.clamp(az+f[1],g.z0,g.z0+g.n-1));return Math.clamp(y,Math.max(lo,level(i)-2),Math.min(hi,level(i)+2));
    }
    /** A pier begins on the shore and ends over water. */
    private int pier(Shape s,int x,int z,int turn){
        int w=turn%2==0?s.w:s.d,d=turn%2==0?s.d:s.w,ax=x-w/2,az=z-d/2,water=0,n=0;if(!g.in(ax-2,az-2)||!g.in(ax+w+1,az+d+1))return Integer.MIN_VALUE;int y=Integer.MIN_VALUE;
        int[] f=Shape.front(s.w,s.d,s.door,turn);int door=g.at(ax+f[0],az+f[1]);if(!free(door)||g.kind[door]!=Ground.LAND)return Integer.MIN_VALUE;
        for(int a=ax;a<ax+w;a++)for(int b=az;b<az+d;b++){int i=g.at(a,b);if(used[i]!=0||g.kind[i]==Ground.TAKEN)return Integer.MIN_VALUE;n++;if(g.kind[i]==Ground.WATER){water++;y=g.top[i]+1;}}
        if(water<n*.7)return Integer.MIN_VALUE;for(int a=ax;a<ax+w;a++)for(int b=az;b<az+d;b++){int i=g.at(a,b);if(level(i)>y+1||level(i)<y-3)return Integer.MIN_VALUE;}return Math.abs(level(door)-y)>2?Integer.MIN_VALUE:y;
    }
    private void take(Lot q){for(int a=q.x-1;a<=q.x+q.s.w;a++)for(int b=q.z-1;b<=q.z+q.s.d;b++){int i=g.at(a,b);if(used[i]==0)used[i]=a<q.x||b<q.z||a==q.x+q.s.w||b==q.z+q.s.d?NEAR:LOT;}}

    // ---- what ----
    private void put(int x,int y,int z,BlockState s){
        long k=BlockPos.asLong(x,y,z);if(planned.putIfAbsent(k,s)!=null)return;Integer i=index.get(s);if(i==null){i=states.size();states.add(s);index.put(s,i);}work.add(new long[]{k,i});
        Block b=s.getBlock();if(b instanceof net.minecraft.world.level.block.FenceBlock||b instanceof net.minecraft.world.level.block.IronBarsBlock||b instanceof net.minecraft.world.level.block.WallBlock||b instanceof net.minecraft.world.level.block.StairBlock)forms.add(new BlockPos(x,y,z));
    }
    private void put(int x,int y,int z,Block b){put(x,y,z,b.defaultBlockState());}
    private void clear(int x,int y,int z){long k=BlockPos.asLong(x,y,z);if(!planned.containsKey(k))work.add(new long[]{k,CLEAR});}
    /** From here down to firm ground. */
    private void fill(int x,int y,int z,BlockState s){Integer i=index.get(s);if(i==null){i=states.size();states.add(s);index.put(s,i);}work.add(new long[]{BlockPos.asLong(x,y,z),FILL-i});}
    private void open(int i,int x,int z,int y,int high){if(g.trunk[i])work.add(new long[]{BlockPos.asLong(x,g.top[i]+1,z),TREE});for(int k=Math.max(y+high,Math.min(g.top[i],y+20));k>y;k--)clear(x,k,z);}
    private BlockState soil(int i){BlockState s=g.skin[i];return g.kind[i]==Ground.WATER?p.planks().defaultBlockState():s!=null&&Ground.soil(s)&&!s.is(Blocks.POWDER_SNOW)?s:p.flat?Blocks.PACKED_MUD.defaultBlockState():Blocks.GRASS_BLOCK.defaultBlockState();}
    /** What lies below that. */
    private BlockState under(int i){BlockState s=soil(i);return s.is(net.minecraft.tags.BlockTags.TERRACOTTA)||s.is(net.minecraft.tags.BlockTags.BASE_STONE_OVERWORLD)?s:(s.is(Blocks.RED_SAND)?Blocks.RED_SANDSTONE:s.is(Blocks.SAND)||s.is(Blocks.SMOOTH_SANDSTONE)?Blocks.SANDSTONE:s.is(Blocks.PACKED_MUD)?Blocks.PACKED_MUD:Blocks.DIRT).defaultBlockState();}
    /** What carries a floor: earth and stone on land, posts over water. */
    private void carry(int x,int y,int z,int i,BlockState s,boolean post){if(g.kind[i]==Ground.WATER){if(post)fill(x,y,z,p.log().defaultBlockState());}else if(g.top[i]<y+1)fill(x,y,z,s);}

    private void square(){
        plaza=3+tier;long sum=0;int n=0;for(int a=-plaza;a<=plaza;a++)for(int b=-plaza;b<=plaza;b++)if(a*a+b*b<=plaza*plaza+plaza){int i=g.at(cx+a,cz+b);if(!free(i))continue;sum+=level(i);n++;}cy=Math.round(sum/(float)Math.max(1,n));
        Block path=Palette.block(p.path);
        List<int[]> cells=new ArrayList<>();for(int a=-plaza;a<=plaza;a++)for(int b=-plaza;b<=plaza;b++)if(a*a+b*b<=plaza*plaza+plaza)cells.add(new int[]{a,b});cells.sort(Comparator.comparingInt(c->c[0]*c[0]+c[1]*c[1]));
        Shape c=Builds.centre(p,theme,r.nextLong());for(int[] q:cells){int x=cx+q[0],z=cz+q[1],i=g.at(x,z);if(!free(i))continue;used[i]=ROAD;road[i]=cy;open(i,x,z,cy,5);carry(x,cy-1,z,i,p.stone().defaultBlockState(),(x+z)%4==0&&x%2==0);}
        c.blocks.entrySet().stream().sorted(Comparator.comparingInt(e->e.getKey().getY())).forEach(e->put(cx-3+e.getKey().getX(),cy+e.getKey().getY(),cz-3+e.getKey().getZ(),e.getValue()));
        for(int[] q:cells){int x=cx+q[0],z=cz+q[1];if(used[g.at(x,z)]!=ROAD)continue;boolean rim=q[0]*q[0]+q[1]*q[1]>(plaza-1)*(plaza-1);put(x,cy,z,rim||Math.max(Math.abs(q[0]),Math.abs(q[1]))<=3||(q[0]==0||q[1]==0)&&r.nextInt(3)>0?p.stone():g.kind[g.at(x,z)]==Ground.WATER?p.planks():path);if(Math.max(Math.abs(q[0]),Math.abs(q[1]))>=4||plaza<=4&&rim)streets.add(new BlockPos(x,cy+1,z));}
        int k=(int)Math.round(plaza*.7);if(plaza>=5)for(int[] q:new int[][]{{k,k},{-k,k},{k,-k},{-k,-k}}){int x=cx+q[0],z=cz+q[1];if(used[g.at(x,z)]!=ROAD||Math.max(Math.abs(q[0]),Math.abs(q[1]))<4)continue;put(x,cy+1,z,p.wooden("fence"));put(x,cy+2,z,p.wooden("fence"));put(x,cy+3,z,Palette.block(p.lamp));streets.remove(new BlockPos(x,cy+1,z));}
    }
    private void build(Lot q){
        Shape s=q.s;Set<Long> base=new LinkedHashSet<>();boolean dock=s.kind.equals("dock");
        for(int a=-1;a<=s.w;a++)for(int b=-1;b<=s.d;b++){
            int x=q.x+a,z=q.z+b,i=g.at(x,z);boolean edge=a<0||b<0||a==s.w||b==s.d;if(edge&&used[i]!=NEAR)continue;
            if(edge){if(dock||g.kind[i]==Ground.WATER)continue;if(g.top[i]>q.y){open(i,x,z,q.y,4);put(x,q.y,z,soil(i));}else if(g.trunk[i])open(i,x,z,g.top[i],0);continue;}
            open(i,x,z,Math.min(q.y,dock?q.y:Integer.MAX_VALUE),s.high+1);BlockState floor=s.blocks.get(new BlockPos(a,0,b));int low=0;while(low>-4&&s.blocks.containsKey(new BlockPos(a,low-1,b)))low--;
            if(dock){if(floor!=null&&floor.is(net.minecraft.tags.BlockTags.LOGS))fill(x,q.y-1,z,floor);continue;}
            boolean post=(a==0||a==s.w-1||a==s.w/2)&&(b==0||b==s.d-1||b==s.d/2);boolean lies=floor!=null;
            carry(x,q.y-1+low,z,i,lies?p.stone().defaultBlockState():under(i),post);if(!lies)put(x,q.y,z,soil(i));
        }
        s.blocks.entrySet().stream().sorted(Comparator.<Map.Entry<BlockPos,BlockState>>comparingInt(e->loose(e.getValue())?1:0).thenComparingInt(e->e.getKey().getY())).forEach(e->put(q.x+e.getKey().getX(),q.y+e.getKey().getY(),q.z+e.getKey().getZ(),e.getValue()));
    }
    /** Needs something to hold on to. */
    private static boolean loose(BlockState s){return !s.isSolid()&&!s.is(Blocks.WATER)||s.is(net.minecraft.tags.BlockTags.LANTERNS)||s.is(net.minecraft.tags.BlockTags.DOORS)||s.is(net.minecraft.tags.BlockTags.BEDS);}

    // ---- roads ----
    private void roads(Lot q){int[] f=Shape.front(q.turn%2==0?q.s.w:q.s.d,q.turn%2==0?q.s.d:q.s.w,q.s.door,q.turn);way(q.x+f[0],q.z+f[1],q.y,true);}
    private void gates(){double a=r.nextDouble()*Math.PI*2;int n=tier<=2?2:tier<=4?3:4;for(int k=0;k<n;k++){double b=a+k*Math.PI*2/n;for(int far=reach-1;far>reach*.6;far-=3){int x=cx+(int)Math.round(Math.cos(b)*far),z=cz+(int)Math.round(Math.sin(b)*far),i=g.at(x,z);if(free(i)&&g.kind[i]==Ground.LAND&&way(x,z,level(i),false))break;}}}
    /** The cheapest way from here to a road which is there already. */
    private boolean way(int sx,int sz,int sy,boolean door){
        int n=g.n,from=g.at(sx,sz);if(used[from]==ROAD)return true;int[] cost=new int[n*n],back=new int[n*n];Arrays.fill(cost,Integer.MAX_VALUE);Arrays.fill(back,-1);PriorityQueue<long[]> next=new PriorityQueue<>(Comparator.comparingLong(a->a[0]));cost[from]=0;next.add(new long[]{0,from});int end=-1;
        while(!next.isEmpty()){
            long[] t=next.poll();int i=(int)t[1];if(t[0]>cost[i])continue;if(used[i]==ROAD){end=i;break;}int x=i/n,z=i%n,h=i==from?sy:level(i);
            for(int[] s:SIDES){int a=x+s[0],b=z+s[1];if(a<1||b<1||a>=n-1||b>=n-1)continue;int k=a*n+b;if(used[k]==LOT||g.kind[k]==Ground.TAKEN)continue;int step=Math.abs((road[k]!=Integer.MIN_VALUE?road[k]:level(k))-h);if(step>4)continue;
                int c=cost[i]+10+(step==0?0:step==1?6:step*40)+(g.kind[k]==Ground.WATER&&!wet?35:0)+(g.trunk[k]?12:0)+(used[k]==NEAR?3:0);if(c<cost[k]){cost[k]=c;back[k]=i;next.add(new long[]{c,k});}}
        }
        if(end<0)return false;List<Integer> cells=new ArrayList<>();for(int i=end;i>=0;i=back[i])cells.add(i);java.util.Collections.reverse(cells);int m=cells.size();int[] y=new int[m];for(int k=0;k<m;k++)y[k]=k==0?sy:road[cells.get(k)]!=Integer.MIN_VALUE?road[cells.get(k)]:level(cells.get(k));
        // No step is higher than one block. Both ends stay where they are, when the way is long enough for that.
        for(int pass=0;pass<8;pass++){for(int k=1;k<m-1;k++)y[k]=Math.clamp(y[k],y[k-1]-1,y[k-1]+1);for(int k=m-2;k>0;k--)y[k]=Math.clamp(y[k],y[k+1]-1,y[k+1]+1);}
        int wide=tier>=4||!door?1:0;
        for(int k=0;k<m-1;k++){
            int i=cells.get(k),x=g.x0+i/n,z=g.z0+i%n,to=cells.get(Math.min(k+1,m-1)),dx=to/n-i/n,dz=to%n-i%n;pave(x,z,y[k],k>0&&y[k-1]!=y[k]||y[k+1]!=y[k]?step(y,k,dx,dz,cells,n):null,k);
            if(k>0||!door)for(int s=1;s<=1+wide;s++){int side=s==2?-1:1,a=x+dz*side,b=z+dx*side;if(!g.in(a,b))continue;int j=g.at(a,b);if((used[j]==0||used[j]==NEAR)&&g.kind[j]!=Ground.TAKEN&&Math.abs(level(j)-y[k])<=3)pave(a,b,y[k],null,k+s);}
        }
        return true;
    }
    /** Stairs on the higher one of two cells, rising the same way as the road; null elsewhere. */
    private BlockState step(int[] y,int k,int dx,int dz,List<Integer> cells,int n){
        String f=null;if(k>0&&y[k-1]<y[k]){int b=cells.get(k-1),i=cells.get(k);f=side(i/n-b/n,i%n-b%n);}else if(y[k+1]<y[k])f=side(-dx,-dz);return f==null?null:Shape.state(Palette.form(p.stone,"stairs"),"facing="+f);
    }
    private static String side(int dx,int dz){return dx>0?"east":dx<0?"west":dz>0?"south":"north";}
    private void pave(int x,int z,int y,BlockState stairs,int k){
        int i=g.at(x,z);if(used[i]==ROAD||used[i]==LOT)return;used[i]=ROAD;road[i]=y;boolean water=g.kind[i]==Ground.WATER;open(i,x,z,y,3);carry(x,y-1,z,i,under(i),k%5==0);
        put(x,y,z,stairs!=null?stairs:water?p.planks().defaultBlockState():(tier>=4&&r.nextInt(3)>0||tier>=2&&r.nextInt(6)==0?p.stone():Palette.block(p.path)).defaultBlockState());if(stairs==null)streets.add(new BlockPos(x,y+1,z));
    }
    private void lights(){
        List<BlockPos> lit=new ArrayList<>();for(BlockPos s:List.copyOf(streets)){if(Math.hypot(s.getX()-cx,s.getZ()-cz)<plaza+2||lit.stream().anyMatch(q->q.distManhattan(s)<11))continue;
            for(int[] d:SIDES){int x=s.getX()+d[0],z=s.getZ()+d[1];if(!g.in(x,z))continue;int i=g.at(x,z);if(used[i]!=0&&used[i]!=NEAR||g.kind[i]!=Ground.LAND||Math.abs(g.top[i]+1-s.getY())>1||planned.containsKey(BlockPos.asLong(x,g.top[i]+1,z))||planned.containsKey(BlockPos.asLong(x,g.top[i],z)))continue;boolean door=false;for(Lot q:lots){int[] f=Shape.front(q.turn%2==0?q.s.w:q.s.d,q.turn%2==0?q.s.d:q.s.w,q.s.door,q.turn);if(Math.abs(q.x+f[0]-x)+Math.abs(q.z+f[1]-z)<2)door=true;}if(door)continue;
                int y=g.top[i]+1;open(i,x,z,y-1,3);put(x,y,z,r.nextBoolean()?p.log():Palette.form(p.stone,"wall"));put(x,y+1,z,p.wooden("fence"));put(x,y+2,z,Palette.block(p.lamp));used[i]=NEAR;lit.add(s);break;}
        }
    }
    /** Around a fort. It leaves out what is in the way: water, roads and whatever others have built. */
    private void wall(){
        int far=reach+2;for(int x=cx-far-1;x<=cx+far+1;x++)for(int z=cz-far-1;z<=cz+far+1;z++){
            double q=Math.hypot(x-cx,z-cz);if(q<far-.8||q>=far+.8||!g.in(x,z))continue;int i=g.at(x,z);if(used[i]!=0||g.kind[i]!=Ground.LAND)continue;boolean gate=false;for(int a=-2;a<=2;a++)for(int b=-2;b<=2;b++)if(g.in(x+a,z+b)&&used[g.at(x+a,z+b)]==ROAD)gate=true;if(gate&&(x+z)%2!=0)continue;
            int y=g.top[i]+1;open(i,x,z,y-1,6);for(int k=0;k<4;k++)put(x,y+k,z,p.stone());if(q>=far&&(x+z)%2==0)put(x,y+4,z,gate?Palette.block(p.lamp):Palette.form(p.stone,"wall"));used[i]=LOT;
        }
    }
}
