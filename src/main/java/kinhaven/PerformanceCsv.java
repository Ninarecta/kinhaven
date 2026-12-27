package kinhaven;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** A bounded background writer: filesystem work never runs inside a gameplay sample. */
public final class PerformanceCsv implements AutoCloseable {
    public static final String HEADER="timestamp_utc,elapsed_s,fps,world_loaded,paused,window_active,fps_limit,vsync,render_distance,simulation_distance,server_snapshot_age_s,server_tick,server_mean_ms,server_p95_ms,server_max_ms,villages,physical_villages,loaded_residents,caravans,combat_scenes,max_event_delay_ticks,dropped_samples,materialized_scenes,village_raids_active,village_raids_materialized,village_raids_preparing,village_raids_completed,village_raid_max_delay_ticks,village_raid_ticket_chunks";
    private static final Logger LOGGER=LoggerFactory.getLogger("ColonyPerformance");
    private final BufferedWriter writer;
    private final ThreadPoolExecutor executor;
    private final AtomicLong dropped=new AtomicLong();
    private final Path path;
    private volatile boolean failed,closed;
    public PerformanceCsv(Path directory)throws IOException{
        Files.createDirectories(directory);
        path=directory.resolve("performance-"+LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss-SSS"))+".csv");
        writer=Files.newBufferedWriter(path,StandardCharsets.UTF_8,StandardOpenOption.CREATE_NEW,StandardOpenOption.WRITE);
        writer.write(HEADER);writer.newLine();writer.flush();
        executor=new ThreadPoolExecutor(1,1,0,TimeUnit.MILLISECONDS,new ArrayBlockingQueue<>(32),task->{Thread t=new Thread(task,"colony-performance-csv");t.setDaemon(true);return t;},new ThreadPoolExecutor.AbortPolicy());
    }
    public Path path(){return path;}
    public long droppedSamples(){return dropped.get();}
    public void sample(Instant timestamp,long elapsedNanos,long nowNanos,int fps,boolean worldLoaded,boolean paused,boolean windowActive,
                       int fpsLimit,boolean vsync,int renderDistance,int simulationDistance,PerformanceSnapshot.Sample server){
        if(closed||failed)return;
        StringBuilder row=new StringBuilder(240);
        row.append(timestamp).append(',').append(decimal(elapsedNanos/1e9)).append(',').append(fps).append(',').append(flag(worldLoaded)).append(',').append(flag(paused)).append(',').append(flag(windowActive))
                .append(',').append(fpsLimit).append(',').append(flag(vsync)).append(',').append(renderDistance).append(',').append(simulationDistance);
        if(server==null){row.append(",-1,,,,,,,,,,");}
        else{
            row.append(',').append(decimal(Math.max(0,nowNanos-server.publishedNanos())/1e9)).append(',').append(server.gameTick())
                    .append(',').append(decimal(server.meanMs())).append(',').append(decimal(server.p95Ms())).append(',').append(decimal(server.maxMs()))
                    .append(',').append(server.villages()).append(',').append(server.physicalVillages()).append(',').append(server.residents()).append(',').append(server.caravans()).append(',').append(server.scenes()).append(',').append(server.eventDelay());
        }
        row.append(',').append(dropped.get());
        if(server==null)row.append(",,,,,,,");else row.append(',').append(server.materializedScenes()).append(',').append(server.villageRaids()).append(',').append(server.raidScenes()).append(',').append(server.raidPreparing()).append(',').append(server.raidsCompleted()).append(',').append(server.raidDelay()).append(',').append(server.raidTicketChunks());
        String line=row.toString();
        try{executor.execute(()->{if(failed)return;try{writer.write(line);writer.newLine();writer.flush();}catch(IOException e){failed=true;LOGGER.error("Performance CSV writing stopped: {}",path,e);}});}
        catch(RejectedExecutionException e){dropped.incrementAndGet();}
    }
    private static int flag(boolean value){return value?1:0;}
    private static String decimal(double value){return String.format(Locale.ROOT,"%.3f",value);}
    @Override public void close(){
        if(closed)return;closed=true;executor.shutdown();
        try{if(executor.awaitTermination(2,TimeUnit.SECONDS))writer.close();else LOGGER.warn("Performance CSV writer is still draining: {}",path);}
        catch(InterruptedException e){Thread.currentThread().interrupt();}
        catch(IOException e){LOGGER.warn("Performance CSV close failed: {}",path,e);}
    }
}
