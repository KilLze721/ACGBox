-- 先执行 20261213_search_rebuild.sql。各目标安装后分别做一次基准重建，脚本可重复执行。
BEGIN;

-- 在重建开始时登记目标，交换完成后才允许消费，避免切换到启用之间丢失写入。
CREATE TABLE IF NOT EXISTS public.search_sync_target (
    target text PRIMARY KEY,
    baseline_task text NOT NULL,
    ready boolean NOT NULL DEFAULT false
);

CREATE TABLE IF NOT EXISTS public.search_sync_queue (
    target text NOT NULL REFERENCES public.search_sync_target(target) ON DELETE CASCADE,
    work_type text NOT NULL CHECK (work_type IN ('anime','book')),
    work_id bigint NOT NULL,
    revision bigint NOT NULL DEFAULT 1,
    attempts integer NOT NULL DEFAULT 0,
    retry_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    PRIMARY KEY (target, work_type, work_id)
);
CREATE INDEX IF NOT EXISTS search_sync_due ON public.search_sync_queue(target, retry_at, work_type, work_id);

CREATE OR REPLACE FUNCTION public.search_sync_baseline() RETURNS trigger
LANGUAGE plpgsql SET search_path = pg_catalog AS $$
DECLARE
    state jsonb := NEW.progress::jsonb;
BEGIN
    IF state->>'status' = 'RUNNING' AND state->>'stage' = '准备临时索引' THEN
        INSERT INTO public.search_sync_target(target, baseline_task)
        VALUES (NEW.target, state->>'taskId')
        ON CONFLICT (target) DO UPDATE SET baseline_task = EXCLUDED.baseline_task;
    ELSIF state->>'status' = 'SUCCEEDED' THEN
        UPDATE public.search_sync_target SET ready = true
        WHERE target = NEW.target AND baseline_task = state->>'taskId';
    END IF;
    RETURN NEW;
END;
$$;
CREATE OR REPLACE TRIGGER search_sync_baseline_changed AFTER INSERT OR UPDATE ON public.search_rebuild_state
FOR EACH ROW EXECUTE FUNCTION public.search_sync_baseline();

-- 同一事务内按语句归并影响范围。关系移交时同时纳入 OLD 和 NEW，删除关系不依赖事后反查。
CREATE OR REPLACE FUNCTION public.search_sync_changed() RETURNS trigger
LANGUAGE plpgsql SET search_path = pg_catalog AS $$
DECLARE
    projection text;
    affected text;
BEGIN
    IF NOT EXISTS (SELECT FROM public.search_sync_target) THEN
        RETURN NULL;
    END IF;
    -- 表名来自下方固定触发器，行值只从过渡表读取，不拼接业务数据。
    projection := CASE TG_TABLE_NAME
        WHEN 'anime' THEN 'SELECT ''anime'' AS kind, id AS wid FROM %I'
        WHEN 'book' THEN 'SELECT ''book'' AS kind, id AS wid FROM %I'
        WHEN 'series_item' THEN 'SELECT work_type AS kind, work_id AS wid FROM %I'
        WHEN 'series' THEN 'SELECT r.work_type AS kind, r.work_id AS wid FROM %I d JOIN public.series_item r ON r.series_id = d.id'
        WHEN 'person' THEN 'SELECT lower(r.target_type) AS kind, r.target_id AS wid FROM %I d JOIN public.person_relation r ON r.person_id = d.id'
        WHEN 'company' THEN 'SELECT lower(r.target_type) AS kind, r.target_id AS wid FROM %I d JOIN public.company_relation r ON r.company_id = d.id'
        WHEN 'tag' THEN 'SELECT lower(r.target_type) AS kind, r.target_id AS wid FROM %I d JOIN public.tag_relation r ON r.tag_id = d.id'
        WHEN 'broadcast_type' THEN 'SELECT ''anime'' AS kind, w.id AS wid FROM %I d JOIN public.anime w ON w.broadcast_type_id = d.id'
        WHEN 'book_type' THEN 'SELECT ''book'' AS kind, w.id AS wid FROM %I d JOIN public.book w ON w.book_type_id = d.id'
        ELSE 'SELECT lower(target_type) AS kind, target_id AS wid FROM %I'
    END;
    affected := CASE TG_OP
        WHEN 'INSERT' THEN format(projection, 'new_rows')
        WHEN 'DELETE' THEN format(projection, 'old_rows')
        ELSE format(projection, 'old_rows') || ' UNION ALL ' || format(projection, 'new_rows')
    END;
    EXECUTE format($query$
        INSERT INTO public.search_sync_queue AS q(target, work_type, work_id)
        SELECT DISTINCT t.target, a.kind, a.wid
        FROM public.search_sync_target t CROSS JOIN (%s) a
        WHERE a.kind IN ('anime','book')
        ORDER BY 1,2,3
        ON CONFLICT (target, work_type, work_id) DO UPDATE
        SET revision = q.revision + 1, attempts = 0, retry_at = clock_timestamp()
    $query$, affected);
    RETURN NULL;
END;
$$;

-- 覆盖管理端单条保存和 Excel 批量写入，不监听个人评分、收藏或评论。
DO $$
DECLARE
    source text;
BEGIN
    FOREACH source IN ARRAY ARRAY['anime','book','work_visibility','alias','series_item','person_relation',
        'company_relation','tag_relation','series','person','company','tag','broadcast_type','book_type']
    LOOP
        EXECUTE format('CREATE OR REPLACE TRIGGER search_sync_insert AFTER INSERT ON public.%I
            REFERENCING NEW TABLE AS new_rows FOR EACH STATEMENT EXECUTE FUNCTION public.search_sync_changed()', source);
        EXECUTE format('CREATE OR REPLACE TRIGGER search_sync_update AFTER UPDATE ON public.%I
            REFERENCING OLD TABLE AS old_rows NEW TABLE AS new_rows FOR EACH STATEMENT EXECUTE FUNCTION public.search_sync_changed()', source);
        EXECUTE format('CREATE OR REPLACE TRIGGER search_sync_delete AFTER DELETE ON public.%I
            REFERENCING OLD TABLE AS old_rows FOR EACH STATEMENT EXECUTE FUNCTION public.search_sync_changed()', source);
    END LOOP;
END;
$$;
COMMIT;
