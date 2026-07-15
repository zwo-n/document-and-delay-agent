import docx
from docx.oxml.ns import qn
from bedrock.document_fillers._docx_utils import unique_cells

path = "최종본 생성용 문서/가격신고서.docx"
doc = docx.Document(path)

for ti, t in enumerate(doc.tables):
    print(f"===== TABLE {ti} (rows={len(t.rows)}, cols={len(t.columns)}) =====")
    for idx, cell in enumerate(unique_cells(t)):
        text = cell.text.replace("\n", " | ")
        print(f"  unique_cell#{idx}: {text!r}")
    print()
