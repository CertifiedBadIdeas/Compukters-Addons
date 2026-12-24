"""Generate a public feed from verified, published GitHub collections."""
import json
import re
from collection import REPO, collections_with_assets, key


def catalog(collections):
    rows = []
    seen = set()
    for data, assets in sorted(collections, key=lambda pair: key(pair[0]["tag"]), reverse=True):
        tag = data["tag"]
        release = f"https://github.com/{REPO}/releases"
        names = {a["name"]: a for a in assets}
        for addon in data["addons"]:
            identity = addon["id"], addon["version"]
            if identity in seen or not re.fullmatch(r"[a-z0-9_-]+", identity[0]) or not re.fullmatch(r"\d+\.\d+", identity[1]):
                raise ValueError(f"Invalid or duplicate addon {identity}")
            seen.add(identity)
            files = {}
            for kind in ("production", "development", "guest"):
                file = addon["files"][kind]
                name = file["name"]
                asset = names[name]
                url = f"{release}/download/{tag}/{name}"
                if (not re.fullmatch(r"[A-Za-z0-9_.+-]+\.(jar|cagb)", name)
                        or asset["browser_download_url"] != url or asset["size"] != file["bytes"]
                        or not re.fullmatch(r"[0-9a-f]{64}", file["sha256"])
                        or (asset.get("digest") and asset["digest"] != "sha256:" + file["sha256"])):
                    raise ValueError(f"Invalid {tag} asset {name}")
                files[kind] = dict(file, url=url)
            rows.append(dict(addon, tag=tag, minecraft=data["minecraft"], core=data["compukters"],
                             sdk=data["sdk"], url=f"{release}/tag/{tag}", files=files))
    if not rows:
        raise ValueError("Refusing to publish an empty catalog")
    return dict(schema=1, addons=rows)


if __name__ == "__main__":
    print(json.dumps(catalog(collections_with_assets()), sort_keys=True, indent=2))
