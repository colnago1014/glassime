"""给设置页各行的搜索关键词补上拼音别名，方便直接打 pinyin 就能搜到。"""
import io
import os

PATH = os.path.join(
    os.path.dirname(os.path.dirname(os.path.abspath(__file__))),
    "app", "src", "main", "kotlin", "com", "colna", "glassime", "SettingsActivity.kt",
)

# (原始关键词片段, 追加的拼音)
REPLACEMENTS = [
    ('"上滑 下滑 滑动 符号 字符 数字 gboard 微信 手势"',
     '"上滑 下滑 滑动 符号 字符 数字 gboard 微信 手势 shanghua xiahua huadong fuhao zifu shuzi shoushi"'),
    ('"底栏 抬高 高度 键盘 位置 上移 bottom pad"',
     '"底栏 抬高 高度 键盘 位置 上移 bottom pad dilan taigao gaodu jianpan"'),
    ('"磨砂 模糊 玻璃 透明 blur"',
     '"磨砂 模糊 玻璃 透明 blur mosha mohu boli touming"'),
    ('"模糊 强度 磨砂 玻璃 strength"',
     '"模糊 强度 磨砂 玻璃 strength mohu qiangdu mosha boli"'),
    ('"主题 外观 深浅色 深色 浅色 夜间 theme dark"',
     '"主题 外观 深浅色 深色 浅色 夜间 theme dark zhuti waiguan shense qianse yese"'),
    ('"壁纸 取色 主题色 颜色 material you dynamic"',
     '"壁纸 取色 主题色 颜色 material you dynamic bizhi quse yanse"'),
    ('"震动 反馈 摸 haptic vibrate 手感"',
     '"震动 反馈 摸 haptic vibrate 手感 zhendong fankui shougan"'),
    ('"音效 声音 按键音 sound"',
     '"音效 声音 按键音 sound yinxiao shengyin anjianyin"'),
    ('"中文 拼音 输入法 中英 英文 chinese pinyin"',
     '"中文 拼音 输入法 中英 英文 chinese pinyin zhongwen pinyin shurufa yingwen"'),
    ('"剪贴板 粘贴 复制 历史 clipboard"',
     '"剪贴板 粘贴 复制 历史 clipboard jiantieban zhanie fuzhi lishi"'),
    ('"同步 局域网 跨设备 剪贴板 sync wifi"',
     '"同步 局域网 跨设备 剪贴板 sync wifi tongbu juyuwang kuashebei"'),
    ('"输入法 启用 开启 系统设置 键盘 ime enable"',
     '"输入法 启用 开启 系统设置 键盘 ime enable shurufa qiyong kaiqi"'),
    ('"切换 输入法 选择 键盘 ime switch"',
     '"切换 输入法 选择 键盘 ime switch qiehuan xuanze"'),
    ('"版本 关于 about 开源 license gpl github"',
     '"版本 关于 about 开源 license gpl github banben guanyu kaiyuan"'),
    ('"自动粘贴 剪贴板 覆盖 autopaste"',
     '"自动粘贴 剪贴板 覆盖 autopaste zidong zhanie"'),
    ('"设备名 名称 同步 名字"',
     '"设备名 名称 同步 名字 shebeiming mingcheng"'),
    ('"口令 密码 配对 pass"',
     '"口令 密码 配对 pass kouling mima peidui"'),
    ('"随机 口令 密码 生成"',
     '"随机 口令 密码 生成 suiji kouling mima"'),
    ('"同步 加密 口令 安全 原理"',
     '"同步 加密 口令 安全 原理 tongbu jiami kouling anquan"'),
    ('"同步 状态 连接 设备 sync status"',
     '"同步 状态 连接 设备 sync status tongbu zhuangtai lianjie"'),
    ('"预览 磨砂 玻璃 效果 preview"',
     '"预览 磨砂 玻璃 效果 preview yulan mosha boli xiaoguo"'),
]


def main():
    with io.open(PATH, encoding="utf-8") as f:
        src = f.read()
    changed = 0
    for old, new in REPLACEMENTS:
        if old in src:
            src = src.replace(old, new)
            changed += 1
    with io.open(PATH, "w", encoding="utf-8", newline="\n") as f:
        f.write(src)
    print(f"patched {changed}/{len(REPLACEMENTS)}")


if __name__ == "__main__":
    main()
