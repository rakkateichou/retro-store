"""Build the offline artwork lookup. Run with Python 3; --cache reuses upstream downloads."""
import argparse
import gzip
import json
import re
import shutil
import tempfile
import unicodedata
from pathlib import Path
from urllib.parse import quote
from urllib.request import urlopen


RAW = "https://raw.githubusercontent.com/"
ASSETS = Path(__file__).resolve().parents[2] / "app/src/main/assets/cover-index"


def fetch(cache, name, url):
    path = cache / name
    if not path.exists():
        with urlopen(url, timeout=120) as response, path.with_suffix(".partial").open("wb") as out:
            shutil.copyfileobj(response, out)
        path.with_suffix(".partial").replace(path)
    return path


def key(title):
    # Keep non-Latin letters and sequel numbers. Mirrors ArtworkIndex.key in the app.
    title = re.sub(r"[™®©]", "", title)
    title = unicodedata.normalize("NFKC", title.lower().replace("&", "and").replace("+", "plus"))
    parts = []
    for char in title:
        if unicodedata.name(char, "").startswith("LATIN "):
            parts.extend(c for c in unicodedata.normalize("NFD", char) if c.isalnum())
        elif char.isalnum() or unicodedata.category(char).startswith("M"):
            parts.append(char)
    return "".join(parts)


def write(platform, rows):
    assert rows
    # AAPT unpacks assets named *.gz and removes that suffix inside the APK.
    with (ASSETS / (platform + ".idx")).open("wb") as file:
        with gzip.GzipFile(filename="", mode="wb", fileobj=file, mtime=0) as gz:
            for name, art in sorted(rows.items()):
                gz.write(f"{name}\t{art}\n".encode())
    print(platform, len(rows), "lookup keys")


def handhelds(cache):
    tree = json.loads(fetch(cache, "hex", "https://api.github.com/repos/Andiweli/HexFlow-Covers/git/trees/main?recursive=1").read_bytes())
    assert not tree["truncated"]
    for platform, folder, dats in [
        ("psvita", "PSVita", [("vita", "no-intro", "Sony - PlayStation Vita")]),
        ("psp", "PSP", [("redump", "redump", "Sony - PlayStation Portable"), ("psn", "no-intro", "Sony - PlayStation Portable (PSN)")]),
    ]:
        prefix = f"Covers/{folder}/"
        ids = {item["path"][len(prefix):-4] for item in tree["tree"]
               if item["path"].startswith(prefix) and item["path"].endswith(".png")}
        rows = {"#" + serial: serial for serial in ids}
        choices = []
        for filename, source, dat in dats:
            path = fetch(cache, filename, RAW + "libretro/libretro-database/master/metadat/" + source + "/" + quote(dat) + ".dat")
            for block in path.read_text(encoding="utf-8").split("\ngame (")[1:]:
                title = re.search(r'^\s*name "(.+)"$', block, re.M)
                serial = re.search(r'^\s*serial "([^"]+)"', block, re.M)
                if not title or not serial:
                    continue
                match = re.search(r"[A-Z]{4}-?\d{5}", serial[1])
                if not match:
                    continue
                art = match[0].replace("-", "")
                if art not in ids:
                    continue
                name = title[1]
                region = next((i for i, r in enumerate(["(USA", "(World", "(Europe", "(Japan"]) if r in name), 4)
                choices.append((region, name, art))
        for _, name, art in sorted(choices):
            rows.setdefault(key(name), art)
            title = re.sub(r"\s*\([^()]*\)", "", name).strip()
            title = re.sub(r"^(.+), (The|A|An)( - .*|: .*)?$", lambda m: m[2] + " " + m[1] + (m[3] or ""), title)
            if title:
                rows.setdefault(key(title), art)
        write(platform, rows)


def switch(cache):
    rows = {}
    for region in ["US.en", "GB.en", "JP.ja"]:
        db = json.loads(fetch(cache, region, RAW + "blawar/titledb/master/" + region + ".json").read_bytes())
        for game in db.values():
            name, art, serial = game.get("name"), game.get("iconUrl"), game.get("id")
            if not (name and art and serial and serial.endswith("000")):
                continue
            img = re.fullmatch(r"https://img-eshop\.cdn\.nintendo\.net/i/([0-9a-f]{64}\.jpg)", art)
            if img:
                rows.setdefault("#" + serial, img[1])
                if key(name):
                    rows.setdefault(key(name), img[1])
    write("switch", rows)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--cache", type=Path)
    args = parser.parse_args()
    ASSETS.mkdir(exist_ok=True, parents=True)
    with tempfile.TemporaryDirectory() as tmp:
        cache = args.cache or Path(tmp)
        cache.mkdir(exist_ok=True, parents=True)
        handhelds(cache)
        switch(cache)
