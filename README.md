# ScriptHub · Android 浏览器脚本增强

[![Android CI](https://github.com/YJ-Lazy/ChromeXt_all/actions/workflows/android.yml/badge.svg?branch=master)](https://github.com/YJ-Lazy/ChromeXt_all/actions/workflows/android.yml)
![LSPosed](https://img.shields.io/badge/Hook-LSPosed-blue)

基于 [ChromeXt](https://github.com/JingMatrix/ChromeXt) 开发的 Android 浏览器用户脚本增强模块，支持夸克 UC/U4 内核及 Chromium 浏览器，并提供独立的脚本管理 APP。

**LSP 开发版已迁移至现代 libxposed API 102，要求框架支持 API 102（Android 8.0+）。模块 APP 无需单独授予 Root 权限，Root 仅用于可选增强日志读取。旧版 API 82 框架不再适用于此构建。独立 Zygisk 版仍在 zygisk-standalone 分支。**

[下载正式版 APK](https://github.com/YJ-Lazy/ChromeXt_all/releases/latest) · [构建产物（Actions）](https://github.com/YJ-Lazy/ChromeXt_all/actions/workflows/android.yml) · [问题反馈](https://github.com/YJ-Lazy/ChromeXt_all/issues) · [上游英文文档](README.upstream.md)

## v4.2 更新内容

构建 38 在「仓库」中增加「自定义」，支持保存多个来源、单独筛选和按需加入综合搜索。

构建 37 将底栏右侧「刷新」改为「仓库」，支持在线搜索、按来源筛选、翻页及预览导入。点按脚本库顶部 ScriptHub 仍可刷新本地配置。

构建 36 更新脚本库、浏览器和日志界面，采用 iOS 风格的分组列表，支持系统深色模式。按启用状态筛选脚本，点按条目展开分配与源码操作。顶部滑杆图标设置左右滑动手势，点按 ScriptHub 可查看共享配置状态。

构建 35 将夸克适配精简为用户脚本和日志功能。网页导航、网络设置与下载由浏览器或其他模块处理。APP 底栏恢复「刷新」，「日志」中可查看脚本匹配数量、注入结果和控制台错误。更新后请强制停止并重新打开夸克。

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

## 在线仓库

打开「仓库」浏览热门内容，输入关键词后点放大镜或键盘搜索键。综合搜索会把关键词发给 Greasy Fork、脚本猫、OpenUserJS、GitHub 和 GitLab。横滑来源栏可单独查询，Sleazy Fork 仅在主动选中时请求。本地脚本搜索内容不会自动发送。

- 点按脚本可看原网页，也可选择「预览导入」查看源码、匹配规则与权限，确认后才保存。
- GitHub、GitLab 查询带 userscript 主题的公开项目。点「查看脚本」查找默认分支中的 `.user.js`。GitLab 最多读取前 500 个目录项，大型仓库和没有对应标签的项目可从「站点目录」继续查找。
- 搜索结果受站点收录、访问限制和页面变化影响。点按异常提示可查看来源和重试。「站点目录」也提供其他 GitHub 主题、Gist、Userscript.Zone 及手机脚本合集的网页入口。

### 自定义来源

在「仓库 → 自定义」输入名称和 HTTPS 地址。保存后自动打开该来源，长按对应标签可编辑或删除，删除来源会保留已导入的脚本。来源仅保存在本机，默认不参与综合搜索。

- 支持公开 GitHub、GitLab 项目主页（如 `https://github.com/examplecode/useful-user-scripts`）、单个 `.user.js` 链接、带此类链接的静态网页和 JSON 列表。项目主页会读取默认分支中的用户脚本。
- 静态列表按名称和简介在本地筛选。搜索接口可用 `https://example.org/scripts?q={q}&page={page}` 这样的模板，`{q}` 会发送编码后的关键词，`{page}` 从 1 开始。不带页码的来源只在第一页查询。请勿在地址中放入密码或密钥。
- JSON 支持数组，也支持放在 `scripts`、`items`、`results` 或 `data` 下的数组。每项可为链接字符串或以下格式的对象，相对链接以列表地址为基准。导入前请核对下载地址、源码和权限。

```json
[
  {"name": "阅读助手", "description": "阅读模式", "url": "./reader.user.js"}
]
```

## APP 导入脚本

点按脚本库右上角的「＋」，选择「网址导入」，输入 HTTPS 脚本链接或脚本详情页，解析后查看元数据、权限及源码，确认并分配目标浏览器。输入普通网站可跳转 Greasy Fork 搜索适用脚本。当前下载上限为 5 MiB。网址导入遇到同标识脚本时可确认更新。

## 脚本备份与恢复

点按顶部向上箭头导出脚本，支持多选及全选；单个导出为 `.user.js`，多个导出为 ScriptHub JSON 备份。导入脚本支持网址及本地文件多选，恢复时跳过重复或无效脚本，默认不启用。备份仅包含源码，不包含 GM 数据或浏览器分配设置。单次备份上限 16 MiB，单脚本导入上限 5 MiB。

## 跨浏览器脚本管理

在浏览器 A 安装脚本并加载网页，使脚本同步到 APP；在 APP 中选择该脚本，分配给浏览器 B 并启用。浏览器 B 下次页面注入时尝试导入并执行匹配的脚本。

当前同步为基础实现：单次源码传输约 5 MiB；启停在下次注入时生效；源码版本冲突、统一编辑删除和浏览器菜单状态同步仍待完善。

## 日志与适配反馈

在 APP 内打开 **日志**：

| 操作 | 说明 |
| --- | --- |
| 刷新 | 读取模块独立保存的日志，不申请 Root |
| Root 读取 | 可选；合并模块日志、Logcat 与 LSPosed 原始日志，需要 Root 授权 |
| 复制适配日志 | 复制设备版本、模块版本及当前显示的日志 |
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


## 夸克 CX 悬浮入口

- 短按打开脚本管理、安装当前脚本、开发者控制台、JavaScript 执行测试和网页脚本管理。
- 长按至震动（系统触感开启时），保持按住即可拖动；松手后保存位置。
- 支持左右及上下自由移动，限制在当前可见窗口内；旋转屏幕或切换标签页时按比例恢复位置。


### Google Chrome 悬浮窗及设置

Stable / Beta / Dev / Canary 的主浏览器 Activity 默认显示 CX 浮窗，长按拖动、短按菜单；离开浏览器页面时关闭。Chrome 设置 → 开发者选项保留原生页面，不注入任何扩展控件；CX 悬浮菜单和支持的 Chrome 三点菜单提供独立 ChromeXt 设置。扩展对话框可启用/关闭悬浮窗、重置位置，管理脚本存储、控制台及书签；原生跟踪和关闭开发者选项仍由 Chrome 管理。若未显示开发者选项，可尝试在关于 Chrome 中连续点击版本号。原生菜单保留；当前标签无法可靠识别时，不执行页面脚本，请使用原生菜单。


夸克与 Google Chrome 共用的悬浮入口采用 ScriptHub APP 自身的启动器图标；资源读取失败时回退到 CX 文字按钮，原有长按拖动与位置记忆保持不变。


### Chrome 开发者选项闪回修复
不再 Hook Google Chrome 的 DeveloperSettings Fragment 生命周期或 WindowInsets；暂时停用扩展手势覆盖以隔离冲突。扩展设置由悬浮菜单或支持的 Chrome 三点菜单进入，保留 APP 悬浮图标、拖动和位置记忆。无需清除浏览器数据。
