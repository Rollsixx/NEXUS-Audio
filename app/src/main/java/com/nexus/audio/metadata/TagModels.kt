package com.nexus.audio.metadata

enum class TagField(val label: String, val id3: String, val flac: String) {
    TITLE("Title","TIT2","TITLE"), ARTIST("Artist","TPE1","ARTIST"), ALBUM("Album","TALB","ALBUM"),
    ALBUM_ARTIST("Album artist","TPE2","ALBUMARTIST"), GENRE("Genre","TCON","GENRE"), COMPOSER("Composer","TCOM","COMPOSER"),
    YEAR("Release year","TYER","DATE"), TRACK("Track / total","TRCK","TRACKNUMBER"), DISC("Disc / total","TPOS","DISCNUMBER")
}
enum class CoverMode { KEEP, REPLACE, REMOVE }
data class CoverData(val bytes: ByteArray, val mime: String, val width: Int, val height: Int)
data class TagChanges(val fields: Map<TagField,String>, val cover: CoverMode = CoverMode.KEEP, val image: CoverData? = null)
fun validateTags(fields: Map<TagField,String>): String? {
    for ((field,value) in fields) {
        if(value.length > 4096 || value.any { it == '\u0000' || it == '\r' || it == '\n' }) return field.label + ": invalid or too long"
        if(value.isBlank()) continue
        if(field == TagField.YEAR && !value.matches(Regex("[0-9]{4}"))) return "Year must be four digits"
        if(field == TagField.TRACK || field == TagField.DISC) {
            val numbers=value.split('/').map { it.toIntOrNull() }
            if(numbers.size !in 1..2 || numbers.any { it == null || it !in 1..9999 } ||
                (numbers.size==2 && numbers[0]!! > numbers[1]!!)) return field.label + ": use N or N/total"
        }
    }
    return null
}
fun safeName(name: String, extension: String): String? {
    val cleaned=name.trim()
    if(cleaned.isBlank() || cleaned.length>180 || cleaned=="." || cleaned==".." || cleaned.startsWith('.') ||
        cleaned.any { it.code<32 || it in "/\\:*?\"<>|" }) return null
    return if(cleaned.endsWith("."+extension,true)) cleaned else "$cleaned.$extension"
}
