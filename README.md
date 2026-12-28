# Dcard Lite

个人使用的非官方 Android 阅读客户端。支持订阅看板、热门和最新、搜索、正文与留言、媒体浏览和保存。包名为 `com.dcard.lite`，最低 Android 10，编译与目标 API 均为 37。仅在有权访问、保存的内容上使用。

## 查看发帖人主页

在文章标题下方点击「作者：昵称」即可查看该身份发布的帖子。昵称为空时显示「查看作者主页」，匿名或没有 personaUid 的文章不显示入口。主页使用文章提供的昵称，不额外请求个人资料。

置顶帖和普通帖按接口顺序显示，同一帖子只显示一次。滑到底部自动翻页，也可点列表末行加载、重试或继续被打断的翻页；接口返回空页但仍有 nextKey 时会自动接续下一页。右下角刷新会重新获取第一页。点帖子进入详情，长按复制；作者主页的底部状态长按可复制最近一次响应（含 HTTP 状态），用于排查。开启「返回不重载」时，逐层返回会复用原页面和阅读位置；离开时尚未加载完的留言可点刷新补齐。

通过现有 Session 请求 `v2/personae/{personaUid}/posts`，NSFW 参数默认 true。离线测试样例位于 [author-pages.json](app/src/test/resources/author-pages.json)。

## 看板

内置看板「工作」使用官方别名 `job`（对应网页 `/f/job`）。看板列表会记录最近一次请求的路径、HTTP 状态与响应片段；列表为空时底部提示「暂无帖子（长按复制诊断）」，长按可复制用于排查。

作者主页和看板仅在当前页面内存中保留最近一次请求的诊断。长按列表底部状态，预览后可选中文字或点「复制全文」。响应最多截取前 4000 个字符，常见令牌字段会遮盖，不记录请求头。分享前请检查昵称、帖子正文及其他个人信息。

## 首次安装与更新

1. 打开 [Actions Secrets](https://github.com/Matchout/dx/settings/secrets/actions)，新增仓库密钥 `SIGNING_KEY`。使用密码管理器生成至少 32 个独立随机字符，不要加引号、前后空格或换行。单独备份，避免与其他应用共用。
2. 在 [Build Dcard Lite](https://github.com/Matchout/dx/actions/workflows/main.yml) 选择 Run workflow，分支为 main。添加 Secret 本身不会触发构建。
3. 成功后从页面底部 Artifacts 下载 DcardLite 压缩包，解压安装 APK。未配置密钥时只运行检查，无正式附件。密钥格式错误时签名会失败。
4. 从 2.0.15 切换时，先确认可以重新登录，再卸载旧版，安装新版。卸载会清除应用内数据。日后保持同一密钥、包名及更高版本号，即可覆盖更新。

每次有代码推送至 main 也会执行构建。从 #22 起版本名为 2.1.（运行序号减 2），版本号为 98 加运行序号。#20 和 #21 仅验证旧版本覆盖安装。不要删除并重建工作流计数。发布前比对日志中的证书 SHA-256。APK 文件哈希随版本变化属于正常现象。

## 同签名恢复包

2.0.15-restore 从原版源码构建，使用当前签名和递增的版本号，保留旧版 targetSdk 34、原始登录和媒体处理。与 2.1.21 二选一，不能并存。重新登录后可使用旧版功能。原版没有加密令牌存储，错误信息可能含敏感内容。请勿转发登录页面截图或完整错误。

## 版本回退

[原始源码](https://github.com/Matchout/dx/tree/rollback/v2.0.15) · [原始 APK](https://github.com/Matchout/dx/releases/download/v2.0.15/DcardLite-v2.0.15.apk) · [构建 #15](https://github.com/Matchout/dx/actions/runs/52065660188)

回退时卸载新版，再安装上述 Release 附件。保留分支供比对，重新构建旧工作流会生成不同的临时签名。旧版仍有原有登录和内存限制。

- 原始 APK SHA-256 为 `4f251a16b654fa3e52cc4681fb07e08cbda504e471bcf9be56f6751d492800cc`
- 原始证书 SHA-256 为 `e27cdb074d693d6b396890a4b2e215042f30f060d9faa53ef9bbb30ae1e3578e`

## 刷新和回到顶部

右下角的蓝色按钮刷新当前页面。首页更新追踪看板，看板保留热门或最新排序，搜索结果按已提交的关键词刷新。列表刷新成功后回到首条，文章刷新正文与留言并尝试保留原滚动位置。刷新期间按钮旋转，重复点击不会再次发起请求。

向下浏览后，刷新按钮上方出现独立的回顶按钮。点它只滚动到顶部，保留已加载内容。键盘弹出时隐藏悬浮按钮。

## 媒体验证

提交消息带有 `[media-test] [verify-upgrade]` 时，在独立的 Debug 应用中用本地生成的测试图片、MP4、HLS 和 DASH 片段检查翻页、居中及首帧。测试活动及样例不会打包进正式版。安装时选择 DcardLite 开头的正式构建产物。

## 维护入口

| 文件 | 职责 |
| --- | --- |
| [MainActivity](app/src/main/java/com/dcard/lite/MainActivity.java) | 页面、返回栈、登录界面与媒体交互 |
| [Session](app/src/main/java/com/dcard/lite/Session.java) | 授权、刷新及 API 请求 |
| [Vault](app/src/main/java/com/dcard/lite/Vault.java) | 用 Android Keystore 保护本地会话 |
| [Policy](app/src/main/java/com/dcard/lite/Policy.java) | 回调与图像采样规则 |
| [Feed](app/src/main/java/com/dcard/lite/Feed.java) | 搜索及看板分页和 RecyclerView 复用 |
| [RequestScope](app/src/main/java/com/dcard/lite/RequestScope.java) | 页面关闭和重新搜索时取消旧请求 |
| [Gallery](app/src/main/java/com/dcard/lite/Gallery.java) | 保存到系统相册及失败清理 |
| [构建流程](.github/workflows/main.yml) | 单元测试、R8、证书校验与产物上传 |
| [签名脚本](ci/sign.py) | 从仓库密钥生成固定的应用签名身份 |

本地使用 JDK 21、Gradle 9.5.0、Android SDK 37 和 Build Tools 37.0.0，运行 `gradle :app:testDebugUnitTest :app:assembleRelease`。本地生成未签名 Release。正式签名只在 Actions 的独立签名步骤执行。签名脚本的派生参数、证书字段和算法必须保持兼容。测试向量公开，仅限临时校验，禁止用作真实密钥。

## 使用边界

- 2.1.20 恢复 2.0.15 的客户端认证、授权参数和第三方 Cookie。授权范围含写入等非阅读权限，请在授权前确认。旧客户端认证信息随 APK 分发，不能视为私密凭据。应用签名密钥与登录凭据相互独立。
- 2.1.21 恢复旧版 JavaScript 接口并限制顶层页面，接口无法独立识别子框架来源。该通道兼容缺失 state 的旧消息，若传入不匹配的 state 则拒绝。URL 回调仍校验完整地址及 state。登录兼容性需用真实账号确认。
- 登录失败时点“复制登录诊断”，只复制当前尝试最近 12 条固定提示和 HTTP 状态码。A 表示初始化，W 表示网页，B 表示回调，T 表示令牌交换，K 表示本地保存。诊断不自动上传。无需提供 Cookie、授权码、令牌或完整网址。
- 清除登录态会删除本地凭据、WebView Cookie 和站点存储，保留设置。不会撤销服务器上的其他登录，也不会删除已保存的媒体。
- 点任意图片进入全屏，左右滑动浏览当前正文或当前留言的图片。单击隐藏工具栏，双击或双指缩放，放大后拖动查看。点“图片信息”展开 EXIF。图片预览由 Glide 加载。大图和 EXIF 查看按候选地址尝试，每份压缩图片上限 16 MiB，超出时可能使用较小版本。保存的图片可能包含位置等 EXIF 信息。
- 点视频封面打开应用内播放器。支持 MP4、WebM、HLS、DASH，需服务端提供可访问的视频地址和设备支持的编码。外部网页嵌入、受保护的内容和无法解析的地址可能无法播放。视频保存仍仅支持直链。保存中点击进度可取消。图片位于 Pictures/DcardLite，视频位于 Movies/DcardLite。后台保存依赖应用进程，未提供断点续传。
- [变更记录与真机检查](CHANGELOG.md)
