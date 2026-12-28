package kinhaven.talk;

import kinhaven.Tr;
import java.util.List;
import java.util.UUID;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

/** What a resident is like. Follows from its number, so nothing has to be saved. */
public enum Nature {
    CALM(Tr.of("のんびり屋"),List.of(Items.DANDELION,Items.POPPY,Items.OXEYE_DAISY),Tr.of("いい天気だと、つい眠くなります。"),Tr.of("急がなくても、畑は逃げませんよ。"),Tr.of("風の音を聞いていたところです。")),
    DILIGENT(Tr.of("働き者"),List.of(Items.BREAD,Items.BAKED_POTATO),Tr.of("体を動かしていないと落ち着かなくて。"),Tr.of("次は何をしようかと考えていました。"),Tr.of("倉庫がいっぱいだと、安心します。")),
    HUNGRY(Tr.of("食いしん坊"),List.of(Items.CAKE,Items.COOKED_BEEF,Items.PUMPKIN_PIE),Tr.of("焼きたてのパンの匂い、たまりませんね。"),Tr.of("今日の食事は何でしょう。"),Tr.of("ケーキというものを、一度食べてみたいです。")),
    CHATTY(Tr.of("話し好き"),List.of(Items.COOKIE,Items.APPLE,Items.SWEET_BERRIES),Tr.of("聞いてくださいよ、昨日もね……あれ、何の話でしたっけ。"),Tr.of("この村のことなら、何でも聞いてください。"),Tr.of("話し相手がいると、時間がたつのが早いですね。")),
    SHY(Tr.of("照れ屋"),List.of(Items.POPPY,Items.CORNFLOWER,Items.LILY_OF_THE_VALLEY),Tr.of("あ、あの……こんにちは。"),Tr.of("話しかけてもらえて、うれしいです。"),Tr.of("人が多いところは、少し苦手です。"));
    public final String label;final List<Item> loves;public final List<String> chat;
    Nature(String label,List<Item> loves,String... chat){this.label=label;this.loves=loves;this.chat=List.of(chat);}
    public static Nature of(UUID id){return values()[Math.floorMod((int)(id.getMostSignificantBits()>>>32)^(int)id.getMostSignificantBits(),values().length)];}
}
