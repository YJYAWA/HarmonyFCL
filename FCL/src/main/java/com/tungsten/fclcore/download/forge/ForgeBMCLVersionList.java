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

import com.tungsten.fclcore.download.ComponentVersionList;
import com.tungsten.fclcore.task.Task;
import com.tungsten.fclcore.util.SimpleMultimap;
import com.tungsten.fclcore.util.StringUtils;

import java.util.Collections;
import java.util.Optional;
import java.util.TreeSet;

/**
 * Forge 版本列表。
 *
 * <p>Forge 安装已改为从随包内置的实例包抽取 jar + json（不下载、不运行安装器），
 * 所以列表只列出内置包里的版本，不再访问 BMCLAPI（离线也能用）。</p>
 */
public final class ForgeBMCLVersionList extends ComponentVersionList<ForgeRemoteVersion> {

    /**
     * @param apiRoot API Root of BMCLAPI implementations（保留构造签名，列表已不访问远端）
     */
    public ForgeBMCLVersionList(String apiRoot) {
    }

    @Override
    public boolean hasType() {
        return false;
    }

    @Override
    public Task<?> refreshAsync() {
        throw new UnsupportedOperationException("ForgeBMCLVersionList does not support loading the entire Forge remote version list.");
    }

    @Override
    public Task<?> refreshAsync(String gameVersion) {
        return new Task<Void>() {
            @Override
            public void execute() {
                lock.writeLock().lock();
                try {
                    populateBundledVersions(versions, gameVersion);
                } finally {
                    lock.writeLock().unlock();
                }
            }
        };
    }

    @Override
    public Optional<ForgeRemoteVersion> getVersion(String gameVersion, String remoteVersion) {
        remoteVersion = StringUtils.substringAfter(remoteVersion, "-", remoteVersion);
        return super.getVersion(gameVersion, remoteVersion);
    }

    /** 把内置包里的 Forge 版本填入列表（ForgeVersionList 同样使用）。 */
    static void populateBundledVersions(SimpleMultimap<String, ForgeRemoteVersion, TreeSet<ForgeRemoteVersion>> versions, String gameVersion) {
        versions.clear(gameVersion);
        for (ForgeBundle.BundleVersion bundled : ForgeBundleStore.versionsFor(gameVersion)) {
            versions.put(gameVersion, new ForgeRemoteVersion(bundled.getMcVersion(), bundled.getForgeVersion(), null, Collections.emptyList()));
        }
    }
}
