# 磨砂键盘 GlassIME

一个自己写的 Android 输入法，主打玻璃质感、手感、剪贴板。

## 现在有什么

- 英文 + 数字符号两页键盘，QWERTY 布局，Shift 单击大写、双击锁定
- 按键震动：Android 12+ 用系统预置 TICK/CLICK，低版本退化成短震动
- 按键音效：SoundPool 预加载合成音，每次随机微调音高，跟随系统静音
- 玻璃外观：Android 12+ 真的有窗口级模糊（`setBackgroundBlurRadius`），
  12 以下自动降级成半透明玻璃，不会出现假模糊
- 剪贴板：监听系统剪贴板，保留最近 30 条，键盘顶部那条点一下直接粘贴，长按翻历史
- 设置页：震动 / 音效 / 磨砂 / 深色玻璃 / 模糊强度

## 目录

```
app/src/main/                 Android 工程源码（标准结构，能直接导进 Android Studio）
  java/com/colna/glassime/    输入法全部代码（纯 Java，零第三方依赖）
  res/                        资源（图标和按键音由 tools/gen_assets.py 生成）
  AndroidManifest.xml
tools/gen_assets.py           生成按键音 + 启动图标，不依赖外部素材
build.ps1                     不用 Gradle、不用 Studio 的直接构建脚本
```

## 构建

需要 JDK 17+（本机已有 JDK 21）和一份 Android SDK（build-tools + platform + platform-tools）。

```powershell
cd glassime
.\build.ps1            # 只出 APK
.\build.ps1 -Install   # 出完直接 adb install -r 到连着 USB 的手机
```

产物在 `build/glassime-debug.apk`，用的是项目里自动生成的 `debug.keystore`。

构建链路：`aapt2 compile` → `aapt2 link` → `javac` → `d8` → 打包 → `zipalign` → `apksigner`。

## 装好之后

1. 打开「磨砂键盘」App，点「在系统设置里启用磨砂键盘」
2. 系统设置里勾选磨砂键盘，弹窗点「确定」
3. 在任意输入框里点「切换到现在用的输入法」，选磨砂键盘

## 已知限制 / 下一步

- **跨设备剪贴板还没接**：数据层（`ClipboardStore`）已经按「本地历史 + 可插入远程条目」设计，
  同步协议、配对、端到端加密是下一阶段。
- **模糊是窗口级的**：模糊半径由系统渲染，不同 ROM 效果会有差别；
  有些 ROM 关掉「跨窗口模糊」就只剩半透明。
- 没有中文输入法引擎，没有长按符号、滑动输入、表情面板。
- 剪贴板历史只存在本机 SharedPreferences，最多 30 条。
