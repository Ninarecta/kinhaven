package kinhaven.resident.client;

import com.mojang.blaze3d.vertex.PoseStack;
import kinhaven.resident.Race;
import kinhaven.resident.Resident;
import kinhaven.resident.ResidentContent;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.rendering.v1.ModelLayerRegistry;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.core.registries.BuiltInClientRegistries;
import net.minecraft.client.renderer.entity.ArmorModelSet;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.EntityRenderers;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.Items;

/** Draws residents. */
public final class ResidentClient implements ClientModInitializer {
    private static final ModelLayerLocation LAYER=new ModelLayerLocation(ResidentContent.ID,"main");
    @Override public void onInitializeClient(){ModelLayerRegistry.registerModelLayer(LAYER,ResidentModel::create);EntityRenderers.register(BuiltInClientRegistries.ENTITY_RENDERER,ResidentContent.TYPE,Renderer::new);}

    private static final class Renderer extends HumanoidMobRenderer<Resident,ResidentRenderState,ResidentModel> {
        private static final Identifier[][] SKINS=new Identifier[Race.values().length][8];
        static{for(Race r:Race.values())for(int i=0;i<8;i++)SKINS[r.ordinal()][i]=Identifier.fromNamespaceAndPath("kinhaven","textures/entity/resident/"+r.key()+"_"+(i<4?"a":"b")+i%4+".png");}
        Renderer(EntityRendererProvider.Context c){super(c,new ResidentModel(c.bakeLayer(LAYER)),.5F);addLayer(new HumanoidArmorLayer<>(this,ArmorModelSet.bake(ModelLayers.PLAYER_ARMOR,c.getModelSet(),HumanoidModel<ResidentRenderState>::new),c.getEquipmentRenderer()));}
        @Override protected HumanoidModel.ArmPose getArmPose(Resident r,HumanoidArm arm){return arm==r.getMainArm()&&r.isUsingItem()&&r.getMainHandItem().is(Items.BOW)?HumanoidModel.ArmPose.BOW_AND_ARROW:super.getArmPose(r,arm);}
        @Override public ResidentRenderState createRenderState(){return new ResidentRenderState();}
        @Override public void extractRenderState(Resident r,ResidentRenderState s,float partial){super.extractRenderState(r,s,partial);s.race=r.race();s.female=r.female();s.variant=r.variant();}
        /** Neither body nor name of somebody who is with a caravan. */
        @Override public boolean shouldRender(Resident r,net.minecraft.client.renderer.culling.Frustum view,double x,double y,double z,float part){return !r.away()&&super.shouldRender(r,view,x,y,z,part);}
        @Override public Identifier getTextureLocation(ResidentRenderState s){return SKINS[s.race.ordinal()][(s.female?4:0)+Math.floorMod(s.variant,4)];}
        /** As tall as a player; the smaller and larger races differ a little. */
        @Override protected void scale(ResidentRenderState s,PoseStack p){float f=switch(s.race){case BEAR->1;case RABBIT->.88F;default->s.female?.92F:.9375F;};if(s.isBaby)f*=.55F;p.scale(f,f,f);}
    }
}
