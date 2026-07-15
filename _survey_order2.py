import sys
sys.path.insert(0, "bedrock")
import docx
from document_fillers._docx_utils import unique_cells

doc = docx.Document("최종본 생성용 문서/간이수출신고서.docx")
tables = doc.tables

def classify(t):
    cells = list(unique_cells(t))
    text0 = cells[0].text if cells else ""
    if "신고자" in text0 or "Declarant" in text0:
        return "main"
    if "제조자" in text0 or "Manufacturer" in text0:
        return "manufacturer"
    if "모델" in text0 or "Model Standard" in text0:
        return "item"
    return "unknown"

for i, t in enumerate(tables):
    cls = classify(t)
    rows = len(t.rows)
    cols = len(t.columns)
    lang = "EN" if i >= 15 else "KO"
    print(f"[{i:2d}] {cls:12s} {rows:2d}x{cols:2d} lang={lang}")
