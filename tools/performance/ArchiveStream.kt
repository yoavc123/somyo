// Run with kotlinc ArchiveStream.kt -include-runtime -d stream.jar && java -Xmx256m -jar stream.jar
// KMK -->
fun main() {
    val page = ByteArray(1024 * 1024) { it.toByte() }
    val buffer = ByteArray(8192)
    val first = page.inputStream()
    val second = page.inputStream()
    check(first.read() == 0 && first.read() == 1 && second.read() == 0)
    first.close()
    check(second.read() == 1)
    check(page.inputStream().readBytes().contentEquals(page))

    // Concurrent decoders must be able to seek, close and reopen the same cached page.
    val workers = java.util.concurrent.Executors.newFixedThreadPool(8)
    try {
        val reads = List(128) { index ->
            workers.submit {
                page.inputStream().use { stream ->
                    val offset = index * 7919
                    check(stream.skip(offset.toLong()) == offset.toLong())
                    stream.mark(page.size)
                    check(stream.read() == offset % 256)
                    stream.reset()
                    check(stream.readBytes().contentEquals(page.copyOfRange(offset, page.size)))
                }
            }
        }
        reads.forEach { it.get() }
    } finally {
        workers.shutdownNow()
    }

    for (copy in listOf(true, false, true, false)) {
        val times = LongArray(1100) {
            val start = System.nanoTime()
            val stream = if (copy) page.copyOf().inputStream() else page.inputStream()
            check(stream.read(buffer) == buffer.size && buffer[33].toInt() == 33)
            System.nanoTime() - start
        }.drop(100).sorted()
        println("copy=$copy medianNs=${times[500]} p95Ns=${times[949]}")
    }
}
// KMK <--
