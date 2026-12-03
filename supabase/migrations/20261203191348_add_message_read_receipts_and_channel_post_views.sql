-- Durable read receipts for messages and unique per-viewer channel post views.
CREATE TABLE IF NOT EXISTS public.message_reads (
  message_id uuid NOT NULL REFERENCES public.messages(id) ON DELETE CASCADE,
  user_id uuid NOT NULL REFERENCES auth.users(id) ON DELETE CASCADE,
  read_at timestamptz NOT NULL DEFAULT now(),
  PRIMARY KEY (message_id, user_id)
);

CREATE INDEX IF NOT EXISTS message_reads_user_id_idx
  ON public.message_reads (user_id, read_at DESC);

ALTER TABLE public.message_reads ENABLE ROW LEVEL SECURITY;
GRANT SELECT, INSERT ON public.message_reads TO authenticated;

DROP POLICY IF EXISTS "Readers and message senders can view read receipts" ON public.message_reads;
CREATE POLICY "Readers and message senders can view read receipts"
  ON public.message_reads FOR SELECT TO authenticated
  USING (
    user_id = (SELECT auth.uid())
    OR EXISTS (
      SELECT 1 FROM public.messages AS m
      WHERE m.id = message_id AND m.sender_id = (SELECT auth.uid())
    )
  );

DROP POLICY IF EXISTS "Members can mark incoming messages as read" ON public.message_reads;
CREATE POLICY "Members can mark incoming messages as read"
  ON public.message_reads FOR INSERT TO authenticated
  WITH CHECK (
    user_id = (SELECT auth.uid())
    AND EXISTS (
      SELECT 1 FROM public.messages AS m
      WHERE m.id = message_id
        AND m.sender_id IS DISTINCT FROM (SELECT auth.uid())
        AND private.is_conversation_member(m.conversation_id)
    )
  );

CREATE TABLE IF NOT EXISTS public.channel_post_views (
  message_id uuid NOT NULL REFERENCES public.messages(id) ON DELETE CASCADE,
  user_id uuid NOT NULL REFERENCES auth.users(id) ON DELETE CASCADE,
  viewed_at timestamptz NOT NULL DEFAULT now(),
  PRIMARY KEY (message_id, user_id)
);

ALTER TABLE public.channel_post_views ENABLE ROW LEVEL SECURITY;
GRANT INSERT ON public.channel_post_views TO authenticated;

DROP POLICY IF EXISTS "Members can record channel post views" ON public.channel_post_views;
CREATE POLICY "Members can record channel post views"
  ON public.channel_post_views FOR INSERT TO authenticated
  WITH CHECK (
    user_id = (SELECT auth.uid())
    AND EXISTS (
      SELECT 1
      FROM public.messages AS m
      JOIN public.conversations AS c ON c.id = m.conversation_id
      WHERE m.id = message_id
        AND c.type = 'channel'
        AND m.sender_id IS DISTINCT FROM (SELECT auth.uid())
        AND private.is_conversation_member(m.conversation_id)
    )
  );

CREATE OR REPLACE FUNCTION public.get_channel_post_view_counts(p_message_ids uuid[])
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
  LEFT JOIN public.channel_post_views AS v ON v.message_id = m.id
  WHERE m.id = ANY(COALESCE(p_message_ids, ARRAY[]::uuid[]))
    AND private.is_conversation_member(m.conversation_id)
  GROUP BY m.id;
$$;

REVOKE ALL ON FUNCTION public.get_channel_post_view_counts(uuid[]) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.get_channel_post_view_counts(uuid[]) TO authenticated;

DO $$
BEGIN
  IF NOT EXISTS (
    SELECT 1 FROM pg_publication_tables
    WHERE pubname = 'supabase_realtime'
      AND schemaname = 'public'
      AND tablename = 'message_reads'
  ) THEN
    ALTER PUBLICATION supabase_realtime ADD TABLE public.message_reads;
  END IF;
END
$$;
