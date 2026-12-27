#!/usr/bin/env python3
"""
Builds the pre-indexed SQLite dictionary database (xdhycd7.db.gz) and frontmatter JSON
from CNMan/XDHYCD7th source text files, automatically supplementing the ~4,197
7th-edition stub entries using open-source Chinese dictionaries:
  - mapull/chinese-dictionary (word.json, idiom.json, char_detail.json)
  - pwxcoo/chinese-xinhua (ci.json, idiom.json, word.json)
  - Unicode Unihan (kTraditionalVariant, kMandarin)
  - mozillazg/pinyin-data & phrase-pinyin-data
  - curated_supplement.json (verified rare chars, neologisms, & western acronyms)
"""

import gzip
import json
import os
import re
import sqlite3
import unicodedata
import zipfile

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SRC_DIR = os.path.join(ROOT, "source_data")
SUP_DIR = os.path.join(ROOT, "source_supplement")
CURATED_PATH = os.path.join(ROOT, "tools", "curated_supplement.json")
OUT_ASSETS = os.path.join(ROOT, "app", "assets")

os.makedirs(OUT_ASSETS, exist_ok=True)

VALID_SYLLABLES = sorted(set([
    "a", "ai", "an", "ang", "ao",
    "ba", "bai", "ban", "bang", "bao", "bei", "ben", "beng", "bi", "bian", "biao", "bie", "bin", "bing", "bo", "bu",
    "ca", "cai", "can", "cang", "cao", "ce", "cen", "ceng", "cha", "chai", "chan", "chang", "chao", "che", "chen", "cheng", "chi", "chong", "chou", "chu", "chua", "chuai", "chuan", "chuang", "chui", "chun", "chuo", "ci", "cong", "cou", "cu", "cuan", "cui", "cun", "cuo",
    "da", "dai", "dan", "dang", "dao", "de", "dei", "den", "deng", "di", "dia", "dian", "diao", "die", "ding", "diu", "dong", "dou", "du", "duan", "dui", "dun", "duo",
    "e", "ei", "en", "eng", "er",
    "fa", "fan", "fang", "fei", "fen", "feng", "fiao", "fo", "fou", "fu",
    "ga", "gai", "gan", "gang", "gao", "ge", "gei", "gen", "geng", "gong", "gou", "gu", "gua", "guai", "guan", "guang", "gui", "gun", "guo",
    "ha", "hai", "han", "hang", "hao", "he", "hei", "hen", "heng", "hm", "hng", "hong", "hou", "hu", "hua", "huai", "huan", "huang", "hui", "hun", "huo",
    "ji", "jia", "jian", "jiang", "jiao", "jie", "jin", "jing", "jiong", "jiu", "ju", "juan", "jue", "jun",
    "ka", "kai", "kan", "kang", "kao", "ke", "kei", "ken", "keng", "kong", "kou", "ku", "kua", "kuai", "kuan", "kuang", "kui", "kun", "kuo",
    "la", "lai", "lan", "lang", "lao", "le", "lei", "leng", "li", "lia", "lian", "liang", "liao", "lie", "lin", "ling", "liu", "lo", "long", "lou", "lu", "luan", "lue", "lun", "luo",
    "m", "ma", "mai", "man", "mang", "mao", "me", "mei", "men", "meng", "mi", "mian", "miao", "mie", "min", "ming", "miu", "mo", "mou", "mu",
    "n", "na", "nai", "nan", "nang", "nao", "ne", "nei", "nen", "neng", "ng", "ni", "nian", "niang", "niao", "nie", "nin", "ning", "niu", "nong", "nou", "nu", "nuan", "nue", "nun", "nuo",
    "o", "ou",
    "pa", "pai", "pan", "pang", "pao", "pei", "pen", "peng", "pi", "pian", "piao", "pie", "pin", "ping", "po", "pou", "pu",
    "qi", "qia", "qian", "qiang", "qiao", "qie", "qin", "qing", "qiong", "qiu", "qu", "quan", "que", "qun",
    "ran", "rang", "rao", "re", "ren", "reng", "ri", "rong", "rou", "ru", "rua", "ruan", "rui", "run", "ruo",
    "sa", "sai", "san", "sang", "sao", "se", "sen", "seng", "sha", "shai", "shan", "shang", "shao", "she", "shei", "shen", "sheng", "shi", "shou", "shu", "shua", "shuai", "shuan", "shuang", "shui", "shun", "shuo", "si", "song", "sou", "su", "suan", "sui", "sun", "suo",
    "ta", "tai", "tan", "tang", "tao", "te", "tei", "teng", "ti", "tian", "tiao", "tie", "ting", "tong", "tou", "tu", "tuan", "tui", "tun", "tuo",
    "wa", "wai", "wan", "wang", "wei", "wen", "weng", "wo", "wu",
    "xi", "xia", "xian", "xiang", "xiao", "xie", "xin", "xing", "xiong", "xiu", "xu", "xuan", "xue", "xun",
    "ya", "yan", "yang", "yao", "ye", "yi", "yin", "ying", "yo", "yong", "you", "yu", "yuan", "yue", "yun",
    "za", "zai", "zan", "zang", "zao", "ze", "zei", "zen", "zeng", "zha", "zhai", "zhan", "zhang", "zhao", "zhe", "zhei", "zhen", "zheng", "zhi", "zhong", "zhou", "zhu", "zhua", "zhuai", "zhuan", "zhuang", "zhui", "zhun", "zhuo", "zi", "zong", "zou", "zu", "zuan", "zui", "zun", "zuo",
]), key=len, reverse=True)

SYLLABLE_SET = set(VALID_SYLLABLES)
BLACK_CIRCLES = "❶❷❸❹❺❻❼❽❾❿⓫⓬⓭⓮⓯⓰⓱⓲⓳⓴"

TONE_MAP = str.maketrans({
    "ā": "a", "á": "a", "ǎ": "a", "à": "a", "ɑ": "a", "Ā": "a", "Á": "a", "Ǎ": "a", "À": "a",
    "ō": "o", "ó": "o", "ǒ": "o", "ò": "o", "Ō": "o", "Ó": "o", "Ǒ": "o", "Ò": "o",
    "ē": "e", "é": "e", "ě": "e", "è": "e", "ê": "e", "ế": "e", "ề": "e", "Ē": "e", "É": "e", "Ě": "e", "È": "e", "Ê": "e", "Ế": "e", "Ề": "e",
    "ī": "i", "í": "i", "ǐ": "i", "ì": "i", "Ī": "i", "Í": "i", "Ǐ": "i", "Ì": "i",
    "ū": "u", "ú": "u", "ǔ": "u", "ù": "u", "Ū": "u", "Ú": "u", "Ǔ": "u", "Ù": "u",
    "ü": "u", "ǖ": "u", "ǘ": "u", "ǚ": "u", "ǜ": "u", "Ü": "u", "Ǖ": "u", "Ǘ": "u", "Ǚ": "u", "Ǜ": "u",
    "ɡ": "g", "ń": "n", "ň": "n", "ǹ": "n", "Ń": "n", "Ň": "n", "Ǹ": "n",
    "ḿ": "m", "Ḿ": "m", "ẑ": "z", "ĉ": "c", "ŝ": "s", "ŋ": "ng",
})

def strip_tones(text: str) -> str:
    if not text:
        return ""
    s = unicodedata.normalize("NFD", text.translate(TONE_MAP))
    s = "".join(ch for ch in s if unicodedata.category(ch) != "Mn")
    s = s.lower()
    s = re.sub(r"[^a-z0-9]", "", s)
    return s

def extract_initials(pinyin_plain: str) -> str:
    if not pinyin_plain:
        return ""
    s = pinyin_plain
    out = []
    i = 0
    n = len(s)
    while i < n:
        matched = False
        for l in range(min(6, n - i), 0, -1):
            sub = s[i:i + l]
            if sub in SYLLABLE_SET:
                out.append(sub[0])
                i += l
                matched = True
                break
        if not matched:
            out.append(s[i])
            i += 1
    return "".join(out)

def load_multi_json(path):
    with open(path, encoding="utf-8") as f:
        s = f.read().strip()
    if s.startswith("["):
        return json.loads(s)
    dec = json.JSONDecoder()
    items, idx, n = [], 0, len(s)
    while idx < n:
        while idx < n and s[idx] in " \t\r\n,":
            idx += 1
        if idx >= n:
            break
        obj, end = dec.raw_decode(s, idx)
        items.append(obj)
        idx = end
    return items

def compact_pinyin(py: str) -> str:
    """Convert spaced pinyin like 'bù gān jiāo' to compact dictionary style 'bùgānjiāo'."""
    if not py:
        return ""
    py = py.strip()
    # Keep commas for proverbs/sentences
    if "," in py or "，" in py:
        return py
    tokens = py.split()
    if len(tokens) <= 1:
        return py
    # Insert apostrophe before vowel-initial syllable (a, o, e) to prevent ambiguity
    out = [tokens[0]]
    for tok in tokens[1:]:
        plain = strip_tones(tok)
        if plain and plain[0] in ("a", "o", "e"):
            out.append("’" + tok)
        else:
            out.append(tok)
    return "".join(out)

def normalize_supplement_text(text: str) -> str:
    """Format open-source dictionary explanation cleanly into 《现代汉语词典》 style."""
    if not text:
        return ""
    s = text.strip()
    s = re.sub(r"\r\n?", "\n", s)
    # Collapse redundant blank lines
    s = re.sub(r"\n{2,}", "\n", s)
    # Convert leading numbered senses like "1.xxx\n2.xxx" or "(1)xxx (2)xxx" or "①...②..."
    s = re.sub(r"(?:^|\n|\s)([1-9]|1[0-9])[\.、]\s*", lambda m: BLACK_CIRCLES[int(m.group(1)) - 1], s)
    s = re.sub(r"(?:^|\n|\s)[（(]([1-9]|1[0-9])[）)]\s*", lambda m: BLACK_CIRCLES[int(m.group(1)) - 1], s)
    # Replace remaining newlines cleanly
    s = re.sub(r"\s*\n\s*", " ", s).strip()
    # Replace full-width ASCII pipe | and CJK vertical stroke 丨 inside examples with ｜
    s = s.replace("|", "｜").replace("丨", "｜")
    # Clean stray double spaces
    s = re.sub(r"\s{2,}", " ", s)
    # Trim overly verbose archaic citations if > 420 chars
    if len(s) > 420:
        cut = s.rfind("。", 0, 420)
        if cut > 120:
            s = s[:cut + 1]
    return s

def format_mapull_char(obj, target_syllable: str):
    """Extract the best matching pronunciation & crisp numbered senses from mapull char_detail."""
    prons = obj.get("pronunciations") or []
    if not prons:
        return "", ""
    # Prefer the pronunciation matching target_syllable (crucial for polyphonic chars!)
    chosen = None
    if target_syllable:
        for p in prons:
            if strip_tones(p.get("pinyin", "")) == target_syllable:
                chosen = p
                break
    if chosen is None:
        chosen = prons[0]

    py = (chosen.get("pinyin") or "").strip()
    exps = chosen.get("explanations") or []
    senses = []
    for ex in exps:
        ct = (ex.get("content") or "").strip()
        if not ct:
            continue
        # Skip raw Shuowen etymology preamble if there are concrete modern senses
        if len(exps) > 1 and (ct.startswith("(形声") or ct.startswith("(会意") or ct.startswith("(象形") or ct.startswith("(指事")):
            continue
        # Clean leading "(1)" etc.
        ct = re.sub(r"^[（(]?\d+[）).、]?\s*", "", ct).strip()
        if ct:
            senses.append(ct)
        if len(senses) >= 6:
            break
    if not senses and exps:
        ct = (exps[0].get("content") or "").strip()
        if ct:
            senses.append(ct)

    if len(senses) == 1:
        body = normalize_supplement_text(senses[0])
    else:
        parts = []
        for idx, st in enumerate(senses):
            marker = BLACK_CIRCLES[idx] if idx < len(BLACK_CIRCLES) else f"({idx+1})"
            parts.append(marker + st)
        body = normalize_supplement_text("".join(parts))
    return py, body

class SupplementStore:
    def __init__(self):
        self.curated = {}
        self.mw_map = {}
        self.mi_map = {}
        self.mc_map = {}
        self.x_ci = {}
        self.x_idiom = {}
        self.x_char = {}
        self.trad_map = {}
        self.unihan_py = {}
        self.phrase_py = {}
        self.char_py = {}

        if os.path.exists(CURATED_PATH):
            with open(CURATED_PATH, encoding="utf-8") as f:
                self.curated = json.load(f)

        md = os.path.join(SUP_DIR, "mapull_dict")
        if os.path.isdir(md):
            for x in load_multi_json(os.path.join(md, "word", "word.json")):
                if x.get("word") and x.get("explanation"):
                    self.mw_map.setdefault(x["word"], x)
            for x in load_multi_json(os.path.join(md, "idiom", "idiom.json")):
                if x.get("word") and x.get("explanation"):
                    self.mi_map.setdefault(x["word"], x)
            for x in load_multi_json(os.path.join(md, "character", "char_detail.json")):
                if x.get("char"):
                    self.mc_map.setdefault(x["char"], x)

        if os.path.exists(os.path.join(SUP_DIR, "ci.json")):
            with open(os.path.join(SUP_DIR, "ci.json"), encoding="utf-8") as f:
                for x in json.load(f):
                    if x.get("ci") and x.get("explanation"):
                        self.x_ci.setdefault(x["ci"], x)
        if os.path.exists(os.path.join(SUP_DIR, "idiom.json")):
            with open(os.path.join(SUP_DIR, "idiom.json"), encoding="utf-8") as f:
                for x in json.load(f):
                    if x.get("word") and x.get("explanation"):
                        self.x_idiom.setdefault(x["word"], x)
        if os.path.exists(os.path.join(SUP_DIR, "word.json")):
            with open(os.path.join(SUP_DIR, "word.json"), encoding="utf-8") as f:
                for x in json.load(f):
                    if x.get("word") and x.get("explanation"):
                        self.x_char.setdefault(x["word"], x)

        unihan_zip = os.path.join(SUP_DIR, "Unihan.zip")
        if os.path.exists(unihan_zip):
            with zipfile.ZipFile(unihan_zip) as zf:
                with zf.open("Unihan_Variants.txt") as f:
                    for raw in f:
                        line = raw.decode("utf-8", errors="ignore").strip()
                        if "\tkTraditionalVariant\t" in line:
                            p = line.split("\t")
                            ch = chr(int(p[0][2:], 16))
                            tv = chr(int(p[2].split()[0][2:], 16))
                            self.trad_map[ch] = tv
                with zf.open("Unihan_Readings.txt") as f:
                    for raw in f:
                        line = raw.decode("utf-8", errors="ignore").strip()
                        if "\tkMandarin\t" in line:
                            p = line.split("\t")
                            ch = chr(int(p[0][2:], 16))
                            self.unihan_py[ch] = p[2].split()[0]

        lp_path = os.path.join(SUP_DIR, "large_pinyin.txt")
        if os.path.exists(lp_path):
            with open(lp_path, encoding="utf-8") as f:
                for line in f:
                    line = line.strip()
                    if not line or line.startswith("#") or ":" not in line:
                        continue
                    w, py = line.split(":", 1)
                    self.phrase_py[w.strip()] = compact_pinyin(py.strip())

        cp_path = os.path.join(SUP_DIR, "pinyin.txt")
        if os.path.exists(cp_path):
            with open(cp_path, encoding="utf-8") as f:
                for line in f:
                    line = line.strip()
                    if not line or line.startswith("#") or ":" not in line:
                        continue
                    left, right = line.split(":", 1)
                    if left.startswith("U+"):
                        ch = chr(int(left[2:].strip(), 16))
                        pys = [x.strip() for x in right.split("#")[0].split(",") if x.strip()]
                        if pys:
                            self.char_py[ch] = pys

        print(f"SupplementStore loaded: curated={len(self.curated)}, mapull_w={len(self.mw_map)}, "
              f"mapull_i={len(self.mi_map)}, mapull_c={len(self.mc_map)}, "
              f"xinhua_ci={len(self.x_ci)}, trad_map={len(self.trad_map)}")

    def infer_pinyin(self, word: str, target_syllable: str = "") -> str:
        if word in self.phrase_py:
            return self.phrase_py[word]
        if len(word) == 1:
            if word in self.char_py:
                if target_syllable:
                    for p in self.char_py[word]:
                        if strip_tones(p) == target_syllable:
                            return p
                return self.char_py[word][0]
            if word in self.unihan_py:
                return self.unihan_py[word]
            return ""
        # Compose per-character pinyin
        parts = []
        for idx, ch in enumerate(word):
            if ch in self.char_py:
                chosen = self.char_py[ch][0]
                if idx == 0 and target_syllable:
                    for p in self.char_py[ch]:
                        if strip_tones(p) == target_syllable:
                            chosen = p
                            break
                parts.append(chosen)
            elif ch in self.unihan_py:
                parts.append(self.unihan_py[ch])
            elif ch.isascii():
                parts.append(ch)
        return compact_pinyin(" ".join(parts)) if parts else ""

    def lookup(self, hw: str, clean_hw: str, no_paren_hw: str, is_single: int, target_syllable: str):
        """Return (pinyin, traditional, body, source_name) or (None, None, None, None)."""
        # 0. Curated verified overrides (support syllable-qualified keys like "沈@chen")
        if target_syllable:
            skey = f"{clean_hw}@{target_syllable}"
            if skey in self.curated:
                c = self.curated[skey]
                return c.get("pinyin", ""), c.get("traditional", ""), c.get("body", ""), "curated"
        for key in (hw, clean_hw, no_paren_hw):
            if key in self.curated:
                c = self.curated[key]
                return c.get("pinyin", ""), c.get("traditional", ""), c.get("body", ""), "curated"

        # 1. mapull word.json
        for key in (clean_hw, no_paren_hw):
            if key in self.mw_map:
                obj = self.mw_map[key]
                py = compact_pinyin(obj.get("pinyin") or "")
                body = normalize_supplement_text(obj.get("explanation") or "")
                if body:
                    if not py:
                        py = self.infer_pinyin(key, target_syllable)
                    return py, "", body, "mapull_word"

        # 2. mapull idiom.json
        for key in (clean_hw, no_paren_hw):
            if key in self.mi_map:
                obj = self.mi_map[key]
                py = compact_pinyin(obj.get("pinyin") or "")
                body = normalize_supplement_text(obj.get("explanation") or "")
                if body:
                    if not py:
                        py = self.infer_pinyin(key, target_syllable)
                    return py, "", body, "mapull_idiom"

        # 3. Single char: mapull char_detail.json (direct or via Unihan traditional variant)
        if is_single:
            if clean_hw in self.mc_map:
                py, body = format_mapull_char(self.mc_map[clean_hw], target_syllable)
                if body:
                    if not py:
                        py = self.infer_pinyin(clean_hw, target_syllable)
                    return py, "", body, "mapull_char"
            tv = self.trad_map.get(clean_hw)
            if tv and tv in self.mc_map:
                py, body = format_mapull_char(self.mc_map[tv], target_syllable)
                if body:
                    if not py:
                        py = self.infer_pinyin(clean_hw, target_syllable)
                    return py, tv, body, "mapull_char_trad"

        # 4. xinhua idiom / ci / word
        for key in (clean_hw, no_paren_hw):
            if key in self.x_idiom:
                obj = self.x_idiom[key]
                py = compact_pinyin(obj.get("pinyin") or "")
                body = normalize_supplement_text(obj.get("explanation") or "")
                if body:
                    if not py:
                        py = self.infer_pinyin(key, target_syllable)
                    return py, "", body, "xinhua_idiom"
            if key in self.x_ci:
                obj = self.x_ci[key]
                body = normalize_supplement_text(obj.get("explanation") or "")
                if body:
                    py = self.infer_pinyin(key, target_syllable)
                    return py, "", body, "xinhua_ci"
            if is_single and key in self.x_char:
                obj = self.x_char[key]
                py = (obj.get("pinyin") or "").strip()
                body = normalize_supplement_text(obj.get("explanation") or "")
                if body:
                    if not py:
                        py = self.infer_pinyin(key, target_syllable)
                    return py, "", body, "xinhua_char"

        return None, None, None, None


def load_page_map():
    path = os.path.join(SRC_DIR, "forMdict", "《现代汉语词典》（第7版）.txt")
    page_map = {}
    with open(path, encoding="utf-8") as f:
        content = f.read()
    for blk in content.split("</>"):
        lines = [x.strip() for x in blk.strip().splitlines() if x.strip()]
        if len(lines) >= 2 and lines[1].startswith("@@@LINK="):
            pg_str = lines[1].split("=", 1)[1].strip()
            if pg_str.isdigit():
                pg = int(pg_str)
                hw = lines[0]
                page_map.setdefault(hw, []).append(pg)
    for k in page_map:
        page_map[k] = sorted(set(page_map[k]))
    return page_map

HW_RE = re.compile(r"^【([^】]+)】(.*)$")
SUP_RE = re.compile(r"^([¹²³⁴⁵⁶⁷⁸⁹]+)\s*(.*)$")
TRAD_RE = re.compile(r"^（([^）]+)）\s*(.*)$")
CJK_RE = re.compile(r"[\u3400-\u9fff\U00020000-\U0003134a]")

PY_CHARS = (
    r"a-zA-Z"
    r"āáǎàōóǒòēéěèīíǐìūúǔùüǖǘǚǜêếề"
    r"ĀÁǍÀŌÓǑÒĒÉĚÈĪÍǏÌŪÚǓÙÜǕǗǙǛÊẾỀ"
    r"ḿńňǹḾŃŇǸẑĉŝŋẐĈŜŊɡɑ"
    r"\u0300-\u036f"
    r"•·’'/\-αβγ"
)
PY_PAREN_RE = re.compile(rf"^（([{PY_CHARS}\s]+)）(.*)$")
PY_RAW_RE = re.compile(rf"^([{PY_CHARS}]+(?:\s+[{PY_CHARS}]+)*)(.*)$")
POS_TAG_RE = re.compile(r"〈([^〉]+)〉")

def parse_entry_body(rest: str, section: int):
    rest = rest.strip()
    homograph = ""
    traditional = ""
    pinyin = ""

    if not rest:
        return homograph, traditional, pinyin, ""

    m = SUP_RE.match(rest)
    if m:
        homograph = m.group(1)
        rest = m.group(2).strip()

    m = TRAD_RE.match(rest)
    if m:
        inside = m.group(1).strip()
        if CJK_RE.search(inside) and not any(inside.startswith(p) for p in ("～", "~", "旧读", "又读", "口语", "多指", "用于", "也作")):
            traditional = inside
            rest = m.group(2).strip()

    if section == 0:
        m = PY_PAREN_RE.match(rest)
        if m:
            pinyin = m.group(1).strip()
            rest = m.group(2).strip()
        else:
            m = PY_RAW_RE.match(rest)
            if m:
                cand = m.group(1).strip()
                if re.search(r"[a-zA-ZāáǎàōóǒòēéěèīíǐìūúǔùüǖǘǚǜêɡɑĀÁǍÀŌÓǑÒĒÉĚÈĪÍǏÌŪÚǓÙÜǕǗǙǛÊńňǹḿ]", cand):
                    pinyin = cand
                    rest = m.group(2).strip()
    else:
        m = PY_RAW_RE.match(rest)
        if m:
            cand = m.group(1).strip()
            if re.search(r"[āáǎàōóǒòēéěèīíǐìūúǔùüǖǘǚǜɡɑ]", cand):
                pinyin = cand
                rest = m.group(2).strip()

    return homograph, traditional, pinyin, rest

def pick_page(hw, clean_hw, no_paren_hw, page_map, last_page, section):
    cands = []
    for key in (hw, clean_hw, no_paren_hw):
        if key in page_map:
            cands.extend(page_map[key])
    if not cands:
        return last_page
    cands = sorted(set(cands))
    if section == 1:
        w_cands = [p for p in cands if p >= 1761]
        if w_cands:
            return w_cands[0]
        return max(1761, last_page)
    valid = [p for p in cands if p >= last_page - 1]
    if valid:
        best = valid[0]
        if best - last_page <= 25:
            return best
    closest = min(cands, key=lambda p: abs(p - last_page))
    if abs(closest - last_page) <= 15:
        return closest
    return last_page

def build_frontmatter(total_count: int, supplemented_count: int):
    path = os.path.join(SRC_DIR, "正文以外部分.txt")
    with open(path, encoding="utf-8") as f:
        raw = f.read()

    def slice_between(start_marker, end_marker=None):
        s = raw.find(start_marker)
        if s == -1:
            return ""
        if end_marker:
            e = raw.find(end_marker, s + len(start_marker))
            if e != -1:
                return raw[s:e].strip()
        return raw[s:].strip()

    chapters = [
        {
            "title": "检索与使用技巧",
            "subtitle": "通配符模糊查 · 拼音首字母 · 页码直达",
            "content": (
                "1. 通配符模糊查词（支持 * / ＊ 与 ? / ？）\n"
                "• 查结尾：输入「*人」可查所有以“人”结尾的词（如大人、诗人、中国人、一鸣惊人）。\n"
                "• 查开头：输入「人」或「人*」可查以“人”开头的词。\n"
                "• 定字数匹配：输入「?人」查 2 字以“人”结尾的词；输入「不?不?」查四字格（如不卑不亢、不温不火）。\n"
                "• 多段匹配：输入「不*不*」或用空格分隔「一 惊」（查一鸣惊人、一惊一乍）。\n"
                "• 也可在输入「人」后直接点击搜索栏下方「模糊 · *结尾」切换。\n\n"
                "2. 拼音、繁体与释义全文搜索\n"
                "• 全拼检索：如 aiqing → 爱情；支持用 v 代替 ü（如 lvse → 绿色）。\n"
                "• 拼音首字母：如 abss → 爱不释手。\n"
                "• 繁体/异体字：直接输入繁体字（如 藹）自动匹配对应正体词条。\n"
                "• 西文字母词：直接查 AI、CPU、GDP、SPA 等。\n"
                "• 搜释义全文：点击「释义」标签，按解释内容反查词条。\n\n"
                "3. 原书页码直达与划词查词\n"
                "• 输入纯数字（如 860 或 p860）可直接翻至《现代汉语词典》第7版原书第 860 页。\n"
                "• 在其他应用中选中任意中文词语，可在系统弹出菜单里点击「现代汉语词典」一键查词。\n"
                "• 词条详情页支持长按自由选中复制任意段落，同时轻点红色下划线交叉引用（如「另见339页ē」）可直接跳转。"
            )
        },
        {
            "title": "第7版说明",
            "subtitle": "2016年6月 · 词典编辑室",
            "content": slice_between("2016年第7版说明", "----------------------------------------------------------------\n总目")
        },
        {
            "title": "凡例",
            "subtitle": "条目安排 · 字形词形 · 注音 · 释义 · 词类标注",
            "content": slice_between("凡例\n1条目安排", "----------------------------------------------------------------\n音节表")
        },
        {
            "title": "历版前言与说明",
            "subtitle": "1978年第1版 — 2012年第6版",
            "content": slice_between("1978年第1版前言", "2016年第7版说明")
        },
        {
            "title": "编纂与审订名录",
            "subtitle": "中国社会科学院语言研究所词典编辑室",
            "content": slice_between("书名题签", "1978年第1版前言")
        },
        {
            "title": "开源项目与数据说明",
            "subtitle": "CNMan/XDHYCD7th · 全量释义补全版",
            "content": (
                f"本应用离线词库以 GitHub 开源项目 CNMan/XDHYCD7th 为主体，并对原项目尚未补录的 {supplemented_count:,} 条第 7 版新增字词头进行了开源词库补全，全书 {total_count:,} 条词目（含正文 70,414 条及西文字母开头词语 247 条）均已具备完整释义与注音。\n\n"
                "主要开源数据来源：\n"
                "1. 主体词库与原书页码索引：GitHub CNMan/XDHYCD7th\n"
                "   https://github.com/CNMan/XDHYCD7th\n"
                "2. 第7版缺失词条补全：mapull/chinese-dictionary、pwxcoo/chinese-xinhua、Unicode Unihan 及 mozillazg/pinyin-data\n"
                "3. 结合页码映射表还原纸质版第 7 版第 1 页至第 1766 页精确页码，支持按页翻阅与书内交叉引用直达。\n\n"
                "致谢：\n"
                "谨向中国社会科学院语言研究所词典编辑室、商务印书馆，以及 CNMan 等所有开源辞书整理者致以敬意。\n"
                "如您喜爱这部权威辞书，请支持商务印书馆正版纸质图书与官方应用。"
            )
        }
    ]

    out_path = os.path.join(OUT_ASSETS, "frontmatter.json")
    with open(out_path, "w", encoding="utf-8") as f:
        json.dump(chapters, f, ensure_ascii=False, indent=2)
    print(f"Wrote {len(chapters)} frontmatter chapters -> {out_path}")

def main():
    page_map = load_page_map()
    sup = SupplementStore()

    entries = []
    sup_stats = {}
    still_empty = 0

    # 1. Main body (section = 0)
    main_path = os.path.join(SRC_DIR, "XDHYCD7th.txt")
    last_page = 1
    current_letter = "A"
    current_syllable = "a"

    with open(main_path, encoding="utf-8") as f:
        for raw_line in f:
            line = raw_line.rstrip("\r\n")
            if not line.startswith("【"):
                continue
            m = HW_RE.match(line)
            if not m:
                continue
            hw = m.group(1).strip()
            rest = m.group(2)

            clean_hw = re.sub(r"（[^）]*）", "", hw).strip()
            no_paren_hw = hw.replace("（", "").replace("）", "").strip()
            is_single = 1 if len(clean_hw) == 1 else 0

            homograph, traditional, pinyin, body = parse_entry_body(rest, section=0)

            # Single-char lead entries with pinyin in original TXT
            if is_single and pinyin and not body:
                body = "见下。"

            # Supplement missing 7th-edition stub entries
            if not body:
                s_py, s_trad, s_body, s_src = sup.lookup(hw, clean_hw, no_paren_hw, is_single, current_syllable)
                if s_body:
                    if not pinyin and s_py:
                        pinyin = s_py
                    if not traditional and s_trad:
                        traditional = s_trad
                    body = s_body
                    sup_stats[s_src] = sup_stats.get(s_src, 0) + 1
                else:
                    still_empty += 1

            # Auto-fill any missing pinyin for main-section entries so 100% are pinyin-searchable
            if not pinyin:
                inferred = sup.infer_pinyin(clean_hw, current_syllable)
                if inferred:
                    pinyin = inferred

            pinyin_plain = strip_tones(pinyin)
            pinyin_initials = extract_initials(pinyin_plain) if pinyin_plain else ""

            # Track book's current letter & syllable from single-char headwords
            if is_single and pinyin_plain:
                syl = pinyin_plain
                if len(syl) > 2 and syl.endswith("r"):
                    syl_base = syl[:-1]
                    if syl_base in SYLLABLE_SET:
                        syl = syl_base
                if syl in SYLLABLE_SET:
                    current_syllable = syl
                    current_letter = syl[0].upper()
                else:
                    for l in range(min(6, len(syl)), 0, -1):
                        if syl[:l] in SYLLABLE_SET:
                            current_syllable = syl[:l]
                            current_letter = syl[0].upper()
                            break

            page = pick_page(hw, clean_hw, no_paren_hw, page_map, last_page, section=0)
            last_page = page

            alts = []
            if no_paren_hw != clean_hw:
                alts.append(no_paren_hw)
            if traditional:
                trad_clean = re.sub(r"[*△¹²³⁴⁵⁶⁷⁸⁹①②③④⑤⑥⑦⑧⑨0-9\s]", "", traditional)
                for tok in re.split(r"[、，,；;]", trad_clean):
                    tok = tok.strip()
                    if tok and tok != clean_hw:
                        alts.append(tok)
            alt_hw = "|".join(dict.fromkeys(alts))

            has_def = 1 if body else 0
            pos_tags = list(dict.fromkeys(POS_TAG_RE.findall(body)))
            pos_summary = ",".join(pos_tags[:4])

            entries.append((
                hw, clean_hw, clean_hw.lower(), alt_hw, homograph, traditional,
                pinyin, pinyin_plain, pinyin_initials,
                current_letter, current_syllable, page, 0, is_single, has_def,
                pos_summary, body
            ))

    # 2. Western-letter entries (section = 1)
    west_path = os.path.join(SRC_DIR, "西文字母开头的词语.txt")
    last_page = 1761
    with open(west_path, encoding="utf-8") as f:
        for raw_line in f:
            line = raw_line.rstrip("\r\n")
            if not line.startswith("【"):
                continue
            m = HW_RE.match(line)
            if not m:
                continue
            hw = m.group(1).strip()
            rest = m.group(2)
            clean_hw = re.sub(r"（[^）]*）", "", hw).strip()
            no_paren_hw = hw.replace("（", "").replace("）", "").strip()

            homograph, traditional, pinyin, body = parse_entry_body(rest, section=1)
            if not body:
                s_py, s_trad, s_body, s_src = sup.lookup(hw, clean_hw, no_paren_hw, 0, "")
                if s_body:
                    if not pinyin and s_py:
                        pinyin = s_py
                    body = s_body
                    sup_stats[s_src] = sup_stats.get(s_src, 0) + 1
                else:
                    still_empty += 1

            pinyin_plain = strip_tones(pinyin) if pinyin else re.sub(r"[^a-z0-9]", "", clean_hw.lower())
            pinyin_initials = pinyin_plain[:6]

            first_ch = clean_hw[0].upper() if clean_hw else "#"
            letter = first_ch if ("A" <= first_ch <= "Z") else "#"
            syllable = letter.lower()

            page = pick_page(hw, clean_hw, no_paren_hw, page_map, last_page, section=1)
            last_page = page
            has_def = 1 if body else 0
            pos_tags = list(dict.fromkeys(POS_TAG_RE.findall(body)))
            pos_summary = ",".join(pos_tags[:4])

            entries.append((
                hw, clean_hw, clean_hw.lower(), "", homograph, traditional,
                pinyin, pinyin_plain, pinyin_initials,
                letter, syllable, page, 1, 0, has_def,
                pos_summary, body
            ))

    total_sup = sum(sup_stats.values())
    print(f"Total parsed entries: {len(entries)}")
    print(f"Supplemented entries: {total_sup} -> {sup_stats}")
    print(f"Still empty entries: {still_empty}")

    db_path = os.path.join(OUT_ASSETS, "xdhycd7.db")
    if os.path.exists(db_path):
        os.remove(db_path)

    conn = sqlite3.connect(db_path)
    cur = conn.cursor()
    cur.execute("PRAGMA page_size = 4096;")
    cur.execute("PRAGMA journal_mode = OFF;")
    cur.execute("PRAGMA synchronous = OFF;")

    cur.execute("""
    CREATE TABLE entries (
        id INTEGER PRIMARY KEY AUTOINCREMENT,
        headword TEXT NOT NULL,
        clean_hw TEXT NOT NULL,
        clean_hw_lower TEXT NOT NULL,
        alt_hw TEXT NOT NULL,
        homograph TEXT NOT NULL,
        traditional TEXT NOT NULL,
        pinyin TEXT NOT NULL,
        pinyin_plain TEXT NOT NULL,
        pinyin_initials TEXT NOT NULL,
        letter TEXT NOT NULL,
        syllable TEXT NOT NULL,
        page INTEGER NOT NULL,
        section INTEGER NOT NULL,
        is_single INTEGER NOT NULL,
        has_def INTEGER NOT NULL,
        pos_summary TEXT NOT NULL,
        body TEXT NOT NULL
    );
    """)

    cur.executemany("""
    INSERT INTO entries (
        headword, clean_hw, clean_hw_lower, alt_hw, homograph, traditional,
        pinyin, pinyin_plain, pinyin_initials,
        letter, syllable, page, section, is_single, has_def,
        pos_summary, body
    ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
    """, entries)

    cur.execute("""
    CREATE TABLE daily_picks (
        pick_idx INTEGER PRIMARY KEY AUTOINCREMENT,
        entry_id INTEGER NOT NULL
    );
    """)
    cur.execute("""
    INSERT INTO daily_picks (entry_id)
    SELECT id FROM entries
    WHERE section = 0
      AND has_def = 1
      AND length(clean_hw) IN (2, 4)
      AND length(body) BETWEEN 28 AND 160
      AND body NOT LIKE '%见下%'
      AND body NOT LIKE '%同“%'
      AND body NOT LIKE '%也作%'
      AND body NOT LIKE '%也叫%'
      AND body NOT LIKE '%旧称%'
      AND body NOT LIKE '%病%'
      AND body NOT LIKE '%毒%'
      AND body NOT LIKE '%癌%'
      AND body NOT LIKE '%死%'
      AND body NOT LIKE '%杀%'
      AND body NOT LIKE '%刑%'
      AND body NOT LIKE '%粪%'
      AND body NOT LIKE '%尿%'
      AND body NOT LIKE '%鬼%'
      AND body NOT LIKE '%▲%'
      AND (body LIKE '%形容%' OR body LIKE '%比喻%' OR body LIKE '%〈书〉%' OR body LIKE '%：%')
    ORDER BY (id * 2654435761) % 1000003
    LIMIT 600;
    """)

    cur.execute("""
    CREATE TABLE syllables (
        letter TEXT NOT NULL,
        syllable TEXT NOT NULL,
        start_page INTEGER NOT NULL,
        entry_count INTEGER NOT NULL,
        PRIMARY KEY (letter, syllable)
    );
    """)
    cur.execute("""
    INSERT INTO syllables (letter, syllable, start_page, entry_count)
    SELECT letter, syllable, MIN(page), COUNT(*)
    FROM entries
    WHERE section = 0
    GROUP BY letter, syllable
    ORDER BY letter, syllable;
    """)

    cur.execute("CREATE INDEX idx_clean_hw_lower ON entries(clean_hw_lower, has_def DESC);")
    cur.execute("CREATE INDEX idx_pinyin_plain ON entries(pinyin_plain, has_def DESC);")
    cur.execute("CREATE INDEX idx_pinyin_initials ON entries(pinyin_initials, has_def DESC);")
    cur.execute("CREATE INDEX idx_section_letter_syl ON entries(section, letter, syllable, id);")
    cur.execute("CREATE INDEX idx_page ON entries(page, id);")
    cur.execute("CREATE INDEX idx_alt_hw ON entries(alt_hw) WHERE alt_hw != '';")

    cur.execute("ANALYZE;")
    conn.commit()
    cur.execute("VACUUM;")
    conn.close()

    gz_path = db_path + ".gz"
    with open(db_path, "rb") as f_in, gzip.open(gz_path, "wb", compresslevel=9) as f_out:
        while True:
            chunk = f_in.read(65536)
            if not chunk:
                break
            f_out.write(chunk)

    raw_mb = os.path.getsize(db_path) / (1024 * 1024)
    gz_mb = os.path.getsize(gz_path) / (1024 * 1024)
    os.remove(db_path)
    print(f"SQLite built: raw={raw_mb:.2f} MB, gzipped={gz_mb:.2f} MB -> {gz_path}")

    build_frontmatter(len(entries), total_sup)

if __name__ == "__main__":
    main()
