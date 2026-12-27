package kinhaven;

import java.nio.file.Files;
import java.nio.file.Path;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;

/** Read-only verification of Minecraft's actual SavedData files after server shutdown. */
public final class SnapshotCheck {
    public static void main(String[] args)throws Exception{
        Path project=Path.of(args[0]);int checked=0;
        String[] cases={"ledger-100-0","ledger-1000-0","ledger-10000-0","integrated-1000-1","integrated-1000-4","integrated-1000-8"};
        for(String prefix:cases)for(int repeat:new int[]{4,5}){
            String tag=prefix+"-"+repeat;
            Path file=project.resolve("run/tests/"+tag+"/world/dimensions/minecraft/overworld/data/kinhaven/world.dat");
            if(!Files.isRegularFile(file))throw new IllegalStateException("Minecraft SavedData missing: "+file);
            CompoundTag root=NbtIo.readCompressed(file,NbtAccounter.unlimitedHeap());
            CompoundTag n=root.getCompound("data").orElse(root);
            EconomyState s=EconomyState.load(n);s.assertConservation();
            int expected=Integer.parseInt(prefix.substring(prefix.lastIndexOf('-')+1))*100;
            if(s.residents.size()!=expected)throw new IllegalStateException("SavedData profile count differs");
            var copy=EconomyState.load(s.save());
            for(var p:s.residents.values())if(!p.save().equals(copy.residents.get(p.id).save()))throw new IllegalStateException("SavedData individual values differ");
            System.out.printf("%s: native SavedData OK; villages=%d profiles=%d caravans=%d delivered=%d%n",tag,s.villages.size(),s.residents.size(),s.caravans.size(),s.delivered);checked++;
        }
        System.out.println("Verified actual Minecraft SavedData files: "+checked);
    }
}
