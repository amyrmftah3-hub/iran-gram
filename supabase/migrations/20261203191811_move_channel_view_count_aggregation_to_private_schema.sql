-- Keep channel view identities private while exposing only aggregate counts through the public API.
CREATE OR REPLACE FUNCTION private.get_channel_post_view_counts(p_message_ids uuid[])
RETURNS TABLE(message_id uuid, view_count bigint)
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = pg_catalog, public, private, auth
AS $$
  SELECT m.id, count(v.user_id)::bigint
  FROM public.messages AS m
  JOIN public.conversations AS c
    ON c.id = m.conversation_id AND c.type = 'channel'
  LEFT JOIN public.channel_post_views AS v
    ON v.message_id = m.id
  WHERE m.id = ANY(COALESCE(p_message_ids, ARRAY[]::uuid[]))
    AND private.is_conversation_member(m.conversation_id)
  GROUP BY m.id;
$$;

REVOKE ALL ON FUNCTION private.get_channel_post_view_counts(uuid[]) FROM PUBLIC, anon;
GRANT USAGE ON SCHEMA private TO authenticated;
GRANT EXECUTE ON FUNCTION private.get_channel_post_view_counts(uuid[]) TO authenticated;

CREATE OR REPLACE FUNCTION public.get_channel_post_view_counts(p_message_ids uuid[])
RETURNS TABLE(message_id uuid, view_count bigint)
LANGUAGE sql
STABLE
SECURITY INVOKER
SET search_path = pg_catalog, public, private, auth
AS $$
  SELECT * FROM private.get_channel_post_view_counts(p_message_ids);
$$;

REVOKE ALL ON FUNCTION public.get_channel_post_view_counts(uuid[]) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.get_channel_post_view_counts(uuid[]) TO authenticated;
