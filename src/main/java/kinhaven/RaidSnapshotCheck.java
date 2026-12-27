package kinhaven;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;

/** Reads Minecraft's own SavedData after shutdown, separately from the test-exported snapshots. */
public final class RaidSnapshotCheck {
    public static void main(String[] args)throws Exception{
        Path root=Path.of(args[0]);int count=0;
        try(var paths=Files.list(root.resolve("results"))){
            for(Path validation:paths.filter(p->p.getFileName().toString().matches("remote-raid-.*-validation.txt")).sorted().toList()){
                String tag=validation.getFileName().toString().replace("-validation.txt","");int expected=Integer.parseInt(tag.split("-")[2]);
                Path file=root.resolve("run/tests/"+tag+"/world/dimensions/minecraft/overworld/data/kinhaven/world.dat");
                var n=NbtIo.readCompressed(file,NbtAccounter.unlimitedHeap());var state=EconomyState.load(n.getCompound("data").orElse(n));
                if(state.villageRaids.completed!=expected||!state.villageRaids.active.isEmpty())throw new IllegalStateException("Native raid state differs: "+tag);
                state.assertConservation();if(!Arrays.equals(state.totals(),EconomyState.load(state.save()).totals()))throw new IllegalStateException("Native resources differ");
                System.out.println(tag+": native SavedData OK, raids="+state.villageRaids.completed+", profiles="+state.residents.size());count++;
            }
        }
        if(count==0)throw new IllegalStateException("No completed remote raid tests");System.out.println("Native remote raid saves verified: "+count);
    }
}
