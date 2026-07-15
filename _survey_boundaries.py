import sys
sys.path.insert(0, "bedrock")
import docx
from lxml import etree

doc = docx.Document("최종본 생성용 문서/간이수출신고서.docx")
body = doc.element.body
ns = {"w": "http://schemas.openxmlformats.org/wordprocessingml/2006/main"}

children = list(body)
tbl_positions = []
for i, child in enumerate(children):
    tag = etree.QName(child).localname
    if tag == "tbl":
        tbl_positions.append(i)

print("num top-level tbl children:", len(tbl_positions))

# For each gap between consecutive tables, print any paragraph text found (non-empty)
tables = doc.tables
tbl_to_idx = {}
for i, t in enumerate(tables):
    tbl_to_idx[id(t._tbl)] = i

for k, pos in enumerate(tbl_positions):
    tbl_el = children[pos]
    idx = tbl_to_idx.get(id(tbl_el), "?")
    # gap to next table
    next_pos = tbl_positions[k+1] if k+1 < len(tbl_positions) else len(children)
    gap_texts = []
    for j in range(pos+1, next_pos):
        child = children[j]
        tag = etree.QName(child).localname
        if tag == "p":
            text = "".join(t.text or "" for t in child.findall(".//w:t", ns))
            if text.strip():
                gap_texts.append(text[:60])
        elif tag == "sectPr":
            gap_texts.append("<sectPr>")
    print(f"table body_pos={pos} -> doc.tables[{idx}] | gap_after={gap_texts}")
