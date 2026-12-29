// KMK -->
import android.os.ParcelFileDescriptor
import mihon.core.archive.ArchiveReader
import java.io.File
import java.util.zip.ZipFile
import kotlin.system.measureNanoTime

// Android runtime harness for numbered CBZ files. Supply the directory and archive paths.
fun main(args: Array<String>) {
    val target = File(args.first()).apply { mkdirs() }
    for (path in args.drop(1)) {
        val file = File(path)
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { descriptor ->
            ArchiveReader(descriptor).use { reader ->
                val pages = reader.useEntries { entries -> entries.filter { it.isFile }.map { it.name }.toList() }
                check(pages.size > 1 && pages == pages.sorted() && pages.all { it.matches(Regex("[0-9]+[.]jpg")) })
                fun output(name: String) = File(target, name).outputStream()
                check(!reader.copyEntriesInOrder(listOf(pages.first(), pages.first())) { error("duplicate") })
                check(!reader.copyEntriesInOrder(listOf("missing", pages.first())) { error("missing") })
                for (iteration in 0..3) {
                    for (fast in listOf(iteration % 2 == 1, iteration % 2 == 0)) {
                        val elapsed = measureNanoTime {
                            if (fast) {
                                check(reader.copyEntriesInOrder(pages, ::output))
                            } else {
                                pages.forEach { name ->
                                    output(name).use { out -> reader.getInputStream(name)!!.use { it.copyTo(out) } }
                                }
                            }
                        }
                        ZipFile(file).use { zip ->
                            for (name in pages) {
                                val bytes = zip.getInputStream(zip.getEntry(name)).use { it.readBytes() }
                                val copy = File(target, name)
                                check(bytes.contentEquals(copy.readBytes()))
                                check(copy.delete())
                            }
                        }
                        println("pages=${pages.size} iteration=$iteration sequential=$fast ms=${elapsed / 1e6}")
                    }
                }
            }
        }
    }
}
// KMK <--
