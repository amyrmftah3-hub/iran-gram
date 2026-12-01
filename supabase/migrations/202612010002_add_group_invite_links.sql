alter table public.conversations add column if not exists invite_token text;
create unique index if not exists conversations_invite_token_unique
  on public.conversations(invite_token) where invite_token is not null;

create or replace function public.get_conversation_invite_token(p_conversation_id uuid)
returns text
language plpgsql
security definer
set search_path = public, pg_temp
as $$
declare
  v_token text;
begin
  if auth.uid() is null then raise exception 'Authentication required'; end if;
  if not exists (
    select 1 from public.conversation_members m
    where m.conversation_id = p_conversation_id
      and m.user_id = auth.uid()
      and m.role in ('owner','admin')
  ) then raise exception 'Only group owners and admins can create invite links'; end if;

  select invite_token into v_token
  from public.conversations where id = p_conversation_id for update;
  if not found then raise exception 'Conversation not found'; end if;

  if v_token is null then
    v_token := encode(gen_random_bytes(18), 'hex');
    update public.conversations set invite_token = v_token where id = p_conversation_id;
  end if;
  return v_token;
end;
$$;

create or replace function public.join_conversation_by_invite_token(p_token text)
returns uuid
language plpgsql
security definer
set search_path = public, pg_temp
as $$
declare
  v_conversation_id uuid;
begin
  if auth.uid() is null then raise exception 'Authentication required'; end if;
  if p_token is null or length(p_token) < 24 or length(p_token) > 80 then
    raise exception 'Invalid invite link';
  end if;
  select id into v_conversation_id
  from public.conversations
  where invite_token = p_token
    and type in ('group','channel')
  limit 1;
  if v_conversation_id is null then raise exception 'Invite link not found or expired'; end if;
  insert into public.conversation_members(conversation_id,user_id,role)
  values(v_conversation_id,auth.uid(),'member')
  on conflict (conversation_id,user_id) do nothing;
  return v_conversation_id;
end;
$$;

revoke all on function public.get_conversation_invite_token(uuid) from public, anon;
grant execute on function public.get_conversation_invite_token(uuid) to authenticated;
revoke all on function public.join_conversation_by_invite_token(text) from public, anon;
grant execute on function public.join_conversation_by_invite_token(text) to authenticated;
