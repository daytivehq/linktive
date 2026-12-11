package com.daytive.linktive

import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class ServerTest {
    @Test fun loadsFilterExpressionsAndNestedCollectionsFromTheirWorkspace() {
        MockWebServer().use { service ->
            service.enqueue(MockResponse().setBody("""{"items":[{"id":"c","name":"Android","parent_id":"p"}]}"""))
            service.enqueue(MockResponse().setBody("""{"items":[{"id":"f","name":"Unread","query":"tag:android -is:archived"}]}"""))
            val server = Server(service.url("/linktive/"), "lkt_test", OkHttpClient())

            assertEquals(listOf(BookmarkCollection("c", "Android", "p", "work")), server.collections("work"))
            assertEquals(listOf(SavedFilter("f", "Unread", "tag:android -is:archived", "work")), server.savedFilters("work"))
            assertEquals("/linktive/api/v1/workspaces/work/collections", service.takeRequest().path)
            assertEquals("/linktive/api/v1/workspaces/work/filters", service.takeRequest().path)
        }
    }

    @Test fun sendsPendingShareToItsWorkspaceWithTheSameIdOnRetry() {
        MockWebServer().use { service ->
            val body = """{"id":"saved-id","workspace_id":"chosen","url":"https://example.org/bookmark","title":"Example","created_at":"2026-11-27T00:00:00Z"}"""
            service.enqueue(MockResponse().setResponseCode(201).setBody(body))
            service.enqueue(MockResponse().setResponseCode(200).setBody(body))
            val server = Server(service.url("/linktive/"), "lkt_test", OkHttpClient())
            val share = PendingShare("queued-request", "chosen", "https://example.org/bookmark", "Example", 0)
            assertEquals("saved-id", server.create("chosen", share).id)
            assertEquals("saved-id", server.create("chosen", share).id)
            repeat(2) {
                val request = service.takeRequest()
                assertEquals("/linktive/api/v1/workspaces/chosen/bookmarks", request.path)
                assertEquals("queued-request", request.getHeader("Idempotency-Key"))
                assertEquals("Bearer lkt_test", request.getHeader("Authorization"))
                assertEquals(share.url, JSONObject(request.body.readUtf8()).getString("url"))
            }
        }
    }

    @Test fun aConcurrentEditIsReportedAsAConflict() {
        MockWebServer().use { service ->
            val latest = """
                {"id":"saved","workspace_id":"chosen","url":"https://example.org/","title":"Web edit",
                "tags":["one, two"],"created_at":"2026-11-27T00:00:00Z","updated_at":"2026-11-28T00:00:00Z"}
            """.trimIndent()
            service.enqueue(MockResponse().setResponseCode(409).setBody("""{"existing":$latest}"""))
            val server = Server(service.url("/"), "lkt_test", OkHttpClient())
            val original = Bookmark("saved", "chosen", "https://example.org/", "Original", "", "2026-11-27T00:00:00Z",
                updatedAt = "2026-11-27T00:00:00Z")

            val conflict = assertThrows(BookmarkConflict::class.java) {
                server.update(original, JSONObject().put("title", "Phone edit"))
            }

            assertEquals("Web edit", conflict.latest.title)
            assertEquals(listOf("one, two"), conflict.latest.tagNames)
            val request = service.takeRequest()
            assertEquals("PATCH", request.method)
            assertEquals("/api/v1/workspaces/chosen/bookmarks/saved", request.path)
            assertEquals(original.updatedAt, JSONObject(request.body.readUtf8()).getString("expected_updated_at"))
        }
    }
}
