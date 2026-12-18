#!/usr/bin/env python3
"""Generate 24 solar-term dates per year from the Hong Kong Observatory annual calendar PDF.

Source: https://www.weather.gov.hk/tc/gts/time/calendar/
Usage: python -m pip install pypdf && python tools/generate_solar_terms.py --start-year 2026 --years 3
"""
from __future__ import annotations
import argparse, datetime, io, json, re, urllib.request
from pathlib import Path

TERMS = ["小寒", "大寒", "立春", "雨水", "惊蛰", "春分", "清明", "谷雨", "立夏", "小满", "芒种", "夏至", "小暑", "大暑", "立秋", "处暑", "白露", "秋分", "寒露", "霜降", "立冬", "小雪", "大雪", "冬至"]
HKO_TERMS = ["小寒", "大寒", "立春", "雨水", "驚蟄", "春分", "清明", "穀雨", "立夏", "小滿", "芒種", "夏至", "小暑", "大暑", "立秋", "處暑", "白露", "秋分", "寒露", "霜降", "立冬", "小雪", "大雪", "冬至"]
PDF_URL = "https://www.weather.gov.hk/tc/gts/time/calendar/pdf/files/{year}.pdf"
DEFAULT_OUTPUT = Path("app/src/main/assets/solar_terms.json")

def extract_year(year: int) -> dict[str, str]:
    try:
        from pypdf import PdfReader
    except ImportError as exc:
        raise SystemExit("请先安装依赖：python -m pip install pypdf") from exc
    request = urllib.request.Request(PDF_URL.format(year=year), headers={"User-Agent": "MySchedule-SolarTerm-Generator/1.0"})
    with urllib.request.urlopen(request, timeout=30) as response:
        pdf = PdfReader(io.BytesIO(response.read()))
    text = "\n".join(page.extract_text() or "" for page in pdf.pages)
    result: dict[str, str] = {}
    for month in range(1, 13):
        first, second = HKO_TERMS[(month - 1) * 2:(month - 1) * 2 + 2]
        app_names = TERMS[(month - 1) * 2:(month - 1) * 2 + 2]
        pair = re.compile(
            re.escape(first) + r"\\s*[：:]\\s*" + re.escape(second)
            + r"\\s*[：:]\\s*(\\d{1,2})\\s*日\\s*(\\d{1,2})\\s*日?"
        )
        match = pair.search(text)
        if not match:
            raise ValueError(f"{year} 年第 {month} 月节气日期解析失败：{first}/{second}")
        for name, day_text in zip(app_names, match.groups()):
            date = datetime.date(year, month, int(day_text))
            result[date.isoformat()] = name
    if len(result) != 24:
        raise ValueError(f"{year} 年节气记录数量异常：{len(result)}")
    return result

def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--start-year", type=int, default=datetime.date.today().year)
    parser.add_argument("--years", type=int, default=3)
    parser.add_argument("--output", type=Path, default=DEFAULT_OUTPUT)
    args = parser.parse_args()
    if not 1 <= args.years <= 10:
        parser.error("--years 必须在 1–10 之间")
    data: dict[str, str] = {}
    for year in range(args.start_year, args.start_year + args.years):
        year_data = extract_year(year)
        data.update(year_data)
        print(f"{year}: 24 个节气通过校验")
    args.output.parent.mkdir(parents=True, exist_ok=True)
    args.output.write_text(json.dumps(dict(sorted(data.items())), ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(f"已生成 {len(data)} 条节气记录：{args.output}")

if __name__ == "__main__":
    main()
