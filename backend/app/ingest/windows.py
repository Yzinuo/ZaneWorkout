import asyncio
import re

import pymupdf as pdf
from winrt.windows.globalization import Language
from winrt.windows.graphics.imaging import BitmapPixelFormat, SoftwareBitmap
from winrt.windows.media.ocr import OcrEngine
from winrt.windows.storage.streams import Buffer

from .extract import sources
from .ocr import cached


async def process(f):
    folder = cached(f)
    folder.mkdir(exist_ok=True, parents=True)
    doc = pdf.open(f)
    todo = iter(i for i in range(len(doc)) if not (folder / f"{i + 1:05}.txt").exists())

    async def worker():
        engine = OcrEngine.try_create_from_language(Language("zh-Hans-CN"))
        for i in todo:
            p = doc[i]
            k = 1250 / p.rect.width
            pix = p.get_pixmap(matrix=pdf.Matrix(k, k), colorspace=pdf.csGRAY)
            b = Buffer(len(pix.samples))
            b.length = b.capacity
            memoryview(b)[:] = pix.samples
            img = SoftwareBitmap.create_copy_from_buffer(b, BitmapPixelFormat.GRAY8, pix.width, pix.height)
            result = await engine.recognize_async(img)
            img.close()
            text = "\n".join(
                re.sub(r"(?<=[\u3400-\u9fff]) | (?=[\u3400-\u9fff])", "", line.text) for line in result.lines
            )
            tmp = folder / f"{i + 1:05}.part"
            tmp.write_text(text, encoding="utf8")
            tmp.replace(tmp.with_suffix(".txt"))
            if not i % 20:
                print(i + 1, len(doc), flush=True)

    await asyncio.gather(*(worker() for _ in range(4)))


if __name__ == "__main__":
    for f in sources():
        if f.name.startswith("中国居民"):
            asyncio.run(process(f))
