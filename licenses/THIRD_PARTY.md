# このMODに含まれる、ほかの人が作ったもの

## Cottages (小屋の建物データ)

- 作者: NIkiIncredible
- 配布元: https://modrinth.com/mod/cottages (Modrinth「cottages」)
- ソース: https://github.com/NIkiIncredible/cottagesMod
- ライセンス: Apache License 2.0。全文は [Apache-2.0.txt](Apache-2.0.txt)。配布元の LICENSE.txt の著作権表示は「Copyright 2024」で、名前は書かれていません。
- 使っているファイル: `data/kinhaven/structure/cottage/` の `oak_cottage.nbt`、`spruce_cottage.nbt`、`snowy_cottage.nbt`。元の `data/cottages/structure/cottage/` から、中身を変えずに写しました (2026-12-26)。
- 変更点: ファイルはそのままですが、住民が建てる時に、プログラムが次のように変えます (`kinhaven.build.Design`)。
  - 玄関が南を向くように回す。
  - ベッドを1台から3台に増やし、その場所にあった鍛冶台と作業台を置かない。
  - 焚き火の火を消し、葉が枯れないようにする。
  - クモの巣、ツタ、積もった雪、草の地面、ジグソーブロック、飾り棚の本、生き物、チェストの中身を入れない。
- 作り変えたもの: `data/kinhaven/structure/up/` の `oak_cottage_2.nbt`、`spruce_cottage_2.nbt`、`snowy_cottage_2.nbt` は、上の3軒を回して上の変更をした後、二階、階段、ベッド5台を足して屋根を4ブロック上げたもの (2026-12-26)。元と同じ Apache License 2.0 で配布する。

それ以外の建物 (長屋、倉庫、畑、集会所、二階建ての長屋、大きな倉庫など) は、このMODのために作ったものです。

---

This mod contains structure files from "Cottages" by NIkiIncredible (https://github.com/NIkiIncredible/cottagesMod), licensed under the Apache License, Version 2.0.
The files themselves are unmodified. They are changed while being built in the game: rotated, two beds added in place of the smithing and crafting tables,
campfires put out, leaves made persistent, and cobwebs, vines, snow layers, grass blocks, jigsaw blocks, books, entities and loot left out.
The files oak_cottage_2, spruce_cottage_2 and snowy_cottage_2 in structure/up are modified versions of them, with one more storey, stairs and five more beds.
