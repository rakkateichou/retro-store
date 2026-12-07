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
from urllib.request import urlretrieve

import duckdb

REVISION = "75694cc07a6cdc69f48f9c316ca1e3e38a3f0f89"
SOURCE = f"https://huggingface.co/datasets/frankjc2022/steam-dataset/resolve/{REVISION}/data/v1/games.parquet"
OUTPUT = Path(__file__).resolve().parents[2] / "app/src/main/assets/steam/listings.bin"
HIGH_REQUIREMENTS = 1
MULTIPLAYER_ONLY = 2
MULTIPLAYER = {"multi-player", "mmo", "co-op", "online co-op", "lan co-op", "shared/split screen co-op",
               "pvp", "online pvp", "lan pvp", "shared/split screen pvp", "cross-platform multiplayer"}
# Each listed GPU alternative must meet the floor. Unknown models and ambiguous lists stay visible.
GPU_MODELS = {
    "gtx": {1060, 1070, 1080, 1660, 980},
    "rtx": {2060, 2070, 2080, 3060, 3070, 3080, 3090, 4060, 4070, 4080, 4090, 5060, 5070, 5080, 5090},
    "rx": {580, 590, 5500, 5600, 5700, 6600, 6650, 6700, 6750, 6800, 6900, 6950, 7600, 7700, 7800, 7900, 9060, 9070},
    "arc": {380, 580, 750, 770, 570},
}
GPU = re.compile(r"(?:(?:nvidia|geforce|amd|radeon|intel)\s+)*(gtx|rtx|rx|arc)\s*[ab]?(\d+)"
                 r"(?:\s*(?:xtx|xt|ti|super))?(?:\s*(?:with\s+)?\(?(\d+)\s*gb(?:\s+(?:of\s+)?vram)?\)?)?")
TAGS = re.compile(r"<[^>]*>")


def high_requirements(minimum):
    if not minimum:
        return False
    # Steam's recommended and minimum fields are separate. Read just the named fields of the minimum block.
    fields = {}
    for item in re.split(r"</li>|<br\s*/?>|\n", minimum, flags=re.I):
        label, _, value = html.unescape(TAGS.sub("", item)).strip().lower().partition(":")
        fields[label.strip()] = value.strip()
    ram = re.fullmatch(r"(\d+)\s*gb(?:\s+ram)?", fields.get("memory", ""))
    if not ram or int(ram[1]) < 8:
        return False
    graphics = fields.get("graphics", "").replace("®", "").replace("™", "")
    # Some publishers repeat their minimum in parentheses, e.g. "(RX 6600 or above required)".
    graphics = re.sub(r"\((?:rx|rtx|gtx|arc)\s*(?:\d+\s+or (?:above|higher|better)|series) required\)", "", graphics)
    graphics = re.sub(r",\s*(?=\d+\s*gb\b)", " ", graphics)
    graphics = re.sub(r"\s+or (?:better|higher|equivalent|greater|above)\b", "", graphics)
    video_memory = []
    for choice in re.split(r",\s*(?:or\s+)?|[/;|]|\bor\b", graphics):
        gpu = GPU.fullmatch(choice.strip())
        if not gpu or int(gpu[2]) not in GPU_MODELS[gpu[1]] or (gpu[3] and int(gpu[3]) < 4):
            return False
        video_memory.append(int(gpu[3] or 0))
    return int(ram[1]) >= 12 or min(video_memory) >= 6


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
