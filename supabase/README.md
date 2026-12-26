# Maya — Supabase Setup & Deploy Guide

1. **Secrets in AI Studio** (never commit `.env` or `service_role` keys):
   - `SUPABASE_URL`: `https://<your-project-ref>.supabase.co`
   - `SUPABASE_PUBLISHABLE_KEY`: your Supabase publishable key

2. **Apply Database Schema + RLS Migration**:
   ```bash
   supabase link --project-ref <your-project-ref>
   supabase db push
   ```
   Creates `user_profiles`, `automation_rules`, `action_logs`, and `memory_notes` with strict owner-only Row Level Security (`auth.uid()`).

3. **Deploy JWT-Verified Edge Functions**:
   ```bash
   supabase functions deploy understand-screen
   supabase functions deploy route-intent
   supabase functions deploy draft-reply
   ```
   Set `LLM_API_KEY` (and optional comma-separated `ALLOWED_ORIGINS`) via `supabase secrets set` — never in the Android APK.

4. **Sign in from Maya → Setup tab**:
   Once signed in, Maya uses your in-memory JWT Bearer token to sync all 4 tables and call `understand-screen` / `draft-reply` Edge Functions automatically.
