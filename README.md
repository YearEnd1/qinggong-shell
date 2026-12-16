# 轻·zzuli 公开版

为郑州轻工业大学校园生活开发的非官方 Android 客户端。使用 Kotlin 和 Jetpack Compose，支持 Android 8.0 及以上系统。

[反馈问题](https://github.com/YearEnd1/qinggong-shell/issues/new/choose) · [查看版本](https://github.com/YearEnd1/qinggong-shell/releases) · [GPL-3.0-only](LICENSE)

## 功能

- 在首页查看校园资讯和宿舍用电，手动刷新余额。金额换算会标明估算值。
- 在智慧教学同步或导入课表，设置上课提醒和连堂课程合并。
- 浏览综合信息、一网通办和个人消息，收藏常用服务。
- 支持浅色和深色界面。通过设置查看版本、检查更新、反馈问题和分项清理缓存。

学校业务的可用性取决于校园账号权限、网络和官方服务状态。项目由社区独立维护，与学校及相关服务商没有隶属关系。

## 账号与隐私

登录和业务办理通过学校或相应服务商的页面完成。仅使用本人有权访问的账号与服务。

- 校园卡和宿舍购电入口需在「个人中心 → 设置 → 通用设置 → 缴费」中手动配置，支持粘贴本人入口或用系统文件选择器关联本人配置。该仓库不包含个人版模块或本地签发逻辑。
- 手动保存的入口由 Android Keystore 和 AES-GCM 保护，优先于关联文件。用电记录保存在应用私有偏好文件中，未单独加密。退出时清理本机账号关联数据，保留自行导入的源文件。
- 打开「版本更新」时，应用仅向 GitHub 查询公开发布信息，不附带学校登录凭据。不会自动安装 APK。
- [GitHub Issues](https://github.com/YearEnd1/qinggong-shell/issues) 对所有人可见。请先遮盖截图中的个人信息，不要提交密码、学号、验证码、二维码、Cookie、个人链接或配置文件。

## 本地构建

准备 JDK 21、Android SDK 35 和 Build Tools 35.0.0，设置 `JAVA_HOME` 和 `ANDROID_HOME`。在仓库根目录执行以下命令，Windows 下用 `.\gradlew.bat` 替换 `./gradlew`。

```sh
./gradlew :app:testShellDebugUnitTest :app:assembleShellCompact
```

包名为 `org.miniworks.qinggong.kt.shell`。测试包输出到 `app/build/outputs/apk/shell/compact/app-shell-compact.apk`。Compact 使用开发签名，仅供本地测试。分发构建请使用 Release 和自己的签名密钥，勿提交密钥文件。

正式分发使用 `shellRelease`，并把自有签名密钥放在仓库外，通过环境变量传入。缺少这些环境变量时仍可构建未签名 Release：

```sh
export QINGGONG_RELEASE_STORE_FILE=/path/to/qinggong-release.p12
export QINGGONG_RELEASE_STORE_PASSWORD=...
export QINGGONG_RELEASE_KEY_ALIAS=...
export QINGGONG_RELEASE_KEY_PASSWORD=...
./gradlew :app:testShellDebugUnitTest :app:assembleShellRelease
```

签名后的 APK 位于 `app/build/outputs/apk/shell/release/`。密钥及其密码请离线备份，不要提交到 GitHub 或放进 Release。

`tools/check-*.cjs` 提供离线页面测试。部分用例需要 Node.js、playwright-core 和 Chrome，使用 `CHROME_PATH` 指定浏览器。PowerShell 7 下可运行 `./tools/check-package.ps1 -Apk <文件路径>` 检查 APK 签名、对齐和常见敏感标记。

## 版本与许可

版本号和构建号在 [app/build.gradle.kts](app/build.gradle.kts) 中维护。发布时递增构建号，为 GitHub 正式 Release 使用 `v主版本.次版本.修订号` 格式的标签。应用不提示安装草稿或预发布版本。

本项目原创代码采用 [GNU General Public License v3.0 only](LICENSE) 授权。第三方依赖和 Gradle Wrapper 沿用各自的许可证。学校名称、标识和第三方服务内容的权利归各自权利人所有。
