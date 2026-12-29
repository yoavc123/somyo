"""Run from the repository root with Python 3."""
import argparse
import pathlib
import re
import sqlite3
import statistics
import time

from library_regression import queries

parser = argparse.ArgumentParser()
parser.add_argument("--merged", action="store_true", help="Include 100 merged titles with two children each")
args = parser.parse_args()

p = 'data/src/main/sqldelight/tachiyomi/view/libraryView.sq'
old = pathlib.Path("data/src/main/sqldelight/tachiyomi/migrations/41.sqm").read_text().split("DROP VIEW IF EXISTS libraryView;")[1]
selects = ["SELECT * FROM libraryView WHERE favorite=1", queries()[0]]
c = sqlite3.connect(':memory:')
# Use production tables and indexes. Omit SQLDelight type adapters and write triggers.
tables = {'mangas', 'chapters', 'history', 'merged', 'excluded_scanlators', 'mangas_categories'}
for path in pathlib.Path('data/src/main/sqldelight/tachiyomi/data').glob('*.sq'):
    source = path.read_text()
    match = re.search(r'CREATE TABLE (\w+)\(', source)
    if match and match[1] in tables:
        schema = re.findall(r'CREATE (?:TABLE|INDEX) [^;]+;', source)
        for statement in schema:
            c.execute(re.sub(r' AS (Boolean|JsonObject|UpdateStrategy|Date|List<String>)', '', statement))

c.executescript("""
WITH RECURSIVE n(i) AS (VALUES(1) UNION ALL SELECT i+1 FROM n WHERE i<10000)
INSERT INTO mangas(_id,source,url,title,status,favorite,initialized,viewer,chapter_flags,cover_last_modified,date_added)
SELECT i,1,'/'||i,'Title '||i,1,1,1,0,0,0,0 FROM n;
WITH RECURSIVE n(i) AS (VALUES(1) UNION ALL SELECT i+1 FROM n WHERE i<500000)
INSERT INTO chapters(_id,manga_id,url,name,read,bookmark,last_page_read,chapter_number,source_order,date_upload,date_fetch,scanlator)
SELECT i,(i-1)/50+1,'/'||i,'Chapter '||i,i%2,i%3=0,0,i,i,i,i+1,CASE WHEN i%4=0 THEN 'a' END FROM n;
INSERT INTO history(chapter_id,last_read,time_read) SELECT _id,_id,0 FROM chapters WHERE read;
INSERT INTO excluded_scanlators VALUES(1,'a');
INSERT INTO mangas_categories(manga_id,category_id) VALUES(1,3),(1,4);
""")
if args.merged:
    c.executescript("""
    UPDATE mangas SET source=6969 WHERE _id%100=0;
    INSERT INTO merged(info_manga,get_chapter_updates,chapter_sort_mode,chapter_priority,
                       download_chapters,merge_url,manga_url,manga_source,merge_id,manga_id)
    SELECT 0,0,0,0,0,'','',1,_id,_id-1 FROM mangas WHERE source=6969
    UNION ALL SELECT 0,0,0,0,0,'','',1,_id,_id-2 FROM mangas WHERE source=6969;
    """)
migration = pathlib.Path('data/src/main/sqldelight/tachiyomi/migrations/50.sqm').read_text()
new = pathlib.Path(p).read_text().split('library:')[0]
assert new.strip() in migration
print('SQLite', sqlite3.sqlite_version, flush=True)


# Alternate execution order to reduce bias from host load. Discard one warmup per view.
samples = [[], []]
for iteration in range(6):
    for index in (iteration % 2, 1 - iteration % 2):
        c.executescript('DROP VIEW IF EXISTS libraryView;' + [old, new][index])
        start = time.perf_counter()
        rows = list(c.execute(selects[index]))
        elapsed = 1000 * (time.perf_counter() - start)
        if iteration == 0 and index == 0:
            expected = rows
        assert rows == expected
        if iteration:
            samples[index].append(elapsed)
for name, values in zip(('baseline', 'optimized'), samples):
    print(name, 'median ms', statistics.median(values), 'samples', values, flush=True)

# Cover deleted children, duplicate references, nonfavorites and empty merges.
c.executescript("""
INSERT INTO merged(info_manga,get_chapter_updates,chapter_sort_mode,chapter_priority,download_chapters,merge_url,manga_url,manga_source,merge_id,manga_id) SELECT 0,0,0,0,0,'','',1,* FROM (VALUES (3,1),(3,2),(4,NULL),(5,1),(5,1));
UPDATE mangas SET source=6969 WHERE _id IN (3,4,5,6);
UPDATE mangas SET favorite=0 WHERE _id%3=0;
DROP VIEW libraryView;
""" + old)
before = list(c.execute('SELECT * FROM libraryView'))
c.executescript(migration)
assert before == list(c.execute('SELECT * FROM libraryView ORDER BY _id'))
print('Migration and result equivalence passed')
