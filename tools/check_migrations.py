"""Run from the root with python3 tools/check_migrations.py, no Android runtime required."""
import json
import re
import sqlite3
from pathlib import Path

def tables(version):
    path = Path(f"app/schemas/de.gymos.GymDatabase/{version}.json")
    return json.loads(path.read_text())["database"]["entities"]

def create(version):
    db = sqlite3.connect(":memory:")
    db.execute("PRAGMA foreign_keys=ON")
    for item in tables(max(2, version)):
        name = item["tableName"]
        sql = item["createSql"].replace("${TABLE_NAME}", name)
        if version == 1 and name == "Exercise":
            sql = sql.replace("`note` TEXT NOT NULL, ", "")
        db.execute(sql)
        for index in item.get("indices", []):
            db.execute(index["createSql"].replace("${TABLE_NAME}", name))
    return db

code = Path("app/src/main/java/de/gymos/Database.kt").read_text()
migration = re.findall(r'db\.execSQL\(\s*"([^"]+)"', code)
migration = [statement for statement in migration if statement.startswith(("ALTER TABLE", "CREATE TABLE"))]
assert len(migration) == 14
reference = create(6)
for original in (1, 2, 3, 4, 5):
    db = create(original)
    db.execute("INSERT INTO UserGoal (weekly,id) VALUES (4,1)")
    db.execute("INSERT INTO WorkoutSession (id,name,start,note,pause,active) VALUES ('s','Ganzkörper',1,'Test',123456,1)")
    if original == 1:
        db.execute("INSERT INTO Exercise (id,name,muscle,gear) VALUES ('bench','Bankdrücken','Brust','Langhantel')")
    else:
        db.execute("INSERT INTO Exercise (id,name,muscle,gear,note) VALUES ('bench','Bankdrücken','Brust','Langhantel','Griff')")
    db.execute("INSERT INTO WorkoutSessionExercise VALUES ('s','bench',0,0,'m',3,8,10,90,2.5)")
    db.execute("INSERT INTO WorkoutSet VALUES ('m',0,60,10,1,'Arbeit',1,'a')")
    with db:
        for statement in migration[{1:0,2:1,3:7,4:12,5:13}[original]:]:
            db.execute(statement)
    for item in tables(6):
        name = item["tableName"]
        def shape(con):
            return {r[1:4] + (r[5],) for r in con.execute(f"PRAGMA table_info({name})")}
        assert shape(db) == shape(reference), name
        for pragma in ("index_list", "foreign_key_list"):
            query = f"PRAGMA {pragma}({name})"
            assert db.execute(query).fetchall() == reference.execute(query).fetchall(), name
    assert db.execute("SELECT weekly FROM UserGoal").fetchone() == (4,)
    assert db.execute("SELECT pause,note FROM WorkoutSession WHERE active=1").fetchone() == (123456, "Test")
    assert db.execute("SELECT note FROM Exercise").fetchone() == ("" if original == 1 else "Griff",)
    assert db.execute("SELECT kg,reps FROM WorkoutSet WHERE confirmed=1").fetchone() == (60,10)
    assert db.execute("SELECT COUNT(*) FROM CardioSession").fetchone() == (0,)
    db.execute("INSERT INTO CardioSession (day,modality,minutes,distanceMeters,intensity,note,id) VALUES (1,'walk',23,NULL,NULL,'Synthetic','qa-cardio')")
    assert db.execute("SELECT minutes,distanceMeters FROM CardioSession").fetchone() == (23,None)
    assert db.execute("SELECT kg,reps FROM WorkoutSet WHERE confirmed=1").fetchone() == (60,10)
    db.execute("INSERT INTO Weighing VALUES(1,79700)")
    for sql in ("INSERT INTO WorkoutSession (id,name,start,note,pause,active) VALUES ('s2','Test',1,'',0,1)",
                "INSERT INTO Weighing VALUES(1,80000)",
                "INSERT INTO CardioSession (day,modality,minutes,note,id) VALUES (1,'walk',11,'Synthetic','qa-cardio')"):
        try:
            db.execute(sql)
        except sqlite3.IntegrityError:
            continue
        raise AssertionError("duplicate accepted")
    assert not db.execute("PRAGMA foreign_key_check").fetchall()
    assert db.execute("PRAGMA integrity_check").fetchone()[0] == "ok"
    print(f"v{original} to v6 passed. {len(tables(6))} tables, retention, integrity and uniqueness.")
