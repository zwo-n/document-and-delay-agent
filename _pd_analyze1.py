import docx
import zipfile

path = "최종본 생성용 문서/가격신고서.docx"
doc = docx.Document(path)
print("doc.tables count (body top-level):", len(doc.tables))

with zipfile.ZipFile(path) as z:
    xml = z.read("word/document.xml").decode("utf-8")

print("total w:tbl count in document.xml (recursive, includes nested/floating):", xml.count("<w:tbl>"))
print("total w:txbxContent count:", xml.count("<w:txbxContent>"))
print("w:drawing count:", xml.count("w:drawing"))
print("w:pict count:", xml.count("w:pict"))
print("file size chars:", len(xml))

for i, t in enumerate(doc.tables):
    print(i, "rows=", len(t.rows), "cols=", len(t.columns))

print()
print("=== body paragraphs (non-table, non-empty) ===")
for i, p in enumerate(doc.paragraphs):
    if p.text.strip():
        print(i, repr(p.text))
