// Supabase Edge Function stub: draft-reply
// Deploy with: supabase functions deploy draft-reply
// Uses user's saved memory_notes (via RLS-scoped JWT) to craft warm Hinglish/English replies.

import { createClient } from "https://esm.sh/@supabase/supabase-js@2";

const ALLOWED_ORIGINS = (Deno.env.get("ALLOWED_ORIGINS") ?? "").split(",").filter(Boolean);

function corsHeaders(origin: string | null): Record<string, string> {
  const matched = origin && ALLOWED_ORIGINS.includes(origin) ? origin : ALLOWED_ORIGINS[0] ?? "";
  return {
    ...(matched ? { "Access-Control-Allow-Origin": matched } : {}),
    "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type",
    "Content-Type": "application/json",
  };
}

Deno.serve(async (req: Request) => {
  const headers = corsHeaders(req.headers.get("origin"));
  if (req.method === "OPTIONS") return new Response("ok", { headers });
  if (req.method !== "POST") {
    return new Response(JSON.stringify({ error: "Method not allowed" }), { status: 405, headers });
  }

  const authHeader = req.headers.get("Authorization");
  if (!authHeader?.startsWith("Bearer ")) {
    return new Response(JSON.stringify({ error: "Missing bearer token" }), { status: 401, headers });
  }

  const supabase = createClient(
    Deno.env.get("SUPABASE_URL") ?? "",
    Deno.env.get("SUPABASE_ANON_KEY") ?? "",
    { global: { headers: { Authorization: authHeader } } },
  );
  const { data: userData, error: authError } = await supabase.auth.getUser();
  if (authError || !userData.user) {
    return new Response(JSON.stringify({ error: "Unauthorized" }), { status: 401, headers });
  }

  try {
    const body = await req.json();
    const incomingMessage = typeof body.incoming_message === "string"
      ? body.incoming_message.trim().slice(0, 1500)
      : "";
    const preferredTone = typeof body.preferred_tone === "string"
      ? body.preferred_tone
      : "hinglish_warm";

    const { data: memories } = await supabase
      .from("memory_notes")
      .select("category, content")
      .limit(8);

    // TODO: Pass memories + incomingMessage + preferredTone to your server-side LLM provider.
    const memoryCount = memories?.length ?? 0;
    const draft = preferredTone === "casual_english"
      ? `Hey! Saw your message ("${incomingMessage.slice(0, 60)}"). On it—will ping you back in a few mins!`
      : `Arre haan, dekh liya tera message! Thodi der mein detail mein batata hoon, chill kar.`;

    return new Response(
      JSON.stringify({
        draft_reply: draft,
        tone_used: preferredTone,
        memories_referenced: memoryCount,
      }),
      { status: 200, headers },
    );
  } catch {
    return new Response(JSON.stringify({ error: "Invalid JSON payload" }), { status: 400, headers });
  }
});
