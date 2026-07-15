import sys
sys.path.insert(0, "bedrock")
import docx
from document_fillers._docx_utils import unique_cells, _iter_floating_shape_tables

doc = docx.Document("최종본 생성용 문서/간이수출신고서.docx")
tables = doc.tables

for i, t in enumerate(tables):
    print(f"=== table[{i}] rows={len(t.rows)} cols={len(t.columns)} ===")
    for ri, row in enumerate(t.rows):
        seen = set()
        for ci, c in enumerate(row.cells):
            if c._tc in seen:
                continue
            seen.add(c._tc)
            text = c.text.replace("\n", " | ")
            print(f"  r{ri}c{ci}: {text!r}")
    print()

print("=== FLOATING SHAPE TABLES ===")
fts = list(_iter_floating_shape_tables(doc))
print("count:", len(fts))
for i, t in enumerate(fts):
    print(f"--- floating[{i}] rows={len(t.rows)} cols={len(t.columns)} ---")
    for ri, row in enumerate(t.rows):
        seen = set()
        for ci, c in enumerate(row.cells):
            if c._tc in seen:
                continue
            seen.add(c._tc)
            text = c.text.replace("\n", " | ")
            print(f"  r{ri}c{ci}: {text!r}")
