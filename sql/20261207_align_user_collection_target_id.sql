-- 用户收藏作品 ID 类型对齐脚本，面向已执行过旧版 20261206_create_user_collection.sql 的库。
-- 旧版把 target_id 建为 bigint；本脚本仅在 target_id 仍为 bigint 时转换为 integer，
-- 已在旧脚本上执行过本脚本或全新安装（target_id 已是 integer）的库不会重复改表。
-- 作品 ID 与 anime.id、book.id 同为 integer；user_id 保持 bigint。
-- 转换与事务同成败：旧值超出 integer 范围时语句报错并回滚整个脚本，原数据保持不变，
-- 不会截断数字或删除记录；需要先人工核查超范围记录后再执行。
-- 主键和依赖索引由 PostgreSQL 在列转换时自动重建，收藏和评分数据保留。
-- 本脚本使用 PostgreSQL 匿名代码块，需要 psql、Navicat 等支持 $$ 块的客户端执行。
-- 可重复执行：每次执行都会先检查当前列类型。

BEGIN;

DO $$
BEGIN
    IF EXISTS (
        SELECT 1
        FROM information_schema.columns
        WHERE table_schema = 'public'
          AND table_name = 'user_collection'
          AND column_name = 'target_id'
          AND data_type = 'bigint'
    ) THEN
        ALTER TABLE public.user_collection
            ALTER COLUMN target_id TYPE integer USING target_id::integer;
    END IF;
END
$$;

COMMIT;
