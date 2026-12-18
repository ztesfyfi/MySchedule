#!/usr/bin/env python3
"""Build a complete 1901-2100 lunar-date index from Hong Kong Observatory files.

The output is a UTF-8 pipe-delimited asset:
GregorianDate|LunarYear|LunarMonth|LunarDay|IsLeapMonth
Source files: https://data.weather.gov.hk/gts/time/calendar/text/T{year}c.txt
"""
from __future__ import annotations
import argparse
import concurrent.futures
import datetime as dt
import re
import time
import urllib.error
import urllib.request
from pathlib import Path

URL = "https://data.weather.gov.hk/gts/time/calendar/text/T{year}c.txt"
DATE_RE = re.compile(r"^(\d{4})年(\d{1,2})月(\d{1,2})日")
MONTHS = {
    "正月": 1, "二月": 2, "三月": 3, "四月": 4, "五月": 5, "六月": 6,
    "七月": 7, "八月": 8, "九月": 9, "十月": 10, "冬月": 11, "十一月": 11,
    "十二月": 12, "臘月": 12, "腊月": 12,
}
DAYS = {
    "初一": 1, "初二": 2, "初三": 3, "初四": 4, "初五": 5, "初六": 6,
    "初七": 7, "初八": 8, "初九": 9, "初十": 10, "十一": 11, "十二": 12,
    "十三": 13, "十四": 14, "十五": 15, "十六": 16, "十七": 17, "十八": 18,
    "十九": 19, "二十": 20, "廿一": 21, "廿二": 22, "廿三": 23, "廿四": 24,
    "廿五": 25, "廿六": 26, "廿七": 27, "廿八": 28, "廿九": 29, "三十": 30,
}

def fetch_year(year: int) -> list[tuple[str, str]]:
    url = URL.format(year=year)
    last_error = None
    for attempt in range(4):
        try:
            request = urllib.request.Request(url, headers={"User-Agent": "MySchedule-Lunar-History-Generator/1.0"})
            with urllib.request.urlopen(request, timeout=35) as response:
                raw = response.read()
            text = raw.decode("big5")
            rows = []
            for line in text.splitlines():
                match = DATE_RE.match(line.strip())
                if not match:
                    continue
                fields = line.split()
                if len(fields) < 2:
                    continue
                gregorian = dt.date(int(match.group(1)), int(match.group(2)), int(match.group(3))).isoformat()
                rows.append((gregorian, fields[1].replace("閏", "闰").replace("臘", "腊")))
            expected = 366 if (dt.date(year, 12, 31) - dt.date(year, 1, 1)).days == 365 else 365
            if len(rows) not in (365, 366):
                raise ValueError(f"{year}: expected 365/366 records, got {len(rows)}")
            return rows
        except (OSError, urllib.error.URLError, UnicodeError, ValueError) as exc:
            last_error = exc
            if attempt < 3:
                time.sleep(1.5 * (attempt + 1))
    raise RuntimeError(f"Failed to download/parse {year}: {last_error}")

def parse_lunar_label(label: str) -> tuple[int, int, bool] | None:
    value = label.replace("闰", "閏")
    is_leap = value.startswith("閏")
    month_name = value[1:] if is_leap else value
    if month_name in MONTHS:
        return MONTHS[month_name], 1, is_leap
    day = DAYS.get(value)
    return None if day is None else (0, day, False)

def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--start-year", type=int, default=1901)
    parser.add_argument("--end-year", type=int, default=2100)
    parser.add_argument("--output", type=Path, default=Path("app/src/main/assets/lunar_history.txt"))
    args = parser.parse_args()
    if args.start_year < 1901 or args.end_year > 2100 or args.start_year > args.end_year:
        parser.error("HKO historical data supports years 1901–2100")

    years = range(args.start_year, args.end_year + 1)
    fetched: dict[int, list[tuple[str, str]]] = {}
    with concurrent.futures.ThreadPoolExecutor(max_workers=8) as pool:
        futures = {pool.submit(fetch_year, year): year for year in years}
        for future in concurrent.futures.as_completed(futures):
            year = futures[future]
            fetched[year] = future.result()
            print(f"{year}: downloaded {len(fetched[year])} days", flush=True)

    output = ["# HKO Gregorian|LunarYear|LunarMonth|LunarDay|IsLeapMonth"]
    for year in years:
        current_lunar_year = year - 1
        current_month = 11
        current_leap = False
        for gregorian, label in fetched[year]:
            parsed = parse_lunar_label(label)
            if parsed is None:
                raise ValueError(f"Unrecognized HKO lunar label on {gregorian}: {label}")
            month, day, leap = parsed
            if month:
                current_month, current_leap = month, leap
                if month == 1 and not leap:
                    current_lunar_year = int(gregorian[:4])
            else:
                month, leap = current_month, current_leap
            output.append(f"{gregorian}|{current_lunar_year}|{month}|{day}|{1 if leap else 0}")

    args.output.parent.mkdir(parents=True, exist_ok=True)
    args.output.write_text("\n".join(output) + "\n", encoding="utf-8")
    print(f"Generated {len(output)-1} lunar dates: {args.output}")

if __name__ == "__main__":
    main()
