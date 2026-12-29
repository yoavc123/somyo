"""Run from the repo root. Exercise real upgrades without modifying the checked-in DB."""
import pathlib
import random
import re
import sqlite3

ROOT = pathlib.Path("data/src/main/sqldelight")
SQL = ROOT / "tachiyomi"


def migration(version):
    source = (SQL / "migrations" / f"{version}.sqm").read_text()
    return re.sub(r"import [^;]+;| AS (Long|Boolean|JsonObject)\b", "", source)


def queries():
    source = (SQL / "view/libraryView.sq").read_text()
    return source.split("library:")[1].split("readMangaNonLibrary:")


def snapshot(db, updated=False):
    if updated:
        return [list(db.execute(query)) for query in queries()]
    return [list(db.execute(query)) for query in (
        "SELECT * FROM libraryView WHERE favorite = 1",
        "SELECT * FROM libraryView WHERE favorite = 0 AND readCount != 0",
    )]


def run(seed):
    rng = random.Random(seed)
    db = sqlite3.connect(":memory:")
    sqlite3.connect(f"file:{ROOT}/28.db?mode=ro", uri=True).backup(db)
    for version in range(28, 50):
        db.executescript(migration(version))
    db.execute("PRAGMA foreign_keys=ON")
    db.executemany("""
        INSERT INTO mangas(_id,source,url,title,status,favorite,initialized,viewer,
                           chapter_flags,cover_last_modified,date_added)
        VALUES(?, ?, ?, 'Same title', 1, ?, 1, 0, 0, 0, 0)
    """, [(i, 6969 if i % 5 == 0 else 1, str(i), rng.randrange(2)) for i in range(1, 101)])
    db.executemany("""
        INSERT INTO chapters(_id,manga_id,url,name,read,bookmark,last_page_read,
                             chapter_number,source_order,date_upload,date_fetch,scanlator)
        VALUES(?,?,?,'chapter',?,?,0,0,0,?,?,?)
    """, [(i, rng.randrange(1, 96), str(i), rng.randrange(2), rng.randrange(2),
           i, i + 1, rng.choice([None, 'a', 'b'])) for i in range(1, 501)])
    db.execute("INSERT INTO history(chapter_id,last_read,time_read) SELECT _id,_id,1 FROM chapters WHERE read")
    db.execute("INSERT INTO excluded_scanlators SELECT _id,'a' FROM mangas WHERE _id%2=0")
    db.executemany("""
        INSERT INTO merged(info_manga,get_chapter_updates,chapter_sort_mode,chapter_priority,
                           download_chapters,merge_url,manga_url,manga_source,merge_id,manga_id)
        VALUES(0,0,0,0,0,'','',1,?,?)
    """, [(5 * rng.randrange(1, 20), rng.choice([1, 1, None, rng.randrange(1, 100)]))
          for _ in range(seed % 50)])
    if seed % 2:
        db.execute("ANALYZE")
    before = snapshot(db)
    db.executescript(migration(50))
    after = snapshot(db, updated=True)
    assert [sorted(x) for x in before] == [sorted(x) for x in after], seed
    assert db.execute("PRAGMA integrity_check").fetchall() == [('ok',)]
    assert not db.execute("PRAGMA foreign_key_check").fetchall()
    db.close()
    assert before == after, seed


if __name__ == "__main__":
    for seed in range(50):
        run(seed)
    print(sqlite3.sqlite_version, "50 upgrades passed, including result order")
