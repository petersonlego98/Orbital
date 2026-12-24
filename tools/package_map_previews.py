"""Package the unmodified v2 preview cache from a clean reference installation."""
import argparse
import shutil
from pathlib import Path
from zlib import crc32

root = Path(__file__).resolve().parents[1] / "core/assets"


def package(cache):
    output = root / "map-previews"
    output.mkdir(exist_ok=True)
    pages = sorted(cache.glob("*_v2.png"))
    if len(pages) != 18:
        raise ValueError("Expected only the 18 default maps from a clean installation")
    for page in pages:
        name = page.name[:-7]
        source = root / "maps/default" / (name + ".msav")
        info = cache / (name + "-cache_v2.dat")
        data = info.read_bytes()
        if len(data) < 6 or data[0] != 0 or len(data) != 6 + data[5]:
            raise ValueError(f"Unexpected preview metadata for {name}")
        key = f"{name}-{crc32(source.read_bytes()):08x}"
        shutil.copyfile(page, output / (key + ".png"))
        shutil.copyfile(info, output / (key + ".dat"))


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("cache", type=Path)
    package(parser.parse_args().cache)
