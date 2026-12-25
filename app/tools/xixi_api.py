#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
习习向上 · 云端取包助手（电脑端）
====================================
用法：
    python xixi_api.py list                 列出账号下所有作业（名称/版本号/包信息）
    python xixi_api.py get <序号>            下载第 N 份作业的原始包并解出明文 JSON
    python xixi_api.py getall               全部下载并解包
    python xixi_api.py push                 把登录会话推送到手机（给 APK 用）

会话 token 自动从习习向上客户端日志里提取（无需手输账号密码）。
"""
import glob
import io
import json
import os
import re
import subprocess
import sys
import zipfile
import urllib.request

try:
    sys.stdout.reconfigure(encoding="utf-8", errors="replace")
except Exception:
    pass

CLIENT_DIR = r"G:\XiXiUpWebStudent"
LOG_DIR = os.path.join(CLIENT_DIR, "Log")
GATEWAY = "https://eapi.ciwong.com/gateway"
BRAND_ID = "570678343"
CLIENT_ID = "20008"
ADB = r"G:\android-tools\platform-tools\adb.exe"
OUT_DIR = os.path.join(os.path.dirname(os.path.abspath(__file__)), "解包结果")


def log(*a):
    print(*a)
    sys.stdout.flush()


# ------------------------------------------------------------------ 会话

def token_from_logs():
    """从客户端日志里取最近一次成功登录的 accessToken"""
    best = ""
    for lg in sorted(glob.glob(os.path.join(LOG_DIR, "*.txt")), key=os.path.getmtime):
        if os.path.getsize(lg) < 200:
            continue
        txt = open(lg, "rb").read().decode("gbk", errors="replace")
        toks = re.findall(r"accessToken=([0-9a-f]{40})", txt)
        if toks:
            best = toks[-1]
    return best


def api_get(path, token, extra=""):
    url = f"{GATEWAY}{path}?brandId={BRAND_ID}&clientId={CLIENT_ID}&accessToken={token}{extra}"
    req = urllib.request.Request(url, headers={"User-Agent": "XiXiUpWebStudent/3.3.8.5"})
    with urllib.request.urlopen(req, timeout=30) as r:
        return json.loads(r.read().decode("utf-8"))


def fetch_works(token, page=1):
    r = api_get("/v2/studentWork/getUserWorks", token, f"&pageSize=50&page={page}&workMode=3")
    data = r.get("data") or {}
    out = []
    for w in data.get("pageList", []):
        for c in (w.get("workContents") or []):
            out.append({
                "workName": w.get("workName", ""),
                "resourceName": c.get("resourceName", ""),
                "packageId": c.get("packageId", ""),
                "cId": c.get("cId", ""),
                "moduleId": c.get("moduleId", "15"),
                "versionId": c.get("versionId", ""),
                "showScore": c.get("showScore", ""),
                "submitCount": c.get("submitCount", 0),
            })
    return out


def fetch_plain(token, w):
    r = api_get("/v2/package/catalogue_info", token,
                f"&packageId={w['packageId']}&cId={w['cId']}"
                f"&versionId={w['versionId']}&moduleId={w['moduleId']}")
    data = r.get("data") or {}
    url = data.get("downLoadUrl") or ""
    if not url:
        raise RuntimeError(f"服务器没给下载地址：{w['resourceName']}（可能尚未发布或已下线）")
    log(f"      下载 {url.rsplit('/', 1)[-1]}  ({data.get('fileSize')} 字节)")
    req = urllib.request.Request(url, headers={"User-Agent": "Mozilla/5.0"})
    raw = urllib.request.urlopen(req, timeout=180).read()
    z = zipfile.ZipFile(io.BytesIO(raw))
    saved = []
    for n in z.namelist():
        if n.endswith("resource.json") or n.endswith("resource_h5.json"):
            with open(os.path.join(OUT_DIR, os.path.basename(n)), "wb") as f:
                f.write(z.read(n))
            saved.append(os.path.basename(n))
    return saved, data.get("hash", "")


# ------------------------------------------------------------------ 推送

def adb_device():
    if not os.path.exists(ADB):
        return None
    out = subprocess.run([ADB, "devices"], capture_output=True, text=True,
                         encoding="utf-8", errors="replace").stdout
    for line in out.splitlines()[1:]:
        if "\tdevice" in line:
            return line.split("\t")[0].strip()
    return None


def push_session(token, works):
    dev = adb_device()
    if not dev:
        log("！没找到已连接的安卓设备，无法推送")
        return False
    os.makedirs(OUT_DIR, exist_ok=True)
    payload = {"accessToken": token, "brandId": BRAND_ID, "clientId": CLIENT_ID,
               "works": works, "time": __import__("time").strftime("%Y-%m-%d %H:%M:%S")}
    local = os.path.join(OUT_DIR, "xixi_session.json")
    with open(local, "w", encoding="utf-8") as f:
        json.dump(payload, f, ensure_ascii=False, indent=1)
    r = subprocess.run([ADB, "-s", dev, "push", local, "/sdcard/Download/xixi_session.json"],
                       capture_output=True, text=True, encoding="utf-8", errors="replace")
    ok = ("1 file pushed" in (r.stdout or "")) or ("1 file pushed" in (r.stderr or ""))
    log(("✓ 已推送到手机：/sdcard/Download/xixi_session.json" if ok
         else "✗ 推送失败：" + (r.stderr or r.stdout).strip()[:120]))
    return ok


# ------------------------------------------------------------------ 主流程

def main():
    cmd = sys.argv[1] if len(sys.argv) > 1 else "list"
    token = token_from_logs()
    if not token:
        log("！没在客户端日志里找到 accessToken。")
        log("  请先在电脑端习习向上客户端登录一次（打开软件即可），再重试。")
        return 1
    log(f"已从客户端日志取到 accessToken：{token[:8]}…\n")

    works = fetch_works(token)
    log(f"共 {len(works)} 份作业：")
    for i, w in enumerate(works, 1):
        log(f"  {i:3d}. {w['workName']} ｜ {w['resourceName']} ｜ version={w['versionId']}"
            f" ｜ 状态={w['showScore']}")
    log("")

    if cmd == "list":
        return 0

    if cmd == "push":
        push_session(token, works)
        return 0

    if cmd == "get":
        if len(sys.argv) < 3:
            log("用法：python xixi_api.py get <序号>")
            return 1
        idx = int(sys.argv[2]) - 1
        if not (0 <= idx < len(works)):
            log("序号超出范围")
            return 1
        targets = [works[idx]]
    elif cmd == "getall":
        targets = works
    else:
        log("未知命令")
        return 1

    os.makedirs(OUT_DIR, exist_ok=True)
    ok = 0
    for w in targets:
        log(f"[{w['resourceName']}] version={w['versionId']}")
        try:
            saved, h = fetch_plain(token, w)
            log(f"      ✓ 已解包：{', '.join(saved)}  hash={h}")
            ok += 1
        except Exception as e:
            log(f"      ✗ 失败：{e}")
        log("")
    log(f"完成 {ok}/{len(targets)}，输出目录：{OUT_DIR}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
