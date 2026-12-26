#!/usr/bin/env python3
"""把 .minecraft/versions 下的 Forge 实例（<id>.json + <id>.jar）打成 APK 内置的 assets/forge_bundle.bin。

产物格式（全部大端网络字节序，与 Java DataInputStream/DataOutputStream 一致；勿单独改一端）：

    int32   magic = 0x46434C42 ("FCLB"，大端)
    int32   formatVersion = 1
    int32   versionCount
    per version:
        int32 len + UTF-8 mcVersion
        int32 len + UTF-8 forgeVersion（已归一化：不含 mc 前缀/后缀）
        int32 len + UTF-8 原始版本 json 文本
        int32 entryCount
        int64 entryTableOffset（相对文件开头，deflate 压缩后的条目表位置）
        int32 entryTableDeflatedLen
    int32   blobCount
    per blob:
        int64 offset（相对文件开头）
        int32 deflatedLen
        int32 rawLen
        int64 crc32（原始内容）
    entry tables（每版本一段：deflate( 重复 entryCount 次: int32 len + UTF-8 entryName, int32 blobIndex )）
    blob data（各 blob 为 raw deflate 流，相同内容只存一份）

用法：
    python scripts/build_forge_bundle.py \
        --versions D:/minecraft/.minecraft/versions \
        --out FCL/src/main/assets/forge_bundle.bin
"""

import argparse
import glob
import hashlib
import json
import os
import re
import struct
import sys
import tempfile
import time
import zipfile
import zlib

MAGIC = 0x46434C42
FORMAT_VERSION = 1


def norm(mc, raw):
    """把 forge 版本号归一化成 BMCLAPI/CurseForge 用的裸版本号（47.4.32 / 10.13.4.1614 …）。"""
    s = raw.strip()
    if s.lower().startswith("forge"):
        s = s[5:].lstrip("-_ ")
    if mc:
        if s.startswith(mc + "-"):
            s = s[len(mc) + 1:]
        esc = re.escape(mc)
        compact = re.escape(mc.replace(".", ""))
        s = re.sub(r"-(?:mc)?" + esc + r"(?:\.\d+)*$", "", s, flags=re.IGNORECASE)
        s = re.sub(r"-mc" + compact + r"$", "", s, flags=re.IGNORECASE)
    return s


def flatten_args(json_obj):
    flat = []
    args = json_obj.get("arguments") or {}
    for a in (args.get("game") or []):
        if isinstance(a, str):
            flat.append(a)
        elif isinstance(a, dict):
            v = a.get("value")
            if isinstance(v, str):
                flat.append(v)
            elif isinstance(v, list):
                flat.extend(x for x in v if isinstance(x, str))
    ma = json_obj.get("minecraftArguments") or ""
    if ma:
        flat.extend(ma.split())
    return flat


def extract_versions(json_obj, dir_name):
    """从版本 json 里取 (mcVersion, forgeVersion)，取不到再退回目录名。"""
    flat = flatten_args(json_obj)
    mc = forge = None

    def flag(name):
        for i, a in enumerate(flat[:-1]):
            if a == name:
                return flat[i + 1]
        return None

    mc = flag("--fml.mcVersion")
    forge = flag("--fml.forgeVersion")
    for lib in json_obj.get("libraries") or []:
        name = lib.get("name") or ""
        for prefix in ("net.minecraftforge:forge:", "net.minecraftforge:fmlloader:",
                       "net.minecraftforge:minecraftforge:"):
            if name.startswith(prefix):
                v = name[len(prefix):].split(":")[0]
                m = re.match(r"^([0-9][0-9.]*)-(.+)$", v)
                if m:
                    if not mc:
                        mc = m.group(1)
                    if not forge:
                        forge = m.group(2)
                elif not forge:
                    forge = v
                break
        if mc and forge:
            break

    m = re.match(r"^(.+?)-[Ff]orge[-_ ]?(.*)$", dir_name)
    if m:
        if not mc:
            mc = m.group(1)
        if not forge:
            forge = m.group(2)
    if not mc or not forge:
        raise ValueError("cannot determine mc/forge version: " + dir_name)
    return mc.strip(), norm(mc.strip(), forge)


def parse_version_dir(versions_root, dir_name):
    d = os.path.join(versions_root, dir_name)
    jpath = os.path.join(d, dir_name + ".json")
    kpath = os.path.join(d, dir_name + ".jar")
    if not (os.path.isfile(jpath) and os.path.isfile(kpath)):
        return None
    with open(jpath, "rb") as f:
        json_bytes = f.read()
    j = json.loads(json_bytes.decode("utf-8"))
    mc, forge = extract_versions(j, dir_name)
    return {"id": dir_name, "mc": mc, "forge": forge, "json": json_bytes, "jar": kpath}


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--versions", default=r"D:\minecraft\.minecraft\versions")
    ap.add_argument("--out", default=os.path.join(os.path.dirname(__file__), "..",
                                                  "FCL", "src", "main", "assets", "forge_bundle.bin"))
    args = ap.parse_args()

    out_path = os.path.abspath(args.out)
    os.makedirs(os.path.dirname(out_path), exist_ok=True)

    versions = []
    seen_keys = {}
    for dir_name in sorted(os.listdir(args.versions)):
        if not os.path.isdir(os.path.join(args.versions, dir_name)):
            continue
        v = parse_version_dir(args.versions, dir_name)
        if v is None:
            continue
        key = (v["mc"], v["forge"])
        if key in seen_keys:
            raise SystemExit("duplicate bundle key %s|%s: %s vs %s" % (v["mc"], v["forge"], seen_keys[key], v["id"]))
        seen_keys[key] = v["id"]
        versions.append(v)
    if not versions:
        raise SystemExit("no Forge versions found in " + args.versions)

    blob_index = {}     # sha1 -> blob index
    blobs = []          # (offset, deflatedLen, rawLen, crc)
    tmp_blob_file = tempfile.NamedTemporaryFile(delete=False)
    tmp_path = tmp_blob_file.name
    blob_pos = 0
    total_entries = 0
    total_raw = 0

    t0 = time.time()
    for v in versions:
        entries = []
        with zipfile.ZipFile(v["jar"]) as z:
            names = set()
            for info in z.infolist():
                if info.is_dir() or info.filename in names:
                    continue
                names.add(info.filename)
                data = z.read(info)
                h = hashlib.sha1(data).digest()
                idx = blob_index.get(h)
                if idx is None:
                    comp = zlib.compressobj(9, zlib.DEFLATED, -15)
                    deflated = comp.compress(data) + comp.flush()
                    idx = len(blobs)
                    blob_index[h] = idx
                    blobs.append((blob_pos, len(deflated), len(data), zlib.crc32(data) & 0xFFFFFFFF))
                    tmp_blob_file.write(deflated)
                    blob_pos += len(deflated)
                entries.append((info.filename, idx))
                total_raw += len(data)
        v["entries"] = entries
        total_entries += len(entries)
        print("  %-42s mc=%-8s forge=%-18s entries=%d" % (v["id"], v["mc"], v["forge"], len(entries)))
    tmp_blob_file.close()
    print("parsed %d versions, %d entries, %d unique blobs, %.1fs" %
          (len(versions), total_entries, len(blobs), time.time() - t0))

    def write_str(f, s):
        b = s.encode("utf-8")
        f.write(struct.pack(">i", len(b)))
        f.write(b)

    entry_tables = []
    for v in versions:
        raw = bytearray()
        for name, idx in v["entries"]:
            nb = name.encode("utf-8")
            raw += struct.pack(">i", len(nb)) + nb + struct.pack(">i", idx)
        comp = zlib.compressobj(9, zlib.DEFLATED, -15)
        entry_tables.append(comp.compress(bytes(raw)) + comp.flush())

    with open(out_path, "wb") as out:
        out.write(struct.pack(">ii", MAGIC, FORMAT_VERSION))
        out.write(struct.pack(">i", len(versions)))
        for v in versions:
            write_str(out, v["mc"])
            write_str(out, v["forge"])
            out.write(struct.pack(">i", len(v["json"])))
            out.write(v["json"])
            out.write(struct.pack(">i", len(v["entries"])))
            out.write(struct.pack(">qi", 0, 0))  # placeholder: entryTableOffset, deflatedLen
        out.write(struct.pack(">i", len(blobs)))
        blob_table_pos = out.tell()
        for i in range(len(blobs)):
            out.write(struct.pack(">qiiq", 0, 0, 0, 0))
        entry_base = out.tell()
        entry_offsets = []
        for tbl in entry_tables:
            entry_offsets.append((out.tell(), len(tbl)))
            out.write(tbl)
        blob_data_start = out.tell()
        with open(tmp_path, "rb") as f:
            while True:
                chunk = f.read(8 * 1024 * 1024)
                if not chunk:
                    break
                out.write(chunk)
        out.flush()
        # 回填 blob 实际位置（此时 blob data 起点已确定）
        out.seek(blob_table_pos)
        for (rel_off, dlen, rawlen, crc) in blobs:
            out.write(struct.pack(">qiiq", blob_data_start + rel_off, dlen, rawlen, crc))
        # 版本记录里回填 entry table 位置：重新定位到每条版本记录的 entry 字段
        out.seek(0)
        out.write(struct.pack(">ii", MAGIC, FORMAT_VERSION))
        out.write(struct.pack(">i", len(versions)))
        for i, v in enumerate(versions):
            write_str(out, v["mc"])
            write_str(out, v["forge"])
            out.write(struct.pack(">i", len(v["json"])))
            out.write(v["json"])
            out.write(struct.pack(">i", len(v["entries"])))
            out.write(struct.pack(">qi", entry_offsets[i][0], entry_offsets[i][1]))
        out.flush()

    os.unlink(tmp_path)
    size = os.path.getsize(out_path)
    print("wrote %s (%.1f MB); index overhead %.1f MB, blob data %.1f MB" %
          (out_path, size / 1e6, (blob_data_start) / 1e6, (size - blob_data_start) / 1e6))


if __name__ == "__main__":
    main()
