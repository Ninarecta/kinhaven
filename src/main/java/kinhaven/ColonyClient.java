package kinhaven;

import java.io.IOException;
import java.time.Instant;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Logs the real rendered client's FPS without F3 or screenshots. */
public final class ColonyClient implements ClientModInitializer {
    private static final Logger LOGGER=LoggerFactory.getLogger("ColonyPerformance");
    private PerformanceCsv csv;
    private long started,lastSample;
    @Override public void onInitializeClient(){
        if(!Boolean.parseBoolean(System.getProperty("colony.performanceLog","false")))return;
        try{csv=new PerformanceCsv(FabricLoader.getInstance().getGameDir().resolve("logs/colony-performance"));}
        catch(IOException e){LOGGER.error("Could not create performance CSV",e);return;}
        started=lastSample=System.nanoTime();LOGGER.info("Client performance CSV: {}",csv.path().toAbsolutePath());
        ClientTickEvents.END_CLIENT_TICK.register(client->{
            long now=System.nanoTime();if(now-lastSample<1_000_000_000L)return;lastSample=now;
            boolean inWorld=client.level!=null;
            PerformanceSnapshot.Sample server=inWorld&&client.hasSingleplayerServer()?PerformanceSnapshot.latest():null;
            csv.sample(Instant.now(),now-started,now,client.getFps(),inWorld,client.isPaused(),client.isWindowActive(),
                    client.options.framerateLimit().get(),client.options.enableVsync().get(),client.options.renderDistance().get(),client.options.simulationDistance().get(),server);
        });
        ClientLifecycleEvents.CLIENT_STOPPING.register(client->csv.close());
    }
}
