// Supabase Edge Function stub: route-intent
// Deploy with: supabase functions deploy route-intent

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
    const utterance = typeof body.utterance === "string" ? body.utterance.trim().slice(0, 1000) : "";
    if (!utterance) {
      return new Response(JSON.stringify({ error: "utterance is required" }), { status: 400, headers });
    }

    const lower = utterance.toLowerCase();
    let intent = "general_chat";
    let requiresConfirmation = false;
    let targetApp = "system";

    if (lower.includes("whatsapp") || lower.includes("reply") || lower.includes("message") || lower.includes("bhej")) {
      intent = "draft_whatsapp_reply";
      requiresConfirmation = true;
      targetApp = "com.whatsapp";
    } else if (lower.includes("youtube") || lower.includes("pause") || lower.includes("play")) {
      intent = "media_control";
      requiresConfirmation = true;
      targetApp = "com.google.android.youtube";
    } else if (lower.includes("remember") || lower.includes("note") || lower.includes("yaad")) {
      intent = "save_memory";
      requiresConfirmation = false;
    }

    return new Response(
      JSON.stringify({
        intent,
        target_app: targetApp,
        requires_confirmation: requiresConfirmation,
        confidence: 0.88,
      }),
      { status: 200, headers },
    );
  } catch {
    return new Response(JSON.stringify({ error: "Invalid JSON payload" }), { status: 400, headers });
  }
});
