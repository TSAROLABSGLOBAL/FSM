#!/usr/bin/env python3
"""Dump a .docx produced by ``md_to_docx.py`` back into Markdown.

Round-trips the subset that ``md_to_docx.py`` emits: headings, pipe tables,
code blocks, bullet/numbered lists and plain paragraphs.

Usage:
    python scripts/docx_to_md.py <input.docx> <output.md>
"""

from __future__ import annotations

import argparse
import sys
from pathlib import Path

from docx import Document
from docx.table import Table
from docx.text.paragraph import Paragraph

MONO_FONTS = {"Consolas", "Courier New"}


def iter_block_items(parent):
    body = parent.element.body
    for child in body.iterchildren():
        tag = child.tag.split("}")[-1]
        if tag == "p":
            yield Paragraph(child, parent)
        elif tag == "tbl":
            yield Table(child, parent)


def render_runs(para: Paragraph) -> str:
    out = []
    for run in para.runs:
        text = run.text
        if not text:
            continue
        if run.font.name in MONO_FONTS:
            out.append(f"`{text}`")
        elif run.bold:
            out.append(f"**{text}**")
        elif run.italic:
            out.append(f"*{text}*")
        else:
            out.append(text)
    return "".join(out)


def is_code_block(para: Paragraph) -> bool:
    runs = [r for r in para.runs if r.text]
    return bool(runs) and all(r.font.name in MONO_FONTS for r in runs)


def render_table(table: Table) -> list[str]:
    lines = []
    for index, row in enumerate(table.rows):
        cells = []
        for cell in row.cells:
            text = " ".join(
                render_runs(p) for p in cell.paragraphs if p.text.strip()
            ).strip()
            cells.append(text.replace("\n", "<br>").replace("|", "\\|"))
        lines.append("| " + " | ".join(cells) + " |")
        if index == 0:
            lines.append("|" + "|".join([" --- "] * len(cells)) + "|")
    return lines


def convert(docx_path: Path, md_path: Path) -> None:
    doc = Document(str(docx_path))
    out: list[str] = []

    for block in iter_block_items(doc):
        if isinstance(block, Table):
            out.extend(render_table(block))
            out.append("")
            continue

        style = block.style.name or ""
        text = render_runs(block)
        if not text.strip():
            continue

        if style.startswith("Heading"):
            level = int(style.split()[-1]) if style.split()[-1].isdigit() else 1
            out.append(f"{'#' * level} {block.text.strip()}")
            out.append("")
        elif style == "List Bullet":
            out.append(f"- {text}")
        elif style == "List Number":
            out.append(f"1. {text}")
        elif is_code_block(block):
            out.append("```")
            out.extend(block.text.split("\n"))
            out.append("```")
            out.append("")
        else:
            out.append(text)
            out.append("")

    md_path.write_text("\n".join(out) + "\n", encoding="utf-8")
    print(f"wrote {md_path}")


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("input")
    parser.add_argument("output")
    args = parser.parse_args()

    docx_path = Path(args.input)
    if not docx_path.is_file():
        print(f"input not found: {docx_path}", file=sys.stderr)
        return 1
    convert(docx_path, Path(args.output))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
