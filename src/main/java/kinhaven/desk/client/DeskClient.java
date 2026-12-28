package kinhaven.desk.client;

import com.mojang.blaze3d.platform.InputConstants;
import kinhaven.desk.DeskPayloads;
import kinhaven.desk.DeskPayloads.Ask;
import kinhaven.desk.DeskPayloads.State;
import kinhaven.map.client.MapClient;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.KeyMapping;

/** The client side of the village screen. */
public final class DeskClient implements ClientModInitializer {
    public static final KeyMapping KEY=new KeyMapping("key.kinhaven.desk",InputConstants.Type.KEYBOARD,InputConstants.KEY_N,MapClient.KEY.getCategory());
    public static State state=State.NONE;
    /** The village for which the screen was opened last. Another one starts on its first page. */
    private static int seen;
    @Override public void onInitializeClient(){
        KeyMappingHelper.registerKeyMapping(KEY);MakeClient.init();kinhaven.build.client.PlotClient.init();KeepClient.init();
        net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback.EVENT.register((i,c,f,lines)->{String about=kinhaven.street.StreetContent.about(i);if(about!=null)lines.add(Math.min(1,lines.size()),kinhaven.Tr.text(about).withStyle(net.minecraft.ChatFormatting.GOLD));});
        ClientPlayNetworking.registerGlobalReceiver(State.TYPE,(s,c)->{if(s.open()&&s.village()!=seen){seen=s.village();DeskScreen.first();}if(s.open()||s.village()==wanted||s.village()<0)wanted=-1;state=s.keeping(state);if(s.open()&&c.client().gui.screen()==null)c.client().gui.setScreen(new DeskScreen());});
        ClientPlayConnectionEvents.JOIN.register((h,s,m)->state=State.NONE);ClientPlayConnectionEvents.DISCONNECT.register((h,m)->m.execute(()->state=State.NONE));
        ClientTickEvents.END_CLIENT_TICK.register(m->{while(KEY.consumeClick())if(m.gui.screen()==null&&m.level!=null)ask(DeskPayloads.OPEN,false,new int[0]);});
    }
    static void fix(java.util.UUID who,boolean yes){send(new Ask(DeskPayloads.FIX,state.village(),false,new int[]{yes?1:0},who));}
    /** The screen goes on with another village of the player. */
    static void visit(int village){wanted=village;tries=10;send(new Ask(DeskPayloads.LOOK,village,false,new int[0]));}
    /** The village which was asked for and has not come yet. The server does not answer those who ask twice at almost the same time. */
    private static int wanted=-1,tries;
    static boolean waits(){if(wanted<0||tries--<=0){wanted=-1;return false;}send(new Ask(DeskPayloads.LOOK,wanted,false,new int[0]));return true;}
    static void role(java.util.UUID who,int role){send(new Ask(DeskPayloads.ROLE,state.village(),false,new int[]{role},who));}
    static void help(java.util.UUID who,boolean yes){send(new Ask(DeskPayloads.HELP,state.village(),false,new int[]{yes?1:0},who));}
    static void ask(int what,boolean wood,int[] set){
        var place=state.place(wood);if(what==DeskPayloads.RULES){int[] old=state.growth().rules(),both=java.util.Arrays.copyOf(set,set.length+old.length);System.arraycopy(old,0,both,set.length,old.length);set=both;}
        send(new Ask(what,state.village(),wood,set,new java.util.UUID(0,0),switch(what){case DeskPayloads.DECIDE->state.growth().plan();case DeskPayloads.STAGE->state.hall().stage();case DeskPayloads.DIG->state.growth().dig()?1:0;case DeskPayloads.PAUSE->place!=null&&place.paused()?1:0;default->Ask.ANY;}));
    }
    private static void send(Ask a){if(ClientPlayNetworking.canSend(Ask.TYPE))ClientPlayNetworking.send(a);}
}
