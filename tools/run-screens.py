"""画面の試験をいくつか同時に動かす。

使い方: python tools/run-screens.py [-l en_us] <番号> <名前>...   結果は results/map-client-<名前>-<番号>.txt と、同じ名前の画像
"""
import pathlib, re, subprocess, sys

root = pathlib.Path(__file__).resolve().parent.parent
args = sys.argv[1:]
lang = []
if args[0] == "-l":
    lang = [f"-PmapLang={args[1]}"]
    args = args[2:]
n, names = args[0], args[1:]
gradle = str(root / "gradlew.bat")
subprocess.run([gradle, "classes", "-q", "--console=plain"], cwd=root, check=True)
jobs = {}
for name in names:
    log = root / "results" / f"screens-{name}-{n}.log"
    jobs[name] = log, subprocess.Popen([gradle, "runMapClientTest", f"-PmapPart={name}", f"-PmapRepeat={name}-{n}", *lang, "--console=plain"], cwd=root, stdout=open(log, "w", encoding="utf8"), stderr=subprocess.STDOUT)
bad = 0
for name, (log, job) in jobs.items():
    code = job.wait()
    text = re.sub(r".*\[MapClientProbe\] ", "", "\n".join(l for l in log.read_text("utf8", "replace").splitlines() if "[MapClientProbe]" in l))
    fails = [l for l in text.splitlines() if l.startswith("FAIL") or "はみ出す" in l or "失敗" in l]
    print("PASS" if code == 0 else "FAIL", name, text.count("OK  "), "checks")
    print("\n".join("   " + l[:400] for l in fails))
    if code and not fails:
        print("\n".join(l[:300] for l in log.read_text("utf8", "replace").splitlines() if "Error:" in l or "no button" in l)[:1500])
    bad += code != 0
sys.exit(bad)
