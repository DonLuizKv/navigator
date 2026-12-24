package com.luizk.navigator.core.update

/** Versión semántica x.y.z; acepta el prefijo "v" de los tags de GitHub. */
data class Version(val major: Int, val minor: Int, val patch: Int) : Comparable<Version> {

    override fun compareTo(other: Version): Int =
        compareValuesBy(this, other, Version::major, Version::minor, Version::patch)

    override fun toString() = "$major.$minor.$patch"

    companion object {
        private val pattern = Regex("""^v?(\d+)\.(\d+)\.(\d+)$""")

        fun parse(text: String): Version? {
            val m = pattern.matchEntire(text.trim()) ?: return null
            val (a, b, c) = m.destructured
            return Version(a.toInt(), b.toInt(), c.toInt())
        }
    }
}
