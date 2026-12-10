-- 公司职责归一化脚本，在已建立 public.company_relation 的目标 PostgreSQL 数据库中执行。
-- 将所有公司关联中职责为“制作”的记录统一改为“动画制作”，不区分作品类型。
-- 可重复执行：第二次执行时已不存在职责为“制作”的记录，不会产生额外变更。

BEGIN;

UPDATE public.company_relation
SET role = '动画制作'
WHERE role = '制作';

COMMIT;
