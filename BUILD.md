# 构建与验证

本文件覆盖：环境要求 → 构建 MobileGlues → 构建 FCL → 无 Vulkan 的可复现验证 →
签名密钥 → 安装/授权/回滚 → 配置入口 → 自定义默认键位 → 已知限制与实机验证清单。

所有路径都相对**仓库根目录**。

---

## 1. 环境

| 工具 | 版本 |
| --- | --- |
| JDK | **17**（`gradle.properties` 里没有 toolchain 覆盖，AGP 依赖 JAVA_HOME） |
| Android SDK | `platforms;android-35`、`build-tools;35.0.0` |
| Android NDK | **27.x**（`FCL/build.gradle.kts` 里写的是 `27.3.13750724`；换成别的 27.x 就同步改那一行） |
| CMake / Ninja | NDK 自带的即可，或独立安装（构建 MobileGlues 用） |
| Gradle | 由 wrapper 指定 **8.14.4**，不需要自己装 |

`local.properties`（**不入库**，需要自己建）：

```properties
sdk.dir=/path/to/android-sdk
# 可选：CurseForge 整合包下载 / 微软登录功能需要
# curse.api.key=...
# oauth.api.key=...
```

网络说明：本仓库的 `settings.gradle.kts` 把阿里云镜像放在 `google()` / `mavenCentral()` 之前，
wrapper 指向腾讯云镜像 —— 这是为国内网络准备的（Maven Central 上有一部分构件，例如
`org.jetbrains.kotlin:kotlin-compiler-embeddable`，会 301 跳到 github.com 的 release 资源）。
镜像里没有的构件会返回 404，Gradle 自动回落，所以海外网络也不受影响。

---

## 2. （可选）重新构建渲染器库

**这一步不是必需的。** 仓库已经内置了 `libmobileglues.so`（两个 ABI，合计约 11MB）和
`libMobileGL.so`（**只有 arm64-v8a**，约 14MB），直接执行第 3 节就能出包。

下面只在两种情况下需要：你想**自己验证**这两个库确实不含 Vulkan，或者你想改它们的代码。

### 2.1 MobileGlues → `libmobileglues.so`

源码在 `third_party/MobileGlues/`，**已经打好「去 Vulkan」补丁**（子模块内容也已 vendored，
不需要额外初始化子模块）。

```bash
cd third_party/MobileGlues/MobileGlues-cpp

NDK=/path/to/android-ndk          # 例如 $ANDROID_HOME/ndk/27.3.13750724

for ABI in arm64-v8a armeabi-v7a; do
  cmake -B build-$ABI \
    -DCMAKE_TOOLCHAIN_FILE=$NDK/build/cmake/android.toolchain.cmake \
    -DANDROID_ABI=$ABI \
    -DANDROID_PLATFORM=android-26 \
    -DANDROID_STL=c++_static \
    -DCMAKE_BUILD_TYPE=Release \
    -G Ninja
  cmake --build build-$ABI --target mobileglues -j 8
done
```

`ANDROID_PLATFORM=android-26` 与 FCL 的 `minSdk 26` 对齐。

产物是 `build-<abi>/libmobileglues.so`（**未 strip，约 57MB**）。strip 之后约 6MB，
再拷进 FCL 的两个 jniLibs 目录：

```bash
STRIP=$NDK/toolchains/llvm/prebuilt/<host>/bin/llvm-strip   # Windows 下 host=windows-x86_64

$STRIP --strip-unneeded build-arm64-v8a/libmobileglues.so
$STRIP --strip-unneeded build-armeabi-v7a/libmobileglues.so

cp build-arm64-v8a/libmobileglues.so      ../../FCL/src/main/jniLibs/arm64-v8a/
cp build-armeabi-v7a/libmobileglues.so    ../../FCL/src/main/jniLibs/armeabi-v7a/
```

> 仓库里预置的那两个 `.so` 就是按上面步骤构建、strip 后拷进去的，SHA-256 为
> （供对拍；**不是**构建可复现性承诺 —— 编译路径会写进二进制，你自己构建的哈希大概率不同）：
>
> | ABI | SHA-256 |
> | --- | --- |
> | `arm64-v8a` | `b6423f84b978a80d04b56f2c4dd7be684a5d2bdded1b82da246279f6946ac373` |
> | `armeabi-v7a` | `cf60514a25d18a73cac3c6ffda675abea71e5253a94d39f99b3c5f767718e624` |
>
> 自己构建的 `libmobileglues.so` 会与它们功能等价（第 4 节的三条验证命令都应通过），
> 但字节不一定相同，所以不要拿哈希当构建是否成功的判据 —— **拿 Vulkan 断言当判据**。

### 2.2 MobileGL → `libMobileGL.so`

**只编 `arm64-v8a`。** 上游 MobileGL 不支持 `armeabi-v7a`，所以 32 位包里没有这个 `.so` ——
`RendererManager.canUseMobileGL()` 会据此把 26.3 的实例留在 MobileGlues 上。
上游**不发任何预编译产物**（Releases 与 Tags 都是空的），只能自己编。

| 项 | 值 |
| --- | --- |
| 上游 | <https://github.com/MobileGL-Dev/MobileGL> |
| 打补丁的基线提交 | `08124c99f12ab2283cc15e4dc64ea972ecbd49c1`（2026-09-30） |
| 补丁 | `patches/mobilegl-no-vulkan.patch`（4 个文件，内容见第 4 节） |
| 许可证 | **LGPL-3.0**（见第 10 节与 [NOTICE.md](NOTICE.md)） |

源码用仓库里 vendored 的那份（`third_party/MobileGL/`，已含补丁与全部子模块内容），
**不需要 clone、不需要初始化子模块**：

```bash
cd third_party/MobileGL

NDK=/path/to/android-ndk              # 27.3.13750724 实测通过
CMAKE=/path/to/cmake/bin/cmake        # 3.22.1 + ninja 实测通过；需要支持 C++23 的工具链

$CMAKE -S . -B build-arm64-v8a -G Ninja \
  -DCMAKE_MAKE_PROGRAM=/path/to/cmake/bin/ninja \
  -DCMAKE_TOOLCHAIN_FILE=$NDK/build/cmake/android.toolchain.cmake \
  -DANDROID_ABI=arm64-v8a \
  -DANDROID_PLATFORM=android-26 \
  -DANDROID_STL=c++_static \
  -DCMAKE_BUILD_TYPE=Release
$CMAKE --build build-arm64-v8a --target MobileGL -j 8
```

> 构建目录一律用 `build-<abi>`，别用 `build/` —— vendored 树里 `3rdparty/xxHash/build/`
> 是上游自己的源码目录，撞名会让 `.gitignore` 与清理都变麻烦。

想验证「vendored 的那份确实等于上游 + 补丁」，再走一遍从上游还原的路：

```bash
git clone https://github.com/MobileGL-Dev/MobileGL && cd MobileGL
git checkout 08124c99f12ab2283cc15e4dc64ea972ecbd49c1
git apply /path/to/patches/mobilegl-no-vulkan.patch

# 子模块。DirectVulkan 摘掉之后 Vulkan-Headers 仍是**编译期**依赖：
# MobileGL/Includes.h 无条件 #include <vulkan/vulkan.h>，`vulkan` 那个链接项才是
# DT_NEEDED 的来源。所以别顺手把 Vulkan-Headers 也删了 —— 会编不过。
git submodule update --init --recursive --depth 1
```

> 子模块克隆卡住时（`git submodule update` 一次要拉 9 个仓库，很容易超时），可以按
> `.gitmodules` 里记的提交逐个浅克隆：`git init` + `git fetch --depth 1 origin <sha>`
> + `git checkout FETCH_HEAD`。glslang 自己还带两个**嵌套**子模块
> （`External/spirv-tools`、`External/spirv-tools/external/spirv-headers`），
> 那两层 `git submodule update` 不会替你拉，而 `CMakeLists.txt` 要链接
> `SPIRV-Tools-opt`，缺了编不过。

**编出来的 `libMobileGL.so` 约 265MB，必须 strip。** 即使 `CMAKE_BUILD_TYPE=Release`，
glslang 那一侧的 CMake 仍然带调试信息（光 `.debug_info` 一节就 97MB；真正的 `.text` 只有 9MB）：

```bash
STRIP=$NDK/toolchains/llvm/prebuilt/<host>/bin/llvm-strip   # Windows 下 host=windows-x86_64
$STRIP --strip-unneeded build-arm64-v8a/libMobileGL.so      # 265MB → 约 14MB

mkdir -p ../../FCL/src/main/jniLibs/arm64-v8a
cp build-arm64-v8a/libMobileGL.so ../../FCL/src/main/jniLibs/arm64-v8a/
```

> 仓库里预置的那份 strip 后 SHA-256 是
> `c35a2e5b955c1090d34ac3eff8f74bd3dc5cd38e0f808c2ee56469130dd0ffd9`。
> 与上面一样，**别拿哈希当构建是否成功的判据**，拿第 4 节的 Vulkan 断言当判据。
>
> `--strip-unneeded` 会保留 `.dynsym`（那份 .so 里有 12000+ 个默认可见导出），
> FCL 靠 `eglGetProcAddress` 动态取 GL 入口，所以**不要**改用别的更激进的裁剪方式。

---

## 3. 构建 FCL

### 3.0 当前基线与上游同步记录

| 项 | 值 |
| --- | --- |
| 上游基线 | FoldCraftLauncher `1.3.4.5` `b08db5e9` → tag `1.3.5.2` `7f2f66a0` |
| 同步范围 | 144 个文件（新增 15 / 删除 1 / 修改 128） |
| 本 fork 自身版本 | `versionName` 1.3.5.2，`versionCode` **1353**（上游 1352 + 1） |

**这台机器上 `git fetch upstream` 走不通** —— 上游仓库 1.56 GB，无论用不用代理都会在
传输中途被掐断（`RPC failed; curl 56 ... server closed abruptly` / `early EOF`），
浅层 `--depth=50`、`--deepen=600` 也一样。`raw.githubusercontent.com` 同样不通（SSL `35`）。

**1.3.4.0 这次用的办法（最省事，优先试它）**：本仓库是浅克隆，先看 `.git/shallow` ——
如果浅层边界正好等于上游的 base（这次是 `6ae0051b`），那本地已经有那棵树，
`git fetch --no-tags upstream main` **只会传增量，几秒完成**。tarball 反而要 30 分钟
（而且这次下到 76 MB 就 `gzip` 校验失败）。

```
git fetch --no-tags upstream main          # 先试这个
git show upstream/main:FCL/build.gradle.kts # 取单文件（raw 不通时用这个）
```

拿到两个 SHA 之后的分类与合并方式同下（`_sync/plan2.py` / `apply2.py` / `merge2.py`）：

1. 用 GitHub API 拿 `compare/<base>...<head>` 得到改动文件清单与两个 SHA；
2. 对每个改动文件，用 `git show <rev>:<path>` 取 base 与 head 两份（**不用 raw**）；
3. 与工作区比对，分成四类处置。

**比对时必须做行尾归一化**：本仓库在 Windows 上是 CRLF 检出，而 `raw` 给的是 LF，
逐字节比会把每个文本文件都误判成"双边都改"（本次第一轮就因此得出 62 个假冲突，
归一化后只剩 6 个）。这四类是：

| 类别 | 判定 | 处置 |
| --- | --- | --- |
| TAKE | 我们 == base，main 不同 | 直接取上游版本 |
| ADD | 上游新增、本地没有 | 直接取上游版本 |
| SKIP | 我们 == main | 跳过 |
| CONFLICT | 两边都改了 | 用 `git merge-file ours base main` 三方合并 |

1.3.3.7 那次的结果（留作参照）：TAKE 61 / ADD 15 / SKIP 0 / CONFLICT 6。6 个冲突里 4 个三方合并自动干净
（`VersionSetting.kt`、`FCLauncher.java`、`values*/strings.xml`），2 个手工：
`FCL/build.gradle.kts`（只取上游的 versionName，其余保持 fork 的）与
`Controllers.java`（见下）。

1.3.4.3 这次（ghproxy 挂了的极端情况，**下次优先试这一套**）：
   - `https://ghproxy.net` 与 `raw.githubusercontent.com` 全 502/超时，但 `github.com:443` 通；
   - 用**部分克隆**只取提交与树、文件按需懒取，几分钟拿到两个 SHA 的全部元数据：
     ```
     git remote add up https://github.com:443/FCL-Team/FoldCraftLauncher.git
     git config remote.up.promisor true
     git config remote.up.partialclonefilter blob:none
     git fetch --filter=blob:none --no-tags up <tag>
     ```
   - 文件内容走 `https://gh-proxy.com/https://raw.githubusercontent.com/<owner>/<repo>/<sha>/<path>`
     （支持 Range，可断点续传），8 线程并发，比 `git cat-file` 逐文件懒取快一个数量级；
   - **不要**指望整包 clone/tarball：107 MB 的包装流会断在 46%，354 MB 的 tarball 只有 13 KB/s。

1.3.4.0 那次：TAKE 105 / ADD 19 / DELETE 7 / CONFLICT 11，其中 9 个三方合并自动干净
（含 `MainActivity.kt`、`LauncherHelper.java`、`FCLauncher.java`、`values*/strings.xml`），
2 个手工：`FCL/build.gradle.kts`（保留自签名配置 + 取上游版本号；**别漏掉上游新增的
`implementation(libs.lifecycle.viewmodel.ktx)`**，漏了会在 `VersionListViewModel.kt` 报
`Unresolved reference 'viewModelScope'`）与 `version_map.json`（取上游内容后把 versionCode 改 1341）。

### 3.0.1 `Controllers.java`：上游的去重与同步写盘要跟上

上游 1.3.3.7 在这个文件里做了两处修复，与 fork 的「原样落盘 + 轻量解析」改动**不冲突**，
所以要一起保留：

- **`saveToDiskSync()`**（替换 `saveToDisk()`）：异步保存未落盘前磁盘上没有布局文件，
  紧随的扫描会拿到空结果，后续兜底逻辑会反复触发保存与清理；
- **`addControllersFromDisk()`**（新增，按 id 去重）：`checkControllers()` 与 `init()`
  都可能触达磁盘，直接 `addAll` 会把同一个布局加两次。

### 3.1 构建

```bash
export JAVA_HOME=/path/to/jdk-17
./gradlew :FCL:assembleRelease -Darch=arm64,arm
```

`-Darch` 接受单个架构（`arm` / `arm64` / `x86` / `x86_64`）、逗号分隔的列表、或 `all`。
给列表时 AGP 的 ABI splits 会为每个 ABI 各出一个 APK；同时 JRE / LWJGL 资产会按目标架构裁剪，
所以**分别构建两个 ABI 比一次构建两个 ABI 的包更小**：

```bash
./gradlew :FCL:assembleRelease -Darch=arm64     # 只出 arm64
./gradlew :FCL:assembleRelease -Darch=arm      # 只出 v7a
```

产物：`FCL/build/outputs/apk/release/HarmonyFCL-1.3.3.6-<abi>.apk`（每个约 190–200MB，
其中 JRE 资产占大头）。

### 3.2 内置 Forge 实例包（构建前必须先生成）

Forge 安装不再下载、不再运行安装器 jar（卓易通等容器里装器会卡死）：安装 Forge 实例 = 从
`assets/forge_bundle.bin` 抽取内置的完整版本 json + 客户端 jar，按用户输入的实例名改名。
这个文件约 650 MB（大于 GitHub 单文件 100 MB 上限），**不入库**，每次 clean 构建前先生成：

```bash
python scripts/build_forge_bundle.py \
  --versions D:/minecraft/.minecraft/versions \
  --out FCL/src/main/assets/forge_bundle.bin
```

- 脚本把每个 `<id>/<id>.json` + `<id>/<id>.jar` 收进一个不压缩存储的 asset（`androidResources.noCompress += "bin"`）。
  jar 条目按内容去重后以 raw deflate 存放，62 个实例由 1.24 GB 压到约 655 MB；索引里记录 mc / forge 版本号
  （归一化后匹配 BMCLAPI、CurseForge、HMCL pack.json 等各来源的写法）。
- 运行时由 `ForgeBundleStore` / `ForgeBundle` 读取：`AssetManager.openFd()` 拿 APK 内偏移做随机读，
  抽取 `versions/<实例名>/<实例名>.jar` 与 `<实例名>.json`（json 的 `id` 同步改成实例名），然后返回
  `markAsResolved` 后的 `Version`，`saveAsync` 直接写盘，不经过 `MaintainTask`。
- **安装期不补全任何库/资源**（`BundledForgeInstallTask` 只抽文件），缺失的库与资源由启动链的
  `checkGameCompletionAsync` 在启动时下载。
- 版本列表（`ForgeBMCLVersionList` / `ForgeVersionList`）只列出内置包里的版本，不访问远端，离线也能选。
- ⚠️ 已知边界：`1.12.2–1.16.5` 的版本 json 引用了安装器生成的 `net.minecraftforge:forge:<mc>-<ver>`
  （universal），`1.20.4+` / `26.x` 引用了 `net.minecraftforge:forge:<mc>-<ver>:client`（几十 MB 的
  补丁后客户端）。这两个文件在版本目录里不存在、也没有下载 URL（json 里 url 为空串），内置包装不了。
  如果设备 `libraries/` 里没有它们，这些版本启动时 `GameLibrariesTask` 会记一条警告并跳过，游戏会因缺库失败。
  需要彻底解决就得把对应 libraries 产物也并进内置包。
- 整合包（Curse / Modrinth / MCBBS / Server / HMCL）走 `DefaultGameBuilder.version("forge", …)` 或
  `HMCLModpackInstallTask`，同样命中内置抽取路径，不再下载原版/运行安装器。
- 单测：`ForgeBundleTest` 用合成小包验证格式解析、版本号归一化与抽取（不依赖真机与 650 MB 产物）。

---

## 3.5 本机构建需要给 Gradle 挂代理

阿里云 Maven 会间歇 502、`dl.google.com` 直连不通，构建会在**依赖解析**阶段失败（不是代码问题）。
本机有可用 HTTP 代理时：

```
./gradlew.bat :FCL:assembleRelease -Darch=arm64 -x testReleaseUnitTest \
  -Dhttp.proxyHost=127.0.0.1 -Dhttp.proxyPort=12450 \
  -Dhttps.proxyHost=127.0.0.1 -Dhttps.proxyPort=12450
```

`-D` 必须给 JVM（Gradle 不读 `http_proxy` 环境变量）。也可以用 `~/.gradle/gradle.properties`
里的 `systemProp.https.proxyHost` 常驻。

## 4. 关于「绝不调用 Vulkan」

Vulkan 的处理是**源码级**的，不是配置级开关。

MobileGlues 原版里唯一会碰 Vulkan 的运行时路径是 `config/gpu_utils.cpp` 的 `hasVulkan12()`：
它 `dlopen("libvulkan.so")`、`vkCreateInstance()`、枚举物理设备、看 `apiVersion >= 1.2`。
而 `config/settings.cpp` 在 ANGLE 判定**之前无条件**调用它 —— 也就是说即便把 `enableANGLE`
写成 2（ForceDisable），原版仍然会创建一个 `VkInstance`。麒麟 Maleoon 驱动的 Vulkan 能力不足，
这正是要避免的；ANGLE 本身也是 GLES→Vulkan 的翻译层。

补丁（见 `patches/mobileglues-no-vulkan.patch`）做了三件事：

1. `gpu_utils.cpp`：删掉 `#include "vulkan/vulkan.h"` 与 `vk_lib` 数组；`hasVulkan12()` 整个
   实现体替换为 `return 0;`；`checkIfANGLESupported()` 直接 `return false;`。
2. `settings.cpp`：删掉 `hasVulkan12()` 的调用与相关日志；读取配置后**无条件**覆盖
   `angleConfig = ForceDisable`、`angleDepthClearFixMode = Disabled`。
3. 结果：MobileGlues 的**所有 `.c` / `.cpp` 编译单元里**不再有任何 `libvulkan` /
   `vkCreateInstance` / `VkInstance` 的引用（只剩补丁注释）。

> 需要说明一处：`MobileGlues-cpp/include/vulkan/` 下的**头文件仍在**（`vulkan_core.h` 等约 20 个）。
> 全树没有任何代码 include 它们（除头文件之间互相 include），因此不会被编译进 `libmobileglues.so`，
> 也不构成任何 Vulkan 调用。保留是为了让这一处补丁与上游的差异保持在最小范围。
> 真正的判据是产物级断言（下面的第 2、3 条），那两条在任何情况下都必须无输出。
> 如果你希望连头文件也一并清掉，删掉该目录即可，构建不受影响。

MobileGL 侧的补丁（`patches/mobilegl-no-vulkan.patch`，4 个文件）做四件事：

| 改动 | 文件 | 为什么 |
| --- | --- | --- |
| 摘掉 `DirectVulkan` 全部源码（19 个 .cpp） | `CMakeLists.txt` | 不编就不会被选到 |
| 去掉 Android 的 `vulkan` 链接项 | `CMakeLists.txt` | 这是 `DT_NEEDED` 里 `libvulkan.so` 的**唯一**来源。`DT_NEEDED` 是**加载期**解析——容器里没有这个文件的话 `dlopen` 整个失败，与选哪个后端无关 |
| 去掉 `BackendLoaders/Vulkan/Loader.cpp` 与 `SelfTest/DriverPost*.cpp` | `CMakeLists.txt` | 前者 `dlopen("libvulkan.so")`；后者的诊断入口运行期会建真的 `VkInstance`。DirectGLES 不引用 `DriverPost::` 的任何符号，所以摘掉是自洽的 |
| 摘掉 `#include "DirectVulkan/BackendObject_DirectVulkan.h"` | `MG_Backend/BackendObjects.h` | 上面已经没这个文件了 |
| `DirectVulkan` 分支改成明确的失败出口 | `MG_Backend/Init.cpp` | 否则是链接期报未定义符号，而不是运行时一条日志 |
| `InitBackendType()` 硬锁 `DirectGLES` | `ConfigLoader.cpp` | 上游把后端暴露成 `MOBILEGL_BACKEND_TYPE` 环境变量（插件里甚至做成用户可切换的开关），这里改成环境变量说了不算 |

> **必须连源码一起摘，不能只删那行链接。** DirectVulkan 自己的源文件直接调 `vk*`，
> 只删链接项会立刻链接失败。
>
> 摘掉之后 `Vulkan-Headers` 仍然要留着：`MobileGL/Includes.h` 无条件
> `#include <vulkan/vulkan.h>`，它是**编译期**依赖，但只出头文件、不产生链接依赖
> （摘掉源码后 `CMakeLists.txt` 里也没有任何 Vulkan 静态库被链接进来）。

FCL 侧新加的渲染器分支只写 `POJAV_RENDERER=opengles3`。这个值命中 `egl_bridge.c` 里的
`strncmp(..., "opengles", 8)` 分支 → `RENDERER_GL4ES` + `set_gl_bridge_tbl()`，**不会**
`load_vulkan()`。（FCL 里会加载 Vulkan 的取值是 `opengles3_desktopgl_zink_kopper`、`vulkan_zink`、
`gallium_freedreno`、`custom_gallium` —— 本 fork 一个都没有用到，也没有改动它们；
用户显式手选 Zink / Freedreno 时仍是 FCL 原有行为。）

### 可复现的验证命令

```bash
NDK=/path/to/android-ndk
BIN=$NDK/toolchains/llvm/prebuilt/<host>/bin

# 1) 源码里不再有 Vulkan 运行时引用（只应剩补丁注释与 SPIR-V 头文件）
grep -rn "libvulkan\|vkCreateInstance\|VkInstance" \
  third_party/MobileGlues/MobileGlues-cpp --include=*.c --include=*.cpp \
  | grep -v 3rdparty          # → 只剩补丁注释

# 2) 产物 .so 里没有任何 Vulkan 字符串（关键断言，必须无输出）
$BIN/llvm-strings third_party/MobileGlues/MobileGlues-cpp/build-arm64-v8a/libmobileglues.so \
  | grep -i "libvulkan\|vkCreateInstance\|VkInstance"

# 3) 产物 .so 的依赖里没有被动态链接的 Vulkan
$BIN/llvm-readelf -d third_party/MobileGlues/MobileGlues-cpp/build-arm64-v8a/libmobileglues.so \
  | grep NEEDED              # → libandroid.so liblog.so libm.so libdl.so libc.so（无 libvulkan.so）
```

MobileGL 侧多一条更硬的判据。前三条对 libMobileGL.so 同样适用
（把路径换成 `FCL/src/main/jniLibs/arm64-v8a/libMobileGL.so`），另外：

```bash
MG=FCL/src/main/jniLibs/arm64-v8a/libMobileGL.so

# 4) 没有任何**未定义的 Vulkan 符号**（关键断言，必须输出 0）
#    这一条比第 2、3 条都硬：DT_NEEDED 干净只说明没有动态依赖库，
#    静态链进来的 Vulkan 代码要靠这个才查得出来。
$BIN/llvm-readelf --dyn-syms $MG | awk '$7=="UND" {print $8}' | grep -cE "^vk|^Vk"

# 5) 这个 .so 必须是 AArch64，且 .dynsym 还在（FCL 靠 eglGetProcAddress 动态取 GL 入口）
$BIN/llvm-readelf -h $MG | grep Machine          # → AArch64
$BIN/llvm-readelf --dyn-syms $MG | grep -c "FUNC.*DEFAULT"   # → 12000 上下
```

> 第 2 条在 libMobileGL.so 上会命中**一条**：`VK_KHR_relaxed_block_layout extension`。
> 那是 glslang 的**诊断消息文本**（它在报错时会念出 Vulkan 扩展名），是个字符串常量、
> 不产生任何调用，属于 glslang 的一部分，不是残留的 Vulkan 路径。别把这条当成失败。
> 判据以第 4 条为准 —— 未定义符号必须是 0。

出包之后还可以在 **APK 本体**上再验一次（推荐，这才是真正发出去的东西）：

```bash
unzip -o -j HarmonyFCL-1.3.3.6-arm64-v8a.apk 'lib/arm64-v8a/libmobileglues.so' -d /tmp/apkcheck
$BIN/llvm-strings /tmp/apkcheck/libmobileglues.so | grep -i "libvulkan\|vkCreateInstance\|VkInstance"
$BIN/llvm-readelf -d /tmp/apkcheck/libmobileglues.so | grep NEEDED

# 包名 / versionCode / ABI / 桌面名
$ANDROID_HOME/build-tools/35.0.0/aapt2 dump badging HarmonyFCL-1.3.3.6-arm64-v8a.apk
#   → package: name='com.harmony.fcl' versionCode='1338' versionName='1.3.3.7'
#     application-label:'Harmony FCL'   native-code: 'arm64-v8a'
```

### 4.1 上游 1.3.3.7 的 Vulkan 检测：**已从启动路径摘掉**

上游 1.3.3.7 新增了一套 Vulkan 设备能力检测，并且**把它接进了启动流程**：

```
MainActivity.launchVersion
  → checkVulkanThenLaunch(profile, versionId)          ← 上游新增，在启动路径上
      → VulkanCheckManager.ensureSupported(...)
      → 必要时 VulkanCheckManager.check(...) → libvulkan_check.so
                                              → dlopen("libvulkan.so")
                                              → vkCreateInstance / vkEnumeratePhysicalDevices
```

`FCL/src/main/jni/vulkan_check/vulkan_checker.c` **会真的创建 `VkInstance`**。这与本项目
「任何情况下都不调用 Vulkan」的硬约束直接冲突，所以本 fork：

- **删掉**了 `MainActivity` 里那四个只服务自动检测的函数
  （`checkVulkanThenLaunch` / `promptVulkanCheck` / `runVulkanCheckAndDecide` / `decideVulkanLaunch`），
  启动路径直接走 `doLaunchVersion`；
- **保留**检测能力本身：`com.mio.device.*`、`VulkanCheckDialog`、`libvulkan_check.so`、
  依赖下载、以及实例设置里手动触发的「检测 Vulkan」一行（`VersionSettingPage.checkVulkan()`）
  全部照旧。用户在设置里主动点，才会真的去探测。

**回归检查**：在 `MainActivity.kt` 里搜 `VulkanCheckManager` 应当**没有任何命中**
（它只在 `VersionSettingPage` 与 `FCLauncher` 的 shim 判定里出现）。
启动一个 MC 26.2+ 实例时**不应**出现任何 Vulkan 检测对话框。

---

## 5. 签名密钥

**密钥不在仓库里。** 构建时按以下顺序查找，取第一个存在的：

1. Gradle 属性 `-PharmonyFclKeystore=<path>`
2. 环境变量 `HARMONYFCL_KEYSTORE`
3. 仓库根目录下的 `harmony-fcl.jks`
4. 仓库上一级目录下的 `harmony-fcl.jks`

口令与别名同理可覆盖：`-PharmonyFclStorePassword` / `HARMONYFCL_STORE_PASSWORD`（默认 `HarmonyFCL`）、
`-PharmonyFclKeyAlias` / `HARMONYFCL_KEY_ALIAS`（默认 `harmonyfcl`）。

一个都找不到时**不会失败**：回落到仓库自带的 `debug-key.jks`（上游的调试密钥，口令 `FCL-Debug`），
并在构建日志里打一条 warning。产物带的是 `CN=FCL-Debug` 调试签名，**与正式发布包签名不同，
不能覆盖安装正式包**。

自签名密钥的生成方式（10000 天有效期）：

```bash
keytool -genkeypair -keystore harmony-fcl.jks -storetype JKS -alias harmonyfcl \
  -keyalg RSA -keysize 4096 -sigalg SHA256withRSA -validity 10000 \
  -storepass HarmonyFCL -keypass HarmonyFCL \
  -dname "CN=Harmony FCL, OU=Harmony FCL for HarmonyOS, O=Harmony FCL, L=Unknown, ST=Unknown, C=CN"
```

> ⚠️ **换密钥等于换签名**，覆盖安装会被系统拒绝。要长期发布就把这个文件固定保存好。
> 也**不要**把它提交进任何公开仓库：拿到它的人可以伪造出「同包名 + 同签名」的 APK，
> 让已经装了本应用的用户被系统当成合法升级装上。

验证签名：

```bash
$ANDROID_HOME/build-tools/35.0.0/apksigner verify --print-certs HarmonyFCL-1.3.3.6-arm64-v8a.apk
keytool -list -v -keystore harmony-fcl.jks
```

---

## 6. 安装 / 授权 / 回滚

### 安装

按机型选一个 APK 装（桌面图标名都是 **Harmony FCL**）：

| 文件 | 包名 | 用途 |
| --- | --- | --- |
| `HarmonyFCL-1.3.3.6-arm64-v8a.apk` | `com.harmony.fcl` | 麒麟机型（64 位）—— 推荐 |
| `HarmonyFCL-1.3.3.6-armeabi-v7a.apk` | `com.harmony.fcl` | 32 位环境 |

包名与官方 FCL（`com.tungsten.fcl`）不同，所以**不需要先卸载官方版**，两者可以共存，
数据目录各自独立（`Android/data/com.harmony.fcl`）。

### 授权

正常给 FCL 授「所有文件访问」即可（读写 `.minecraft` 需要）。**不要**再装 MobileGlues 的独立插件 APK。

### 回滚

卸载本 APK、装回官方 FCL 即可（`Android/data/com.harmony.fcl` 会被一并清掉，
如需保留先备份 `.minecraft`）。本 fork 没有改动任何存储格式：`VersionSetting` 新增的默认值只在
**新建**版本时写入（渲染器 = MobileGlues、JVM 参数 = 那两个参数、键位 = `00000000`），
已有版本的 JSON 反序列化时仍以存档里的值为准（缺失的键才回落新默认值）。

---

## 7. 默认 JVM 参数

新建版本时「JVM 参数」的默认值由空白变成：

```
-XX:+UnlockExperimentalVMOptions -XX:UseSVE=0
```

`-XX:UseSVE=0` 关掉 aarch64 上的 SVE 向量化 —— 卓易通容器里麒麟 SoC 上默认下载的那份 Java
开着 SVE 会启动异常。

这两个参数**原样传给 JVM，启动器不做任何按架构 / Java 版本的过滤**。如果某个 Java 不认这个选项
（报 `Unrecognized VM option`），把输入框里的内容删掉即可，删了不会被加回；已有版本的存档里
原本是什么就还是什么，只有新建版本才会带上新默认值。

### 7.1 实例自检：两个触发点

`com.mio.autofix.InstanceAutoFix` 是一套**幂等**的实例修正（版本隔离、渲染器、`-XX:UseSVE=0`），
挂**两个**触发点：

| 触发点 | 代码位置 | 范围 | 是否阻塞 |
| --- | --- | --- | --- |
| 打开启动器时 | `SplashActivity.enterLauncher()` → `InstanceAutoFix.applyAll()` | 全部实例 | 否（独立 IO 协程，**不 await**） |
| **启动游戏前** | `LauncherHelper.launch0()` 任务链 → `InstanceAutoFix.applyToVersion(repo, id)` | 只处理被点的那一个 | 是（挡在启动路径上） |

**为什么需要第二个**：第一个是后台协程，用户可能没等它跑完就点启动；而且启动器开着时用户还能
手改渲染器 / JVM 参数，那不重启启动器就不会被纠正。

**为什么两处不会互相打架**：同一个函数，幂等 —— 先跑的那个改完，后跑的那个没有可改的，返回 `false`。

**改动这里时必须守住的一条时序约束**：

`LauncherHelper` 的构造函数会把当前 `VersionSetting` 抓成字段，渲染器与 `javaArgs` 之后都从它读。
而自检会把**开着「使用全局设置」的实例**切到游戏特定设置（`isUsesGlobal = false`）—— 切换之后，
构造函数里抓到的那个对象（可能是全局设置）就不再是启动时该用的设置了。所以：

- `setting` 字段**刻意是 `var` 而非 `val`**（上游 1.3.4.5 把 `LauncherHelper` 重写成 Kotlin 后，
  本 fork 把它的 `setting` 从 `val` 改成了 `var`，原因同上）；
- 自检那一步跑完**紧接着**执行 `setting = profile.getVersionSetting(selectedVersion)` 重新取一次；
  **这两行不能分开**，中间也不要插入别的东西；
- 自检 stage（`launch.state.instance_fix`，界面文案「检查实例设置」）排在
  `launch.state.mods` 之后、`checkGameState` 之前；渲染器与 `javaArgs` 是更靠后
  构造 `launchOptions` / `FCLGameLauncher` 时才读的，所以这个位置是安全的。

删掉那次重新取值，或把自检挪到构造 `launchOptions` / `FCLGameLauncher` 之后，
都会造成「改了但启动时读不到」这类**静默失效**（不报错、只是不生效），排查时先看这里。

**1.3.4.5 的移植说明**：上游把 `LauncherHelper` 从 Java 重写成 Kotlin（协程版启动流程），
本 fork 的三处改动已原样移植过去，位置变了但语义一致：

| 原 Java 位置 | 现 Kotlin 位置 |
| --- | --- |
| 启动链里的 `applyToVersion` + 重新取 `setting` | `launch0()` 开头（`enterStage("launch.state.instance_fix")` 之后紧跟两行） |
| `preferredGraphicsBackend` 的 opengl 覆盖 | `runPreLaunchChecks()` 末尾的 `gameOption.set(...)` |
| `setting` 字段可重新赋值 | `private var setting`（类顶部有注释） |

另外 `checkRenderer()` 里上游新增的 SFPEW 兼容层判断（`RendererPlugin.isSfpewLayerEnabled`）
已随插件渲染器一起删除——本 fork 没有兼容层，上下界都按渲染器自身的 `minMCver` / `maxMCver` 判。

### 7.2 `-XX:UseSVE=0` 的判据：**绝不能看"装了哪个 Java"**

`-XX:UseSVE=0` 只在 aarch64 的 **JDK 17+** 上存在。Java 8 见到它会在初始化阶段就报
`Unrecognized VM option 'UseSVE'` 退出，而 [VersionSetting.DEFAULT_JAVA_ARGS] 是**无条件**
带这个参数的 —— 所以**任何用 Java 8 的实例开箱必崩**，这就是「远古版本（1.16 及更早）
点启动直接退出」的根因。

判据是 `InstanceAutoFix.effectiveJavaMajor(declaredMajor, explicitJavaName)`：

| 情况 | 判定 |
| --- | --- |
| `version.json` 声明了 `javaVersion`（1.17+） | 用声明值 |
| `version.json` **没有** `javaVersion`（1.16 及更早） | **按 Java 8 算** |
| 实例设置里显式选了 `jre8/17/21/25` | 用该 JRE 的版本（**盖过声明值**） |
| 显式选的名字不在这四个里 | **未知 → 当"要删"处理** |

**为什么不能走 `JavaManager.getSuitableJavaVersion`：** 它会在目标 Java **没装**时
回落到「已装的第一个 Java」。远古版本没有 `javaVersion` 字段，于是

```
getSuitableJavaVersion(null) → getJavaFromVersionName("jre8")
    → jre8 没装时返回 javaList.first()（例如 jre17）→ 报出主版本 17
    → 判成「支持 UseSVE」→ 参数被留下 → Java 8 启动崩
```

也就是说，**判据一旦依赖"jre8 装没装"，远古版本就会时好时坏**。正确语义是
「这个版本要求的 Java」，与装没装无关。

**代价不对称，所以未知一律"要删"：** 多删一次只是少一个 SVE 优化（SVE 在麒麟上本来
就要关，且只是性能选项）；漏删是**直接启动失败**。`UNKNOWN_JAVA_MAJOR` 取 `-1` 正是
为了让未知落进 `major < 17` 那一支 —— **不要把它改成正值**，那会把策略反过来。

回归测试：`FCL/src/test/java/com/mio/autofix/EffectiveJavaMajorTest.kt`（9 个用例）。
跑法：`./gradlew :FCL:testReleaseUnitTest --tests=com.mio.autofix.*`

### 7.3 渲染器三档判定：`InstanceAutoFix.classify()`

**1.3.4.0 起改成三档强制映射，三档都覆盖用户手选**（`rendererFor()` 直接由档位决定）：

| MC 版本 | 渲染器 | `minMCver` |
| --- | --- | --- |
| 1.17.1 及更早（Pre-Classic / Classic / Indev / Infdev / Alpha / Beta / 1.0–1.17.1，含全部快照） | Krypton Wrapper | 空（无下界） |
| 1.18 ~ 26.2（含） | MobileGlues | `1.18` |
| 26.3 及以上 | MobileGL | `26.3` |

判定是**纯字符串**的，顺序如下（命中即返回）：

1. 远古前缀 / 单词：`rd-` `mc-` `c0.` `in-` `inf-` `a1.` `b1.`，以及展示名
   `Beta 1.7.3` / `Alpha 1.2.6` / `Cave game tech test` / `0.0.14a` → Krypton
2. Infdev 的纯日期展示名 `20100227-1` / `20100630` → Krypton
3. 按周命名 `NNwNN`：年份 ≤ 20 → Krypton；**21 年以第 37 周为界**（21w03a–21w20a 是 1.17，
   21w37a 起才是 1.18）；22–26 → MobileGlues；≥ 27 → MobileGL
4. 年份编号 `NN.NN`：26.3 起 → MobileGL；26.1–26.2 → MobileGlues；≥ 27 → MobileGL
5. `1.x`：minor ≥ 18 → MobileGlues，否则 Krypton
6. `0.x` → Krypton
7. **认不出的一律 Krypton**

**为什么第 7 条必须写"认不出就当远古"，而不是"交给官方比较器"**（这是 1.3.4.0 最大的坑）：

`GameVersionNumber` 对认不出的名字**既不报错也不抛异常**。`asGameVersion()` 会吞掉解析失败，
返回 `Special(version, version)` 且 `prev == null`；而 `Special.isUnknown()` 在
`compareToReleaseOrSnapshot()` 里**第一行就 `return 1`** —— 语义是"比任何版本都新"。
于是 `0.0.14a` / `mc-161607` / `0.31（20091223-1）` / `20100227-1` / `Java版2.0` 全被判成
≥ 26.3，进而选到 MobileGL。**所以顺序只能是「先按形态自己认，认不出按远古兜底」，
反过来一定错。**

兜底方向选 Krypton 的理由：它的 `minMCver` 是空串，永远不会触发 `checkRenderer` 那个
`setCancelable(false)` 的越界弹窗。猜错最坏是渲染慢一点，而不是每次启动被拦一次。

**档位起点的快照 / pre / rc 要退回上一档**：`ReleaseType` 序数是
`UNKNOWN < SNAPSHOT < PRE_RELEASE < RC < GA`，所以 `1.18-pre1` < `1.18`、
`26.3-snapshot-3` < `26.3`、`27.0-snapshot-1` < `27.0`，这些都留在上一档
（`classify()` 里靠 `PREVIEW_SUFFIX` 和 patch 号区分；`1.18.1-pre1`、`26.3.1-pre-1`
已经在正式版之后，不退回）。`26.3-snapshot-N` 的取舍见 [README 的「已知限制」](README.md#已知限制)。

> ⚠️ **上游 1.3.4.3 起也内置了 MobileGlues（外加 SimpleFPEWrapper），用的是另一套 ID 和
> `FCL/libs/*.aar` 插件方案（`Renderer.ID_MOBILEGLUES = "acaf8100-…"`）。本 fork 的渲染器层
> **整体保留自己的实现**，同步时把这些文件列为 HOLD，不跟随上游：
> `Renderer.kt`、`RendererManager.kt`、`RendererPlugin.kt`、`RendererSelectItemAdapter.kt`、
> `RendererEnvDialog.kt`、`RendererSelectDialog.kt`、`layout/item_renderer_select.xml`、
> `FCL/libs/*.aar`（不引入）。`FCLauncher` 里上游那段把 MG 选项写进 `config.json` 的代码
> 也一并移除（本 fork 的 MG 走 `MG_DIR_PATH` + 自己的 `MobileGluesConfig`）。
> 两套 ID 并存会导致渲染器列表里出现两个 MobileGlues，所以只能二选一。
>
> 上游同期把 **VirGL / Freedreno 与 OSMesa 原生库整体剥离成插件**，这一条**跟随**了
> （`RendererManager` 里对应条目、`jniLibs/libOSMesa*`、`libvirgl*` 都已删除，APK 少约 60 MB）。
> `Renderer.ID_VIRGL` / `ID_FREEDRENO` 两个常量仍保留（测试引用），但列表里不再提供。

> 📌 **1.3.5.2 起新增两项 fork 约定**：
>
> 1. **下载链路退回上游**：`DownloadProviders` / `BMCLAPIDownloadProvider` /
>    `CurseForge·ModrinthRemoteModRepository` / `RemoteModInfoPage` 全部为 upstream 原样，
>    fork 专有的 `RemoteModHttp`、`HttpRequestCandidates`（含单测）已删除。
>    **不要再往这条链路里塞镜像改造**——之前那套实测会让 Forge/NeoForge 与模组源变慢/失败。
> 2. **卓易通键鼠兼容**：`MenuSetting.isKeyboardMouseCompat`（右侧菜单 → 鼠标页开关，默认关）。
>    打开后 `FCLInput` 做三件事：不请求 pointer capture（看门狗里 `captureWanted=false` 且
>    `hoverFallbackEnabled=true`）、用自维护的 Shift/Ctrl/Alt 在 `getUnicodeChar()==0` 时按
>    US 布局兜底算字符（`compatUnicode()`）、首帧打 `InputDevices:` 诊断日志。
>    **测容器输入问题先看这条日志**：`src=0x…` 里有没有 `0x2002`(MOUSE) / `0x2001`(KEYBOARD)。

> ⚠️ **1.3.4.5 起渲染器收窄到三个**（用户要求）：MobileGlues / MobileGL / Krypton Wrapper。
> GL4ES、VGPU、Zink、VirGL、Freedreno 与**第三方渲染器插件**全部移除：
> - `RendererPlugin.kt`、`RendererConfigV2.kt`、`RendererEnvDialog.kt`、`dialog_renderer_env.xml`
>   删除；`PluginManageAdapter` / `PluginManagePage` 的"配置环境变量"入口删除
>   （`item_plugin.xml` 的 config 按钮保留——MioLibPatcher 行还在用）
> - `RendererManager` 只注册三个；`Renderer.kt` 只留 `ID_GL4ES`（安装器内部用）、
>   `ID_NGGL4ES`、`ID_MOBILEGLUES`、`ID_MOBILEGL` 四个常量
> - `jniLibs/libvgpu.so` 与 `libs/kopper-zink-release.aar` 删除（Zink 的
>   `libzink_dri.so`/`libglapi.so`/`libEGL_mesa.so` 都在这个 aar 里）
> - **保留**：`libgl4es_114.so`（安装器/Jar 执行器用，`RendererManager.INTERNAL_GL4ES`）、
>   ANGLE 两个库（`egl_loader.c` 映射仍在）、`libvulkan_freedreno.so`（Turnip 驱动）、
>   `libVkLayer_khronos_timeline_semaphore.so`（驱动配套）
> - **保留（有意不删）**：`jni/virgl/virgl.c`、`ctxbridges/osmesa_loader.c` 及 `egl_bridge.c`
>   里的 `gallium_virgl` / zink_kopper 分支——原生桥代码是惰性的（没有渲染器再产生那些
>   `POJAV_RENDERER` 值），删它要动 `egl_bridge.c` 的桥接选择逻辑，收益只有几 KB，
>   风险是没有实机可测，所以留着
> - `AppSettings.PluginPreference.rendererEnvPrefs` 字段删除（DataStore 宽容多余键，
>   历史数据不崩）
> - `FCLauncher` 的渲染器环境变量只剩 Krypton / MobileGlues 两个分支；
>   **MobileGL 刻意没有分支**（与 1.3.4.3 相同：不设 `POJAVEXEC_EGL` /
>   `POJAV_RENDERER`，native 靠 `SDL_OPENGL_LIBRARY` 自行装载，上一版实测可用）。
>   `FCLauncher` 里留了注释，别手痒给它"补"接线
> - `LauncherHelper` 已被上游重写为 Kotlin（`LauncherHelper.kt`），本 fork 的三处改动
>   已移植，见 7.1 的移植说明

回归测试：`FCL/src/test/java/com/mio/autofix/InstanceAutoFixTest.kt`（14 个用例，
含 200+ 个真实版本号的全量清单，以及"周快照跟所属正式版走""压在档位起点的开发版要退回上一档"
"认不出的名字一律按远古兜底"三组）。**改 `classify()` 前先跑它，测试是唯一真理。**

### 7.4 更新检查已被源码级删除（1.3.4.3）

上游的「检查更新」在本 fork 里**整条链路都不存在**了。改这块之前先读这一段。

**删掉的**（不是开关关掉，是代码没了）：

| 位置 | 处理 |
| --- | --- |
| `LauncherSettingAdapter.kt` 的「启动器更新」`Row.ButtonRow` | 整行删除 |
| `LauncherSettingTag.CHECK_UPDATE` / `SHOW_CHANGELOG` 枚举项 | 删除 |
| `LauncherSettingPage.onButtonClick` 的两个 `case` | 删除 |
| `upgrade/UpdateDialog.java`、`upgrade/ChangelogDialog.java` | 文件删除 |
| `UpdateChecker.check / checkAuto / checkManually / showCurrentChangelog / showUpdateDialog / isIgnore / setIgnore` | 方法删除 |
| `MainActivity` 里的 `checkAuto(...)` | 换成 `refreshPromoOnly(...)` |

**留下来的两件事**（都在 `UpdateChecker.java`，类名是历史遗留）：

- `getCurrentVersionCode(Context)`：`Announcement` 用它过滤公告，与更新无关；
- `refreshPromoOnly(Context)`：静默拉一次 `version_map.json`，**只**把最新网盘链接写进
  `quark_netdisk_url` 偏好给 `QuarkPromo`。不比较版本、不弹窗、不 Toast，异常全吞。

> 为什么不能连 `refreshPromoOnly` 一起删：夸克网盘推广弹窗的链接来自版本表，删了就永远不弹。
> 它不产生任何用户可见的更新提示。

⚠️ **`UpdateChecker.UPDATE_CHECK_URL*` 这两个常量看着像"检查更新"，其实是上面那次静默拉取用的。**
要恢复更新检查，除了加回 UI，还得想清楚用户明确要求过「绝不出现更新提示」。

回归：全新装包 → 设置页从上往下看，**不应出现**「启动器更新」分组；
主界面、启动过程、关于页都不应出现任何版本提示。

---

## 8. 自定义默认键位

内置的默认键位就是 `FCL/src/main/assets/controllers/00000000.json`（本仓库里是 FCL 上游自带的
`Default` 布局）。想换成自己的一套：

1. 把导出的布局 JSON 覆盖这个文件；
2. **把顶层 `"id"` 改写成 `00000000`**，其余字节不用动；
3. 重新构建。

**为什么必须改写 id**：FCL 的默认值 `VersionSetting.controller = "00000000"`、内置资产的**文件名**、
以及 `Controller.getFileName()`（= `id + ".json"`）三者必须是同一个值，否则每次读版本设置都会走
「找不到 → 回落到列表第一个」的兜底分支（`findControllerById()` 里会打一条 warning）。
id 改写后三处天然一致，代码里的默认值一个字都不用改。

**只影响全新安装**：`Controllers.checkControllers()` 只在「磁盘上一个布局都没有」时才写入内置布局，
所以已经用过的设备不会被覆盖（用户改过的键位、导入过的布局都还在）。已有设备想用上某个布局，
把 JSON 拷到 `/sdcard/Android/data/com.harmony.fcl/files/controller/`（FCL 的导入格式就是这个 JSON），
游戏内「键位」菜单里选它即可。

> 本项目历史上用过一套第三方作者制作的 **MBE 键位**（参照基岩版操作界面风格，
> 127 个布局组 / 1448 个按键）。那份键位的版权属于作者，**未随本仓库分发**，
> 所以这里的内置布局是 `Default`；想用就去取得作者许可或自己导出一套。

`Controllers.checkControllers()` 的写盘路径是「把 assets 里的原始字节直接落盘 + 轻量解析元数据」，
与布局体积无关 —— 换成上千个按键的大布局也不会把按键写空。

---

## 9. 已知限制与实机验证清单

### 已知限制

- **⚠️ `:FCL:testReleaseUnitTest` 现在是红的（2 个失败），但这与上游同步无关。**
  `com.mio.controlconverter.ControlConverterTest` 的 `goldenFclToZlByteMatch` 与
  `goldenFclToZlSemanticMatch` 失败：金样期望摇杆 `deadZoneRatio = 0.5`、`canLock = true`，
  实际得到 `0.0` / `false`。
  根因是**金样与输入对不上**：`test_fcl_layout.json` 里**根本没有** `deadZone` / `canLock` 键，
  而 `CcDirection.kt` 是从事件里读它们的（缺失就走 `clampRange` 的默认值 0.0 / falsy）。
  这四个文件（两个测试资源、`ControlConverterTest.kt`、`CcDirection.kt`）最后一次改动都是
  本 fork 的**第一个提交** `d56707ab`（2026-09-27），上游 1.3.3.7 也没碰 `controlconverter`。
  已用 `git worktree` 在同步前的 HEAD 上复跑确认**同样失败**。
  **出包时用 `-x testReleaseUnitTest` 跳过它**（`assembleRelease` 会依赖这个任务，
  不跳过的话包根本出不来）。要修得重新生成金样或补齐输入，属于另一件事。

- **没有条件做真机回归。** 已完成的验证是源码级断言与产物级检查（见第 4 节），
  以及包名 / ABI / 版本号 / 桌面名 / 内置资产 / FileProvider authority 的核对。
  **MobileGL 这条路径尤其如此** —— 它连"能不能在麒麟上跑起来"都还没有实机确认过，
  只确认了它满足第 4 节的四条断言、且导出的核心 GL 符号与 MobileGlues 逐一对齐（1383 个核心名）。
- **MobileGL 只有 `arm64-v8a`。** 32 位包（`armeabi-v7a`）里没有 `libMobileGL.so`，
  那种包上的 26.3 实例会留在 MobileGlues 上（即黑屏）。见 2.2 节。
- **26.3 的快照 / rc 不会被切到 MobileGL。** 版本比较器里 `SNAPSHOT < RC < GA`，
  所以 `26.3-snapshot-3` 排在 `26.3` 之前，落在 1.18~26.2 那一档。理由与代价见
  [README 的「已知限制」](README.md#已知限制)。
- `.so` 的页对齐是 4KB（`0x1000`），与 FCL 上游自带的 `libgl4es_114.so` 等一致。卓易通/鸿蒙
  目前是 4KB 页，因此不构成问题；若将来系统切到 16KB 页，需要给 MobileGlues、MobileGL 与这些
  上游库一起加 `-Wl,-z,max-page-size=16384` 重新构建。
- **CurseForge / OAuth 的 API key 拿不到**，构建产物里对应的 `resValue` 是空串。不影响启动游戏，
  只影响「CurseForge 整合包下载」与「微软登录」。
- **独立 MobileGlues 插件 APK 没有做去重**：如果设备上也装了它，渲染器列表里会同时出现
  「MobileGlues」（内置）和插件提供的那一项，两个都能选。
- **手选 Zink / Freedreno 会加载 Vulkan**（FCL 上游行为，未改动），在麒麟上大概率不能用。

### 实机验证清单（建议在麒麟 + 卓易通上逐条确认）

1. 只装本 APK，不给任何额外权限，新建一个版本 → 渲染器默认已是 **MobileGlues**。
2. 启动一个 MC 1.17+ 的版本，进游戏后看
   `Android/data/com.harmony.fcl/files/mobileglues/latest.log`：
   - 有 `Final ANGLE setting: 0`（= Disabled）；
   - **没有** `Has Vulkan 1.2?` 这一行，也没有任何 `libvulkan` 相关日志；
   - GPU 串是 Maleoon（说明确实走系统 GLES，不是任何 Vulkan 后端）。
3. 游戏内 `glGetString(GL_VERSION)` 报告 4.0 级别（MobileGlues 的桌面上报）。
4. 极端回归：往 `config.json` 里写 `{"enableANGLE": 3}`，再启动 → ANGLE 仍然必须是 disabled。
5. 授权只弹了一次（FCL 自己那次）。
6. **渲染器分段**：新建一个 MC 26.2 的实例 → 渲染器是 **MobileGlues**；再新建一个 26.3 的
   → 自动变成 **MobileGL**，且渲染器列表里那一项显示 `>=26.3`。把 26.3 实例的渲染器手动改成
   列表里的第一项（MobileGlues）再重开启动器 → 应当被**改回** MobileGL（这一支刻意覆盖手选）。
7. **启动游戏前的自检（7.1 节的第二个触发点）**，这四条是新增功能的回归：
   a. 启动游戏时，任务弹窗里应当能看到**「检查实例设置」**这一栏；
   b. **不重启启动器**的情况下，在实例设置里把 26.3 实例的渲染器改成列表第一项（MobileGlues），
      然后直接点启动 → 启动时应被改回 MobileGL（重新打开实例设置能确认）；
   c. 把一个实例的 Java 改成 **jre8**（或任何 Java 8），它的 `javaArgs` 里若带着
      `-XX:UseSVE=0` → 启动前应被删掉（否则 Java 8 会以 `Unrecognized VM option 'UseSVE'` 直接退出）；
   d. **不能出现"改了但没生效"**：上面 b/c 两条的判定必须看**游戏实际用的**渲染器 /
      启动指令里的 JVM 参数，而不是只看设置界面显示的值 —— 这两者不一致就说明
      `LauncherHelper` 的 `setting` 重新取值那一步被破坏了，见 7.1 节的时序约束。
8. **26.3 实机能进游戏**（这是 MobileGL 唯一真正要证的命题）：启动 26.3 实例，确认过了
   Mojang logo 之后**不再黑屏**。出问题先看是不是根本没加载到：`libMobileGL.so` 加载失败
   会在 logcat 里留 `dlopen failed`。
9. **32 位包回归**：装 `armeabi-v7a` 那个包（在 64 位设备上装也有效）→ 渲染器列表里
   **不应该出现 MobileGL**，26.3 实例会留在 MobileGlues 上。
   这一条同时也是 `canUseMobileGL()` 那个修正的回归：若换成按 `Build.SUPPORTED_ABIS` 判，
   64 位设备会报告 `arm64-v8a` 而永远为真，于是选中一个**包里根本不存在**的 `.so`。

---

## 10. 许可证

本 fork 是 FoldCraftLauncher 的衍生作品，**GPL-3.0**（见 `LICENSE`）。

- **MobileGlues** 是 **LGPL-2.1-only**，以独立共享库（`lib/<abi>/libmobileglues.so`）形式随 APK
  分发，其**完整修改版源码**在 `third_party/MobileGlues/`。
- **MobileGL** 是 **LGPL-3.0**，以独立共享库（`lib/arm64-v8a/libMobileGL.so`）形式随 APK 分发，
  其**完整修改版源码**在 `third_party/MobileGL/`（含构建所需的 11 个子模块与嵌套子模块，
  均已去掉各自的 `.git`）。它静态链进去的第三方（glslang / SPIRV-Cross / SPIRV-Reflect /
  xxHash / asio / flat_hash_map 等）逐项列在 NOTICE.md。

逐项的许可证与来源见 **[NOTICE.md](NOTICE.md)**。
