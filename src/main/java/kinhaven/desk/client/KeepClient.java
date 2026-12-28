package kinhaven.desk.client;

import kinhaven.desk.KeepPayloads.State;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;

/** What the client knows about the things which stay in the warehouses. */
public final class KeepClient {
    private KeepClient(){}
    public static State state=State.NONE;
    static void init(){
        ClientPlayNetworking.registerGlobalReceiver(State.TYPE,(s,c)->state=s.keeping(state));
        ClientPlayConnectionEvents.JOIN.register((h,s,m)->state=State.NONE);ClientPlayConnectionEvents.DISCONNECT.register((h,m)->m.execute(()->state=State.NONE));
    }
}
