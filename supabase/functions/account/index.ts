// a:vo account deletion. The caller's own token decides whose account is removed.
import "jsr:@supabase/functions-js/edge-runtime.d.ts";
import { createClient } from "npm:@supabase/supabase-js@2";

const admin = createClient(Deno.env.get("SUPABASE_URL")!, Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!, { auth: { persistSession: false } });
const json = (b: unknown, s = 200) => new Response(JSON.stringify(b), { status: s, headers: { "Content-Type": "application/json; charset=utf-8" } });

Deno.serve(async (req) => {
  if (req.method !== "POST") return json({ error: "POST only" }, 405);
  const token = (req.headers.get("Authorization") ?? "").replace(/^Bearer /, "");
  const { data: { user }, error } = await admin.auth.getUser(token);
  if (error || !user) return json({ error: "로그인이 필요해요" }, 401);
  const b = await req.json().catch(() => ({}));
  if (b.action !== "delete") return json({ error: "unknown action" }, 400);
  for (const t of ["messages", "usage_log", "rooms", "memories", "conversations", "agents", "projects"]) {
    const { error: e } = await admin.from(t).delete().eq("user_id", user.id);
    if (e) return json({ error: `${t} 삭제 실패`, detail: e.message }, 500);
  }
  await admin.from("profiles").delete().eq("id", user.id);
  const { error: de } = await admin.auth.admin.deleteUser(user.id);
  if (de) return json({ error: "계정 삭제 실패", detail: de.message }, 500);
  return json({ ok: true });
});
