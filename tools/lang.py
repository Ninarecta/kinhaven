"""Keeps the languages together. The Japanese sentence in the code, inside Tr.of("..."), is the key.
usage: python tools/lang.py          writes ja_jp.json from the code, sorts en_us.json like the code, and lists what is wrong
       python tools/lang.py --check  only lists it. Ends with 1 when something is wrong.
For a new sentence, add its English to en_us.json. %2$s stands for the second thing which goes in. Names of things with an id (item.kinhaven...) stand first in both files."""
import glob,json,os,re,sys
R=os.path.dirname(os.path.dirname(os.path.abspath(__file__)));L=R+'/src/main/resources/assets/kinhaven/lang/';J=R+'/src/main/java/kinhaven/'
sys.stdout.reconfigure(encoding='utf8')
read=lambda p:open(p,encoding='utf8').read()
ja,en=json.loads(read(L+'ja_jp.json')),json.loads(read(L+'en_us.json'))
asian=lambda s:re.search('[\u3000-\u9fff\uff00-\uffef]',s)
keys={}
for f in sorted(glob.glob(J+'**/*.java',recursive=True)):
    if re.search(r'(Probe|Check|Experiment|Tr)\.java$',f):continue
    for m in re.finditer(r'Tr\.of\("((?:[^"\\]|\\.)*)"',read(f)):keys[json.loads('"'+m[1]+'"')]=os.path.basename(f)
def words(f,name):
    m=re.search(r'\b'+name+r'=(?:"([^"]*)"|\{([^}]*)\})',read(J+f));return m[1].split() if m[1] else re.findall('"([^"]+)"',m[2])
# Names, which Tr.known finds in what was saved.
for w in words('ResidentProfile.java','NAMES')+words('npc/People.java','NAMES')+words('realm/Realms.java','NAMES')+words('npc/Theme.java','SECOND'):keys[w]='names'
for w in words('npc/Theme.java','FIRST')+words('npc/Theme.java','BEFORE'):keys[w+'%s']='names'
for w in ['住民','村','家','捕虜','%s・%s','%s村','%s町','%sの都','%sの国','%sの村','自分の家']:keys[w]='names'
for l in read(J+'npc/Palette.java').split('"""')[1].strip().split('\n'):keys[l.split()[1]]='Palette.java'
ids=[k for k in ja if re.fullmatch(r'[a-z_.]+',k)];bad=[]
places=lambda s:sorted(re.findall(r'%(?:\d\$)?s',re.sub('%%','',s)).__len__() for _ in [0])
for k,f in keys.items():
    if k not in en:bad.append(f'no English: {k}  ({f})');continue
    if places(k)!=places(en[k]) or re.sub(r'%%|%(\d\$)?s','',en[k]).count('%'):bad.append(f'other places for %s: {k} = {en[k]}')
    if asian(en[k]):bad.append(f'Japanese in the English: {en[k]}')
bad+=[f'no English: {k}' for k in ids if k not in en]+[f'not used any more: {k}' for k in en if k not in keys and k not in ids]
new_ja={k:ja[k] for k in ids}|{k:k.split('##')[0] for k in keys}
if '--check' in sys.argv:
    if new_ja!=ja:bad.append('ja_jp.json is old: run python tools/lang.py')
else:
    for p,d in ('ja_jp',new_ja),('en_us',{k:en[k] for k in [*ids,*keys,*en] if k in en}):
        with open(L+p+'.json','w',encoding='utf8',newline='\n') as o:json.dump(d,o,ensure_ascii=False,indent=1);o.write('\n')
print(*bad,sep='\n');print(len(keys)+len(ids),'sentences,',len(bad),'to look at');sys.exit(bool(bad))
