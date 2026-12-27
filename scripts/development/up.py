"""Start HireMind on Docker Compose from any working directory."""
from pathlib import Path
from subprocess import run
import sys

root = Path(__file__).resolve().parents[2]
run([sys.executable, "scripts/setup/init_env.py"], cwd=root, check=True)
run(["docker", "compose", "config", "--quiet"], cwd=root, check=True)
run(["docker", "compose", "up", "-d", "--build", "--wait", "--wait-timeout", "180"], cwd=root, check=True)
run(["docker", "compose", "ps"], cwd=root, check=True)
