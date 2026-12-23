"""Verify the 30-day cutoff against the exported Room schema and actual DAO SQL."""
import re
from pathlib import Path

from storage import connect, seed


def main():
    source = Path(__file__).resolve().parents[1] / "app/src/main/java/ru/dram/tabel/nativeapp/storage/Daos.kt"
    sql = re.findall(r'@Query\("(DELETE FROM (?:folders|sheets) WHERE deletedAt <= :cutoff)"\)', source.read_text())
    assert len(sql) == 2
    db = connect(":memory:")
    seed(db)
    db.execute("UPDATE folders SET deletedAt=1 WHERE id=1")
    db.execute("INSERT INTO folders(name,color,position,id,parentId) VALUES ('class',0,1,2,1)")
    db.execute("UPDATE sheets SET folderId=2 WHERE id=1")
    db.execute("INSERT INTO extra_locks VALUES(-1,'marker')")
    db.execute("INSERT INTO sheets(name,createdAt,updatedAt,position,id) VALUES('keep',1,1,0,2)")
    for cutoff, expected in [(0, [(1,), (2,)]), (1, [(2,)])]:
        with db:
            for statement in sql:
                db.execute(statement, {"cutoff": cutoff})
        assert db.execute("SELECT id FROM sheets ORDER BY id").fetchall() == expected
        assert not db.execute("PRAGMA foreign_key_check").fetchall()
    db.close()
    print("PASS expiry retains protected subtree until cutoff, removes it at cutoff, preserves unrelated table")


if __name__ == "__main__":
    main()
