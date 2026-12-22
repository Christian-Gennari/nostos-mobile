#!/usr/bin/env python3
"""Generate the synthetic PDF fixture for spike #7.

The file is written byte by byte with a classic xref table so the fixture is
reproducible without third-party PDF writers. It contains four pages:

1. Letter page, no CropBox, with lines for single-line and two-line
   selections, and a hyphenated word at a line end ("inter-" / "national").
2. Letter MediaBox with a smaller, offset CropBox (different from MediaBox).
3. Rotated 90 degrees with a CropBox smaller than its MediaBox.
4. Rotated 270 degrees with a CropBox smaller than its MediaBox.
"""
import pathlib

ROOT = pathlib.Path(__file__).resolve().parent
OUTPUT = ROOT / "fixtures" / "03-synthetic-rotated-crop.pdf"

PAGES = [
    {
        "media": (0, 0, 612, 792),
        "crop": None,
        "rotate": 0,
        "lines": [
            "The reading room opens at nine each morning.",
            "Visitors may borrow one volume at a time.",
            "The catalogue lists every title in the house.",
            "Annotations travel between screen and paper.",
            "The ferry departs at noon with inter-",
            "national passengers and their luggage.",
        ],
    },
    {
        "media": (0, 0, 612, 792),
        "crop": (72, 144, 540, 720),
        "rotate": 0,
        "lines": [
            "Cropped pages show only the inner rectangle.",
            "The margin below hides deliberate text.",
            "A smaller CropBox changes the page origin.",
            "Near the lower crop edge words remain visible.",
            "Outside the crop box this line is clipped.",
        ],
    },
    {
        "media": (0, 0, 612, 792),
        "crop": (36, 72, 576, 720),
        "rotate": 90,
        "lines": [
            "Rotated pages turn text by ninety degrees.",
            "Each line becomes a vertical column of glyphs.",
            "Selection must follow the visible rotation.",
        ],
    },
    {
        "media": (0, 0, 612, 792),
        "crop": (54, 90, 558, 702),
        "rotate": 270,
        "lines": [
            "This page rotates the other way around.",
            "Words keep their order along the rotated line.",
        ],
    },
]


def pdf_escape(text: str) -> str:
    return text.replace("\\", "\\\\").replace("(", "\\(").replace(")", "\\)")


def content_stream(lines):
    commands = ["BT", "/F1 12 Tf 72 700 Td"]
    for index, line in enumerate(lines):
        if index:
            commands.append("0 -18 Td")
        commands.append(f"({pdf_escape(line)}) Tj")
    commands.append("ET")
    body = "\n".join(commands) + "\n"
    return body.encode("latin-1")


def build():
    objects = {}

    objects[1] = b"<< /Type /Catalog /Pages 2 0 R >>"
    objects[3] = b"<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica /Encoding /WinAnsiEncoding >>"

    # Page objects and their content streams start at 4.
    page_ids = []
    next_id = 4
    for page in PAGES:
        page_id = next_id
        content_id = next_id + 1
        next_id += 2
        page_ids.append(page_id)

        content = content_stream(page["lines"])
        objects[content_id] = (
            f"<< /Length {len(content)} >>\nstream\n".encode("ascii")
            + content
            + b"endstream"
        )
        media = " ".join(str(v) for v in page["media"])
        entries = [
            "<< /Type /Page",
            "/Parent 2 0 R",
            f"/MediaBox [{media}]",
        ]
        if page["crop"] is not None:
            crop = " ".join(str(v) for v in page["crop"])
            entries.append(f"/CropBox [{crop}]")
        if page["rotate"]:
            entries.append(f"/Rotate {page['rotate']}")
        entries.append(f"/Contents {content_id} 0 R")
        entries.append("/Resources << /Font << /F1 3 0 R >> >> >>")
        objects[page_id] = " ".join(entries).encode("ascii")

    kids = " ".join(f"{pid} 0 R" for pid in page_ids)
    objects[2] = f"<< /Type /Pages /Kids [{kids}] /Count {len(page_ids)} >>".encode("ascii")

    max_id = max(objects)
    out = bytearray(b"%PDF-1.7\n%\xe2\xe3\xcf\xd3\n")
    offsets = {}
    for obj_id in range(1, max_id + 1):
        offsets[obj_id] = len(out)
        out += f"{obj_id} 0 obj\n".encode("ascii")
        out += objects[obj_id]
        out += b"\nendobj\n"

    xref_start = len(out)
    out += f"xref\n0 {max_id + 1}\n".encode("ascii")
    out += b"0000000000 65535 f \n"
    for obj_id in range(1, max_id + 1):
        out += f"{offsets[obj_id]:010d} 00000 n \n".encode("ascii")
    out += (
        f"trailer\n<< /Size {max_id + 1} /Root 1 0 R >>\n"
        f"startxref\n{xref_start}\n%%EOF\n"
    ).encode("ascii")
    return bytes(out)


if __name__ == "__main__":
    OUTPUT.parent.mkdir(parents=True, exist_ok=True)
    data = build()
    OUTPUT.write_bytes(data)
    print(f"wrote {OUTPUT} ({len(data)} bytes)")
