import sys
sys.path.insert(0, "bedrock")
import docx
from document_fillers._docx_utils import unique_cells

doc = docx.Document("최종본 생성용 문서/간이수출신고서.docx")
tables = doc.tables
print("total tables:", len(tables))
print()

for i, t in enumerate(tables):
    rows = len(t.rows)
    cols = len(t.columns)
    cells = list(unique_cells(t))
    first_cell_text = cells[0].text[:40] if cells else ""
    print(f"table[{i}]: rows={rows} cols={cols} unique_cells={len(cells)} first_cell={first_cell_text!r}")
