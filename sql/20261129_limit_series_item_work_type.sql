-- 收紧现有系列关联类型，由用户在目标 PostgreSQL 数据库执行。
-- 如果仍存在其他类型，约束验证会失败并回滚整个事务，保留现有记录。

BEGIN;

ALTER TABLE public.series_item
    DROP CONSTRAINT series_item_work_type_check,
    ADD CONSTRAINT series_item_work_type_check CHECK (work_type IN ('anime', 'book'));

COMMENT ON COLUMN public.series_item.work_type IS '作品类型：anime 动画、book 书籍';
COMMENT ON TABLE public.series_item IS '系列作品条目表：用于记录系列下包含的动画和书籍';

COMMIT;
