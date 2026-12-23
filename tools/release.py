"""Validate a module tag and stage its GitHub assets without network access."""
import argparse
import hashlib
import re
import shutil
import tomllib
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
MODULES = {"create", "createaddition", "connected", "aeronautics", "sable",
           "propulsion", "cosmonautics", "orbitalis"}


def select(tag, root=ROOT):
    match = re.fullmatch(r"([a-z]+)/v((?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*))", tag)
    if not match or match[1] not in MODULES:
        raise ValueError(f"Unknown addon or invalid release tag {tag!r}")
    module, version = match.groups()
    path = root / module
    versions = re.findall(r"^addonVersion=(.+)$", (path / "gradle.properties").read_text(), re.M)
    if versions != [version]:
        raise ValueError(f"{tag} does not match {module}/gradle.properties")
    notes = (path / "releases" / f"{version}.md").read_text(encoding="utf-8").strip()
    if not notes:
        raise ValueError(f"Missing release notes for {tag}")
    return module, version, notes


def verify_jar(jar, module, version, guest, development):
    with zipfile.ZipFile(jar) as archive:
        if len(set(archive.namelist())) != len(archive.namelist()) or archive.testzip():
            raise ValueError(f"Invalid archive {jar}")
        metadata = tomllib.loads(archive.read("META-INF/neoforge.mods.toml").decode())
        mods = [(mod["modId"], mod["version"]) for mod in metadata["mods"]]
        if mods != [(f"compukters_{module}", version)]:
            raise ValueError(f"Wrong mod ID or version in {jar}")
        if not guest or archive.read(f"META-INF/compukters/addons/{module}.cagb") != guest:
            raise ValueError(f"Guest contract differs in {jar}")
        if development and not re.search(rb"(?mi)^Fabric-Loom-Remap: false\r?$",
                                         archive.read("META-INF/MANIFEST.MF")):
            raise ValueError(f"Expected named mappings in {jar}")


def stage(tag, output, root=ROOT):
    module, version, notes = select(tag, root)
    build = root / module / "build"
    production, = (build / "libs").glob("*.jar")
    development = build / "devlibs" / f"compukters-{module}-development-mod.jar"
    bundle = build / "compukters-addon" / f"{module}.cagb"
    guest = bundle.read_bytes()
    verify_jar(production, module, version, guest, False)
    verify_jar(development, module, version, guest, True)
    output.mkdir(parents=True, exist_ok=False)
    hashes = []
    for source, name in [(production, production.name), (development, development.name),
                         (bundle, f"compukters-{module}.cagb")]:
        target = output / name
        shutil.copyfile(source, target)
        hashes.append(f"{hashlib.sha256(target.read_bytes()).hexdigest()}  {name}\n")
    (output / "checksums.sha256").write_text("".join(hashes))
    (output / "notes.md").write_text(notes + "\n", encoding="utf-8")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("tag")
    parser.add_argument("--stage", type=Path)
    args = parser.parse_args()
    if args.stage:
        stage(args.tag, args.stage)
    else:
        print(select(args.tag)[0])
