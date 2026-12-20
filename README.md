# ScriptHub · Android 浏览器脚本增强

[![Android CI](https://github.com/YJ-Lazy/ChromeXt_all/actions/workflows/android.yml/badge.svg?branch=master)](https://github.com/YJ-Lazy/ChromeXt_all/actions/workflows/android.yml)
![LSPosed](https://img.shields.io/badge/Hook-LSPosed-blue)

基于 [ChromeXt](https://github.com/JingMatrix/ChromeXt) 开发的 Android 浏览器用户脚本增强模块，支持夸克 UC/U4 内核及 Chromium 浏览器，并提供独立的脚本管理 APP。

**LSP 开发版已迁移至现代 libxposed API 102，要求框架支持 API 102（Android 8.0+）。模块 APP 无需单独授予 Root 权限，Root 仅用于可选增强日志读取。旧版 API 82 框架不再适用于此构建。独立 Zygisk 版仍在 zygisk-standalone 分支。**

[下载正式版 APK](https://github.com/YJ-Lazy/ChromeXt_all/releases/latest) · [构建产物（Actions）](https://github.com/YJ-Lazy/ChromeXt_all/actions/workflows/android.yml) · [问题反馈](https://github.com/YJ-Lazy/ChromeXt_all/issues) · [上游英文文档](README.upstream.md)

## v4.2 更新内容

- 修复模块资源读取失败及 GM.js、Local 初始化异常，恢复用户脚本运行。
- 修复跨进程脚本策略同步，保留按浏览器启停配置。
- 优化 Chrome 菜单资源加载及异常回退。
- 优化夸克 UC/U4 脚本注入时序，减少漏注入和重复执行。
- 增加 Eruda 初始化结果及网页脚本管理器握手诊断。
- 保留新版 UI、批量导入导出及独立模块日志。

基于 4.1.3 修复代码，已收到真机脚本生效反馈。其他浏览器、完整 GM API、Eruda 和网页脚本管理器仍需进一步验证。

本次发布 Debug 签名 APK。覆盖安装前建议备份脚本；若签名不同，可能无法直接覆盖安装。更新后请强制停止目标浏览器再打开。

## 主要功能

- 用户脚本安装、匹配与执行，沿用 ChromeXt 的 GM API。
- 夸克专用悬浮菜单、原生脚本管理及 JavaScript 调试入口。
- Chromium 浏览器菜单集成及 Eruda 网页调试（视内核兼容性而定）。
- APP 内统一查看、搜索脚本及源码，按浏览器分配和启停。
- APP 内通过脚本链接导入，支持 Greasy Fork、ScriptCat、GitHub；普通网站可跳转搜索适用脚本。
- 跨浏览器脚本源码同步，各浏览器的 GM 数据独立保存。
- 自动发现浏览器，按内核特征尝试适配。
- 独立模块日志与可选 Root 增强诊断，支持复制、分享及删除本地日志。
- 原生管理界面，支持系统深色模式。

## 浏览器兼容性

| 浏览器 | 当前适配状态 |
| --- | --- |
| 夸克 10.15.0.1125 | Android 16 真机已验证基础注入、脚本安装及菜单 |
| Chrome 158.0.8127.92 | Android 16 真机已验证模块运行、脚本安装、配置通信及独立日志 |
| Brave、Kiwi、Vivaldi 等 | 继承 Chromium 适配，具体版本待验证 |
| Edge、三星浏览器等 | 尝试 Chromium 动态适配 |
| Via 等 | 尝试通用 WebView 适配 |
| 小米、360 浏览器 | 保留原有专用适配路径 |
| UC、QQ 浏览器 | 待验证 |
| Firefox | 暂无 Gecko 专用适配 |

不限制为单一浏览器版本。开放作用域不代表所有浏览器都已兼容；不同版本和内核的实际功能以测试结果为准。上述真机验证不代表全部 GM API、所有脚本或调试功能均已通过测试。

## 安装与使用

1. 确保设备已安装并启用 LSPosed。
2. 前往 [Releases](https://github.com/YJ-Lazy/ChromeXt_all/releases/latest) 下载正式版 APK，或从 [Android 构建](https://github.com/YJ-Lazy/ChromeXt_all/actions/workflows/android.yml) 获取测试产物（可能需要登录 GitHub）。未签名 APK 需自行签名。
3. 安装模块，在 LSPosed 中启用并勾选需要使用的浏览器。
4. 强制停止目标浏览器，再重新打开。
5. 通过 浏览器菜单或夸克悬浮入口安装用户脚本。
6. 打开 ScriptHub APP 管理脚本及浏览器配置，重新加载网页使配置生效。

无需为系统或 System UI 启用模块。本项目不承诺支持免 Root 框架或内嵌 APK 方案。

## APP 导入脚本

打开 APP → 导入脚本，输入 HTTPS 脚本链接或脚本详情页，解析后查看元数据、权限及源码，确认并分配目标浏览器。输入普通网站可跳转 Greasy Fork 搜索适用脚本。当前下载上限为 5 MiB，暂不支持覆盖更新已有脚本。

## 脚本备份与恢复

APP 内选择导出脚本，支持多选及全选；单个导出为 `.user.js`，多个导出为 ScriptHub JSON 备份。导入脚本支持网址及本地文件多选，恢复时跳过重复或无效脚本，默认不启用。备份仅包含源码，不包含 GM 数据或浏览器分配设置。单次备份上限 16 MiB，单脚本导入上限 5 MiB。

## 跨浏览器脚本管理

在浏览器 A 安装脚本并加载网页，使脚本同步到 APP；在 APP 中选择该脚本，分配给浏览器 B 并启用。浏览器 B 下次页面注入时尝试导入并执行匹配的脚本。

当前同步为基础实现：单次源码传输约 5 MiB；启停在下次注入时生效；源码版本冲突、统一编辑删除和浏览器菜单状态同步仍待完善。

## 日志与适配反馈

在 APP 内打开 **日志**：

| 操作 | 说明 |
| --- | --- |
| 刷新 | 读取模块独立保存的日志，不申请 Root |
| Root 增强读取 | 可选；合并模块日志、Logcat 与 LSPosed 原始日志，需要 Root 授权 |
| 一键复制适配日志 | 复制设备版本、模块版本及当前显示的日志 |
| 分享日志 | 分享当前诊断内容 |
| 删除日志 | 删除模块自己的日志文件，不清除系统或 LSPosed 原始日志 |

独立日志通信已收到 Chrome 真机成功反馈；拒绝 Root 后的完整回归及 Root 增强读取仍需进一步确认。若独立日志为空，请检查作用域、重启浏览器，必要时使用 Root 增强读取或从 LSPosed 管理器导出日志。

提交 [Issue](https://github.com/YJ-Lazy/ChromeXt_all/issues) 时请附上浏览器名称及版本、Android 和 LSPosed 版本、复现步骤及适配日志。分享前请移除敏感网址和个人信息。

## 开发与构建

使用 JDK 21：

```bash
./gradlew app:assembleDebug
./gradlew app:assembleRelease
```

Windows 使用 `gradlew.bat`。构建及产物以 [GitHub Actions](https://github.com/YJ-Lazy/ChromeXt_all/actions) 为准。

当前脚本运行引擎仍为 ChromeXt；Violentmonkey 上游构建验证属于迁移研究，并非已完成 Android 运行时移植。

## 开源致谢

- [ChromeXt](https://github.com/JingMatrix/ChromeXt)
- [Violentmonkey](https://github.com/violentmonkey/violentmonkey)
- [Eruda](https://github.com/liriliri/eruda)
- [LSPosed](https://github.com/LSPosed/LSPosed)

[项目许可证](LICENSE) · [Violentmonkey MIT 许可证](third_party/violentmonkey/LICENSE) · [原版 README](README.upstream.md)

原版文档中的安装及兼容性说明不代表本项目的支持承诺。


## WebUnlock 独立网页访问（夸克）

夸克 CX 悬浮菜单 → **独立网页访问** → 输入原始 HTTP(S) 地址。使用独立的 Android 系统 WebView 在夸克内显示网页，不自动改变原标签页导航。顶部「脚本」菜单提供脚本管理、安装当前脚本、Eruda 控制台、JavaScript 回调测试及刷新；点击地址可输入新网址。

独立入口复用夸克的 ChromeXt 脚本数据库、启停与匹配规则、GM bootstrap、原生回调队列和 GM 数据存储。页面成功加载后注入，状态栏显示桥接与注入结果。证书校验、系统 Safe Browsing、混合内容限制保持开启。独立入口与原生 UC/U4 网页使用不同内核和 Cookie 容器；严格 document-start、子框架注入、多窗口及依赖 CDP 的 GM API 仍需专项验证。源码适配和 CI 编译不代表已完成真机验证。

### 夸克 CX 悬浮入口

- 短按：打开原有功能菜单。
- 长按至震动（系统触感开启时），保持按住即可拖动；松手后保存位置。
- 支持左右及上下自由移动，限制在当前可见窗口内；旋转屏幕或切换标签页时按比例恢复位置。


### Google Chrome 悬浮窗及设置

Stable / Beta / Dev / Canary 的主浏览器 Activity 默认显示 CX 浮窗，长按拖动、短按菜单；离开浏览器页面时关闭。Chrome 设置 → 开发者选项保留原生页面，不注入任何扩展控件；CX 悬浮菜单和支持的 Chrome 三点菜单提供独立 ChromeXt 设置。扩展对话框可启用/关闭悬浮窗、重置位置，管理脚本存储、控制台及书签；原生跟踪和关闭开发者选项仍由 Chrome 管理。若未显示开发者选项，可尝试在关于 Chrome 中连续点击版本号。原生菜单保留；当前标签无法可靠识别时，不执行页面脚本，请使用原生菜单。


夸克与 Google Chrome 共用的悬浮入口采用 ScriptHub APP 自身的启动器图标；资源读取失败时回退到 CX 文字按钮，原有长按拖动与位置记忆保持不变。


### Chrome 开发者选项闪回修复
不再 Hook Google Chrome 的 DeveloperSettings Fragment 生命周期或 WindowInsets；暂时停用扩展手势覆盖以隔离冲突。扩展设置由悬浮菜单或支持的 Chrome 三点菜单进入，保留 APP 悬浮图标、拖动和位置记忆。无需清除浏览器数据。


## 浏览器增强（实验性）

### 网络直连（MSL，4.2 测试构建 34）

在「增强」里单独开启「网络直连（关闭 MSL，实验性）」，强制停止并重开夸克。在原标签页访问可信的测试地址。首次对比请关闭 Foxy、网址限制选项和其他同类模块。关闭本选项并重启夸克即可恢复。此选项可能影响加速、连通性和风险提示，默认关闭，导入备份不会自动开启。

- 夸克 10.15.0.1125 的 DEX 中，Foxy 参与加速判断，MSL 主开关由 UNet 构建器单独设置。模块只调整构建器的 MSL 布尔参数，保留原生初始化、原标签页和脚本注入。不改动证书校验，不写入网址策略、拦截页或扫描缓存。
- 「查看适配状态」显示接口签名、当前进程调用与改写次数，以及初始化结束时读取的构建器参数。参数关闭不保证网址可访问。可在状态弹窗刷新和复制结果。诊断不采集网址。
- 仅在构建器和原生开关接口签名匹配时安装，策略接口仅做兼容性检查。签名不匹配时保持宿主行为。未观察到初始化时可重新扫描，再冷启动复测。其他夸克版本需真机验证。

### 网页直连（UC/U4 Foxy，实验性测试）

新增独立、默认关闭的「网页直连」开关。参考 [MT 论坛线索](https://bbs.binmt.cc/thread-173584-1-1.html) 并复核夸克 10.15.0.1125 原始 DEX：`key_not_wifi_foxy_address` 是非 Wi-Fi 的代理地址配置，并非 URL 安全检测方法。模块只控制 UNet 中 Wi-Fi/移动网络代理的启用值，以及 WebCore 的 `UCProxyWifi` / `UCProxyMobileNetwork` 布尔配置，不清空 WebCore 初始化、修改代理地址、证书验证或网址安全判断。

在「增强」中开启网页直连，保持已有网址限制检测开关关闭以独立验证，再强制停止并重启夸克。关闭直连后同样需重启以重建原生网络状态。可能影响网页加速及网络连通性；若异常，关闭此开关并重启。未知版本通过 DexKit 在后台校验双层唯一目标，首次扫描后需重启；未匹配时不修改，运行状态和网页拦截日志会报告安装及命中情况。Hook 命中不代表已验证流量直连或页面访问成功。


APP 底栏「增强」、夸克 CX 菜单及支持的夸克原生设置页均可进入增强配置。新增功能默认关闭，配置跨进程同步；关闭网址限制检测开关可停止模块对原生检测的干预，必要时重新加载页面或重启浏览器。独立网页访问仍保留 TLS 验证及系统 Safe Browsing。该开关不保证覆盖全部夸克或网络层检测。

- DexKit 动态定位 CMS 目标、APK 指纹缓存、唯一匹配校验、后台扫描、手动重新扫描；其他动态目标仍需逐步适配。
- 推广弹窗：限定已识别的 CMS 营销资源及特定夸克会员推广页面，不提供通用广告规则引擎。网页规则依赖前端指纹，变更时不修改页面。
- 下载：兼容的 UC/U4 下载回调及独立 WebView 可选择系统下载（不转发登录凭据）；网盘专用下载任务暂未适配。未捕获到原生下载回调时仍需保留原生方式。
- 新增 Hook 分组、去重、回滚、运行状态、增强配置备份/恢复、可选主线程延迟监测；增强模块与脚本执行隔离。

参考项目：PureQuark（AGPL-3.0，架构与功能契约研究）、Squema Hook（GPL-3.0）、QuarKill（界面及配置研究）。新增实现须保持原项目 GPL-3.0 发行义务。上述实验性功能须经 CI 与真机验证；不能将 Hook 已安装视为已实际生效。

开启网页推广过滤及下载增强后建议强制停止并重开夸克，以便捕获原生初始化回调。适配状态区分近期心跳与历史状态、签名校验与实际命中；已尝试注入网页不等同于推广弹窗过滤成功。手动扫描同时检查设置页、UC/U4 网页、推广注入、下载接口签名。


### 增强配置持久化与入口修复（4.2 / 31）

模块 APP 保存的增强配置通过 LSPosed 共享配置向夸克发布，同时保留原 IPC 和浏览器私有缓存。IPC 离线不会清空普通功能配置；浏览器内普通功能修改可保存在本地，服务恢复后按修改时间同步，较新的模块 APP 设置优先。已有网址限制开关在服务离线时保留显示的保存值，但不启用实际干预，关闭仍可保存。增强设置显示来源、待同步和连接状态，详细适配状态独立展示。夸克悬浮菜单仅保留「独立网页访问」和「浏览器增强与适配」两个不同功能的入口。独立网页访问及其脚本执行保持原实现。
