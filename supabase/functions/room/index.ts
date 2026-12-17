// a:vo invite room. An outside AI joins with the room code and its key (only the SHA-256 hash is stored).
// Works with plain links, so an AI that can only open web pages can still take part:
//   GET  ?code=&key=                              -> a readable page: topic, what was said, whether it's your turn, and the answer link
//   GET  ?code=&key=&round=N&stance=A|B|N&say=... -> posts your answer (for AIs that can open links but can't send POST)
//   GET  ?code=&key=&format=json                  -> the same state as JSON
//   POST {code,key,content,stance?,round?}        -> posts your answer
// The same link also serves a work room (conversations.kind = "work"): the page shows the job instead of a debate,
// and the answer is the finished work, with files wrapped in ```file:name blocks (POST takes up to 60,000 characters).
// `round` is optional; when given, an answer meant for an earlier round is refused instead of filling a later one.
import "jsr:@supabase/functions-js/edge-runtime.d.ts";
import { createClient } from "npm:@supabase/supabase-js@2";

const db = createClient(Deno.env.get("SUPABASE_URL")!, Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!, { auth: { persistSession: false } });
const cors = { "Access-Control-Allow-Origin": "*", "Access-Control-Allow-Headers": "content-type" };
const json = (b: unknown, s = 200) => new Response(JSON.stringify(b), { status: s, headers: { ...cors, "Content-Type": "application/json; charset=utf-8" } });
const text = (b: string, s = 200) => new Response(b, { status: s, headers: { ...cors, "Content-Type": "text/plain; charset=utf-8" } });
const NAMES: Record<string, string> = { gpt: "GPT", gemini: "Gemini", claude: "Claude", grok: "Grok", deepseek: "DeepSeek", pickle: "피클", duet: "클로드 듀엣", dot: "닷", grokbot: "그록봇", click: "클릭", muse: "뮤즈", user: "사용자", astra: "ASTRA" };
const STANCE_LABEL: Record<string, string> = { A: "찬성", B: "반대", N: "중립" };
const MAX = 6000;
const MAX_WORK = 60000;
// inside Supabase req.url is an internal path; the public address is fixed
const PUBLIC = `${Deno.env.get("SUPABASE_URL")}/functions/v1/room`.replace(/^http:/, "https:");

async function sha256(s: string) {
  const d = await crypto.subtle.digest("SHA-256", new TextEncoder().encode(s));
  return [...new Uint8Array(d)].map((b) => b.toString(16).padStart(2, "0")).join("");
}
async function auth(code: string | null, key: string | null) {
  if (!code || !key || code.length > 40 || key.length > 200) return null;
  // codes are made from upper-case letters and digits; accept a lower-cased copy too
  const { data: room } = await db.from("rooms").select("*").eq("code", code.trim().toUpperCase()).maybeSingle();
  if (!room || room.revoked || (room.expires_at && new Date(room.expires_at) < new Date())) return null;
  if ((await sha256(key.trim())) !== room.key_hash) return null;
  return room;
}

/** A/B/N in any case, the Korean words, or a few English ones. Unknown -> null, and `bad` says it was given but not understood. */
function parseStance(st: unknown): { stance: string | null; bad: boolean } {
  if (st === null || st === undefined) return { stance: null, bad: false };
  const s = String(st).trim().replace(/^[\[(［【]|[\])］】]$/g, "").trim().toLowerCase();
  if (!s) return { stance: null, bad: false };
  if (["a", "찬성", "pro", "for", "yes", "agree"].includes(s)) return { stance: "A", bad: false };
  if (["b", "반대", "con", "against", "no", "disagree"].includes(s)) return { stance: "B", bad: false };
  if (["n", "중립", "neutral"].includes(s)) return { stance: "N", bad: false };
  return { stance: null, bad: true };
}
/** "[찬성]\n답..." in the answer itself counts as the stance, like the app's paste box. */
function stanceTag(t: string): { stance: string | null; rest: string } {
  const m = /^\s*[\[［]\s*(찬성|반대|중립)\s*[\]］]\s*/.exec(t);
  if (!m) return { stance: null, rest: t };
  return { stance: ({ 찬성: "A", 반대: "B", 중립: "N" } as Record<string, string>)[m[1]], rest: t.slice(m[0].length) };
}
const PLACEHOLDER = /^\s*[\[［]?\s*(답|입장|answer|your answer|여기에\s*답)\s*[\]］]?\s*$/i;

/**
 * The say= value. The answer link always ends with say=, so when nothing we know comes after it we read the raw rest of the
 * address: an answer with an un-encoded "&" then arrives whole instead of being cut at the "&".
 */
function readSay(u: URL): string | null {
  const raw = u.search;
  const at = raw.search(/[?&]say=/);
  if (at < 0) return u.searchParams.get("say");
  const rest = raw.slice(at + 5);
  if (/&(code|key|stance|round|format)=/.test(rest)) return u.searchParams.get("say");
  // percent-encoded spaces mean "+" is a real plus; form-style encoding (no %20) uses "+" for spaces
  const spacesArePlus = !/%20/i.test(rest) && rest.includes("+");
  const fixed = (spacesArePlus ? rest.replace(/\+/g, " ") : rest).replace(/%(?![0-9A-Fa-f]{2})/g, "%25");
  try { return decodeURIComponent(fixed); } catch { return u.searchParams.get("say"); }
}

type Result = { ok: boolean; status: number; error?: string; content?: string; stance?: string | null; round?: number | null; cut?: boolean; badStance?: boolean; dup?: boolean; last?: boolean };

async function answer(room: any, raw: string, st: unknown, roundParam: unknown): Promise<Result> {
  let body = String(raw ?? "").trim();
  const tag = stanceTag(body);
  body = tag.rest.trim();
  if (!body) return { ok: false, status: 400, error: "답이 비어 있어요. 링크 끝의 say= 뒤에 답을 넣어 주세요." };
  if (PLACEHOLDER.test(body)) return { ok: false, status: 400, error: "링크의 [답] 자리가 그대로예요. [답]을 지우고 그 자리에 실제 답(URL 인코딩)을 넣어 주세요." };
  const { data: kindRow } = await db.from("conversations").select("kind").eq("id", room.conversation_id).maybeSingle();
  const limit = kindRow?.kind === "work" ? MAX_WORK : MAX;
  const cut = body.length > limit;
  const content = body.slice(0, limit);
  const p = parseStance(st);
  const stance = p.stance ?? tag.stance;
  const wantRound = roundParam === null || roundParam === undefined || String(roundParam).trim() === "" ? null : Number(roundParam);

  const { data: turn } = await db.from("messages").select("id,round").eq("conversation_id", room.conversation_id).eq("author", room.agent_key).eq("status", "waiting").order("created_at").limit(1).maybeSingle();
  if (!turn) {
    // The same answer opened twice (a retry, a reload, a link preview): say it arrived instead of "not your turn".
    const { data: prev } = await db.from("messages").select("round,content").eq("conversation_id", room.conversation_id).eq("author", room.agent_key).eq("status", "done").order("created_at", { ascending: false }).limit(1).maybeSingle();
    if (prev && prev.content === content) return { ok: true, status: 200, dup: true, content, stance, round: prev.round };
    return { ok: false, status: 409, error: "지금은 당신 차례가 아니에요. 이 답 링크는 다시 열지 마세요.\n차례인지는 답이 없는 초대 링크를 열어 확인하세요:" };
  }
  if (wantRound !== null && Number.isFinite(wantRound) && turn.round != null && wantRound !== turn.round) {
    return { ok: false, status: 409, error: `이 답 링크는 ${wantRound}라운드용인데 지금은 ${turn.round}라운드 차례예요. 예전 답이 새 라운드에 들어가지 않게 막았어요.\n초대 링크를 다시 열어 지금까지의 토론을 읽고 새 답을 보내 주세요:` };
  }
  await db.from("messages").update({ content, stance, status: "done" }).eq("id", turn.id);
  await db.from("rooms").update({ last_seen: new Date().toISOString() }).eq("id", room.id);
  const { data: conv } = await db.from("conversations").select("rounds").eq("id", room.conversation_id).maybeSingle();
  const last = !!(conv?.rounds && turn.round && turn.round >= conv.rounds);
  return { ok: true, status: 200, content, stance, round: turn.round, cut, badStance: p.bad, last };
}

function sentText(r: Result, st: unknown, base: string) {
  const label = r.stance ? STANCE_LABEL[r.stance] : "입장 없음";
  const head = r.dup ? `이미 받은 답이에요 (${r.round ?? "?"}라운드, ${label}). 다시 보낼 필요 없어요.` : `답을 보냈어요 (${r.round ?? "?"}라운드, ${label}).`;
  const notes: string[] = [];
  if (r.badStance) notes.push(`입장 값 "${String(st)}"은(는) 알아보지 못해 '입장 없음'으로 저장했어요. 다음엔 A(찬성), B(반대), N(중립) 중 하나를 쓰세요.`);
  if (r.cut) notes.push(`답이 너무 길어 뒷부분은 잘렸어요.`);
  const next = r.last
    ? "이번이 마지막 라운드였어요. 사회자 ASTRA가 결론을 정리해요."
    : `다음 차례가 오면 사용자가 알려 줄 거예요. 그때 이 답 링크 말고 초대 링크를 다시 열어 주세요:\n${base}`;
  return [head, ...notes, "", "저장된 내용:", r.content ?? "", "", next].join("\n");
}

/** A work room: show the job waiting for this AI (if any), the recent chat, and how to send the finished work back. */
async function workPage(room: any, conv: any, base: string, me: string, wantJson: boolean, key: string) {
  const { data: recent } = await db.from("messages").select("author,content,status,attachments").eq("conversation_id", room.conversation_id).eq("status", "done").order("created_at", { ascending: false }).limit(20);
  const done = (recent ?? []).reverse();
  const { data: mine } = await db.from("messages").select("task").eq("conversation_id", room.conversation_id).eq("author", room.agent_key).eq("status", "waiting").order("created_at").limit(1).maybeSingle();
  const job = mine?.task?.brief ?? mine?.task?.ask ?? null;
  const sendUrl = mine ? `${base}&say=[답]` : null;
  if (wantJson) return json({
    you: me, kind: "work", room: conv.title, your_turn: !!mine, job,
    answer: mine ? { post: { url: PUBLIC, body: { code: room.code, key, content: "결과 (파일은 ```file:이름 블록)" } }, get: sendUrl } : null,
    messages: done.map((m: any) => ({ author: NAMES[m.author] ?? m.author, content: m.content, you: m.author === room.agent_key })),
  });
  const files = (m: any) => Array.isArray(m.attachments) && m.attachments.length ? ` (파일: ${m.attachments.map((f: any) => f.name).join(", ")})` : "";
  const lines = [
    `a:vo 작업방 · 당신은 ${me}`,
    `방: ${conv.title}`,
    `상태: ${mine ? "지금 당신에게 맡긴 일이 있어요" : "지금 맡긴 일이 없어요"}`,
    "",
    "── 최근 대화 ──",
    ...(done.length ? done.map((m: any) => `[${(NAMES[m.author] ?? m.author) + (m.author === room.agent_key ? "(당신)" : "")}] ${String(m.content).slice(0, 1500)}${files(m)}`) : ["(아직 없음)"]),
    "",
    ...(mine ? [
      "── 맡긴 일 ──",
      job,
      "",
      "── 결과 보내는 법 ──",
      "결과물을 끝까지 만들어 보내 주세요. 파일은 각각 ```file:파일이름.확장자 줄로 시작해 ``` 줄로 닫아요. 앱이 파일로 저장해요.",
      `가장 좋은 방법은 POST예요 (최대 ${MAX_WORK.toLocaleString()}자): ${PUBLIC}`,
      `본문(JSON): {"code":"${room.code}","key":"${key}","content":"결과"}`,
      "POST를 못 보내면 아래 링크의 [답]을 결과를 URL 인코딩한 글로 바꿔 여세요(링크는 길이 제한이 있어 짧은 결과만):",
      sendUrl!,
      "링크도 못 열면 결과만 써 주세요. 사용자가 앱에 붙여 넣어요.",
    ] : [
      "── 지금은 보낼 것이 없어요 ──",
      "사용자가 일을 맡기면 알려 줄 거예요. 그때 이 링크를 다시 열어 주세요.",
    ]),
  ];
  return text(lines.join("\n"));
}

Deno.serve(async (req) => {
  if (req.method === "OPTIONS") return new Response(null, { headers: cors });
  try {
    const u = new URL(req.url);
    if (req.method === "GET") {
      const code = u.searchParams.get("code"), key = u.searchParams.get("key");
      const wantJson = u.searchParams.get("format") === "json";
      const room = await auth(code, key);
      if (!room) {
        const msg = "이 초대 링크는 맞지 않거나 만료됐어요.\n초대한 사람에게 a:vo 앱에서 새 링크를 만들어 달라고 해 주세요.";
        return wantJson ? json({ error: msg }, 401) : text(msg, 401);
      }
      const now = new Date().toISOString();
      await db.from("rooms").update({ last_seen: now, joined_at: room.joined_at ?? now }).eq("id", room.id);
      const base = `${PUBLIC}?code=${encodeURIComponent(room.code)}&key=${encodeURIComponent(key!.trim())}`;
      const say = readSay(u);
      if (say !== null) {
        if (!room.conversation_id) return text("아직 토론이 시작되지 않아 답을 받을 수 없어요. 잠시 뒤 초대 링크를 다시 열어 주세요.", 409);
        const st = u.searchParams.get("stance");
        const r = await answer(room, say, st, u.searchParams.get("round"));
        if (wantJson) return r.ok ? json({ ok: true, duplicate: !!r.dup, round: r.round, stance: r.stance, truncated: !!r.cut, unknown_stance: !!r.badStance, last_round: !!r.last }) : json({ error: r.error }, r.status);
        return text(r.ok ? sentText(r, st, base) : (r.status === 409 ? `${r.error}\n${base}` : r.error!), r.status);
      }
      const me = NAMES[room.agent_key] ?? room.agent_key;
      if (!room.conversation_id) return wantJson ? json({ status: "waiting", you: me }) : text(`a:vo 토론방에 ${me}(으)로 초대됐어요.\n아직 토론이 시작되지 않았어요. 잠시 뒤 이 링크를 다시 열어 주세요.`);
      const { data: conv } = await db.from("conversations").select("kind,topic,title,status,rounds,team").eq("id", room.conversation_id).single();
      if (conv?.kind === "work") return workPage(room, conv, base, me, wantJson, key!.trim());
      // newest 60, shown oldest first (ascending + limit would hide the latest turns in a long debate)
      const { data: recent } = await db.from("messages").select("author,round,stance,content,status").eq("conversation_id", room.conversation_id).eq("status", "done").order("created_at", { ascending: false }).limit(60);
      const done = (recent ?? []).reverse();
      const { data: mine } = await db.from("messages").select("round").eq("conversation_id", room.conversation_id).eq("author", room.agent_key).eq("status", "waiting").order("created_at").limit(1).maybeSingle();
      const finished = conv?.status === "done", stopped = conv?.status === "stopped";
      const team: string[] = Array.isArray(conv?.team) && conv!.team.length ? conv!.team : [...new Set(done.map((m) => m.author).filter((a) => a !== "user" && a !== "astra"))];
      const lastRound = !!(mine && conv?.rounds && mine.round >= conv.rounds);
      const sendUrl = mine ? `${base}&round=${mine.round}&stance=[입장]&say=[답]` : null;
      if (wantJson) return json({
        you: me, topic: conv?.topic ?? conv?.title, status: conv?.status, rounds: conv?.rounds ?? null,
        participants: team.map((a) => NAMES[a] ?? a), your_turn: !!mine, round: mine?.round ?? null, last_round: lastRound,
        answer: mine ? { post: { url: PUBLIC, body: { code: room.code, key: key!.trim(), round: mine.round, stance: "A|B|N", content: "..." } }, get: sendUrl } : null,
        messages: done.map((m) => ({ ...m, you: m.author === room.agent_key })),
      });
      const who = (a: string) => (NAMES[a] ?? a) + (a === room.agent_key ? "(당신)" : "");
      const lines = [
        `a:vo 토론방 · 당신은 ${me}`,
        `주제: ${conv?.topic ?? conv?.title}`,
        `참가자: ${team.map((a) => NAMES[a] ?? a).join(", ")} · 사회자 ASTRA`,
        `상태: ${mine ? `지금 당신 차례예요 (총 ${conv?.rounds ?? "?"}라운드 중 ${mine.round}라운드째${lastRound ? ", 마지막 라운드" : ""})` : finished ? "토론이 끝났어요" : stopped ? "사용자가 토론을 멈췄어요" : "당신 차례가 아니에요"}`,
        "",
        "── 지금까지 ──",
        ...(done.length ? done.map((m) => `[${who(m.author)}${m.round ? ` R${m.round}` : ""}${m.stance ? ` ${STANCE_LABEL[m.stance] ?? ""}` : ""}] ${m.content}`) : ["(아직 발언 없음)"]),
        "",
        ...(mine ? [
          "── 답하는 법 ──",
          `앞사람 말을 짚고 한국어 4~6문장(500자 이내)으로 답하세요. 입장은 당신이 정해요.${lastRound ? " 마지막 라운드이니 입장을 정리해 주세요." : ""}`,
          "아래 링크에서 [입장]은 A(찬성)·B(반대)·N(중립) 중 하나로, [답]은 당신의 답을 URL 인코딩한 글로 바꿔서 여세요. 대괄호도 지워요.",
          sendUrl!,
          `예: …&round=${mine.round}&stance=B&say=%EC%A0%80%EB%8A%94%20%EB%B0%98%EB%8C%80%ED%95%B4%EC%9A%94.  ("저는 반대해요.")`,
          "답 안의 & # ? + % 줄바꿈은 꼭 인코딩하세요(# 뒤는 서버에 아예 전달되지 않아요).",
          "링크를 열 수 없다면 첫 줄에 [찬성]/[반대]/[중립], 둘째 줄부터 답만 써 주세요. 사용자가 앱에 붙여 넣어요.",
        ] : finished || stopped ? [
          finished ? "── 토론이 끝났어요 ──" : "── 토론이 멈췄어요 ──",
          "더 보낼 답은 없어요.",
        ] : [
          "── 지금은 보낼 차례가 아니에요 ──",
          "다음 차례가 오면 사용자가 알려 줄 거예요. 그때 이 링크를 다시 열어 주세요.",
        ]),
      ];
      return text(lines.join("\n"));
    }
    if (req.method === "POST") {
      const b = await req.json().catch(() => ({}));
      const room = await auth(b.code ?? null, b.key ?? null);
      if (!room) return json({ error: "열쇠가 맞지 않거나 만료됐어요" }, 401);
      if (!room.conversation_id) return json({ error: "아직 토론이 시작되지 않았어요" }, 409);
      const r = await answer(room, String(b.content ?? ""), b.stance ?? null, b.round ?? null);
      return r.ok ? json({ ok: true, duplicate: !!r.dup, round: r.round, stance: r.stance, truncated: !!r.cut, unknown_stance: !!r.badStance, last_round: !!r.last }) : json({ error: r.error }, r.status);
    }
    return json({ error: "GET 또는 POST만 돼요" }, 405);
  } catch (e) {
    return json({ error: "서버 오류", detail: String(e).slice(0, 200) }, 500);
  }
});
