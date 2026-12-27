package kinhaven.talk.client;

import kinhaven.talk.TalkPayloads;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;

public final class TalkClient implements ClientModInitializer {
    @Override public void onInitializeClient(){
        ClientPlayNetworking.registerGlobalReceiver(TalkPayloads.Words.TYPE,(w,c)->{
            // An answer which comes after the talk was ended, or while something else is open, is not shown.
            if(c.client().gui.screen() instanceof TalkScreen s){if(s.words().entity()==w.entity())s.hear(w);}else if(c.client().gui.screen()==null)c.client().gui.setScreen(new TalkScreen(w));
        });
    }
}
