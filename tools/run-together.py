"""2つのクライアントを同時に動かし、1つのワールドへ一緒に入る試験 (この計算機の中だけでつなぐ)。

使い方: python tools/run-together.py <番号>   結果は results/map-client-host-<番号>.txt と map-client-guest-<番号>.txt
番号は毎回新しくする。
"""
import pathlib, subprocess, sys

root = pathlib.Path(__file__).resolve().parent.parent
n = sys.argv[1]
signs = root / "run/tests" / f"together-{n}"
if signs.exists():
    sys.exit(f"番号 {n} は使用済み: {signs}")
gradle = str(root / "gradlew.bat")
subprocess.run([gradle, "classes", "-q", "--console=plain"], cwd=root, check=True)
jobs = {}
for part in ("host", "guest"):
    log = open(root / "results" / f"together-{part}-{n}.log", "w", encoding="utf8")
    jobs[part] = subprocess.Popen([gradle, "runMapClientTest", f"-PmapPart={part}", f"-PmapRepeat={part}-{n}", f"-PmapSigns={n}", "--console=plain"], cwd=root, stdout=log, stderr=subprocess.STDOUT)
bad = 0
for part, job in jobs.items():
    try:
        code = job.wait(timeout=600)
    except subprocess.TimeoutExpired:
        signs.mkdir(parents=True, exist_ok=True)
        (signs / "failed").write_text("time")
        code = job.wait(timeout=120)
    print("PASS" if code == 0 else "FAIL", part)
    bad += code != 0
sys.exit(bad)
