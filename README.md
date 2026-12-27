# 现代汉语词典（第7版）· 现代极简纸书风 Android 原生应用

基于开源项目 [CNMan/XDHYCD7th](https://github.com/CNMan/XDHYCD7th) 构建的纯原生 Android 离线词典应用（**仅 6.8 MB**，零第三方 UI 框架冗余，毫秒级冷启动）。

> **下载安装**：前往本仓库 [Releases](https://github.com/Zhu-junwei/XDHYCD7th-PaperDict/releases) 页面下载最新已签名 APK（支持 Android 6.0 – Android 15）。

---

## 核心特性

- **现代极简纸书美学**
  - 内置三套护眼纸书主题：**宣纸素笺**（默认）、**古籍笺黄**、**夜读墨砚**，联动状态栏与导航栏明暗适配。
  - 印泥朱砂红 (`#9E2A2B`) 书脊点缀 + 上粗下细双书眉线，支持宋体（纸书衬线）/ 黑体（现代无衬线）与 4 档字号自由调节。
  - 首页极简留白：搜索栏 + 完整版「每日一词」卡片（支持直接长按选词、朗读与换一词）+ 最近查阅；设置与卷首说明统一收纳于「藏书 → 设置」次级页面。

- **辞书级结构化排版**
  - 严格还原《现代汉语词典》第7版《凡例》体例：12 大词类（`名/动/形/副…`）渲染为**方框词类标记**，`书/方/口/古` 渲染为纸色语体徽章，多义项（`❶❷❸`）自动分段，例句采用松烟青墨色。
  - **书内交叉引用直达**：正文中的 `另见339页ē`、`见860页【罗汉】`、`同“啊”` 等可直接点击精准跳转并支持多级返回。
  - **长按自由选词复制**：支持在释义正文中自由长按拖选任意字句复制，同时不冲突单点交叉引用跳转。

- **70,661 条全量词库（100% 完整释义）**
  - 收录正文 **70,414 条** + 西文字母开头词语 **247 条**，对原开源项目尚未补录的 **4,197 条第 7 版新增词头**结合开源词库完成 100% 补全。
  - 还原纸质版第 7 版 **第 1 – 1766 页**精确页码，支持右侧书口 `A–Z` 音序滑动索引、415 音节筛选与滑块按页翻阅。

- **多维模糊查词与实用体验**
  - 支持简/繁体汉字、全拼（`v` 代 `ü`，如 `lvse`）、拼音首字母（如 `abss`）、西文缩写（`AI` / `CPU` / `SPA`）、纯数字直达原书页码（如 `860`）以及释义全文反查。
  - 支持通配符与模糊检索：`*人`（查“人”结尾）、`?人`（查 2 字“人”结尾）、`不?不?`（查四字格）、`一 惊`（空格多段模糊查）。
  - **本地 + 在线双引擎朗读**：优先调用系统离线中文 TTS，无本地中文语音时自动切换在线标准普通话朗读。
  - 支持 Android 系统**划词查词**（`PROCESS_TEXT`），在任意应用选中中文词语即可一键查词。
  - 内置《检索与使用技巧》《第7版说明》《凡例》《历版前言》《编纂与审订名录》卷首阅读器。

---

## 目录结构

```text
.
├── app/
│   ├── AndroidManifest.xml
│   ├── res/                         # 矢量图标、自适应纸书图标与主题样式
│   └── src/com/xdhycd/paperdict/    # 纯原生 Android Java 源码
│       ├── MainActivity.java        # 检索首页 / 音序与纸页翻阅 / 藏书书签
│       ├── DetailActivity.java      # 辞书详情页（排版、朗读、字头/相关词、翻条）
│       ├── SettingsActivity.java    # 次级设置与卷首入口页
│       ├── FrontmatterActivity.java # 卷首说明与凡例阅读器
│       ├── DictRepository.java      # SQLite 检索（通配符/拼音/首字母/页码/书签）
│       ├── EntryFormatter.java      # 方框词类标记、义项分段、交叉引用解析
│       ├── VoicePlayer.java         # 本地 TTS + 在线标准普通话自动兜底朗读
│       ├── SelectableLinkTouchListener.java # 自由选词与点击链接共存
│       ├── PaperTheme.java          # 三套纸书配色与排版偏好管理
│       └── PaperViews.java          # 双书眉线、印章标签、右侧书口音序条
├── tools/
│   ├── fetch_sources.sh             # 拉取上游开源词典与拼音数据
│   ├── build_db.py                  # 词库解析、第7版补全与 SQLite 索引构建
│   └── curated_supplement.json      # 生僻扩展字、新元素及西文缩写核校补录
└── build.sh                         # 纯命令行轻量打包脚本（aapt2 + javac + d8 + apksigner）
```

---

## 从源码构建

环境要求：JDK 17+、Python 3.8+、Android SDK（`android-34.jar`、`r8.jar` / `d8`、`aapt2`、`zipalign`、`apksigner`）。

```bash
# 1. 拉取上游开源词库数据
./tools/fetch_sources.sh

# 2. 解析词库、补全第7版词条并构建压缩 SQLite 数据库
python3 tools/build_db.py

# 3. 编译、对齐并签名 APK（输出至 dist/）
./build.sh
```

可通过环境变量自定义构建工具路径与签名密钥：
- `JAVA_HOME`、`ANDROID_JAR`、`R8_JAR`
- `KEYSTORE`、`KEY_ALIAS`、`KEYSTORE_PASS`、`KEY_PASS`

---

## 开源数据致谢与声明

本项目应用代码以 [MIT License](LICENSE) 开源。离线词库整合自以下开源与开放数据项目，特此致谢：

1. [CNMan/XDHYCD7th](https://github.com/CNMan/XDHYCD7th) — 《现代汉语词典》（第7版）主体全文文本与页码索引
2. [mapull/chinese-dictionary](https://github.com/mapull/chinese-dictionary) — 开源汉语词语、成语与汉字详解数据
3. [pwxcoo/chinese-xinhua](https://github.com/pwxcoo/chinese-xinhua) — 中华新华字典开源数据库
4. [Unicode Unihan Database](https://unicode.org/charts/unihan.html) — 汉字繁简变体与读音映射
5. [mozillazg/pinyin-data](https://github.com/mozillazg/pinyin-data) & [phrase-pinyin-data](https://github.com/mozillazg/phrase-pinyin-data) — 汉语拼音数据

> **免责声明**：本项目仅用于汉语学习、技术研究与开源交流，请勿用于任何商业用途。如您喜爱这部权威辞书，请支持商务印书馆正版纸质图书及官方应用。
