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

import com.tungsten.fclcore.download.DefaultDependencyManager;
import com.tungsten.fclcore.game.DefaultGameRepository;
import com.tungsten.fclcore.game.Version;
import com.tungsten.fclcore.task.Task;

import java.io.IOException;

/**
 * 安装内置 Forge 实例。
 *
 * <p>卓易通等容器里 Forge 安装器（独立 jar，靠子进程跑处理器）会卡死，所以 Forge 安装不再下载/运行安装器：
 * 只把随包内置的完整版本 json 与客户端 jar 按目标实例名抽取到 versions/&lt;name&gt;/。
 * 安装期不补全任何资源（处理器已在内置 json 里预先算完），缺失的库与资源由启动链的
 * {@code DefaultDependencyManager.checkGameCompletionAsync} 在启动时补全。</p>
 */
public final class BundledForgeInstallTask extends Task<Version> {

    private final DefaultDependencyManager dependencyManager;
    private final String name;
    private final String gameVersion;
    private final String forgeVersion;
    private ForgeBundle.BundleVersion bundled;

    public BundledForgeInstallTask(DefaultDependencyManager dependencyManager, String name, String gameVersion, String forgeVersion) {
        this.dependencyManager = dependencyManager;
        this.name = name;
        this.gameVersion = gameVersion;
        this.forgeVersion = forgeVersion;
        setSignificance(TaskSignificance.MAJOR);
    }

    @Override
    public boolean doPreExecute() {
        return true;
    }

    @Override
    public void preExecute() throws IOException {
        bundled = ForgeBundleStore.find(gameVersion, forgeVersion);
        if (bundled == null) {
            throw new IOException("未内置 Forge " + gameVersion + "-" + forgeVersion + "（仅支持内置列表里的版本）");
        }
    }

    @Override
    public void execute() throws Exception {
        DefaultGameRepository repository = dependencyManager.getGameRepository();
        Version version = ForgeBundleStore.extract(bundled, name, repository.getVersionRoot(name));
        setResult(version.resolve(repository));
    }
}
