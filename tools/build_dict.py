"""构建输入法用的中文词库。

词条来源：jieba 词频表（34.9 万简体词，带词频）+ Rime luna 词条 + Rime essay。
注音优先级：
  1. pypinyin 的 phrases_dict.json（4 万条短语，多音字准）
  2. Rime luna_pinyin.dict.yaml（带空格/撇号的音节）
  3. 按单字读音逐字拼
输出：app/src/main/assets/pinyin.tsv
  每行 = 音节（空格分隔） <TAB> 词 <TAB> 词频（对数前的整数，供排序用）
"""
import json
import math
import os
import re
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
DICT = os.path.join(ROOT, "tools", "dict")
OUT = os.path.join(ROOT, "app", "src", "main", "assets", "pinyin.tsv")

TONE_MAP = {
    "ā": "a", "á": "a", "ǎ": "a", "à": "a",
    "ē": "e", "é": "e", "ě": "e", "è": "e",
    "ī": "i", "í": "i", "ǐ": "i", "ì": "i",
    "ō": "o", "ó": "o", "ǒ": "o", "ò": "o",
    "ū": "u", "ú": "u", "ǔ": "u", "ù": "u",
    "ǖ": "v", "ǘ": "v", "ǚ": "v", "ǜ": "v", "ü": "v",
    "ń": "n", "ň": "n", "ǹ": "n",
    "m̄": "m", "ḿ": "m",
}

MAX_LEN = 6
MAX_LINES = 150000
MIN_FREQ = 10


def normalize(pinyin: str) -> str:
    out = []
    for ch in pinyin:
        if ch in " \t'":
            continue
        out.append(TONE_MAP.get(ch, ch))
    return "".join(out).lower()


def is_hanzi(ch: str) -> bool:
    return "\u4e00" <= ch <= "\u9fff"


def valid_word(word: str) -> bool:
    return 1 <= len(word) <= MAX_LEN and all(is_hanzi(c) for c in word)


def load_ts_chars():
    path = os.path.join(DICT, "TSCharacters.txt")
    table = {
        "妳": "你", "牠": "它", "祂": "他", "祢": "你",
        "喫": "吃", "裏": "里", "麽": "么",
    }
    with open(path, encoding="utf-8") as f:
        for line in f:
            line = line.strip()
            if not line or line.startswith("#"):
                continue
            parts = line.split("\t")
            if len(parts) < 2:
                continue
            simplified = parts[1].split(" ")[0]
            if simplified:
                table[parts[0]] = simplified
    return table


def to_simplified(word, ts):
    return "".join(ts.get(ch, ch) for ch in word)


def load_freqs():
    """词 -> 词频。jieba 为主，essay 补充。"""
    freqs = {}
    jieba_path = os.path.join(DICT, "jieba_dict.txt")
    with open(jieba_path, encoding="utf-8") as f:
        for line in f:
            parts = line.split(" ")
            if len(parts) < 2:
                continue
            try:
                w = int(parts[1])
            except ValueError:
                continue
            word = parts[0]
            if freqs.get(word, -1) < w:
                freqs[word] = w * 1000

    essay_path = os.path.join(DICT, "essay.txt")
    with open(essay_path, encoding="utf-8") as f:
        for line in f:
            line = line.strip()
            if not line or line.startswith("#"):
                continue
            parts = line.split("\t")
            if len(parts) < 2:
                continue
            try:
                w = int(parts[1])
            except ValueError:
                continue
            freqs[parts[0]] = freqs.get(parts[0], 0) + w
    return freqs


def load_phrases(ts):
    """pypinyin 短语注音：词 -> [音节...]（无声调）。"""
    path = os.path.join(DICT, "phrases_dict.json")
    table = {}
    with open(path, encoding="utf-8") as f:
        raw = json.load(f)
    for word, readings in raw.items():
        w = to_simplified(word, ts)
        if not valid_word(w):
            continue
        parts = []
        ok = True
        for reading in readings:
            if not reading:
                ok = False
                break
            p = normalize(reading[0])
            if not p or not p.isascii():
                ok = False
                break
            parts.append(p)
        if ok and len(parts) == len(w):
            table[w] = parts
    return table


def load_luna(ts):
    """Rime luna 词典：词 -> [音节...]。

    同一个词可能有多条读音（如「我 e 0%」「我 wo 100%」），
    要按第三列的权重挑最高的那条，不能直接用第一行。
    """
    path = os.path.join(DICT, "luna_pinyin.dict.yaml")
    best = {}
    started = False
    with open(path, encoding="utf-8") as f:
        for line in f:
            line = line.rstrip("\n")
            if not started:
                if line.strip() == "...":
                    started = True
                continue
            if not line or line.startswith("#"):
                continue
            parts = line.split("\t")
            if len(parts) < 2:
                continue
            word, pinyin = parts[0].strip(), parts[1].strip()
            if not word or not pinyin:
                continue
            w = to_simplified(word, ts)
            if not valid_word(w):
                continue
            split = [normalize(p) for p in pinyin.replace("'", " ").split(" ") if p.strip()]
            split = [p for p in split if p and p.isascii()]
            if not split:
                continue
            weight = 0
            if len(parts) >= 3:
                raw = parts[2].strip().rstrip("%")
                try:
                    weight = int(raw)
                except ValueError:
                    weight = 0
            old = best.get(w)
            if old is None or weight > old[0]:
                best[w] = (weight, split)
    return {w: split for w, (_, split) in best.items()}


def load_char_pinyin():
    path = os.path.join(DICT, "pinyin.txt")
    table = {}
    pattern = re.compile(r"U\+([0-9A-Fa-f]{4,6}):\s*([^\s#]+)")
    with open(path, encoding="utf-8") as f:
        for line in f:
            m = pattern.match(line.strip())
            if not m:
                continue
            code = int(m.group(1), 16)
            readings = m.group(2).split(",")
            if not readings:
                continue
            key = normalize(readings[0])
            if key and key.isascii() and key.isalpha():
                table[chr(code)] = key
    return table


def build():
    ts = load_ts_chars()
    freqs = load_freqs()
    phrases = load_phrases(ts)
    luna = load_luna(ts)
    chars = load_char_pinyin()

    # 词表：jieba / essay 里出现过的简体词
    vocab = set()
    for word in freqs:
        w = to_simplified(word, ts)
        if valid_word(w):
            vocab.add(w)
    vocab.update(phrases.keys())
    vocab.update(luna.keys())

    rows = []
    for w in vocab:
        freq = freqs.get(w, 0)
        if freq < MIN_FREQ:
            continue
        split = phrases.get(w) or luna.get(w)
        if not split or len(split) != len(w):
            per = [chars.get(c) for c in w]
            if all(per):
                split = per
            elif not split:
                continue
        if len(split) != len(w):
            # 注音和字数对不上（多音字/异体），跳过，宁缺毋滥
            continue
        rows.append((freq, split, w))

    rows.sort(key=lambda r: -r[0])

    lines = []
    for freq, split, w in rows[:MAX_LINES]:
        # 直接存对数分数，避免高频词被 Int 截断后互相打平
        score = int(math.log10(freq + 1) * 1000)
        lines.append(" ".join(split) + "\t" + w + "\t" + str(score))

    os.makedirs(os.path.dirname(OUT), exist_ok=True)
    with open(OUT, "w", encoding="utf-8", newline="\n") as f:
        f.write("\n".join(lines))
    size = os.path.getsize(OUT)
    print(f"words={len(vocab)} lines={len(lines)} size={size/1024:.0f}KB")

    self_check(lines)


# ---------- 离线自检：和 App 同一套打分 ----------

PARTICLES = [("呀", "ya"), ("啊", "a"), ("吧", "ba"), ("呢", "ne"), ("吗", "ma"), ("哦", "o"), ("哈", "ha")]


def particle_of(tok):
    for ch, py in PARTICLES:
        if py.startswith(tok):
            return ch
    return None


def make_suggester(lines):
    parsed = []
    syl_set = set()
    for line in lines:
        split, word, freq = line.split("\t")
        syl = split.split(" ")
        parsed.append((syl, word, int(freq)))
        syl_set.update(syl)

    def segment(inp):
        toks, i = [], 0
        while i < len(inp):
            matched = False
            for l in range(min(6, len(inp) - i), 0, -1):
                cand = inp[i:i + l]
                if cand in syl_set:
                    toks.append(cand)
                    i += l
                    matched = True
                    break
            if not matched:
                toks.append(inp[i])
                i += 1
        return toks

    def suggest(inp, limit=9):
        tokens = segment(inp)
        if not tokens:
            return []
        scored = {}
        for syllables, word, base in parsed[:100000]:
            n, k = len(syllables), len(tokens)
            if k <= n:
                exact = True
                ok = True
                for i in range(k):
                    if not syllables[i].startswith(tokens[i]):
                        ok = False
                        break
                    if syllables[i] != tokens[i]:
                        exact = False
                if not ok:
                    continue
                score = base + (3000 if exact else -2000)
            else:
                if not all(syllables[i].startswith(tokens[i]) for i in range(n)):
                    continue
                if len(word) < 2:
                    continue
                extras = tokens[n:]
                if not extras or len(extras) > 2:
                    continue
                tail = ""
                good = True
                for e in extras:
                    ch = particle_of(e)
                    if ch is None:
                        good = False
                        break
                    tail += ch
                if not good:
                    continue
                word += tail
                score = base - 1000
            if scored.get(word, -10 ** 9) < score:
                scored[word] = score
        return [w for w, _ in sorted(scored.items(), key=lambda kv: -kv[1])[:limit]]

    return suggest


def self_check(lines):
    suggest = make_suggester(lines)
    for probe in ("ni", "nih", "nihy", "shi", "wo", "nihaoma", "zhongg", "women", "yinhang", "changda"):
        print(probe, "->", " ".join(suggest(probe)))


if __name__ == "__main__":
    build()
