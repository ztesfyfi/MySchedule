#!/usr/bin/env python3
"""Generate the app's solar-term date asset from Hong Kong Observatory calendars.

Source: https://www.weather.gov.hk/tc/gts/time/calendar/
The HKO annual Gregorian/lunar calendar PDF publishes the official solar-term dates.
Usage: python tools/generate_solar_terms.py --start-year 2026 --years 3
Requires: pip install pypdf
"""
from __future__ import annotations

import argparse
import json
import re
import sys
import urllib.request
from pathlib import Path

TERMS = [
    "小寒", "大寒", "立春", "雨水", "惊蛰", "春分",
    "清明", "谷雨", "立夏", "小满", "芒种", "夏至",
    "小暑", "大暑", "立秋", "处暑", "白露", "秋分",
    "寒露", "霜降", "立冬", "小雪", "大雪", "冬至",
]
OUTPUT = Path("app/src/main/assets/solar_terms.json")
PDF_URL = "https://www.weather.gov.hk/tc/gts/time/calendar/pdf/files/{year}.pdf"


def extract_year(year: int) -> dict[str, str]:
    try:
        from pypdf import PdfReader
    except ImportError as exc:
        raise SystemExit("请先安装依赖：python -m pip install pypdf") from exc

    request = urllib.request.Request(
        PDF_URL.format(year=year),
        headers={"User-Agent": "MySchedule-SolarTerm-Generator/1.0"},
    )
    with urllib.request.urlopen(request, timeout=30) as response:
        pdf_bytes = response.read()

    import io
    text = "\n".join(page.extract_text() or "" for page in PdfReader(io.BytesIO(pdf_bytes)).pages)
    result: dict[str, str] = {}
    for index, name in enumerate(TERMS):
        next_name = TERMS[index + 1] if index + 1 < len(TERMS) else None
        start = text.find(name)
        if start < 0:
            raise ValueError(f"{year} 年香港天文台年历未找到节气：{name}")
        end = text.find(next_name, start + len(name)) if next_name else len(text)
        segment = text[start:end if end >= 0 else len(text)]
        match = re.search(r"(?:：|:)\s*(\d{1,2})\s*日", segment)
        if not match:
            # PDF text extraction may split the label and date across whitespace.
            match = re.search(r"(?:：|:)\s*(\d{1,2})", segment)
        if not match:
            raise ValueError(f"{year} 年节气日期解析失败：{name}")
        month = index // 2 + 1
        day = int(match.group(1))
        import datetime
        date = datetime.date(year, month, day)
        result[date.isoformat()] = name

    if len(result) != 24:
        raise ValueError(f"{year} 年节气数量异常：{len(result)}")
    return result


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--start-year", type=int, default=2026)
    parser.add_argument("--years", type=int, default=3)
    parser.add_argument("--output", type=Path, default=OUTPUT)
    args = parser.parse_args()
    if not 1 <= args.years <= 10:
        parser.error("--years 必须在 1–10 之间")

    generated: dict[str, str] = {}
    for year in range(args.start_year, args.start_year + args.years):
        generated.update(extract_year(year))
        print(f"{year}: 已验证 24 个节气")

    args.output.parent.mkdir(parents=True, exist_ok=True)
    args.output.write_text(
        json.dumps(dict(sorted(generated.items())), ensure_ascii=False, indent=2) + "\n",
        encoding="utf-8",
    )
    print(f"写入 {len(generated)} 条节气记录：{args.output}")


if __name__ == "__main__":
    main()
