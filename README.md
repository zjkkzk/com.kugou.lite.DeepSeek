# KuGouLiteModule · 酷狗概念版模块

LSPosed / libxposed API 102 模块，目标 `com.kugou.android.lite`（酷狗概念版）。

当前版本只做**过签**（针对 5.3.4 / versionCode 11640，结构与 5.3.21 一致）。

## 过签做了什么

宿主签名校验三套（5.3.x 沿袭，5.3.4 复核坐标未变）：

| # | 位置 | 机制 | 模块处理 |
|---|---|---|---|
| 1 | `libj.so` `right_signature_or_exit` / `right_signature_or_exit_v2` | Java `PackageManager` 取签名 → MD5 → 与硬编码 `fe4a24d80fcf253a00676a808f62c2c6` memcmp；失败 `startActivity` 跳 `activity.kugou.com/voo/v-ddd50401` | PackageManager 签名换成**原版证书**（硬编码即原版 MD5）→ 正解；另拦 `ContextImpl.startActivity` 的该 URL 兜底（v2 走文件 pkcs7 直读，换签名管不到） |
| 2 | `com.kugou.framework.detect.DetectUtils` | `c(Context)` → `checkLegal(MD5)` 写标志 `a`；`e()` 读标志；`a(Context)` 跳浏览器 | `a(Context)` 短路、`e()` 恒 true、`c(Context)` 直置 `a=true` |
| 3 | `com.cmic.sso.sdk.e.u.a(Context,String)` | 一键登录 appSign 取签名 DER | 直接返回原版证书 DER（621B） |

PackageManager 覆盖：`getPackageInfo` / `getCurrentPackageInfo` / `getInstalledPackages`
全重载（含 `PackageInfoFlags` 版、`PackageInfoList` 包裹类解包），只改宿主包名的 `signatures`。

原版证书 DER：621 字节，提取自 5.3.4 APK `META-INF/ANDROIDK.RSA` 偏移 0x3c。
MD5 = `fe4a24d80fcf253a00676a808f62c2c6`（= libj.so 硬编码值）。


## 去广告（v1.1.0 起）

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


## 自动领取会员（v1.2.0 起）

`VipAutoClaim.java`：`Application.onCreate` 后起线程，沿用 5.3.21 实机通过的「零判断 + 双通道升级」。

1. 等登录：`com.kugou.common.network.y.d(Map,String)` 注入公共参数（未登录不会塞 userid/token），每 5s 探一次，最多 60 次
2. `POST https://gateway.kugou.com/youth/v1/recharge/receive_vip_listen_song`（不查本地状态，靠服务端 131001 判重）
3. `error_code==130011`（今日无听歌记录）→ 先 `POST /youth/v2/report/listen_song` `{"mixsongid":666075191}` 再重领一次
4. `status==1` 或 `error_code==131001` → `POST /youth/v1/listen_song/upgrade_vip_reward`（kugouid=userid, ad_type=1）
5. Toast 提示 + SharedPreferences(`kg_litemod_claim`) 记当天日期去重

签名不手写：每次请求前反射 `y.d(map, body)`，app 自己签，UA/Cookie 照 5.3.21 那套拼。
日志：`vip claim receive: status=.. code=.. msg=..` / `vip claim upgrade: ...`

## 下载解密（v1.3.0 起）

`DownloadDecrypt.java`：沿用 5.3.21 实机通过的两点，5.3.4 重新核过坐标。

1. `DownloadOption.h(String,int,boolean)` —— 全 APK 唯一给 `@TargetCryptType` 字段 `b` 赋值的地方；
   hook 里把第 2 个参数强制改成 1（DECRYPT），native Engine 拿到的就是解密，下载文件头变 `fLaC`。
2. `KGDirectoryManager.c(...)` / `k(...)` 的返回路径去掉密文后缀段：
   `xxx_SQ.kgm.flac` → `xxx_SQ.flac`；`.kgg/.kggs/.kgm/.kgms/.kgma/.kgv` 同族都处理（裸密文后缀 → `.flac`）。

不动 `GlobalEnv` 常量（`.kgg/.kgm` 在检测侧被大量引用，改常量会把明文当密文拦）。
日志：`downloaddecrypt install done: hooks=N`、`path suffix fixed: ... -> ...`。

## AI 歌曲下载解除（v1.3.0 起）

`AiUnlock.java`：5.3.21 实机通过的四处判断中心，5.3.4 类名一致（`SwordSwitches` 壳仍在，Xposed 入口拦截绕壳）。

| 目标 | 处理 |
|---|---|
| `Lua0.b.j(ISong)Z` | 恒 false（不是 AI 歌曲） |
| `Lua0.b.a(I,ISong)Z` | 恒 true（右键菜单全放行） |
| `queue.action.a.c(I,KGMusicWrapper)Boolean` | Boolean.TRUE |
| `queue.action.a.d(I,KGMusicWrapper)Boolean` | Boolean.TRUE |

日志：`aiunlock install done: hooks=4`。

## 我的页去赚钱入口（v1.3.1 起）

`MineEarnTab.java`：5.3.4 我的页（`MineFragment`）由 `MineFragmentTabPagerDelegate` 建两个 tab：
`e[0] = MineMainFragment`（音乐）/ `e[1] = KGFelxoWebFragment`（赚钱 H5，`t6()`）。
按钮 `kg_music_a_button`（field `f`，音乐）/ `kg_music_b_button`（field `g`，赚钱）。

| 动作 | 位置 |
|---|---|
| hook `MineFragmentTabPagerDelegate.q(Bundle)` after | ① `g` 按钮 `setVisibility(GONE)` ② `SwipeViewPage.f0()` 禁滑（fallback 写 `Q0=true`）③ `ViewPageAdapter` 的 `i`/`j` 列表缩到 1 项 + `notifyDataSetChanged()` |
| hook `MineFragment.Xd()V` | 短路 → 不显示赚钱 tab 引导动画 |

结果：我的页只剩「音乐」tab，无赚钱按钮、不能左滑到赚钱页。
日志：`mineearntab install done: hooks=2`、`mine earn tab removed`。

## 启动/响应加速（v1.3.2 起）

`SpeedUp.java`（5.3.4 坐标）：

| 目标 | 处理 |
|---|---|
| `SplashActivity.checkInterceptInitialize()Z` | 原逻辑返回 false 且 `com.kugou.common.privacy.g.e()`=已同意协议时，反射调 `gotoMediaActivity()` 并返回 true（= `key_open_app_without_splash` 旁路）→ 冷启动直落 MediaActivity，跳过闪屏初始化 |
| `q4.h(Runnable,long)` | 仅当 runnable 是 `SplashActivity$b` 时把 500ms 延迟改 0 |
| `SplashLiteGetAdConfigProtocol.l()V` | 启动期广告配置请求短路 |
| `j0.f0()Z` | 恒 true（`!v0("disableThreadPoolOpt")` 线程池优化分支） |

## 去首次引导（v1.3.2 起）

`GuideKill.java`：`MediaActivity.showGuideActivity(Z)V` 直接短路（`GuideActivity` 唯一拉起入口，`MediaActivity$r` 只在它里面被 new）。

## 精简设置页（v1.3.2 起）

`SettingsTrim.java`（v1.3.3 修正）：5.3.4 的 Preference 被混淆——没有 `getParent`，PreferenceScreen 也没有 `removePreference`，
所以 v1.3.2 用静态方法名反射删不掉。现改走实物方法（动态反射）：`PreferenceGroup.C0()`=getPreferenceCount、`B0(int)`=getPreference(i)、
`F0(Preference)`=removePreference 本体、`Preference.n()`=getKey、字段 `C`（List）兜底直删。
hook `SettingFragment.onCreate(Bundle)` after + `PreferenceFragment.onStart()` after（幂等兜底），删除：
`EPP_TICKET_KEY` / `KG_STORE_KEY` / `KG_CD_STORE_KEY` / `PUTAO_STORE_KEY`（扑淘商城）/ `UNICOM`，
整分类 `CATEGORY_KEY_7`（模式）/ `CATEGORY_KEY_8`（帮助与反馈、分享），
隐私 7 条（ST_PRIVACY_USER_SERVER / ST_PRIVACY_POLICY_SUMMARY / PRIVACY_POLICY_KEY / PRIVACY_CHILDREN_POLICY_CENTER / ST_PERMISSION_DES / ST_USER_INFO_LSIT / ST_THIRD_SDK_LIST），
**ABOUT「关于酷狗概念版」保留**。
（5.3.4 设置页仍用 `res/ab/t.xml`，与 5.3.1 同一份 key 体系）

## 我的页精简（v1.3.5 起）

`MineTrim.java`（5.3.4 坐标）：

| 目标 | 处理 |
|---|---|
| `MineMainFragment.T9()`（tab 标题 `t0 = {"音乐","AI作品","社区"}`） | hook 后数组裁到 1 项 → 只剩「音乐」 |
| `MineMainFragment.B5()`（tab 页面数组：0=NavigationFragment / 1=MineAIFragment（AI作品）/ 2=MineCommunityFragment（社区）） | 同上裁到 1 项 |
| 我的页头部卡片「福利与活动 / 会员中心」（`res/z/af0.xml`，被 `res/z/abu.xml`=kg_mine_main_fragment include；`@7f0a3379` = userMainLayout_func_content_wrapper、`@7f0a3378` = 那一行 60dp 卡片） | hook `onViewCreated` / `onResume` / `onFragmentResume` 后 `findViewById(...).setVisibility(GONE)`（代码不设这两者 visibility，不会盖回来） |

v1.3.6：加文件日志 + 兜底修复——hook `MineMainTabPagerDelegate.e(int)` 之后检查 adapter 的 `i`/`j` 列表与 tab 视图子控件数；不是 1 就重新 `C(...)` / `setTabArray(...)`，并把状态写进 `/sdcard/Download/KuGouLiteModule.log`（`minetrim T9 ...` / `minetrim B5 ...` / `minetrim afterE adapter i=.. j=.. tabChildren=..`）。

日志：`minetrim install done: hooks=5`、`mine card hidden(onViewCreated) wrapper=2140162937`。

## 去「免」字入口（v1.3.5 起）

`NoFreeEntry.java`：5.3.4 的「免」入口（首页顶部 / 我的页顶部 / 我的页免模板进度条）统一由 `ListenFreeEntry` 的 canShowEntry 开关控制，四处恒 false：

- `ListenFreeEntry.q()Z`（static @JvmStatic 桥，Sword switches1 包着）
- `ListenFreeEntry$Companion.canShowEntry()Z`
- `ListenFreeEntry$Companion.canShowEntry(Z)Z`
- `ListenFreeEntryV5HomePage$Companion.canShowEntry()Z`（首页 V5 卡片版）

日志：`nofreeentry install done: hooks=4`。

## 目录

```
app/src/main/java/com/kugoulite/module/
  MainHook.java        入口（onPackageLoaded → install）
  SignatureBypass.java 过签全部 hook
app/src/main/resources/META-INF/xposed/
  module.prop  scope.list  java_init.list
```

## 编译

GitHub Actions 复用 `zxvcbn123456/build-env` 的 Android 流水线（`.github/workflows/build.yml`）：

- push main 自动触发；或 Actions → Build Module → Run workflow
- 产物：run 页面 Artifacts → `build-android-N` 里的 `app-release.apk`

本地：`./gradlew :app:assembleRelease`（需 JDK 17、Android SDK 35）。

## 安装

1. 装模块 APK；
2. 框架（LSPosed / HKP 等）启用模块，作用域勾 `com.kugou.android.lite`；
3. 强停酷狗概念版后重开。

## 日志

logcat 过滤 `KuGouLiteModule`：`install done: packageManager=N detectUtils=3 cmic=1 jumpBlock=1`。
