# 第三方资源与致谢

本项目在数据、算法思路和工具脚本上参考/使用了以下第三方资源。感谢原作者与上游站点。

## 1. xuefa-jianfen-tiku（题库哈希索引 / 规范化逻辑 / OCR 脚本）

- 仓库：https://github.com/InTheManXG/xuefa-jianfen-tiku
- 作者：InTheManXG
- 许可：
  - 项目代码和文档：MIT License
  - 公开索引的编排与元数据：CC0 1.0 Universal
  - 链接指向的第三方题目、解析和配图：由相应权利人管理
- 本项目使用方式：
  - 使用其公开的 `data/index.jsonl` 作为 App 内 13,490 条哈希查询兜底
  - 参考其题干/选项的 Unicode NFKC 规范化、SHA-256 摘要与答案映射逻辑
  - 参考/改编其 macOS Vision OCR 脚本 `识字.js`，用于本项目本地截图检索工具（`tools/ocr_vision.js`）
- 说明：上游公开索引只包含题干/选项摘要、答案与来源链接，不包含题目原文、解析和配图。

### MIT License（上游代码和文档）

```text
MIT License

Copyright (c) 2026 InTheManXG

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.
```

### CC0 1.0（上游公开索引的编排与元数据）

- 法律文本：https://creativecommons.org/publicdomain/zero/1.0/
- 上游索引中的第三方题目、解析、配图版权归相应权利人所有。

## 2. 题库与配图来源

- 原始题目、选项、答案、解析和配图来自 Android 应用 `com.chznai.dplm`「学法减分搜题」。
- 上游题库索引中的来源站点包括：
  - 题吧：https://tiba.jsyks.com/
  - 驾驶员之家：http://m.jsyzj.com/
  - 有驾：https://www.yoojia.com/
- 上述内容的版权归原权利人所有。本项目仅用于个人学习/练习，不用于 12123 正式考试或其他作弊行为，不主张对其拥有版权。
- 如权利人认为内容侵权，请联系删除，会立即下架相关资源。

## 3. 开源组件

- AndroidX / Jetpack Compose / Material 3：Apache License 2.0
- Kotlin：Apache License 2.0
- Google ML Kit 中文文字识别：Google APIs Terms of Service / ML Kit Terms
- Material Icons：Apache License 2.0

## 4. 图标

- 应用图标由项目作者通过图像生成接口生成概念稿，并按生成稿重绘为无水印纯平面矢量图标。
- 不含第三方商标或品牌标识。
