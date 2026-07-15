import sys
sys.path.insert(0, "bedrock")
import docx
from document_fillers._docx_utils import unique_cells

doc = docx.Document("최종본 생성용 문서/간이수출신고서.docx")
tables = doc.tables

main_idxs = [0, 3, 7, 10, 11, 14, 15, 18, 25, 28]
for i in main_idxs:
    t = tables[i]
    print(f"=== table[{i}] rows={len(t.rows)} cols={len(t.columns)} ===")
    for ri, row in enumerate(t.rows):
        seen = set()
        for ci, c in enumerate(row.cells):
            if c._tc in seen:
                continue
            seen.add(c._tc)
            paras = [p.text for p in c.paragraphs]
            print(f"  r{ri}c{ci}: {paras}")
    print()
