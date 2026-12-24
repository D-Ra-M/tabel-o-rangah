"""Check the generated Room migration and SQL page boundaries on a temporary SQLite database."""
import json
import re
from pathlib import Path
from storage import SCHEMA, connect, seed

native = Path(__file__).resolve().parents[1]
generated = native / "app/build/generated/ksp/debug"
db = connect(":memory:")
seed(db)
db.execute("INSERT INTO extra_locks VALUES(-1,'marker')")
db.execute("INSERT INTO history VALUES(1,0,1,1,0,0,0,0,0,0)")
for step in ["4_5", "5_6"]:
    migration = next(generated.rglob(f"TabelDatabase_AutoMigration_{step}_Impl.kt"))
    sql = re.findall(r'connection.execSQL\("([^"]+)"\)', migration.read_text())
    assert sql
    for statement in sql:
        db.execute(statement)
assert db.execute("SELECT five FROM drafts").fetchone() == (2,)
assert db.execute("SELECT five FROM grades").fetchone() == (1,)
assert db.execute("SELECT keyRef FROM extra_locks").fetchone() == ("marker",)
schema = json.loads(SCHEMA.with_name("6.json").read_text())["database"]
for entity in schema["entities"]:
    cols = db.execute("PRAGMA table_info(" + entity["tableName"] + ")").fetchall()
    assert [c[1] for c in cols] == [f["columnName"] for f in entity["fields"]]
tables = {r[0] for r in db.execute("SELECT name FROM sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%'")}
assert tables == {e["tableName"] for e in schema["entities"]}
print("PASS generated migrations 4 -> 5 -> 6, columns, grades, lock, draft")
src = native / "app/src/main/java/ru/dram/tabel/nativeapp"
dao = (src / "storage/Daos.kt").read_text().split("interface JournalDao")[1]
size = int(re.search(r"PAGE_ROWS = (\d+)", (src / "ArchivePages.kt").read_text())[1])
def query(name):
    fragment = dao.split("fun " + name + "(")[0].rsplit("@Query(", 1)[1]
    return "".join(re.findall(r'"([^"]+)"', fragment))

for count in [9999, 10000, 10001]:
    db.execute("DELETE FROM participants")
    db.executemany("INSERT INTO participants VALUES (1,?,?,?)", ((str(i),i//2,i) for i in range(1,count+1)))
    db.execute("INSERT INTO grades SELECT id,0,1,0,0,0,0,0,0 FROM participants")
    db.execute("INSERT INTO drafts SELECT id,1,2,0,0,0,0,0,0 FROM participants WHERE id%256=0 OR id=?", (count,))
    db.execute("INSERT INTO photos SELECT id,'key'||id FROM participants WHERE id%257=0 OR id=?", (count,))
    assert db.execute(query("conflicts"), {"sheet": 1}).fetchone()==(1,)
    seen, drafts, photos = [], [], []
    for offset in range(0,count,size):
        page=db.execute(query("page"), {"sheet": 1, "limit": size, "offset": offset}).fetchall()
        ids=[r[1] for r in page]
        seen.extend(ids)
        for label, target in [("draftsForPage",drafts),("photosForPage",photos)]:
            q=query(label).replace(":ids",",".join("?" for _ in ids))
            target.extend(r[0] for r in db.execute(q,ids))
    assert seen == list(range(1,count+1))
    assert sorted(drafts) == [i for i in seen if i%256==0 or i==count]
    assert sorted(photos) == [i for i in seen if i%257==0 or i==count]
    assert not db.execute("PRAGMA foreign_key_check").fetchall()
    print("PASS",count,"rows,",len(drafts),"drafts,",len(photos),"photo references")
db.close()
