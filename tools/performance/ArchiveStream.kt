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
