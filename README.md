# 磨砂键盘 GlassIME

一个自己写的 Android 输入法，主打玻璃质感、手感、剪贴板。**Kotlin 写的，不依赖 Gradle / Android Studio**，
一条命令出 APK。

中文引擎基于 **[Rime](https://github.com/rime/librime)（librime）**，通过 Trime 的
`librime_jni.so` 接入；键盘 UI、手势、剪贴板、磨砂玻璃都是自己实现的。

**许可证：GPLv3**（因为链接了 GPLv3 的 librime）。见 [LICENSE](LICENSE)。

## 现在有什么

**输入**
- 英文 + 数字符号两页键盘，QWERTY，Shift 单击大写、双击锁定
- **中文拼音（Rime 引擎）**：全拼、多音字、词组联想、用户词频自动学习
  （选过的词下次往前排），简体输出（`luna_pinyin_simp` 方案 + OpenCC 转简体）
- **组合文本可见**：打拼音时输入框里带下划线显示（`ni hao`），选词后替换成汉字
- 候选栏：Rime 前 9 个候选，点选上屏；`中/EN` 一键切换
- **兜底引擎**：Rime 未就绪（首次部署约 5 秒）或加载失败时，退回内置音节级拼音匹配
  （支持简拼 `nih`→你好、`nihy`→你好呀），保证键盘不会哑火
- **英文补全**：打两个字母开始给候选（google-10000 词频表），点候选替换当前半截词
- **英文智能标点**：双空格 → 「句号 + 空格」；`. ! ?` 后自动加空格并大写下一个字母；`, ; :` 后自动加空格
- **候选栏**：最多 30 个候选横向滚动（Rime 一页全量），带小号序号（1. 2. 3.…），首个候选为默认项
- **键盘尺寸自适应**：手机（最短边 < 600dp）用紧凑高度（每行约 53dp，接近 Gboard）；
  平板保持原来的大键盘比例，互不影响
- **底部抬高底栏**：键盘下方有 0–60dp 可调空白（设置 → 键盘底栏），手机上嫌键盘太靠下就拉大，
  整体被垫高、按键尺寸不变
- **长按字母**：弹出变体条（`a` → `à á â ä æ…`），按住横向滑动选择，松手上屏
- **按键上下滑输入符号**：26 个字母键各对应一个不重复的符号（q–p 是 1–0，a–l 是 `! ? @ # $ % & * - =`，
  z–m 是 `( ) [ ] { } /`），两种方向共用同一套位置；键上直接显示提示。方向可选 ——
  微信式（上滑出符号）/ Gboard 式（下滑出符号）/ 关闭
- **语言 / 输入法组合键**：字母页的 🌐 键，点一下切中英，长按弹系统输入法选择器
- **数字页（5 列）**：左边一列数学符号 `+ − × ÷`，中间 1–9，右边是退格 / 空格 / 表情 / 换行
- **可滑动符号面板**：数字页点「符号」打开，按「常用标点 / 英文符号 / 数学 / 序号箭头 / 货币」分组，
  8 列网格上下滚动，点一下直接上屏
- **设置页搜索**：输入中文或拼音都能过滤，如 `符号` / `fuhao` / `高度` / `gaodu` / `模糊`
- **九宫格数字页 + 符号页**：`?123` 打开 1–9 三列九宫格（含 0 . ⌫），`符号` 进符号页
  （常用符号 + 《》「」『』【】…），两页都能一键切回 ABC
- **句读键**：字母页把「，」和「。」合成一个键 —— 中文出「。」、英文出「.」并自动补空格；
  长按弹出常用标点（。，、！？；：…“”）
- **成对符号自动补全**：打 `(` `[` `{` `《` `「` `"` 等会自动补上收尾并把光标停在中间；
  光标已在中间时再打收尾符号则直接跳过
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

## 中文引擎对比（真机实测）

| 输入 | 内置引擎（旧） | Rime（现在） |
|---|---|---|
| `nihao` | 你好、逆号、拟好… | **你好**、你好吗 |
| `woyaoqugongsi` | 我要去公司（beam 切词） | **我要去公司** |
| `yinhang` | 银行、银行券、银行家… | **银行**、引航、淫行 |
| `lvxing` | 旅行（需 `lv`） | **旅行**（lü 显示正确） |
| `jintiantianqi` | 今天天气（简体） | **今天天气**、今天天气好 |
| `changda` | 畅达、倡导（`长` 读错） | `changda`→畅达；`zhangda`→**长大**（多音字按词） |
| 用户词频 | 无 | **有**：选过的词自动前移 |
| 首次启动 | 立即可用 | 约 5 秒部署（期间走兜底引擎） |

Rime 带来的核心差别是**用户词典和真实词频**：内置引擎只有静态词频表，越用不会越顺手。

## 目录

```
app/src/main/kotlin/          输入法全部 Kotlin 代码
app/src/main/kotlin/com/osfans/trime/core/   Rime JNI 门面（与 librime_jni.so 绑定）
app/src/main/assets/rime_data.zip   Rime 方案 + 词典 + OpenCC（4.6MB，首次启动解压）
app/src/main/jniLibs/arm64-v8a/librime_jni.so   原生库（来自 Trime v3.3.13）
app/src/main/assets/pinyin.tsv  兜底拼音词典（构建时生成）
tools/build_dict.py           从 Rime 词典生成兜底 pinyin.tsv
tools/dp_prototype.py         整句切词算法原型
build.ps1                     直接构建脚本（无 Gradle）
install.ps1                   装到设备 + 启用输入法
desktop/                      Windows 端剪贴板同步客户端（暂缓）
```

## 构建

需要 JDK 17+、Android SDK（build-tools + platform + platform-tools），以及放到
`../android-sdk/kotlin/` 的 kotlinc 依赖（见下）。

```powershell
cd glassime
python tools/build_dict.py     # 可选：重新生成兜底拼音词典
.\build.ps1                    # 默认 Kotlin
.\build.ps1 -Install           # 出包并 adb install -r
```

构建链路：`aapt2 compile` → `aapt2 link`（带 assets）→ `javac`(R.java) → `kotlinc` → `d8`
→ 打包（含 `lib/arm64-v8a/librime_jni.so`）→ `zipalign -p` → `apksigner`。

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
