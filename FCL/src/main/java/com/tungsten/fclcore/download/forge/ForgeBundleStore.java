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

import static com.tungsten.fclcore.util.Logging.LOG;

import android.content.res.AssetFileDescriptor;

import com.tungsten.fcl.FCLApp;
import com.tungsten.fclcore.game.Version;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.util.Collections;
import java.util.List;
import java.util.logging.Level;

/**
 * 从 APK assets 里取内置 Forge 实例（assets/forge_bundle.bin，不压缩存储）。
 * 只读一次头部元数据并缓存在进程内；读不到（资源缺失/被压缩）时功能静默降级为不可用，安装时报明确错误。
 */
public final class ForgeBundleStore {

    private static final String ASSET_NAME = "forge_bundle.bin";

    private static volatile ForgeBundle bundle;
    private static volatile boolean loadFailed;

    private ForgeBundleStore() {
    }

    public static ForgeBundle get() {
        if (bundle == null && !loadFailed) {
            synchronized (ForgeBundleStore.class) {
                if (bundle == null && !loadFailed) {
                    try {
                        AssetFileDescriptor descriptor = FCLApp.getAppContext().getAssets().openFd(ASSET_NAME);
                        FileInputStream stream = new FileInputStream(descriptor.getFileDescriptor());
                        bundle = ForgeBundle.read(stream.getChannel(), descriptor.getStartOffset());
                    } catch (IOException | RuntimeException e) {
                        loadFailed = true;
                        LOG.log(Level.WARNING, "内置 Forge 实例包不可用", e);
                    }
                }
            }
        }
        return bundle;
    }

    public static ForgeBundle.BundleVersion find(String mcVersion, String forgeVersion) {
        ForgeBundle current = get();
        return current == null ? null : current.find(mcVersion, forgeVersion);
    }

    public static boolean hasBundle(String mcVersion, String forgeVersion) {
        return find(mcVersion, forgeVersion) != null;
    }

    public static List<ForgeBundle.BundleVersion> versionsFor(String mcVersion) {
        ForgeBundle current = get();
        return current == null ? Collections.emptyList() : current.versionsFor(mcVersion);
    }

    /** 抽取 json + jar 到 versions/&lt;targetName&gt;/，返回 id 已改为 targetName 的版本对象。 */
    public static Version extract(ForgeBundle.BundleVersion bundled, String targetName, File versionRoot) throws IOException {
        ForgeBundle current = get();
        if (current == null) {
            throw new IOException("内置 Forge 实例包不可用");
        }
        current.extract(bundled, targetName, versionRoot);
        return current.parseVersion(bundled, targetName);
    }
}
