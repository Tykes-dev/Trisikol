"""Reproducible format/size optimization; the original logo is retained unchanged."""
from pathlib import Path
from PIL import Image

root = Path(__file__).resolve().parent.parent / "trisikol-web" / "src" / "assets"
source = root / "trisikol-logo.png"
target = root / "trisikol-logo.webp"
with Image.open(source) as original:
    optimized = original.convert("RGBA")
    optimized.thumbnail((512, 512), Image.Resampling.LANCZOS)
    optimized.save(target, "WEBP", quality=90, method=6)
    print(f"Logo: {original.size} -> {optimized.size}; {source.stat().st_size:,} -> {target.stat().st_size:,} bytes")
