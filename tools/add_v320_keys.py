#!/usr/bin/env python3
"""一次性脚本：写入 v3.2.0 的 11 个语言键。

v3.2.0 是 3.x 的首个发布（3.0/3.1 的设计里程碑并入本版），主题是「两场缺席」：

1. 感染与静默共用一张地图，主导权会改变，并在改变时留下一句记述。
2. 结局分裂：清点会报出两个数字，并按版图选择不同的收尾。
3. 残片档案：玩家终于能在游戏内看到自己读过哪几段。

`en_us` / `zh_cn` 写真实文本；其余语言写英文回退，随后由翻译任务补齐。

**行尾按文件保留**（CRLF 与 LF 两种都存在，见 `check_lang_format.py`），
因此这里做文本层插入而不是 `json.dumps` 整体重写。

用法：python tools/add_v320_keys.py
"""

from __future__ import annotations

import json
import sys
from pathlib import Path

try:
    sys.stdout.reconfigure(encoding="utf-8", errors="replace")
except (AttributeError, ValueError):
    pass

LANG_DIR = Path("src/main/resources/assets/echoesofoblivion/lang")

KEYS = [
    # ---------------- 结局：版图清算 ----------------
    #
    # 两个数字并排。不用说「你选了哪边」——数字自己会说。
    # 顺序固定为「感染在前、静默在后」，与 play 中先有感染、后有仪器一致。
    ("message.echoesofoblivion.reckoning.tally",
     "Infected: %s. Silent: %s.",
     "已感染：%s。已静默：%s。"),

    # 静默主导的收尾。
    # 不称赞、不指责。它只指出一件更冷的事：**这份安静并不知道自己是一个决定**。
    ("message.echoesofoblivion.reckoning.closing.silence",
     "Most of it is quiet now. The quiet does not know that it was a choice.",
     "现在它大多是安静的。而安静并不知道这曾是一个选择。"),

    # 感染主导的收尾。
    # 这是给「什么都没做」的结局。措辞必须诚实但不控诉：
    # 「你从未选择别的」是事实，不是判决。
    ("message.echoesofoblivion.reckoning.closing.infection",
     "Most of it is still being taken. You never chose otherwise.",
     "它大多仍在被取走。你从未选择别的。"),

    # ---------------- 主导权切换的记述 ----------------
    #
    # 只有主导权真的改变时才出现，且冷却 10 分钟。
    # 三句都只是**陈述现状**，不带评价——玩家不是在打仗，他是在决定让哪种空缺更大。
    ("message.echoesofoblivion.balance.silence_leads",
     "The silence has more of it now than the infection does.",
     "现在占得更多的是寂静，而不是感染。"),
    ("message.echoesofoblivion.balance.infection_leads",
     "The infection has more of it now than the silence does.",
     "现在占得更多的是感染，而不是寂静。"),
    ("message.echoesofoblivion.balance.contested",
     "Neither absence is winning. Both are still growing.",
     "两种缺席谁都没有赢。两边都还在长。"),

    # ---------------- 残片档案 ----------------
    ("screen.echoesofoblivion.archive", "Archive", "档案"),

    # 两个 %s：已读数、总数。
    ("screen.echoesofoblivion.archive.progress",
     "%s of %s read",
     "已读 %s / %s"),

    # 未读条目的占位文案。
    # 刻意极短：它要看起来像一个**空位**，而不是一条被隐藏的内容。
    ("screen.echoesofoblivion.archive.unread", "Not read.", "未读。"),

    ("screen.echoesofoblivion.archive.hint",
     "Click a title to read it again. TAB returns to the codex.",
     "点击标题可重读。TAB 返回记忆图鉴。"),

    # 图鉴底部的 TAB 提示（v3.2.0 新增档案页签）。
    ("screen.echoesofoblivion.codex.tab_hint", "TAB: archive", "TAB：档案"),
]


def insert_keys(path: Path, locale: str) -> tuple[int, int]:
    raw_bytes = path.read_bytes()
    had_bom = raw_bytes.startswith(b"\xef\xbb\xbf")
    raw = raw_bytes.decode("utf-8-sig")

    use_crlf = raw.count("\r\n") > 0
    text = raw.replace("\r\n", "\n").rstrip("\n")

    data = json.loads(text)
    missing = [(k, en, zh) for k, en, zh in KEYS if k not in data]
    if not missing:
        return 0, len(data)

    lines = text.split("\n")
    close_index = max(i for i, line in enumerate(lines) if line.strip() == "}")
    body = lines[:close_index]

    last = body[-1]
    if not last.rstrip().endswith(",") and not last.rstrip().endswith("{"):
        body[-1] = last.rstrip() + ","

    for key, en, zh in missing:
        value = zh if locale == "zh_cn" else en
        body.append(f"  {json.dumps(key, ensure_ascii=False)}: "
                    f"{json.dumps(value, ensure_ascii=False)},")

    body[-1] = body[-1][:-1] if body[-1].endswith(",") else body[-1]

    lines = body + lines[close_index:]
    out = "\n".join(lines) + "\n"
    if use_crlf:
        out = out.replace("\n", "\r\n")

    encoded = out.encode("utf-8")
    if had_bom:
        encoded = b"\xef\xbb\xbf" + encoded
    path.write_bytes(encoded)

    return len(missing), len(data) + len(missing)


def main() -> int:
    files = sorted(LANG_DIR.glob("*.json"))
    if not files:
        print(f"在 {LANG_DIR} 下找不到语言文件")
        return 1

    print(f"本批共 {len(KEYS)} 个键\n")
    for path in files:
        added, total = insert_keys(path, path.stem)
        print(f"  {path.stem:<7} +{added} 键   共 {total} 键")

    print(f"\n完成：{len(files)} 个文件")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
