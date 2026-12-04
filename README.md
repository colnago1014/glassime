# 磨砂键盘 GlassIME

一个自己写的 Android 输入法，主打玻璃质感、手感、剪贴板。**Kotlin 写的，零第三方依赖**
（除了 Kotlin 标准库），不依赖 Gradle / Android Studio，一条命令出 APK。

## 现在有什么

**输入**
- 英文 + 数字符号两页键盘，QWERTY，Shift 单击大写、双击锁定
- **中文拼音**：音节级匹配，支持整拼 / 简拼 / 混合（`ni`、`nih`、`nihy`、`nihaoma` 都能出结果），
  词尾还能跟语气词自动拼成「你好呀」；点候选或空格上屏，右上角「中/EN」一键切换中英
- **英文补全**：打两个字母开始给候选（google-10000 词频表），点候选替换当前半截词
- **长按字母**：弹出变体条（`a` → `à á â ä æ…`），按住横向滑动选择，松手上屏
- **空格滑动**：按住空格左右滑＝移动光标，带逐格触感
- 表情面板：常用 emoji + 最近使用（自动记录）

**外观**
- 玻璃按键：无边框柔色块、空格/回车胶囊形，按下缩放 + 淡高光，按住字母浮起气泡
- 深色模式：跟随系统 / 浅色 / 深色三档，键盘与设置页一起变
- **Material You**：从壁纸主色派生强调色（回车、Shift 激活、候选高亮）
- 磨砂玻璃：Android 12+ 真窗口模糊；12 以下或无模糊时整体退化成纯色
- 玻璃预览页：彩色棋盘格 + 输入框，专门验证磨砂效果

**其它**
- 音效：SoundPool 合成按键声，系统铃声静音时自动改走媒体音量
- 震动：`performHapticFeedback(KEYBOARD_TAP)`，无马达设备自动跳过
- 剪贴板：最近 30 条，顶部药丸点击直接粘贴，长按翻历史
- 跨设备剪贴板（已实现，默认关闭）：ECDH + AES-GCM，局域网 UDP 发现

## 目录

```
app/src/main/kotlin/          输入法全部 Kotlin 代码（主实现）
app/src/main/assets/pinyin.tsv  拼音词典（构建时生成）
app/src/main/res/             资源
tools/gen_assets.py           生成按键音 + 启动图标
tools/build_dict.py           从 Rime 词典生成 pinyin.tsv
build.ps1                     直接构建脚本（无 Gradle）
install.ps1                   装到设备 + 启用输入法
desktop/                      Windows 端剪贴板同步客户端（暂缓）
```

## 构建

需要 JDK 17+、Android SDK（build-tools + platform + platform-tools），以及放到
`../android-sdk/kotlin/` 的 kotlinc 依赖（见下）。

```powershell
cd glassime
python tools/build_dict.py     # 可选：重新生成拼音词典（需要 tools/dict 里的数据）
.\build.ps1                    # 默认 Kotlin
.\build.ps1 -Install           # 出包并 adb install -r
```

构建链路：`aapt2 compile` → `aapt2 link`（带 assets）→ `javac`(R.java) → `kotlinc` → `d8`
→ 打包 → `zipalign` → `apksigner`。

Kotlin 编译器依赖放在 `../android-sdk/kotlin/`：`kotlin-compiler-embeddable` 2.0.21、
`kotlin-stdlib`、`kotlinx-coroutines-core-jvm`、`trove4j`、`annotations`。

## 拼音词典

`tools/build_dict.py` 从三份数据合成：

- `tools/dict/luna_pinyin.dict.yaml`（Rime 明月拼音，准确注音的词条）
- `tools/dict/essay.txt`（Rime 常用词频，40 万词）
- `tools/dict/pinyin.txt`（pinyin-data 单字读音，用来给词自动注音）

输出 9 万条「无声调拼音 → 候选」，约 2.2MB。数据分别来自 Rime（CC-CEDICT / 拼音词库）
和 mozillazg/pinyin-data，都是开源/自由许可，仅本地打包使用。

## 已知限制

- 拼音只做整串精确匹配，没做音节切分和纠错；词组覆盖靠词频表，冷僻词可能没有
- 没有滑动输入、没有云词库、没有多语言
- 跨设备剪贴板只做了 Android 端，Windows 客户端写了但没接完

## 版本

- v0.4.0：中文拼音、长按变体、空格移光标、表情面板、壁纸取色
- v0.3.0：玻璃按键、深浅色主题、预览页、纯色降级
- v0.1.0：英文键盘、剪贴板、震动、音效、磨砂
