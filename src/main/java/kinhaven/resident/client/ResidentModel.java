package kinhaven.resident.client;

import kinhaven.resident.Race;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.util.Mth;

/** A person with the ears, horns and tail of its race. The texture places below row 32 match tools/make-resident-skins.py. */
final class ResidentModel extends HumanoidModel<ResidentRenderState> {
    private final Map<Race,List<ModelPart>> parts=new EnumMap<>(Race.class);private final Map<Race,ModelPart> tails=new EnumMap<>(Race.class);
    private final ModelPart longHair;
    ResidentModel(ModelPart root){
        super(root);longHair=head.getChild("long_hair");
        for(Race r:Race.values())if(r!=Race.HUMAN){ModelPart tail=body.getChild(r.key()+"_tail");tails.put(r,tail);parts.put(r,List.of(head.getChild(r.key()+"_right"),head.getChild(r.key()+"_left"),tail));}
    }
    static LayerDefinition create(){
        var mesh=HumanoidModel.createMesh(CubeDeformation.NONE,0);PartDefinition head=mesh.getRoot().getChild("head"),body=mesh.getRoot().getChild("body");
        head.addOrReplaceChild("long_hair",CubeListBuilder.create().texOffs(0,32).addBox(-4,-1,3.2F,8,7,1),PartPose.ZERO);
        pair(head,"cow",CubeListBuilder.create().texOffs(20,32).addBox(-.5F,-3,-.5F,1,3,1).texOffs(26,32).addBox(-3.6F,.4F,-.5F,3,2,1),CubeListBuilder.create().texOffs(20,32).mirror().addBox(-.5F,-3,-.5F,1,3,1).texOffs(26,32).mirror().addBox(.6F,.4F,-.5F,3,2,1),3.2F,-7.6F,0,.18F);
        pair(head,"wolf",ear(-1.5F,-3,3,3),ear(-1.5F,-3,3,3),2.6F,-7.8F,0,.12F);
        pair(head,"bear",ear(-1.5F,-2,3,2),ear(-1.5F,-2,3,2),3,-7.6F,0,.3F);
        pair(head,"rabbit",ear(-1,-7,2,7),ear(-1,-7,2,7),1.8F,-7.8F,.5F,.14F);
        body.addOrReplaceChild("cow_tail",CubeListBuilder.create().texOffs(36,32).addBox(-.5F,0,-.5F,1,8,1).texOffs(42,32).addBox(-1,7,-1,2,3,2),PartPose.offsetAndRotation(0,10.5F,2,.25F,0,0));
        body.addOrReplaceChild("wolf_tail",CubeListBuilder.create().texOffs(36,32).addBox(-1.5F,0,-1.5F,3,9,3),PartPose.offsetAndRotation(0,10,2.4F,.75F,0,0));
        body.addOrReplaceChild("bear_tail",CubeListBuilder.create().texOffs(36,32).addBox(-1.5F,-1.5F,0,3,3,2),PartPose.offset(0,10.5F,1.8F));
        body.addOrReplaceChild("rabbit_tail",CubeListBuilder.create().texOffs(36,32).addBox(-1.5F,-1.5F,0,3,3,3),PartPose.offset(0,10.5F,1.6F));
        return LayerDefinition.create(mesh,64,64);
    }
    private static CubeListBuilder ear(float x,float y,int w,int h){return CubeListBuilder.create().texOffs(20,32).addBox(x,y,-.5F,w,h,1);}
    private static void pair(PartDefinition head,String race,CubeListBuilder right,CubeListBuilder left,float x,float y,float z,float tilt){
        head.addOrReplaceChild(race+"_right",right,PartPose.offsetAndRotation(-x,y,z,0,0,-tilt));head.addOrReplaceChild(race+"_left",left,PartPose.offsetAndRotation(x,y,z,0,0,tilt));
    }
    @Override public void setupAnim(ResidentRenderState s){
        super.setupAnim(s);float big=s.isBaby?1.45F:1;head.xScale=head.yScale=head.zScale=big;hat.visible=false;longHair.visible=s.female;parts.forEach((r,l)->l.forEach(p->p.visible=r==s.race));
        ModelPart tail=tails.get(s.race);if(tail!=null)tail.zRot=Mth.sin(s.ageInTicks*.09F)*.12F+Mth.cos(s.walkAnimationPos*.6662F)*.35F*s.walkAnimationSpeed;
    }
}
