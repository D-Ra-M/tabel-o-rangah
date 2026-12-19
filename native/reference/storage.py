"""Exercise the exported Room schema with a real SQLite quota and process death."""
import json
import sqlite3
import subprocess
import sys
import tempfile
from pathlib import Path

SCHEMA = Path(__file__).resolve().parents[1] / "app/schemas/ru.dram.tabel.nativeapp.storage.TabelDatabase/3.json"


def connect(path):
    db = sqlite3.connect(path)
    db.execute("PRAGMA foreign_keys=ON")
    db.execute("PRAGMA journal_mode=WAL")
    return db


def seed(db):
    for entity in json.loads(SCHEMA.read_text())["database"]["entities"]:
        for item in [entity, *entity.get("indices", [])]:
            db.execute(item["createSql"].replace("${TABLE_NAME}", entity["tableName"]))
    db.execute("INSERT INTO folders (name,color,position,id) VALUES ('root',0,0,1)")
    db.execute("INSERT INTO sheets (name,createdAt,updatedAt,position,id) VALUES ('sheet',1,1,0,1)")
    db.execute("INSERT INTO participants VALUES (1,'row',0,1)")
    db.execute("INSERT INTO grades VALUES (1,0,1,0,0,0,0,0,0)")
    db.execute("INSERT INTO drafts (participantId,baseRevision,five,four,three,two,one,late,absent) "
               "VALUES (1,0,2,0,0,0,0,0,0)")
    db.commit()


def interrupted(path):
    db = connect(path)
    db.execute("BEGIN IMMEDIATE")
    db.execute("UPDATE sheets SET folderId=1")
    db.execute("UPDATE grades SET five=2, revision=1")
    db.execute("DELETE FROM drafts")
    print("editing", flush=True)
    sys.stdin.readline()


def verify(path):
    db = connect(path)
    assert db.execute("SELECT five,revision FROM grades").fetchone() == (1, 0)
    assert db.execute("SELECT five FROM drafts").fetchone() == (2,)
    assert db.execute("SELECT folderId FROM sheets").fetchone() == (None,)
    assert db.execute("PRAGMA integrity_check").fetchall() == [("ok",)]
    assert not db.execute("PRAGMA foreign_key_check").fetchall()
    db.close()


def run(path):
    db = connect(path)
    seed(db)
    db.close()
    with subprocess.Popen([sys.executable, __file__, path], stdin=subprocess.PIPE,
                          stdout=subprocess.PIPE, text=True) as child:
        assert child.stdout.readline().strip() == "editing"
        child.kill()
        child.wait()
    verify(path)
    print("PASS killed writer, saved row and draft intact, partial move rolled back")
    db = connect(path)
    pages = db.execute("PRAGMA page_count").fetchone()[0]
    db.execute(f"PRAGMA max_page_count={pages}")
    try:
        with db:
            db.execute("UPDATE grades SET five=2, revision=1")
            db.execute("DELETE FROM drafts")
            db.execute("INSERT INTO photos VALUES (1,hex(zeroblob(65536)))")
    except sqlite3.OperationalError as error:
        assert error.sqlite_errorcode == sqlite3.SQLITE_FULL, error
    else:
        raise AssertionError("Quota did not trigger")
    db.close()
    verify(path)
    print("PASS SQLITE_FULL, transaction rolled back, integrity and foreign keys OK")


if __name__ == "__main__":
    if len(sys.argv) > 1:
        interrupted(sys.argv[1])
    else:
        with tempfile.TemporaryDirectory() as folder:
            run(str(Path(folder) / "test.db"))
