import sys
sys.path.insert(0, "bedrock")
import docx
from document_fillers._docx_utils import unique_cells

doc = docx.Document("최종본 생성용 문서/간이수출신고서.docx")
tables = doc.tables

for i in [1, 4, 5, 6, 8, 12]:
    cells = list(unique_cells(tables[i]))
    print(f"table[{i}] cell0: {cells[0].text!r}")
