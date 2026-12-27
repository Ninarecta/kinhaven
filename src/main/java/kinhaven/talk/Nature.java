package kinhaven.talk;

import java.util.List;
import java.util.UUID;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

/** What a resident is like. Follows from its number, so nothing has to be saved. */
public enum Nature {
    CALM("のんびり屋",List.of(Items.DANDELION,Items.POPPY,Items.OXEYE_DAISY),"いい天気だと、つい眠くなります。","急がなくても、畑は逃げませんよ。","風の音を聞いていたところです。"),
    DILIGENT("働き者",List.of(Items.BREAD,Items.BAKED_POTATO),"体を動かしていないと落ち着かなくて。","次は何をしようかと考えていました。","倉庫がいっぱいだと、安心します。"),
    HUNGRY("食いしん坊",List.of(Items.CAKE,Items.COOKED_BEEF,Items.PUMPKIN_PIE),"焼きたてのパンの匂い、たまりませんね。","今日の食事は何でしょう。","ケーキというものを、一度食べてみたいです。"),
    CHATTY("話し好き",List.of(Items.COOKIE,Items.APPLE,Items.SWEET_BERRIES),"聞いてくださいよ、昨日もね……あれ、何の話でしたっけ。","この村のことなら、何でも聞いてください。","話し相手がいると、時間がたつのが早いですね。"),
    SHY("照れ屋",List.of(Items.POPPY,Items.CORNFLOWER,Items.LILY_OF_THE_VALLEY),"あ、あの……こんにちは。","話しかけてもらえて、うれしいです。","人が多いところは、少し苦手です。");
    public final String label;final List<Item> loves;public final List<String> chat;
    Nature(String label,List<Item> loves,String... chat){this.label=label;this.loves=loves;this.chat=List.of(chat);}
    public static Nature of(UUID id){return values()[Math.floorMod((int)(id.getMostSignificantBits()>>>32)^(int)id.getMostSignificantBits(),values().length)];}
}
