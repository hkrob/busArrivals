package app.busarrivals

/** Real responses captured from the government feeds (trimmed), in src/test/resources/feeds. */
object Fixtures {
    fun read(name: String): String =
        requireNotNull(javaClass.classLoader!!.getResourceAsStream("feeds/$name")) { "missing fixture $name" }.bufferedReader().use { it.readText() }
}
