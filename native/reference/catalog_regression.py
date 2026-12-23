"""Run actual preview SQL against 1,000 tables plus schema 4 -> 5 migration."""
import json
import re
from pathlib import Path
from storage import SCHEMA, connect, seed

db = connect(":memory:")
seed(db)
next_schema = json.loads(SCHEMA.with_name("5.json").read_text())["database"]
pending = next(e for e in next_schema["entities"] if e["tableName"] == "PendingSetting")
db.execute(pending["createSql"].replace("${TABLE_NAME}", "PendingSetting"))
assert db.execute("SELECT count(*) FROM drafts").fetchone()[0] == 1
assert db.execute("PRAGMA foreign_key_check").fetchall() == []
db.execute("DELETE FROM sheets")
src = Path(__file__).resolve().parents[1] / "app/src/main/java/ru/dram/tabel/nativeapp"
points = (src / "Points.kt").read_text()
fragment = points.split("private const val PREVIEW_SQL =")[1].split("internal fun previewQuery")[0]
sql = "".join(re.findall(r'"([^"]+)"', fragment))
batch = int(re.search(r'PREVIEW_BATCH = (\d+)', points).group(1))
for sheet in range(1, 1001):
    db.execute("INSERT INTO sheets(id,name,createdAt,updatedAt,position) VALUES (?,'test',1,1,1)", (sheet,))
    for position, name in enumerate(["", " ", "\ufeff", "Анна", "Борис", "Вера"]):
        key = sheet * 10 + position
        db.execute("INSERT INTO participants VALUES (?,?,?,?)", (sheet, name, position, key))
        db.execute("INSERT INTO grades(participantId,revision,five,four,three,two,one,late,absent) VALUES (?,0,0,0,0,0,0,?,0)", (key, max(0, position - 2)))
for count in (100, 1000):
    requests = 0
    for start in range(1, count+1, batch):
        ids = range(start, min(start+batch, count+1))
        args = []
        for i in ids:
            args.extend((i, " \ufeff", 10, 8, 5, -1, -2, 1 if i%2 else -1, -2))
        rows = db.execute(" UNION ALL ".join([sql]*len(ids)), args).fetchall()
        requests += 1
        for i in ids:
            names = [row[1] for row in rows if row[0] == i]
            assert names == (["Вера", "Борис", "Анна"] if i%2 else ["Анна", "Борис", "Вера"]), names
    print("PASS", count, "sheets,", requests, "preview statements")
db.close()
