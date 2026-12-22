package app.avo

import app.avo.ui.*
import org.junit.Assert.*
import org.junit.Test

/** What the saved-state bundle holds for the screen stack: every screen comes back, and a huge paste cannot overflow it. */
class NavStateTest {
    @Test fun everyRouteComesBack() {
        val all = listOf(Route.Onboarding, Route.Login, Route.Otp("a@b.c"), Route.Home, Route.NewDebate(), Route.NewDebate("p1", "주제\n둘째 줄"), Route.NewDebate(null, "a\u001Fb"),
            Route.Debate("d"), Route.Result("r"), Route.NewChat, Route.Chat("c"), Route.History, Route.Agents, Route.Agent("claude"), Route.Projects, Route.Project("p"),
            Route.Memory, Route.Voice, Route.Settings, Route.Themes, Route.Studio, Route.Usage, Route.Inbox, Route.NewWork, Route.Tools, Route.Work("w", "그림 그려 줘"), Route.Work("w"))
        for (r in all) assertEquals(r, decRoute(r.enc()))
        assertNull(decRoute("Gone"))
    }

    @Test fun longTextStaysOutOfTheBundle() {
        val s = "가".repeat(300_000)
        val r = Route.Work("w", s)
        assertTrue(r.enc().length < 200); assertTrue(routeKey(3, r).length < 200)
        assertEquals(r, decRoute(r.enc()))       // same process: the whole text comes back
        assertEquals(s, unpack(pack(s)))
        assertEquals("짧은 글", unpack(pack("짧은 글")))
        assertNotEquals(routeKey(3, r), routeKey(3, Route.Work("w", s + "x")))
    }
}
