#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
SRC_DIR="$ROOT/source_data"
SUP_DIR="$ROOT/source_supplement"

echo "==> Fetching CNMan/XDHYCD7th..."
if [ ! -d "$SRC_DIR/.git" ]; then
    git clone --depth 1 https://github.com/CNMan/XDHYCD7th.git "$SRC_DIR"
else
    git -C "$SRC_DIR" pull --ff-only
fi

mkdir -p "$SUP_DIR"

echo "==> Fetching mapull/chinese-dictionary..."
if [ ! -d "$SUP_DIR/mapull_dict/.git" ]; then
    git clone --depth 1 https://github.com/mapull/chinese-dictionary.git "$SUP_DIR/mapull_dict"
else
    git -C "$SUP_DIR/mapull_dict" pull --ff-only
fi

echo "==> Fetching pwxcoo/chinese-xinhua, mozillazg pinyin data, and Unicode Unihan..."
curl -fsSL -o "$SUP_DIR/word.json" "https://raw.githubusercontent.com/pwxcoo/chinese-xinhua/master/data/word.json"
curl -fsSL -o "$SUP_DIR/idiom.json" "https://raw.githubusercontent.com/pwxcoo/chinese-xinhua/master/data/idiom.json"
curl -fsSL -o "$SUP_DIR/ci.json" "https://raw.githubusercontent.com/pwxcoo/chinese-xinhua/master/data/ci.json"
curl -fsSL -o "$SUP_DIR/pinyin.txt" "https://raw.githubusercontent.com/mozillazg/pinyin-data/master/pinyin.txt"
curl -fsSL -o "$SUP_DIR/large_pinyin.txt" "https://raw.githubusercontent.com/mozillazg/phrase-pinyin-data/master/large_pinyin.txt"
curl -fsSL -o "$SUP_DIR/Unihan.zip" "https://www.unicode.org/Public/UCD/latest/ucd/Unihan.zip"

echo "==> All source datasets fetched cleanly."
