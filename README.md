# fuyuTD

> 基于 [Fuyu-Bot](https://github.com/CatMoeCircle/Fuyu-Bot) 内核的 Android 图形客户端。

fuyuTD 把 Fuyu-Bot 的 **JNI 运行时**（`libfuyubotjni.so` + TDLib）随 APK 一起分发，
在应用进程内跑起一个真正的 Telegram bot / user 会话；界面层提供 **Miuix（米 UI）**
与 **Material 3 Expressive** 两套完整风格，可随时切换。

本仓库只包含 Android 壳（Kotlin + Jetpack Compose），**不含内核二进制**。
内核来自上游 Fuyu-Bot，构建产物必须按下文放入指定目录，才算完成本项目的构建。

---

## 快速开始

```bash
# 1. 先把 Fuyu-Bot 内核产物放入指定目录（详见下文「构建前提」）
unzip -o fuyubot-v0.1.9-android-jni-arm64-v8a.zip \
  -d app/src/main/assets/fuyubot-kernel

# 2. 构建 APK
./gradlew :app:assembleRelease

# 3. 确认内核已被打进 APK
unzip -l app/build/outputs/apk/release/*.apk | grep assets/fuyubot-kernel
```

## 目录

- [快速开始](#快速开始)
- [特性](#特性)
- [架构](#架构)
- [内核来源与版本](#内核来源与版本)
- [构建前提：内核产物必须放入指定目录](#构建前提内核产物必须放入指定目录)
- [获取内核产物](#获取内核产物)
- [构建 Android 应用](#构建-android-应用)
- [首次使用](#首次使用)
- [升级内置内核](#升级内置内核)
- [常见问题](#常见问题)
- [项目结构](#项目结构)
- [开发约定](#开发约定)
- [许可与致谢](#许可与致谢)

---

## 特性

- **一个 App，两种账号**：Bot Token 与手机号 / 验证码 / 两步验证登录走同一套流程。
- **双风格 UI**：`UiMode` 一键切换 Miuix 与 Material 3；主题色、动态取色、模糊、浮动底栏、
  预测性返回、页面缩放均可单独配置。
- **首页控制台**：启动 / 停止 / 重启内核，展示运行时长、TDLib 授权状态与已加载插件数。
- **实时日志**：读取内核写在 `Android/data/<包名>/files/logs/fuyubot.log` 的日志，
  支持搜索、级别过滤、清空。
- **插件管理**：从 [插件商城索引](https://catmoecircle.github.io/FuyuBot-plugins/index.json)
  安装 / 启停 / 卸载插件，也可以直接在 `Android/data/<包名>/files/fuyubot-plugins/`
  中手动调整；内核运行中改动会在重启后生效。
- **内置内核自动安装**：内核随 APK 打包，首次启动自动释放到 `filesDir/fuyubot-kernel/`；
  App 更新后会检查内置内核版本并自动重装，无需单独更新内核或手动清数据。
- **应用内更新检查**：读取 GitHub Release 判断新版本，并打开 Release 页面供用户下载配套 APK。
- **TOML 配置中心**：在 App 内编辑完整 `fuyubot.toml`，保存前校验，并支持导入、导出与恢复模板。

---

## 架构

```text
┌───────────────────────────── App（本仓库） ─────────────────────────────┐
│  Compose UI（Miuix / Material 3）                                        │
│      │                                                                   │
│   ViewModel / Repository（Settings、Plugin、Log、Update）                │
│      │                                                                   │
│  FuyuBotRuntime ── Native（JNI 绑定，package com.catmoecircle.fuyubot…） │
│      │                    │                                              │
│  KernelManager             │  System.load(依赖 → tdjson → fuyubotjni)   │
│  assets/fuyubot-kernel ──► filesDir/fuyubot-kernel/                      │
└───────────────────────────┼──────────────────────────────────────────────┘
                            ▼
                Fuyu-Bot 内核（Rust）+ TDLib（C++）
                libfuyubotjni.so / libtdjson.so / plugins/*.so
```

- 内核**不是**可执行文件，也不走 `jniLibs`：Android 10+ 禁止执行应用私有目录下的二进制，
  但允许 `System.load()` 加载同目录的 `.so`。因此内核放在 `assets/`，启动时整体复制到
  `filesDir/fuyubot-kernel/` 再加载，不需要 root，也不需要额外权限（仅 `INTERNET`）。
- tdjson 是**动态依赖**形态（`DT_NEEDED = libssl.so / libcrypto.so / libc++_shared.so`）。
  Android 的 linker 不认 `DT_RPATH`、也不去 `.so` 自己所在目录找依赖，所以 `Native` 在加载
  `libtdjson.so` 之前会按 `libc++_shared → libcrypto → libssl` 的顺序预加载同目录的依赖
  （旧静态包没有这些文件时自动跳过）。自建宿主漏了这一步，首次 `System.load` 就会
  `UnsatisfiedLinkError: library "libssl.so" not found`。
- 内核只发 `arm64-v8a` / `x86_64`：`build.gradle.kts` 用 `abiFilters` 声明支持的 ABI，
  `KernelManager` 还会读主库 ELF 的 `e_machine` 与 `Build.SUPPORTED_ABIS` 比对，
  装错 ABI 的包在「安装内核」阶段就报错，而不是等到 `dlopen` 失败。
- 除内核本体外，TDLib 数据、日志和用户插件都放在应用专属外置存储
  `Android/data/<包名>/files/`，用户可直接查看和调整。外置插件在每次启动内核前同步到
  `filesDir/fuyubot-runtime-plugins/` 的私有只读副本，避免从外置存储直接 `dlopen`。
- **为什么这些目录放外置存储**：`fuyubot.toml`、TDLib 数据、日志和插件需要让用户直接
  查看、编辑和整份替换（例如把桌面版已经调好的 `fuyubot.toml` 拷进来）。所以传给内核的
  `root` 是 `filesDir/fuyubot-runtime`——一个指向 `Android/data/<包名>/files` 的符号链接：
  内核看到的仍是私有路径，内容却对用户可写；`data_dir` / `plugin_dir` 再按绝对路径显式
  传给内核（内核接受相对 `root` 或绝对路径）。内核升级只清空 `filesDir/fuyubot-kernel/`，
  这些目录不受影响。
- JNI 绑定是**运行期**的：内核在 `JNI_OnLoad` 中用 `RegisterNatives` 按类名 / 方法名绑定
  `com.catmoecircle.fuyubot.runtime.Native`。因此该绑定类**必须**被 R8 保留
  （见 `app/proguard-rules.pro`），否则第一次调用就会抛 `UnsatisfiedLinkError`。
- 保活、通知、唤醒锁全部由应用侧负责；内核只提供幂等的 `start` / 必须被调用的 `stop`
  与如实的 `onState` 回调。

---

## 内核来源与版本

| 项 | 值 |
| --- | --- |
| 上游仓库 | <https://github.com/CatMoeCircle/Fuyu-Bot> |
| 内置内核版本 | 当前本地内置 `0.1.9`；正式构建由上游流程写入 `CURRENT_KERNEL_VERSION` |
| JNI ABI | `1`（运行时校验，见 `Native.ABI_VERSION`） |
| 插件 ABI | `6`（0.1.4 起；插件商店按它挑可装版本，见 `CURRENT_PLUGIN_ABI`） |
| TDLib | `1.8.70`（commit `23383aef218a3123f02b744bfa91bde21056a814`） |
| 目标 ABI | `arm64-v8a`（真机）/ `x86_64`（模拟器） |

上游 Android 交付物是一个**只有 `.so` 的 JNI 包**（不是 APK、也不是可执行文件）：

```text
fuyubot-<版本>-android-jni-<abi>.zip
├─ libfuyubotjni.so        ← 内核主库
├─ libtdjson.so            ← TDLib，必须与主库同 ABI
├─ libc++_shared.so        ← tdjson 的运行时依赖
├─ libcrypto.so / libssl.so
├─ plugins/<id>/plugin.json ← 内置插件目录包清单（0.1.7 起）
├─ plugins/<id>/bin/*.so   ← 内置插件入口（/start、/help、/plugins）
├─ include/fuyubot_jni.h   ← C 接口头文件（可选）
└─ README.txt
```

---

## 构建前提：内核产物必须放入指定目录

> **本项目的构建以「内核产物已放入 `app/src/main/assets/fuyubot-kernel/`」为完成条件。**
> 该目录被 `.gitignore` 排除（内核另行分发、不入库），克隆仓库后它默认不存在。

Gradle 编译本身不会校验这个目录：缺了它仍然能编出 APK，但 APK 里没有内核，
**装到设备上首次启动会直接报「资产中缺少内核目录」**，项目等于没有构建完成。
所以每次完整构建前请先按下文准备好内核并放入指定目录。

### 指定目录

```text
app/src/main/assets/fuyubot-kernel/
```

### 必须包含的文件

| 文件 | 必需 | 说明 |
| --- | --- | --- |
| `libfuyubotjni.so` | ✅ | 内核主库，缺失时 `KernelManager` 安装失败 |
| `libtdjson.so` | ✅ | TDLib，必须与主库同 ABI |
| `libc++_shared.so` | ✅ | tdjson 的运行时依赖，缺了设备上会报 `library not found` |
| `libcrypto.so` | ✅ | tdjson 的运行时依赖（文件名以产物为准） |
| `libssl.so` | ✅ | tdjson 的运行时依赖（文件名以产物为准） |
| `plugins/fuyubot.start/`<br>`plugins/fuyubot.help/`<br>`plugins/fuyubot.manage/` | 建议 | 内置命令插件目录包（`plugin.json` + `bin/<入口>.so`）；缺失时内核仍可启动，但没有 `/start`、`/help`、`/plugins` |
| `include/fuyubot_jni.h` | 可选 | C 接口契约，仅供查阅，运行时不读 |
| `README.txt` | 可选 | 上游包说明 |

> 上表按当前上游 Android 产物（`libc++` / OpenSSL 作为独立 `.so`）列出；
> 若拿到的是早期静态合并的 `tdjson`，则可能没有 `libc++_shared` / `libcrypto` / `libssl`，
> 此时以 `libtdjson.so` 的实际依赖为准。

### 目录树

```text
app/src/main/assets/fuyubot-kernel/
├── libfuyubotjni.so
├── libtdjson.so
├── libc++_shared.so
├── libcrypto.so
├── libssl.so
├── plugins/
│   ├── fuyubot.start/
│   │   ├── plugin.json
│   │   └── bin/fuyubot_plugin_start.so
│   ├── fuyubot.help/
│   │   ├── plugin.json
│   │   └── bin/fuyubot_plugin_help.so
│   └── fuyubot.manage/
│       ├── plugin.json
│       └── bin/fuyubot_plugin_manage.so
├── include/
│   └── fuyubot_jni.h
└── README.txt
```

> 内置插件按上游分发形态原样放：0.1.7 起是标准目录包（`plugins/<id>/plugin.json` + `bin/`），
> 旧版的平铺 `plugins/*.so` 也仍然可用——`KernelManager` 两种都会装进用户插件目录。
> 目录包不要拍平到 `plugins/` 一层（清单和 `bin/` 必须留在包里），否则 App 认不出它。

### 放入指定目录

内核 JNI 包解压后**没有外层目录**，直接解压到目标目录即可。

```bash
# Git Bash / WSL / Linux / macOS
mkdir -p app/src/main/assets/fuyubot-kernel
unzip -o fuyubot-v0.1.9-android-jni-arm64-v8a.zip \
  -d app/src/main/assets/fuyubot-kernel
```

```powershell
# PowerShell
New-Item -ItemType Directory -Force app\src\main\assets\fuyubot-kernel | Out-Null
Expand-Archive -Force fuyubot-v0.1.9-android-jni-arm64-v8a.zip `
  app\src\main\assets\fuyubot-kernel
```

放入后先自检，再开始编译：

```bash
test -f app/src/main/assets/fuyubot-kernel/libfuyubotjni.so \
  && test -f app/src/main/assets/fuyubot-kernel/libtdjson.so \
  && test -d app/src/main/assets/fuyubot-kernel/plugins \
  && echo "kernel assets OK"
```

> **一次只能放一个 ABI。** 两个 ABI 的 `.so` 文件名完全相同，不能同时放在同一目录；
> 真机用 `arm64-v8a`，模拟器用 `x86_64`。

---

## 获取内核产物

### 方式一：直接用上游构建好的 JNI 包（推荐）

上游的 JNI 包由 `release-bot` 工作流产出，命名固定为
`fuyubot-<版本>-android-jni-<abi>.zip`（`<abi>` = `arm64-v8a` / `x86_64`），
可在对应 Release 的 Assets 里找到；如果该版本 Release 尚未附上，可以手动跑一次工作流：

1. 打开 <https://github.com/CatMoeCircle/Fuyu-Bot/actions/workflows/release-bot.yml>；
2. 点 **Run workflow**，选 `main` 分支执行（分支上运行只会构建、不会发布）；
3. 跑完后在该次运行页面底部下载 **Artifacts** 中的
   `fuyubot-android-aarch64`（模拟器选 `fuyubot-android-x86_64`）；
4. 解压得到的 `dist/fuyubot-<版本>-android-jni-arm64-v8a.zip` 就是内核包，
   按上一节放入 `app/src/main/assets/fuyubot-kernel/`。

> 该工作流需要 TDLib 1.8.70 的 Android 产物；优先取 `TDLib-v1.8.70` Release 上的
> `TDLib-android-aarch64`，取不到会回退到最近一次成功的 `build-tdlib` 运行。

### 方式二：本地从源码构建

适用于要改内核代码、或需要自定义 ABI / 包名的场景。

#### 环境要求

| 项 | 要求 |
| --- | --- |
| 宿主系统 | Linux / macOS / Windows。Windows 可直接用 **Windows 版 NDK** 交叉编译：linker 指到 `clang.exe` 并补 `--target=aarch64-linux-android21`（NDK 的 `*-clang.cmd` 是批处理，rustc 不能直接当 linker），不必用 WSL |
| Rust | 1.99+（Edition 2024），`rustup target add aarch64-linux-android` |
| Android NDK | `28.2.13676358`（r28c）；**WSL 里要装 Linux 版 NDK**，Windows 版 NDK 不含 `linux-x86_64` 工具链 |
| 其他 | Python 3、`zip`、`cmake`、`ninja`、`gperf`、`g++`、`perl`（编 TDLib 用） |
| TDLib | 1.8.70 / `23383aef218a3123f02b744bfa91bde21056a814` |

#### 步骤

```bash
# 1) 克隆上游内核
git clone https://github.com/CatMoeCircle/Fuyu-Bot.git
cd Fuyu-Bot
chmod +x .github/scripts/*.sh
rustup target add aarch64-linux-android

# 2) 准备 TDLib 的 Android 产物（目录需含 libtdjson.so 及其依赖 .so）
#    方式 A：从 TDLib-v1.8.70 Release 下载 Android 资产，解压到
#            .tdlib-cache/1.8.70/android-aarch64/
#    方式 B：本地交叉编译（首次需先做一次 host 构建，耗时较长）
git clone https://github.com/tdlib/td.git td-src
git -C td-src fetch --depth 1 origin 23383aef218a3123f02b744bfa91bde21056a814
git -C td-src checkout --detach 23383aef218a3123f02b744bfa91bde21056a814
export ANDROID_NDK_HOME="$ANDROID_SDK_ROOT/ndk/28.2.13676358"
export ANDROID_API_LEVEL=21
.github/scripts/build-tdlib-android.sh "$PWD/td-src" "$PWD/out" arm64-v8a
mkdir -p .tdlib-cache/1.8.70/android-aarch64
cp -a out/tdjson/. .tdlib-cache/1.8.70/android-aarch64/

# 3) 交叉编译 JNI 运行时与三个内置插件
toolchain="$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/linux-x86_64"
export CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER="$toolchain/bin/aarch64-linux-android21-clang"
export CC_aarch64_linux_android="$toolchain/bin/aarch64-linux-android21-clang"
export AR_aarch64_linux_android="$toolchain/bin/llvm-ar"
# Android 15 的 16KB 页设备要求 PT_LOAD 对齐 >= 0x4000
export RUSTFLAGS="-C link-arg=-Wl,-z,max-page-size=16384"
export FUYUBOT_TDLIB_VENDORED_CACHE="$PWD/.tdlib-cache"
cargo build --release --target aarch64-linux-android \
  -p fuyubot-android \
  -p fuyubot-plugin-start -p fuyubot-plugin-help -p fuyubot-plugin-manage

# 4) 打包（与 CI 同一脚本，产物结构即上文的 JNI 包）
.github/scripts/package-fuyubot-jni.sh \
  aarch64-linux-android arm64-v8a \
  1.8.70 23383aef218a3123f02b744bfa91bde21056a814 \
  dist "$PWD/.tdlib-cache/1.8.70/android-aarch64" \
  fuyubot-v0.1.9-android-jni-arm64-v8a
# → dist/fuyubot-v0.1.9-android-jni-arm64-v8a.zip
```

> **Windows 原生交叉编译**（不需要 WSL）：linker 用 NDK 的 `clang.exe` 并补 `--target`，
> 16KB 页对齐也一起加：
>
> ```powershell
> $NDK = "D:\Android\sdk\ndk\28.2.13676358"
> $TC  = "$NDK\toolchains\llvm\prebuilt\windows-x86_64"
> $env:CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER = "$TC\bin\clang.exe"
> $env:RUSTFLAGS = "-C link-arg=--target=aarch64-linux-android21 -C link-arg=-Wl,-z,max-page-size=16384"
> cargo build --release --target aarch64-linux-android -p fuyubot-android `
>   -p fuyubot-plugin-start -p fuyubot-plugin-help -p fuyubot-plugin-manage
> ```

打包脚本会自动校验：ELF 类型必须是共享库、机器码与架构一致、16KB 页对齐、
导出符号齐全、JNI 绑定类名存在，以及 `DT_NEEDED` 只依赖 bionic 的系统库。

> 默认绑定类名就是本项目的 `com.catmoecircle.fuyubot.runtime.Native`。
> 若用 `FUYUBOT_JNI_CLASS` 改过绑定类名，App 侧的包名也必须同步改，
> 否则运行期绑定失败。

最后把产物放进指定目录：

```bash
unzip -o dist/fuyubot-v0.1.9-android-jni-arm64-v8a.zip \
  -d /path/to/fuyuTD/app/src/main/assets/fuyubot-kernel
```

---

## 构建 Android 应用

### 环境

| 项 | 版本 |
| --- | --- |
| JDK | 21 |
| Gradle Wrapper | 9.4.1 |
| Android Gradle Plugin | 9.2.1（需 Android Studio 支持的上限版本，不要随手升） |
| Kotlin | 2.4.20 |
| Compose BOM | 2026.09.00 |
| material3 | 1.5.0-alpha28（显式 pin，见 `gradle/libs.versions.toml`） |
| miuix | 0.9.4 |
| compileSdk / targetSdk / minSdk | 37.1 / 36 / 33 |

`local.properties` 里的 `sdk.dir` 需指向本机 Android SDK，该文件不入库。

### 命令

```bash
# Windows
.\gradlew.bat :app:compileDebugKotlin
.\gradlew.bat :app:assembleRelease

# Linux / macOS
./gradlew :app:compileDebugKotlin
./gradlew :app:assembleRelease
```

- 日常改动的验证标准是 `:app:compileDebugKotlin` 通过（详见 `AGENTS.md`）。
- `assembleRelease` 会开启 R8 代码裁剪与资源裁剪；产物默认未签名，
  需要自行配置签名后再分发。
- 产物位置：`app/build/outputs/apk/release/`。

### 插件 ABI

插件商店按「插件 ABI ≤ 宿主 ABI」挑版本，宿主 ABI 由构建时写入的常量决定：

```kotlin
// app/src/main/java/com/CatMoeCircle/fuyutd/data/plugin/PluginPlatform.kt
const val CURRENT_PLUGIN_ABI = 6
```

- 当前值与 0.1.4 及之后的内核对应（ABI v5 → v6 见上游 `plugin/abi-v6`）。
- **换入其他 ABI 的内核产物时，这个值必须一起改。** 改小会把能装的新版本判成不兼容
  （版本页看不到、装不了）；改大会把 ABI 高于内核的版本当成可装，装上后内核加载失败。
- 它不是设备 ABI：设备平台（`android-aarch64` / `android-x86_64`）在运行期由
  `Build.SUPPORTED_ABIS` 映射，不需要在构建时传。
- 选版相关函数都接受 `hostAbi` 参数（默认取该常量），需要临时验证别的 ABI 时可以直接传值。

### 构建后自检

确认内核确实进了 APK：

```bash
unzip -l app/build/outputs/apk/release/*.apk \
  | grep 'assets/fuyubot-kernel'
```

应能看到 `assets/fuyubot-kernel/libfuyubotjni.so`、`libtdjson.so`、`plugins/<id>/plugin.json` 等条目。
看不到就说明内核没有放到指定目录，需要回到上一节重新放入后重新构建。

再顺带确认 `CURRENT_PLUGIN_ABI` 与这份内核的插件 ABI 一致（见上一节）。

---

## 首次使用

1. 安装并打开 App。首次启动会把 `assets/fuyubot-kernel/` 复制到
   `filesDir/fuyubot-kernel/`（约 65 MB），首页启动按钮上显示安装进度。
2. 在配置弹窗中填写 Telegram 的 `api_id` / `api_hash`
   （在 <https://my.telegram.org> 申请）；想跑 Bot 就再填 `bot_token`，
   留空则走手机号 / 验证码 / 两步验证登录。配置会写入
   `Android/data/com.CatMoeCircle.fuyutd/files/fuyubot.toml`，与桌面版使用同一套格式；
   Bot Token 按官方约定只用于本次启动，不落盘。
3. 点击首页的启动按钮。登录问题会以弹窗形式出现，按提示回答即可；
   扫码登录（其它设备确认）当前版本只展示链接、不支持在本机确认。
4. 登录状态由 TDLib 自己落盘，下次启动直接恢复，无需重复登录。

运行期可调目录位于 `Android/data/com.CatMoeCircle.fuyutd/files/`：

- `fuyubot-data/`：TDLib 数据库与登录态；
- `fuyubot-plugins/`：用户插件目录，支持平铺 `.so`、`.so.disable` 和目录包；
- `logs/`：内核日志，应用内「日志」页读取 `logs/fuyubot.log`；
- `fuyubot.toml`：账号、插件目录、日志级别、TDLib 参数与 `[plugin.*]` 插件配置的唯一来源；
- `plugin-config/`：插件运行期通过 `set_config` 写回自己的配置段。

`fuyubot.toml` 与桌面版结构一致。常见字段：

```toml
[telegram]
account_type = "bot" # bot / user
api_id = 12345
api_hash = "……"
data_dir = "fuyubot-data"

[plugins]
dir = "fuyubot-plugins"
log_level = "info"

[tdlib]
path = ""
log_verbosity = 1

[plugin.fuyubot.manage]
reply_prefix = "已安装："
```

相对路径均以配置文件所在目录为根。运行中的 App 不会覆盖用户手写的注释和插件段。

设置页的「TOML 配置」提供带行号和 TOML 语法高亮的完整编辑器，并提供撤销、重做、
查找替换、跳行、格式化和校验工具。保存前会显示语法或字段错误；导入会先进入编辑器，
确认保存后才生效。导出可用于备份，恢复模板会覆盖当前账号配置和插件段，执行前会二次确认。

内核本体仍单独保存在 `filesDir/fuyubot-kernel/`；旧版本保存在应用私有目录里的
数据、日志和插件会在首次启动新版时迁到上述外置目录。

---

## 版本与发布

App 和内核按同一个 Release tag 绑定发布。正式构建时，上游发布流程会把新内核铺进
`app/src/main/assets/fuyubot-kernel/`，并按这份内核写入 `CURRENT_KERNEL_VERSION` 与
`CURRENT_PLUGIN_ABI`（插件 ABI），App 的 `versionName` 也改成同一个 tag，再构建和签名 APK。

用户只需要下载新版 APK 覆盖安装。App 启动时会比较已安装内核标记与
`CURRENT_KERNEL_VERSION`；新 APK 内置的内核版本变化后会自动重装，版本一致则跳过。
无论内核是否重装，覆盖安装后都会把资产里的官方插件按新版本重写一遍（用户插件不受影响）。
开发调试时若改了内核但版本号没变，需要清除 App 数据或重装应用才会重装内核。

本地直接构建时，仓库里预置的是 **`CURRENT_KERNEL_VERSION = "0.1.9"` / `versionName = "0.1.9"` /
`versionCode = 10999`**（与 0.1.9 内核、TDLib 1.8.70 配套）；正式 Release 仍由上游流程按 tag 覆盖这三处。

---

## 常见问题

**Q：编译通过了，但安装后启动提示「资产中缺少内核目录」？**
内核没有放进 `app/src/main/assets/fuyubot-kernel/`。按[构建前提](#构建前提内核产物必须放入指定目录)
放入 `.so` 文件后重新构建。

**Q：启动报「插件未落到 plugins 目录，请检查内核资产内的目录结构」？**
资产里的内置插件是 0.1.7 的目录包（`plugins/<id>/plugin.json` + `bin/`），而旧版 App
只把 `plugins/` 第一层的 `.so` 当插件，于是把目录包当成了「一个都没装上」。新版 App
已同时支持目录包与平铺 `.so`；升级 App 或按上文核对资产目录即可。

**Q：`java.lang.UnsatisfiedLinkError` / `dlopen failed: library ... not found`？**
依次检查：内核文件是否齐全（尤其 `libc++_shared.so`、`libcrypto.so`、`libssl.so`）；
ABI 是否与设备一致；Release 包是否保留了 `Native` 绑定类（见 `app/proguard-rules.pro`）。

内核包的 tdjson 是动态依赖形态时，宿主必须先按 `libc++_shared → libcrypto → libssl`
预加载同目录依赖、再 load `libtdjson.so`（本 App 由 `Native.PRELOAD_ORDER` 完成）。
自建宿主漏了这一步，就会报 `dlopen failed: library "libssl.so" not found`。

**Q：安装内核时报「内核 ABI 与设备不匹配」？**
`assets/fuyubot-kernel/` 里放的是另一个 ABI 的内核包（例如把 `x86_64` 的包装进了真机 APK）。
`KernelManager` 会读主库 ELF 的 `e_machine` 与 `Build.SUPPORTED_ABIS` 比对，换回对应 ABI 的包即可。

**Q：运行中把日志级别调成 `trace`，重启后又回到 `info`？**
这是预期行为：运行期调级只写 `<root>/.fuyubot/log-level`，`KernelManager` 每次启动内核前会清掉它
（与桌面 CLI 起新实例时的行为一致），持久级别以 `fuyubot.toml` 的 `[plugins].log_level` 为准。

**Q：Android 15 / 16KB 页设备上加载内核崩溃？**
内核 `.so` 必须按 16KB 页对齐构建。用上游 CI 产物，或本地构建时加
`RUSTFLAGS="-C link-arg=-Wl,-z,max-page-size=16384"`（TDLib 侧由 NDK 28 + 编译选项保证）。

**Q：插件装上后没有生效？**
插件在内核启动时加载。运行中安装 / 启停插件后需要重启内核；停用插件是把文件名改成
`<id>.so.disable`，内核按 `.so` 后缀扫描时自然跳过。手动放进
`Android/data/<包名>/files/fuyubot-plugins/` 的插件也会在下次启动时同步并加载。

**Q：能同时支持 `arm64-v8a` 和 `x86_64` 吗？**
可以出两个 APK，或在构建前替换 `assets/fuyubot-kernel/` 的内容；
但同一份 assets 里不能同时放两套（文件名冲突）。

**Q：为什么不把内核放进 `jniLibs/`？**
本项目把内核当作**可替换的数据**：内置在 assets 里、启动时复制到 `filesDir`，
这样 App 与内核可以按同一个 Release 绑定发布，也避免 `jniLibs` 与
`extractNativeLibs` 的平台差异。
详见 `KernelManager` 的注释。

---

## 项目结构

```text
fuyuTD/
├── app/
│   ├── build.gradle.kts
│   ├── proguard-rules.pro          # 保留 JNI 绑定类
│   └── src/main/
│       ├── AndroidManifest.xml
│       ├── assets/fuyubot-kernel/  # ← 内核产物放这里（不入库）
│       ├── java/com/CatMoeCircle/
│       │   ├── fuyubot/runtime/    # JNI 绑定（类名/签名不可改）
│       │   └── fuyutd/
│       │       ├── data/           # 配置、内核、插件、日志、更新
│       │       └── ui/             # 主题、导航、各页面（Miuix + Material 成对）
│       └── res/
├── docs/                           # 预留文档目录
├── gradle/
│   ├── libs.versions.toml          # 依赖版本统一入口
│   └── wrapper/
├── AGENTS.md                       # 仓库开发约束（AI / 协作者先读）
├── LICENSE
└── README.md
```

---

## 开发约定

- 本项目以**编译通过**作为正确性标准：改完代码执行
  `./gradlew :app:compileDebugKotlin`（Windows 用 `.\gradlew.bat`）即可，
  不需要也不要在设备上运行、调试或跑测试。
- 新增依赖先写进 `gradle/libs.versions.toml`，再用 `libs.*` 别名引用。
- 不要升级 AGP / Kotlin / Compose BOM / SDK，版本联动关系见 `AGENTS.md` 第 4 节。
- 新增页面必须成对提供 `XxxMiuix.kt` 与 `XxxMaterial.kt` 两套实现。
- 更完整的架构约定、miuix 行为、导航规则与禁止清单见 [`AGENTS.md`](AGENTS.md)。

---

## 许可与致谢

- 本项目代码采用 **GNU AGPL-3.0**，见 [`LICENSE`](LICENSE)。
- 内核 [Fuyu-Bot](https://github.com/CatMoeCircle/Fuyu-Bot) 由 CatMoeCircle 开发，
  采用 MIT OR Apache-2.0。
- 界面参考：[KernelSU](https://github.com/tiann/KernelSU)——底部导航的分页布局、
  主页状态卡片与日志页的交互方式参考了它的设计。
- 感谢 [TDLib](https://github.com/tdlib/td)、[miuix](https://github.com/compose-miuix-ui/miuix)、
  [material-kolor](https://github.com/jordond/materialkolor) 等开源项目。
