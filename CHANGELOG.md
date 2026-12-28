# 更新日志

> 酷狗概念版 5.3.4 / versionCode 11640 · 模块 `com.kugou.lite.DeepSeek`

## v1.20.0 — 2026-12-28

- **冷启动优化：初始化分相（同步 + 后台延迟）**
  - `MainHook.onPackageLoaded` 不再同步装全部功能：只留启动链必需的 6 项 ——
    `SignatureBypass` / `AdBlock` / `VipAutoClaim` / `SpeedUp` / `GuideKill` / `GlassBar`（+ 新增的 `DexKitPreload` 探针）
  - 其余 18 项（DownloadDecrypt / AiUnlock / MineDynamicTab / SettingsTrim / MineTrim / NoFreeEntry / NoSecondFloor / NoFreeListenTab / NoFloatingPlus / NoCards / SearchBannerTrim / WxShareBridge / ShareTrim / EqUnlock / VipPageTrim / NoUpdate / Id3TagWriter / GlobalGlass）移进新文件 `DeferredInit.java`：
    - hook `Application.onCreate`（PROTECTIVE）当「应用主路径已开始」信号；
    - 后台线程 `kgmod-deferred-init`（NORM-1，daemon）等信号（最多 1.5s 超时兜底）后逐个 install；
    - 每项打 `deferred <name> installed in N ms`（≥3ms 才打），同步相位也记耗时（≥5ms 才打）→ 一眼看出哪个拖慢启动
  - `Application.onCreate` hook 不到也有超时兜底，不影响既有行为
- **接入统一 DexKit 预加载（新文件 `DexKitPreload.java`，新开关 `dexkitpreload`，默认开）**
  - 依赖 `org.luckypray:dexkit:2.0.6`（aar 带 libdexkit.so；abiFilters 只留 arm64-v8a / armeabi-v7a）
  - `MainHook` 同步相位只挂 `Activity.onResume` 探针（轻量，不碰 DexKit）：
    - 缓存有效（`files/litemod_dexkit_cache.conf` 的 `host=11640` + `module=1.20.0` 都对上）→ 直接跳过，不弹窗不跑 DexKit
    - 无效（首次启动 / 宿主或模块版本变了）→ 弹「DexKit 预加载」进度弹窗（纯代码搭的 Dialog：标题 + 进度条 + 当前步骤），后台线程 `kgmod-dexkit-preload` 跑统一匹配表：

      | key | DexKit matcher（字符串特征） | 命中类 |
      |---|---|---|
      | `splash` | `usingStrings("start MediaActivity ....")` | `com.kugou.android.app.splash.SplashActivity` |
      | `media` | `usingStrings("handlePlayTimingColdStart openPlayerPage: ")` | `com.kugou.android.app.MediaActivity` |
      | `setting.fragment` | `usingStrings("CATEGORY_KEY_9")` | `com.kugou.android.setting.activity.SettingFragment` |

    - 每项推进一次进度（10% → 95%）→ 写缓存（host / module / status / 每项类名）→ 弹「匹配完成，正在重启酷狗…」→ 0.7s 后 `startActivity(launcher)` + `killProcess(myPid)` **重启宿主**
    - 失败 → 写 `status=fail` 缓存（同版本不再重复弹窗），2.6s 后关弹窗，不影响既有功能
  - native 加载顺序：`System.loadLibrary("dexkit")` → 模块 `nativeLibraryDir/libdexkit.so` → 从模块 APK 解压 `lib/<abi>/libdexkit.so` 到宿主 `files/litemod_dexkit/` 再 `System.load`
  - 统一读取入口 `DexKitPreload.cls(key, fallback)`：`SplashActivity`（SpeedUp）/ `MediaActivity`（GuideKill）/ `SettingFragment`（SettingsTrim、SettingsEntry）三处 `Class.forName` 改走它 —— 缓存命中用匹配值，没命中退回硬编码默认值（首次启动照样能跑）
  - 设置页「系统 · 分享」组末位新增开关：`dexkitpreload`「DexKit 预加载（首次匹配后自动重启）」
  - versionCode 55

## v1.19.0 — 2026-12-27

- **全局液态玻璃风格**（新开关 `globalglass`「全局液态玻璃风格」，默认开；设置页「液态玻璃」分组）
  - 新增 `GlobalGlass.java`：把 v1.18.5 设置页那套「渐变光斑底图 + LiquidGlass」铺到整个酷狗概念版
    - ① 全局玻璃底图：内容根 `MainContainerLayout` 最底层（index 0）插 `GlassBackdrop`，并把整屏实色 / 图片背景的页面根清成透明（`music_top_bg_view` 0x7f0a2127 / `music_top_bg_view_for_yueku` 0x7f0a2128 / `music_content_layout` 0x7f0a2111 + 覆盖 ≥90% 宽 × ≥45% 高的带背景视图），全站透出玻璃渐变底图；宿主 `updateSkin()` 重设的背景每轮（4s）重清
    - ② `HnVisualEffectLayout` 通用玻璃化：hook `onLayout`，宿主自己的每个毛玻璃容器（发现页搜索框 `kg_music_search_button_glass_layout`、听歌识曲 `kg_music_hunter_button_glass_layout`、播放页顶栏按钮、二楼返回条…）在 index 0 插 `LiquidGlass`（圆角 = min(45dp, 短边/2)；底栏 `fm1` 跳过，归 FloatingTabBar 管）
    - ③ 面板玻璃：hook `AdditionalLayout` 四个 setter（`setPlayingBarRoot` 迷你播放条 / `setQueuePanelRoot` 播放队列 / `setSharePlayingBarRoot` 分享条 / `setKtvMiniBarRoot` KTV 条），proceed 后给面板套 `LiquidGlass`（条状=胶囊圆角，大面板=只圆上两角，全屏面板=直角）；采样源优先用内容根（浮层上看得到真实页面内容）
    - ④ 我的页顶栏（`common_mine_title_layout` 0x7f0a07ca）单独套整条玻璃（不是 HnVisualEffectLayout）
    - ⑤ 底栏胶囊玻璃仍走 FloatingTabBar（v1.18.3），不动；`GlassBar` 驱动改成两个开关任一开启就装，tick 里同时驱动 FloatingTabBar 与 GlobalGlass
  - `GlassBackdrop` 加深色模式配色（深蓝黑渐变 + 低饱和光斑），设置页玻璃底图跟着适配
  - 玻璃参数沿用底栏同源的一套：8dp 折射带 / -14dp 折射 / 8dp 模糊 / 0.35 色散 / 0.12 对比 / 0.10 白点 / 1.15 彩度 / 16ms 重录节流；浅色 tint 0.10、深色 0.22
  - 关掉开关 → `GlobalGlass.restore()` 移除底图与所有玻璃、还原被清掉的背景
  - 日志仍落 `/storage/emulated/0/Download/KuGouGlass.log`
  - versionCode 54

## v1.18.6 — 2026-12-27

- **过签（SignatureBypass）加开关**
  - `ModConfig.KEY_SIGNATURE = "sigbypass"`，`FEATURES` 首位加一行：
    「过签（签名伪装 + 校验绕过）」/「签名伪装 + DetectUtils / cmic / libj 校验兜底」
  - `MainHook`：`install("SignatureBypass", cl, ModConfig.KEY_SIGNATURE, ...)`（原来 key=null 常开）
  - 设置页分组：放进「系统 · 分享」组首位
  - 默认仍是开（`litemod_switches.conf` 里没写该 key → `isEnabled` 返回 true），关掉即不装过签
  - 设置页入口本身仍常显（挂在 `SettingsTrim` 的 hook 里，不受 `settingstrim` 开关影响）
  - versionCode 53

## v1.18.5 — 2026-12-27

- **功能开关页面液态玻璃**
  - 新增 `GlassBackdrop.java`：页面底图（浅色斜向渐变 + 4 团柔光斑：蓝/紫/青/暖橙），给玻璃当折射源
  - 「酷狗概念版高级功能」全屏页面（`SettingsEntry.showPage`）改造：
    - 页面根改成 `FrameLayout page`（tag `LiteModSettingsPage`）= `GlassBackdrop` 背景层 + 原 `LinearLayout` 前景层
    - 分类卡片：`LiquidGlass`（圆角 16dp）包住原来的卡片内容（玻璃 = 卡片本身，内容当子视图）
    - 顶部标题栏 / 底部「保存 · 保存并重启酷狗」：各套一条直角 `LiquidGlass`（高 52dp / 68dp）
    - 玻璃参数沿用底栏那套：8dp 折射带 / -14dp 折射 / 4dp 模糊 / 0.35 色散 / 0.12 对比 / 0.10 白点 / 1.15 彩度 / 0.12 白染 / 16ms 重录节流
    - 所有玻璃层都设了 `0xCCFFFFFF` 兜底底板：玻璃没起来（Android 13 以下 / shader 失败）时页面仍可读
    - 跟 `liquidglass` 开关走：关掉 → 完全回到 v1.18.4 的白底卡片样式（不建 GlassBackdrop、不包 LiquidGlass）
  - 新增 `SettingsEntry.newGlass()`：拼 `GlassConfig.Overrides` + `LiquidGlass.init(backdrop)` 的工厂方法
  - versionCode 52

## v1.18.4 — 2026-12-27

- **设置页排版重做（功能分类卡片）**
  - 23 项开关从平铺一行文字改成 **5 个分类 + 白底圆角卡片**：
    「会员 · 音效」「下载」「界面净化」「底栏」「系统 · 分享」；未分组的 key 自动落「其他」
  - 每行改成两行式：**主标题 + 灰色小字说明**（`ModConfig.FEATURES` 加第三列 desc）
  - 卡片：圆角 16dp、白底、1dp elevation、行间分隔线（左右缩进 18dp）；列表底色 `#F4F6F8`，
    分类标题 13sp 灰粗体；开关仍酷狗蓝
  - 顶部提示改「共 N 项 · 关闭后重启酷狗生效」；标题栏 / 底部「保存 / 保存并重启酷狗」保持不变
  - versionCode 51

## v1.18.3 — 2026-12-27

- **新增：液态玻璃悬浮底栏（与 KuGouLitePlus-bldf1 v1.3.14 同款）**
  - 移植 bldf1 版 `glass/` 包（GlassConfig / GlassShader / GlassTarget / LiquidGlass / LiquidGlassImpl）与
    `FloatingTabBar.kt`（含 5.3.4 的 `applyTo534`：fm2 底板左右内缩 16dp、62dp 半高胶囊 outline（顶对齐）、
    隐藏 fm1/fm3 实心底、LiquidGlass 挂 fm2（MATCH_PARENT×62dp，录 MainContainerLayout）、
    显隐目标 fx4、atl/fly 抬到 6dp+1 防被胶囊挡）
  - 新增 `GlassBar.java` 最小驱动：hook `Activity.onResume` 取当前 Activity，主线程 Handler 每 500ms
    `FloatingTabBar.ensure(activity, decor)` / 已改造后每 4s `verify()` / 关开关 `restore()`
  - 新增两个开关（ModConfig.FEATURES 末尾）：
    - `floatingbar`「液态玻璃悬浮底栏（胶囊）」
    - `liquidglass`「悬浮底栏：液态玻璃（关=实色圆角兜底）」
  - 新增 `GlassLog.java`：日志落 `/storage/emulated/0/Download/KuGouGlass.log`（同时进 Xposed 日志）
  - 构建升级：AGP 8.7.3→9.4.1、Gradle 8.9→9.8.2、compileSdk 35→37（Kotlin 由 AGP 内置，无需 kotlin 插件）；
    root/settings 的 .kts 改回 groovy（.kts 在离线环境解析 classpath 失败）
  - versionCode 50

## v1.18.2 — 2026-12-24

- **修复**：换一台设备（同为 5.3.4 / HKP / 同版本模块）装好后「3D丽音Plus」在蝰蛇音效官方列表里**根本不出现**
  - 根因：列表构造 `com.kugou.android.app.eq.utils.EQFunctionUtil.B()Ljava/util/List;` 里，`h0 == -16`（A18 3D丽音Plus）要过两道闸才被 `add` 进返回列表：
    `SimpleConfigHandler$Companion.isShow3DLiyinPlus()Z` **&&** `com.kugou.android.app.eq.i.a()Z`
  - `isShow3DLiyinPlus()` 读 AB 配置 `TME3Dliyinplusshiyong` 的 `is_show_first`（`SimpleConfigHandler.a("is_show_first", 0)`，默认 0）；AB 没命中的设备返回 false → 列表里直接滤掉 3D丽音Plus，点什么都没有（原有 EqUnlock 只 hook 了 `eq.i.a()`，管的是「设备支持」那一道）
  - 新增 hook：`com.kugou.android.tmeab.SimpleConfigHandler$Companion.isShow3DLiyinPlus()Z` → 恒 `true`（只影响 3D丽音Plus 的显示判断，不影响其它音效）
  - EqUnlock hook 数 5 → 6，日志 `equnlock install done: hooks=6`
- versionCode 49

## v1.18.1 — 2026-12-24

- **返回按钮改酷狗同款**：`←` 文字换成宿主设置页的返回图标（`com.kugou.common.R$drawable.comm_titlebar_back_selector` → `res/m/fy.xml` → `kg_common_title_back` 60x60 webp，`ImageView` + `scaleType=center` + 黑色 tint `#222222` + `selectableItemBackgroundBorderless` 水波纹；反射 `R$drawable` 字段取 id，取不到退回文字 `←`）
- **入口改名**：设置页入口标题、页面标题、Dialog 兜底标题统一改为「**酷狗概念版高级功能**」
- versionCode 48

## v1.18.0 — 2026-12-24

- **设置页开关改成全屏页面**（原来点入口弹的是 65% 高的 AlertDialog 悬浮窗，不好看）
  - `SettingsEntry.showPage(Activity)`：直接替换设置页 Activity 的 `android.R.id.content` 子 View，做成一整页——
    顶部标题栏（`←` 返回 + 标题「酷狗概念版模块」+ 右侧「保存」）、中间 21 行「功能名 + Switch」列表（酷狗蓝 `#14AAF5`）、底部「保存 / 保存并重启酷狗」两个按钮
  - 页面根 View 设 `focusableInTouchMode` + `OnKeyListener` 拦 `KEYCODE_BACK` → 恢复原设置页内容；`←` 按钮同一逻辑
  - 沉浸式状态栏下自动补 `status_bar_height` 顶部 padding；重复点击入口不会叠第二层（按 tag 判重）
  - 原 AlertDialog 保留为 `showDialogFallback`（拿不到 Activity/content 时兜底）
  - 未新增 Activity（模块的 Activity 不在宿主 Manifest 里，不能 startActivity）
- versionCode 47

## v1.17.4 — 2026-12-24

- **入口位置**：插到设置页「隐私设置」条目（key=`PRIVACY_SETTING`，t.xml 0x7f100eef）下面
  - `findInTree(screen, "PRIVACY_SETTING")` 递归找所在 PreferenceCategory 和下标 → 加到该 category 后手动 `List.add(idx+1, pref)` → `D()` 刷新
- **开关 Dialog 重做**：白底 + 酷狗蓝 Switch 胶囊开关（`Theme_DeviceDefault_Light_Dialog_Alert` + 自定义 ScrollView：21 行「功能名 + Switch」，蓝 `#14AAF5` / 灰轨，行间分隔线），不再用 MultiChoice
- versionCode 45

## v1.17.3 — 2026-12-24

- **修复**：开关 Dialog 进去是空的（只有标题/提示/按钮，21 项列表没显示）——`AlertDialog.Builder` 上同时 `setMessage` + `setMultiChoiceItems` 时，message 把多选列表挤掉
  - 去掉 `setMessage`，提示语并进标题：「酷狗概念版模块 · 功能开关（勾选=启用，重启生效）」
- **入口置顶**：`y0` 的 `binarySearch` 受 `Preference.compareTo` 的「order==MAX 时改按 title 排」分支影响，插位不可控（实测落底部）→ add 完之后从 PreferenceScreen 的 List 字段里 `remove` 再 `add(0, pref)`，再 `D()`（notifyChanged）刷新
- `ModConfig` 加 `attach(xposed)`，`config: loaded/saved/disabled x/21` 日志进 HKP 日志（原来只 Log.i 看不到）
- versionCode 44

## v1.17.2 — 2026-12-24

- **修复**：设置页入口仍不出现。v1.17.1 实机 HKP 日志（10:00:41 / 10:02:13）显示 `settingstrim removed=14 screenNow=9` 正常，但 `SettingsEntry.ensureFor` 一条 `entry:` 日志都没有 → 说明卡在入口的静默 return（`CLS_SETTING.equals(activity.getClass().getName())`）
  - 改成 `Class.forName(CLS_SETTING).isInstance(activity)`（接受 SettingFragment 子类），并加一次性诊断日志 `entry: call cls=<类名> isCtx=<bool> isSetting=<bool>`
  - **入口改到设置页最顶部**：`Preference.m0(int)` = `setOrder`（写字段 g，`o()` 读 g，`compareTo` 按 g 排）→ 设为 `Integer.MIN_VALUE` 再 `y0` 入列（`PreferenceGroup.z0` 内部 `Collections.binarySearch` 按 order 找插入点，MIN 值落在第 1 行）
- versionCode 43

## v1.17.1 — 2026-12-24

- **修复**：设置页「酷狗概念版模块」入口实机不出现（HKP 日志：`settings entry install done: hooks=2` 但整个 onCreate/onStart 期间没有一条 entry 日志）
  - 根因方向：SettingsEntry 自己另 hook 了 `SettingFragment.onCreate` / `PreferenceFragment.onStart`，与 SettingsTrim 的 hook 撞同一方法；HKP 上两次 hook 注册都返回成功但回调没有进（SettingsTrim 的 trim 有触发 → 它的 hook 有效）
  - 改法：SettingsEntry 不再自己 hook；`SettingsTrim.install(xposed, cl, trimEnabled)` 统一装 hook，`onCreate` / `onStart` after 里先 trim（开关控制）再 `SettingsEntry.ensureFor(this)`（始终执行）
  - `MainHook`：SettingsTrim 常装（`trimEnabled = ModConfig.isEnabled("settingstrim")`，关掉只是不精简，入口照样在）
  - SettingsEntry 加诊断日志：`entry: screen null` / `entry: already present` / `entry: added=… screenNow=…`
- versionCode 42

## v1.17.0 — 2026-12-24

- **新增**：设置页增加「酷狗概念版模块」入口 + 全部功能开关
  - 新 `SettingsEntry.java`：hook `SettingFragment.onCreate` / `PreferenceFragment.onStart` after，反射往 PreferenceScreen 末尾加一条宿主 `Preference`
    （`r0` 标题 / `p0` 摘要 / `l0` 点击监听 / `PreferenceGroup.y0` 入列；key = `KG_LITE_MOD_SETTINGS`，重复进入幂等不重复加）
  - 点击弹 MultiChoice `AlertDialog`：21 个功能逐项勾选；`保存` / `保存并重启酷狗`（`Process.killProcess(myPid())`）/ `取消`
  - 新 `ModConfig.java`：开关落到宿主进程私有 `files/litemod_switches.conf`（`key=true|false`，一行一个）；
    `onPackageLoaded` 阶段按 uid 推路径直接读（无需 Context），文件不存在 = 全部开启（与 1.16.0 行为一致）
  - `MainHook`：除 `SignatureBypass`（过签，常开）和 `SettingsEntry`（入口，常显）外，21 个功能均按开关决定是否 `install`，关闭的记一行 log 跳过
  - 开关修改后需强停/重启酷狗生效（「保存并重启酷狗」按钮一键完成）
- versionCode 41

## v1.16.0 — 2026-12-22

- **修复**：《黄梅戏》那次下载 v1.15.0 的 `b.n0` / `i.L1` 都没触发（走的是 native 引擎自己搬 temp→target），`.lrc` 又留在 app 目录
  - 改为不依赖移动回调：`job.i.r()` 返回的目标路径记进 `PENDING_TARGETS`；`p$g.b` 写完 temp `.lrc` 后按 json 的 `TITLE` 匹配目标路径
  - 起后台线程等目标文件出现（最多 60s）→ 搬 `.lrc` + 嵌 `LYRICS`（`moveLrc`），成功即从队列移除
  - `b.n0` / `i.L1` 两个 hook 保留做兜底（幂等）
- versionCode 40

## v1.15.0 — 2026-12-22

- **修复**：异步移动分支下 `.lrc` 留在 app 目录（`.kgtempd.lrc`）——`b.n0` 返回 false 走异步移动时不经过 n0 成功分支
  - 新增 hook `job.i.L1(String)V`（设置 target path，异步移动/转码分支也会调）：
    `getThisObject()` 取 job → `D0()` 取 temp 路径 → 若 temp 旁有 `.lrc`，后台等目标文件就位后搬 `.lrc` + 嵌标签
  - `b.n0` 同步移动分支保持原样，两路都覆盖
- versionCode 39

## v1.14.0 — 2026-12-22

- **新增**：歌词同时写进音频文件标签（FLAC `LYRICS` Vorbis comment / MP3 `USLT` ID3v2 帧）
  - 宿主 `ID3Formatter` 白名单不含 LYRICS，所以由模块自己改文件（在 `b.n0` 移动成功后、`.lrc` 落盘时做）
  - FLAC：读全部 metadata block → 改/加 VORBIS_COMMENT 的 `LYRICS=` → 重写 `fLaC` + blocks + 音频流（`*.id3tmp` 临时文件后 rename）
  - MP3：读现有 ID3v2（v2.3/v2.4 帧原样保留）→ 去掉旧 `USLT` → 加新 USLT（UTF-16+BOM, lang=chi）→ 重写 tag + 音频流
  - 结果：`.lrc` 在下载目录 + 歌词嵌在音频标签里，两份都有
- versionCode 38

## v1.13.0 — 2026-12-22

- **修复**：`.lrc` 写到临时路径（`.kgtempd.lrc` 留在 app 目录）的问题——歌词文件现在会跟着音频落到最终目录
  - 新增 hook `downloadengine.b.n0(String,String,int,String)Z`（temp→target 移动）：成功后把 temp 旁的 `.lrc` 搬到目标音频旁并删掉临时文件
  - 顺带确认：宿主的 `ID3Formatter` 只认 8 个白名单 key（TITLE/ALBUM/ARTIST/TRACK/DISC/EXTEND/KGHASH/QUALITY）+ `picData` 封面
    （libid3fmt.so 0x82010 的 8 项指针表），**不写 LYRICS** —— 所以歌词只走 `.lrc` 文件，封面/专辑/歌名/歌手写进标签
  - 实测（逆战）：PICTURE 34238B + ALBUM=听!我们的歌 已进 FLAC 标签，`id3 enrich` 抓到 1740 字符 LRC
- versionCode 37

## v1.12.0 — 2026-12-22

- **新增**：ID3 写完后再在音频同目录落一个同名 `.lrc` 歌词文件（UTF-8）
  - hook `job.p$g.b([String[],String,String,String,byte[])I`：`proceed()` 后读 json 的 `LYRICS`，写到 `<音频同名>.lrc`
  - 歌词来源同 v1.11.0（宿主 id3info 有就用，没有就 krcs/lyrics.kugou.com 兜底）
  - 注意：歌词本来就同时写进音频标签（FLAC `LYRICS` / MP3 `USLT`），`.lrc` 是额外的一份
- versionCode 36

## v1.11.0 — 2026-12-22

- **增强**：下载写 ID3 时，官方 id3info 缺歌词 / 缺封面就兜底补全（`Id3TagWriter` ④）
  - 新增 hook `ID3Getter.d(long,String)`：返回前检查 json 有没有 `LYRICS`、picData 有没有字节
  - 缺歌词 → `krcs.kugou.com/search?hash=` → `lyrics.kugou.com/download?fmt=lrc`（base64 解码）→ 写进 json 的 `LYRICS` 键
  - 缺封面 → `m.kugou.com/app/i/getSongInfo.php?cmd=playInfo&hash=` 取 `album_img`（{size}→400，http→https）→ 字节塞回 `picData`
  - 补完仍走宿主 `ID3Formatter.formatID3` 写盘（FLAC PICTURE/Vorbis、MP3 APIC/USLT）
  - json 为空（id3info 失败）时用 getSongInfo 补 TITLE/ARTIST/KGHASH，避免整张 tag 不写
- versionCode 35

## v1.10.0 — 2026-12-22

- **新增**：下载歌曲自动写入 ID3（封面 / 歌词 / 专辑 / 歌名歌手）——`Id3TagWriter`
  - 放开宿主自带 ID3 写入链的三道灰度闸门：
    - `job.i.r([I,Boolean[])` 返回后强制「写 ID3」标志位 `true`
    - `ID3Getter.g()Z` → 恒 `true`（UUID 百分比抽样开关）
    - `com.kugou.common.config.a.i(ConfigKey,boolean)Z` → 只对 `KGConfigKeys.Cu` 恒 `true`
  - 下载完成后由 native 引擎走 `callbackFetchID3 → ID3Getter(id3info + 封面) → callbackFormatID3 → ID3Formatter.formatID3`
    写入封面（APIC/FLAC PICTURE）、歌词（USLT/Vorbis LYRICS）、专辑（TALB/ALBUM）等
  - versionCode 34

## v1.9.3 — 2026-12-20

- **修复**：我的会员 H5 精简过度（整页空白）
  - 撤掉关键词上爬隐藏 + `#contentMainWrap` 子节点 keep 兜底（非 VIP 用户 header 文案「你还不是概念版VIP」没有「总时长」→ header 连 `vipCardSwiper` 一起被藏）
  - 只按 class 删：`Content_wrap` / `Content_rightArea` / `bottomWrap` / `HelpInfo` / `activityList`
  - 保留：`Index_header`（头像昵称+会员状态）、`#vipCardSwiper` 会员卡片轮播
- versionCode 33

## v1.9.2 — 2026-12-20

- **新增**：彻底禁更新（`NoUpdate`）
  - `update.a.checkUpdate` / `c(f)`、`update.c.checkUpdate` / `a(f)` / `d(f)`、`update.d.a/d/c` → 空
  - `update.b.b(Activity,int)` / `g(Activity,f,int)` / `a(Context)` / `e(String,int)` → 空，`update.b.d()Z` → 恒 false
  - `AboutFragment.checkUpdate()` → 空
- versionCode 32

## v1.9.1 — 2026-12-20

- **修复**：解锁 3D丽音Plus 后仍弹「开会员享官方和歌手专属音效」H5（丽音试听结束弹窗 `privilege.html`）
  - `com.kugou.android.app.eq.utils.a.a(int)` / `b(int)` → 恒 `10`（音效特权全开）
  - `FeeFrontInterceptDialogUtils.h(Context,String,int,int)`：URL 含 `privilege.html` → 不弹
- **新增**：我的会员 H5 精简（`VipPageTrim`）
  - hook `VipFelxoWebFragment$c0.onPageFinished(TBS WebView,String)` → 反射 `loadUrl("javascript:...")` 注入清理 JS
  - 删 Content_wrap / Content_rightArea / bottomWrap / HelpInfo / activityList 等，保留头像昵称·会员总时长·会员卡片轮播
- versionCode 31

## v1.9.0 — 2026-12-20

- **新增**：蝰蛇音效「3D丽音Plus」解锁（`EqUnlock`）
  - `d.b0(JZI)Z` 特权闸门：返回 false 且 `h0==-16`（A18 3D丽音Plus）→ 强制 true，其它 VIP 音效不动
  - `com.kugou.android.app.eq.i.a()Z`（设备支持 Support3DPlus）→ 恒 true
- versionCode 30

## v1.8.4 — 2026-12-20

- **调整**：签名密钥更换为 `com.kugou.lite.DeepSeek.p12`（CN=com.kugou.lite.DeepSeek，V2）
  - 新证书 SHA-256：`71:4E:3C:87:0A:1D:CA:86:9C:2D:8B:47:06:2B:1A:66:9F:0E:21:28:B3:6F:37:4A:2E:6C:83:E5:22:7D:06:B0`
  - 签名变更，旧版需卸载后再装
- **调整**：日志 TAG 改为 `[com.kugou.lite.DeepSeek]`，日志文件改为 `/sdcard/Download/com.kugou.lite.DeepSeek.log`
- versionCode 29

## v1.8.3 — 2026-12-20

- **调整**：模块包名改为 `com.kugou.lite.DeepSeek`
  - `applicationId` / `namespace` / Java 包目录 / `META-INF/xposed/java_init.list` 入口全部同步
- versionCode 28

## v1.8.2 — 2026-12-20

- **新增**：分享面板去「微信状态」项（`ShareTrim`）——过滤 `ShareItem` type=17
- hook `ShareItemChannelListRecyclerAdapter(Context,List,Listener)` / `ShareItemAdapter(Context,List,Listener)` 构造 + `ShareItemAdapter.setData(List)`，过滤 list 里的微信状态项
- versionCode 27

## v1.8.1 — 2026-12-20

- **新增**：微信分享 → 系统分享（`WxShareBridge`）
- `BaseWXApiImplV10.registerApp(String,long)` → 写 `appId` 后返回 `true`（不发注册广播，消除「签名不对」）
- `BaseWXApiImplV10.sendReq(BaseReq,SendReqCallback)` → 只拦 `SendMessageToWX$Req`，转原生 `ACTION_SEND`（文件/图片走 MediaStore content URI，网页/音乐/视频/小程序/文字拼文本）
- versionCode 26

## v1.8.0 — 2026-12-20

- **调整**：我的页第二个 tab「赚钱」入口改为「动态」入口（`MineDynamicTab` 替换 `MineEarnTab`）
- `MineFragment.t6(Bundle)` → 返回 `ContributionDynamicFragment`（动态流）
- `MineFragmentTabPagerDelegate.l(Z)I` → 图标换成动态 `0x7f0807dd / 0x7f0807de`
- 不再隐藏第二 tab、不禁滑、不收缩 `ViewPageAdapter` 列表；保留 `Xd()` 引导动画短路
- versionCode 25
## v1.7.1 — 2026-12-20

- **修复**：v1.7.0 搜索页去 Banner 误伤——推荐 tab + 瀑布流整块空白
- `SearchBannerTrim` 只 hook `SearchBannerController.j()V` 短路，撤掉 `T()V` 短路（`T()` 里 `this.i = 0` 是 `ResultChecker.b()` 状态机起点，拦掉后排在后面的 `SearchChannelController` 拿不到 `j()`）
- versionCode 24

## v1.7.0 — 2026-12-20

- **新增**：搜索页（激活页）去主 Banner `R.id.acr`（`SearchBannerTrim`）
- 定位：`SearchBannerController`，`d`=`search_main_banner_layout` 0x7f0a28d1，`e`=`search_main_banner_view_pager` 0x7f0a28d2（`R.id.gwa`），`g`=`search_main_banner_indicator` 0x7f0a28d0
- versionCode 23

## v1.6.1 — 2026-12-20

- **修复**：`NoFloatingPlus` 字段 `K/J` 沿继承链查找（运行时是 `DiscoveryFragment5`）
- **修复**：`NoFreeListenTab` 补 hook `a0.z(IF)` after，压回被重新显示的免费听按钮
- **新增**：`NoCards` 过滤 cardID `101`（`CardAdsViewHolder` 广告大图卡，内含 `R.id.acr` 986×370）
- versionCode 22

## v1.6.0 — 2026-12-20

- **新增**：发现页去顶部「免费听」tab（`NoFreeListenTab`）
- **新增**：发现页去右下角悬浮加号（`NoFloatingPlus`）
- **新增**：发现页去频道推荐 / 概念实验室两卡（`NoCards`）
- versionCode 21

## v1.5.2 — 2026-12-20

- **新增**：去发现页下拉「二楼 / 消消乐」，保留下拉刷新（`NoSecondFloor`）
- versionCode 20

## v1.5.1 — 2026-12-20

- **调整**：我的页头像区白色卡片底框 `0x7f0a3377` 置 GONE（只藏背景层，3379 保留 margin，不裁头像）

## v1.5.0 — 2026-12-20

- **修复**：头像底部被裁平——`0x7f0a3379` 不再改 LayoutParams，只 GONE 子 View；`0x7f0a3377` 恢复官方设置

## v1.4.1 ~ v1.4.3 — 2026-12-20

- 去「1年卡 邀好友送VIP」浮层（`0x7f0a33cf/33d0/33d1`）
- 头像区白卡底框调整（v1.4.2 恢复圆角卡，v1.4.3 尝试 GONE）

## v1.4.0 — 2026-12-20

- 重新落地我的页去「福利与活动 / 会员中心」卡片（`MineTrim`）
- 去「免」字入口（`NoFreeEntry` 4 个开关恒 false）

## v1.3.9 — 2026-12-20

- 回退 `MineTrim` / `NoFreeEntry` 到 v1.3.4 功能集（我的页空白排查后恢复）

## v1.3.3 / v1.3.4 — 2026-12-20

- **修复**：设置页精简改走实物方法反射（`C0/B0/F0/n` + 字段 `C` 兜底）
- 删扑淘商城 `PUTAO_STORE_KEY`；保留「关于酷狗概念版」；隐私 7 条逐条删除

## v1.3.2 — 2026-12-20

- **新增**：启动/响应加速（`SpeedUp`：直落 MediaActivity / 去闪屏 500ms / 广告配置短路 / 线程池开关）
- **新增**：去首次引导（`GuideKill`）
- **新增**：精简设置页（`SettingsTrim` 首版）

## v1.3.1 — 2026-12-20

- **新增**：我的页去赚钱入口 tab（`MineEarnTab`）

## v1.3.0 — 2026-12-20

- **新增**：下载解密（`DownloadDecrypt`）
- **新增**：AI 歌曲下载解除（`AiUnlock`）

## v1.2.0 — 2026-12-20

- **新增**：自动领取每日会员（`VipAutoClaim`）

## v1.1.0 — 2026-12-20

- **新增**：去广告规则表（`AdBlock`：GDT / 穿山甲 / TME / 酷狗 ads）

## v1.0.0 — 2026-12-20

- 首个版本：过签（`SignatureBypass`：PackageManager 签名伪装 + DetectUtils + cmic + 跳转拦截）
