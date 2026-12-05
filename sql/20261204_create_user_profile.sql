-- 用户资料增量脚本，在已有 public.user_account 的目标 PostgreSQL 数据库中执行。
-- 现有账号无须初始化资料，首次保存时由后端创建对应记录。
-- 执行过旧版脚本的数据库可直接重跑，已有资料会保留。

BEGIN;

CREATE TABLE IF NOT EXISTS public.user_profile (
    user_id bigint NOT NULL,
    nickname varchar(20),
    avatar_url varchar(500),
    created_at timestamp(6) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at timestamp(6) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT pk_user_profile PRIMARY KEY (user_id),
    CONSTRAINT fk_user_profile_user_account FOREIGN KEY (user_id)
        REFERENCES public.user_account (id) ON DELETE CASCADE
);

ALTER TABLE public.user_profile ADD COLUMN IF NOT EXISTS bio varchar(160);

COMMENT ON TABLE public.user_profile IS '用户个人资料表：每个账号最多一条资料记录';
COMMENT ON COLUMN public.user_profile.user_id IS '账号 ID：关联 user_account.id，删除账号时同步删除资料';
COMMENT ON COLUMN public.user_profile.nickname IS '显示昵称：允许重名，为空时显示账号编号';
COMMENT ON COLUMN public.user_profile.avatar_url IS '头像图片 URL：为空时显示默认字母头像';
COMMENT ON COLUMN public.user_profile.bio IS '个人简介：最多 160 个字符的纯文本，可留空';
COMMENT ON COLUMN public.user_profile.created_at IS '资料首次保存时间';
COMMENT ON COLUMN public.user_profile.updated_at IS '资料最后修改时间，由后端在更新资料时维护';

COMMIT;
