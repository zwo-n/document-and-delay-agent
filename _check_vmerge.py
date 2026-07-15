import sys
sys.path.insert(0, "bedrock")
import docx
from lxml import etree

doc = docx.Document("최종본 생성용 문서/간이수출신고서.docx")
tables = doc.tables
t = tables[0]
ns = {"w": "http://schemas.openxmlformats.org/wordprocessingml/2006/main"}

for ri in range(len(t.rows)):
    row = t.rows[ri]
    tc0 = row.cells[0]._tc
    vmerge = tc0.find("./w:tcPr/w:vMerge", ns)
    vmerge_val = vmerge.get(f"{{{ns['w']}}}val") if vmerge is not None else "NONE"
    gridspan = tc0.find("./w:tcPr/w:gridSpan", ns)
    text = row.cells[0].text
    print(f"row{ri} c0: tc_id={id(tc0)} vMerge={vmerge_val} text={text[:50]!r}")
