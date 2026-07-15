import sys
sys.path.insert(0, "bedrock")
import docx

doc = docx.Document("최종본 생성용 문서/간이수출신고서.docx")
tables = doc.tables

item_idxs = [2, 9, 13, 17, 20, 22, 24, 27, 30, 32, 34]
for i in item_idxs:
    t = tables[i]
    print(f"=== table[{i}] item rows={len(t.rows)} cols={len(t.columns)} ===")
    for ri, row in enumerate(t.rows):
        seen = set()
        for ci, c in enumerate(row.cells):
            if c._tc in seen:
                continue
            seen.add(c._tc)
            text = c.text.replace("\n", " | ")
            print(f"  r{ri}c{ci}: {text[:60]!r}")
    print()
