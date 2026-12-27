package kinhaven;

import java.util.ArrayList;
import java.util.List;
import kinhaven.resident.Race;
import kinhaven.resident.Resident;
import kinhaven.resident.ResidentContent;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FarmlandBlock;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;

/** Fixed test village. Invoked only by an explicit demo command or GameTest. */
public final class VillageBuilder {
    private VillageBuilder(){}
    public static final class Built {
        public final EconomyState.Village node;public final List<Resident> people=new ArrayList<>();
        Built(EconomyState.Village node){this.node=node;}
    }
    public static Built terrain(ServerLevel level,BlockPos c,int population,boolean force){
        if(population<1||population>100)throw new IllegalArgumentException("population 1..100");
        if(force)for(int x=-5;x<=5;x++)for(int z=-5;z<=5;z++)level.setChunkForced((c.getX()>>4)+x,(c.getZ()>>4)+z,true);
        for(int x=-56;x<=54;x++)for(int z=-50;z<=44;z++){
            BlockPos p=c.offset(x,0,z);level.setBlock(p.below(),Blocks.DIRT.defaultBlockState(),3);level.setBlock(p,Blocks.GRASS_BLOCK.defaultBlockState(),3);
            // Clear headroom so the command also works on a raised demonstration platform.
            for(int y=1;y<=5;y++)level.setBlock(p.above(y),Blocks.AIR.defaultBlockState(),3);
            if(x==-56||x==54||z==-50||z==44)for(int y=1;y<=3;y++)level.setBlock(p.above(y),Blocks.STONE_BRICKS.defaultBlockState(),3);
        }
        for(int row=0;row<4;row++)for(int x=-55;x<=53;x++)for(int d=-4;d<=-2;d++)level.setBlock(c.offset(x,0,-42+row*22+d),Blocks.STONE_BRICKS.defaultBlockState(),3);
        for(int col=0;col<5;col++)for(int z=-49;z<=43;z++)for(int d=10;d<=12;d++)level.setBlock(c.offset(-50+col*20+d,0,z),Blocks.STONE_BRICKS.defaultBlockState(),3);
        for(int h=0;h<20;h++){
            int ox=-50+h%5*20,oz=-42+h/5*22;
            for(int x=0;x<=8;x++)for(int z=0;z<=10;z++){
                level.setBlock(c.offset(ox+x,0,oz+z),Blocks.OAK_PLANKS.defaultBlockState(),3);
                for(int y=1;y<=3;y++)level.setBlock(c.offset(ox+x,y,oz+z),(x==0||x==8||z==0||z==10)?Blocks.OAK_PLANKS.defaultBlockState():Blocks.AIR.defaultBlockState(),3);
                level.setBlock(c.offset(ox+x,4,oz+z),Blocks.OAK_PLANKS.defaultBlockState(),3);
            }
            var door=Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING,Direction.NORTH);
            level.setBlock(c.offset(ox+4,1,oz),door.setValue(DoorBlock.HALF,DoubleBlockHalf.LOWER),2);
            level.setBlock(c.offset(ox+4,2,oz),door.setValue(DoorBlock.HALF,DoubleBlockHalf.UPPER),3);
            level.setBlock(c.offset(ox+4,3,oz+5),Blocks.GLOWSTONE.defaultBlockState(),3);
            for(int slot=0;slot<5;slot++){
                var bed=Blocks.BED.red().defaultBlockState().setValue(BedBlock.FACING,Direction.SOUTH);
                level.setBlock(c.offset(ox+1+slot,1,oz+7),bed.setValue(BedBlock.PART,BedPart.FOOT),2);
                level.setBlock(c.offset(ox+1+slot,1,oz+8),bed.setValue(BedBlock.PART,BedPart.HEAD),3);
            }
            level.setBlock(c.offset(ox+9,1,oz+2),Blocks.COMPOSTER.defaultBlockState(),3);
            for(int x=13;x<=18;x++)for(int z=2;z<=10;z++){
                BlockPos p=c.offset(ox+x,0,oz+z);
                if(x==15&&z==6)level.setBlock(p,Blocks.WATER.defaultBlockState(),3);
                else{level.setBlock(p,Blocks.FARMLAND.defaultBlockState().setValue(FarmlandBlock.MOISTURE,7),3);level.setBlock(p.above(),Blocks.WHEAT.defaultBlockState().setValue(CropBlock.AGE,7),3);}
            }
        }
        for(int x:new int[]{-32,8})for(int z:new int[]{-24,20})level.setBlock(c.offset(x,1,z),Blocks.BELL.defaultBlockState(),3);
        return new Built(EconomyState.get(level).addVillage(c.getX(),c.getY(),c.getZ(),true,population));
    }
    public static void residents(ServerLevel level,Built built){
        var node=built.node;var data=EconomyState.get(level);BlockPos c=new BlockPos(node.x,node.y,node.z);
        for(int i=0;i<node.population;i++){
            int house=i%20,slot=i/20,ox=-50+house%5*20,oz=-42+house/5*22;
            Resident v=ResidentContent.spawn(level,c.getX()+ox+1.5+slot,c.getY()+1,c.getZ()+oz+4.5,Race.of(i+node.id*100),i%2!=0);
            v.addTag("colony_resident");
            var profile=new ResidentProfile(v.getUUID(),node.id,i+node.id*100);data.residents.put(v.getUUID(),profile);profile.applyRace(v);
            profile.food=65+(i%4)*10;
            v.setCustomName(Component.literal("["+profile.race.label+"] "+profile.name));v.setCustomNameVisible(true);
            BlockPos bed=c.offset(ox+1+slot,1,oz+8);
            if(level.getPoiManager().take(t->t.is(PoiTypes.HOME),(t,p)->p.equals(bed),bed,1).isEmpty())throw new IllegalStateException("Unregistered/occupied bed "+bed);
            v.ownBed(bed);v.setHomeTo(c,60);
            v.getInventory().addItem(new ItemStack(Items.NETHERITE_HOE));v.getInventory().addItem(new ItemStack(Items.WHEAT_SEEDS,64));
            ColonyRuntime.get(level).attach(v);built.people.add(v);
        }
        data.setDirty();
    }
}
