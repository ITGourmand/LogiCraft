#!/usr/bin/env python3
"""Checks LogiCraft's translations against en_us and writes the regional variants.

Hand-written languages live in common/src/main/resources/assets/logicraft/lang/. This script orders every file like
en_us.json, reports missing or unknown keys, and derives regional variants (fr_ca from fr_fr, es_mx from es_es...).
Minecraft falls back to en_us for any key a language lacks, so a partial translation never shows broken text.

Traditional Chinese variants need OpenCC: pip install opencc-python-reimplemented
"""
import json
import pathlib
import sys

LANG = pathlib.Path(__file__).resolve().parents[2] / "common/src/main/resources/assets/logicraft/lang"

VARIANTS = {
    "fr_fr": ["fr_ca"],
    "es_es": ["es_mx", "es_ar", "es_cl", "es_ec", "es_uy", "es_ve"],
    "pt_br": ["pt_pt"],
    "de_de": ["de_at", "de_ch"],
    "en_us": ["en_gb", "en_ca", "en_au", "en_nz"],
}
CHINESE_VARIANTS = {"zh_tw": "s2twp", "zh_hk": "s2hk"}


def load(code):
    return json.loads((LANG / f"{code}.json").read_text(encoding="utf-8"))


def save(code, entries, order):
    ordered = {key: entries[key] for key in order if key in entries}
    (LANG / f"{code}.json").write_text(json.dumps(ordered, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")


def main():
    reference = load("en_us")
    order = list(reference)
    derived = {variant for variants in VARIANTS.values() for variant in variants} | set(CHINESE_VARIANTS)
    problems = 0
    for path in sorted(LANG.glob("*.json")):
        code = path.stem
        if code in derived:
            continue
        entries = load(code)
        missing = [key for key in order if key not in entries]
        unknown = [key for key in entries if key not in reference]
        if missing or unknown:
            problems += 1
            print(f"{code}: {len(missing)} missing, {len(unknown)} unknown", *unknown, sep="\n  ")
        save(code, entries, order)
    for base, variants in VARIANTS.items():
        if not (LANG / f"{base}.json").exists():
            continue
        entries = load(base)
        for variant in variants:
            adapted = dict(entries)
            if variant == "de_ch":
                adapted = {key: value.replace("ß", "ss") for key, value in adapted.items()}
            save(variant, adapted, order)
    if (LANG / "zh_cn.json").exists():
        try:
            from opencc import OpenCC
        except ImportError:
            print("OpenCC missing: zh_tw and zh_hk were not regenerated")
        else:
            simplified = load("zh_cn")
            for variant, conversion in CHINESE_VARIANTS.items():
                converter = OpenCC(conversion)
                save(variant, {key: converter.convert(value) for key, value in simplified.items()}, order)
    return 1 if problems else 0


if __name__ == "__main__":
    sys.exit(main())
