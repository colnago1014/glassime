# 磨砂键盘 GlassIME

一个自己写的 Android 输入法，主打玻璃质感、手感、剪贴板。**Kotlin 写的，零第三方依赖**
（除了 Kotlin 标准库），不依赖 Gradle / Android Studio，一条命令出 APK。

## 现在有什么

- 英文 + 数字符号两页键盘，QWERTY 布局，Shift 单击大写、双击锁定
- **玻璃按键**：每颗键都是半透明渐变 + 上下亮边 + 投影，背后磨砂的颜色会透出来
- **深色模式**：跟随系统 / 浅色 / 深色，键盘和设置页一起变，系统切换时键盘实时跟随
- 按键震动：走 `performHapticFeedback(KEYBOARD_TAP)`，没有马达的设备自动跳过
- 按键音效：SoundPool 预加载合成音，系统铃声静音时自动改走媒体音量通道
- 玻璃外观：Android 12+ 真的有窗口级模糊（`Window.setBackgroundBlurRadius`），
  12 以下（或关掉磨砂开关时）自动降级成**纯色**面板和纯色按键，不会出现糊成一团的半透明
- 剪贴板：监听系统剪贴板，保留最近 30 条，键盘顶部那条点一下直接粘贴，长按翻历史
- 设置页：主题 / 震动 / 音效 / 磨砂强度 / 剪切板 / 跨设备同步
- 玻璃预览页：一块彩色棋盘背景 + 输入框，专门看磨砂透出来的效果

## 目录

```
app/src/main/kotlin/          输入法全部 Kotlin 代码（主实现）
app/src/main/java/            旧的 Java 实现，仅作 -Java 构建的回退，可删
app/src/main/res/             资源（图标和按键音由 tools/gen_assets.py 生成）
app/src/main/AndroidManifest.xml
tools/gen_assets.py           生成按键音 + 启动图标，不依赖外部素材
build.ps1                     不用 Gradle、不用 Studio 的直接构建脚本
install.ps1                   装到设备 + 启用输入法
```

## 构建

需要 JDK 17+ 和一份 Android SDK（build-tools + platform + platform-tools）。
Kotlin 编译器也是直接调 `kotlin-compiler-embeddable.jar`，同样不走 Gradle。

```powershell
cd glassime
.\build.ps1              # 默认走 Kotlin
.\build.ps1 -Install     # 出完直接 adb install -r
.\build.ps1 -Java        # 万不得已，用旧的 Java 源码构建
```

产物在 `build/glassime-debug.apk`，用项目里自动生成的 `debug.keystore` 签名。

构建链路：`aapt2 compile` → `aapt2 link` → `javac`(R.java) → `kotlinc` → `d8` → 打包 → `zipalign` → `apksigner`。

Kotlin 编译器需要的 jar（放在 `../android-sdk/kotlin/`）：

- `kotlin-compiler-embeddable.jar`（2.0.21，55MB）
- `kotlin-stdlib.jar`（2.0.21）
- `kotlinx-coroutines-core-jvm.jar`（1.8.1）
- `trove4j.jar`（1.0.20200330）
- `annotations.jar`（24.0.1）

## 装好之后

1. 打开「磨砂键盘」App，点「在系统设置里启用磨砂键盘」
2. 系统设置里勾选磨砂键盘，弹窗点「确定」
3. 在任意输入框里点「切换到现在用的输入法」，选磨砂键盘

## 已知限制 / 下一步

- **跨设备剪贴板还没接**：数据层（`ClipboardStore`）已经按「本地历史 + 可插入远程条目」设计，
  同步协议、配对、端到端加密是下一阶段。
- **模糊是窗口级的**：模糊半径由系统渲染，不同 ROM 效果会有差别；
  有些 ROM（包括部分 MIUI/HyperOS）关掉「跨窗口模糊」就只剩半透明。
- 没有中文输入法引擎，没有长按符号、滑动输入、表情面板。
- 剪贴板历史只存在本机 SharedPreferences，最多 30 条。
