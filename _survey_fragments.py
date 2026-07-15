import sys
sys.path.insert(0, "bedrock")
import docx
from document_fillers._docx_utils import unique_cells

doc = docx.Document("최종본 생성용 문서/간이수출신고서.docx")
tables = doc.tables

# Look at "main" group tables: check what content each row holds to see if
# 1x5 / 9x5 tables are page-split fragments of the full 11x5 table.
for i in [0, 3, 7, 10, 11, 14]:
    t = tables[i]
    print(f"=== table[{i}] rows={len(t.rows)} cols={len(t.columns)} ===")
    for ri, row in enumerate(t.rows):
        seen = set()
        texts = []
        for c in row.cells:
            if c._tc in seen:
                continue
            seen.add(c._tc)
            texts.append(c.text[:30])
        print(f"  row{ri}: {texts}")
    print()
