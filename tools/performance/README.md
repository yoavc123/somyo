# Somyo performance checks

Run the Python checks from the repository root with Python 3 and assertions enabled.

| Command | Coverage |
| --- | --- |
| `python3 tools/performance/library_regression.py` | Upgrades 50 seeded databases from schema 28 through migration 50. Compares both library queries in order, then checks foreign keys and database integrity. |
| `python3 tools/performance/library.py` | Alternates the original and updated queries over 10,000 favorites and 500,000 chapters. |
| `python3 tools/performance/library.py --merged` | Adds 100 merged titles within the same 10,000 favorites, each referencing two children. |

Record the SQLite version with each result. Query plans differ across versions. The timing harness omits write triggers and measures row retrieval. The upgrade suite uses the repository's database and migrations. Neither measures Compose rendering.

## Archive reads

`ArchiveStream.kt` checks independent cursors and concurrent reads from a cached image on the JVM. Its timing covers stream creation and the first 8 KiB read.

```sh
kotlinc tools/performance/ArchiveStream.kt -include-runtime -d stream.jar
java -Xmx256m -jar stream.jar
```

`ArchiveDisk.kt` exercises the Android archive reader directly. It compares the original per-name lookup with a sequential scan. It checks every byte against Java's ZIP reader after each timed extraction. Use synthetic CBZs containing only unique, zero-padded numeric JPEG names in ascending order. Supply a new, empty output directory on the test device. The harness writes and deletes files with the page names in that directory.

Compile the harness with the core archive module and Kotlin standard library, then use D8 to package the classes and the app's libarchive binding. On an emulator with the matching native library under `/data/local/tmp/reader`, run the following from an adb shell after copying the DEX jar and fixtures there.

```sh
cd /data/local/tmp/reader
export TMPDIR=/data/local/tmp
dalvikvm -Xmx160m -Djava.library.path=/data/local/tmp/reader:/system/lib64 -cp disk.jar ArchiveDiskKt pages 24.cbz 160.cbz
```

Discard iteration zero. The harness directly exercises both strategies, even for short archives. The app uses the sequential path only for disk caching with at least 160 pages in natural order and no encryption or repeated entry names. Short, encrypted, duplicate-name and unsorted archives keep the per-name lookup. Test chapter opening separately on physical devices before setting a user-facing latency budget.
