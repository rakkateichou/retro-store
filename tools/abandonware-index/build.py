"""Build the DOS and Windows title index from My Abandonware's public platform listings."""
import argparse
import concurrent.futures
import gzip
import json
import re
import time
from html.parser import HTMLParser
from pathlib import Path
from urllib.error import HTTPError, URLError
from urllib.request import Request, urlopen

HOST = "https://www.myabandonware.com"
OUTPUT = Path(__file__).resolve().parents[2] / "app/src/main/assets/abandonware"


class Listing(HTMLParser):
    def __init__(self):
        super().__init__()
        self.games = []
        self.last = 1

    def handle_starttag(self, tag, attrs):
        a = dict(attrs)
        if a.get("data-fav-url", "").startswith("/game/") and a.get("data-fav-name"):
            self.games.append([a["data-fav-url"][6:], a["data-fav-name"], a.get("data-fav-year", ""),
                               a.get("data-fav-thumb", "")])
        link = re.search(r"/page/(\d+)/$", a.get("href") or "")
        if link and "search-pagination__button" in (a.get("class") or ""):
            self.last = max(self.last, int(link[1]))


def page(cache, platform, number, popular=False):
    sort = "popular/" if popular else ""
    part = f"page/{number}/" if number > 1 else ""
    url = f"{HOST}/browse/platform/{platform}/{sort}{part}"
    file = cache / f"{platform}-{'popular' if popular else 'titles'}-{number}.json"
    if file.exists():
        return json.loads(file.read_text(encoding="utf-8"))
    for attempt in range(4):
        try:
            request = Request(url, headers={"User-Agent": "Retro-Store catalog index (+https://github.com/rakkateichou/retro-store)"})
            with urlopen(request, timeout=25) as response:
                parser = Listing()
                parser.feed(response.read().decode("utf-8"))
            if not parser.games:
                raise ValueError(f"No game cards in {url}")
            result = [parser.last, parser.games]
            file.write_text(json.dumps(result, ensure_ascii=False), encoding="utf-8")
            time.sleep(0.35)
            return result
        except (HTTPError, URLError, TimeoutError) as error:
            if attempt == 3 or isinstance(error, HTTPError) and error.code < 500 and error.code != 429:
                raise
            delay = error.headers.get("Retry-After") if isinstance(error, HTTPError) else None
            time.sleep(int(delay) if delay and delay.isdigit() else 5 * (attempt + 1))


def build(platform, cache):
    last, _ = page(cache, platform, 1)
    featured = {}
    for i in range(1, min(5, last) + 1):
        for slug, *_ in page(cache, platform, i, popular=True)[1]:
            featured.setdefault(slug, len(featured) + 1)
    games = {}
    with concurrent.futures.ThreadPoolExecutor(max_workers=2) as pool:
        for i, (_, rows) in enumerate(pool.map(lambda n: page(cache, platform, n), range(1, last + 1)), 1):
            for slug, title, year, image in rows:
                if not re.fullmatch(r"[a-z0-9-]+", slug):
                    raise ValueError(slug)
                games[slug] = [slug, title, year, image, featured.get(slug, 0)]
            if i % 100 == 0:
                print(f"{platform}: {i}/{last} pages", flush=True)
    OUTPUT.mkdir(parents=True, exist_ok=True)
    path = OUTPUT / f"{platform}.json.gz"
    data = json.dumps(sorted(games.values()), separators=(",", ":"), ensure_ascii=False).encode("utf-8")
    path.write_bytes(gzip.compress(data, compresslevel=9, mtime=0))
    print(f"{platform}: {len(games)} games from {last} pages", flush=True)


if __name__ == "__main__":
    args = argparse.ArgumentParser(description=__doc__)
    args.add_argument("cache", type=Path, help="directory for resumable page results; use an empty one to refresh")
    cache = args.parse_args().cache
    cache.mkdir(parents=True, exist_ok=True)
    for platform in ("dos", "windows"):
        build(platform, cache)
