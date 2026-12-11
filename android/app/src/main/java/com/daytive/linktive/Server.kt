package com.daytive.linktive

import java.io.IOException
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

data class SharedLink(val url: String, val title: String)

private val sharedUrl = Regex("""https?://[^\s<>"]+""", RegexOption.IGNORE_CASE)

fun parseSharedLink(text: String, subject: String?): SharedLink? {
    val match = sharedUrl.find(text) ?: return null
    var url = match.value.trimEnd('.', ',', '!', ';')
    while (url.endsWith(')') && url.count { it == ')' } > url.count { it == '(' }) {
        url = url.dropLast(1)
    }
    if (url.toHttpUrlOrNull() == null) return null
    val title = subject?.trim()?.takeIf { it.isNotEmpty() && it != url }
        ?: text.substring(0, match.range.first).trim().trimEnd(':', '-', '–', '(', '[').trim()
    return SharedLink(url, title.take(500))
}

fun parseServerAddress(raw: String, allowDevelopmentHttp: Boolean): HttpUrl? {
    val url = raw.trim().toHttpUrlOrNull() ?: return null
    if (url.username.isNotEmpty() || url.password.isNotEmpty() ||
        url.query != null || url.fragment != null) return null
    if (url.isHttps) return url
    if (!allowDevelopmentHttp) return null
    if (url.host == "localhost" || url.host == "::1") return url
    val octets = url.host.split('.').mapNotNull(String::toIntOrNull)
    if (octets.size != 4 || octets.any { it !in 0..255 }) return null
    val (a, b) = octets
    val developmentHost = a == 127 || a == 10 || a == 192 && b == 168 ||
        a == 172 && b in 16..31 || a == 100 && b in 64..127
    return url.takeIf { developmentHost }
}

data class Profile(val userId: String, val defaultSpace: String, val spaces: List<Space>)
data class BookmarkPage(val items: List<Bookmark>, val total: Int)
data class BookmarkedArticle(val status: String, val title: String, val text: String, val html: String, val error: String?)

class ServerFailure(val status: Int) : IOException("서버 응답: HTTP $status")
class BookmarkConflict(val latest: Bookmark) : IOException("웹 또는 다른 기기에서 북마크가 변경되었습니다.")
class DuplicateBookmark : IOException("같은 주소가 이미 저장되어 있습니다.")
class SnapshotChanged : IOException("동기화 중 북마크 목록이 바뀌었습니다.")

class Server(
    private val base: HttpUrl,
    private val apiKey: String,
    private val http: OkHttpClient,
) {
    fun profile(): Profile {
        val result = call("auth", "me")
        val user = result.getJSONObject("user")
        val settings = runCatching { JSONObject(user.optString("settings_json")) }.getOrNull()
        val spaces = result.getJSONArray("workspaces")
        return Profile(
            userId = user.getString("id"),
            defaultSpace = settings?.optString("default_workspace_id").orEmpty(),
            spaces = List(spaces.length()) { index ->
                val space = spaces.getJSONObject(index)
                Space(space.getString("id"), space.getString("name"), space.getString("role"))
            },
        )
    }

    fun bookmarks(spaceId: String, offset: Int, search: String? = null): BookmarkPage {
        val query = buildMap {
            put("limit", "100")
            put("offset", offset.toString())
            put("sort", if (search == null) "oldest" else "relevance")
            if (search != null) put("q", search)
        }
        val result = call("workspaces", spaceId, "bookmarks", query = query)
        val items = result.getJSONArray("items")
        return BookmarkPage(
            List(items.length()) { decodeBookmark(items.getJSONObject(it)) },
            result.getInt("total"),
        )
    }

    fun create(spaceId: String, share: PendingShare): Bookmark {
        val payload = JSONObject().put("url", share.url).put("title", share.title)
        share.collectionId?.let { payload.put("collection_id", it) }
        share.tagsJson?.let { payload.put("tags", JSONArray(it)) }
        val result = call(
            "workspaces", spaceId, "bookmarks",
            method = "POST", body = payload, idempotencyKey = share.id,
            acceptExisting = share.collectionId == null && share.tagsJson == null,
        )
        return decodeBookmark(result)
    }

    fun collections(spaceId: String): List<BookmarkCollection> {
        val items = call("workspaces", spaceId, "collections").optJSONArray("items") ?: return emptyList()
        return List(items.length()) { index ->
            val item = items.getJSONObject(index)
            BookmarkCollection(item.getString("id"), item.getString("name"), item.optionalString("parent_id"), spaceId)
        }
    }

    fun savedFilters(spaceId: String): List<SavedFilter> {
        val items = call("workspaces", spaceId, "filters").optJSONArray("items") ?: return emptyList()
        return List(items.length()) { index ->
            val item = items.getJSONObject(index)
            SavedFilter(item.getString("id"), item.getString("name"), item.getString("query"), spaceId)
        }
    }

    fun bookmark(spaceId: String, id: String): Bookmark =
        decodeBookmark(call("workspaces", spaceId, "bookmarks", id))

    fun checkLink(bookmark: Bookmark): Bookmark =
        decodeBookmark(call("workspaces", bookmark.spaceId, "bookmarks", bookmark.id, "check-link",
            method = "POST", body = JSONObject()))

    fun article(bookmark: Bookmark, create: Boolean = false): BookmarkedArticle {
        val data = call(
            "workspaces", bookmark.spaceId, "bookmarks", bookmark.id, "archive",
            method = if (create) "POST" else "GET", body = if (create) JSONObject() else null,
        )
        return BookmarkedArticle(
            status = data.optString("status"),
            title = data.optString("title"),
            text = data.optString("content_text"),
            html = data.optString("content_html").ifBlank { data.optString("snapshot_html") },
            error = data.optionalString("error_message"),
        )
    }

    fun update(bookmark: Bookmark, changes: JSONObject): Bookmark {
        changes.put("expected_updated_at", bookmark.updatedAt)
        return decodeBookmark(call(
            "workspaces", bookmark.spaceId, "bookmarks", bookmark.id,
            method = "PATCH", body = changes,
        ))
    }

    fun delete(bookmark: Bookmark) {
        call("workspaces", bookmark.spaceId, "bookmarks", bookmark.id, method = "DELETE")
    }

    private fun call(
        vararg path: String,
        method: String = "GET",
        query: Map<String, String> = emptyMap(),
        body: JSONObject? = null,
        idempotencyKey: String? = null,
        acceptExisting: Boolean = false,
    ): JSONObject {
        val url = base.newBuilder().encodedPath(base.encodedPath.trimEnd('/') + "/")
        for (segment in listOf("api", "v1", *path)) url.addPathSegment(segment)
        for ((key, value) in query) url.addQueryParameter(key, value)
        val request = Request.Builder().url(url.build()).header("Authorization", "Bearer $apiKey")
        request.method(method, body?.toString()?.toRequestBody("application/json".toMediaType()))
        if (idempotencyKey != null) request.header("Idempotency-Key", idempotencyKey)
        return http.newCall(request.build()).execute().use { response ->
            if (response.code == 409) {
                val raw = response.body?.string().orEmpty()
                val existing = runCatching { JSONObject(raw).optJSONObject("existing") }.getOrNull()
                if (existing != null && existing.optString("workspace_id") == path.getOrNull(1)) {
                    if (method == "POST") {
                        if (acceptExisting) return@use existing
                        throw DuplicateBookmark()
                    }
                    if (method == "PATCH" && existing.optString("id") == path.getOrNull(3)) {
                        throw BookmarkConflict(decodeBookmark(existing))
                    }
                }
            }
            if (!response.isSuccessful) throw ServerFailure(response.code)
            JSONObject(response.body?.string() ?: throw IOException("서버 응답이 비어 있습니다."))
        }
    }

    private fun decodeBookmark(data: JSONObject): Bookmark {
        val tags = data.optJSONArray("tags")
        return Bookmark(
            id = data.getString("id"),
            spaceId = data.getString("workspace_id"),
            url = data.getString("url"),
            title = data.optString("title"),
            tags = if (tags == null) "" else List(tags.length()) { tags.getString(it) }.joinToString(" · "),
            createdAt = data.getString("created_at"),
            collectionId = data.optionalString("collection_id"),
            collectionName = data.optString("collection_name"),
            description = data.optString("description"),
            note = data.optString("note"),
            favorite = data.optBoolean("is_favorite"),
            updatedAt = data.optString("updated_at"),
            tagsJson = tags?.toString(),
            linkStatus = data.optString("link_status", "unknown"),
            archiveStatus = data.optString("archive_status"),
        )
    }
}

private fun JSONObject.optionalString(name: String): String? =
    if (isNull(name)) null else optString(name).takeIf(String::isNotBlank)
