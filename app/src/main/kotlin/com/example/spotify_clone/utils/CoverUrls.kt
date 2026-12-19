package com.example.spotify_clone.utils

private const val CLOUDINARY_UPLOAD = "/image/upload/"
private val CLOUDINARY_VERSION = Regex("^v\\d+/")

/**
 * Returns a small square version of a Cloudinary cover, so list rows don't download the 1000x1000 original.
 * Other hosts, and Cloudinary URLs that already carry a transformation, are returned unchanged.
 */
fun thumbnailUrl(url: String, sizePx: Int = 160): String {
    if (!url.contains("res.cloudinary.com")) return url
    val start = url.indexOf(CLOUDINARY_UPLOAD)
    if (start < 0) return url
    val end = start + CLOUDINARY_UPLOAD.length
    val rest = url.substring(end)
    if (!CLOUDINARY_VERSION.containsMatchIn(rest)) return url
    return url.substring(0, end) + "c_fill,w_$sizePx,h_$sizePx,q_auto/" + rest
}
