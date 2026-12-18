#!/usr/bin/env python3
"""Generate a compact lunar-month index from ChineseZodiac.com and verify it with HKO.

Output rows: GregorianMonthStart|LunarYear|LunarMonth|IsLeapMonth|Days
ChineseZodiac.com data is CC BY 4.0; attribution is embedded in the asset.
"""
from __future__ import annotations

import argparse
import concurrent.futures
import datetime as dt
import json
import re
import time
import urllib.error
import urllib.request
from pathlib import Path

SOURCE_URL = "https://chinesezodiac.com/data/chinese-calendar/v1/lunar-months.json"
HKO_URL = "https://www.hko.gov.hk/tc/gts/time/calendar/text/files/T{year}c.txt"
USER_AGENT = "MySchedule-Lunar-Month-Index/2.0"
DATE_RE = re.compile(r"^(\\d{4})年(\\d{1,2})月(\\d{1,2})日")
MONTHS = {
    "正月": 1, "一月": 1, "二月": 2, "三月": 3, "四月": 4,
    "五月": 5, "六月": 6, "七月": 7, "八月": 8, "九月": 9,
    "十月": 10, "十一月": 11, "冬月": 11, "十二月": 12,
    "腊月": 12, "臘月": 12,
}


def download(url: str, attempts: int = 4) -> bytes:
    last_error: Exception | None = None
    for attempt in range(attempts):
        try:
            request = urllib.request.Request(url, headers={"User-Agent": USER_AGENT})
            with urllib.request.urlopen(request, timeout=40) as response:
                return response.read()
        except (OSError, urllib.error.URLError) as exc:
            last_error = exc
            if attempt + 1 < attempts:
                time.sleep(1.5 * (attempt + 1))
    raise RuntimeError(f"Download failed: {url}: {last_error}")


def decode_hko(raw: bytes) -> str:
    for encoding in ("utf-8-sig", "big5"):
        try:
            return raw.decode(encoding)
        except UnicodeDecodeError:
            pass
    raise UnicodeError("HKO text is neither UTF-8 nor Big5")


def load_source_months() -> list[dict]:
    payload = json.loads(download(SOURCE_URL).decode("utf-8-sig"))
    if payload.get("version") != "1.0.0" or payload.get("licence") != "CC-BY-4.0":
        raise ValueError("Unexpected ChineseZodiac dataset version or licence")
    rows = payload.get("rows")
    if not isinstance(rows, list) or not rows:
        raise ValueError("ChineseZodiac lunar-months.json has no rows")

    months = []
    previous_end: dt.date | None = None
    for index, row in enumerate(rows, 1):
        year = int(row["lunar_year"])
        month = int(row["month"])
        leap = bool(row["is_leap_month"])
        start = dt.date.fromisoformat(row["start"])
        end = dt.date.fromisoformat(row["end"])
        days = int(row["days"])
        if not 1900 <= year <= 2100 or not 1 <= month <= 12 or days not in (29, 30):
            raise ValueError(f"Invalid lunar month at source row {index}: {row}")
        if (end - start).days + 1 != days:
            raise ValueError(f"Month length mismatch at source row {index}: {row}")
        if previous_end is not None and start != previous_end + dt.timedelta(days=1):
            raise ValueError(f"Gap/overlap between lunar months at source row {index}")
        if index > 1 and start <= months[-1]["start"]:
            raise ValueError(f"Non-ascending lunar month start at source row {index}")
        months.append({
            "year": year, "month": month, "leap": leap,
            "start": start, "days": days, "end": end,
        })
        previous_end = end

    if months[0]["start"] > dt.date(1901, 1, 1) or months[-1]["end"] < dt.date(2100, 12, 31):
        raise ValueError("Source does not cover the complete 1901-2100 Gregorian range")
    return months


def hko_month_starts(year: int) -> list[tuple[dt.date, int, bool, int]]:
    text = decode_hko(download(HKO_URL.format(year=year)))
    found = []
    for line in text.splitlines():
        match = DATE_RE.match(line.strip())
        if not match:
            continue
        fields = line.split()
        if len(fields) < 2:
            continue
        label = fields[1].replace("閏", "闰").replace("臘", "腊")
        leap = label.startswith("闰")
        month_name = label[1:] if leap else label
        month = MONTHS.get(month_name)
        if month is None:
            continue
        gregorian = dt.date(int(match.group(1)), int(match.group(2)), int(match.group(3)))
        found.append((gregorian, month, leap, year))
    return found


def verify_with_hko(months: list[dict], start_year: int, end_year: int) -> int:
    years = range(start_year, end_year + 1)
    hko_starts = []
    with concurrent.futures.ThreadPoolExecutor(max_workers=8) as pool:
        futures = {pool.submit(hko_month_starts, year): year for year in years}
        for future in concurrent.futures.as_completed(futures):
            year = futures[future]
            hko_starts.extend(future.result())
            print(f"HKO {year}: downloaded verification table", flush=True)

    # HKO labels identify the month and leap status. The lunar year advances
    # only at a non-leap first month; its number is the Gregorian year then.
    hko_index: dict[dt.date, tuple[int, int, bool]] = {}
    lunar_year = start_year - 1
    for date, month, leap, gregorian_year in sorted(hko_starts):
        if month == 1 and not leap:
            lunar_year = gregorian_year
        hko_index[date] = (lunar_year, month, leap)

    checked = 0
    for row in months:
        date = row["start"]
        if not dt.date(start_year, 1, 1) <= date <= dt.date(end_year, 12, 31):
            continue
        actual = hko_index.get(date)
        expected = (row["year"], row["month"], row["leap"])
        if actual != expected:
            raise ValueError(
                f"HKO mismatch on {date}: ChineseZodiac={expected}, HKO={actual}"
            )
        checked += 1

    # Also ensure HKO did not report any month start missing from the source.
    source_dates = {
        row["start"]: (row["year"], row["month"], row["leap"])
        for row in months
        if dt.date(start_year, 1, 1) <= row["start"] <= dt.date(end_year, 12, 31)
    }
    for date, actual in hko_index.items():
        if dt.date(start_year, 1, 1) <= date <= dt.date(end_year, 12, 31):
            if source_dates.get(date) != actual:
                raise ValueError(f"HKO month start missing/different in source data: {date}: {actual}")
    if checked < (end_year - start_year + 1) * 11:
        raise ValueError(f"Too few HKO month starts were verified: {checked}")
    return checked


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--start-year", type=int, default=1901)
    parser.add_argument("--end-year", type=int, default=2100)
    parser.add_argument("--output", type=Path, default=Path("app/src/main/assets/lunar_months.txt"))
    parser.add_argument("--skip-hko-check", action="store_true")
    args = parser.parse_args()
    if args.start_year < 1901 or args.end_year > 2100 or args.start_year > args.end_year:
        parser.error("Supported Gregorian range is 1901–2100")

    months = load_source_months()
    verified = 0 if args.skip_hko_check else verify_with_hko(months, args.start_year, args.end_year)

    output = [
        "# ChineseZodiac.com Open Chinese Calendar Data v1.0.0; CC BY 4.0",
        "# Attribution: https://chinesezodiac.com/data/chinese-calendar",
        "# Verified against Hong Kong Observatory Gregorian-Lunar Calendar Conversion Tables.",
        "# GregorianMonthStart|LunarYear|LunarMonth|IsLeapMonth|Days",
    ]
    for row in months:
        if row["end"] < dt.date(args.start_year, 1, 1) or row["start"] > dt.date(args.end_year, 12, 31):
            continue
        output.append(
            f"{row['start'].isoformat()}|{row['year']}|{row['month']}|"
            f"{1 if row['leap'] else 0}|{row['days']}"
        )

    args.output.parent.mkdir(parents=True, exist_ok=True)
    args.output.write_text("\n".join(output) + "\n", encoding="utf-8")
    print(f"Generated {len(output) - 4} lunar months; HKO verified {verified} month starts: {args.output}")


if __name__ == "__main__":
    main()
