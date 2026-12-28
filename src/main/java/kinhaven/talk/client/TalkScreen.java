package kinhaven.talk.client;

import kinhaven.Tr;
import kinhaven.resident.Resident;
import kinhaven.talk.Bonds;
import kinhaven.talk.TalkPayloads;
import kinhaven.talk.TalkPayloads.Say;
import kinhaven.talk.TalkPayloads.Words;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Words of a resident at the lower edge, and what the player may say. The game goes on behind it. */
public final class TalkScreen extends Screen {
    private static final int PANEL=0xE0101216,TEXT=0xFFFFFFFF,DIM=0xFFA8ACB4,HEART=0xFFFF7A8A,HIGH=108;
    private Words now;private Button gift;private boolean over;
    public TalkScreen(Words w){super(Tr.text(Tr.of("会話")));now=w;}
    public Words words(){return now;}
    void hear(Words w){now=w;if(gift!=null)gift.active=w.gift();}
    private int wide(){return Math.min(420,width-8);}
    private int left(){return (width-wide())/2;}
    private int top(){return height-HIGH-4;}
    @Override public boolean isPauseScreen(){return false;}
    @Override protected void init(){
        String[] names={Tr.of("おしゃべり"),Tr.of("仕事のこと"),Tr.of("村のこと"),Tr.of("持ち物を贈る"),Tr.of("さようなら")};int w=(wide()-12-4*(names.length-1))/names.length;
        for(int i=0;i<names.length;i++){int topic=i;Button b=addRenderableWidget(Button.builder(Tr.text(names[i]),x->{if(topic==TalkPayloads.END)onClose();else say(topic);}).bounds(left()+6+i*(w+4),height-28,w,20).build());if(i==TalkPayloads.GIFT){gift=b;b.active=now.gift();}}
    }
    private void say(int topic){if(ClientPlayNetworking.canSend(Say.TYPE))ClientPlayNetworking.send(new Say(now.entity(),topic));}
    @Override public void tick(){
        // Dead, asleep or gone.
        if(!(minecraft.level.getEntity(now.entity()) instanceof Resident r)||!r.isAlive()||r.isSleeping()||r.away()||r.distanceToSqr(minecraft.player)>49)onClose();
    }
    @Override public void removed(){if(!over){over=true;if(minecraft.level!=null)say(TalkPayloads.END);}}
    @Override public void extractBackground(GuiGraphicsExtractor g){}
    @Override public void extractRenderState(GuiGraphicsExtractor g){
        int x=left(),y=top();g.fill(x,y,x+wide(),height-4,PANEL);
        g.text(font,Tr.show(now.name()),x+8,y+7,TEXT);g.text(font,Tr.show(now.race()+" / "+now.nature()),x+14+font.width(Tr.show(now.name())),y+7,DIM);
        String bond=now.nature().equals(kinhaven.captive.CaptiveKeeper.CAPTIVE)?Tr.of("加わる気持ち"):Bonds.level(now.bond());int bar=60,right=x+wide()-8;g.fill(right-bar,y+8,right,y+14,0x40FFFFFF);g.fill(right-bar,y+8,right-bar+bar*now.bond()/Bonds.MOST,y+14,HEART);g.text(font,Tr.show(bond),right-bar-6-font.width(Tr.show(bond)),y+7,HEART);
        int at=y+24;for(var l:font.split(Tr.text(now.text()),wide()-16)){if(at>y+54)break;g.text(font,l,x+8,at,TEXT);at+=11;}
        if(now.fullness()>=0)g.text(font,Tr.show(Tr.of("%s  満腹度 %s",now.doing(),now.fullness())),x+8,y+66,DIM);
        super.extractRenderState(g);
    }
}
