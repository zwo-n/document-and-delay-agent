import sys
sys.path.insert(0, "bedrock")
import docx
from lxml import etree

doc = docx.Document("최종본 생성용 문서/간이수출신고서.docx")
body = doc.element.body
ns = {"w": "http://schemas.openxmlformats.org/wordprocessingml/2006/main"}

tbl_els = body.findall(".//w:tbl", ns)
print("total top-level w:tbl in body order:", len(tbl_els))

tables = doc.tables
tbl_to_idx = {id(t._tbl): i for i, t in enumerate(tables)}

for pos, tbl_el in enumerate(tbl_els):
    idx = tbl_to_idx.get(id(tbl_el))
    print(f"body position {pos}: doc.tables index = {idx}")
