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


def load_rime_dict(essay, ts):
    path = os.path.join(DICT, "luna_pinyin.dict.yaml")
    table = {}
    sylls = {}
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
            split = [normalize(p) for p in pinyin.split(" ") if p.strip()]
            split = [p for p in split if p]
            if not split:
                continue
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
            sylls.setdefault(key, split)
    return table, sylls


def add_essay_phrases(table, essay, char_pinyin, ts, weights, sylls):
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
        sylls.setdefault(key, parts)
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
    # jieba 词频当主排序（量大、简体、覆盖常用词），essay 只做同分时的微调
    weights = {w: jieba[w] * 1000 for w in jieba}
    for w, v in essay.items():
        weights[w] = weights.get(w, 0) + v
    char_pinyin = load_char_pinyin()
    ts = load_ts_chars()
    table, sylls = load_rime_dict(weights, ts)
    added = add_essay_phrases(table, essay, char_pinyin, ts, weights, sylls)

    rows = []
    for key, words in table.items():
        ordered = sorted(words.items(), key=lambda kv: (-kv[1], len(kv[0]), kv[0]))
        top = [w for w, _ in ordered[:MAX_CANDIDATES] if w]
        if not top:
            continue
        split = sylls.get(key) or [key]
        rows.append((ordered[0][1], key, split, top))
    rows.sort(key=lambda r: -r[0])

    # 三列：完整拼音 <TAB> 音节（空格分隔） <TAB> 候选
    entries = []
    lines = []
    for best, key, split, top in rows[:MAX_LINES]:
        lines.append(key + "\t" + " ".join(split) + "\t" + " ".join(top))
        entries.append((best, split, top))

    os.makedirs(os.path.dirname(OUT), exist_ok=True)
    with open(OUT, "w", encoding="utf-8", newline="\n") as f:
        f.write("\n".join(lines))
    size = os.path.getsize(OUT)
    print(f"luna={len(table)} added={added} lines={len(lines)} size={size/1024:.0f}KB")

    # ---- 用和 App 一样的逻辑做一次离线自检 ----
    syll_set = set()
    for _, split, _ in entries:
        for s in split:
            syll_set.add(s)

    def segment(inp):
        """把输入切成音节片段：能整音节就整音节，否则退化为单字母缩写。"""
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

    PARTICLES = [("呀", "ya"), ("啊", "a"), ("吧", "ba"), ("呢", "ne"), ("吗", "ma"), ("哦", "o"), ("哈", "ha")]

    def particle_of(token):
        for ch, py in PARTICLES:
            if py.startswith(token):
                return ch
        return None

    def suggest(inp, limit=9):
        tokens = segment(inp)
        if not tokens:
            return []
        total = len(entries)
        scored = {}
        for idx, (weight, syllables, words) in enumerate(entries[:60000]):
            score = total - idx  # 文件按词频排序，用序号近似权重
            n, k = len(syllables), len(tokens)
            if k <= n:
                if all(syllables[i].startswith(tokens[i]) for i in range(k)):
                    for w in words:
                        if scored.get(w, 0) < score:
                            scored[w] = score
            else:
                if not all(syllables[i].startswith(tokens[i]) for i in range(n)):
                    continue
                # 单字 + 语气词没意义（打 nih 不该出「你哈」），只给两字以上的词加尾巴
                if len(words[0]) < 2:
                    continue
                extras = tokens[n:]
                if not extras or len(extras) > 2:
                    continue
                suffix = ""
                ok = True
                for e in extras:
                    ch = particle_of(e)
                    if ch is None:
                        ok = False
                        break
                    suffix += ch
                if not ok:
                    continue
                tail_score = score
                for w in words[:3]:
                    if scored.get(w + suffix, 0) < tail_score:
                        scored[w + suffix] = tail_score
        ordered = sorted(scored.items(), key=lambda kv: -kv[1])
        return [w for w, _ in ordered[:limit]]

    for probe in ("nih", "nihy", "nihao", "nihaoa", "nihm", "nihaoma", "zhongg", "wmy", "women", "nhy"):
        print(probe, "->", " ".join(suggest(probe)))


if __name__ == "__main__":
    sys.exit(main())
