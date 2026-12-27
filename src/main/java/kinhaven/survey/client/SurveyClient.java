package kinhaven.survey.client;

import kinhaven.survey.SurveyPayloads.Offer;
import kinhaven.survey.SurveyPayloads.Pick;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;

/** The client side of the measuring rope. */
public final class SurveyClient implements ClientModInitializer {
    @Override public void onInitializeClient(){
        ClientPlayNetworking.registerGlobalReceiver(Offer.TYPE,(o,c)->{
            var gui=c.client().gui;if(gui.screen() instanceof SurveyScreen s){if(o.over())s.finish();else s.learn(o);}else if(o.open()&&gui.screen()==null)gui.setScreen(new SurveyScreen(o));
        });
    }
    static void house(String name,int[] set){if(ClientPlayNetworking.canSend(Pick.TYPE))ClientPlayNetworking.send(new Pick(kinhaven.survey.SurveyPayloads.HOUSE,false,set,name));}
    static void ask(int what,boolean wood,int[] set){if(ClientPlayNetworking.canSend(Pick.TYPE))ClientPlayNetworking.send(new Pick(what,wood,set));}
}
