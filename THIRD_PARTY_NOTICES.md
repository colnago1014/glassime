# 第三方组件与许可声明

本项目（GlassIME 磨砂键盘）整体以 **GPL-3.0-or-later** 发布（见根目录 [LICENSE](LICENSE)）。
仓库中部分资源来自下列开源项目，各自的版权与许可以其上游为准：

## 运行时内置

| 组件 | 来源 / 版本 | 许可 | 说明 |
|---|---|---|---|
| librime_jni.so | [osfans/trime](https://github.com/osfans/trime) v3.3.13（内含 [rime/librime](https://github.com/rime/librime)） | GPL-3.0-or-later | `app/src/main/jniLibs/arm64-v8a/librime_jni.so`，从 Trime 官方 release APK 提取 |
| Rime 方案与词典（luna_pinyin、stroke、default.yaml 等） | [rime/rime-data](https://github.com/rime/rime-data) | LGPL-3.0-or-later | `app/src/main/assets/rime_data.zip` 内 `shared/` |
| rime-essay 词频表 | [rime/rime-essay](https://github.com/rime/rime-essay) | LGPL-3.0-or-later | `essay.txt` |
| OpenCC 繁简转换词典 | [BYVoid/OpenCC](https://github.com/BYVoid/OpenCC) v1.4.2 | Apache-2.0 | `shared/opencc/`，`.ocd2` 由 OpenCC 官方工具编译自同名 `.txt` |
| Kotlin 标准库（运行时依赖，不随仓库分发） | JetBrains | Apache-2.0 | 构建时由 kotlinc 打包进 dex |

## 构建词典时使用的数据（`tools/dict/`，不入库，按需下载）

| 数据 | 来源 | 许可 |
|---|---|---|
| jieba 词频表 | [fxsjy/jieba](https://github.com/fxsjy/jieba) | MIT |
| pinyin.txt 单字注音 | [mozillazg/pinyin-data](https://github.com/mozillazg/pinyin-data) | MIT |
| phrases_dict.json 短语注音 | [mozillazg/python-pinyin](https://github.com/mozillazg/python-pinyin) | MIT |
| english.txt | [first20hours/google-10000-english](https://github.com/first20hours/google-10000-english) | 数据衍生自 Google Web Trillion Word Corpus（LDC2006T13），仓库另附说明 |

## 许可文本

- GPLv3 全文见根目录 [LICENSE](LICENSE)。
- MIT（jieba / pinyin-data / pypinyin）：

```
The MIT License (MIT)
Copyright (c) 2013 Sun Junyi (jieba)
Copyright (c) 2016 mozillazg (pinyin-data)
Copyright (c) 2016 mozillazg, 闲耘 (python-pinyin)
Permission is hereby granted, free of charge, to any person obtaining a copy of
this software and associated documentation files (the "Software"), to deal in
the Software without restriction, including without limitation the rights to
use, copy, modify, merge, publish, distribute, sublicense, and/or sell copies
of the Software, and to permit persons to whom the Software is furnished to
do so, subject to the following conditions:
The above copyright notice and this permission notice shall be included in
all copies or substantial portions of the Software.
THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.
```

- Apache-2.0（OpenCC 数据）：<https://www.apache.org/licenses/LICENSE-2.0>
- LGPL-3.0（rime-data / rime-essay）：<https://www.gnu.org/licenses/lgpl-3.0.html>
- GPL-3.0（librime / Trime）：<https://www.gnu.org/licenses/gpl-3.0.html>

## GPL 源码对应说明

`librime_jni.so` 是从 Trime v3.3.13 官方 arm64 release APK 中提取的原生库，对应源码：
- Trime（JNI 封装层）：<https://github.com/osfans/trime>，tag `v3.3.13`
- librime（引擎本体）：<https://github.com/rime/librime>

如需自建该 `.so`，请按上游仓库的构建说明操作；本项目构建脚本（`build.ps1`）
直接复用提取的产物。
