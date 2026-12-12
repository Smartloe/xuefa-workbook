# 学法减分练习册 · Android 离线版 v3.4.2

原生 Android 应用：**Kotlin + Jetpack Compose + Material 3**，本地 OCR + 本地题库；仅检查更新时联网。

## 功能

- 拍照搜题：系统相机 → 本地 OCR → 本地检索
- 相册搜题：从相册选择截图/照片
- 文字搜题：题干 + A/B/C/D 选项手动输入
- 9183 题内置 SQLite 题库，2070 张题目配图（440px WebP）
- 答案按你输入的选项顺序重排，并给出选项文字
- 题干/选项里的 `${文件名.jpg}` 占位符在显示层自动隐藏，配图仍正常显示
- 显示仓库答案、复核状态、校订说明、低置信度提示
- GitHub 13,490 条哈希索引兜底：App 无匹配时可按题干哈希命中仓库答案与来源
- 深色模式、边到边、原生 Material 3 组件
- Android 12 原生 SplashScreen 启动动画：放大镜描边、三角缩放、图标淡出
- 底部导航：搜题 / 我的
- 搜索历史、收藏、错题本（本地保存）
- 结果一键收藏、加入错题、分享答案卡片
- 拍照/相册选图后支持拖动框选题目区域
- 字号调节（90% / 100% / 115% / 130%）
- 新图标（用户提供的 SVG，已生成自适应图标）
- 练习模式：顺序 / 随机 / 模拟考试（随机 20 题，每题 60 秒，超时自动跳题）
- 练习计时、暂停/继续、退出确认；切到其他页自动暂停并保留进度
- 题型徽章：单选题 / 多选题 / 判断题（搜索、练习、批量、历史、收藏/错题、分享卡片）
- 练习中切到后台、按返回键都会先暂停；退出确认期间计时暂停
- 题库选择显示题数；多选题提示“可选择多个选项”
- “我的”改为入口卡片：搜索历史、收藏、错题本分别进入独立子页面
- 错题本按最近答错时间排序，显示答错次数和最近时间；题目详情页含选项/答案/配图
- 练习题目卡、搜索结果卡、题目详情页均显示题目配图（支持多张）
- 题目配图去掉描边框，只保留圆角裁切
- 启动页改用与桌面图标一致的图形（放大镜 + 绿色三角 + 感叹号），整体缩放进入
- 配图点击后全屏查看，支持双指缩放（1–5x）和拖动
- 模拟考试答题后计时暂停，进入下一题重置 60 秒，修复跳题
- 模拟考试结果页显示“考试通过/未通过”：20 题答对 18 题及以上通过
- 模拟考试页按设计改为：顶部考试栏、20 题状态格（绿/红/灰）、圆形倒计时、判断题 Y/N、底部下一题/交卷
- 批量选图 / 多题识别
- 离线题库 / 配图更新包导入（.db / .db.gz / .zip）
- 桌面快捷方式“拍照搜题” + 2×1 桌面小部件
- 嵌套圆角按 R / d / B 规则匹配

## 技术栈

| 项 | 值 |
|---|---|
| 语言 | Kotlin |
| UI | Jetpack Compose + Material 3 |
| OCR | ML Kit 中文文字识别（bundled 模型，离线） |
| 题库 | SQLite（assets/search.db，9183 题） |
| 配图 | assets/images（2070 张，440px WebP） |
| 构建 | AGP 9.4.0 / Gradle 9.8 / Kotlin 2.2.10（AGP 内置） |
| APK | 约 37MB（arm64-v8a，R8） |
| compileSdk | 37.2（`compileSdk 37` + `compileSdkMinor 2`） |
| minSdk | 29 |
| 权限 | INTERNET（仅检查更新/下载 APK）、REQUEST_INSTALL_PACKAGES（安装更新）；题库与 OCR 离线 |
| 体积优化 | WebP 440px、仅 arm64、SQLite gzip、R8 |

## 构建

```bash
cd android_app
export JAVA_HOME=/opt/homebrew/opt/openjdk
~/.gradle/wrapper/dists/gradle-9.8.0-bin/*/gradle-9.8.0/bin/gradle --no-daemon assembleRelease
```

产物：

```text
android_app/app/build/outputs/apk/release/app-release.apk
```

如果换机器构建，需要安装 Android SDK Platform 37.2（`platforms;android-37.2`）与 Build-Tools 36+。

## 更新检查

- 自动：启动时请求仓库根目录 `version.json`，发现更高 `versionCode` 时弹窗
- 手动：「我的」→「检查更新」
- 下载后校验 SHA-256 与 APK 签名，再调起系统安装器
- 发布新版本时必须同步更新 `version.json` 的版本号、APK 地址与 SHA-256

## 安装

正常手机可直接点 APK 安装；MIUI 通过 ADB 安装可能提示 `INSTALL_FAILED_USER_RESTRICTED`，用 root：

```bash
adb push 学法减分练习册-v3.4.2.apk /data/local/tmp/xf.apk
adb shell su -c 'pm install -r /data/local/tmp/xf.apk'
```

## 设计

- 纸感底色 `#F5F3EC`，墨色文字 `#171917`，信号绿 `#0E6B4E`
- 无渐变、无玻璃拟态、无大圆角卡片堆；细线框 + 取景框角标 + 等宽数字
- 结果卡左侧字母徽章、绿色答案条、琥珀色复核提示
- 深色模式使用暗纸/薄荷绿配色
- 自适应图标：纸白背景 + 墨黑放大镜 + 信号绿警告三角

## Logo

- `logo.png`：1024×1024 成品
- `logo.svg`：矢量版
- Android 图标：`app/src/main/res/mipmap-*` + `mipmap-anydpi-v26`
- 生成说明：先用接口生成概念稿，平台会在右下角强制加「AI生成」水印，负面提示词也无法去除；最终按生成稿构图重绘为无水印纯平面矢量图标。
