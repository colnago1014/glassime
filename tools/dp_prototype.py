"""离线验证「整句拼音切词」：把一长串拼音切成若干词，取最优组合。"""
import sys

ASSET = r"app\src\main\assets\pinyin.tsv"
BEAM = 8


def load():
    entries = []
    syllables = set()
    for line in open(ASSET, encoding="utf-8"):
        split, word, score = line.rstrip("\n").split("\t")
        syl = split.split(" ")
        entries.append((syl, word, int(score)))
        syllables.update(syl)
    by_first = {}
    for e in entries:
        by_first.setdefault(e[0][0], []).append(e)
    return entries, syllables, by_first


def segment(inp, syllables):
    tokens, i = [], 0
    while i < len(inp):
        matched = False
        for length in range(min(6, len(inp) - i), 0, -1):
            cand = inp[i:i + length]
            if cand in syllables:
                tokens.append(cand)
                i += length
                matched = True
                break
        if not matched:
            tokens.append(inp[i])
            i += 1
    return tokens


def dp(tokens, by_first, limit=6, penalty=9500):
    k = len(tokens)
    best = [[] for _ in range(k + 1)]
    best[0] = [("", 0)]
    for i in range(k):
        if not best[i]:
            continue
        for syl, word, score in by_first.get(tokens[i], []):
            n = len(syl)
            if i + n > k:
                continue
            ok = True
            for j in range(1, n):
                if tokens[i + j] != syl[j]:
                    ok = False
                    break
            if not ok:
                continue
            add = score - penalty
            for text, s in best[i]:
                cand = (text + word, s + add)
                lst = best[i + n]
                lst.append(cand)
                lst.sort(key=lambda x: -x[1])
                del lst[BEAM:]
    seen = set()
    out = []
    for text, _ in best[k]:
        if text in seen:
            continue
        seen.add(text)
        out.append(text)
        if len(out) >= limit:
            break
    return out


if __name__ == "__main__":
    _, syllables, by_first = load()
    probes = ("nihaoma", "wojintian", "woyaoqugongsi", "jintiantianqihenhao", "womenquchifan", "woxihuan")
    for inp in probes:
        toks = segment(inp, syllables)
        print(inp, toks, "->", dp(toks, by_first))
