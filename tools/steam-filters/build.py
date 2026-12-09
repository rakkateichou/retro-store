"""Build offline Steam visibility flags and release years from the public store snapshot. Requires DuckDB.

python -m pip install duckdb
python tools/steam-filters/build.py [path/to/games.parquet]
"""
import argparse
import html
from pathlib import Path
import re
import struct
import tempfile
import unicodedata
from urllib.request import urlretrieve

import duckdb

REVISION = "75694cc07a6cdc69f48f9c316ca1e3e38a3f0f89"
SOURCE = f"https://huggingface.co/datasets/frankjc2022/steam-dataset/resolve/{REVISION}/data/v1/games.parquet"
OUTPUT = Path(__file__).resolve().parents[2] / "app/src/main/assets/steam/listings.bin"
HIGH_REQUIREMENTS = 1
MULTIPLAYER_ONLY = 2
MULTIPLAYER = {"multi-player", "mmo", "co-op", "online co-op", "lan co-op", "shared/split screen co-op",
               "pvp", "online pvp", "lan pvp", "shared/split screen pvp", "cross-platform multiplayer"}
# Desktop GPU floors are combined with RAM and API/CPU requirements. Only classify a
# list when every named alternative is recognised; integrated alternatives stay visible.
GPU_MODELS = {
    "gtx": {770, 780, 960, 970, 980, 1050, 1060, 1070, 1080, 1650, 1660},
    "rtx": {2050, 2060, 2070, 2080, 3050, 3060, 3070, 3080, 3090, 4050, 4060, 4070, 4080, 4090,
            5050, 5060, 5070, 5080, 5090},
    "r9": {280, 285, 290, 380, 390},
    "rx": {470, 480, 560, 570, 580, 590, 5500, 5600, 5700, 6500, 6600, 6650, 6700, 6750, 6800, 6900,
           6950, 7600, 7700, 7800, 7900, 9060, 9070},
    "arc": {380, 580, 750, 770, 570},
}
STRONG_GPU = {"r9": set(), "gtx": {1070, 1080}, "rtx": GPU_MODELS["rtx"] - {2050},
              "rx": {5600, 5700, 6600, 6650, 6700, 6750, 6800, 6900, 6950, 7600, 7700, 7800, 7900, 9060, 9070},
              "arc": {580, 750, 770, 570}}
GPU = re.compile(r"(?:(?:nvidia|geforce|amd|radeon|intel)\s*)*(gtx|rtx|rx|r9|arc)[ -]*[ab]?(\d{3,4})"
                 r"\s*(?:xtx|xt|ti|super)?\s*(?:(?:with\s+)?\(?\s*(?:vram\s*)?(\d+(?:\.\d+)?)\s*(gb|mb)"
                 r"(?:\s*(?:of\s+)?(?:vram|gddr\d\w*))?\s*\)?)?")
TAGS = re.compile(r"<[^>]*>")


def gigabytes(field):
    match = re.search(r"\b(\d+(?:\.\d+)?)\s*(gb|mb)\b", field)
    return float(match[1]) / (1024 if match[2] == "mb" else 1) if match else 0


def high_requirements(minimum):
    if not minimum:
        return False
    fields = {}
    for item in re.split(r"</li>|<br\s*/?>|\n", minimum, flags=re.I):
        line = html.unescape(TAGS.sub("", item)).replace("®", "").replace("™", "")
        label, sep, value = unicodedata.normalize("NFKC", line).lower().partition(":")
        if sep:
            fields[label.strip()] = " ".join(value.split())
    ram = gigabytes(fields.get("memory", ""))
    if ram < 8:
        return False
    graphics = fields.get("graphics", "")
    graphics = re.sub(r"\b(?:nvidia\s+(?:geforce\s+)?|geforce\s+)(7[78]0|9[678]0|10[5678]0|16[56]0)\b", r"gtx \1", graphics)
    graphics = re.sub(r"\br9([ -]*\d{3})x\b", r"r9\1", graphics)
    graphics = re.sub(r"\((?:rx|rtx|gtx|arc)\s*(?:\d+\s+or (?:above|higher|better)|series) required\)", "", graphics)
    graphics = re.sub(r",\s*(?=\d+\s*(?:gb|mb)\b)", " ", graphics)
    graphics = re.sub(r"\s+or (?:better|higher|equivalent|greater|above)\b", "", graphics)
    alternatives = []
    for choice in re.split(r",\s*(?:or\s+)?|[/;|]|\bor\b", graphics):
        gpu = GPU.fullmatch(choice.strip())
        if not gpu or int(gpu[2]) not in GPU_MODELS[gpu[1]]:
            return False
        memory = float(gpu[3] or 0) / (1024 if gpu[4] == "mb" else 1)
        alternatives.append((int(gpu[2]) in STRONG_GPU[gpu[1]], memory))
    # Twelve GB of system RAM beside a desktop GPU is significant even for a 3 GB card.
    # At 8 GB, a very large install alongside these GPUs can also flag games without a DX12 minimum.
    dx12 = re.search(r"\b12\b", fields.get("directx", ""))
    notes = fields.get("processor", "") + " " + fields.get("additional notes", "")
    avx = re.search(r"\b(?:requires?\s+avx2?|avx2?(?:\s+instruction sets?|\s+support)?\s+(?:is\s+)?required)\b", notes)
    storage = gigabytes(fields.get("storage", ""))
    heavy_dx12 = dx12 and (avx or all(vram >= 4 for _, vram in alternatives) or storage >= 50)
    return ram >= 12 or storage >= 100 or all(strong or vram >= 6 for strong, vram in alternatives) or bool(heavy_dx12)


def flags(categories, minimum):
    modes = {c.lower() for c in categories or []}
    multiplayer_only = "single-player" not in modes and bool(modes & MULTIPLAYER)
    return (HIGH_REQUIREMENTS if high_requirements(minimum) else 0) | (MULTIPLAYER_ONLY if multiplayer_only else 0)


def build(snapshot):
    with duckdb.connect() as db:
        rows = db.execute("SELECT appid, categories, pc_requirements, release_date, release_coming_soon FROM read_parquet(?) WHERE type = 'game'",
                          [str(snapshot)]).fetchall()
    by_id = {}
    years = {}
    for app_id, categories, minimum, released, coming_soon in rows:
        match = re.fullmatch(r"[A-Za-z]{3} \d{1,2}, ((?:19|20)\d{2})", released or "")
        year = int(match[1]) if match and not coming_soon else 0
        years[app_id] = year if years.get(app_id, year) == year else 0
        mask = flags(categories, minimum)
        # Multiple entries must agree before a flag can hide a title.
        by_id[app_id] = by_id.get(app_id, mask) & mask
    # The original edition is delisted and missing from the store snapshot. Feed its published
    # minimums through the same classifier: https://help.steampowered.com/en/wizard/HelpWithGameTechnicalIssue?appid=1190460
    if 1190460 not in by_id:
        by_id[1190460] = flags(["Single-player"], "Memory: 8 GB RAM\nGraphics: GTX 1050 3 GB or RX 560 4 GB\n"
                               "DirectX: Version 12\nAdditional Notes: AVX instruction set required")
        years[1190460] = 2020
    OUTPUT.parent.mkdir(parents=True, exist_ok=True)
    # Sorted records for direct on-device lookup: Steam ID, visibility flags, release year (0 if unknown).
    record = struct.Struct(">IBH")
    with OUTPUT.open("wb") as out:
        for app_id, mask in sorted(by_id.items()):
            if mask or years[app_id]:
                out.write(record.pack(app_id, mask, years[app_id]))
    print(f"{len(by_id)} games checked, {sum(bool(v & 1) for v in by_id.values())} demanding, "
          f"{sum(bool(v & 2) for v in by_id.values())} multiplayer-only")


if __name__ == "__main__":
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("snapshot", type=Path, nargs="?")
    args = cli.parse_args()
    if args.snapshot:
        build(args.snapshot)
    else:
        with tempfile.TemporaryDirectory() as folder:
            snapshot = Path(folder) / "games.parquet"
            urlretrieve(SOURCE, snapshot)
            build(snapshot)
