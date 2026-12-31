# 找找看（zhaozhaokan）v0.1.6

仿照 [zhaoju1.com](https://zhaoju1.com/)（找剧AI）资源、B 站风格 UI 实现的 Android 原生在线视频客户端。纯 Java + 原生控件，不依赖 AndroidX / Gradle。

> 初版，个人学习与自用测试。

仓库：<https://github.com/andsolate77/zhaozhaokan>　|　下载最新版：<https://github.com/andsolate77/zhaozhaokan/releases/latest>

## 功能（v0.1.6）

- **检查更新 / 应用内升级**：启动时静默检查、在「我的 → 检查更新」可手动检查；读取 GitHub Releases 最新 `tag_name` 与 `.apk` asset，与本地 `versionName` 比较，发现新版本弹窗显示更新说明。点「下载更新」后在 App 内直接下载并显示实时进度（百分比 + 已下载/总大小），支持取消；下载完成自动拉起系统安装界面，覆盖安装完成后自动删除下载的安装包。若 GitHub 主站下载失败，自动回退到 `api.github.com` 的 asset 端点；仍失败才提供「用浏览器下载」兜底。

- **我的页面**：观看历史改为**横向可左右滑动的卡片**（海报 + 片名 + 集数 + 观看进度），下方依次为「检查更新」与「清理缓存」。清理缓存显示当前占用，清理海报磁盘缓存、临时文件与更新包残留，并清空内存图片 LRU；**不删除观看历史、登录状态与设置**。
- **图标**：粉色圆角底 + 白色单字「找」，采用 B 站图标字标同款的现代黑体体系（微软雅黑 Bold），字号按画布自适应；由 `dev/make-icon.ps1` 生成。

- **首页**：找剧AI 推荐流（`feed/home`）+ 频道（推荐 / 电视剧 / 电影 / 动漫 / 综艺 / 短剧）三列海报卡片、加载更多。
- **搜索**：关键词搜索（`/v1/browse/catalog?q=`）、搜索历史、热门「推荐搜索」标签（点一下直接搜）、结果列表。
- **播放（点卡片直接进入，无详情页）**：原生 `MediaPlayer + TextureView`，支持 HLS(m3u8) / MP4；**B 站风格**（主题粉 `#FB7299`）。竖屏自上而下：**标题独占一行 → 16:9 视频 → 工具栏（进度条 + `−10s ⏮ ▶ ⏭ +10s`）→ 四块 tab（介绍 / 选集 / 视频源 / 倍速，直接显示内容、默认「介绍」，无需弹窗）**。介绍栏展示片名、年份/地区/语言/类型、剧情简介、来源与集数；选集栏为 4 列网格；倍速含 1.0 / 1.25 / 1.5 / 2.0 / **2.5 / 3.0** / 0.75 / 0.5x。手机横屏全屏时视频铺满，顶部标题栏与底部精简控制条 4 秒自动隐藏、点画面唤出，**点顶部「‹」返回竖屏而非退出播放页**；点「选集/倍速/换源」从右侧滑出抽屉显示详情。**平板（smallestWidth ≥ 600dp）横屏为双栏**：左侧视频（62%）+ 右侧面板（工具栏 + 介绍/选集/视频源/倍速）；点右侧「全屏」隐藏右栏、左栏视频铺满并出现底部「⤡ 缩小 · 显示侧栏」条，点它恢复双栏。**图标/手势**：播放/暂停为 Canvas 自绘白色三角/双竖线图标（无背景，避免 ⏸ 被渲染成彩色 emoji），全屏时下一集为 `▶|`，两键缩小且紧贴（B 站样式），全屏按钮为四角图标 `⛶`；弹幕开关为「弹」字，开启时粉色高亮、关闭时灰色（B 站效果），可调显示区域/字号/透明度。视频始终保持原始比例，横屏左右可留黑边（B 站样式），不拉伸变形；弹幕设置弹窗限宽 340dp。水平滑动视频 = 拖动进度条快进快退、**双击 = 进入/退出全屏**、**长按 = 临时 3 倍速**（松开恢复）、**全屏时左侧上下滑调亮度、右侧上下滑调音量**。
- **续播**：打开影片时播放页自行拉取详情（剧集/线路/简介），并自动恢复到**上次观看的那一集与进度**（本地观看历史）。
- **站内换源（线路）**：`GET /v1/playback/resolve/{episodeToken}` 返回 30+ 条 `line_options`（官方解析凭证 + 各资源站直连 m3u8）；播放页「线路 N」弹窗手动切换，记住上次成功的 provider；**解析失败或播放出错时自动切换到下一条线路**，逐条尝试直到成功。
- **弹幕（找剧AI源，仅显示不支持发送）**：读取官方弹幕 `manifest` 与分片 gzip JSON，按播放时间轴滚动渲染；「弹幕」按钮打开设置面板，可调 **显示区域 / 字体大小 / 透明度**，全部本地记忆。
- **账号**：密码登录（`POST /v1/users/password/login`）、**注册（图形验证码，SVG 渲染）**、退出登录（`POST /v1/users/logout`）、错误提示、Cookie（`ai_movie_session`）按域名持久化。登录/注册后可发送弹幕。
- **观看历史**：本地记录观看进度（片名/海报/集数/进度/时间），在「我的」账号页展示，可点条目直接进播放页、一键清空。选集网格**只把上次观看的那一集标红**（红字 + 红色描边；当前播放集为粉色选中框）并**自动滚动到它**；竖屏 tab 与横屏抽屉均生效。
- **换源（网站/数据源级，手动）**：首页顶部「源 · xxx ▾」切换来源；「管理来源」可添加/删除自定义来源：
  - **找剧AI 兼容引擎**：填同款 `/v1` 签名接口的镜像域名即可；
  - **MacCMS 采集接口**：填标准 `api.php/provide/vod/` JSON 接口。
  - 预置两个来源：
    1. **找剧AI**（`https://zhaoju1.com`，内置、不可删）
    2. **最大资源（MacCMS）** 示例（`https://api.zuidapi.com/api.php/provide/vod/`，返回直链 m3u8，可删）
  - MacCMS 源支持：首页最新资源（分页加载）、搜索、多线路/多集、直链 m3u8 播放（详情由播放页内部加载）；不带弹幕。

## 安装

- APK：`dist/zhaozhaokan-v0.1.6.apk`（minSdk 26 / Android 8.0+，targetSdk 34）。
- `adb install -r dist/zhaozhaokan-v0.1.6.apk`，或把 APK 传到手机点击安装（允许“安装未知来源应用”）。
- 自签名测试证书（`keystore/zhaoju.jks`，alias `zhaoju`，store/key 密码 `zhaoju123456`）；正式分发请替换成自己的签名。

## 真机验证记录（OnePlus PKG110 · Android 17 · 1080×2376）

已在真机安装并跑通：

- 首页推荐流、频道切换、海报异步加载、加载更多；
- 搜索页、热门「推荐搜索」标签点击搜索、结果列表 → 直接进播放页；
- 播放页「介绍」栏元信息/剧情简介、选集网格（找剧AI 8 集；MacCMS 1 集）；
- 播放：找剧AI 线路解析 → 官方凭证 `resolve-line` 起播（MediaPlayer 解码 H.264/AAC，进度持续前进）；直连 m3u8 换线播放；MacCMS 直链 m3u8 起播（1088×1920 竖屏视频）；
- 控制条：±10s 快进快退、进度拖动、暂停/继续（`dumpsys media.player` 验证 state(6)/paused(1) ↔ state(5)/paused(0)）、倍速 1.0x→1.25x 且换集/换线后保持、选集（第1集→第2集，标题/时长/线路数更新）、下一集；
- 线路弹窗 32 条、切换「极速资源」直连后重新起播，再开弹窗显示「● 极速资源」（provider 记忆生效）；
- 弹幕：加载并滚动显示（第1集 ~1.7 万条分片）、开关关闭/开启（按钮变色 + 弹幕消失/恢复）；
- 未登录发送弹幕 → 提示并跳转「我的账号」登录页；登录页空提交校验「请输入账号」；
- 手动切换来源（找剧AI ↔ 最大资源 MacCMS）后首页、播放全链路可用；来源管理页展示/切换/删除/添加表单；
- 应用内升级全链路：检查更新 → 下载进度（百分比 + 已下载/总大小）→ 自动拉起系统安装界面 → 覆盖安装 → 自动删除安装包 → 再次检查显示「已是最新版本」；
- 「我的」页：横向可滑动的观看历史卡片、检查更新 / 清理缓存入口；清理缓存实测释放 11.5 MB（缓存占用变为 0 B），观看历史与登录状态保留；
- 启动图标：粉色底白色单字「找」；
- 全程无 FATAL / crash 日志。

**未能在真机自动验证的部分（实现完成，需你手动确认）**：

- **登录成功 / 退出登录 / 登录后发送弹幕**：需要有账号凭据；且这台手机的系统输入法不接受 adb 的 `input text` 注入（自动化打字写不进去），因此只完成了接口层验证（错误账号返回 401 `Account or password is invalid.`，App 登录页错误链路与表单校验正常）。
- **添加自定义来源的输入保存**：表单与逻辑已实现，但同上无法自动键入文字；预置的 MacCMS 示例源（最大资源）已经端到端验证了 MacCMS 适配器。

## 工程结构

```
zhaozhaokan/
├─ AndroidManifest.xml
├─ build.ps1                 # 无 Gradle 构建脚本（aapt2/javac/d8/zipalign/apksigner）
├─ build/add_dex.py          # 把 classes.dex 打进 aapt2 生成的 APK
├─ keystore/zhaoju.jks       # 自签名测试证书
├─ res/                      # values(colors/styles/strings) + 图标 + 占位图
├─ src/com/zhaoju/player/
│  ├─ MainActivity.java      # 首页（顶部品牌/源切换/频道 chips/三列卡片流/底部导航）
│  ├─ SearchActivity.java    # 搜索（历史、推荐搜索、结果列表）
│  ├─ PlayerActivity.java    # 播放器（自行加载详情/续播、四块 tab、竖屏/全屏、抽屉、自动换线、弹幕、手势）
│  ├─ DanmakuView.java       # 弹幕渲染（轨道、滚动/固定、追帧、seek）
│  ├─ AccountActivity.java   # 我的账号（登录/退出、横向观看历史、检查更新/清理缓存）
│  ├─ SourcesActivity.java   # 视频来源管理（切换/添加/删除）
│  ├─ Zhaoju.java            # 找剧AI 签名 API 客户端（HMAC 头、Cookie、接口方法）
│  ├─ Maccms.java            # MacCMS 采集接口适配器
│  ├─ Repository.java        # 统一数据入口（按来源类型分发）
│  ├─ Models.java            # Movie/Episode/LineOption/Source/DetailData/弹幕项
│  ├─ Http.java / Net.java   # HttpURLConnection(gzip) / 线程池+主线程 Handler
│  ├─ ImageLoader.java       # 海报异步加载（内存 LRU + 磁盘缓存）
│  ├─ CacheCleaner.java      # 缓存统计与清理（海报缓存/临时文件/更新包残留）
│  ├─ UpdateChecker.java     # GitHub Releases 检查更新
│  ├─ UpdateDownloader.java  # App 内下载（进度/安装/清理）
│  ├─ ApkProvider.java       # 供系统安装器读取私有目录 APK
│  ├─ UpdateCleanupReceiver.java # 安装完成后删除安装包
│  ├─ Prefs.java             # SharedPreferences（来源/Cookie/用户/线路偏好/搜索历史/倍速）
│  └─ Ui.java                # 深色主题程序化 UI 小工具
├─ dev/ui.ps1                # 真机 UI 自动化辅助（uiautomator dump + tap by text）
├─ dev/make-icon.ps1         # 生成启动图标
├─ dev/publish-github.ps1    # 一键发布（构建/提交/tag/Release/上传 APK）
└─ out/ , dist/              # 构建中间产物与输出 APK
```

## 构建

发布新版本（源码 + tag + Release + APK asset 一并上传 GitHub，凭证从 Git Credential Manager 运行时读取，脚本不保存 token）：

```powershell
powershell -ExecutionPolicy Bypass -File dev/publish-github.ps1 -Version 0.1.7
```

先把 `AndroidManifest.xml` 的 `android:versionName` / `versionCode` 改成新版本，脚本会重建 APK、提交、打 `vX.Y.Z` tag、创建 Release 并上传 `zhaozhaokan-vX.Y.Z.apk`；App 内的检查更新会自动提示升级。注意保持 `keystore/` 里的签名证书不变，否则旧版本无法覆盖升级。

依赖（本机放在 `E:\ds\work\toolchain`，如换机器请改 `build.ps1` 顶部路径）：

- JDK 17（`jdk/`）
- Android SDK：`platforms/android-35/android.jar`、`build-tools/35.0.0/`（aapt2、d8、zipalign、apksigner）、`platform-tools/adb`
- Python 3（打包 `classes.dex` 用）

```powershell
powershell -ExecutionPolicy Bypass -File build.ps1
# 流程: aapt2 compile -> aapt2 link -> javac(-source/-target 8) -> d8 -> 写入 classes.dex -> zipalign -> apksigner(v2/v3) -> 输出 dist/zhaozhaokan-v<versionName>.apk
```

说明：编译时未用 `android.jar` 作 bootclasspath（javac 8 需要 JDK 的 `LambdaMetafactory`），而是用 JDK 自身类库 + `android.jar` 作 classpath；运行时只用到 Android API 26+ 与 java.* 标准库。

## 找剧AI 接口说明（来自站点公开前端 bundle）

- **签名头**：`x-ai-movie-client-name / -client-version / -build-version / -protocol-version`，`x-ai-movie-timestamp`、`x-ai-movie-nonce`（16 字节随机 hex）、`x-ai-movie-signature = HMAC-SHA256(secret, "METHOD\npath?query\ntimestamp\nnonce")`，以及 `X-AI-Movie-Site-Host: <host>`、`Origin/Referer`。secret 取自前端 bundle（见 `Zhaoju.java` 常量）。
- **会话**：`POST /v1/users/anonymous {anonymous_id}` → `Set-Cookie: ai_movie_session=...`（有效期约 1 年）。后续请求携带该 Cookie。
- **使用的端点**：
  - `GET /v1/users/me`
  - `POST /v1/users/password/login {account, password}` / `POST /v1/users/logout`
  - `GET /v1/feed/home?scope=public&mode=preview&sections=6&cards=12`
  - `GET /v1/browse/catalog?q=&kind=&sort=heat_desc&limit=&page=&offset=`
  - `GET /v1/suggest?q=&mode=home&scope=public&limit=12`（空查询热门建议）/ `...&mode=thread&limit=10`（关键词）
  - `GET /v1/catalog/{variantId}?episodes=window&episode_limit=1`
  - `GET /v1/catalog/{variantId}/episodes?offset=0&limit=100`
  - `GET /v1/playback/resolve/{episodeToken}?view=compact` → `line_options[]`（含 `id/provider_id/play_from/source_vod_id/label/url/url_kind/selected...`）
  - `POST /v1/playback/resolve-line?view=compact {ticket}` → `line.url`（`url_kind=mp4/m3u8`）
  - `GET /v1/danmuku/episodes/{episodeId}/source` → `manifestUrl`（`status=ready`）
  - `POST /v1/danmuku/episodes/{episodeId}/items`（需登录）：`{protocol:"aimovie.danmu-create.v1", variantId, episodeToken, episodeTitle, durationMs, content, timeMs, sourceMode, color, fontSize, clientItemId}`
- **弹幕格式**：manifest `segments[].url` 指向 `.json.gz`，解压后 `items: [[timeMs, mode, color, fontSize, content, id], ...]`；mode 1 滚动、4 底部、5 顶部。
- 说明：签名 secret / build-version / 接口字段属于站点前端实现，若站点更新可能失效，需要对照新前端 bundle 调整。

## 已知限制（后续可完善）

- 未内置二维码登录（已支持账号密码登录 + 图形验证码注册）。
- 未做观看进度持久化（仅换线/后台返回时的会话内续播）、收藏/历史同步、离线缓存、投屏、手动清晰度切换（目前看线路自带的清晰度标签）。
- 弹幕仅找剧AI源支持，MacCMS 源无弹幕；仅显示（不支持发送）；热门剧集弹幕很密时可能有重叠。
- 搜索只加载第一页（找剧引擎的 browse 结果）；未做搜索联想下拉与 AI 全网搜。
- MacCMS 只支持返回直链 m3u8/mp4 的采集源；`/share/...` 分享页型资源（如非凡资源）暂不能直接播。
- 浏览页锁定竖屏、播放器横屏；平板/折叠屏未适配。

## 后续路线

1. 账号：二维码登录、账号资料/额度。
2. 播放：续播记录、收藏/历史、清晰度/音轨、字幕、弹幕样式与屏蔽词。
3. 搜索：分页、联想词、AI 全网搜。
4. 来源：MacCMS 分类筛选、分享页解析、来源测速/健康检查/排序。
5. 工程：迁移 Gradle 工程、自适应图标、主题切换、单元测试与 CI。
