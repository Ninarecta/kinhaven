package kinhaven.trade.client;

import kinhaven.trade.TradePayloads;
import kinhaven.trade.TradePayloads.Ask;
import kinhaven.trade.TradePayloads.Row;
import kinhaven.trade.TradePayloads.State;
import java.util.List;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;

public final class TradeClient implements ClientModInitializer {
    public static State state=State.NONE;private static long at;/** Items to ask the price of besides those on the shelf. */ static List<String> find=List.of();/** The village from which it is sent, or 0 for the one where the player is. */ public static int village;
    private static long now(){var l=Minecraft.getInstance().level;return l==null?0:l.getGameTime();}
    @Override public void onInitializeClient(){
        ClientPlayNetworking.registerGlobalReceiver(State.TYPE,(s,c)->{state=s.keeping(state);at=now();});
        ClientPlayNetworking.registerGlobalReceiver(kinhaven.npc.StallPayloads.View.TYPE,(v,c)->StallScreen.hear(c.client(),v));
        ClientPlayConnectionEvents.JOIN.register((h,s,m)->state=State.NONE);ClientPlayConnectionEvents.DISCONNECT.register((h,m)->m.execute(()->state=State.NONE));
    }
    public static void ask(Ask a){if(ClientPlayNetworking.canSend(Ask.TYPE))ClientPlayNetworking.send(a);}
    public static void look(int to){ask(new Ask(TradePayloads.LOOK,to,"",0,"",0,false,0,null,0,to<0?List.of():find,village,0));}
    /** How far a caravan is from home, 0 to 1, or -1 when it is at home. */
    public static double way(Row r){if(r.stage()>1||r.whole()<=0)return -1;double p=Math.clamp((r.passed()+(double)(now()-at))/r.whole(),0,1);return r.stage()==0?p:1-p;}
    public static int left(Row r){return Math.max(0,(int)(r.whole()-r.passed()-(now()-at))/20);}
}
