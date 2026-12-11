package com.daytive.linktive

import android.content.Context
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeParseException

internal enum class BookmarkOpening(val label: String) {
    Details("북마크 상세 열기"),
    Website("원본 사이트 바로 열기"),
}

internal enum class BookmarkField(val label: String) {
    Description("설명"),
    Tags("태그"),
    Collection("컬렉션"),
    Note("메모"),
}

internal enum class BookmarkOrder(val label: String) {
    Newest("최신 추가순"),
    Oldest("오래된 추가순"),
    Title("제목순"),
    ;

    fun sort(bookmarks: List<Bookmark>): List<Bookmark> {
        val order = when (this) {
            Newest -> compareByDescending<Pair<Bookmark, Instant?>> { it.second }
            Oldest -> compareBy<Pair<Bookmark, Instant?>> { it.second }
            Title -> return bookmarks.sortedWith(
                compareBy<Bookmark, String>(String.CASE_INSENSITIVE_ORDER) {
                    it.title.ifBlank { it.domainLabel }
                }.thenBy(Bookmark::id),
            )
        }
        return bookmarks.map { it to bookmarkDate(it.createdAt) }
            .sortedWith(order.thenBy { it.first.id })
            .map { it.first }
    }
}

private fun bookmarkDate(value: String): Instant? = try {
    Instant.parse(value)
} catch (_: DateTimeParseException) {
    try {
        LocalDate.parse(value).atStartOfDay().toInstant(ZoneOffset.UTC)
    } catch (_: DateTimeParseException) {
        null
    }
}

internal data class LibraryPreferences(
    val opening: BookmarkOpening = BookmarkOpening.Details,
    val order: BookmarkOrder = BookmarkOrder.Newest,
    val fields: Set<BookmarkField> = setOf(BookmarkField.Tags, BookmarkField.Collection),
    val startupSpaceId: String? = null,
)

internal class LibraryPreferencesStore(context: Context) {
    private val preferences = context.getSharedPreferences("library_preferences", Context.MODE_PRIVATE)

    fun load(): LibraryPreferences {
        val defaults = LibraryPreferences()
        val opening = preferences.getString("opening", null)
        val order = preferences.getString("order", null)
        val fields = preferences.getStringSet("fields", null)
        return LibraryPreferences(
            opening = BookmarkOpening.entries.firstOrNull { it.name == opening } ?: defaults.opening,
            order = BookmarkOrder.entries.firstOrNull { it.name == order } ?: defaults.order,
            fields = fields?.let { names -> BookmarkField.entries.filter { it.name in names }.toSet() } ?: defaults.fields,
            startupSpaceId = preferences.getString("startup_space", null),
        )
    }

    fun save(settings: LibraryPreferences) {
        preferences.edit()
            .putString("opening", settings.opening.name)
            .putString("order", settings.order.name)
            .putStringSet("fields", settings.fields.map(BookmarkField::name).toSet())
            .putString("startup_space", settings.startupSpaceId)
            .apply()
    }
}
