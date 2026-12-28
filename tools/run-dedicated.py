"""専用サーバーに2つのクライアントでつなぐ試験。途中でサーバーを再起動する。1人は日本語、もう1人は英語。サーバーの窓には英語で出る。

使い方: python tools/run-dedicated.py <番号> [--jar]   (番号は毎回新しくする)
--jar を付けると、サーバーは開発用の起動方法を使わず、配布用のjarと Fabric API を mods フォルダーに入れて動かす。
結果は results/map-client-first-<番号>.txt、map-client-second-<番号>.txt、dedicated-server-<番号>.log
サーバーはこの計算機の中 (127.0.0.1) だけで開く。その試験用フォルダーで Minecraft の EULA に同意する。持ち主が2026-12-25に了承した。
"""
import glob, hashlib, json, os, pathlib, shutil, subprocess, sys, time, uuid

root = pathlib.Path(__file__).resolve().parent.parent
n = sys.argv[1]
jar = "--jar" in sys.argv
signs = root / "run/tests" / f"together-{n}"
home = root / "run/tests" / f"dedicated-{n}"
if signs.exists() or home.exists():
    sys.exit(f"番号 {n} は使用済み")
signs.mkdir(parents=True)
home.mkdir(parents=True)
gradle = str(root / "gradlew.bat")
subprocess.run([gradle, "releaseJar" if jar else "classes", "-q", "--console=plain"], cwd=root, check=True)
(home / "eula.txt").write_text("eula=true\n")
(home / "server.properties").write_text("server-ip=127.0.0.1\nserver-port=25599\nonline-mode=false\nlevel-type=minecraft\\:flat\ngamemode=creative\nspawn-protection=0\ngenerate-structures=false\nspawn-monsters=false\n")
# 26.4 の新しいサーバーは、最初からホワイトリストが有効。whitelist add は名前を Mojang へ問い合わせるので、ログインなしの番号を直接書く
def offline(name):
    h = bytearray(hashlib.md5(("OfflinePlayer:" + name).encode()).digest())
    h[6] = h[6] & 15 | 48
    h[8] = h[8] & 63 | 128
    return str(uuid.UUID(bytes=bytes(h)))


(home / "whitelist.json").write_text(json.dumps([{"uuid": offline(x), "name": x} for x in ("ColonyTester", "ColonyGuest")]))
java = os.path.join(os.environ["JAVA_HOME"], "bin", "java.exe") if os.environ.get("JAVA_HOME") else sorted(glob.glob("C:/Program Files/Eclipse Adoptium/jdk-25*"))[-1] + "/bin/java.exe"
args = glob.glob(str(root / "build/loom-cache/argFiles/runVillageLife*"))
if not args:
    sys.exit("先にサーバーの試験を1つ、Gradleで動かす (runVillageLifeCropsTest など)")
launch = [f"-Dfabric.dli.config={root}/.gradle/loom-cache/launch.cfg", "-Dfabric.dli.env=server", "-Dfabric.dli.main=net.fabricmc.loader.impl.launch.knot.KnotServer", "@" + args[0], "net.fabricmc.devlaunchinjector.Main"]
if jar:
    libs = [x.strip().strip('"').replace("\\\\", "\\") for x in pathlib.Path(args[0]).read_text("utf8").split("-classpath" if "-classpath" in pathlib.Path(args[0]).read_text("utf8") else "-cp")[1].strip().splitlines()[0].split(";")]
    api = [x for x in libs if "\\fabric-api\\" in x]
    leave = (str(root), "net.fabricmc.fabric-api", "dev-launch-injector", "fabric-log4j-util", "minecraft-merged", "lwjgl")
    libs = [x for x in libs if not any(y in x for y in leave)]
    libs += glob.glob(os.path.expanduser("~/.gradle/caches/fabric-loom/26.4.1/minecraft-extracted_server.jar"))
    (home / "mods").mkdir()
    shutil.copy(api[0], home / "mods")
    shutil.copy(max((root / "build/release").glob("kinhaven-*.jar"), key=os.path.getmtime), home / "mods")
    launch = ["-cp", ";".join(libs), "net.fabricmc.loader.impl.launch.knot.KnotServer"]
out = root / "results" / f"dedicated-server-{n}.log"
out.write_text("")


class Server:
    def __init__(self):
        self.start = out.stat().st_size
        self.log = open(out, "ab")
        self.p = subprocess.Popen([java, "-Xmx2G", "-Dfile.encoding=UTF-8", "-Dstdout.encoding=UTF-8", "-Dstdin.encoding=UTF-8", "-Dcolony.performanceLog=false", "--enable-native-access=ALL-UNNAMED", "--sun-misc-unsafe-memory-access=allow", *launch, "nogui"],
                                  cwd=home, stdin=subprocess.PIPE, stdout=self.log, stderr=subprocess.STDOUT)
        self.wait("Done (", 90)

    def text(self):
        return out.read_bytes()[self.start:].decode("utf8", "replace")

    def wait(self, words, limit):
        end = time.time() + limit
        while words not in self.text():
            if self.p.poll() is not None or time.time() > end:
                raise RuntimeError("サーバー: 出てこない: " + words)
            time.sleep(.3)

    def say(self, *lines):
        for line in lines:
            self.p.stdin.write((line + "\n").encode("utf8"))
        self.p.stdin.flush()

    def stop(self):
        self.say("stop")
        self.p.wait(60)
        if self.p.returncode:
            raise RuntimeError(f"サーバーの終了コード {self.p.returncode}")


def sign(s, text=""):
    (signs / (s + ".tmp")).write_text(text)
    (signs / (s + ".tmp")).rename(signs / s)


def turn(*names, limit=240):
    end = time.time() + limit
    while not all((signs / s).exists() for s in names):
        if (signs / "failed").exists() or time.time() > end or any(c.poll() for c in clients.values()):
            raise RuntimeError("クライアント: 来ない: " + " ".join(names))
        time.sleep(.2)


clients = {}
server = None
bad = 0
try:
    for part, lang in (("first", "ja_jp"), ("second", "en_us")):
        log = open(root / "results" / f"dedicated-{part}-{n}.log", "wb")
        clients[part] = subprocess.Popen([gradle, "runMapClientTest", f"-PmapPart={part}", f"-PmapRepeat={part}-{n}", f"-PmapSigns={n}", f"-PmapLang={lang}", "--console=plain"], cwd=root, stdout=log, stderr=subprocess.STDOUT)
    server = Server()
    sign("open-1")
    turn("in-1-first", "in-1-second")
    server.say("time set 1000", "op ColonyTester", "execute as ColonyTester at @s run colony core sample")
    server.wait("10 residents will come", 20)
    time.sleep(3)
    server.say("tp ColonyGuest ColonyTester")
    sign("village")
    turn("calm-first", "calm-second")
    server.say("execute as ColonyTester at @s run colony core raid 3")
    for _ in range(45):
        # 結果は村の人にだけ知らされるので、状況をたずねる
        time.sleep(3)
        server.say("execute as ColonyTester at @s run colony core raid status")
        if "Last raid" in server.text():
            break
    server.wait("Last raid", 3)
    time.sleep(2)
    server.say("execute as ColonyTester at @s run colony core people")
    server.wait("average fullness", 10)
    alive = server.text().split("average fullness")[0].rsplit("Residents ", 1)[1].split(" ")[0]
    sign("stop")
    turn("out-first", "out-second")
    server.stop()
    server = Server()
    if not list(home.glob("world/**/core_bonds.dat")):
        raise RuntimeError("仲の良さが保存されていない")
    sign("open-2", alive)
    turn("done-first", "done-second")
    server.stop()
    server = None
    errors = [x for x in out.read_text("utf8", "replace").splitlines() if ("/ERROR]" in x or "Exception" in x) and "No key layers in MapLike[{}]" not in x and x.strip() != "io.netty.channel.StacklessClosedChannelException"]
    # 除いた2つはゲーム自身のもの: 平らな世界の設定を省いた時と、2人が同時に抜けて「退出しました」が届かなかった時
    print("PASS" if not errors else "FAIL", "server 住民", alive, *errors[:5])
    bad += bool(errors)
except Exception as e:
    print("FAIL", e)
    bad += 1
    if not (signs / "failed").exists():
        (signs / "failed").write_text(str(e))
finally:
    if server and server.p.poll() is None:
        server.p.kill()
for part, c in clients.items():
    code = c.wait(timeout=120)
    print("PASS" if code == 0 else "FAIL", part)
    bad += code != 0
sys.exit(bad)
