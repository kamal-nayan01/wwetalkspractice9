from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
INPUT_NAMES = ("code", "update", "update2", "update3")
CORE_FILES = {
    "settings.gradle.kts",
    "build.gradle.kts",
    "app/build.gradle.kts",
    "app/src/main/AndroidManifest.xml",
    "app/src/main/java/com/nayan/wweanswer/MainActivity.kt",
    "app/src/main/java/com/nayan/wweanswer/OverlayService.kt",
    "app/src/main/java/com/nayan/wweanswer/GeminiClient.kt",
    ".github/workflows/build.yml",
}


def split_sources() -> dict[str, str]:
    files: dict[str, str] = {}
    current = None
    lines: list[str] = []

    for name in INPUT_NAMES:
        path = ROOT / name
        if not path.exists():
            continue
        for line in path.read_text(encoding="utf-8").splitlines():
            if line.startswith("#### FILE "):
                if current is not None:
                    files[current] = "\n".join(lines).rstrip() + "\n"
                current = line[len("#### FILE "):].strip()
                lines = []
            elif current is not None:
                lines.append(line)
    if current is not None:
        files[current] = "\n".join(lines).rstrip() + "\n"
    return files


def main() -> int:
    files = split_sources()
    missing = sorted(CORE_FILES - set(files))
    if missing:
        print("Missing core files:")
        for name in missing:
            print(f"- {name}")
        return 1

    for name, content in files.items():
        path = ROOT / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(content, encoding="utf-8")
        print(f"Wrote {name}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
