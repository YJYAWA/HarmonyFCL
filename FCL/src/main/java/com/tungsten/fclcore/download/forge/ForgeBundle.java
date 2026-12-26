/*
 * Hello Minecraft! Launcher
 * Copyright (C) 2020  huangyuhui <huanghongxun2008@126.com> and contributors
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */
package com.tungsten.fclcore.download.forge;

import com.tungsten.fclcore.game.Version;
import com.tungsten.fclcore.util.gson.JsonUtils;
import com.tungsten.fclcore.util.io.FileUtils;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.Channels;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import java.util.zip.CRC32;
import java.util.zip.DataFormatException;
import java.util.zip.Inflater;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * 只读的 Forge 实例内置包（assets/forge_bundle.bin），由 {@code scripts/build_forge_bundle.py} 生成。
 *
 * <p>每个版本存一份完整版本 json + 客户端 jar 的全部条目。jar 条目按内容去重后以 raw deflate
 * 存成连续 blob，条目表（名字 → blob 下标）单独压缩；这样 62 个实例的 jar 在 APK 里从 1.2 GB
 * 降到约 650 MB。</p>
 *
 * <p>文件格式与生成脚本强耦合，改一端必须同时改另一端（见脚本头注释）。</p>
 */
public final class ForgeBundle {

    public static final int MAGIC = 0x46434C42;
    public static final int FORMAT_VERSION = 1;

    public static final class BundleVersion {
        private final String mcVersion;
        private final String forgeVersion;
        private final byte[] json;
        private final int entryCount;
        private final long entryTableOffset;
        private final int entryTableDeflatedLength;

        BundleVersion(String mcVersion, String forgeVersion, byte[] json, int entryCount, long entryTableOffset, int entryTableDeflatedLength) {
            this.mcVersion = mcVersion;
            this.forgeVersion = forgeVersion;
            this.json = json;
            this.entryCount = entryCount;
            this.entryTableOffset = entryTableOffset;
            this.entryTableDeflatedLength = entryTableDeflatedLength;
        }

        public String getMcVersion() {
            return mcVersion;
        }

        public String getForgeVersion() {
            return forgeVersion;
        }

        public byte[] getJson() {
            return json.clone();
        }
    }

    private final FileChannel channel;
    private final long baseOffset;
    private final List<BundleVersion> versions;
    private final long[] blobOffsets;
    private final int[] blobDeflatedLengths;
    private final int[] blobRawLengths;
    private final long[] blobChecksums;

    private ForgeBundle(FileChannel channel, long baseOffset, List<BundleVersion> versions,
                        long[] blobOffsets, int[] blobDeflatedLengths, int[] blobRawLengths, long[] blobChecksums) {
        this.channel = channel;
        this.baseOffset = baseOffset;
        this.versions = versions;
        this.blobOffsets = blobOffsets;
        this.blobDeflatedLengths = blobDeflatedLengths;
        this.blobRawLengths = blobRawLengths;
        this.blobChecksums = blobChecksums;
    }

    /**
     * 读取内置包的头部元数据（版本目录 + blob 表）。条目表与 blob 内容按需随机读。
     * 注意：不关闭 {@code channel}（Android 上它是 APK 的 fd，由调用方持有）。
     */
    public static ForgeBundle read(FileChannel channel, long baseOffset) throws IOException {
        channel.position(baseOffset);
        DataInputStream in = new DataInputStream(new BufferedInputStream(Channels.newInputStream(channel), 1 << 16));
        int magic = in.readInt();
        int format = in.readInt();
        if (magic != MAGIC || format != FORMAT_VERSION) {
            throw new IOException("Unsupported forge bundle: magic=" + Integer.toHexString(magic) + ", format=" + format);
        }

        int versionCount = in.readInt();
        List<BundleVersion> versions = new ArrayList<>(versionCount);
        for (int i = 0; i < versionCount; i++) {
            String mcVersion = readString(in);
            String forgeVersion = readString(in);
            byte[] json = new byte[in.readInt()];
            in.readFully(json);
            int entryCount = in.readInt();
            long entryTableOffset = in.readLong();
            int entryTableDeflatedLength = in.readInt();
            versions.add(new BundleVersion(mcVersion, forgeVersion, json, entryCount, entryTableOffset, entryTableDeflatedLength));
        }

        int blobCount = in.readInt();
        long[] blobOffsets = new long[blobCount];
        int[] blobDeflatedLengths = new int[blobCount];
        int[] blobRawLengths = new int[blobCount];
        long[] blobChecksums = new long[blobCount];
        for (int i = 0; i < blobCount; i++) {
            blobOffsets[i] = in.readLong();
            blobDeflatedLengths[i] = in.readInt();
            blobRawLengths[i] = in.readInt();
            blobChecksums[i] = in.readLong();
        }

        return new ForgeBundle(channel, baseOffset, Collections.unmodifiableList(versions),
                blobOffsets, blobDeflatedLengths, blobRawLengths, blobChecksums);
    }

    public List<BundleVersion> getVersions() {
        return versions;
    }

    public List<BundleVersion> versionsFor(String mcVersion) {
        List<BundleVersion> result = new ArrayList<>();
        for (BundleVersion version : versions) {
            if (version.mcVersion.equals(mcVersion)) {
                result.add(version);
            }
        }
        return result;
    }

    /**
     * 按 (mcVersion, forgeVersion) 找内置实例：先精确匹配（归一化后），匹配不到则回落到同一 MC 版本的内置 Forge。
     * 内置包每个 MC 版本通常只收了一个 Forge 构建，而整合包/版本列表请求的构建号往往不同（如 47.3.0 vs 47.4.32），
     * 回落可让这些请求直接抽内置实例，而不是退回已移除的在线安装器流程（会先下载原版、离线时静默卡住）。
     */
    public BundleVersion find(String mcVersion, String forgeVersion) {
        String normalized = normalizeForgeVersion(mcVersion, forgeVersion);
        BundleVersion fallback = null;
        for (BundleVersion version : versions) {
            if (!version.mcVersion.equals(mcVersion)) {
                continue;
            }
            if (version.forgeVersion.equals(normalized)) {
                return version;
            }
            if (fallback == null) {
                fallback = version;
            }
        }
        return fallback;
    }

    /**
     * 把各来源的 Forge 版本号归一化成内置包使用的裸版本号：
     * 去掉 "forge" 前缀、mc 前缀（1.20.1-47.4.32）与后缀（1.7.10-10.13.4.1614-1.7.10、-mc172、-1.10.0）。
     */
    public static String normalizeForgeVersion(String mcVersion, String raw) {
        String s = raw == null ? "" : raw.trim();
        if (s.toLowerCase(Locale.ROOT).startsWith("forge")) {
            s = s.substring("forge".length()).replaceFirst("^[-_ ]+", "");
        }
        String mc = mcVersion == null ? "" : mcVersion.trim();
        if (!mc.isEmpty()) {
            if (s.startsWith(mc + "-")) {
                s = s.substring(mc.length() + 1);
            }
            s = s.replaceFirst("-(?i:mc)?" + Pattern.quote(mc) + "(\\.\\d+)*$", "");
            s = s.replaceFirst("-(?i:mc)" + Pattern.quote(mc.replace(".", "")) + "$", "");
        }
        return s;
    }

    /** 从内置 json 解析版本对象并把 id 改成目标实例名（jar 名随之变为 &lt;targetName&gt;.jar）。 */
    public Version parseVersion(BundleVersion bundled, String targetName) {
        return JsonUtils.fromNonNullJson(new String(bundled.json, StandardCharsets.UTF_8), Version.class).setId(targetName);
    }

    /**
     * 把内置版本的 json 与 jar 抽取到版本目录，文件名按 {@code targetName} 改名。
     * 重复调用是幂等的（先写临时文件再替换）。
     */
    public synchronized void extract(BundleVersion bundled, String targetName, File versionRoot) throws IOException {
        if (!versionRoot.isDirectory() && !versionRoot.mkdirs()) {
            throw new IOException("Cannot create directory " + versionRoot);
        }
        Version version = parseVersion(bundled, targetName);
        FileUtils.writeText(new File(versionRoot, targetName + ".json"), JsonUtils.GSON.toJson(version));

        File jar = new File(versionRoot, targetName + ".jar");
        File tmp = new File(versionRoot, targetName + ".jar.tmp");
        try {
            extractJar(bundled, tmp);
            Files.move(tmp.toPath(), jar.toPath(), StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(tmp.toPath());
        }
    }

    private void extractJar(BundleVersion bundled, File target) throws IOException {
        byte[] table = inflate(readAt(bundled.entryTableOffset, bundled.entryTableDeflatedLength), -1);
        DataInputStream entries = new DataInputStream(new ByteArrayInputStream(table));
        try (ZipOutputStream zip = new ZipOutputStream(new BufferedOutputStream(new FileOutputStream(target)))) {
            for (int i = 0; i < bundled.entryCount; i++) {
                String entryName = readString(entries);
                int blobIndex = entries.readInt();
                zip.putNextEntry(new ZipEntry(entryName));
                zip.write(readBlob(blobIndex));
                zip.closeEntry();
            }
        }
    }

    private byte[] readBlob(int index) throws IOException {
        byte[] data = inflate(readAt(blobOffsets[index], blobDeflatedLengths[index]), blobRawLengths[index]);
        CRC32 crc = new CRC32();
        crc.update(data);
        if (crc.getValue() != blobChecksums[index]) {
            throw new IOException("Corrupted forge bundle blob #" + index);
        }
        return data;
    }

    private byte[] readAt(long offset, int length) throws IOException {
        byte[] data = new byte[length];
        ByteBuffer buffer = ByteBuffer.wrap(data);
        long position = baseOffset + offset;
        while (buffer.hasRemaining()) {
            int read = channel.read(buffer, position);
            if (read < 0) {
                throw new IOException("Unexpected end of forge bundle");
            }
            position += read;
        }
        return data;
    }

    private static byte[] inflate(byte[] input, int expectedLength) throws IOException {
        Inflater inflater = new Inflater(true);
        try {
            inflater.setInput(input);
            byte[] output = expectedLength >= 0 ? new byte[expectedLength] : new byte[Math.max(1024, input.length * 4)];
            int count = 0;
            while (!inflater.finished()) {
                if (count == output.length) {
                    if (expectedLength >= 0) {
                        throw new IOException("Inflated data is larger than expected");
                    }
                    output = Arrays.copyOf(output, output.length * 2);
                }
                int n;
                try {
                    n = inflater.inflate(output, count, output.length - count);
                } catch (DataFormatException e) {
                    throw new IOException("Malformed deflate stream in forge bundle", e);
                }
                if (n == 0 && (inflater.needsInput() || inflater.needsDictionary())) {
                    throw new IOException("Truncated deflate stream in forge bundle");
                }
                count += n;
            }
            if (expectedLength >= 0 && count != expectedLength) {
                throw new IOException("Unexpected inflated length: " + count + " != " + expectedLength);
            }
            return count == output.length ? output : Arrays.copyOf(output, count);
        } finally {
            inflater.end();
        }
    }

    private static String readString(DataInputStream in) throws IOException {
        byte[] bytes = new byte[in.readInt()];
        in.readFully(bytes);
        return new String(bytes, StandardCharsets.UTF_8);
    }
}
