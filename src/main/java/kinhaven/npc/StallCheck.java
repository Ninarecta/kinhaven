package kinhaven.npc;

import kinhaven.npc.StallPayloads.Ask;
import kinhaven.npc.StallPayloads.Row;
import kinhaven.npc.StallPayloads.View;
import kinhaven.resident.Resident;
import kinhaven.work.Goods;
import java.util.List;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;

/** Trades with merchants for the tests, by the same way as the screen. */
public final class StallCheck {
    private StallCheck(){}
    public static View view(ServerPlayer p,Resident r){return Stall.view(p,r,false,true,"");}
    public static List<Row> rows(ServerPlayer p,Resident r,boolean buys){return view(p,r).rows().stream().filter(x->x.buys()==buys).toList();}
    public static Row row(ServerPlayer p,Resident r,Item i,boolean buys){return rows(p,r,buys).stream().filter(x->x.item().equals(Goods.key(i))).findFirst().orElse(null);}
    /** Null when it was done, or why not. */
    public static String deal(ServerPlayer p,Resident r,Row x,int n){return deal(p,r,x,n,x.price());}
    public static String deal(ServerPlayer p,Resident r,Row x,int n,int price){String s=Stall.deal(p,r,new Ask(r.getId(),x.item(),x.buys(),n,price))[0];return s==null?null:kinhaven.Tr.ja(s);}
    public static int held(ServerPlayer p,Item i){return Stall.held(p,i);}
}
