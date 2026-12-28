"""Runs server tests side by side. Compile first (gradlew classes); run one server task through Gradle once, so that its argFile exists.
usage: python tools/run-tests.py <repeat> [-j N] name... ; "a+b" runs b after a in the same world; town-run@100 sets the people; town-old@NAME opens run/tests/town-old-NAME-<repeat>, a copy of an old world. siege-run opens run/tests/siege-run-<repeat>, a copy of a village which was played, and raids it (COLONY_PROPS=colony.siege.raids=20,colony.siege.tower=false). Not for measuring tick times.
town-crash ends its server the hard way, with code 99. life-read can fail when many servers run at once: they then tick for over a minute of game time before the test begins,
and saved jobs run out. Repeat it with few others."""
import sys,os,subprocess,time,glob
from concurrent.futures import ThreadPoolExecutor
R=os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
a=sys.argv[1:];n=a.pop(0);jobs=5
if a and a[0]=='-j':a.pop(0);jobs=int(a.pop(0))
P={'core':('village_core_probe','core','village-core',{}),'life':('village_life_probe','life','village-life',{'write':'restart','read':'restart'}),
   'rooms':('room_probe','room','rooms',{'sleep':'restart','wake':'restart'}),'raid':('raid_probe','raids','core-raid',{'save':'restart','resume':'restart'}),
   'map':('map_probe','map','map',{'again':'events'}),'captive':('captive_probe','captive','captive',{'resume':'save'}),'npc':('npc_probe','npc','npc',{'resume':'save'}),'gather':('gather_probe','gather','gather',{}),'first':('first_probe','first','first',{'resume':'save'}),'trade':('trade_probe','trade','trade',{'resume':'save','recover':'crash'}),'build':('build_probe','build','build',{'resume':'save','moored':'ports'}),'town':('town_probe','town','town',{'recover':'crash'}),'siege':('siege_test_probe','siege','siege',{}),'street':('street_probe','street','street',{'resume':'save'})}
java=sorted(glob.glob(r'C:\Program Files\Eclipse Adoptium\jdk-25*'))[-1]+r'\bin\java.exe'
# The newest: older ones may belong to an earlier version of the game.
arg=max(glob.glob(R+'/build/loom-cache/argFiles/run*Test'),key=os.path.getmtime)
# A copy of what is compiled now, so that the next change can be compiled while these run.
import shutil
S=f'{R}/build/snap/{n}-{os.getpid()}'
for part in('classes/java/main','resources/main'):shutil.copytree(f'{R}/build/{part}',S,dirs_exist_ok=True)
a_=open(arg,encoding='utf8').read();W=R.replace('/','\\')
for x,y in((W+'\\build\\classes\\java\\main',S.replace('/','\\')),(W+'\\build\\resources\\main;','')):
    for esc in(1,2):a_=a_.replace(x.replace('\\','\\'*esc),y.replace('\\','\\'*esc))
arg=S+'.args';open(arg,'w',encoding='utf8').write(a_)
def one(t):
    g,p=t.split('-',1);people='10'
    if '@' in p:p,people=p.split('@')
    f,key,out,share=P[g];d=f'{out}-{share.get(p,p)}'+(f'-{people}' if g=='town' else '')+f'-{n}'
    if g=='core':d=f'{out}-{n}'
    run=f'{R}/run/tests/{d}';os.makedirs(run,exist_ok=True);o=R+'/results'
    with open(run+'/server.properties','a') as s:pass
    props={f'colony.{key}.repeat':n,'colony.probe.output':o,'fabric-api.gametest':'true','fabric-api.gametest.filter':f'kinhaven:{f}_{p}',
      'fabric-api.gametest.report-file':f'{o}/{out}-{p}-{n}-report.xml','fabric.dli.config':R+'/.gradle/loom-cache/launch.cfg','fabric.dli.env':'server','fabric.dli.main':'net.fabricmc.loader.impl.launch.knot.KnotServer'}
    props.update(x.split('=',1) for x in os.environ.get('COLONY_PROPS','').split(',') if x)
    if g=='town':props['colony.town.people']=people
    if p=='old':props['colony.town.old']=people;props['colony.town.people']='10'
    cmd=[java,'-Xmx2G',*[f'-D{k}={v}' for k,v in props.items()],'@'+arg,'--enable-native-access=ALL-UNNAMED','--sun-misc-unsafe-memory-access=allow','-Dfile.encoding=UTF-8','-Dstdout.encoding=UTF-8','net.fabricmc.devlaunchinjector.Main','nogui']
    b=time.time()
    with open(f'{run}/out-{p}.log','wb') as l:c=subprocess.call(cmd,cwd=run,stdout=l,stderr=subprocess.STDOUT)
    x=open(f'{run}/out-{p}.log',encoding='utf8',errors='replace').read()
    bad=[i.split('] ',4)[-1] for i in x.splitlines() if '] FAIL ' in i or 'ailed!' in i][:3]
    ok=c==(99 if p=='crash' else 0) and not bad;print(('PASS' if ok else f'FAIL({c})'),t,f'{time.time()-b:.0f}s',*bad,sep='  ',flush=True);return ok
def chain(c):
    for t in c.split('+'):
        if not one(t):return False
    return True
with ThreadPoolExecutor(jobs) as e:good=all(list(e.map(chain,a)))
shutil.rmtree(S,ignore_errors=True);os.remove(arg);sys.exit(0 if good else 1)
