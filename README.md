<div align="center">

# com.kugou.lite.DeepSeek

**酷狗概念版 5.3.4 的 LSPosed / libxposed API 102 模块**

[![Release](https://img.shields.io/github/v/release/zxvcbn123456/com.kugou.lite.DeepSeek?style=flat-square)](https://github.com/zxvcbn123456/com.kugou.lite.DeepSeek/releases)
[![Build](https://github.com/zxvcbn123456/com.kugou.lite.DeepSeek/actions/workflows/build.yml/badge.svg)](https://github.com/zxvcbn123456/com.kugou.lite.DeepSeek/actions/workflows/build.yml)
[![Target](https://img.shields.io/badge/target-com.kugou.android.lite%205.3.4-blue?style=flat-square)](#)
[![API](https://img.shields.io/badge/libxposed-API%20102-orange?style=flat-square)](#)

[⬇️ 下载最新版](https://github.com/zxvcbn123456/com.kugou.lite.DeepSeek/releases/latest) · [📄 更新日志](CHANGELOG.md) · [🔧 功能明细](#功能明细)

</div>

---

## 简介

- 目标应用：`com.kugou.android.lite`（酷狗概念版）**5.3.4 / versionCode 11640**
- 模块包名：`com.kugou.lite.DeepSeek` · 入口：`com.kugou.lite.DeepSeek.MainHook` · Java + 少量 Kotlin（玻璃包，AGP 内置 Kotlin）
- 框架：LSPosed / libxposed **API 102**（`io.github.libxposed:api:102.0.0`）
- 当前版本：**v1.20.0**（versionCode 55）
- 设置页入口：**酷狗设置 → 隐私设置下方「酷狗概念版高级功能」** → 全屏页面 26 项功能开关（保存后重启酷狗生效）
- 固定签名：仓库内置 `com.kugou.lite.DeepSeek.p12` + `keystore.properties`（CN=com.kugou.lite.DeepSeek，V2）

## 功能一览

| 分类 | 功能 | 源码 | 起始版本 |
|---|---|---|---|
| 过签 | 签名伪装 + 校验绕过（三套校验全覆盖） | `SignatureBypass.java` | v1.0.0 |
| 去广告 | 九广告位开关 / GDT / 穿山甲 / TME / 酷狗 ads 全规则表 | `AdBlock.java` | v1.1.0 |
| 自动领取 | 每日畅听 VIP + 概念 VIP 升级（零判断双通道） | `VipAutoClaim.java` | v1.2.0 |
| 下载解密 | 下载文件强制解密 + 去密文后缀 | `DownloadDecrypt.java` | v1.3.0 |
| AI 解锁 | AI 歌曲下载解除 | `AiUnlock.java` | v1.3.0 |
| 我的页 | 第二个 Tab「赚钱」改为「动态」入口 | `MineDynamicTab.java` | v1.3.1 / v1.8.0 |
| 加速 | 冷启动直落 / 去闪屏延迟 / 线程池开关 | `SpeedUp.java` | v1.3.2 |
| 去引导 | 去首次引导页 | `GuideKill.java` | v1.3.2 |
| 设置页 | 精简设置项与分类（保留「关于」） | `SettingsTrim.java` | v1.3.2 |
| 我的页 | 去福利与活动 / 会员中心 / 白卡底 / 一年卡浮层 | `MineTrim.java` | v1.4.0 |
| 我的页 | 去「免」字入口与进度条 | `NoFreeEntry.java` | v1.4.0 |
| 发现页 | 去下拉二楼 / 消消乐 | `NoSecondFloor.java` | v1.5.2 |
| 发现页 | 去顶部「免费听」Tab | `NoFreeListenTab.java` | v1.6.0 |
| 发现页 | 去右下角悬浮加号 | `NoFloatingPlus.java` | v1.6.0 |
| 发现页 | 去频道推荐 / 概念实验室 / 广告大图卡 | `NoCards.java` | v1.6.0 |
| 搜索页 | 去顶部主 Banner（`R.id.acr`） | `SearchBannerTrim.java` | v1.7.0 |
| 分享 | 微信分享 → 系统分享（ACTION_SEND） | `WxShareBridge.java` | v1.8.1 |
| 分享 | 去分享面板里的「微信状态」项 | `ShareTrim.java` | v1.8.2 |
| 音效 | 蝰蛇音效「3D丽音Plus」解锁（A18 / h0=-16） | `EqUnlock.java` | v1.9.0 |
| 音效 | 去「试听结束」开会员 H5 弹窗（privilege.html） | `EqUnlock.java` | v1.9.1 |
| 我的页 | 「我的会员」H5 页精简（vipAnd.html DOM 删块） | `VipPageTrim.java` | v1.9.1 |
| 更新 | 彻底禁更新（自动/手动检查 + 弹窗 + 关于页入口） | `NoUpdate.java` | v1.9.2 |
| 下载 | 下载自动写入 ID3（封面 / 歌词 / 专辑 / 歌名歌手） | `Id3TagWriter.java` | v1.10.0 |
| 下载 | 官方接口缺歌词/封面时兜底补全（krcs + getSongInfo） | `Id3TagWriter.java` | v1.11.0 |
| 下载 | 同目录落同名 `.lrc` 歌词文件 | `Id3TagWriter.java` | v1.12.0 |
| 下载 | `.lrc` 跟随下载移动 temp→最终目录（b.n0） | `Id3TagWriter.java` | v1.13.0 |
| 下载 | 歌词嵌入音频标签（FLAC `LYRICS` / MP3 `USLT`） | `Id3TagWriter.java` | v1.14.0 |
| 下载 | 异步移动分支也搬 `.lrc`（hook `job.i.L1`） | `Id3TagWriter.java` | v1.15.0 |
| 下载 | 目标路径队列 + 后台等文件就位搬 `.lrc`/嵌歌词（不依赖移动回调） | `Id3TagWriter.java` | v1.16.0 |
| 设置页 | 「酷狗概念版高级功能」入口 + 功能开关全屏页面（v1.18.5 起液态玻璃：GlassBackdrop 底图 + 玻璃卡片/顶栏/底栏） | `SettingsEntry.java` / `GlassBackdrop.java` / `ModConfig.java` | v1.17.0 |
| 启动 | 冷启动分相：同步装启动链必需 hook，其余 18 项后台延迟装（不阻塞启动） | `MainHook.java` / `DeferredInit.java` | v1.20.0 |
| 预加载 | 统一 DexKit 预加载：首次启动进度弹窗 → 匹配类名 → 写缓存 → 重启宿主 | `DexKitPreload.java` | v1.20.0 |

## 下载与安装

1. 到 [Releases](https://github.com/zxvcbn123456/com.kugou.lite.DeepSeek/releases/latest) 下载 `com.kugou.lite.DeepSeek_<版本>.apk`；
2. 安装模块 APK；
3. 框架（LSPosed / HKP 等）启用模块，作用域勾选 `com.kugou.android.lite`；
4. 强停酷狗概念版后重开。

> 模块更新后必须强停酷狗进程再打开，旧进程不会重载新代码。

### 功能开关（v1.17.0）

- 入口：酷狗 **设置页 → 隐私设置下方 → 「酷狗概念版高级功能」**（`SettingsEntry` 反射注入宿主 Preference）；
- 点击弹出勾选列表：26 项功能逐项开关，`保存` / `保存并重启酷狗`（kill 当前进程，重开即生效）；
- 存储：宿主私有 `files/litemod_switches.conf`（`key=true|false`）；文件不存在时默认全开；
- 过签（`SignatureBypass`，key `sigbypass`，v1.18.6 起有开关、默认开）与设置页入口本身不受开关控制（入口挂在 SettingsTrim 里常装）；
- 关掉的功能在 `onPackageLoaded` 时直接不 `install`（log 记 `xxx disabled by ModConfig, skip`）。

---

## 功能明细

### 过签（SignatureBypass）

宿主签名校验三套（5.3.x 沿袭，5.3.4 复核坐标未变）：

| # | 位置 | 机制 | 模块处理 |
|---|---|---|---|
| 1 | `libj.so` `right_signature_or_exit` / `right_signature_or_exit_v2` | Java `PackageManager` 取签名 → MD5 → 与硬编码 `fe4a24d80fcf253a00676a808f62c2c6` memcmp；失败 `startActivity` 跳 `activity.kugou.com/voo/v-ddd50401` | PackageManager 签名换成**原版证书**（硬编码即原版 MD5）→ 正解；另拦 `ContextImpl.startActivity` 的该 URL 兜底（v2 走文件 pkcs7 直读，换签名管不到） |
| 2 | `com.kugou.framework.detect.DetectUtils` | `c(Context)` → `checkLegal(MD5)` 写标志 `a`；`e()` 读标志；`a(Context)` 跳浏览器 | `a(Context)` 短路、`e()` 恒 true、`c(Context)` 直置 `a=true` |
| 3 | `com.cmic.sso.sdk.e.u.a(Context,String)` | 一键登录 appSign 取签名 DER | 直接返回原版证书 DER（621B） |

- PackageManager 覆盖：`getPackageInfo` / `getCurrentPackageInfo` / `getInstalledPackages` 全重载（含 `PackageInfoFlags` 版、`PackageInfoList` 包裹类解包），只改宿主包名的 `signatures`。
- 原版证书 DER：621 字节，提取自 5.3.4 APK `META-INF/ANDROIDK.RSA` 偏移 0x3c。
- MD5 = `fe4a24d80fcf253a00676a808f62c2c6`（= libj.so 硬编码值）。

### 去广告（AdBlock，v1.1.0 起）

5.3.4 复核过的坐标，全部经 `AdBlock.java` 规则表挂 after/before hook（PROTECTIVE）：

| 组 | 目标 | 处理 |
|---|---|---|
| 九广告位开关 | `com.kugou.android.ads.a` c/d/e/f/g/h/i/j/k ()Z | 恒 true（**true=屏蔽该广告位**） |
| 评论区 | `CommentADFragment.og(CommentAdBean)V`（5.3.21 的 mg 改名） | 短路 |
| 发现页两卡 | `SelfRenderAdDelegate.m(I)V`、`DiscoveryFreeModeAdDelegate.j()V` | 短路 |
| 优量汇 | `GDTADManager.initWith`→false、`isInitialized`→false | 不初始化 |
| 穿山甲 | `TTAdSdk.init`→false | 不初始化 |
| 酷狗 ads 管理器 | `ads.q` init/e/f/g/l/m/n/onLogin | 短路 |
| TME SDK | `TMEAds.init`、`TMEAdsContentProvider.onCreate`→true、`core.a` a/w/x | 短路/false |
| 酷狗 TME 协议 | `tme.c.a`、`TmeAdProtocolBase.b`、`tme.g.g`→true、`TmeMaskAdProtocol` D/M/L/j/s、`TmeSelfRenderAdProtocol` l/m/A、`TmeSelfRenderAdUtil$Companion.startPreloadAd`、`TMEOperationSplashPreloader.execute` | 短路 |
| TME 控件 | `TMENativeAD.loadAd`、`TMERewardVideoAD.loadAD` | 短路 |

日志：`adblock install done: hooks=N missed=0`。

### 自动领取会员（VipAutoClaim，v1.2.0 起）

`VipAutoClaim.java`：`Application.onCreate` 后起线程，沿用 5.3.21 实机通过的「零判断 + 双通道升级」。

1. 等登录：`com.kugou.common.network.y.d(Map,String)` 注入公共参数（未登录不会塞 userid/token），每 5s 探一次，最多 60 次
2. `POST https://gateway.kugou.com/youth/v1/recharge/receive_vip_listen_song`（不查本地状态，靠服务端 131001 判重）
3. `error_code==130011`（今日无听歌记录）→ 先 `POST /youth/v2/report/listen_song` `{"mixsongid":666075191}` 再重领一次
4. `status==1` 或 `error_code==131001` → `POST /youth/v1/listen_song/upgrade_vip_reward`（kugouid=userid, ad_type=1）
5. Toast 提示 + SharedPreferences(`kg_litemod_claim`) 记当天日期去重

签名不手写：每次请求前反射 `y.d(map, body)`，app 自己签，UA/Cookie 照 5.3.21 那套拼。
日志：`vip claim receive: status=.. code=.. msg=..` / `vip claim upgrade: ...`

### 下载解密（DownloadDecrypt，v1.3.0 起）

`DownloadDecrypt.java`：沿用 5.3.21 实机通过的两点，5.3.4 重新核过坐标。

1. `DownloadOption.h(String,int,boolean)` —— 全 APK 唯一给 `@TargetCryptType` 字段 `b` 赋值的地方；
   hook 里把第 2 个参数强制改成 1（DECRYPT），native Engine 拿到的就是解密，下载文件头变 `fLaC`。
2. `KGDirectoryManager.c(...)` / `k(...)` 的返回路径去掉密文后缀段：
   `xxx_SQ.kgm.flac` → `xxx_SQ.flac`；`.kgg/.kggs/.kgm/.kgms/.kgma/.kgv` 同族都处理（裸密文后缀 → `.flac`）。

不动 `GlobalEnv` 常量（`.kgg/.kgm` 在检测侧被大量引用，改常量会把明文当密文拦）。
日志：`downloaddecrypt install done: hooks=N`、`path suffix fixed: ... -> ...`。

### 下载自动写入封面 / 歌词 / 专辑（Id3TagWriter，v1.10.0 起）

**v1.11.0 兜底**：实测官方 `id3info` 对部分曲目只返回 TITLE/ARTIST/ALBUM/TRACK/DISC/KGHASH/QUALITY/EXTEND，
没有 `LYRICS` 和封面。于是 hook `ID3Getter.d(long,String)`，在返回 `ID3Data` 前补：

| 缺什么 | 来源 | 处理 |
|---|---|---|
| 歌词 `LYRICS` | `https://krcs.kugou.com/search?ver=1&man=yes&client=mobi&keyword=&duration=&hash=<KGHASH>` → `candidates[0].id/accesskey` → `https://lyrics.kugou.com/download?ver=1&client=pc&id=&accesskey=&fmt=lrc&charset=utf8` | base64 解码 → 写进 json 的 `LYRICS` 键 |
| 封面 `picData` | `https://m.kugou.com/app/i/getSongInfo.php?cmd=playInfo&hash=<KGHASH>` 的 `album_img`（空则 `trans_param.union_cover` / `imgUrl`） | `{size}`→400、http→https 下载字节 → `ID3Data.b(byte[])` |
| 整段 json 为空 | 同上 getSongInfo | 补 TITLE（songName+songname_suffix）/ ARTIST / KGHASH |

补完仍由宿主 `ID3Formatter.formatID3` 落盘，日志：`id3 enrich: hash=... lyrics=try cover=12345`。


宿主本来就有 ID3 写入链路（native `libid3fmt.so` taglib + 在线 `id3info` 接口），被服务端灰度开关关着。5.3.4 坐标：

| # | 位置 | 作用 | 模块处理 |
|---|---|---|---|
| ① | `job.i.r([I,Boolean[])Ljava/lang/String;` | 算「这条任务要不要写 ID3」并写进 `Boolean[0]`（下载任务 + 非加密下载才置 true） | `proceed` 后强制 `Boolean[0]=true` |
| ② | `job.ID3Getter.g()Z` | 按 UUID 百分比抽样的灰度开关 | 恒 `true` |
| ③ | `com.kugou.common.config.a.i(ConfigKey,boolean)Z` | 读 `KGConfigKeys.Cu`（写 ID3 总开关） | 只对 `Cu` 这一个 key 恒 `true`（按 `ConfigKey.toString()` 比对） |

打开后下载完成时 native 引擎照原路走：
`Engine.callbackFetchID3` → `job.p$g.a` → `ID3Getter`（`POST /v1/audio/id3info` 拉 JSON + 下载 `EXTEND.COVER` 封面字节）
→ `Engine.callbackFormatID3` → `job.p$g.b` → `ID3Formatter.formatID3`（`.mp3/.flac/.wav/.ogg`）
写入封面（APIC / FLAC PICTURE）、歌词（USLT / Vorbis LYRICS）、专辑（TALB / ALBUM）、歌名/歌手/track 等。

- 只放开闸门，不改 `DownloadOption.c(boolean)` 的调用逻辑（避免把试听/缓存任务也拉进来）
- 日志：`id3tag install done: hooks=3`、`id3tag config key Cu = ...`、`id3tag hook job.i.r ok`

### AI 歌曲下载解除（AiUnlock，v1.3.0 起）

`AiUnlock.java`：5.3.21 实机通过的四处判断中心，5.3.4 类名一致（`SwordSwitches` 壳仍在，Xposed 入口拦截绕壳）。

| 目标 | 处理 |
|---|---|
| `Lua0.b.j(ISong)Z` | 恒 false（不是 AI 歌曲） |
| `Lua0.b.a(I,ISong)Z` | 恒 true（右键菜单全放行） |
| `queue.action.a.c(I,KGMusicWrapper)Boolean` | Boolean.TRUE |
| `queue.action.a.d(I,KGMusicWrapper)Boolean` | Boolean.TRUE |

日志：`aiunlock install done: hooks=4`。

### 我的页第二个 Tab：赚钱 → 动态（MineDynamicTab，v1.8.0 起）

5.3.4 我的页（`MineFragment`）由 `MineFragmentTabPagerDelegate` 建两个 tab：
`e[0] = MineMainFragment`（音乐）/ `e[1] = KGFelxoWebFragment`（赚钱 H5，`t6()`）。
tag `k = {"mine_main_fragment", "dynamic_fragment"}`（第二个 tag 本来就叫 `dynamic_fragment`）。

| 动作 | 位置 |
|---|---|
| hook `MineFragment.t6(Bundle)` | 返回 `com.kugou.android.app.home.discovery.ContributionDynamicFragment`（动态流）；Bundle 非空先 `findFragmentByTag("dynamic_fragment")`，没找到就 new + `setArguments(new Bundle())`（对齐 5.3.21「动态」分支） |
| hook `MineFragmentTabPagerDelegate.l(Z)I` | 第二 tab 图标由赚钱 `0x7f0807d5/0x7f0807d6` 换成动态 `0x7f0807dd/0x7f0807de`（`img_nav_title_state*_five`） |
| hook `MineFragment.Xd()V` | 短路 → 不显示赚钱 tab 引导动画 |

- 保持两个 tab、左右滑动和 `ViewPageAdapter` 列表不动（v1.3.1~v1.7.1 的收缩逻辑已移除）
- 点击统计里的「赚钱」字面量只影响埋点，不影响 UI
- 5.3.4 已删 `SimpleConfigHandler.getEarningAbOpen()`（5.3.21 的总开关），所以只能走 hook 改回动态
- 日志：`minedynamictab install done: hooks=3`、`mine tab2 -> ContributionDynamicFragment`

### 启动 / 响应加速（SpeedUp，v1.3.2 起）

| 目标 | 处理 |
|---|---|
| `SplashActivity.checkInterceptInitialize()Z` | 原逻辑返回 false 且 `com.kugou.common.privacy.g.e()`=已同意协议时，反射调 `gotoMediaActivity()` 并返回 true（= `key_open_app_without_splash` 旁路）→ 冷启动直落 MediaActivity，跳过闪屏初始化 |
| `q4.h(Runnable,long)` | 仅当 runnable 是 `SplashActivity$b` 时把 500ms 延迟改 0 |
| `SplashLiteGetAdConfigProtocol.l()V` | 启动期广告配置请求短路 |
| `j0.f0()Z` | 恒 true（`!v0("disableThreadPoolOpt")` 线程池优化分支） |

### 去首次引导（GuideKill，v1.3.2 起）

`GuideKill.java`：`MediaActivity.showGuideActivity(Z)V` 直接短路（`GuideActivity` 唯一拉起入口，`MediaActivity$r` 只在它里面被 new）。

### 精简设置页（SettingsTrim，v1.3.2 起 / v1.3.3 修正）

5.3.4 的 Preference 被混淆——没有 `getParent`，PreferenceScreen 也没有 `removePreference`，所以改走实物方法（动态反射）：
`PreferenceGroup.C0()`=getPreferenceCount、`B0(int)`=getPreference(i)、`F0(Preference)`=removePreference 本体、`Preference.n()`=getKey、字段 `C`（List）兜底直删。

hook `SettingFragment.onCreate(Bundle)` after + `PreferenceFragment.onStart()` after（幂等兜底），删除：
- 条目：`EPP_TICKET_KEY` / `KG_STORE_KEY` / `KG_CD_STORE_KEY` / `PUTAO_STORE_KEY`（扑淘商城）/ `UNICOM`
- 分类：`CATEGORY_KEY_7`（模式）/ `CATEGORY_KEY_8`（帮助与反馈、分享）
- 隐私 7 条：`ST_PRIVACY_USER_SERVER` / `ST_PRIVACY_POLICY_SUMMARY` / `PRIVACY_POLICY_KEY` / `PRIVACY_CHILDREN_POLICY_CENTER` / `ST_PERMISSION_DES` / `ST_USER_INFO_LSIT` / `ST_THIRD_SDK_LIST`
- **ABOUT「关于酷狗概念版」保留**

（5.3.4 设置页仍用 `res/ab/t.xml`，与 5.3.1 同一份 key 体系）

### 我的页精简 + 去「免」字（MineTrim / NoFreeEntry，v1.4.0 ~ v1.5.1）

`MineTrim.java`：我的页头部 `res/z/af0.xml`（资源名 aez，被 kg_mine_main_fragment=abu.xml include）

| 资源 | 内容 | 处理 |
|---|---|---|
| `0x7f0a3378` | 60dp 行：「福利与活动」\|「会员中心」 | `setVisibility(GONE)` |
| `0x7f0a3379` | 卡片外壳（字段 `K`） | **不置 GONE、不动 LayoutParams**，只把子 View（3 个 ViewStub）全部 GONE，wrap_content 自然塌到 0；margin（10dp / 14.5dp）保留 |
| `0x7f0a3377` | `userMainLayout_bg_wrapper`（HomeCardConstraintLayout，字段 `G`，头像昵称区白色卡片底框） | v1.5.1 起 GONE（只藏这层背景；`o(I)`/`cardBackgroundEnabled` 不动，3379 保留 margin，头像底部不会被裁） |
| `0x7f0a33cf` | `user_invite_friend_new_ui_container`（「1年卡 邀好友送VIP」浮层，字段 `H`） | GONE |
| `0x7f0a33d0` / `0x7f0a33d1` | 「邀请好友送VIP」文字 / 浮层文字 | GONE |

- hook `MineMainFragment.onViewCreated` / `onResume` / `onFragmentResume` / `Ne()` after（`Ne()` 是头样式刷新，必须盖在它后面）
- 不动二级 tab「音乐 / AI作品 / 社区」（裁 `T9()/B5()` 会导致我的页 tab+内容空白，已弃）
- 5.3.21 对照：5.3.21 的 `Ne()` 是 `o(0)`（全圆角卡），5.3.4 官方改成 `o(2)`（带右上豁口卡）

`NoFreeEntry.java`：`ListenFreeEntry` 免字入口四个开关恒 false
- `ListenFreeEntry.q()Z`（static 桥）
- `ListenFreeEntry$Companion.canShowEntry()Z` / `canShowEntry(boolean)Z`
- `ListenFreeEntryV5HomePage$Companion.canShowEntry()Z`（首页 V5）
- 我的页免模板进度条（`mine.p0.g()` / `mine.b.b()` 依赖 `q()`）随之为 false

### 去发现页下拉二楼 / 消消乐（NoSecondFloor，v1.5.2 起）

5.3.4 二楼行为类在 `com.kugou.android.app.home.discovery.behaviors` 子包：

- `PullStatusBehavior.onDependentViewChanged(CoordinatorLayout,View,View)Z` after：下拉超过 `ENTRY_FLOOR` 时字段 `k` 5→3（停在「释放刷新」，不进二楼）
- `PullStatusBehavior.C()V`（private）入口短路
- `SecondFloorContainerBehavior.onLayoutChild` / `onDependentViewChanged` after：字段 `l`（二楼容器）强制 GONE + alpha 0
- `com.kugou.android.app.home.discovery.floor.b.i()V`（private）把 ChannelMainFragment / ChannelFreeModeFragment add 进二楼容器的总入口，短路

### 发现页精简（v1.6.0 ~ v1.6.1）

#### NoFreeListenTab · 去顶部「免费听」tab

5.3.4 `MusicFragment` 顶部三 tab：`H=0` 发现 / `I=1` 免费听（`AIFreeListenFragment`，按钮字段 `g`=`kg_music_c_button`）/ `J=2` 乐库。

- `MusicFragment.le()I` 恒返回 0（默认落发现）
- `SwipeDelegate$ViewPageAdapter.C(ArrayList,ArrayList,int)` 之前：从 fragments 删 `AIFreeListenFragment` 并同下标删 titles；静态字段改写 `I=-1`、`J=1`
- `MusicFragment.onViewCreated` / `Re(int)` after：隐藏字段 `g`（免费听按钮）
- `a0.z(int,float)` after：顶部按钮滚动显隐控制器会把 `a0.i`（=kg_music_c_button）重新 `setVisibility(0)`，再压回 GONE
- `MusicFragment.Le()`（免费听按钮点击）短路，防 `I=-1` 越界

#### NoFloatingPlus · 去右下角悬浮加号

5.3.4 `DiscoveryBaseFragment`：`K`=是否显示悬浮加号，`J`=`ViewUtils.a(getView(), discovery_more_layout 0x7f0a0a44)`。

- hook `DiscoveryBaseFragment.Ie()V`（initStatusViews）/ `Se()V` / `DiscoveryBaseFragment$q.b()V` after：`K=false` + `J` GONE
- 关键坑：运行时对象是子类 `DiscoveryFragment5`，`K/J` 字段声明在父类 `DiscoveryBaseFragment`，`getDeclaredField` 查不到（必须沿继承链找）

#### NoCards · 去频道推荐 / 概念实验室卡 / 广告大图卡

- `DiscoveryCardInfo.b()Ljava/util/List;`（默认卡片列表）过滤 `3104`(0xc20 频道推荐) / `3106`(0xc22 概念实验室)
- `DiscoveryCardInfo$Companion.getCardList()` 后同过滤
- `DiscoveryRec2Adapter.setData(List)` 前按 `ub.e.a`→`DiscoveryCardInfo.a`(cardID) 过滤服务端/缓存卡片，额外过滤 `101`(0x65 `CardAdsViewHolder` 广告卡：内含 `DiscoveryAdsBannerAdapter` 创建的 `R.id.acr`=`channel_search_banner_cover` 0x7f0a05dd 大图 banner 986×370)

### 搜索页去主 Banner（SearchBannerTrim，v1.7.0 起 / v1.7.1 修正）

5.3.4 搜索页（激活页）顶部轮播大图，item 是 `ImageView R.id.acr`（= `channel_search_banner_cover` 0x7f0a05dd，986×179）。
宿主坐标 `com.kugou.android.netmusic.search.rec.controller.SearchBannerController`：

| 字段/方法 | 含义 |
|---|---|
| 构造 `(DelegateFragment, View, controller/a)` | `search_main_banner_layout` 0x7f0a28d1→`d`（整块容器，布局初始 gone）/ `search_main_banner_view_pager` 0x7f0a28d2→`e` / `search_main_banner_close` 0x7f0a28cf→`f` / `search_main_banner_indicator` 0x7f0a28d0→`g`（与 d 同级） |
| `j()V` | 显示入口：`d.setVisibility(VISIBLE)` + 指示器 + `setCurrentItem` |
| `T()V` | 腾讯 GDT 原生广告请求（ad pos `9131218719204900`，构造时必调，内含 `this.i = 0`） |

处理：**只 hook `j()V` 入口短路**（顺手把 `d/e/f/g` 反射压 GONE 兜底），**绝不拦 `T()`**。
日志：`searchbannertrim install done: hooks=1`、`search banner show blocked (j)`。

**v1.7.0 踩坑（已修）**：v1.7.0 同时拦了 `T()` → 搜索页推荐 tab + 瀑布流整块空白。
根因：`T()` 里 `this.i = 0` 是状态机起点；广告成功/失败回调 `F()`/`R()` 会置 `i = Integer.MAX_VALUE`（有 banner）或
`Integer.MIN_VALUE`（无 banner）并调 `ResultChecker.b()`（`rec/controller/a.b()`）。
`ResultChecker.b()` 按 controller id 排序遍历（`2`=SearchBannerController，`3`=SearchChannelController），
取 `b()`（=字段 `i`/`h`）只有 `MIN_VALUE`/`MAX_VALUE` 才继续循环，其它值直接 `return`。
拦掉 `T()` → `i` 停在默认 0 → 排在后面的 `SearchChannelController.j()` 永远不被调用 → 推荐 tab + 瀑布流不显示。
所以只短接 `j()`，让 `ResultChecker` 循环正常走到 id=3。

### 彻底禁更新（NoUpdate，v1.9.2 起）

5.3.4 的 `com.kugou.android.update.*` 结构与 5.3.21 一致：

| 目标 | 处理 | 入口 |
|---|---|---|
| `update.a.checkUpdate()V` / `c(f)V` | 空 | 自动检查 / 自动弹窗 |
| `update.c.checkUpdate()V` / `a(f)V` / `d(f)V` | 空 | 手动检查 / 弹窗 |
| `update.d.a(f)V` / `c()V` / `d(f)V` | 空 | c 的子类 override |
| `update.b.b(Activity,int)V` | 空 | 页面自动弹窗入口（onFragmentResume / onIdleAsync） |
| `update.b.d()Z` | 恒 false | 弹窗频率判断 |
| `update.b.g(Activity,f,int)V` | 空 | 显示更新框 |
| `update.b.a(Context)V` / `e(String,int)V` | 空 | 更新检查上报 |
| `AboutFragment.checkUpdate()V` | 空 | 关于页「检查更新」(res/z/a2.xml) |

不动 `update.b.c()`（单例获取，空会 NPE）。

### 去丽音试听结束 H5 弹窗（v1.9.1 起）

解锁 3D丽音Plus 后，点「使用」成功仍会弹「开会员享官方和歌手专属音效」半屏 H5：

- 来源：`com.kugou.android.app.player.liyintrial.d.c(Handler,Runnable)` → `d.e()` 返回 sourceId →
  `FeeFrontInterceptDialogUtils.h(ctx, "https://activity.kugou.com/prepay/v-bb9de25f/privilege.html?action=effect", id, 1)`
  （「试听结束」弹窗，`LiyinTrialH5`）
- `d.e()` 里 `com.kugou.android.app.eq.utils.a.d()==true`（即 `utils.a.a(2)==10`）→ `return 0` → 不弹
- 处理：hook `com.kugou.android.app.eq.utils.a.a(int)` / `b(int)` → 恒 `10`（音效特权全开）；
  另堵 `FeeFrontInterceptDialogUtils.h(Context,String,int,int)`：URL 含 `privilege.html` 直接不弹

### 我的会员 H5 精简（VipPageTrim，v1.9.1 起 / v1.9.3 修正）

「我的会员」= `VipFelxoWebFragment` 载的 Felxo H5（`https://h5.kugou.com/vip/v-e101c64d/vipAnd.html`，模板 `@voo/kgconcept-vip` 1.41.1 newVipCenter）。

- 注入点：`com.kugou.android.useraccount.vippage.VipFelxoWebFragment$c0.onPageFinished(com.tencent.smtt.sdk.WebView, String)`
  （TBS X5 WebView → 反射 `loadUrl("javascript:...")` 注入，按 WebView 去重）
- 删（只按 class）：`Content_wrap`（`Content_wrap__7N6ES`：畅享10项特权 / 权益对比 / 广告位）/
  `Content_rightArea`（头像挂件·开屏样式）/ `bottomWrap`（`Index_bottomWrap__3tem0` 开通会员悬浮钮）/
  `HelpInfo` / `activityList` 等
- 保留（不动）：`Index_header`（`Index_header__2lr9D` 头像 + 昵称 + 会员状态）、
  `#vipCardSwiper`（`Index_vipCardSwiper__1saZ5 swiper-container` 会员卡片轮播）
- v1.9.3 修正：撤掉 v1.9.1 的关键词上爬 + `#contentMainWrap` 子节点兜底——新版页面非 VIP 用户
  header 文案是「你还不是概念版VIP」（没有「总时长」），keep 判定失败会把 header 连 `vipCardSwiper` 一起藏掉 → 整页空白

### 微信分享 → 系统分享（WxShareBridge，v1.8.1 起）

重签后的酷狗分享到微信会弹「签名不对，请确认与微信开放平台一致」。做法：把发往微信的 SDK 请求整个劫持成 Android 原生 `ACTION_SEND`（沿用 5.3.21 实机方案）。

| # | 宿主坐标（微信 open SDK，5.3.4 复核一致） | 模块处理 |
|---|---|---|
| 1 | `BaseWXApiImplV10.registerApp(String,long)Z` | 只写 `appId` 字段后直接返回 `true`，不发 `weixin://registerapp` 广播 |
| 2 | `BaseWXApiImplV10.sendReq(BaseReq,SendReqCallback)Z` | 仅拦 `SendMessageToWX$Req` → `bridge()` 系统分享后返回 `true`；其它 req（支付/小程序/登录/A8Key）原样 `proceed` |

`bridge()` 反射读 `WXMediaMessage`（`title`/`description`/`mediaObject`）按 `mediaObject` 分流：

- `WXFileObject` → 文件分享（`MediaStore.Downloads` 取 content URI）
- `WXImageObject` → 图片分享（`MediaStore.Images` 取 content URI；`imageData` 落 MediaStore 再分享）
- 其它（网页 / 音乐 / 音乐视频 / 视频 / 小程序 / 文字）→ 拼 `title\n description\n url` 走 `text/plain` 文本分享

URL 六种提取全做：`WXWebpageObject.webpageUrl` / `WXMusicObject.musicUrl` / `WXMusicVideoObject.musicUrl` / `WXVideoObject.videoUrl` / `WXMiniProgramObject.webpageUrl` / `WXTextObject.text`，外加兜底字段扫描。

> 微信原生音乐卡片做不到（需微信开放平台备案 appId 匹配原签名）；能做到文本分享（链接可点）与图片/文件分享。
> 文件/图片走 MediaStore 而非 `file://`：酷狗 targetSdk 30，`Uri.fromFile` 会 `FileUriExposedException`。

### 分享面板去「微信状态」（ShareTrim，v1.8.2 起）

5.3.4 分享数据对象 `com.kugou.common.share.ui.ShareItem`（第三参 type，`getType()` 取值），**type=17 = 微信状态**（icon `comm_share_logo_wx_state_selector_new`，名字 `R.string.comm_share_wx_state` = 0x7f1001d1）。

构造位置：`com.kugou.framework.share.delegateImpl.v2.E()`（歌曲分享主 delegate）/ `e2.b(KGMusicWrapper)` / `implKt.PlayerSongShareDelegate.E()` / `com.kugou.android.share.countersign.delegate.f.E()` / 公共工厂 `com.kugou.framework.share.common.f.i()`。

呈现：歌曲分享面板 `d0.b1()` 里 `new ShareItemChannelListRecyclerAdapter(context, E(), listener)`；其它分享页走 `ShareItemAdapter`。

处理：hook 两个 adapter 的 `(Context, List, Listener)` 构造 + `ShareItemAdapter.setData(List)`，把 list 里 `getType()==17`（或名字含「微信状态」）的项滤掉。
日志：`sharetrim install done: hooks=3`、`share item trimmed: 微信状态 x1, left=N`。

---

### 蝰蛇音效 3D丽音Plus 解锁（EqUnlock，v1.9.0 起）

3D丽音Plus = 官方音效 id `A18`（`ViperOfficialEffect.f0()`），`h0() == -16`（`d.C("A18")` → `EQFunctionUtil.s(-16)`）。

点击「使用」的链路：`ViperOfficialHorizonAdapter$b` → `ViperMainFragment$c.b(View,int)` → `com.kugou.android.app.eq.fragment.viper.d.s("官方音效", effect)`：

- `state==2` → `q0()==1`（VIP 音效）→ `h0==-16` → `d.b0(JZI)Z` 特权闸门
  - `h0==-16` 时要求 `n90.f.q().u()==true`（杜比特权）或 `com.kugou.android.app.eq.utils.a.a(2)==10`，否则弹 FeeEqDialog 并 `return false`
- 之后 `com.kugou.android.app.eq.i.a()Z` 为 false 会 toast「当前版本不支持该音效」并 return（设备支持：策略 + AB 开关 `Support3DPlus`）

处理（只放 3D丽音Plus 一条，其它 VIP 音效不动）：

1. hook `d.b0(long,boolean,int)`：返回值 false 且 `h0==-16` → 强制 `true`
2. hook `com.kugou.android.app.eq.i.a()Z` → 恒 `true`

日志：`equnlock install done: hooks=2`、`equnlock gate open: 3D丽音Plus h0=-16`。

---

## 目录

```
app/src/main/java/com/kugou/lite/DeepSeek/
  MainHook.java        入口（onPackageLoaded → install）
  SignatureBypass.java 过签全部 hook
  AdBlock.java         去广告规则表
  VipAutoClaim.java    自动领取会员
  DownloadDecrypt.java 下载解密
  AiUnlock.java        AI 歌曲解锁
  MineDynamicTab.java  我的页第二 tab：赚钱 → 动态
  SpeedUp.java         启动/响应加速
  GuideKill.java       去首次引导
  SettingsTrim.java    精简设置页
  MineTrim.java        我的页精简
  NoFreeEntry.java     去「免」字
  NoSecondFloor.java   去下拉二楼 / 消消乐
  NoFreeListenTab.java 去免费听 tab
  NoFloatingPlus.java  去悬浮加号
  NoCards.java         发现页卡片过滤
  SearchBannerTrim.java 搜索页去主 Banner
  WxShareBridge.java   微信分享转系统分享
  ShareTrim.java       分享面板去「微信状态」
  EqUnlock.java        蝰蛇音效 3D丽音Plus 解锁
  VipPageTrim.java     我的会员 H5 精简
  NoUpdate.java        彻底禁更新
  Id3TagWriter.java    下载自动写入 ID3（封面/歌词/专辑）
app/src/main/resources/META-INF/xposed/
  module.prop  scope.list  java_init.list
```

## 编译

GitHub Actions 复用 `zxvcbn123456/build-env` 的 Android 流水线（`.github/workflows/build.yml`）：

- push main 自动触发；或 Actions → Build Module → Run workflow
- 产物：run 页面 Artifacts → `build-android-N` 里的 `app-release.apk`

本地：`./gradlew :app:assembleRelease`（需 JDK 17、Android SDK 35）。

## 日志

logcat 过滤 `com.kugou.lite.DeepSeek`：`install done: packageManager=N detectUtils=3 cmic=1 jumpBlock=1`。
