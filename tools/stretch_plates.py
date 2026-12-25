"""Extract clean illustrated stretch demonstration plates (S01..S16) from the read-only PDF."""
from pathlib import Path
import numpy as np
import pymupdf
from PIL import Image, ImageDraw

here = Path(__file__).resolve().parent
root = here.parent
out_dir = here / "output" / "stretches"
asset_dir = root / "android/app/src/main/assets/stretches"
pdf = next(root.glob("拉伸*.pdf"))

# Per-stretch (crop_box, erase_boxes) in normalized [0..1] page coordinates.
# Yellow WeChat header stickers are automatically detected & erased before cropping.
SPECS = {
    "S01": ((0.00, 0.00, 0.68, 0.766), [(0.655, 0.28, 0.68, 0.766)]),
    "S02": ((0.30, 0.00, 1.00, 0.766), []),
    "S03": ((0.00, 0.00, 0.72, 0.766), [(0.24, 0.42, 0.61, 0.766)]),
    "S04": ((0.00, 0.35, 1.00, 0.766), [(0.00, 0.35, 0.56, 0.415), (0.68, 0.35, 1.00, 0.43)]),
    "S05": ((0.29, 0.00, 1.00, 0.766), [(0.29, 0.70, 0.56, 0.766)]),
    "S06": ((0.00, 0.00, 0.68, 0.766), [(0.655, 0.28, 0.68, 0.766)]),
    "S07": ((0.00, 0.00, 0.68, 0.766), []),
    "S08": ((0.31, 0.00, 1.00, 0.766), []),
    "S09": ((0.29, 0.00, 1.00, 0.766), []),
    "S10": ((0.00, 0.00, 0.63, 0.766), [(0.42, 0.50, 0.63, 0.766)]),
    "S11": ((0.00, 0.12, 1.00, 0.766), [(0.00, 0.00, 0.34, 0.58), (0.68, 0.00, 1.00, 0.28)]),
    "S12": ((0.30, 0.00, 1.00, 0.766), [(0.29, 0.00, 0.54, 0.44)]),
    "S13": ((0.29, 0.00, 1.00, 0.766), []),
    "S14": ((0.00, 0.07, 1.00, 0.766), [(0.00, 0.00, 0.64, 0.37), (0.00, 0.70, 0.38, 0.766)]),
    "S15": ((0.295, 0.00, 1.00, 0.766), [(0.295, 0.00, 0.33, 0.32), (0.295, 0.58, 0.55, 0.766)]),
    "S16": ((0.00, 0.08, 1.00, 0.766), [(0.49, 0.00, 1.00, 0.53)]),
}


def erase_yellow_sticker(arr: np.ndarray) -> None:
    h, w, _ = arr.shape
    top = arr[: int(h * 0.16)]
    mask = (top[:, :, 0] > 200) & (top[:, :, 1] > 165) & (top[:, :, 2] < 95)
    ys, xs = np.where(mask)
    if len(xs) < 200:
        return
    y0, y1 = max(0, int(ys.min()) - 10), min(h, int(ys.max()) + 10)
    x0, x1 = max(0, int(xs.min()) - 10), min(w, int(xs.max()) + 10)
    arr[y0:y1, x0:x1] = 255


def trim_whitespace(im: Image.Image, pad: int = 18) -> Image.Image:
    arr = np.array(im)
    non_white = (arr[:, :, 0] < 245) | (arr[:, :, 1] < 245) | (arr[:, :, 2] < 245)
    ys, xs = np.where(non_white)
    if len(xs) == 0:
        return im
    h, w, _ = arr.shape
    x0 = max(0, int(xs.min()) - pad)
    y0 = max(0, int(ys.min()) - pad)
    x1 = min(w, int(xs.max()) + pad)
    y1 = min(h, int(ys.max()) + pad)
    return im.crop((x0, y0, x1, y1))


def main() -> None:
    out_dir.mkdir(parents=True, exist_ok=True)
    asset_dir.mkdir(parents=True, exist_ok=True)
    preview = Image.new("RGB", (4 * 340, 4 * 340), (243, 239, 230))
    total_bytes = 0
    with pymupdf.open(pdf) as doc:
        assert len(doc) == 17
        for i in range(1, 17):
            sid = f"S{i:02d}"
            page = doc[i]
            pix = page.get_pixmap(matrix=pymupdf.Matrix(1440 / page.rect.width, 1440 / page.rect.width))
            arr = np.frombuffer(pix.samples, dtype=np.uint8).reshape(pix.height, pix.width, pix.n)[:, :, :3].copy()
            erase_yellow_sticker(arr)
            h, w, _ = arr.shape
            crop_box, erases = SPECS[sid]
            for ex0, ey0, ex1, ey1 in erases:
                arr[int(ey0 * h) : int(ey1 * h), int(ex0 * w) : int(ex1 * w)] = 255
            cx0, cy0, cx1, cy1 = crop_box
            cropped = Image.fromarray(arr[int(cy0 * h) : int(cy1 * h), int(cx0 * w) : int(cx1 * w)])
            cropped = trim_whitespace(cropped, pad=16)
            cropped.thumbnail((960, 960), Image.Resampling.LANCZOS)
            out_path = out_dir / f"{sid}.webp"
            cropped.save(out_path, "WEBP", quality=86, method=6)
            data = out_path.read_bytes()
            (asset_dir / f"{sid}.webp").write_bytes(data)
            total_bytes += len(data)

            thumb = cropped.copy()
            thumb.thumbnail((320, 320), Image.Resampling.LANCZOS)
            r, c = divmod(i - 1, 4)
            ox = c * 340 + (340 - thumb.width) // 2
            oy = r * 340 + (340 - thumb.height) // 2
            preview.paste(thumb, (ox, oy))
            ImageDraw.Draw(preview).text((c * 340 + 8, r * 340 + 6), f"{sid} {cropped.width}x{cropped.height}", fill=(184, 50, 39))
    preview.save(here / "output" / "stretch_plates_preview.png")
    print(f"Generated 16 stretch plates, total {total_bytes / 1024:.1f} KB -> {asset_dir}")


if __name__ == "__main__":
    main()
