package kinhaven.realm.client;

import kinhaven.realm.RealmPayloads.Ask;
import kinhaven.realm.RealmPayloads.State;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;

public final class RealmClient implements ClientModInitializer {
    /** What the server said last. An answer stays until the next one. */
    public static State state=State.NONE;
    @Override public void onInitializeClient(){
        ClientPlayNetworking.registerGlobalReceiver(State.TYPE,(s,c)->state=s.answer().isEmpty()&&!state.answer().isEmpty()?new State(s.turn(),s.seconds(),s.me(),s.rows(),s.lands(),s.chronicle(),state.done(),state.answer()):s);
        ClientPlayConnectionEvents.JOIN.register((h,s,m)->state=State.NONE);ClientPlayConnectionEvents.DISCONNECT.register((h,m)->m.execute(()->state=State.NONE));
    }
    /** Forgets the last answer. */
    static void quiet(){State s=state;state=new State(s.turn(),s.seconds(),s.me(),s.rows(),s.lands(),s.chronicle(),true,"");}
    public static void ask(int what,int realm){if(ClientPlayNetworking.canSend(Ask.TYPE))ClientPlayNetworking.send(new Ask(what,realm));}
}
