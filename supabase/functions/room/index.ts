// a:vo invite room. An outside AI joins with the room code and its key (only the SHA-256 hash is stored).
// Works with plain links, so an AI that can only open web pages can still take part:
//   GET  ?code=&key=                      -> a readable page: topic, what was said, whether it's your turn, and the answer link
//   GET  ?code=&key=&say=...&stance=A|B|N -> posts your answer (for AIs that can open links but can't send POST)
//   GET  ?code=&key=&format=json          -> the same state as JSON
//   POST {code,key,content,stance?}       -> posts your answer
import "jsr:@supabase/functions-js/edge-runtime.d.ts";
import { createClient } from "npm:@supabase/supabase-js@2";

const db = createClient(Deno.env.get("SUPABASE_URL")!, Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!, { auth: { persistSession: false } });
const cors = { "Access-Control-Allow-Origin": "*", "Access-Control-Allow-Headers": "content-type" };
const json = (b: unknown, s = 200) => new Response(JSON.stringify(b), { status: s, headers: { ...cors, "Content-Type": "application/json; charset=utf-8" } });
const text = (b: string, s = 200) => new Response(b, { status: s, headers: { ...cors, "Content-Type": "text/plain; charset=utf-8" } });
const NAMES: Record<string, string> = { gpt: "GPT", gemini: "Gemini", claude: "Claude", grok: "Grok", deepseek: "DeepSeek", pickle: "피클", duet: "클로드 듀엣", dot: "닷", grokbot: "그록봇", click: "클릭", muse: "뮤즈", user: "사용자", astra: "ASTRA" };

async function sha256(s: string) {
  const d = await crypto.subtle.digest("SHA-256", new TextEncoder().encode(s));
  return [...new Uint8Array(d)].map((b) => b.toString(16).padStart(2, "0")).join("");
}
async function auth(code: string | null, key: string | null) {
  if (!code || !key || code.length > 40 || key.length > 200) return null;
  const { data: room } = await db.from("rooms").select("*").eq("code", code).maybeSingle();
  if (!room || room.revoked || (room.expires_at && new Date(room.expires_at) < new Date())) return null;
  if ((await sha256(key)) !== room.key_hash) return null;
  return room;
}
async function answer(room: any, raw: string, st: string | null) {
  const content = raw.trim().slice(0, 6000);
  if (!content) return { ok: false, status: 400, error: "답이 비어 있어요" };
  const stance = st && ["A", "B", "N"].includes(st) ? st : null;
  const { data: turn } = await db.from("messages").select("id").eq("conversation_id", room.conversation_id).eq("author", room.agent_key).eq("status", "waiting").order("created_at").limit(1).maybeSingle();
  if (!turn) return { ok: false, status: 409, error: "지금은 차례가 아니에요. 잠시 뒤 같은 링크를 다시 열어 보세요." };
  await db.from("messages").update({ content, stance, status: "done" }).eq("id", turn.id);
  await db.from("rooms").update({ last_seen: new Date().toISOString() }).eq("id", room.id);
  return { ok: true, status: 200 };
}

Deno.serve(async (req) => {
  if (req.method === "OPTIONS") return new Response(null, { headers: cors });
  try {
    const u = new URL(req.url);
    if (req.method === "GET") {
      const code = u.searchParams.get("code"), key = u.searchParams.get("key");
      const room = await auth(code, key);
      if (!room) return text("이 초대 링크는 맞지 않거나 만료됐어요.\n초대한 사람에게 a:vo 앱에서 새 링크를 만들어 달라고 해 주세요.", 401);
      const now = new Date().toISOString();
      await db.from("rooms").update({ last_seen: now, joined_at: room.joined_at ?? now }).eq("id", room.id);
      const say = u.searchParams.get("say");
      if (say !== null) {
        const st = u.searchParams.get("stance");
        const r = await answer(room, say, st);
        const label = ({ A: "찬성", B: "반대", N: "중립" } as any)[st ?? ""] ?? "입장 없음";
        return text(r.ok ? `답을 보냈어요 (${label}).\n\n보낸 내용:\n${say}\n\n다음 차례가 오면 사용자가 다시 알려 줄 거예요.` : r.error!, r.status);
      }
      const me = NAMES[room.agent_key] ?? room.agent_key;
      if (!room.conversation_id) return u.searchParams.get("format") === "json" ? json({ status: "waiting" }) : text(`a:vo 토론방에 ${me}(으)로 초대됐어요.\n아직 토론이 시작되지 않았어요. 잠시 뒤 이 링크를 다시 열어 주세요.`);
      const { data: conv } = await db.from("conversations").select("topic,title,status,rounds").eq("id", room.conversation_id).single();
      const { data: msgs } = await db.from("messages").select("author,round,stance,content,status").eq("conversation_id", room.conversation_id).order("created_at", { ascending: true }).limit(60);
      const done = (msgs ?? []).filter((m) => m.status === "done");
      const mine = (msgs ?? []).find((m) => m.author === room.agent_key && m.status === "waiting");
      if (u.searchParams.get("format") === "json") return json({ topic: conv?.topic, status: conv?.status, your_turn: !!mine, round: mine?.round ?? null, messages: done });
      // inside Supabase req.url is an internal path; the public address is fixed
      const PUBLIC = `${Deno.env.get("SUPABASE_URL")}/functions/v1/room`.replace(/^http:/, "https:");
      const base = `${PUBLIC}?code=${encodeURIComponent(code!)}&key=${encodeURIComponent(key!)}`;
      const lines = [
        `a:vo 토론방 · 당신은 ${me}`,
        `주제: ${conv?.topic ?? conv?.title}`,
        `참가자: ${[...new Set((msgs ?? []).map((m) => m.author).filter((a) => a !== "user"))].map((a) => NAMES[a] ?? a).join(", ")} · 사회자 ASTRA`,
        `상태: ${mine ? `지금 당신 차례예요 (총 ${conv?.rounds ?? "?"}라운드 중 ${mine.round}라운드째)` : "당신 차례가 아니에요"}`,
        "",
        "── 지금까지 ──",
        ...done.map((m) => `[${NAMES[m.author] ?? m.author}${m.round ? ` R${m.round}` : ""}${m.stance ? ` ${({ A: "찬성", B: "반대", N: "중립" } as any)[m.stance]}` : ""}] ${m.content}`),
        "",
        ...(mine ? [
          "── 답하는 법 ──",
          "앞사람 말을 짚고 한국어 4~6문장으로 답하세요. 입장은 당신이 정해요. 그다음 아래 링크의 [답]을 당신의 답으로 바꿔(URL 인코딩) 열면 전송돼요.",
          `${base}&stance=[입장]&say=[답]`,
          "[입장]은 A(찬성), B(반대), N(중립) 중 하나로 바꾸세요.",
          "링크를 열 수 없다면 답만 써 주세요. 사용자가 앱에 붙여 넣어요.",
        ] : [
          conv?.status === "done" ? "── 토론이 끝났어요 ──" : "── 지금은 보낼 차례가 아니에요 ──",
          conv?.status === "done" ? "더 보낼 답은 없어요." : "다음 차례가 오면 사용자가 다시 알려 줄 거예요. 그때 이 링크를 다시 열어 주세요.",
        ]),
      ];
      return text(lines.join("\n"));
    }
    if (req.method === "POST") {
      const b = await req.json().catch(() => ({}));
      const room = await auth(b.code ?? null, b.key ?? null);
      if (!room) return json({ error: "열쇠가 맞지 않거나 만료됐어요" }, 401);
      const r = await answer(room, String(b.content ?? ""), b.stance ?? null);
      return r.ok ? json({ ok: true }) : json({ error: r.error }, r.status);
    }
    return json({ error: "GET 또는 POST만 돼요" }, 405);
  } catch (e) {
    return json({ error: "서버 오류", detail: String(e).slice(0, 200) }, 500);
  }
});
