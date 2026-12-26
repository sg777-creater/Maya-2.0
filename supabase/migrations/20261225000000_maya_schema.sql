-- Maya AI Assistant — Supabase Schema & Row Level Security (RLS)
-- Apply via Supabase CLI (`supabase db push`) or SQL Editor.
-- Never grant anonymous access to user tables; keep service_role strictly server-side.

create extension if not exists "pgcrypto";

-- 1. user_profiles
create table if not exists public.user_profiles (
  id uuid primary key references auth.users(id) on delete cascade,
  display_name text not null check (char_length(display_name) between 1 and 80),
  preferred_tone text not null default 'hinglish_warm'
    check (preferred_tone in ('hinglish_warm', 'casual_english', 'crisp_pro')),
  active_mode text not null default 'sidekick'
    check (active_mode in ('sidekick', 'focus', 'driving', 'chill')),
  wake_word_enabled boolean not null default true,
  updated_at timestamptz not null default now()
);

-- 2. automation_rules
create table if not exists public.automation_rules (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references auth.users(id) on delete cascade,
  app_package text not null check (char_length(app_package) between 3 and 160),
  trigger_keyword text not null check (char_length(trigger_keyword) between 1 and 120),
  auto_reply_enabled boolean not null default false,
  system_prompt text not null check (char_length(system_prompt) <= 2000),
  created_at timestamptz not null default now()
);

create index if not exists idx_automation_rules_user_pkg
  on public.automation_rules (user_id, app_package);

-- 3. action_logs
create table if not exists public.action_logs (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references auth.users(id) on delete cascade,
  screen_summary text not null check (char_length(screen_summary) <= 2000),
  proposed_action text not null check (char_length(proposed_action) <= 2000),
  approved_by_user boolean not null default false,
  status text not null default 'pending'
    check (status in ('pending', 'executed', 'dismissed', 'blocked_by_killswitch', 'failed')),
  created_at timestamptz not null default now()
);

create index if not exists idx_action_logs_user_created
  on public.action_logs (user_id, created_at desc);

-- 4. memory_notes
create table if not exists public.memory_notes (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references auth.users(id) on delete cascade,
  category text not null check (category in ('people', 'prefs', 'style', 'routines', 'other')),
  content text not null check (char_length(content) between 1 and 1000),
  updated_at timestamptz not null default now()
);

create index if not exists idx_memory_notes_user_cat
  on public.memory_notes (user_id, category);

-- Auto-update updated_at trigger
create or replace function public.handle_updated_at()
returns trigger language plpgsql as $$
begin
  new.updated_at = now();
  return new;
end;
$$;

drop trigger if exists trg_user_profiles_updated_at on public.user_profiles;
create trigger trg_user_profiles_updated_at
  before update on public.user_profiles
  for each row execute function public.handle_updated_at();

drop trigger if exists trg_memory_notes_updated_at on public.memory_notes;
create trigger trg_memory_notes_updated_at
  before update on public.memory_notes
  for each row execute function public.handle_updated_at();

-- Enable Row Level Security (Zero-Trust Owner Isolation)
alter table public.user_profiles enable row level security;
alter table public.automation_rules enable row level security;
alter table public.action_logs enable row level security;
alter table public.memory_notes enable row level security;

-- Policies: user_profiles
create policy "profiles_select_own" on public.user_profiles
  for select using (auth.uid() = id);
create policy "profiles_insert_own" on public.user_profiles
  for insert with check (auth.uid() = id);
create policy "profiles_update_own" on public.user_profiles
  for update using (auth.uid() = id) with check (auth.uid() = id);
create policy "profiles_delete_own" on public.user_profiles
  for delete using (auth.uid() = id);

-- Policies: automation_rules
create policy "rules_select_own" on public.automation_rules
  for select using (auth.uid() = user_id);
create policy "rules_insert_own" on public.automation_rules
  for insert with check (auth.uid() = user_id);
create policy "rules_update_own" on public.automation_rules
  for update using (auth.uid() = user_id) with check (auth.uid() = user_id);
create policy "rules_delete_own" on public.automation_rules
  for delete using (auth.uid() = user_id);

-- Policies: action_logs
create policy "logs_select_own" on public.action_logs
  for select using (auth.uid() = user_id);
create policy "logs_insert_own" on public.action_logs
  for insert with check (auth.uid() = user_id);
create policy "logs_update_own" on public.action_logs
  for update using (auth.uid() = user_id) with check (auth.uid() = user_id);
create policy "logs_delete_own" on public.action_logs
  for delete using (auth.uid() = user_id);

-- Policies: memory_notes
create policy "notes_select_own" on public.memory_notes
  for select using (auth.uid() = user_id);
create policy "notes_insert_own" on public.memory_notes
  for insert with check (auth.uid() = user_id);
create policy "notes_update_own" on public.memory_notes
  for update using (auth.uid() = user_id) with check (auth.uid() = user_id);
create policy "notes_delete_own" on public.memory_notes
  for delete using (auth.uid() = user_id);
