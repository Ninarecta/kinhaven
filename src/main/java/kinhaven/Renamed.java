package kinhaven;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.storage.LevelResource;

/** Until 2026-12-27 the mod was called colony_prototype inside the game. Worlds from then open as they are. */
public final class Renamed {
    public static final String OLD="colony_prototype",NEW="kinhaven";
    private Renamed(){}
    public static Identifier old(String path){return Identifier.fromNamespaceAndPath(OLD,path);}
    /** After everything is registered. */
    static void init(){
        alias(BuiltInRegistries.BLOCK);alias(BuiltInRegistries.ITEM);alias(BuiltInRegistries.ENTITY_TYPE);
        // Before the first level is made, and with it whatever it remembers.
        ServerLifecycleEvents.SERVER_STARTING.register(s->move(s.getWorldPath(LevelResource.ROOT)));
    }
    private static <T> void alias(Registry<T> r){for(Identifier i:List.copyOf(r.keySet()))if(i.getNamespace().equals(NEW))r.addAlias(old(i.getPath()),i);}

    /** Copies what the villages remember to where it is looked for now. The old files stay. An error stops the start: a world without its villages must not be saved. */
    static int move(Path world){
        List<Path> found=new ArrayList<>();
        try{
            Files.walkFileTree(world,new SimpleFileVisitor<>(){
                @Override public FileVisitResult preVisitDirectory(Path d,BasicFileAttributes a){
                    String n=d.getFileName()==null?"":d.getFileName().toString();
                    if(n.equals(OLD)&&d.getParent().getFileName().toString().equals("data")){found.add(d);return FileVisitResult.SKIP_SUBTREE;}
                    return !d.equals(world)&&(n.equals("region")||n.equals("entities")||n.equals("poi")||n.equals("players")||n.equals("datapacks"))?FileVisitResult.SKIP_SUBTREE:FileVisitResult.CONTINUE;
                }
            });
            int n=0;for(Path from:found){
                Path to=from.resolveSibling(NEW),part=from.resolveSibling(NEW+".part");if(Files.exists(to))continue;Files.createDirectories(part);
                try(var files=Files.list(from)){for(Path f:files.filter(Files::isRegularFile).toList()){
                    Path t=part.resolve(f.getFileName().toString());
                    if(t.toString().endsWith(".dat"))NbtIo.writeCompressed((CompoundTag)renamed(NbtIo.readCompressed(f,NbtAccounter.unlimitedHeap())),t);else Files.copy(f,t,StandardCopyOption.REPLACE_EXISTING);n++;
                }}
                Files.move(part,to);
            }
            return n;
        }catch(IOException e){throw new UncheckedIOException("Kinhaven: the villages of this world could not be taken over from "+OLD+"; nothing was changed",e);}
    }
    static Tag renamed(Tag t){
        if(t instanceof StringTag s)return s.value().startsWith(OLD+":")?StringTag.valueOf(NEW+s.value().substring(OLD.length())):t;
        if(t instanceof ListTag l){ListTag out=new ListTag();for(Tag x:l)out.add(renamed(x));return out;}
        if(t instanceof CompoundTag c){CompoundTag out=new CompoundTag();for(String k:c.keySet())out.put(k.startsWith(OLD+":")?NEW+k.substring(OLD.length()):k,renamed(c.get(k)));return out;}
        return t;
    }
}
