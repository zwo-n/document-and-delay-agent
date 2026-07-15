import sys
sys.path.insert(0, "bedrock")
import docx
from lxml import etree

doc = docx.Document("최종본 생성용 문서/간이수출신고서.docx")
tables = doc.tables
ns = {"w": "http://schemas.openxmlformats.org/wordprocessingml/2006/main"}

def dump_table_identity(idx):
    t = tables[idx]
    print(f"=== table[{idx}] ===")
    for ri in range(len(t.rows)):
        row = t.rows[ri]
        seen_in_row = set()
        parts = []
        for ci, c in enumerate(row.cells):
            tc = c._tc
            parts.append(f"c{ci}=tc{id(tc)%100000}")
        print(f"row{ri}: {parts}")

for idx in [0, 7, 11, 15]:
    dump_table_identity(idx)
