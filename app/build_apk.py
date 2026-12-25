#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""构建「习习向上解包助手」APK（不用 Gradle，直接 aapt2 + javac + d8 + 签名）。

用法：
    python build_apk.py token <accessToken>     # 内置 token 的版本（发同学群）
    python build_apk.py login                   # 手机号短信登录版（自己手机）
    python build_apk.py token <token> --out 名字.apk

签名：qutxssi.jks（storepass/keypass = qutxssi，alias = qutxssi）
"""
import argparse
import os
import shutil
import subprocess
import sys
import zipfile

try:
    sys.stdout.reconfigure(encoding="utf-8", errors="replace")
except Exception:
    pass

HERE = os.path.dirname(os.path.abspath(__file__))
SRC = os.path.join(HERE, "src")
BUILD = os.path.join(HERE, "build")
SDK = r"C:\android-sdk"
BT = os.path.join(SDK, "build-tools", "35.0.0")
PLATFORM = os.path.join(SDK, "platforms", "android-35", "android.jar")
KEYSTORE = os.path.join(HERE, "qutxssi.jks")
KS_PASS = "qutxssi"
KS_ALIAS = "qutxssi"


def run(cmd, cwd=None):
    print("  $", " ".join(str(c) for c in cmd))
    r = subprocess.run(cmd, cwd=cwd, capture_output=True, text=True,
                       encoding="utf-8", errors="replace")
    if r.returncode != 0:
        print(r.stdout)
        print(r.stderr)
        raise SystemExit(f"失败：{cmd[0]}")
    return r


def need(p, what):
    if not os.path.exists(p):
        raise SystemExit(f"缺少 {what}：{p}")


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("mode", choices=["token", "login"])
    ap.add_argument("token", nargs="?", default="")
    ap.add_argument("--out", default=None)
    args = ap.parse_args()

    if args.mode == "token" and not args.token:
        raise SystemExit("token 模式需要提供 accessToken")

    need(os.path.join(BT, "aapt2.exe"), "aapt2")
    need(os.path.join(BT, "d8.bat"), "d8")
    need(os.path.join(BT, "apksigner.bat"), "apksigner")
    need(os.path.join(BT, "zipalign.exe"), "zipalign")
    need(PLATFORM, "android.jar")
    need(KEYSTORE, "签名密钥 qutxssi.jks")

    work = os.path.join(BUILD, args.mode)
    if os.path.isdir(work):
        shutil.rmtree(work)
    os.makedirs(work)

    # 0) 生成 TokenConfig（两种发行模式的唯一差别）
    tpl = open(os.path.join(SRC, "com", "xixi", "unpack", "TokenConfig.java"), encoding="utf-8").read()
    tpl = tpl.replace("%TOKEN%", args.token or "").replace("%MODE%", args.mode)
    src_copy = os.path.join(work, "src")
    shutil.copytree(os.path.join(SRC, "com"), os.path.join(src_copy, "com"))
    with open(os.path.join(src_copy, "com", "xixi", "unpack", "TokenConfig.java"), "w", encoding="utf-8") as f:
        f.write(tpl)

    # 1) aapt2 link
    print("[1/5] aapt2 link")
    base_apk = os.path.join(work, "base.apk")
    run([os.path.join(BT, "aapt2.exe"), "link",
         "--manifest", os.path.join(SRC, "AndroidManifest.xml"),
         "-I", PLATFORM, "--min-sdk-version", "24", "--target-sdk-version", "35",
         "-o", base_apk])

    # 2) javac
    print("[2/5] javac")
    classes = os.path.join(work, "classes")
    os.makedirs(classes, exist_ok=True)
    sources = []
    for root, _, files in os.walk(os.path.join(src_copy, "com")):
        for f in files:
            if f.endswith(".java"):
                sources.append(os.path.join(root, f))
    run(["javac", "-encoding", "UTF-8", "-source", "17", "-target", "17",
         "-classpath", PLATFORM, "-d", classes] + sources)

    # 3) d8
    print("[3/5] d8")
    dex_dir = os.path.join(work, "dex")
    os.makedirs(dex_dir, exist_ok=True)
    class_files = []
    for root, _, files in os.walk(classes):
        for f in files:
            if f.endswith(".class"):
                class_files.append(os.path.join(root, f))
    run([os.path.join(BT, "d8.bat"), "--lib", PLATFORM, "--min-api", "24",
         "--output", dex_dir] + class_files)

    # 4) 合并 dex
    print("[4/5] 打包 dex")
    merged = os.path.join(work, "merged.apk")
    shutil.copyfile(base_apk, merged)
    with zipfile.ZipFile(merged, "a", zipfile.ZIP_DEFLATED) as z:
        for f in os.listdir(dex_dir):
            if f.endswith(".dex"):
                z.write(os.path.join(dex_dir, f), f)

    # 5) 对齐 + 签名
    print("[5/5] 对齐与签名")
    aligned = os.path.join(work, "aligned.apk")
    run([os.path.join(BT, "zipalign.exe"), "-f", "-p", "4", merged, aligned])
    name = args.out or f"习习向上解包助手_{args.mode}.apk"
    out_apk = os.path.join(BUILD, name)
    run([os.path.join(BT, "apksigner.bat"), "sign",
         "--ks", KEYSTORE, "--ks-pass", f"pass:{KS_PASS}", "--key-pass", f"pass:{KS_PASS}",
         "--ks-key-alias", KS_ALIAS, "--out", out_apk, aligned])
    run([os.path.join(BT, "apksigner.bat"), "verify", "--print-certs", out_apk])
    print(f"\n✅ 构建完成（{args.mode}）：{out_apk}  ({os.path.getsize(out_apk)/1024:.0f} KB)")


if __name__ == "__main__":
    main()
