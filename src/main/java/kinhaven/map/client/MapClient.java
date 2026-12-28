package kinhaven.map.client;

import kinhaven.Tr;
import com.mojang.blaze3d.platform.InputConstants;
import kinhaven.map.MapPayloads;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.Level;

/** The client side of the map. */
public final class MapClient implements ClientModInitializer {
    /** Name of a remote village, as far as the map has been told. */
    public static String village(int id){for(var m:DATA.marks())if(m.kind()==MapPayloads.REMOTE&&m.id()==id&&!m.owner().isEmpty())return m.owner();return Tr.of("遠隔村 %s",id);}
    public static final KeyMapping KEY=new KeyMapping("key.kinhaven.map",InputConstants.Type.KEYBOARD,InputConstants.KEY_M,KeyMapping.Category.register(Identifier.fromNamespaceAndPath("kinhaven","village")));
    static final MapData DATA=new MapData();
    @Override public void onInitializeClient(){
        KeyMappingHelper.registerKeyMapping(KEY);TerrainRecorder.init();
        ClientPlayNetworking.registerGlobalReceiver(MapPayloads.Marks.TYPE,(p,c)->DATA.accept(p));
        ClientPlayNetworking.registerGlobalReceiver(MapPayloads.Detail.TYPE,(p,c)->DATA.accept(p));
        ClientPlayNetworking.registerGlobalReceiver(MapPayloads.Trips.TYPE,(p,c)->DATA.accept(p));
        ClientPlayNetworking.registerGlobalReceiver(MapPayloads.World.TYPE,(p,c)->TerrainRecorder.world(p.id()));
        ClientPlayNetworking.registerGlobalReceiver(MapPayloads.Clock.TYPE,(p,c)->DATA.accept(p));
        ClientPlayNetworking.registerGlobalReceiver(MapPayloads.Events.TYPE,(p,c)->DATA.accept(p));
        ClientPlayNetworking.registerGlobalReceiver(MapPayloads.News.TYPE,(p,c)->news(c.client(),p));
        ClientPlayNetworking.registerGlobalReceiver(MapPayloads.Answer.TYPE,(p,c)->{if(c.client().gui.screen() instanceof MapScreen s)s.say(p.text(),p.done());});
        ClientPlayNetworking.registerGlobalReceiver(MapPayloads.LandTile.TYPE,(p,c)->RegionView.accept(p));
        ClientPlayConnectionEvents.DISCONNECT.register((listener,client)->client.execute(()->{DATA.clear();RegionView.forget();}));
        // To be sure, as the game drops its waiting tasks when it leaves a world: the land of one world must not show in the next.
        ClientPlayConnectionEvents.JOIN.register((listener,sender,client)->{DATA.clear();RegionView.forget();});
        LeaveProbe.start();
        ClientTickEvents.END_CLIENT_TICK.register(client->{while(KEY.consumeClick())if(client.gui.screen()==null)open(client);});
    }
    private static final SystemToast.SystemToastId NEWS=new SystemToast.SystemToastId(6000);
    /** How often a message was shown, for tests. */
    static int shown;
    /** One message in the corner, which is replaced by the next. Nothing goes to the chat. The open map shows it anyway. */
    private static void news(Minecraft client,MapPayloads.News n){
        if(client.gui.screen() instanceof MapScreen)return;shown++;
        String title,text;
        if(n.village()>=0){title=village(n.village())+(n.began()>0?Tr.of(" が襲撃されています"):n.defended()>0?Tr.of(" は襲撃を退けました"):Tr.of(" は略奪されました"));text="X "+n.x()+"  Z "+n.z()+(n.began()>0?"":Tr.of("  死者 %s人",n.dead()));}
        else{title=Tr.of("遠隔村の襲撃");text=Tr.of("開始 %s / 撃退 %s / 略奪 %s",n.began(),n.defended(),n.sacked());}
        SystemToast.addOrUpdate(client.gui.toastManager(),NEWS,Tr.text(title),Tr.text(Tr.of("%s  (%s で地図)",text,KEY.getTranslatedKeyMessage().getString())));
    }
    private static void open(Minecraft client){
        if(client.level==null||client.player==null)return;
        if(client.level.dimension()!=Level.OVERWORLD){client.player.sendOverlayMessage(Tr.text(Tr.of("地図はオーバーワールドでだけ使えます。")));return;}
        DATA.clear();client.gui.setScreen(new MapScreen());
    }
    static void ask(MapPayloads.Land l){if(ClientPlayNetworking.canSend(MapPayloads.Land.TYPE))ClientPlayNetworking.send(l);}
    static void order(MapPayloads.Order o){if(ClientPlayNetworking.canSend(MapPayloads.Order.TYPE))ClientPlayNetworking.send(o);}
    /** False when the server does not have this mod. */
    static boolean send(MapPayloads.View view){if(!ClientPlayNetworking.canSend(MapPayloads.View.TYPE))return false;ClientPlayNetworking.send(view);return true;}
}
