"""从共享皮肤清单离线合成顶部与左右暗角。只使用 Python 标准库。"""
import argparse
import json
import struct
import zlib
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
MANIFEST = ROOT / "docs/ui-prototype/public/skins/spring-2027/manifest.json"
OUTPUT = ROOT / "core/designsystem/src/androidMain/assets/scene/vignette.png"
WIDTH = 1080


def chunk(kind, data):
    return struct.pack(">I", len(data)) + kind + data + struct.pack(">I", zlib.crc32(kind + data))


def render():
    layers = json.loads(MANIFEST.read_text(encoding="utf8"))["components"]["scenes"]["layers"]
    top, side = layers["discover"][-2:]
    if any(layers[name][-2:] != [top, side] for name in ("chart", "mine")) or (
        top != {"type": "gradient", "colors": ["#4E081E80", "#4E081E00"], "aspectRatio": 15}
        or side != {"type": "gradient", "colors": ["#4907213B", "#49072100", "#49072100", "#49072142"],
                    "gradient": "horizontal"}
    ):
        raise ValueError("共享暗角已变更，请同步检查 hasSharedVignette 和合成公式")
    height = WIDTH // top["aspectRatio"]
    base = bytes.fromhex(top["colors"][0][1:])
    left, right = (bytes.fromhex(side["colors"][i][1:]) for i in (0, -1))
    pixels = bytearray()
    for y in range(height + 1):
        pixels.append(0)
        vertical = base[3] * max(0, 1 - (y + .5) / height)
        for x in range(WIDTH):
            t = 3 * (x + .5) / WIDTH
            horizontal = left[3] * max(0, 1 - t) + right[3] * max(0, t - 2)
            # 先画顶部，再按 SrcOver 叠左右。PNG 存非预乘颜色。
            under = vertical * (1 - horizontal / 255)
            alpha = horizontal + under
            for i in range(3):
                pixels.append(round((left[i] * horizontal + base[i] * under) / alpha) if alpha else 0)
            pixels.append(round(alpha))
    header = struct.pack(">IIBBBBB", WIDTH, height + 1, 8, 6, 0, 0, 0)
    return (bytes.fromhex("89504e470d0a1a0a") + chunk(b"IHDR", header)
            + chunk(b"IDAT", zlib.compress(pixels, 9)) + chunk(b"IEND", b""))


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--check", action="store_true", help="仅检查现有资源")
    args = parser.parse_args()
    data = render()
    if args.check:
        if OUTPUT.read_bytes() != data:
            raise SystemExit("暗角资源需要重新生成")
    else:
        OUTPUT.parent.mkdir(parents=True, exist_ok=True)
        OUTPUT.write_bytes(data)
    print(f"暗角资源已校验，{len(data)} 字节")
