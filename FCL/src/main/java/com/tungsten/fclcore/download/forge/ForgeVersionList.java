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
import com.tungsten.fclcore.download.DownloadProvider;
import com.tungsten.fclcore.task.Task;

/**
 * Forge 版本列表（官方来源）。与 {@link ForgeBMCLVersionList} 一致：只列出内置包里的版本，不再访问远端。
 */
public final class ForgeVersionList extends ComponentVersionList<ForgeRemoteVersion> {

    /**
     * @param downloadProvider 文件下载源（保留构造签名，列表已不访问远端）
     */
    public ForgeVersionList(DownloadProvider downloadProvider) {
    }

    @Override
    public boolean hasType() {
        return false;
    }

    @Override
    public Task<?> refreshAsync() {
        throw new UnsupportedOperationException("ForgeVersionList does not support loading the entire Forge remote version list.");
    }

    @Override
    public Task<?> refreshAsync(String gameVersion) {
        return new Task<Void>() {
            @Override
            public void execute() {
                lock.writeLock().lock();
                try {
                    ForgeBMCLVersionList.populateBundledVersions(versions, gameVersion);
                } finally {
                    lock.writeLock().unlock();
                }
            }
        };
    }
}
