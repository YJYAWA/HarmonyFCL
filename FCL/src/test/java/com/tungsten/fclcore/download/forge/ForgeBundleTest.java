package com.tungsten.fclcore.download.forge;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.tungsten.fclcore.game.Version;

import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.CRC32;

/**
 * 用一份最小的合成内置包验证 ForgeBundle 的格式解析、版本号归一化匹配与 jar/json 抽取。
 * 格式必须与 scripts/build_forge_bundle.py 一致（改一端要改另一端）。
 */
public class ForgeBundleTest {

    @Test
    public void normalizesForgeVersionsFromAllSources() {
        assertEquals("47.4.32", ForgeBundle.normalizeForgeVersion("1.20.1", "47.4.32"));
        assertEquals("47.4.32", ForgeBundle.normalizeForgeVersion("1.20.1", "1.20.1-47.4.32"));
        assertEquals("10.13.4.1614", ForgeBundle.normalizeForgeVersion("1.7.10", "10.13.4.1614-1.7.10"));
        assertEquals("10.12.2.1161", ForgeBundle.normalizeForgeVersion("1.7.2", "10.12.2.1161-mc172"));
        assertEquals("12.18.0.2000", ForgeBundle.normalizeForgeVersion("1.10", "12.18.0.2000-1.10.0"));
        assertEquals("7.8.1.738", ForgeBundle.normalizeForgeVersion("1.5.2", "Forge7.8.1.738"));
        assertEquals("62.0.9", ForgeBundle.normalizeForgeVersion("26.1", "forge-26.1-62.0.9"));
    }

    @Test
    public void readsFindsAndExtractsSyntheticBundle() throws Exception {
        byte[] shared = "shared class bytes".getBytes(StandardCharsets.UTF_8);
        byte[] extraA = "only in version A".getBytes(StandardCharsets.UTF_8);
        byte[] extraB = "only in version B".getBytes(StandardCharsets.UTF_8);

        List<byte[]> blobs = Arrays.asList(shared, extraA, extraB);
        Map<String, List<String[]>> versionEntries = new LinkedHashMap<>();
        versionEntries.put("1.20.1|47.4.32", Arrays.asList(
                new String[]{"a/Shared.class", "0"}, new String[]{"a/OnlyA.class", "1"}, new String[]{"META-INF/MANIFEST.MF", "0"}));
        versionEntries.put("1.7.10|10.13.4.1614", Arrays.asList(
                new String[]{"b/Shared.class", "0"}, new String[]{"b/OnlyB.class", "2"}));

        Path tmpDir = Files.createTempDirectory("forge-bundle-test");
        Path bundlePath = tmpDir.resolve("forge_bundle.bin");
        try {
            writeSyntheticBundle(bundlePath, versionEntries, blobs);

            try (FileInputStream in = new FileInputStream(bundlePath.toFile())) {
                ForgeBundle bundle = ForgeBundle.read(in.getChannel(), 0);

                assertEquals(2, bundle.getVersions().size());
                assertEquals(1, bundle.versionsFor("1.20.1").size());

                assertNotNull(bundle.find("1.20.1", "47.4.32"));
                assertNotNull(bundle.find("1.20.1", "1.20.1-47.4.32"));
                assertNotNull(bundle.find("1.7.10", "10.13.4.1614-1.7.10"));
                // 同 MC 版本请求了别的 Forge 构建号（整合包常见）时回落到该 MC 版本的内置 Forge
                assertEquals("47.4.32", bundle.find("1.20.1", "47.3.0").getForgeVersion());
                assertEquals("47.4.32", bundle.find("1.20.1", "1.20.1-47.2.0").getForgeVersion());
                // 该 MC 版本没有任何内置 Forge 时才返回 null
                assertNull(bundle.find("1.19.2", "43.5.0"));

                ForgeBundle.BundleVersion bundled = bundle.find("1.20.1", "47.4.32");
                File versionRoot = tmpDir.resolve("versions").resolve("我的整合包").toFile();
                bundle.extract(bundled, "我的整合包", versionRoot);

                Version version = bundle.parseVersion(bundled, "我的整合包");
                assertEquals("我的整合包", version.getId());
                File jsonFile = new File(versionRoot, "我的整合包.json");
                File jarFile = new File(versionRoot, "我的整合包.jar");
                assertTrue(jsonFile.isFile());
                assertTrue(jarFile.isFile());
                String jsonText = new String(Files.readAllBytes(jsonFile.toPath()), StandardCharsets.UTF_8);
                assertTrue(jsonText.contains("我的整合包"));

                Map<String, byte[]> jarEntries = readJar(jarFile);
                assertEquals(3, jarEntries.size());
                assertArrayEquals(shared, jarEntries.get("a/Shared.class"));
                assertArrayEquals(extraA, jarEntries.get("a/OnlyA.class"));
                assertArrayEquals(shared, jarEntries.get("META-INF/MANIFEST.MF"));
            }
        } finally {
            deleteRecursively(tmpDir.toFile());
        }
    }

    private static Map<String, byte[]> readJar(File jarFile) throws IOException {
        Map<String, byte[]> entries = new LinkedHashMap<>();
        try (java.util.zip.ZipFile zip = new java.util.zip.ZipFile(jarFile)) {
            java.util.Enumeration<? extends java.util.zip.ZipEntry> enumeration = zip.entries();
            while (enumeration.hasMoreElements()) {
                java.util.zip.ZipEntry entry = enumeration.nextElement();
                entries.put(entry.getName(), readAll(zip.getInputStream(entry)));
            }
        }
        return entries;
    }

    private static byte[] readAll(java.io.InputStream in) throws IOException {
        try (java.io.InputStream input = in) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            int n;
            while ((n = input.read(buffer)) >= 0) {
                out.write(buffer, 0, n);
            }
            return out.toByteArray();
        }
    }

    private static void writeSyntheticBundle(Path path, Map<String, List<String[]>> versionEntries, List<byte[]> blobs) throws IOException {
        List<byte[]> deflated = new ArrayList<>();
        long[] rawLengths = new long[blobs.size()];
        long[] checksums = new long[blobs.size()];
        for (int i = 0; i < blobs.size(); i++) {
            deflated.add(rawDeflate(blobs.get(i)));
            rawLengths[i] = blobs.get(i).length;
            CRC32 crc = new CRC32();
            crc.update(blobs.get(i));
            checksums[i] = crc.getValue();
        }
        List<byte[]> entryTables = new ArrayList<>();
        for (List<String[]> entries : versionEntries.values()) {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            DataOutputStream out = new DataOutputStream(bytes);
            for (String[] entry : entries) {
                byte[] name = entry[0].getBytes(StandardCharsets.UTF_8);
                out.writeInt(name.length);
                out.write(name);
                out.writeInt(Integer.parseInt(entry[1]));
            }
            out.flush();
            entryTables.add(rawDeflate(bytes.toByteArray()));
        }

        ByteArrayOutputStream header = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(header);
        out.writeInt(ForgeBundle.MAGIC);
        out.writeInt(ForgeBundle.FORMAT_VERSION);
        out.writeInt(versionEntries.size());

        List<String> keys = new ArrayList<>(versionEntries.keySet());
        ByteArrayOutputStream versionDir = new ByteArrayOutputStream();
        DataOutputStream vd = new DataOutputStream(versionDir);
        for (String key : keys) {
            String[] parts = key.split("\\|");
            writeString(vd, parts[0]);
            writeString(vd, parts[1]);
            byte[] json = ("{\"id\":\"" + parts[0] + "-forge-" + parts[1] + "\",\"mainClass\":\"test.Main\",\"libraries\":[]}")
                    .getBytes(StandardCharsets.UTF_8);
            vd.writeInt(json.length);
            vd.write(json);
            vd.writeInt(versionEntries.get(key).size());
            vd.writeLong(0); // placeholder entry table offset
            vd.writeInt(0);  // placeholder entry table length
        }
        vd.flush();

        // 布局：header(magic+fmt+count) + versionDir + blobTable + entryTables + blobData
        int versionDirLength = versionDir.size();
        long blobTablePos = 12 + versionDirLength;
        long entryBase = blobTablePos + 4 + (long) blobs.size() * 24;
        long[] entryOffsets = new long[keys.size()];
        long cursor = entryBase;
        for (int i = 0; i < entryTables.size(); i++) {
            entryOffsets[i] = cursor;
            cursor += entryTables.get(i).length;
        }
        long blobDataStart = cursor;

        long[] blobOffsets = new long[blobs.size()];
        long blobCursor = blobDataStart;
        for (int i = 0; i < blobs.size(); i++) {
            blobOffsets[i] = blobCursor;
            blobCursor += deflated.get(i).length;
        }

        // 重写 versionDir 里的条目表位置
        ByteArrayOutputStream fixedVersionDir = new ByteArrayOutputStream();
        DataOutputStream fvd = new DataOutputStream(fixedVersionDir);
        for (int i = 0; i < keys.size(); i++) {
            String[] parts = keys.get(i).split("\\|");
            writeString(fvd, parts[0]);
            writeString(fvd, parts[1]);
            byte[] json = ("{\"id\":\"" + parts[0] + "-forge-" + parts[1] + "\",\"mainClass\":\"test.Main\",\"libraries\":[]}")
                    .getBytes(StandardCharsets.UTF_8);
            fvd.writeInt(json.length);
            fvd.write(json);
            fvd.writeInt(versionEntries.get(keys.get(i)).size());
            fvd.writeLong(entryOffsets[i]);
            fvd.writeInt(entryTables.get(i).length);
        }
        fvd.flush();

        try (DataOutputStream file = new DataOutputStream(new FileOutputStream(path.toFile()))) {
            file.writeInt(ForgeBundle.MAGIC);
            file.writeInt(ForgeBundle.FORMAT_VERSION);
            file.writeInt(keys.size());
            file.write(fixedVersionDir.toByteArray());
            file.writeInt(blobs.size());
            for (int i = 0; i < blobs.size(); i++) {
                file.writeLong(blobOffsets[i]);
                file.writeInt(deflated.get(i).length);
                file.writeInt((int) rawLengths[i]);
                file.writeLong(checksums[i]);
            }
            for (byte[] table : entryTables) {
                file.write(table);
            }
            for (byte[] data : deflated) {
                file.write(data);
            }
            file.flush();
        }
    }

    private static void writeString(DataOutputStream out, String value) throws IOException {
        byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
        out.writeInt(bytes.length);
        out.write(bytes);
    }

    private static byte[] rawDeflate(byte[] data) {
        java.util.zip.Deflater deflater = new java.util.zip.Deflater(java.util.zip.Deflater.BEST_COMPRESSION, true);
        try {
            deflater.setInput(data);
            deflater.finish();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            while (!deflater.finished()) {
                int n = deflater.deflate(buffer);
                out.write(buffer, 0, n);
            }
            return out.toByteArray();
        } finally {
            deflater.end();
        }
    }

    private static void deleteRecursively(File file) {
        File[] children = file.listFiles();
        if (children != null) {
            for (File child : children) {
                deleteRecursively(child);
            }
        }
        //noinspection ResultOfMethodCallIgnored
        file.delete();
    }
}
