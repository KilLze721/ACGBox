-- 在业务库执行一次。每条写语句只推进一次版本，不记录作品内容，也不执行日常同步。
BEGIN;
CREATE TABLE IF NOT EXISTS public.search_rebuild_state (
    target text PRIMARY KEY,
    progress text NOT NULL
);

-- 不缓存号段，确保不同会话的变动对重建端立即可见；事务回滚最多导致多核对一轮。
CREATE SEQUENCE IF NOT EXISTS public.search_catalog_revision CACHE 1;
CREATE OR REPLACE FUNCTION public.bump_search_catalog_revision() RETURNS trigger
LANGUAGE plpgsql SECURITY DEFINER SET search_path = pg_catalog AS $$
BEGIN
    PERFORM nextval('public.search_catalog_revision'::regclass);
    RETURN NULL;
END;
$$;

DO $$
DECLARE
    source text;
BEGIN
    FOREACH source IN ARRAY ARRAY['anime','book','broadcast_type','book_type','work_visibility',
        'alias','series','series_item','person','person_relation','company','company_relation','tag','tag_relation']
    LOOP
        EXECUTE format('CREATE OR REPLACE TRIGGER search_catalog_changed
            AFTER INSERT OR UPDATE OR DELETE OR TRUNCATE ON public.%I
            FOR EACH STATEMENT EXECUTE FUNCTION public.bump_search_catalog_revision()', source);
    END LOOP;
END;
$$;
COMMIT;
