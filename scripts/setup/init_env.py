"""Create a local Compose environment once, preserving any existing credentials."""
from pathlib import Path
from secrets import token_hex


def main() -> None:
    root = Path(__file__).resolve().parents[2]
    config = (root / ".env.example").read_text(encoding="utf-8")
    for name in ("POSTGRES_PASSWORD", "MINIO_ROOT_PASSWORD"):
        config = config.replace(name + "=\n", name + "=" + token_hex(24) + "\n")
    try:
        with (root / ".env").open("x", encoding="utf-8", newline="\n") as env:
            env.write(config)
        (root / ".env").chmod(0o600)
        print("Created .env with local credentials.")
    except FileExistsError:
        print("Keeping existing .env.")


if __name__ == "__main__":
    main()
