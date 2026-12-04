-- The push Edge Function runs as service_role. Its table privileges here are only the minimal ones
-- (no select, insert, update or delete), so it couldn't read the job it was asked to notify about.
-- It needs to read jobs and members and to look up and clean up push tokens, and nothing else.
-- service_role skips row level security, so these are the whole of its access.

grant select on public.jobs, public.members to service_role;
grant select, delete on public.push_tokens to service_role;
