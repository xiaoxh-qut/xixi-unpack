import json, urllib.request, urllib.parse, sys

sys.stdout.reconfigure(encoding="utf-8")

BASE = "https://eapi.ciwong.com/gateway"
TOK = "<你的accessToken>"
COMMON = f"brandId=570678343&clientId=20008&accessToken={TOK}"


def get(path, extra=""):
    url = f"{BASE}{path}?{COMMON}{extra}"
    req = urllib.request.Request(url, headers={"User-Agent": "XiXiUpWebStudent/3.3.8.5"})
    try:
        with urllib.request.urlopen(req, timeout=30) as r:
            return json.loads(r.read().decode("utf-8"))
    except Exception as e:
        return {"error": str(e)}


print("=== 1) 作业列表（应用同款请求）===")
r = get("/v2/studentWork/getUserWorks", "&pageSize=20&page=1&workMode=3")
if "error" in r:
    print("  失败:", r)
else:
    d = r.get("data", {})
    print(f"  errcode={r.get('errcode')} 共 {d.get('totalCount')} 份作业")
    for w in d.get("pageList", [])[:5]:
        c = (w.get("workContents") or [{}])[0]
        print(f"   - {w.get('workName')} | {c.get('resourceName')} | packageId={c.get('packageId')} cId={c.get('cId')} versionId={c.get('versionId')}")

print("\n=== 2) 取作业包下载地址（catalogue_info）===")
r = get("/v1/package/catalogue_info",
        "&packageId=10802&cId=1104201&versionId=5034834797551533954&moduleId=15")
print(" ", json.dumps(r, ensure_ascii=False)[:600])

print("\n=== 3) 模拟应用下载 .res 并解出明文 ===")
url = r.get("data", {}).get("downLoadUrl", "")
if url:
    print("  下载地址:", url)
    req = urllib.request.Request(url, headers={"User-Agent": "Mozilla/5.0"})
    raw = urllib.request.urlopen(req, timeout=120).read()
    print("  下载大小:", len(raw))
    import io, zipfile, hashlib
    z = zipfile.ZipFile(io.BytesIO(raw))
    for n in z.namelist():
        if n.endswith("resource.json"):
            data = z.read(n)
            print(f"  {n}: {len(data)} 字节 md5={hashlib.md5(data).hexdigest()[:12]} head={data[:40]!r}")
            obj = json.loads(data.decode("utf-8"))
            print(f"     合法 JSON ✓ 大题数={len(obj.get('items', []))}")
else:
    print("  未拿到下载地址")
