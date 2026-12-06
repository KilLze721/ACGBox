-- 用户收藏与评分增量脚本，在已建立 public.user_account 的目标 PostgreSQL 数据库中执行。
-- 本脚本只新增 public.user_collection，用于本人收藏状态和个人评分；
-- 收藏列表可见性仍由 public.user_profile.collection_public 控制，本脚本不修改该字段。
-- 作品类型和 ID 与公开站一致（ANIME、BOOK 与对应主表 ID），作品可见性由后端查询校验。
-- 作品 ID 与 anime.id、book.id 同为 integer；已执行旧版 bigint 脚本的库，
-- 请继续执行 sql/20261207_align_user_collection_target_id.sql 完成列类型升级。
-- 可重复执行：已存在的表、索引和注释不会被重建。

BEGIN;

CREATE TABLE IF NOT EXISTS public.user_collection (
    user_id bigint NOT NULL,
    target_type varchar(16) NOT NULL,
    target_id integer NOT NULL,
    status varchar(16) NOT NULL,
    rating smallint,
    created_at timestamp(6) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at timestamp(6) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT pk_user_collection PRIMARY KEY (user_id, target_type, target_id),
    CONSTRAINT fk_user_collection_user_account FOREIGN KEY (user_id)
        REFERENCES public.user_account (id) ON DELETE CASCADE,
    CONSTRAINT ck_user_collection_target_type CHECK (target_type IN ('ANIME', 'BOOK')),
    CONSTRAINT ck_user_collection_status CHECK (status IN ('WANT', 'DOING', 'DONE', 'ON_HOLD', 'DROPPED')),
    CONSTRAINT ck_user_collection_rating CHECK (rating IS NULL OR (rating >= 1 AND rating <= 10))
);

COMMENT ON TABLE public.user_collection IS '用户收藏与个人评分：每个账号对同一作品最多一条记录';
COMMENT ON COLUMN public.user_collection.user_id IS '账号 ID：关联 user_account.id，删除账号时同步删除收藏';
COMMENT ON COLUMN public.user_collection.target_type IS '作品类型：ANIME 或 BOOK，与公开站接口一致';
COMMENT ON COLUMN public.user_collection.target_id IS '作品 ID：对应 anime.id 或 book.id，动画与书籍相同 ID 互相独立';
COMMENT ON COLUMN public.user_collection.status IS '收藏状态：WANT、DOING、DONE、ON_HOLD、DROPPED';
COMMENT ON COLUMN public.user_collection.rating IS '个人评分：1 到 10 的整数，未评分为空；只用于统计社区评分';
COMMENT ON COLUMN public.user_collection.created_at IS '首次收藏时间';
COMMENT ON COLUMN public.user_collection.updated_at IS '状态或评分最后修改时间，由后端维护';

-- 社区评分聚合只扫描已有评分的公开作品记录。
CREATE INDEX IF NOT EXISTS idx_user_collection_target_rating
    ON public.user_collection (target_type, target_id)
    WHERE rating IS NOT NULL;

COMMIT;
