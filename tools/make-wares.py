"""Works out the prices of trade from the recipes of the game: python tools/make-wares.py [minecraft-merged.jar]
Writes src/main/resources/data/kinhaven/wares.txt: item, value, kind in the ledger (food, material, fuel, parts, wealth), marks.
s: villages buy it, but never sell it. f: from the Nether or the End, only to order.
m: made of more than one kind, so no village pays extra for it.
What is found in the world has a price here. Everything else costs what the cheapest way to make it costs, so that nothing is won by making things."""
import sys,os,glob,json,zipfile,math,re
R=os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
jar=sys.argv[1] if len(sys.argv)>1 else max(glob.glob(os.path.expanduser('~/.gradle/caches/fabric-loom/26.4.1/minecraft-merged.jar')))
z=zipfile.ZipFile(jar);names=z.namelist();FUEL=5
def load(d):return {n[len(d):-5]:json.loads(z.read(n)) for n in names if n.startswith(d) and n.endswith('.json')}
recipes=load('data/minecraft/recipe/');tags=load('data/minecraft/tags/item/');items=set(load('assets/minecraft/items/'))
short=lambda s:s.split(':')[-1]
base={}
def put(price,text):
    for i in text.split():
        got=[x for x in items if re.fullmatch(i.replace('*','.*'),x)]
        if not got:print('no such item',i)
        for x in got:base.setdefault(x,price)
WOODS='oak spruce birch jungle acacia dark_oak mangrove cherry pale_oak poplar'.split()
for w in WOODS:put(40,w+'_log stripped_'+w+'_log');put(6,w+'_leaves' if w!='poplar' else '*_poplar_leaves');put(12,w+('_sapling' if w!='mangrove' else '_propagule'))
put(6,'azalea_leaves flowering_azalea_leaves');put(12,'azalea flowering_azalea')
put(20,'wheat carrot potato beetroot apple sugar_cane kelp melon_slice sweet_berries glow_berries cocoa_beans');put(60,'bread');put(4,'wheat_seeds beetroot_seeds poisonous_potato rotten_flesh')
put(30,'pumpkin carved_pumpkin cactus brown_mushroom red_mushroom shelf_mushroom');put(5,'bamboo');put(20,'stripped_bamboo_block')
put(50,'beef porkchop mutton chicken rabbit cod salmon');put(80,'tropical_fish pufferfish');put(20,'egg brown_egg blue_egg')
put(10,'cobblestone cobbled_deepslate dirt sand red_sand gravel clay_ball flint snowball netherrack granite diorite andesite tuff cinnabar');put(12,'stone deepslate');put(15,'basalt blackstone calcite dripstone_block mud soul_sand soul_soil end_stone pointed_dripstone sulfur_spike')
put(25,'grass_block podzol mycelium rooted_dirt moss_block pale_moss_block ice moss_carpet');put(80,'obsidian');put(120,'crying_obsidian gilded_blackstone')
put(40,'coal charcoal');put(155,'raw_iron');put(57,'raw_copper');put(235,'raw_gold');put(60,'copper_ingot');put(160,'iron_ingot');put(240,'gold_ingot');put(320,'emerald');put(1200,'diamond');put(25,'redstone');put(30,'lapis_lazuli');put(60,'quartz amethyst_shard')
put(100,'coal_ore deepslate_coal_ore');put(390,'iron_ore deepslate_iron_ore');put(480,'copper_ore deepslate_copper_ore');put(590,'gold_ore deepslate_gold_ore');put(3000,'diamond_ore deepslate_diamond_ore');put(800,'emerald_ore deepslate_emerald_ore');put(250,'redstone_ore deepslate_redstone_ore');put(500,'lapis_ore deepslate_lapis_ore');put(150,'nether_quartz_ore');put(300,'nether_gold_ore')
put(30,'string bone feather gunpowder leather spider_eye rabbit_hide ink_sac slime_ball');put(60,'glow_ink_sac honeycomb armadillo_scute');put(120,'phantom_membrane ender_pearl rabbit_foot turtle_scute nautilus_shell');put(50,'white_wool');put(100,'cobweb')
put(20,'dandelion poppy blue_orchid allium azure_bluet *_tulip oxeye_daisy cornflower lily_of_the_valley closed_eyeblossom open_eyeblossom');put(40,'sunflower lilac rose_bush peony torchflower pitcher_plant');put(10,'pink_petals wildflowers cactus_flower short_grass fern dead_bush bush firefly_bush short_dry_grass tall_dry_grass vine lily_pad seagrass hanging_roots pale_hanging_moss glow_lichen red_shrub')
put(20,'tall_grass large_fern small_dripleaf big_dripleaf spore_blossom mangrove_roots sea_pickle');put(30,'*_coral *_coral_fan');put(60,'*_coral_block');put(30,'prismarine_shard');put(50,'prismarine_crystals');put(150,'sponge wet_sponge')
put(40,'glowstone_dust nether_wart blaze_rod');base['blaze_rod']=150;put(150,'breeze_rod ghast_tear');put(40,'crimson_stem warped_stem stripped_crimson_stem stripped_warped_stem');put(30,'crimson_nylium warped_nylium warped_wart_block nether_wart_block shroomlight crimson_fungus warped_fungus *_froglight');put(10,'crimson_roots warped_roots nether_sprouts twisting_vines weeping_vines');put(30,'chorus_fruit chorus_flower')
put(20,'sculk sculk_vein');put(300,'sculk_sensor sculk_catalyst sculk_shrieker');put(400,'bell saddle name_tag');put(30,'small_amethyst_bud medium_amethyst_bud large_amethyst_bud amethyst_cluster');put(200,'bee_nest experience_bottle')
put(30,'brown_mushroom_block red_mushroom_block mushroom_stem')
put(20,'resin_clump');put(40,'pitcher_pod torchflower_seeds');put(12,'chiseled_soulshale');put(640,'*_nautilus_armor')
# Treasure: a reward for going there.
SOLD='elytra nether_star totem_of_undying ancient_debris netherite_scrap trident heart_of_the_sea echo_shard shulker_shell dragon_breath dragon_head enchanted_golden_apple heavy_core music_disc_* disc_fragment_5 *_pottery_sherd *_banner_pattern *_smithing_template skeleton_skull zombie_head creeper_head piglin_head wither_skeleton_skull wither_rose sniffer_egg turtle_egg goat_horn trial_key ominous_trial_key *_horse_armor *_nautilus_armor chainmail_* conduit beacon nether_wart_never'.split()
put(6000,'elytra nether_star');put(4000,'heavy_core enchanted_golden_apple');put(2400,'totem_of_undying ancient_debris trident heart_of_the_sea dragon_head sniffer_egg');put(800,'music_disc_* echo_shard shulker_shell goat_horn *_smithing_template skeleton_skull zombie_head creeper_head piglin_head wither_skeleton_skull trial_key ominous_trial_key');put(300,'*_pottery_sherd *_banner_pattern dragon_breath wither_rose turtle_egg disc_fragment_5')
put(640,'iron_horse_armor golden_horse_armor copper_horse_armor chainmail_*');put(3600,'diamond_horse_armor')
FAR=set('netherrack nether_quartz_ore nether_gold_ore quartz soul_sand soul_soil basalt blackstone gilded_blackstone glowstone_dust nether_wart blaze_rod ghast_tear crimson_stem warped_stem stripped_crimson_stem stripped_warped_stem crimson_nylium warped_nylium warped_wart_block nether_wart_block shroomlight crimson_fungus warped_fungus crimson_roots warped_roots nether_sprouts twisting_vines weeping_vines end_stone chorus_fruit chorus_flower ender_pearl ancient_debris elytra shulker_shell dragon_breath dragon_head crying_obsidian ochre_froglight pearlescent_froglight verdant_froglight'.split())
# Never dealt in: not to be had in survival, or nothing without what is written inside.
NEVER='air bedrock barrier light jigsaw structure_* test_* *command_block* debug_stick knowledge_book spawner trial_spawner vault end_portal_frame reinforced_deepslate petrified_oak_slab infested_* budding_amethyst farmland dirt_path frogspawn chorus_plant player_head dragon_egg *_spawn_egg *potion tipped_arrow enchanted_book written_book filled_map map *_map suspicious_* firework_* ominous_bottle *bundle *shulker_box sulfur_cube_bucket axolotl_bucket tadpole_bucket *_bucket_of_* damaged_anvil chipped_anvil brittle_ice ice_ball ice_crystal icicle decorated_pot *golem_statue'.split()
never={i for i in items if any(re.fullmatch(p.replace('*','.*'),i) for p in NEVER)}
sold={i for i in items if any(re.fullmatch(p.replace('*','.*'),i) for p in SOLD)}
def tag(t):
    out=[]
    for v in tags[t]['values']:
        v=v if isinstance(v,str) else v['id'];out+=tag(short(v)) if v.startswith('#') else [short(v)]
    return out
def options(x):
    if isinstance(x,list):return [i for y in x for i in options(y)]
    if isinstance(x,dict):return options(x.get('item') or '#'+x['tag'])
    return tag(short(x)) if x.startswith('#') else [short(x)]
BACK={'milk_bucket':'bucket','water_bucket':'bucket','lava_bucket':'bucket','honey_bottle':'glass_bottle','dragon_breath':'glass_bottle'}
ways=[] # result, how many, ingredients (each a list of choices), extra
for r in recipes.values():
    t=short(r['type']);res=r.get('result');
    if not isinstance(res,dict) or 'id' not in res or res.get('components'):continue
    out=short(res['id']);n=res.get('count',1);extra=0
    if t=='crafting_shaped':ing=[options(r['key'][c]) for row in r['pattern'] for c in row if c!=' ']
    elif t=='crafting_shapeless':ing=[options(i) for i in r['ingredients']]
    elif t=='stonecutting':ing=[options(r['ingredient'])]
    elif t in('smelting','blasting','smoking','campfire_cooking'):ing=[options(r['ingredient'])];extra=FUEL
    elif t=='crafting_transmute':ing=[options(r['input']),options(r['material'])]
    elif t=='smithing_transform':ing=[options(r['base']),options(r['addition']),options(r['template'])]
    else:continue
    ways.append((out,n,ing,extra))
def way(a,b,extra=0):
    if a in items and b in items:ways.append((b,1,[[a]],extra))
    else:print('no such way',a,b)
for c in 'white orange magenta light_blue yellow lime pink gray light_gray cyan purple blue brown green red black'.split():way(c+'_concrete_powder',c+'_concrete')
STEP={'exposed_':'','weathered_':'exposed_','oxidized_':'weathered_'}
for i in sorted(items):
    for p,before in STEP.items():
        if i.startswith(p):
            a=before+i[len(p):]
            if a=='copper':a='copper_block'
            if a in items:way(a,i)
ways.append(('creaking_heart',1,[['pale_oak_log'],['pale_oak_log'],['resin_block']],0))
way('bucket','water_bucket');way('bucket','lava_bucket',30);way('bucket','milk_bucket',10);way('bucket','powder_snow_bucket',10)
for f in 'cod salmon tropical_fish pufferfish'.split():ways.append((f+'_bucket',1,[['water_bucket'],[f]],0))
for c in 'tube brain bubble fire horn'.split():
    for k in ('_coral','_coral_fan','_coral_block'):way(c+k,'dead_'+c+k)
ways.append(('honey_bottle',1,[['glass_bottle']],40));ways.append(('honeycomb',1,[],60))
value={i:float(v) for i,v in base.items() if i not in never};how={}
while True:
    changed=False
    for out,n,ing,extra in ways:
        if out in never or out not in items:continue
        total=extra;chosen=[]
        for o in ing:
            o=[i for i in o if i in value]
            if not o:break
            c=min(o,key=lambda i:value[i]-value.get(BACK.get(i),0));chosen.append(c);total+=value[c]-value.get(BACK.get(c),0)
        else:
            v=max(1,total/n)
            if v<value.get(out,math.inf)-1e-9:value[out]=v;how[out]=chosen;changed=True
    if not changed:break
def marked(i,marks,seen=()):
    if i in marks:return True
    return i not in seen and any(marked(c,marks,seen+(i,)) for c in how.get(i,[]))
FOOD=set(tag('villager_plantable_seeds')) if 'villager_plantable_seeds' in tags else set()
EAT=re.compile(r'wheat|carrot|golden_carrot|potato|baked_potato|beetroot|beetroot_soup|bread|apple|golden_apple|cooked_.*|beef|porkchop|mutton|chicken|rabbit|cod|salmon|tropical_fish|pufferfish|egg|brown_egg|blue_egg|cookie|cake|pumpkin_pie|melon_slice|melon|sweet_berries|glow_berries|dried_kelp|mushroom_stew|rabbit_stew|honey_bottle|milk_bucket|sugar|hay_block|kelp|cocoa_beans|dried_kelp_block')
BURN=re.compile(r'coal|charcoal|coal_block|lava_bucket|blaze_rod|torch|coal_ore|deepslate_coal_ore')
RICH=re.compile(r'emerald.*|deepslate_emerald_ore|diamond|diamond_block|.*diamond_ore|gold_ingot|raw_gold.*|gold_block|.*gold_ore|gold_nugget|golden_apple|lapis.*|deepslate_lapis_ore|amethyst.*|netherite.*|music_disc_.*|elytra|nether_star|totem_of_undying|.*_smithing_template')
PARTS=re.compile(r'.*(iron|copper|redstone|piston|rail|minecart|bucket|anvil|hopper|_sword|_axe|_pickaxe|_shovel|_hoe|_spear|_helmet|_chestplate|_leggings|_boots|_horse_armor|_nautilus_armor|chain|repeater|comparator|observer|dispenser|dropper|crafter|lamp|clock|compass|shears|shield|bow|arrow|lightning_rod|cauldron|tnt|target|sensor|tripwire).*')
def kind(i):return 0 if EAT.fullmatch(i) else 2 if BURN.fullmatch(i) else 4 if RICH.fullmatch(i) else 3 if PARTS.fullmatch(i) and not re.search('wool|carpet|glass',i) else 1
kinds={}
def kindof(i):
    """A made thing is of the kind most of its cost goes into."""
    if i not in kinds:
        kinds[i]=kind(i)
        if i in how and how[i]:
            by={}
            for c in how[i]:k=kindof(c);by[k]=by.get(k,0)+value[c]
            kinds[i]=max(by,key=by.get);
            if len(by)>1 or any(c in mixed for c in how[i]):mixed.add(i)
    return kinds[i]
mixed=set();goods=sorted(i for i in value if i not in never);price={i:max(1,math.ceil(value[i]-1e-6)) for i in goods};treasure={i for i in goods if marked(i,sold)};far={i for i in goods if marked(i,FAR)}
for i in goods:kindof(i)
def pays(i,c,ally):
    if i in mixed:return price[i]*(75 if kinds[i]==c else 90)//100
    return price[i]*((75 if kinds[i]==c else 125 if kinds[i]==(c+2)%5 else 100)+10*ally)//100
def asks(i,c,ally):return -(-price[i]*((100 if kinds[i]==c else 150 if kinds[i]==(c+2)%5 else 125)-10*ally)//100)
def won():
    """What could be bought in one village, made into something else in any number of steps, and sold there for more."""
    out=set()
    for c in range(5):
        for ally in (0,1):
            cost={i:asks(i,c,ally) for i in goods if i not in treasure}
            while True:
                changed=False
                for o,n,ing,extra in ways:
                    # Milk, honey and the like come from the world, not from the village.
                    if o not in price or extra not in(0,FUEL) or not ing:continue
                    total=extra*.9
                    for x in ing:
                        x=[cost[i]-cost.get(BACK.get(i),0) for i in x if i in cost]
                        if not x:break
                        total+=max(0,min(x))
                    else:
                        if total/n<cost.get(o,math.inf)-1e-9:cost[o]=total/n;changed=True
                if not changed:break
            out|={i for i in cost if pays(i,c,ally)>cost[i]+1e-9}
    return out
while True:
    bad=won()-mixed
    if not bad:break
    print('no extra for',' '.join(sorted(bad)));mixed|=bad
print('still won by making:',' '.join(sorted(won())) or 'nothing')
lines=['%s %d %d %s'%(i,price[i],kinds[i],('s' if i in treasure else '')+('f' if i in far else '')+('m' if i in mixed else '') or '-') for i in goods]
open(R+'/src/main/resources/data/kinhaven/wares.txt','w',encoding='utf8',newline='\n').write('\n'.join(lines)+'\n')
print(len(lines),'of',len(items),'items. Without a price:',' '.join(sorted(items-set(value)-never)))
