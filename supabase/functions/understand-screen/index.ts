// Supabase Edge Function stub: understand-screen
// Deploy with: supabase functions deploy understand-screen
// Requires server-side env vars: SUPABASE_URL, SUPABASE_ANON_KEY, LLM_API_KEY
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
    const visibleText = typeof body.visible_text === "string" ? body.visible_text.slice(0, 4000) : "";
    const appPackage = typeof body.app_package === "string" ? body.app_package.slice(0, 160) : "unknown";
    const screenshotBase64 = typeof body.screenshot_base64 === "string" ? body.screenshot_base64 : null;

    if (!visibleText && !screenshotBase64) {
      return new Response(JSON.stringify({ error: "visible_text or screenshot_base64 required" }), {
        status: 400,
        headers,
      });
    }

    // TODO: Forward multimodal payload (screenshotBase64 + visibleText) to your vision LLM
    // using server-side Deno.env.get("LLM_API_KEY").
    const summary = visibleText
      ? `Screen context from ${appPackage}: ${visibleText.slice(0, 180)}`
      : `Visual screenshot frame received from ${appPackage} (ready for vision LLM).`;

    return new Response(
      JSON.stringify({
        screen_summary: summary,
        app_package: appPackage,
        detected_sender: null,
        contains_sensitive_ui: false,
        suggested_intent: appPackage.includes("whatsapp") ? "reply_message" : "summarize_screen",
      }),
      { status: 200, headers },
    );
  } catch {
    return new Response(JSON.stringify({ error: "Invalid JSON payload" }), { status: 400, headers });
  }
});
