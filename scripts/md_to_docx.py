#!/usr/bin/env python3
"""Convert a GitHub-flavoured Markdown design doc into a Word (.docx) file.

Supports the subset used by the docs in this repo: ATX headings, pipe tables,
fenced code blocks, bullet/numbered lists, blockquotes, horizontal rules and the
inline ``**bold**``, ``*italic*`` and ``code`` spans.

Usage:
    python scripts/md_to_docx.py <input.md> <output.docx> [--title "..."] [--subtitle "..."]
"""

from __future__ import annotations

import argparse
import re
import sys
from pathlib import Path

from docx import Document
from docx.enum.table import WD_TABLE_ALIGNMENT
from docx.enum.text import WD_ALIGN_PARAGRAPH
from docx.oxml import OxmlElement
from docx.oxml.ns import qn
from docx.shared import Inches, Pt, RGBColor

BODY_FONT = "Calibri"
MONO_FONT = "Consolas"
ACCENT = RGBColor(0xC2, 0x41, 0x0C)  # orange-700, matches the WFM UI accent
CODE_BG = "F3F4F6"
HEADER_BG = "E8EAED"

INLINE_RE = re.compile(r"(\*\*.+?\*\*|`[^`]+`|(?<![\w*])\*[^*\n]+\*(?![\w*]))")


def shade(cell_or_para_el, fill: str) -> None:
    el = OxmlElement("w:shd")
    el.set(qn("w:val"), "clear")
    el.set(qn("w:color"), "auto")
    el.set(qn("w:fill"), fill)
    cell_or_para_el.append(el)


def add_inline(paragraph, text: str, *, base_bold: bool = False) -> None:
    """Render inline markdown spans into runs on ``paragraph``."""
    for part in INLINE_RE.split(text):
        if not part:
            continue
        if part.startswith("**") and part.endswith("**") and len(part) > 4:
            run = paragraph.add_run(part[2:-2])
            run.bold = True
        elif part.startswith("`") and part.endswith("`") and len(part) > 2:
            run = paragraph.add_run(part[1:-1])
            run.font.name = MONO_FONT
            run.font.size = Pt(9)
            run.font.color.rgb = RGBColor(0x8B, 0x1A, 0x1A)
        elif part.startswith("*") and part.endswith("*") and len(part) > 2:
            run = paragraph.add_run(part[1:-1])
            run.italic = True
        else:
            run = paragraph.add_run(part)
        if base_bold:
            run.bold = True


def configure_styles(doc: Document) -> None:
    normal = doc.styles["Normal"]
    normal.font.name = BODY_FONT
    normal.font.size = Pt(10.5)
    normal.paragraph_format.space_after = Pt(6)
    normal.paragraph_format.line_spacing = 1.08

    for level, size in ((1, 20), (2, 15), (3, 12.5), (4, 11), (5, 10.5), (6, 10)):
        style = doc.styles[f"Heading {level}"]
        style.font.name = BODY_FONT
        style.font.size = Pt(size)
        style.font.bold = True
        style.font.color.rgb = ACCENT if level <= 2 else RGBColor(0x1F, 0x29, 0x37)
        style.paragraph_format.space_before = Pt(16 if level <= 2 else 10)
        style.paragraph_format.space_after = Pt(6)
        style.paragraph_format.keep_with_next = True

    for section in doc.sections:
        section.left_margin = Inches(0.85)
        section.right_margin = Inches(0.85)
        section.top_margin = Inches(0.8)
        section.bottom_margin = Inches(0.8)


def add_code_block(doc: Document, lines: list[str]) -> None:
    para = doc.add_paragraph()
    fmt = para.paragraph_format
    fmt.left_indent = Inches(0.15)
    fmt.space_before = Pt(6)
    fmt.space_after = Pt(8)
    fmt.line_spacing = 1.0
    run = para.add_run("\n".join(lines))
    run.font.name = MONO_FONT
    run.font.size = Pt(8.5)
    shade(para._p.get_or_add_pPr(), CODE_BG)


def split_row(line: str) -> list[str]:
    stripped = line.strip()
    if stripped.startswith("|"):
        stripped = stripped[1:]
    if stripped.endswith("|"):
        stripped = stripped[:-1]
    return [c.strip() for c in stripped.split("|")]


def is_separator(line: str) -> bool:
    cells = split_row(line)
    return bool(cells) and all(re.fullmatch(r":?-{2,}:?", c) for c in cells if c != "")


def add_table(doc: Document, rows: list[list[str]]) -> None:
    cols = max(len(r) for r in rows)
    table = doc.add_table(rows=0, cols=cols)
    table.style = "Table Grid"
    table.alignment = WD_TABLE_ALIGNMENT.LEFT
    table.autofit = True

    for index, row in enumerate(rows):
        cells = table.add_row().cells
        for col in range(cols):
            text = row[col] if col < len(row) else ""
            para = cells[col].paragraphs[0]
            para.paragraph_format.space_after = Pt(2)
            para.paragraph_format.space_before = Pt(2)
            add_inline(para, text.replace("<br>", "\n"), base_bold=index == 0)
            for run in para.runs:
                run.font.size = Pt(8.5)
            if index == 0:
                shade(cells[col]._tc.get_or_add_tcPr(), HEADER_BG)
    doc.add_paragraph().paragraph_format.space_after = Pt(2)


def add_list_item(doc: Document, text: str, *, ordered: bool, indent: int) -> None:
    style = "List Number" if ordered else "List Bullet"
    para = doc.add_paragraph(style=style)
    para.paragraph_format.left_indent = Inches(0.3 + 0.25 * indent)
    para.paragraph_format.space_after = Pt(2)
    add_inline(para, text)


def add_horizontal_rule(doc: Document) -> None:
    para = doc.add_paragraph()
    para.paragraph_format.space_before = Pt(4)
    para.paragraph_format.space_after = Pt(8)
    pbdr = OxmlElement("w:pBdr")
    bottom = OxmlElement("w:bottom")
    bottom.set(qn("w:val"), "single")
    bottom.set(qn("w:sz"), "6")
    bottom.set(qn("w:color"), "C9CCD1")
    pbdr.append(bottom)
    para._p.get_or_add_pPr().append(pbdr)


def add_page_footer(doc: Document, text: str) -> None:
    for section in doc.sections:
        para = section.footer.paragraphs[0]
        para.alignment = WD_ALIGN_PARAGRAPH.CENTER
        run = para.add_run(text + "    |    Page ")
        run.font.size = Pt(8)
        run.font.color.rgb = RGBColor(0x6B, 0x72, 0x80)
        fld = OxmlElement("w:fldSimple")
        fld.set(qn("w:instr"), "PAGE")
        para._p.append(fld)


def convert(md_path: Path, docx_path: Path, title: str | None, subtitle: str | None) -> None:
    doc = Document()
    configure_styles(doc)

    if title:
        heading = doc.add_paragraph()
        heading.alignment = WD_ALIGN_PARAGRAPH.CENTER
        heading.paragraph_format.space_before = Pt(72)
        run = heading.add_run(title)
        run.font.size = Pt(28)
        run.font.bold = True
        run.font.color.rgb = ACCENT
    if subtitle:
        sub = doc.add_paragraph()
        sub.alignment = WD_ALIGN_PARAGRAPH.CENTER
        sub.paragraph_format.space_after = Pt(36)
        run = sub.add_run(subtitle)
        run.font.size = Pt(13)
        run.font.color.rgb = RGBColor(0x4B, 0x55, 0x63)
    if title:
        doc.add_page_break()

    lines = md_path.read_text(encoding="utf-8").splitlines()
    i = 0
    skipped_first_h1 = not bool(title)

    while i < len(lines):
        line = lines[i]

        if line.lstrip().startswith("```"):
            fence_indent = len(line) - len(line.lstrip())
            i += 1
            block: list[str] = []
            while i < len(lines) and not lines[i].lstrip().startswith("```"):
                block.append(lines[i][fence_indent:] if lines[i][:fence_indent].isspace() else lines[i])
                i += 1
            i += 1
            add_code_block(doc, block)
            continue

        if not line.strip():
            i += 1
            continue

        if re.fullmatch(r"\s*(-{3,}|\*{3,}|_{3,})\s*", line):
            add_horizontal_rule(doc)
            i += 1
            continue

        heading_match = re.match(r"^(#{1,6})\s+(.*)$", line)
        if heading_match:
            level = len(heading_match.group(1))
            text = heading_match.group(2).strip()
            if level == 1 and not skipped_first_h1:
                skipped_first_h1 = True
                i += 1
                continue
            para = doc.add_paragraph(style=f"Heading {min(level, 6)}")
            add_inline(para, text)
            i += 1
            continue

        if line.strip().startswith("|") and i + 1 < len(lines) and is_separator(lines[i + 1]):
            rows = [split_row(line)]
            i += 2
            while i < len(lines) and lines[i].strip().startswith("|"):
                rows.append(split_row(lines[i]))
                i += 1
            add_table(doc, rows)
            continue

        quote_match = re.match(r"^>\s?(.*)$", line)
        if quote_match:
            block = [quote_match.group(1)]
            i += 1
            while i < len(lines) and lines[i].startswith(">"):
                block.append(re.sub(r"^>\s?", "", lines[i]))
                i += 1
            para = doc.add_paragraph()
            para.paragraph_format.left_indent = Inches(0.3)
            para.paragraph_format.space_before = Pt(4)
            para.paragraph_format.space_after = Pt(8)
            add_inline(para, " ".join(s for s in block if s.strip()))
            for run in para.runs:
                run.font.color.rgb = RGBColor(0x37, 0x41, 0x51)
            pbdr = OxmlElement("w:pBdr")
            left = OxmlElement("w:left")
            left.set(qn("w:val"), "single")
            left.set(qn("w:sz"), "18")
            left.set(qn("w:space"), "8")
            left.set(qn("w:color"), "C2410C")
            pbdr.append(left)
            para._p.get_or_add_pPr().append(pbdr)
            continue

        bullet = re.match(r"^(\s*)[-*+]\s+(.*)$", line)
        if bullet:
            add_list_item(doc, bullet.group(2), ordered=False, indent=len(bullet.group(1)) // 2)
            i += 1
            continue

        numbered = re.match(r"^(\s*)\d+[.)]\s+(.*)$", line)
        if numbered:
            add_list_item(doc, numbered.group(2), ordered=True, indent=len(numbered.group(1)) // 2)
            i += 1
            continue

        buffer = [line.strip()]
        i += 1
        while i < len(lines) and lines[i].strip() and not re.match(
            r"^(#{1,6}\s|\||>|\s*[-*+]\s|\s*\d+[.)]\s|```|\s*(-{3,}|\*{3,}|_{3,})\s*$)", lines[i]
        ):
            buffer.append(lines[i].strip())
            i += 1
        para = doc.add_paragraph()
        add_inline(para, " ".join(buffer))

    add_page_footer(doc, title or md_path.stem)
    doc.save(docx_path)


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("input")
    parser.add_argument("output")
    parser.add_argument("--title")
    parser.add_argument("--subtitle")
    args = parser.parse_args()

    md_path = Path(args.input)
    if not md_path.is_file():
        print(f"input not found: {md_path}", file=sys.stderr)
        return 1
    convert(md_path, Path(args.output), args.title, args.subtitle)
    print(f"wrote {args.output}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
