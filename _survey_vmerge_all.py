import sys
sys.path.insert(0, "bedrock")
import docx
from docx.oxml.ns import qn

doc = docx.Document("최종본 생성용 문서/간이수출신고서.docx")
tables = doc.tables

ns = {"w": "http://schemas.openxmlformats.org/wordprocessingml/2006/main"}


def dump_table_grid(t, label):
    print(f"=== {label}: rows={len(t.rows)} cols={len(t.columns)} ===")
    for ri, row in enumerate(t.rows):
        line = []
        for ci, c in enumerate(row.cells):
            tcid = id(c._tc)
            vmerge = c._tc.find("./w:tcPr/w:vMerge", ns)
            vval = vmerge.get(qn("w:val")) if vmerge is not None else None
            marker = "M" if vmerge is not None else "-"
            line.append(f"{ci}:{tcid % 100000}{marker}{vval or ''}")
        print(f"  r{ri}: " + " | ".join(line))


for i in [0, 3, 7, 10, 11, 14, 15, 18, 25, 28]:
    dump_table_grid(tables[i], f"table[{i}] (main)")
    print()
