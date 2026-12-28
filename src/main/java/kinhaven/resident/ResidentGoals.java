package kinhaven.resident;

import java.util.EnumSet;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.RandomStrollGoal;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.entity.ai.util.LandRandomPos;
import net.minecraft.world.level.block.AbstractBedBlock;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;

/** Where a resident walks, most urgent first: at whoever hurt it, away from monsters, on an errand, to bed, about. */
final class ResidentGoals {
    private ResidentGoals(){}

    /** Walks to one place and searches again only when the way ended early, less often each time. */
    private static final class Walk {
        /** Where the path ends, which for a chest is not quite the place asked for. */
        BlockPos end;final Resident r;long again;int failures;boolean reaches;
        Walk(Resident r){this.r=r;}
        void reset(){again=0;failures=0;reaches=false;}
        void on(BlockPos to,double speed,int near){
            Path at=r.getNavigation().getPath();if(at!=null&&!at.isDone()&&!at.getTarget().equals(end))r.getNavigation().stop();
            if(!r.getNavigation().isDone()){r.getNavigation().setSpeedModifier(speed);return;}
            long now=r.level().getGameTime();if(now<again||!r.onGround()&&!r.isInWater()||r.blockPosition().distManhattan(to)<=near)return;
            BlockPos stop=r.next(to);boolean on=!stop.equals(to);Path p=r.route(stop,on?0:near);reaches=p!=null&&p.canReach();again=now+(reaches?on?0:10:Math.min(160,20L<<Math.min(3,failures++)));if(reaches)failures=0;
            // As near as it gets may be a cave right below: nobody goes down there for nothing.
            if(p!=null&&(reaches||!astray(r,p))){end=p.getTarget();r.getNavigation().moveTo(p,speed);}
        }
    }

    /** From the light into the dark. */
    private static boolean astray(Resident r,Path p){return p.getEndNode()!=null&&r.gloomy(p.getEndNode().asBlockPos())&&!r.gloomy(r.blockPosition());}

    static final class Go extends Goal {
        private final Resident r;private final Walk walk;private Resident.Errand now;
        Go(Resident r){this.r=r;walk=new Walk(r);setFlags(EnumSet.of(Flag.MOVE));}
        @Override public boolean canUse(){return r.errand!=null&&!r.isSleeping();}
        @Override public void start(){now=null;}
        @Override public void tick(){
            if(now!=r.errand){now=r.errand;r.getNavigation().stop();walk.reset();}
            walk.on(now.to(),now.speed(),now.near());
        }
        @Override public void stop(){r.getNavigation().stop();}
    }

    /** Stands and looks at whoever it is talking with. */
    static final class Listen extends Goal {
        private final Resident r;
        Listen(Resident r){this.r=r;setFlags(EnumSet.of(Flag.MOVE,Flag.LOOK));}
        @Override public boolean canUse(){return !r.isSleeping()&&r.listening();}
        @Override public void start(){r.getNavigation().stop();}
        @Override public void tick(){if(r.partner!=null)r.getLookControl().setLookAt(r.partner,30,30);}
    }

    static final class Rest extends Goal {
        private final Resident r;private final Walk walk;private BlockPos to;/** Going by the middle of the village, from where a far bed is found more easily; and when that was tried last. */ private boolean via;private long tried=-10000;
        Rest(Resident r){this.r=r;walk=new Walk(r);setFlags(EnumSet.of(Flag.MOVE,Flag.LOOK,Flag.JUMP));}
        @Override public boolean canUse(){
            if(r.isSleeping())return true;
            return r.resting()&&r.bed()!=null&&r.level().getGameTime()-r.wokenAt>100&&(!r.alarm.getAsBoolean()||r.bed().closerToCenterThan(r.position(),4));
        }
        @Override public boolean canContinueToUse(){return r.isSleeping()?r.resting()&&r.bed()!=null&&r.bed().equals(r.getSleepingPos().orElse(null)):canUse();}
        @Override public void start(){to=null;via=false;}
        @Override public void tick(){
            if(r.isSleeping())return;long now=r.level().getGameTime();
            if(!r.bed().equals(to)){to=r.bed();walk.reset();r.getNavigation().stop();}
            if(r.getNavigation().isDone()&&to.closerToCenterThan(r.position(),2)&&(walk.reaches||r.blockPosition().distManhattan(to)<=1)){
                var s=r.level().getBlockState(to);if(s.getBlock() instanceof AbstractBedBlock&&!s.getValue(AbstractBedBlock.OCCUPIED))r.startSleeping(to);
                return;
            }
            if(via){
                if(walk.failures<2&&r.blockPosition().distManhattan(r.getHomePosition())>6){walk.on(r.getHomePosition(),.5,5);return;}
                via=false;walk.reset();r.getNavigation().stop();
            }else if(walk.failures>=2&&now-tried>1200&&r.hasHome()&&r.blockPosition().distManhattan(r.getHomePosition())>12){via=true;tried=now;walk.reset();r.getNavigation().stop();return;}
            walk.on(to,.5,1);
        }
        @Override public void stop(){if(r.isSleeping())r.stopSleeping();r.getNavigation().stop();}
    }

    /** Goes for an attacker nearby, also one who shoots, or shoots at it with a bow, as long as it is not badly hurt. The blow itself is not part of this. In a raid only guards go for raiders: everybody else is on the way indoors, and only minds the usual monsters. */
    static final class Fight extends Goal {
        private static final double FAR=12;
        private final Resident r;private int left;
        Fight(Resident r){this.r=r;setFlags(EnumSet.of(Flag.MOVE,Flag.LOOK));}
        @Override public boolean canUse(){var foe=r.foe();return foe!=null&&(r.bold()||!r.alarm.getAsBoolean()||r.stray(foe))&&!r.isBaby()&&!r.isSleeping()&&!r.weak()&&r.getHealth()>=r.getMaxHealth()*.4F&&r.distanceToSqr(foe)<=(r.archer()?Resident.SHOT*Resident.SHOT:FAR*FAR);}
        @Override public void start(){left=0;r.getNavigation().stop();}
        @Override public void tick(){var foe=r.foe();if(foe==null)return;r.getLookControl().setLookAt(foe,30,30);if(r.shoots(foe)&&r.level() instanceof net.minecraft.server.level.ServerLevel l){r.getNavigation().stop();left=0;r.draw(l,foe);return;}r.lower();if(--left<=0){left=reducedTickDelay(10);r.getNavigation().moveTo(foe,.7);}}
        @Override public void stop(){r.lower();r.getNavigation().stop();}
    }

    /** A guard on the way to a monster, also down into a mine, or to the other guards. */
    static final class Hunt extends Goal {
        private final Resident r;private final Walk walk;private BlockPos to;
        Hunt(Resident r){this.r=r;walk=new Walk(r);setFlags(EnumSet.of(Flag.MOVE));}
        @Override public boolean canUse(){return (r.quarry()!=null||r.post()!=null)&&r.bold()&&!r.isSleeping();}
        @Override public void start(){r.halt();to=null;}
        @Override public void tick(){
            if(r.quarry()==null&&r.post().closerToCenterThan(r.position(),4)){to=null;r.getNavigation().stop();return;}
            BlockPos at=r.quarry()==null?r.post():r.quarry().blockPosition();if(to==null||!to.closerThan(at,3)){to=at;walk.reset();r.getNavigation().stop();}walk.on(to,.75,1);
        }
        @Override public void stop(){r.getNavigation().stop();}
    }

    static final class Flee extends Goal {
        private final Resident r;private int left;
        Flee(Resident r){this.r=r;setFlags(EnumSet.of(Flag.MOVE));}
        private boolean afraid(){return r.threat!=null&&r.threat.isAlive()&&!((r.quarry()!=null||r.post()!=null)&&r.bold())&&!r.isSleeping()&&(!r.alarm.getAsBoolean()||r.stray(r.threat));}
        @Override public boolean canUse(){return afraid();}
        @Override public void start(){left=0;r.halt();}
        @Override public void tick(){
            if(--left>0&&!r.getNavigation().isDone())return;left=reducedTickDelay(20);
            if(out())return;
            Vec3 to=DefaultRandomPos.getPosAway(r,16,7,r.threat.position());if(to!=null)r.getNavigation().moveTo(to.x,to.y,to.z,.8);
        }
        /** Down in a mine: up and out, unless the way there leads past the monster. Any other way may be a dead end. */
        private boolean out(){
            if(!r.hasHome())return false;BlockPos home=r.getHomePosition(),to=r.next(home);if(to.equals(home)||to.closerToCenterThan(r.position(),1.6))return false;
            Path p=r.getNavigation().createPath(to,0);if(p==null||!p.canReach())return false;double now=r.distanceToSqr(r.threat);
            for(int i=p.getNextNodeIndex();i<Math.min(p.getNodeCount(),p.getNextNodeIndex()+12);i++)if(p.getNodePos(i).distToCenterSqr(r.threat.position())<Math.min(now,16)*.8)return false;
            return r.getNavigation().moveTo(p,.8);
        }
        @Override public void stop(){r.getNavigation().stop();}
    }

    /** By day, also where no player is near; from indoors it goes out towards the middle of the village. */
    static final class Stroll extends RandomStrollGoal {
        private final Resident r;
        Stroll(Resident r){super(r,.5,160,false);this.r=r;}
        @Override public boolean canUse(){return !r.resting()&&!r.alarm.getAsBoolean()&&super.canUse();}
        @Override public void start(){Path p=r.getNavigation().createPath(wantedX,wantedY,wantedZ,0);if(p!=null&&!astray(r,p))r.getNavigation().moveTo(p,speedModifier);}
        @Override protected Vec3 getPosition(){
            if(r.hasHome()&&!r.level().canSeeSky(r.blockPosition())){
                BlockPos c=r.getHomePosition();var random=r.getRandom();Vec3 out=Vec3.atBottomCenterOf(c.offset(random.nextInt(13)-6,0,random.nextInt(13)-6));
                if(r.level().canSeeSky(BlockPos.containing(out)))return out;
            }
            Vec3 land=LandRandomPos.getPos(r,10,7);return land!=null?land:super.getPosition();
        }
    }
}
