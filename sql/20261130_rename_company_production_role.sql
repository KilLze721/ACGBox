-- 将公司关联中职责恰好为“制作”的记录统一改为“动画制作”。
-- 覆盖所有作品类型，执行结果返回本次实际更新的记录数。

BEGIN;

WITH updated AS (
    UPDATE public.company_relation
    SET role = '动画制作'
    WHERE role = '制作'
    RETURNING 1
)
SELECT count(*) AS updated_count
FROM updated;

COMMIT;
