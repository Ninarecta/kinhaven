package kinhaven.map.client;

import java.util.Arrays;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.material.MapColor;

/**
 * A village seen from above and from the side, made of what the map knows of the land: the colour and the height of each column.
 * It is painted on the thread of the map and only again when something has changed, so an open screen costs no more than a picture.
 */
public final class VillageView {
    private static final Identifier ID=Identifier.fromNamespaceAndPath("kinhaven","village_view");
    /** Points from the middle of a column to its corner at the side. Even ones only: with others there are gaps. */
    private static final int[] SIZES={2,4,6,8,10,12,16,20,24,32};private static final int EMPTY=0xFF241E1B,/** Room for what is high above or far below the core. */ SPARE=96;
    /** One wish, and the land and picture made for it. {@code x,z}: the middle, {@code y}: the height which is drawn there. {@code n}: columns along each side. */
    private record Job(TerrainRecorder.Land land,int version,int x,int y,int z,int s,int w,int h,int coreX,int coreZ,int radius){
        int up(){return Math.max(2,s*9/8);}
        int n(){return (h/s+SPARE+w/(2*s))/2*2+4;}
        boolean fits(Job o){return o!=null&&o.land==land&&o.s==s&&o.w==w&&o.h==h&&o.coreX==coreX&&o.coreZ==coreZ&&o.y==y;}
    }
    private record Done(Job job,byte[] color,short[] height,int[] points){}
    private LivePicture picture;private int width,height;private Done shown;private Job asked;private volatile Done ready;private volatile boolean busy;private long askedAt;
    private int coreX,coreY,coreZ,radius,size;private double x,z;private boolean known;
    private int scale=1;/** How long the last picture took, in milliseconds. */ public static volatile double took;
    /** Which village. Another one starts from its core again. */
    public void look(int x,int y,int z,int radius){if(known&&x==coreX&&y==coreY&&z==coreZ&&radius==this.radius)return;boolean same=known&&x==coreX&&z==coreZ;coreX=x;coreY=y;coreZ=z;this.radius=radius;known=true;if(!same)reset();}
    public void reset(){x=coreX;z=coreZ;size=0;}
    /** The size at which the whole village fits, more or less. */
    private int fit(int w){int s=SIZES[1];for(int k:SIZES)if(k>=4&&4*radius*k<=w*1.3)s=k;return s;}
    private int s(int w){return size==0?fit(w):size;}
    public void zoom(int by,int guiWidth){int now=s(guiWidth*scale()),i=Arrays.binarySearch(SIZES,now);size=SIZES[Math.clamp(i+by,1,SIZES.length-1)];}
    /** Moves with the mouse, in points of the screen. */
    public void drag(double dx,double dy,int guiWidth){double s=s(guiWidth*scale()),a=dx*scale()/s,b=dy*scale()*2/s;x=Math.clamp(x-(a+b)/2,coreX-radius-32.0,coreX+radius+32.0);z=Math.clamp(z-(b-a)/2,coreZ-radius-32.0,coreZ+radius+32.0);}
    private static int scale(){return Math.max(1,Minecraft.getInstance().getWindow().getGuiScale());}
    /** Whether there is a picture of this village yet. */
    public boolean seen(){return shown!=null&&shown.job.coreX==coreX&&shown.job.coreZ==coreZ;}

    public void draw(GuiGraphicsExtractor g,int guiWidth,int guiHeight){
        scale=scale();int w=guiWidth*scale,h=guiHeight*scale;var land=TerrainRecorder.land();g.fill(0,0,guiWidth,guiHeight,0xFF1B1E24);if(!known||land==null)return;
        Done d=ready;if(d!=null){ready=null;if(d.job.land==land){show(d);}}
        Job want=new Job(land,land.version,(int)Math.floor(x),coreY,(int)Math.floor(z),s(w),w,h,coreX,coreZ,radius);long now=System.currentTimeMillis();
        // A changed block can wait a little; another place or size cannot.
        if(!busy&&(!want.equals(asked))&&(!want.fits(asked)||want.x!=asked.x||want.z!=asked.z||want.radius!=asked.radius||now-askedAt>2000)){busy=true;asked=want;askedAt=now;ask(want);}
        if(shown==null||shown.job.land!=land||shown.job.coreX!=coreX||shown.job.coreZ!=coreZ||shown.job.w!=w||shown.job.h!=h)return;
        int dx=0,dy=0;if(shown.job.s==want.s){int a=shown.job.x-want.x,b=shown.job.z-want.z;dx=(a-b)*want.s/scale;dy=(a+b)*want.s/2/scale;}
        g.blit(ID,dx,dy,dx+guiWidth,dy+guiHeight,0,1,0,1);
    }
    private void ask(Job j){
        int n=j.n();j.land.copy(j.x-n/2,j.z-n/2,n,n,(c,t)->{long from=System.nanoTime();try{trees(c,t,n);int[] out=new int[j.w*j.h];paint(j,c,t,out);ready=new Done(j,c,t,out);took=(System.nanoTime()-from)/1e6;}finally{busy=false;}});
    }
    private void show(Done d){
        if(picture==null||width!=d.job.w||height!=d.job.h){if(picture!=null)picture.close();picture=new LivePicture(ID,width=d.job.w,height=d.job.h);}picture.paint(d.points);shown=new Done(d.job,d.color,d.height,null);
    }
    private static final int PLANT=7;
    /** Trees hide the houses under them: they are drawn as low bushes. */
    private static void trees(byte[] c,short[] h,int n){
        int[] low=new int[n*n],row=new int[n*n];for(int i=0;i<n*n;i++)low[i]=c[i]!=0&&(c[i]&255)>>2!=PLANT?h[i]:9999;
        low(low,row,n,4);int[] near=row.clone();low(low,row,n,24);
        // In a thick wood the ground may be far away.
        for(int at=0;at<n*n;at++){if((c[at]&255)>>2!=PLANT)continue;int m=near[at]<9999?near[at]:row[at],lift=h[at]-m;if(m<9999&&lift>4)h[at]=(short)(m+Math.clamp(lift/3,2,4));}
    }
    /** The lowest height within {@code r} columns, for each. */
    private static void low(int[] of,int[] out,int n,int r){
        int[] row=new int[n*n];for(int z=0;z<n;z++)for(int x=0;x<n;x++){int m=9999;for(int k=Math.max(0,x-r);k<=Math.min(n-1,x+r);k++)m=Math.min(m,of[z*n+k]);row[z*n+x]=m;}
        for(int z=0;z<n;z++)for(int x=0;x<n;x++){int m=9999;for(int k=Math.max(0,z-r);k<=Math.min(n-1,z+r);k++)m=Math.min(m,row[k*n+x]);out[z*n+x]=m;}
    }
    private static int color(int packed){
        int c=packed>>2;if(c==TerrainTiles.WATER){double k=1-.12*(packed&3);return (int)(0x3A*k)<<16|(int)(0x62*k)<<8|(int)(0xC4*k);}return c==PLANT?0x3F8F35:c==1?0x86B04A:MapColor.byId(c).col;
    }
    private static int shade(int rgb,double k){return 0xFF000000|(int)((rgb&255)*k)<<16|(int)((rgb>>8&255)*k)<<8|(int)((rgb>>16&255)*k);}
    /** From the back to the front, one column of blocks after the other. */
    private static void paint(Job j,byte[] c,short[] t,int[] out){
        int n=j.n(),s=j.s,up=j.up(),w=j.w,h=j.h;Arrays.fill(out,EMPTY);int[] top=new int[2*s],low=new int[2*s];
        // The edge of the top of a column, for each line of points from its left corner to the right one.
        for(int q=0;q<2*s;q++){double half=(s-Math.abs(q-s+.5))/2;top[q]=(int)Math.round(-half);low[q]=Math.max(top[q]+1,(int)Math.round(half));}
        for(int k=0;k<2*n-1;k++)for(int i=Math.max(0,k-n+1);i<Math.min(n,k+1);i++){
            int a=k-i,at=i*n+a,packed=c[at]&255;if(packed==0)continue;int px=w/2+(a-i)*s,py=h/2+(k-n)*s/2-(t[at]-j.y)*up;if(px<=-s||px>=w+s||py-s>h)continue;
            int left=i+1<n&&c[at+n]!=0?t[at]-t[at+n]:6,right=a+1<n&&c[at+1]!=0?t[at]-t[at+1]:6;left=Math.max(0,left)*up;right=Math.max(0,right)*up;if(py+s+Math.max(left,right)<0)continue;
            int bx=j.x-n/2+a,bz=j.z-n/2+i,mix=(bx*73428767^bz*912931)*0x45D9F3B;double light=.93+.07*((mix>>>16&255)/255.0);if(Math.max(Math.abs(bx-j.coreX),Math.abs(bz-j.coreZ))>j.radius)light*=.72;
            int rgb=color(packed),face=shade(rgb,light),l=shade(rgb,light*.62),r=shade(rgb,light*.8);
            for(int q=0;q<2*s;q++){
                int X=px-s+q;if(X<0||X>=w)continue;int y0=py+top[q],y1=py+low[q],y2=y1+(q<s?left:right),side=q<s?l:r;
                for(int y=Math.max(0,y0),o=y*w+X;y<Math.min(h,y1);y++,o+=w)out[o]=face;for(int y=Math.max(0,y1),o=y*w+X;y<Math.min(h,y2);y++,o+=w)out[o]=side;
            }
        }
    }

    /** The column under this place of the screen as x, y, z, or null. Whatever stands in front is found first. */
    public int[] at(double mx,double my){
        Done d=shown;if(d==null||!seen())return null;Job j=d.job;int n=j.n(),s=j.s,up=j.up();double px=mx*scale-j.w/2.0,py=my*scale;int d0=(int)Math.floor(px/s);
        for(int k=2*n-2;k>=0;k--){
            int diff=(d0-k&1)==0?d0:d0+1;if((k-diff&1)!=0)continue;int i=(k-diff)/2,a=(k+diff)/2;if(i<0||a<0||i>=n||a>=n)continue;int at=i*n+a;if(d.color[at]==0)continue;
            double y=j.h/2.0+(k-n)*s/2.0-(d.height[at]-j.y)*up,half=(s-Math.abs(px-diff*s))/2;if(py>=y-half)return new int[]{j.x-n/2+a,d.height[at],j.z-n/2+i};
        }
        return null;
    }
    /** Where a corner of a block is on the screen. */
    public double[] place(double bx,double by,double bz){Job j=shown==null?null:shown.job;if(j==null)return new double[]{0,0};double a=bx-j.x,b=bz-j.z;return new double[]{(j.w/2.0+(a-b)*j.s)/scale,(j.h/2.0+(a+b-1)*j.s/2-(by-1-j.y)*j.up())/scale};}
    /** The edges of a box of blocks. {@code box}: its lowest and its highest one. */
    public void outline(GuiGraphicsExtractor g,int guiWidth,int guiHeight,int[] box,int color){
        if(!seen()||shown.job.s!=s(guiWidth*scale))return;MapQuads q=MapQuads.plain(guiWidth,guiHeight);double[][] p=new double[8][];for(int i=0;i<8;i++)p[i]=place((i&1)==0?box[0]:box[3]+1,(i&2)==0?box[1]:box[4]+1,(i&4)==0?box[2]:box[5]+1);
        for(int i=0;i<8;i++)for(int b:new int[]{1,2,4})if((i&b)==0&&i!=0)q.line(p[i][0],p[i][1],p[i|b][0],p[i|b][1],1,color);
        // The three edges which meet in the hidden corner are left out, unless the box is flat.
        if(box[4]<=box[1])for(int b:new int[]{1,4})q.line(p[0][0],p[0][1],p[b][0],p[b][1],1,color);q.draw(g);
    }
}
