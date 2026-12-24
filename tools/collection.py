"""Plan monthly addon releases against public GitHub manifests."""
import argparse
import datetime
import hashlib
import json
import os
import re
import shutil
import subprocess
import sys
import tempfile
import tomllib
import zipfile
from pathlib import Path

from release import MODULES, ROOT, select, stage

REPO = "CertifiedBadIdeas/Compukters-Addons"
TAG = r"v([1-9][0-9]{3})\.(0[1-9]|1[0-2])\.([1-9][0-9]*)"


def run(*args):
    return subprocess.check_output(args, cwd=ROOT, text=True).strip()


def key(tag):
    match = re.fullmatch(TAG, tag)
    if not match:
        raise ValueError(f"Invalid collection tag {tag}")
    return tuple(map(int, match.groups()))


def collections_with_assets():
    url = f"repos/{REPO}/releases"
    pages = json.loads(run("gh", "api", "--paginate", "--slurp", url + "?per_page=100"))
    for page in pages:
        for row in page:
            if row["draft"] or row["prerelease"]:
                continue
            tag = row["tag_name"]
            key(tag)
            asset, = [a for a in row["assets"] if a["name"] == "release.json"]
            data = json.loads(run("gh", "api", "-H", "Accept: application/octet-stream",
                                  f"{url}/assets/{int(asset['id'])}"))
            if data["schema"] != 1 or data["tag"] != tag or not data["addons"]:
                raise ValueError(f"Inconsistent manifest for {tag}")
            yield data, row["assets"]


def history():
    for data, _ in collections_with_assets():
        yield data


def plan(rows, modules, month, requested=None):
    latest = {}
    number = 1
    for row in sorted(rows, key=lambda r: key(r["tag"])):
        year, m, n = key(row["tag"])
        if (year, m) > month:
            raise ValueError("Cannot publish before the latest collection")
        if (year, m) == month:
            number = n + 1
        for addon in row["addons"]:
            latest[addon["id"]] = addon
    tag = f"v{month[0]:04}.{month[1]:02}.{number}"
    if requested and tag != requested:
        raise ValueError(f"Expected {tag}, got {requested}")
    selected = []
    for addon in modules:
        old = latest.get(addon["id"])
        if old:
            if old["version"] == addon["version"] and old["sourceHash"] == addon["sourceHash"]:
                continue
            if tuple(map(int, old["version"].split("."))) >= tuple(map(int, addon["version"].split("."))):
                raise ValueError(f"Increase {addon['id']}/gradle.properties addonVersion")
        selected.append(addon)
    return {"schema": 1, "tag": tag, "addons": selected}


def modules():
    for name in sorted(MODULES):
        properties = (ROOT / name / "gradle.properties").read_text()
        version, = re.findall(r"^addonVersion=(.+)$", properties, re.M)
        _, _, notes = select(f"{name}/v{version}")
        tree = run("git", "ls-tree", "-r", "HEAD", "--", name + "/src", name + "/build.gradle.kts", name + "/gradle.properties")
        yield dict(id=name, version=version, notes=notes,
                   sourceHash=hashlib.sha256(tree.encode()).hexdigest())


def package(data, output):
    if data["revision"] != run("git", "rev-parse", "HEAD"):
        raise ValueError("HEAD changed since planning")
    core, = re.findall(r"^compuktersRelease=(.+)$", (ROOT / "gradle.properties").read_text(), re.M)
    home = Path(os.environ.get("GRADLE_USER_HOME", Path.home() / ".gradle"))
    sdk = home / "caches/compukters/addon-sdk" / core / f"compukters-addon-development-{core}.zip"
    with zipfile.ZipFile(sdk) as archive:
        data["sdk"], = re.findall(r"^sdkVersion=(.+)$", archive.read("sdk.properties").decode(), re.M)
    data["compukters"] = core
    libs = tomllib.loads((ROOT / "gradle/libs.versions.toml").read_text())["libraries"]
    data["minecraft"], data["neoforge"] = [libs[k].split(":")[-1] for k in ("minecraft", "neoforge")]
    output.mkdir(parents=True)
    notes = [f"Built with Compukters {core} for Minecraft {data['minecraft']} (NeoForge). "
             "Install only the production JARs you need. Development JARs and CAGB files are for developers."]
    for addon in data["addons"]:
        name, version = addon["id"], addon["version"]
        with tempfile.TemporaryDirectory() as temp:
            path = Path(temp) / name
            production, development, _ = stage(f"{name}/v{version}", path)
            with zipfile.ZipFile(production) as archive:
                meta = tomllib.loads(archive.read("META-INF/neoforge.mods.toml").decode())
            addon["name"] = meta["mods"][0]["displayName"].removeprefix("Compukters: ")
            addon["dependencies"] = meta["dependencies"]["compukters_" + name]
            addon["files"] = {}
            for kind, filename in (("production", production.name), ("development", development.name),
                                   ("guest", f"compukters-{name}.cagb")):
                dest = output / filename
                if dest.exists():
                    raise ValueError(f"Duplicate file {filename}")
                shutil.copyfile(path / filename, dest)
                addon["files"][kind] = dict(name=filename, sha256=digest(dest), bytes=dest.stat().st_size)
            notes.extend([f"## {addon['name']} {version}", production.name, addon["notes"]])
    (output / "notes.md").write_text("\n\n".join(notes) + "\n")
    (output / "release.json").write_text(json.dumps(data, indent=2) + "\n")
    (output / "checksums.sha256").write_text("".join(
        f"{digest(p)}  {p.name}\n" for p in sorted(output.iterdir())))


def digest(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument("--dry-run", action="store_true")
    mode.add_argument("--plan", type=Path)
    mode.add_argument("--stage", type=Path)
    parser.add_argument("--tag")
    args = parser.parse_args()
    if args.stage:
        package(json.loads(args.stage.read_text()), ROOT / "build/release")
        return
    if run("git", "status", "--porcelain"):
        raise ValueError("Commit or set aside local changes first")
    now = datetime.datetime.now(datetime.timezone.utc)
    month = key(args.tag)[:2] if args.tag else (now.year, now.month)
    data = plan(history(), modules(), month, args.tag)
    revision = data["revision"] = run("git", "rev-parse", "HEAD")
    tag = data["tag"]
    print(tag, revision, file=sys.stderr)
    for addon in data["addons"]:
        print(addon["id"], addon["version"], file=sys.stderr)
    if not data["addons"]:
        if args.dry_run:
            print("No changes")
            return
        raise ValueError("No changed addons")
    if args.plan:
        args.plan.parent.mkdir(parents=True, exist_ok=True)
        args.plan.write_text(json.dumps(data))
        print(",".join(a["id"] for a in data["addons"]))
    elif not args.dry_run and input(f"Type {tag} to create the local tag: ") == tag:
        subprocess.run(["git", "tag", "-a", tag, revision, "-m", f"Compukters Addons {tag}"], check=True)


if __name__ == "__main__":
    main()
