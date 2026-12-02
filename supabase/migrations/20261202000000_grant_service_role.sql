-- New tables are no longer exposed to the Data API automatically, and this project's
-- player_states was created without table grants for service_role. The Edge Functions
-- (bootstrap/sync) authenticate callers themselves and then use the service role to
-- read/write the table, so grant only the privileges they actually need.
-- RLS stays enabled with no policies: anon/authenticated cannot access the table.

grant select, insert, update on public.player_states to service_role;
