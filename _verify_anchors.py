import sys
sys.path.insert(0, "bedrock")
import docx

doc = docx.Document("최종본 생성용 문서/간이수출신고서.docx")
tables = doc.tables

def cell_text(t, r, c):
    return t.rows[r].cells[c].text

print("--- MAIN FULL declarant r0c0 ---")
for i in [0, 11, 15, 25]:
    print(i, repr(cell_text(tables[i], 0, 0)))

print("--- MAIN FULL exporter r1c0 ---")
for i in [0, 11, 15, 25]:
    print(i, repr(cell_text(tables[i], 1, 0)))

print("--- MAIN FULL seller r4c0 ---")
for i in [0, 11, 15, 25]:
    print(i, repr(cell_text(tables[i], 4, 0)))

print("--- MAIN FULL buyer r4c3 ---")
for i in [0, 11, 15, 25]:
    print(i, repr(cell_text(tables[i], 4, 3)))

print("--- MAIN FULL clearance_code r3c0 ---")
for i in [0, 11, 15, 25]:
    print(i, repr(cell_text(tables[i], 3, 0)))

print("--- HEADER1 tables (1-row copies) r0 ---")
for i in [3, 10, 14, 18, 28]:
    print(i, repr(cell_text(tables[i], 0, 0)), "|", repr(tables[i].rows[0].cells[4].text))

print("--- MANUFACTURER name r0c0 ---")
for i in [1,4,5,6,8,12,16,19,21,23,26,29,31,33]:
    print(i, repr(cell_text(tables[i], 0, 0))[:90])

print("--- MANUFACTURER drawback r0c1 ---")
for i in [1,4,5,6,8,12,16,19,21,23,26,29,31,33]:
    print(i, repr(cell_text(tables[i], 0, 1)))

print("--- ITEM FULL (9-row) r1c* ---")
for i in [2, 9, 13, 17, 27]:
    t = tables[i]
    cols = len(t.columns)
    print(i, "cols=", cols, "r1c0=", repr(t.rows[1].cells[0].text))

print("--- ITEM PARTIAL (4-row) r1c* ---")
for i in [20, 22, 24, 30, 32, 34]:
    t = tables[i]
    print(i, "r1c0=", repr(t.rows[1].cells[0].text))
