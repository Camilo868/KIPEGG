"""Ejecuta Flutter desde la raíz del paquete en Windows y Linux."""

import shutil
import subprocess
import sys
from pathlib import Path

mobile = Path(__file__).resolve().parents[1] / "apps" / "mobile"
flutter = shutil.which("flutter")
if not flutter:
    sys.exit("Flutter no está en PATH.")
if sys.argv[1:] not in (["analyze"], ["test"]):
    sys.exit("Uso: python scripts/mobile.py [analyze|test]")

sys.exit(subprocess.call([flutter, sys.argv[1], "--no-pub"], cwd=mobile))
