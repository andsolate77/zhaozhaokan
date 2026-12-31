# 找找看（zhaozhaokan）开发文档

> 面向「拿到源码后继续开发」。功能说明看 [README.md](README.md)，本文只讲环境、构建、架构、改动入口和踩过的坑。
> 对应版本：v0.1.6（versionCode 7），包名 `com.zhaoju.player`，minSdk 26 / targetSdk 34。

---

## 0. 能不能直接继续开发

能。项目是**纯 Java + 原生控件**，不依赖 Gradle / AndroidX / 任何第三方库，构建、发布、真机辅助脚本全在仓库里，clone 下来改完 Java 直接跑 `build.ps1` 就能出 APK。

但换机器前有 **3 个必须处理的前提**：

1. **签名证书不在仓库里**。`keystore/` 被 `.gitignore` 排除，`build.ps1` 在证书缺失时会用 keytool 现场生成一张新的。签名一变，手机上已装版本和 GitHub Release 里的旧版本都**无法覆盖安装**（`INSTALL_FAILED_UPDATE_INCOMPATIBLE`），App 内更新装完也会失败。所以先把本机的 `keystore/zhaoju.jks` 一起带走（alias `zhaoju`，store/key 密码 `zhaoju123456`，CN `Zhaoju Player`），放到新机器的 `keystore/` 下。
2. **工具链路径硬编码**：`build.ps1` 第 5 行 `$tc = 'E:\ds\work\toolchain'`；`dev/ui.ps1` 里 adb 路径、`out\device` 目录、设备序列号 `68cb309b` 都是写死的。换机器/换手机要改这几处（见 §1、§8）。
3. **GitHub 归属**：`UpdateChecker.java` 里 `GITHUB_OWNER = "andsolate77"`、`GITHUB_REPO = "zhaozhaokan"`；`dev/publish-github.ps1` 默认 `-Repo zhaozhaokan`，运行时从 Git Credential Manager 读 token。remote 是 `https://github.com/andsolate77/zhaozhaokan.git`。

---

## 1. 环境要求

| 组件 | 版本 / 路径 | 用途 |
|---|---|---|
| Windows + PowerShell 5.1 | 已验证 | 全部构建脚本 |
| JDK 17 | `toolchain\jdk\<任意子目录>` | javac / jar / keytool / apksigner |
| Android SDK | `toolchain\android-sdk\platforms\android-35\android.jar`、`build-tools\35.0.0`（aapt2、aapt、d8、zipalign、apksigner）、`platform-tools\adb.exe` | 编译资源、dex、打包签名、真机 |
| Python 3 | 优先 PATH 中的 `python`；回退 `C:\Users\andso\AppData\Local\Programs\Python\Python310\python.exe` | `build/add_dex.py` 把 classes.dex 塞进 APK |
| git + Git Credential Manager | 已装 | 提交 / 推送 / 发布脚本读 token |

`build.ps1` 的定位逻辑：取 `$tc\jdk` 下第一个子目录当 JAVA_HOME；`$bt = $sdk\build-tools\35.0.0`；`$androidJar = $sdk\platforms\android-35\android.jar`。换机器只要把 `$tc` 指到新的工具链根目录，或按这个结构摆好目录即可。

---

## 2. 五分钟上手

```powershell
git clone https://github.com/andsolate77/zhaozhaokan.git
cd zhaozhaokan
# 把备份的 keystore\zhaoju.jks 放回仓库根目录

powershell -NoProfile -ExecutionPolicy Bypass -File build.ps1
# 预期：[1/7] aapt2 compile ... [7/7] verify，末尾 "APK: ...\dist\zhaozhaokan-v0.1.6.apk (0.1 MB)"

adb install -r dist\zhaozhaokan-v0.1.6.apk
adb shell am start -n com.zhaoju.player/.MainActivity
```

`build.ps1` 从 `AndroidManifest.xml` 读 `android:versionName` 决定输出文件名（`dist/zhaozhaokan-v<version>.apk`），所以**改版本号 = 改产物名**，不需要动脚本。

---

## 3. 工程结构

```
zhaozhaokan/
├─ AndroidManifest.xml        # 权限、Activity/Provider/Receiver、versionCode/versionName
├─ build.ps1                  # 7 步手工构建：aapt2 → javac → d8 → 打包 → zipalign → 签名 → 校验
├─ build/add_dex.py           # 把 classes.dex 写入 aapt2 生成的 APK
├─ keystore/zhaoju.jks        # 自签名证书（被 gitignore，必须自行备份）
├─ res/                       # values(colors/styles/strings) + mipmap 图标 + drawable 占位图
├─ src/com/zhaoju/player/     # 全部 Java 源码（23 个文件）
├─ dev/make-icon.ps1          # 生成启动图标
├─ dev/publish-github.ps1     # 一键发布
├─ dev/ui.ps1                 # 真机 UI 自动化（uiautomator dump + 按文本 tap）
├─ dist/                      # 输出 APK（历史版本也在）
└─ out/                       # 构建中间产物（gitignore）
```

源码分层：

| 层 | 文件 | 职责 |
|---|---|---|
| UI | `MainActivity` `SearchActivity` `PlayerActivity` `AccountActivity` `SourcesActivity` | 首页/搜索/播放/我的/来源管理，全部程序化构建控件 |
| 主题组件 | `Ui.java` | `tv/button/chip/round/topBar/dp/toast`、颜色常量（ACCENT `#FB7299`） |
| 数据 | `Repository.java` `Zhaoju.java` `Maccms.java` `Models.java` | 统一数据入口、找剧AI 签名 API、MacCMS 适配、数据模型 |
| 网络 | `Http.java` `Net.java` | HttpURLConnection（gzip、Cookie、重定向）、线程池 + 主线程 Handler |
| 存储/缓存 | `Prefs.java` `ImageLoader.java` `CacheCleaner.java` | SharedPreferences、海报内存 LRU + 磁盘缓存、垃圾清理 |
| 播放/弹幕 | `DanmakuView.java` `Svg.java`（+ `PlayerActivity`） | 弹幕渲染轨道、SVG 验证码渲染 |
| 更新 | `UpdateChecker.java` `UpdateDownloader.java` `ApkProvider.java` `UpdateCleanupReceiver.java` | 检查/下载进度/安装/装完清理 |

---

## 4. 架构与数据流

```
Activity ──> Repository ──> Zhaoju(找剧AI) / Maccms(采集站) ──> Http ──> Net(线程池)
   │              │                                              │
   │              └──> Models(Movie/Episode/LineOption/Source…)   └──> JSON → UI 主线程
   ├──> Prefs(SharedPreferences：来源/Cookie/用户/线路/搜索历史/倍速/观看历史/弹幕设置)
   ├──> ImageLoader(内存 LRU + cacheDir/img 磁盘缓存) ──> CacheCleaner(清理)
   ├──> Ui.*(程序化控件)
   └──> UpdateChecker ──> UpdateDownloader ──> ApkProvider ──> 系统安装器
                                  └──> UpdateCleanupReceiver(MY_PACKAGE_REPLACED 删包)
```

- `Zhaoju.java`：所有 `/v1/...` 接口都走 `raw()` → `Http.request()`，附带 HMAC 签名头（`extHeaders()`）与匿名会话（`ensureAnonymous()` → `/v1/users/anonymous`），Cookie 由 `Prefs` 按域名持久化。
- 主要接口：`/v1/feed/home`、`/v1/browse/catalog`、`/v1/suggest`、`/v1/catalog/{id}`、`/v1/catalog/{id}/episodes`、`/v1/playback/resolve/{token}`、`/v1/playback/resolve-line`、`/v1/danmuku/episodes/{id}/source`、`/v1/users/me`、`/v1/users/password/login`、`/v1/users/password/register`、`/v1/users/captcha`、`/v1/users/logout`。`danmakuSend()` 有接口封装但未接 UI（弹幕目前仅显示）。
- 播放器：`MediaPlayer + TextureView`，点卡片直接进 `PlayerActivity` 并自行拉详情/续播；旋转横竖屏因 `configChanges` 不重建 Activity。
- 更新链路：`releases/latest` 比对 `tag_name` 与本地 `versionName` → 弹窗 → App 内 `HttpURLConnection` 流式下载（进度对话框）→ `content://com.zhaoju.player.apk/...` 交给系统安装器 → 覆盖安装广播删包。主 URL 失败自动回退 `api.github.com` 的 asset 端点，仍失败才给「用浏览器下载」。

---

## 5. 想改 X，看哪里

| 需求 | 入口 |
|---|---|
| 首页频道、卡片流、底部导航 | `MainActivity.java`（`load()`、`updateChrome()`） |
| 播放手势、全屏、倍速、选集抽屉、旋转 | `PlayerActivity.java`；旋转相关在 `onSurfaceTextureAvailable` / `onSurfaceTextureDestroyed` / `needSurfaceRebind` |
| 弹幕渲染/设置项 | `DanmakuView.java`；设置在 `Prefs.get/setDanmaku*` 与 `PlayerActivity` |
| 账号头部、观看历史卡片、检查更新/清理缓存行 | `AccountActivity.java`：`buildLoggedIn()`、`buildHistorySection()`、`buildHistoryCard()`、`addActionRow()`、`confirmClearCache()` |
| 缓存统计与清理范围 | `CacheCleaner.java`（`targets()` / `isJunk()` / `size()` / `clear()`）+ `ImageLoader.clearMemoryCache()` |
| 更新检查/下载/安装/删包 | `UpdateChecker.java`、`UpdateDownloader.java`、`ApkProvider.java`、`UpdateCleanupReceiver.java` |
| 接口、签名头、Cookie | `Zhaoju.java` / `Http.java` / `Prefs.java` |
| 主题色、字号、圆角、控件 | `Ui.java` + `res/values/` |
| 图标 | 改 `dev/make-icon.ps1` 后运行，输出 `res/mipmap-xxxhdpi/ic_launcher.png`（256×256，粉底白「找」，微软雅黑 Bold 自适应） |
| 发版 | `dev/publish-github.ps1` |

> **旋转黑屏的修复别回退**：`onSurfaceTextureDestroyed()` 只标记 `needSurfaceRebind = true`，**不能**再 `mp.reset()` / 设 `pendingUrl`；新 surface 到达时 `mp.setSurface(surface)` 热重绑即可，否则每次旋转都会重新缓冲。

---

## 6. 版本与发布流程

1. 改 `AndroidManifest.xml` 的 `android:versionCode`（+1）与 `android:versionName`。
2. （可选）先本地 `build.ps1` + `adb install -r` 自测。
3. 一键发布：

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File dev/publish-github.ps1 -Version 0.1.7
```

脚本顺序：从 GCM 读 token（`git credential fill`，不落盘）→ 用 `/user` 得到 owner 并回写 `UpdateChecker.java` 的 `GITHUB_OWNER/GITHUB_REPO`（无 BOM 写入）→ 调 `build.ps1` 重建 APK → `git add -A` + commit + `vX.Y.Z` tag + push → 重试查找/创建 Release（name `<tag> zhaozhaokan`）→ 删同名 asset 后上传 `zhaozhaokan-vX.Y.Z.apk`。

- 凭证要求：GitHub token scopes `repo, workflow`（本机 GCM 里已有，登录名 `andsolate77`）。
- **签名证书必须不变**，否则旧版无法覆盖升级。
- 脚本会 `git add -A`，所以发布前确认工作树里没有不想提交的东西。
- 发布后 App 内检查更新自动提示新版本。
- 若 `github.com` 的 git 端点连不上（本次会话遇到过 `Connection was reset`，但 `api.github.com` / `uploads.github.com` 正常），可以：检查网络/代理后重试 `git push`；或用 GitHub Git Data API（blobs → trees → commits → PATCH refs/heads/main）同步提交；发布脚本本身不依赖 git 端点，Release/asset 仍能正常创建。

---

## 7. 常见坑（都是实际踩过的）

- **PowerShell 5.1 按 GBK 读 `.ps1`**：脚本中写中文会被误解码，吞掉引号导致 `The string is missing the terminator`。脚本保持纯 ASCII，中文用 `[char]0xXXXX` 拼接（见 `make-icon.ps1`），API 请求体用 `\uXXXX` 转义。
- **`Set-Content -Encoding UTF8` 会写 BOM**：javac 报 `illegal character: '\ufeff'`。用 `[System.IO.File]::WriteAllText($p, $s, (New-Object System.Text.UTF8Encoding($false)))`。
- **git 的 CRLF 警告**：在 `$ErrorActionPreference='Stop'` 下会被当成错误中断脚本；发布脚本用 `Continue`。文本文件经 git 提交后会是 LF，用 API 直接上传工作树文件可能是 CRLF，导致两端 blob sha 不同（内容等价）。
- **无 Gradle / AndroidX**：编译参数 `-source 8 -target 8`，classpath 只有 `android.jar`，`--min-api 26`。新增功能只能用平台 API 或自己实现（例如 `ApkProvider` 就是手写的 ContentProvider）。
- **包名 `com.zhaoju.player` 不改**（应用显示名才是「找找看」），否则覆盖升级失败。
- **UI 全程序化**：想改布局改 Java，不要去找 layout XML；`res/` 只有 values、图标、占位图。
- **uiautomator dump** 在视频持续绘制时常报 `could not get idle state`，暂停视频后再 dump；系统 Toast 抓不到，靠 `logcat -s ZJUpdate` / `ZJCache` 验证。
- **adb 调用前**设置 `$env:TEMP`/`$env:TMP` 为可写临时目录、`ANDROID_ADB_SERVER_PORT=5038`；`dev/ui.ps1` 已内置。
- **GitHub API 限流**：匿名 60 次/小时，带 token 5000；检查更新走 `releases/latest`，启动静默 + 手动各一次足够。

---

## 8. 调试 / 验证命令速查

```powershell
# 构建 + 安装 + 启动
powershell -NoProfile -ExecutionPolicy Bypass -File build.ps1
adb install -r dist\zhaozhaokan-v0.1.6.apk
adb shell am start -n com.zhaoju.player/.MainActivity

# 版本 / 权限 / 签名
adb shell dumpsys package com.zhaoju.player | findstr "versionName versionCode"
aapt dump badging dist\zhaozhaokan-v0.1.6.apk
apksigner verify --verbose dist\zhaozhaokan-v0.1.6.apk

# 日志（更新 / 缓存）
adb logcat -c
adb logcat -v brief -s ZJUpdate
adb logcat -v brief -s ZJCache
adb logcat -b crash -d | findstr zhaoju

# UI 自动化（dev/ui.ps1，先按新机器改 adb 路径、设备号、输出目录）
powershell -NoProfile -ExecutionPolicy Bypass -File dev\ui.ps1 -List
powershell -NoProfile -ExecutionPolicy Bypass -File dev\ui.ps1 -Match '^我的$'
powershell -NoProfile -ExecutionPolicy Bypass -File dev\ui.ps1 -Shot -ShotName home

# 缓存目录（App 私有）
adb shell ls -l /sdcard/Android/data/com.zhaoju.player/files/Download
```

---

## 9. 已知限制 / 后续可做

- **平板横屏双栏**目前保留旧实现（左视频 62% + 右面板），用户明确「先不管，回头再改」。
- **登录成功 / 退出登录 / 登录后发弹幕**、**添加自定义来源的输入保存**没做自动化验证：这台手机的输入法不接受 adb `input text` 注入；接口层已验证（错误账号 401）。`Zhaoju.danmakuSend()` 有封装但未接 UI。
- 弹幕目前**仅显示不发送**；设置项（区域/字号/透明度/速度/开关）本地记忆。
- 图标字体说明：B 站 App 图标字标是官方定制字体（不公开），项目用同体系的**微软雅黑 Bold** 绘制单字「找」；`make-icon.ps1` 里 `$fontName` 用码点拼接，可换成其他本机字体。
- 清理缓存只删 `cacheDir`、`externalCacheDir` 及 `externalFilesDir/Download` 下的 `.apk/.part/.tmp`，**不动** SharedPreferences（观看历史、登录、设置、来源）。
- 更新下载失败时才提供「用浏览器下载」兜底；正常路径全程在 App 内，不跳 Chrome。
