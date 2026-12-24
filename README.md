# 芝麻粒-ST

[![License](https://img.shields.io/github/license/myyystone/Sesame-ST.svg)](LICENSE)
[![Latest Release](https://img.shields.io/github/release/myyystone/Sesame-ST.svg)](../../releases)
[![All Releases Download](https://img.shields.io/github/downloads/myyystone/Sesame-ST/total.svg)](../../releases)

芝麻粒-ST 是个人出于学习和技术交流目的，基于[芝麻粒-GR](https://github.com/Dragon813/Sesame-GR)（GR 2.0.4）移植重建的支付宝 / 钉钉自动化辅助模块，走 LSPosed / Xposed 框架，使用独立的包名 `io.github.stone.sesame`、独立的配置与数据目录，不与上游软件互相覆盖。

> 本项目需要 Root 并安装 LSPosed 等框架；与支付宝、蚂蚁集团、钉钉没有任何关系。使用前请先阅读 App 内「关于软件 → 免责声明」。

## 主要功能

1. **蚂蚁森林**：自动收能量、帮好友收、浇水、森林任务；支持步数复活（自动查询剩余复活次数和可复活日期，按日期逐个复活，日期清空后做任务攒次数，最多存 10 次）。
2. **多模块自动任务**：庄园、新村、农场、神奇物种、神奇海洋、运动、会员、好友等模块，均可在设置中逐项开关。
3. **钉钉贴贴浇水**：浇水、提醒，以及盲贴 / 互贴 / 核贴 / 贴情 / 应贴 / 要情等操作。
4. **多账号与切号**：自动切换账号，每个账号独立配置；支持登录保护与保活、运行调度（定时执行 / 定时唤醒）。
5. **运动步数**：自定义步数、行走路线主题、捐步与同步步数控制。
6. **AI 答题**：支持通义、Gemini 两种服务，模型名称和令牌可在设置中自行填写，并提供“测试”按钮验证。
7. **查询工具**：账号概况、好友统计等查询入口。
8. **记录与日志**：森林记录、庄园记录、其他记录、钉钉记录，异常日志 / 运行日志可导出。

## 安装与激活

1. 环境：已 Root 并安装 LSPosed（或兼容的 Xposed 框架）的 Android 设备。
2. 宿主版本：支付宝建议 v10.3.96.8100 及以上；钉钉支持 7.6.20 及以上（7.6.55、8.2.0、9.0.5、9.0.17 已重点适配）。
3. 从本仓库 [Releases](../../releases) 下载最新 APK 安装。
4. 在 LSPosed 中启用「芝麻粒-ST」，作用域勾选支付宝（`com.eg.android.AlipayGphone`）与钉钉（`com.alibaba.android.rimet`）；只用一侧时只勾对应应用即可。
5. 强制停止并重新打开支付宝 / 钉钉，模块会自动加载配置并开始执行。
6. 打开「芝麻粒-ST」主界面，标题栏显示【已激活】即表示注入成功；【未激活】时先检查作用域并重启宿主。

首次启动会先进入阅读页，需要阅读并勾选同意、输入确认文字、完成权限引导后才能进入主界面。

## 使用说明

完整的使用说明（快速开始、界面说明、各模块配置项、日志与常见问题）在 App 内查看：

**设置 → 关于软件 → 使用说明**

源码中的说明文件位于 [`app/src/main/assets/manual.md`](app/src/main/assets/manual.md)。

## 自行构建

1. 需要 JDK 17、Android SDK 34。
2. 在项目根目录执行：

   ```bash
   ./gradlew assembleRelease
   ```

3. 签名：本机存在 `app/sesame-release.jks` 时会自动使用它签名（该文件和密码属于个人私有，不随仓库公开）；不存在时会跳过签名，产出未签名包。

## 上游与参考项目

- **上游**：[芝麻粒-GR](https://github.com/Dragon813/Sesame-GR)（GR 2.0.4，本项目在其基础上移植重建，沿用 GPL-3.0 许可，保留原项目及作者的版权声明）
- **主要借鉴**：[LoveKey / Sesame-Lovesky](https://github.com/Loveskyfullmoon/Sesame-Lovesky)（部分玩法、界面与实现思路参考自该项目）
- **其他参考**：
  - TK：[LazyImmortal/Sesame](https://github.com/LazyImmortal/Sesame)
  - M：[aw1y2z/Sesame-M](https://github.com/aw1y2z/Sesame-M)
  - Xu：[yu1989324402/Xu](https://github.com/yu1989324402/Xu)
  - F：[Daqinshihuang/Sesame-F](https://github.com/Daqinshihuang/Sesame-F)
  - Y：[byff/Sesame-Y](https://github.com/byff/Sesame-Y)

使用的开源组件：Jackson（JSON）、XLog（日志）、NanoHTTPD（本机 HTTP 服务）、Android WebView（长文本展示）、Xposed / LSPosed（模块框架）；版权与许可归各自作者所有。

## 免责声明

1. 本项目是个人出于学习和技术交流目的开发、免费公开源代码的项目，与支付宝、蚂蚁集团、钉钉及其关联公司没有任何隶属、合作或授权关系。
2. 使用本项目可能不符合平台使用规则，可能带来账号功能受限、权益被收回、账号被临时或永久限制等后果，是否使用及是否开启某项功能由你自行决定，后果自负。
3. 作者没有服务器，不收集、不保存、不上传你的账号信息、好友、能量、任务记录等数据；配置、日志与统计只保存在手机本地。主动使用在线功能（如测试 AI 答题）时，题目文字会发送给你自行填写的第三方 AI 服务，由你与该服务的约定处理。
4. 完整免责声明见 App 内「关于软件 → 免责声明」及仓库内相关说明。

## 问题反馈

- 优先在 GitHub [Issues](../../issues) 提交，按模板填写版本、系统版本、复现步骤和日志。
- 也可以发邮件至：mystonest@126.com

## 开源许可

本项目按 [GPL-3.0](LICENSE) 许可开源。转载、修改、分发请遵守该许可证，保留原作者版权声明与许可证全文。
