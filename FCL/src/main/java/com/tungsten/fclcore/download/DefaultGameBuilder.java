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
package com.tungsten.fclcore.download;

import com.tungsten.fclcore.download.forge.BundledForgeInstallTask;
import com.tungsten.fclcore.game.GameComponentType;
import com.tungsten.fclcore.game.Version;
import com.tungsten.fclcore.task.Task;
import com.tungsten.fclcore.util.function.ExceptionalFunction;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public class DefaultGameBuilder extends GameBuilder {

    private final DefaultDependencyManager dependencyManager;

    public DefaultGameBuilder(DefaultDependencyManager dependencyManager) {
        this.dependencyManager = dependencyManager;
    }

    public DefaultDependencyManager getDependencyManager() {
        return dependencyManager;
    }

    @Override
    public Task<?> buildAsync() {
        List<String> stages = new ArrayList<>();

        String forgeVersion = requestedForgeVersion();
        if (forgeVersion != null) {
            // 内置 Forge 含完整版本 json 与客户端 jar：跳过原版下载与安装器，直接从内置包抽取
            Task<Version> libraryTask = new BundledForgeInstallTask(dependencyManager, name, gameVersion, forgeVersion);
            stages.add(String.format("fcl.install.%s:%s", GameComponentType.FORGE.getPatchId(), forgeVersion));
            for (Map.Entry<String, String> entry : toolVersions.entrySet()) {
                if (GameComponentType.FORGE.getPatchId().equals(entry.getKey()))
                    continue;
                libraryTask = libraryTask.thenComposeAsync(libraryTaskHelper(gameVersion, entry.getKey(), entry.getValue()));
                stages.add(String.format("fcl.install.%s:%s", entry.getKey(), entry.getValue()));
            }
            for (ComponentRemoteVersion remoteVersion : remoteVersions) {
                if (remoteVersion.getComponentType() == GameComponentType.FORGE)
                    continue;
                libraryTask = libraryTask.thenComposeAsync(version -> dependencyManager.installLibraryAsync(version, remoteVersion));
                stages.add(String.format("fcl.install.%s:%s", remoteVersion.getComponentType().getPatchId(), remoteVersion.getSelfVersion()));
            }
            return libraryTask.thenComposeAsync(dependencyManager.getGameRepository()::saveAsync).whenComplete(exception -> {
                if (exception != null)
                    dependencyManager.getGameRepository().removeVersionFromDisk(name);
            }).withStagesHint(stages);
        }

        Task<Version> libraryTask = Task.supplyAsync(() -> new Version(name));
        libraryTask = libraryTask.thenComposeAsync(libraryTaskHelper(gameVersion, "game", gameVersion));
        stages.add("fcl.install.game:" + gameVersion);
        stages.add("fcl.install.assets");

        for (Map.Entry<String, String> entry : toolVersions.entrySet()) {
            libraryTask = libraryTask.thenComposeAsync(libraryTaskHelper(gameVersion, entry.getKey(), entry.getValue()));
            stages.add(String.format("fcl.install.%s:%s", entry.getKey(), entry.getValue()));
        }

        for (ComponentRemoteVersion remoteVersion : remoteVersions) {
            libraryTask = libraryTask.thenComposeAsync(version -> dependencyManager.installLibraryAsync(version, remoteVersion));
            stages.add(String.format("fcl.install.%s:%s", remoteVersion.getComponentType().getPatchId(), remoteVersion.getSelfVersion()));
        }

        return libraryTask.thenComposeAsync(dependencyManager.getGameRepository()::saveAsync).whenComplete(exception -> {
            if (exception != null)
                dependencyManager.getGameRepository().removeVersionFromDisk(name);
        }).withStagesHint(stages);
    }

    /**
     * 本次构建请求的 Forge 版本；没有请求 Forge 时返回 null。
     * 请求了 Forge 就一律走内置包路径：版本号先精确匹配、匹配不到回落到同 MC 版本的内置 Forge，
     * 该 MC 版本没有内置 Forge 时由 BundledForgeInstallTask 立即报明确错误，
     * 不再退回已移除安装器/会先下载原版旧流程。
     */
    private String requestedForgeVersion() {
        String forgeVersion = toolVersions.get(GameComponentType.FORGE.getPatchId());
        if (forgeVersion == null) {
            for (ComponentRemoteVersion remoteVersion : remoteVersions) {
                if (remoteVersion.getComponentType() == GameComponentType.FORGE) {
                    forgeVersion = remoteVersion.getSelfVersion();
                    break;
                }
            }
        }
        return forgeVersion;
    }

    private ExceptionalFunction<Version, Task<Version>, ?> libraryTaskHelper(String gameVersion, String libraryId, String libraryVersion) {
        return version -> dependencyManager.installLibraryAsync(gameVersion, version, libraryId, libraryVersion);
    }
}
