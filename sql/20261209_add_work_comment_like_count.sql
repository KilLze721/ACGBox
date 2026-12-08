-- 作品评论点赞总数增量脚本，在已建立 public.work_comment 的目标 PostgreSQL 数据库中执行。
-- 只新增点赞总数列和非负约束，不建立点赞关系表；已有评论从 0 开始。
-- 可重复执行：列已存在时不会清空或重置历史计数。

BEGIN;

ALTER TABLE public.work_comment
    ADD COLUMN IF NOT EXISTS like_count integer NOT NULL DEFAULT 0;

ALTER TABLE public.work_comment
    DROP CONSTRAINT IF EXISTS ck_work_comment_like_count;

ALTER TABLE public.work_comment
    ADD CONSTRAINT ck_work_comment_like_count CHECK (like_count >= 0);

COMMENT ON COLUMN public.work_comment.like_count IS
    '点赞总数：PostgreSQL 保存，Redis 集合只记录当前点赞账号；只增删实际变化的成员';

COMMIT;
