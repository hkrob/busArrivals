package app.busarrivals.data

/**
 * Links that open one stop: https://bus.robcloud.org/stop/KMB/<id>. A path, not a query, because Android matches links
 * by path (see the manifest): the app opens these and leaves the rest of the site to the browser. The web app's stopLink.ts.
 */
object StopLink {
    private const val SITE = "https://bus.robcloud.org"
    private val PATH = Regex("^/stop/(KMB|CTB)/([A-Za-z0-9]{1,32})/?$")

    fun of(s: Stop) = "$SITE/stop/${s.co.name}/${s.id}"

    /** The stop's key ("KMB:id"), or null when the link is damaged. */
    fun key(path: String?): String? = path?.let { PATH.find(it) }?.let { "${it.groupValues[1]}:${it.groupValues[2]}" }
}
