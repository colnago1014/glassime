"""把 Rime 的拼音词典 + 常用词频压成输入法用的紧凑资源。

数据：
  tools/dict/luna_pinyin.dict.yaml  准确注音的词条
  tools/dict/essay.txt              词 -> 频次（40 万+ 词）
  tools/dict/pinyin.txt             单字 -> 读音（pinyin-data）

输出：
  app/src/main/assets/pinyin.tsv    每行「无声调拼音<TAB>候选1 候选2 …」，按频次降序
"""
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

MAX_CANDIDATES = 10
MAX_ENTRY_LEN = 24
MAX_LINES = 90000


def normalize(pinyin: str) -> str:
    out = []
    for ch in pinyin:
        if ch in " \t":
            continue
        out.append(TONE_MAP.get(ch, ch))
    return "".join(out).lower()


def load_jieba():
    """jieba 的简体词频表，作为主排序依据。"""
    weights = {}
    path = os.path.join(DICT, "jieba_dict.txt")
    with open(path, encoding="utf-8") as f:
        for line in f:
            parts = line.split(" ")
            if len(parts) < 2:
                continue
            try:
                w = int(parts[1])
            except ValueError:
                continue
            if weights.get(parts[0], -1) < w:
                weights[parts[0]] = w
    return weights


def load_essay():
    weights = {}
    path = os.path.join(DICT, "essay.txt")
    with open(path, encoding="utf-8") as f:
        for line in f:
            line = line.strip()
            if not line or line.startswith("#"):
                continue
            parts = line.split("\t")
            if len(parts) < 2:
                continue
            word, weight = parts[0], parts[1]
            try:
                w = int(weight)
            except ValueError:
                continue
            if weights.get(word, -1) < w:
                weights[word] = w
    return weights


def load_char_pinyin():
    """单字 -> 首读音（无声调）"""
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


def load_ts_chars():
    """繁体 -> 简体单字映射（OpenCC TSCharacters）。luna 词典本身是简体，
    但 essay 词频表是繁体，不转的话候选里会混进「妳好 / 擬好」。"""
    path = os.path.join(DICT, "TSCharacters.txt")
    table = {
        # OpenCC 没收的几个异体字，手动补上，避免「妳好 / 牠们」这种冒出来
        "妳": "你",
        "牠": "它",
        "祂": "他",
        "祢": "你",
        "喫": "吃",
        "裏": "里",
        "麽": "么",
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


def load_rime_dict(essay, ts, char_pinyin):
    path = os.path.join(DICT, "luna_pinyin.dict.yaml")
    table = {}
    word_sylls = {}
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
            word = to_simplified(word, ts)
            # Rime 用空格和撇号分隔音节（如「尼奥」= ní'ào），两种都要切开
            split = [normalize(p) for p in pinyin.replace("'", " ").split(" ") if p.strip()]
            split = [p for p in split if p]
            if not split:
                continue
            # 音节数和字数对不上时，按单字读音重算，避免「尼奥」被当成一个音节 niao
            if len(split) != len(word):
                per = [char_pinyin.get(ch) for ch in word]
                if all(per):
                    split = per
            key = "".join(split)
            if not key or len(key) > MAX_ENTRY_LEN or not key.isascii():
                continue
            weight = essay.get(word, 0)
            if len(parts) >= 3:
                try:
                    weight = max(weight, int(parts[2]))
                except ValueError:
                    pass
            bucket = table.setdefault(key, {})
            if bucket.get(word, -1) < weight:
                bucket[word] = weight
            word_sylls.setdefault(word, split)
    return table, word_sylls


def add_essay_phrases(table, essay, char_pinyin, ts, weights, word_sylls):
    """用单字读音给常用词注音，补上词典里缺的短语。"""
    added = 0
    for word, weight in essay.items():
        if len(word) < 2 or len(word) > 6 or weight <= 0:
            continue
        word = to_simplified(word, ts)
        weight = weights.get(word, weight)
        parts = []
        ok = True
        for ch in word:
            p = char_pinyin.get(ch)
            if not p:
                ok = False
                break
            parts.append(p)
        if not ok:
            continue
        key = "".join(parts)
        if not key or len(key) > MAX_ENTRY_LEN:
            continue
        bucket = table.setdefault(key, {})
        if bucket.get(word, -1) < weight:
            bucket[word] = weight
            added += 1
        word_sylls.setdefault(word, parts)
    return added


def add_particle_phrases(table, sylls, weights):
    """给常用的两字词生成「词 + 语气词」词条，比如 你好 → 你好呀 / 你好吗。"""
    particles = [("呀", "ya"), ("啊", "a"), ("吧", "ba"), ("呢", "ne"), ("吗", "ma"), ("哦", "o"), ("哈", "ha")]
    candidates = []
    for key, words in table.items():
        split = sylls.get(key)
        if not split or len(split) != 2:
            continue
        for w, wt in words.items():
            if len(w) == 2 and wt >= 100000:
                candidates.append((w, key, split, wt))
    candidates.sort(key=lambda x: -x[3])

    added = 0
    for word, key, split, wt in candidates[:1500]:
        for pchar, psyl in particles:
            new_key = key + psyl
            bucket = table.setdefault(new_key, {})
            new_weight = int(wt * 0.6)
            if bucket.get(word + pchar, -1) < new_weight:
                bucket[word + pchar] = new_weight
                added += 1
            sylls.setdefault(new_key, split + [psyl])
    return added


def main():
    essay = load_essay()
    jieba = load_jieba()
    # 词频：jieba 为主（简体、量大），essay 做小幅补充
    weights = {w: jieba[w] * 1000 for w in jieba}
    for w, v in essay.items():
        weights[w] = weights.get(w, 0) + v
    char_pinyin = load_char_pinyin()
    ts = load_ts_chars()
    table, word_sylls = load_rime_dict(weights, ts, char_pinyin)
    add_essay_phrases(table, essay, char_pinyin, ts, weights, word_sylls)

    # 展开成词条级：每个词一条，带自己的词频，按词频降序
    words = []
    for key, bucket in table.items():
        for w, wt in bucket.items():
            split = word_sylls.get(w)
            if not split:
                continue
            if not w or len(w) > 6 or wt < 10:
                continue
            words.append((wt, split, w))
    words.sort(key=lambda r: -r[0])

    lines = []
    for wt, split, w in words[:MAX_LINES]:
        # 音节 <TAB> 词 <TAB> 词频
        lines.append(" ".join(split) + "\t" + w + "\t" + str(min(wt // 1000, 999999)))

    os.makedirs(os.path.dirname(OUT), exist_ok=True)
    with open(OUT, "w", encoding="utf-8", newline="\n") as f:
        f.write("\n".join(lines))
    size = os.path.getsize(OUT)
    print(f"entries={len(lines)} size={size/1024:.0f}KB")

    # ---- 离线自检：和 App 用同一套打分 ----
    import math
    parsed = []
    syll_set = set()
    for line in lines:
        split, word, freq = line.split("\t")
        syl = split.split(" ")
        parsed.append((syl, word, int(freq)))
        for s in syl:
            syll_set.add(s)

    PARTICLES = [("呀", "ya"), ("啊", "a"), ("吧", "ba"), ("呢", "ne"), ("吗", "ma"), ("哦", "o"), ("哈", "ha")]

    def particle_of(tok):
        for ch, py in PARTICLES:
            if py.startswith(tok):
                return ch
        return None

    def segment(inp):
        toks, i = [], 0
        while i < len(inp):
            matched = False
            for l in range(min(6, len(inp) - i), 0, -1):
                cand = inp[i:i + l]
                if cand in syll_set:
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
        scan = parsed[:80000]
        for syllables, word, freq in scan:
            base = int(math.log10(freq + 1) * 1000)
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
                word = word + tail
                score = base - 1000
            if scored.get(word, -10**9) < score:
                scored[word] = score
        return [w for w, _ in sorted(scored.items(), key=lambda kv: -kv[1])[:limit]]

    for probe in ("ni", "nih", "nihy", "shi", "wo", "nihaoma", "zhongg", "women", "nhy"):
        print(probe, "->", " ".join(suggest(probe)))


if __name__ == "__main__":
    sys.exit(main())
