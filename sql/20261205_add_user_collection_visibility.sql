-- 收藏可见性增量脚本，在已建立 public.user_profile 的 PostgreSQL 数据库中执行。
-- 现有和后续新建的用户资料默认仅本人可见；没有资料记录时由后端按同一规则处理。

BEGIN;

ALTER TABLE public.user_profile
    ADD COLUMN IF NOT EXISTS collection_public boolean NOT NULL DEFAULT false;

COMMENT ON COLUMN public.user_profile.collection_public IS '收藏列表是否公开：false 仅本人可见，true 所有人可见';

COMMIT;
