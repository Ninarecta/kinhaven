# Kinhaven

![icon](icon.png)

A village-building mod for **Minecraft 26.4.1 (Fabric)**. Place a Village Core and grow a small settlement into a thriving town.
村コアを置いて、小さな集落を町まで育てる村づくりMODです (**Minecraft 26.4.1 / Fabric**)。

In this alpha, almost all in-game text is in Japanese only. / 今のアルファ版のゲーム内の文は、ほぼ日本語だけです。

## Features

- **Five living races:** Humans, Cowfolk, Wolffolk, Polar Bearfolk, and Rabbitfolk, each with their own strengths and favorite foods. Residents eat, sleep, talk, marry, and raise children. Better bedrooms and favorite meals make them work faster.
- **Real work & crafting:** Residents farm crops, fell trees, dig supported, torch-lit mineshafts, and build with real materials. Set stock targets and they will craft over 1,000 vanilla items at crafting tables, furnaces, and stonecutters, making intermediate ingredients automatically. (Potions, enchanted items, and smithing table recipes are not included.)
- **Register your own houses:** Build a house yourself, mark it with a Measuring Rope, and your residents can build the same house again using materials from your warehouse.
- **Progress at your own pace:** Advance from Settlement → Village → Town with a Town Hall, and assign scholars to research two-story upgrades, paved roads, watchtowers, diamond tools, and more.
- **Trade & transport:** Send caravans on foot, or research wagons, sailing ships, and airships. Around 1,500 vanilla items can be traded; a few treasures can only be sold.
- **Explorable NPC towns & world map:** Open the map (`M`) to see distant towns and trade routes. Get within about 300 blocks of a distant village and a real town appears, built from combinations of 27 material palettes, 22 livelihoods, and 31 building types, with merchants and masons you can trade with directly.
- **Raids & defense:** Richer villages draw stronger raids. Defend with guards and watchtowers while iron golems come to help, or adjust raid strength and turn raids off at any time.
- **Multiplayer:** Invite friends as helpers to manage the village together.

## Getting Started

1. Craft a **Village Core** (1 Chest surrounded by 8 Planks) and place it on the ground. Six residents will arrive.
2. Press **N** (or right-click the core) to open the village menu. The button 「最初の建物を建てる」 (Build Starter Buildings) gives each village a free warehouse, two houses, and two farms, once. It needs fairly flat, untouched land near the core.
3. Press **M** to open the world map.

## 主な特徴

- **暮らす5つの種族:** 村人・ウシ・オオカミ・シロクマ・ウサギの5種族。それぞれ得意な仕事と好物があり、食べて、眠り、話し、結婚して子供を育てます。良い寝室や好物を用意すると仕事が速くなります。
- **本物の仕事と自動クラフト:** 畑、伐採、支柱とたいまつ付きの坑道採掘、見た目どおりの材料での建築をこなします。「倉庫に何個置くか」を決めておくと、作業台・かまど・石切台で1,000種類以上のバニラのアイテムを中間素材から自動で作ります（ポーション、エンチャント付きの物、鍛冶台で作る物は対象外です）。
- **自分で建てた家の登録:** 自由に建てた家を「測量の縄」で登録すると、住民が倉庫の材料で同じ家を建ててくれます。
- **自分のペースで発展:** 集会所を建てて「集落 → 村 → 町」へ段階を上げ、学者の研究で二階建て化、石畳の道、見張り台、ダイヤの道具などを増やせます。
- **交易と乗り物:** 徒歩の隊商のほか、研究すると荷馬車、帆船、飛行船が使えます。バニラの約1,500種類の品を取引できます（一部の宝物は売るだけです）。
- **探検できるNPCの村と地図:** `M` キーで広域マップを開けます。遠くの村へ約300ブロックまで近づくと、材料27種・暮らし方22種・建物31種の組み合わせによる町並みと住民が現れ、商人や石工と直接取引できます。
- **襲撃と防衛:** 村が豊かになるほど襲撃も手ごわくなります。衛兵と見張り台で守り、鉄のゴーレムも助けに来ます。強さの変更やオフもいつでも可能です。
- **マルチプレイ:** 村の画面から友達を「手伝う人」に選ぶと、一緒に村を運営できます。

## 遊び始め方

1. **村コア**（チェスト1を板材8で囲む）を作って地面に置くと、住民6人がやって来ます。
2. **Nキー**（または村コアを右クリック）で村の画面を開きます。必要なら「最初の建物を建てる」（1村1回・無料）ですぐに始められます。近くに、平らで手つかずの土地が要ります。
3. **Mキー**で広域マップを開けます。

## Requirements / 必要なもの

- Minecraft 26.4.1, Fabric Loader 0.20.1 or later, Fabric API, Java 25

## Building / ビルド

With JDK 25 installed / JDK 25 を入れて:

```
./gradlew releaseJar
```

The mod is written to `build/release/`. / `build/release/` にMODのファイルができます。

## License / ライセンス

GPL-3.0-only. See [LICENSE](LICENSE). Third-party files and their licenses are listed in [licenses/THIRD_PARTY.md](licenses/THIRD_PARTY.md).

Most of the code, textures, and the icon were made with AI (Claude). Design, direction, and playtesting are by the author.
コード、画像素材、アイコンの大部分は AI（Claude）で作っています。方向性の決定と試遊は作者が行いました。
