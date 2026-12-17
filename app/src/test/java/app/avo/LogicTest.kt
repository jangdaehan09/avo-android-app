package app.avo

import app.avo.ai.*
import app.avo.data.Provider
import app.avo.data.Supa
import app.avo.data.str
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Pure logic that runs on the JVM in CI (no phone, no network, no paid calls). */
class LogicTest {
    @Test fun stanceTags() {
        assertEquals("A" to "본문", parseStance("[찬성]\n본문"))
        assertEquals("B" to "이유", parseStance("［반대］ 이유"))
        assertEquals("N" to "내용", parseStance("**[중립]**\n내용"))
        assertEquals("A" to "내용", parseStance("【찬성】내용"))
        assertEquals("B" to "내용", parseStance("  (반대) 내용"))
        assertEquals("N" to "본문", parseStance("입장: [중립]\n본문"))
        assertEquals("A" to "본문", parseStance("찬성\n본문"))
        assertEquals("B" to "본문", parseStance("**반대**\n본문"))
        assertNull(parseStance("그래서 [찬성]").first)
        assertNull(parseStance("찬성하는 이유는 이렇다").first)
        assertEquals("찬성하는 이유는 이렇다", parseStance("찬성하는 이유는 이렇다").second)
    }

    @Test fun filesFromReply() {
        val (text, files) = WorkRun.extractFiles("설명\n```file:index.html\n<html></html>\n```\n끝")
        assertEquals("설명\n끝", text)
        assertEquals(listOf("index.html" to "<html></html>"), files)

        // a code block inside a README must not end the file
        val readme = WorkRun.extractFiles("```file:README.md\n# t\n```kotlin\nval a = 1\n```\n끝\n```").second
        assertEquals(listOf("README.md" to "# t\n```kotlin\nval a = 1\n```\n끝"), readme)

        assertEquals(listOf("a.js" to "let x"), WorkRun.extractFiles("```file:a.js\nlet x").second)          // cut off reply
        assertEquals(listOf("a.txt" to "hi"), WorkRun.extractFiles("```file: a.txt\r\nhi\r\n```\r\n").second) // CRLF
        assertEquals(listOf("e.txt" to ""), WorkRun.extractFiles("```file:e.txt\n```").second)              // empty file
        assertEquals(2, WorkRun.extractFiles("```file:a\n1\n```\n```file:b\n2\n```").second.size)
    }

    @Test fun safeFileNames() {
        assertEquals("passwd", WorkRun.safeName("../../etc/passwd"))
        assertEquals("내_파일.txt", WorkRun.safeName("내 파일.txt"))
        assert(WorkRun.safeName("..").startsWith("file-"))
        assert(WorkRun.safeName("").startsWith("file-"))
    }

    @Test fun routing() {
        assertEquals(Skill.Image, Router.classify("로고 그려줘"))
        assertEquals(Skill.Image, Router.classify("draw a cat"))
        assertEquals(Skill.Code, Router.classify("make an app for notes"))
        assertEquals(Skill.Writing, Router.classify("happy birthday 카드 문구 써줘"))   // "app" inside "happy" is not code
        assertEquals(Skill.General, Router.classify("drawer 정리 팁"))
    }

    @Test fun particles() {
        assertEquals("피클로", josa("피클", "으로", "로"))
        assertEquals("뮤즈야", josa("뮤즈", "이야", "야"))
        assertEquals("클릭이야", josa("클릭", "이야", "야"))
        assertEquals("GPT야", josa("GPT", "이야", "야"))
    }

    @Test fun everydayModelNotTheMostExpensive() {
        assertEquals("gpt-6.1-terra", Providers.pickTextModel(Provider.OPENAI, listOf("gpt-6.3-astra", "gpt-6.2-sol", "gpt-6.1-terra", "gpt-6-luna", "dall-e-3")))
        assertEquals("gpt-5-mini", Providers.pickTextModel(Provider.OPENAI, listOf("gpt-4o-mini", "gpt-5-mini", "gpt-5")))
        assertEquals("deepseek-flash", Providers.pickTextModel(Provider.DEEPSEEK, listOf("deepseek-flash", "deepseek-v4-pro")))
        assertEquals("claude-sonnet-5-5", Providers.pickTextModel(Provider.ANTHROPIC, listOf("claude-opus-5-5", "claude-sonnet-5-5", "claude-sonnet-4-6", "claude-haiku-4-5-20251001")))
        assertEquals("gemini-3.5-flash", Providers.pickTextModel(Provider.GEMINI, listOf("gemini-3.5-flash", "gemini-3.1-pro-preview", "gemini-3.1-flash-lite", "gemini-2.5-flash")))
    }

    @Test fun costFollowsTheModel() {
        assertEquals(2800.0, Providers.costKrw(Provider.ANTHROPIC, 1_000_000, 0, "claude-sonnet-5-5"), 0.01)
        assertEquals(8.0 to 40.0, Providers.price(Provider.OPENAI, "gpt-6.3-astra"))
        assertEquals(0.15 to 0.60, Providers.price(Provider.OPENAI, "gpt-4o-mini"))
        assertEquals(0, Providers.thinkRoom(Provider.OPENAI, "gpt-4o-mini"))
        assertEquals(3000, Providers.thinkRoom(Provider.OPENAI, "gpt-6-luna"))
    }

    @Test fun userIdFromToken() {
        val payload = java.util.Base64.getUrlEncoder().withoutPadding().encodeToString("""{"sub":"abc-123","email":"a@b.c"}""".toByteArray())
        val c = Supa.jwtClaims("x.$payload.y")
        assertEquals("abc-123", c?.str("sub"))
        assertNull(Supa.jwtClaims("not a token"))
    }
}
