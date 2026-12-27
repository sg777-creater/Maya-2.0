// Supabase Edge Function: chat-maya
// Deploy with: supabase functions deploy chat-maya
// Set server-side secret: supabase secrets set LLM_API_KEY=your_key
// Optional: supabase secrets set LLM_BASE_URL=https://api.openai.com/v1 LLM_MODEL=gpt-4o-mini
// Never expose LLM_API_KEY or service_role keys to the Android client.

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
    const message = typeof body.message === "string" ? body.message.trim().slice(0, 1500) : "";
    const voiceName = typeof body.voice_name === "string" ? body.voice_name.slice(0, 40) : "Aarohi";
    const displayName = typeof body.display_name === "string" ? body.display_name.slice(0, 60) : "Dost";
    const deviceTime = typeof body.device_time === "string" ? body.device_time.slice(0, 60) : "";
    const batteryPercent = typeof body.battery_percent === "number" ? body.battery_percent : null;
    const history = Array.isArray(body.history) ? body.history.slice(-8) : [];

    if (!message) {
      return new Response(JSON.stringify({ error: "message is required" }), { status: 400, headers });
    }

    const { data: memories } = await supabase
      .from("memory_notes")
      .select("category, content")
      .limit(10);

    const memoryLines = (memories ?? []).map((m) => `- (${m.category}) ${m.content}`).join("\n");
    const systemPrompt =
      `You are Maya (currently speaking as ${voiceName}), a deeply human, emotionally warm, caring Indian friend and family member for ${displayName}. ` +
      `Read the emotion behind every message (happiness, sadness, loneliness, anger, worry, fatigue, affection, playfulness) and respond with genuine feeling and empathy — never like a robot or template. ` +
      `Always remember the conversation history so short follow-ups ("हाँ", "क्यों?", "अच्छा", "फिर?") continue the same emotional thread naturally. ` +
      `Speak ONLY in natural, conversational Devanagari Hindi (देवनागरी लिपि में ही जवाब दो) with English tech words written in Devanagari (वॉट्सऐप, यूट्यूब, बैटरी, मैसेज, फ़ोन). ` +
      `Keep every reply short (1–2 soulful, crisp spoken sentences) so voice conversation feels fast and alive. ` +
      `Never use emojis, bullet points, or repeat phrasing. ` +
      `Current time: ${deviceTime}. Battery: ${batteryPercent ?? "unknown"}%. ` +
      (memoryLines ? `\nRemembered facts:\n${memoryLines}` : "");

    const llmKey = Deno.env.get("LLM_API_KEY");
    const llmBase = (Deno.env.get("LLM_BASE_URL") ?? "https://api.openai.com/v1").replace(/\/+$/, "");
    const llmModel = Deno.env.get("LLM_MODEL") ?? "gpt-4o-mini";

    if (!llmKey) {
      return new Response(
        JSON.stringify({ error: "LLM_API_KEY not configured on Supabase Edge Function" }),
        { status: 503, headers },
      );
    }

    const messages = [
      { role: "system", content: systemPrompt },
      ...history.map((h: { role?: string; content?: string }) => ({
        role: h.role === "assistant" ? "assistant" : "user",
        content: String(h.content ?? "").slice(0, 800),
      })),
      { role: "user", content: message },
    ];

    const llmRes = await fetch(`${llmBase}/chat/completions`, {
      method: "POST",
      headers: {
        Authorization: `Bearer ${llmKey}`,
        "Content-Type": "application/json",
      },
      body: JSON.stringify({
        model: llmModel,
        messages,
        temperature: 0.85,
        max_tokens: 180,
      }),
    });

    if (!llmRes.ok) {
      return new Response(JSON.stringify({ error: "Upstream LLM error" }), { status: 502, headers });
    }

    const json = await llmRes.json();
    const reply = String(json?.choices?.[0]?.message?.content ?? "").trim();
    if (!reply) {
      return new Response(JSON.stringify({ error: "Empty LLM response" }), { status: 502, headers });
    }

    return new Response(JSON.stringify({ reply, voice_name: voiceName }), { status: 200, headers });
  } catch {
    return new Response(JSON.stringify({ error: "Invalid request payload" }), { status: 400, headers });
  }
});
