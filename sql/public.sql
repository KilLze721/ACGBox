/*
 Navicat Premium Dump SQL

 Source Server         : 服务器PgSQL
 Source Server Type    : PostgreSQL
 Source Server Version : 160003 (160003)
 Source Host           : 192.144.149.163:35432
 Source Catalog        : acgbox
 Source Schema         : public

 Target Server Type    : PostgreSQL
 Target Server Version : 160003 (160003)
 File Encoding         : 65001

 Date: 08/12/2026 21:06:32
*/


-- ----------------------------
-- Sequence structure for adaptation_type_id_seq
-- ----------------------------
DROP SEQUENCE IF EXISTS "public"."adaptation_type_id_seq";
CREATE SEQUENCE "public"."adaptation_type_id_seq" 
INCREMENT 1
MINVALUE  1
MAXVALUE 2147483647
START 1
CACHE 1;

-- ----------------------------
-- Sequence structure for alias_id_seq
-- ----------------------------
DROP SEQUENCE IF EXISTS "public"."alias_id_seq";
CREATE SEQUENCE "public"."alias_id_seq" 
INCREMENT 1
MINVALUE  1
MAXVALUE 2147483647
START 1
CACHE 1;

-- ----------------------------
-- Sequence structure for anime_id_seq
-- ----------------------------
DROP SEQUENCE IF EXISTS "public"."anime_id_seq";
CREATE SEQUENCE "public"."anime_id_seq" 
INCREMENT 1
MINVALUE  1
MAXVALUE 2147483647
START 1
CACHE 1;

-- ----------------------------
-- Sequence structure for book_id_seq
-- ----------------------------
DROP SEQUENCE IF EXISTS "public"."book_id_seq";
CREATE SEQUENCE "public"."book_id_seq" 
INCREMENT 1
MINVALUE  1
MAXVALUE 2147483647
START 1
CACHE 1;

-- ----------------------------
-- Sequence structure for book_type_id_seq
-- ----------------------------
DROP SEQUENCE IF EXISTS "public"."book_type_id_seq";
CREATE SEQUENCE "public"."book_type_id_seq" 
INCREMENT 1
MINVALUE  1
MAXVALUE 2147483647
START 1
CACHE 1;

-- ----------------------------
-- Sequence structure for broadcast_type_id_seq
-- ----------------------------
DROP SEQUENCE IF EXISTS "public"."broadcast_type_id_seq";
CREATE SEQUENCE "public"."broadcast_type_id_seq" 
INCREMENT 1
MINVALUE  1
MAXVALUE 2147483647
START 1
CACHE 1;

-- ----------------------------
-- Sequence structure for company_id_seq
-- ----------------------------
DROP SEQUENCE IF EXISTS "public"."company_id_seq";
CREATE SEQUENCE "public"."company_id_seq" 
INCREMENT 1
MINVALUE  1
MAXVALUE 2147483647
START 1
CACHE 1;

-- ----------------------------
-- Sequence structure for company_relation_id_seq
-- ----------------------------
DROP SEQUENCE IF EXISTS "public"."company_relation_id_seq";
CREATE SEQUENCE "public"."company_relation_id_seq" 
INCREMENT 1
MINVALUE  1
MAXVALUE 2147483647
START 1
CACHE 1;

-- ----------------------------
-- Sequence structure for external_link_id_seq
-- ----------------------------
DROP SEQUENCE IF EXISTS "public"."external_link_id_seq";
CREATE SEQUENCE "public"."external_link_id_seq" 
INCREMENT 1
MINVALUE  1
MAXVALUE 2147483647
START 1
CACHE 1;

-- ----------------------------
-- Sequence structure for person_id_seq
-- ----------------------------
DROP SEQUENCE IF EXISTS "public"."person_id_seq";
CREATE SEQUENCE "public"."person_id_seq" 
INCREMENT 1
MINVALUE  1
MAXVALUE 2147483647
START 1
CACHE 1;

-- ----------------------------
-- Sequence structure for person_relation_id_seq
-- ----------------------------
DROP SEQUENCE IF EXISTS "public"."person_relation_id_seq";
CREATE SEQUENCE "public"."person_relation_id_seq" 
INCREMENT 1
MINVALUE  1
MAXVALUE 2147483647
START 1
CACHE 1;

-- ----------------------------
-- Sequence structure for personal_rating_id_seq
-- ----------------------------
DROP SEQUENCE IF EXISTS "public"."personal_rating_id_seq";
CREATE SEQUENCE "public"."personal_rating_id_seq" 
INCREMENT 1
MINVALUE  1
MAXVALUE 2147483647
START 1
CACHE 1;

-- ----------------------------
-- Sequence structure for region_id_seq
-- ----------------------------
DROP SEQUENCE IF EXISTS "public"."region_id_seq";
CREATE SEQUENCE "public"."region_id_seq" 
INCREMENT 1
MINVALUE  1
MAXVALUE 2147483647
START 1
CACHE 1;

-- ----------------------------
-- Sequence structure for series_id_seq
-- ----------------------------
DROP SEQUENCE IF EXISTS "public"."series_id_seq";
CREATE SEQUENCE "public"."series_id_seq" 
INCREMENT 1
MINVALUE  1
MAXVALUE 2147483647
START 1
CACHE 1;

-- ----------------------------
-- Sequence structure for series_item_id_seq
-- ----------------------------
DROP SEQUENCE IF EXISTS "public"."series_item_id_seq";
CREATE SEQUENCE "public"."series_item_id_seq" 
INCREMENT 1
MINVALUE  1
MAXVALUE 2147483647
START 1
CACHE 1;

-- ----------------------------
-- Sequence structure for tag_id_seq
-- ----------------------------
DROP SEQUENCE IF EXISTS "public"."tag_id_seq";
CREATE SEQUENCE "public"."tag_id_seq" 
INCREMENT 1
MINVALUE  1
MAXVALUE 2147483647
START 1
CACHE 1;

-- ----------------------------
-- Sequence structure for tag_relation_id_seq
-- ----------------------------
DROP SEQUENCE IF EXISTS "public"."tag_relation_id_seq";
CREATE SEQUENCE "public"."tag_relation_id_seq" 
INCREMENT 1
MINVALUE  1
MAXVALUE 2147483647
START 1
CACHE 1;

-- ----------------------------
-- Sequence structure for user_account_id_seq
-- ----------------------------
DROP SEQUENCE IF EXISTS "public"."user_account_id_seq";
CREATE SEQUENCE "public"."user_account_id_seq" 
INCREMENT 1
MINVALUE  1
MAXVALUE 9223372036854775807
START 1
CACHE 1;

-- ----------------------------
-- Sequence structure for user_account_id_seq1
-- ----------------------------
DROP SEQUENCE IF EXISTS "public"."user_account_id_seq1";
CREATE SEQUENCE "public"."user_account_id_seq1" 
INCREMENT 1
MINVALUE  1
MAXVALUE 9223372036854775807
START 1
CACHE 1;

-- ----------------------------
-- Sequence structure for work_comment_id_seq
-- ----------------------------
DROP SEQUENCE IF EXISTS "public"."work_comment_id_seq";
CREATE SEQUENCE "public"."work_comment_id_seq" 
INCREMENT 1
MINVALUE  1
MAXVALUE 9223372036854775807
START 1
CACHE 1;

-- ----------------------------
-- Table structure for adaptation_type
-- ----------------------------
DROP TABLE IF EXISTS "public"."adaptation_type";
CREATE TABLE "public"."adaptation_type" (
  "id" int4 NOT NULL DEFAULT nextval('adaptation_type_id_seq'::regclass),
  "name" varchar(50) COLLATE "pg_catalog"."default" NOT NULL,
  "sort_order" int4 NOT NULL DEFAULT 0,
  "created_at" timestamp(6) NOT NULL,
  "updated_at" timestamp(6) NOT NULL
)
;
COMMENT ON COLUMN "public"."adaptation_type"."id" IS '改编类型ID';
COMMENT ON COLUMN "public"."adaptation_type"."name" IS '改编类型名称';
COMMENT ON COLUMN "public"."adaptation_type"."sort_order" IS '改编类型排序值，越小越靠前，同值时按 ID 升序';
COMMENT ON COLUMN "public"."adaptation_type"."created_at" IS '记录创建时间';
COMMENT ON COLUMN "public"."adaptation_type"."updated_at" IS '记录最后更新时间';
COMMENT ON TABLE "public"."adaptation_type" IS '改编类型表：存储动画、漫画、小说等作品的改编类型';

-- ----------------------------
-- Table structure for alias
-- ----------------------------
DROP TABLE IF EXISTS "public"."alias";
CREATE TABLE "public"."alias" (
  "id" int4 NOT NULL DEFAULT nextval('alias_id_seq'::regclass),
  "target_type" varchar(30) COLLATE "pg_catalog"."default" NOT NULL,
  "target_id" int4 NOT NULL,
  "alias_name" varchar(200) COLLATE "pg_catalog"."default" NOT NULL,
  "sort_order" int4 NOT NULL DEFAULT 0
)
;
COMMENT ON COLUMN "public"."alias"."id" IS '别名 ID';
COMMENT ON COLUMN "public"."alias"."target_type" IS '关联对象类型：ANIME、MANGA、NOVEL、SERIES、OTHER';
COMMENT ON COLUMN "public"."alias"."target_id" IS '关联对象 ID';
COMMENT ON COLUMN "public"."alias"."alias_name" IS '别名名称';
COMMENT ON COLUMN "public"."alias"."sort_order" IS '同一关联对象内的别名排序值，越小越靠前，同值时按 ID 升序';
COMMENT ON TABLE "public"."alias" IS '通用别名表：记录动画、漫画、小说等对象的别名';

-- ----------------------------
-- Table structure for anime
-- ----------------------------
DROP TABLE IF EXISTS "public"."anime";
CREATE TABLE "public"."anime" (
  "id" int4 NOT NULL DEFAULT nextval('anime_id_seq'::regclass),
  "name" varchar(200) COLLATE "pg_catalog"."default" NOT NULL,
  "episode_count" int4,
  "broadcast_type_id" int4 NOT NULL,
  "adaptation_type_id" int4 NOT NULL,
  "air_date" date,
  "cover_image_url" varchar(500) COLLATE "pg_catalog"."default",
  "status" int4 NOT NULL,
  "region_id" int4 NOT NULL,
  "description" text COLLATE "pg_catalog"."default",
  "created_at" timestamp(6) NOT NULL DEFAULT now(),
  "updated_at" timestamp(6) NOT NULL DEFAULT now()
)
;
COMMENT ON COLUMN "public"."anime"."id" IS '动画ID';
COMMENT ON COLUMN "public"."anime"."name" IS '动画名称';
COMMENT ON COLUMN "public"."anime"."episode_count" IS '动画总集数';
COMMENT ON COLUMN "public"."anime"."broadcast_type_id" IS '放送类型ID，关联broadcast_type表';
COMMENT ON COLUMN "public"."anime"."adaptation_type_id" IS '改编类型ID，关联adaptation_type表';
COMMENT ON COLUMN "public"."anime"."air_date" IS '动画放送日期';
COMMENT ON COLUMN "public"."anime"."cover_image_url" IS '动画封面图片URL';
COMMENT ON COLUMN "public"."anime"."status" IS '动画放送状态，1: 未放送 2: 放送中 3: 已完结 4: 其他';
COMMENT ON COLUMN "public"."anime"."region_id" IS '动画地区，关联region表';
COMMENT ON COLUMN "public"."anime"."description" IS '动画简介';
COMMENT ON COLUMN "public"."anime"."created_at" IS '记录创建时间';
COMMENT ON COLUMN "public"."anime"."updated_at" IS '记录最后更新时间';
COMMENT ON TABLE "public"."anime" IS '动画表：存储动画的基本信息';

-- ----------------------------
-- Table structure for book
-- ----------------------------
DROP TABLE IF EXISTS "public"."book";
CREATE TABLE "public"."book" (
  "id" int4 NOT NULL GENERATED BY DEFAULT AS IDENTITY (
INCREMENT 1
MINVALUE  1
MAXVALUE 2147483647
START 1
CACHE 1
),
  "name" varchar(200) COLLATE "pg_catalog"."default" NOT NULL,
  "book_type_id" int4 NOT NULL,
  "adaptation_type_id" int4 NOT NULL,
  "region_id" int4 NOT NULL,
  "publish_date" date,
  "cover_image_url" varchar(500) COLLATE "pg_catalog"."default",
  "status" int2 NOT NULL DEFAULT 0,
  "volume_count" int4,
  "chapter_count" int4,
  "description" text COLLATE "pg_catalog"."default",
  "created_at" timestamp(6) NOT NULL DEFAULT CURRENT_TIMESTAMP,
  "updated_at" timestamp(6) NOT NULL DEFAULT CURRENT_TIMESTAMP
)
;
COMMENT ON COLUMN "public"."book"."id" IS '书籍作品 ID，与通用关联目标 ID 保持 integer 类型一致';
COMMENT ON COLUMN "public"."book"."name" IS '作品名称，允许不同作品同名';
COMMENT ON COLUMN "public"."book"."book_type_id" IS '书籍主类型 ID，关联 book_type 表';
COMMENT ON COLUMN "public"."book"."adaptation_type_id" IS '改编类型 ID，必填，复用现有 adaptation_type 表';
COMMENT ON COLUMN "public"."book"."region_id" IS '原作所属地区 ID，必填，复用现有 region 表';
COMMENT ON COLUMN "public"."book"."publish_date" IS '原作首次公开发表日期，包含线上发表；具体日期未知时为空，不补齐年月';
COMMENT ON COLUMN "public"."book"."cover_image_url" IS '作品代表封面图片 URL';
COMMENT ON COLUMN "public"."book"."status" IS '创作或连载状态：0 其他、1 未发表、2 连载中、3 已完结、4 暂停中、5 已终止';
COMMENT ON COLUMN "public"."book"."volume_count" IS '原作当前已知的已发行卷册数，不重复累加不同语言版本，未知或不适用时为空';
COMMENT ON COLUMN "public"."book"."chapter_count" IS '原作当前已知的已发表章节数，未知或不适用时为空';
COMMENT ON COLUMN "public"."book"."description" IS '作品简介';
COMMENT ON COLUMN "public"."book"."created_at" IS '记录创建时间';
COMMENT ON COLUMN "public"."book"."updated_at" IS '记录最后更新时间，由应用维护';
COMMENT ON TABLE "public"."book" IS '书籍作品表，一条记录代表一部作品，不代表具体单卷或出版版本';

-- ----------------------------
-- Table structure for book_type
-- ----------------------------
DROP TABLE IF EXISTS "public"."book_type";
CREATE TABLE "public"."book_type" (
  "id" int4 NOT NULL GENERATED BY DEFAULT AS IDENTITY (
INCREMENT 1
MINVALUE  1
MAXVALUE 2147483647
START 1
CACHE 1
),
  "name" varchar(50) COLLATE "pg_catalog"."default" NOT NULL,
  "sort_order" int4 NOT NULL DEFAULT 0,
  "created_at" timestamp(6) NOT NULL DEFAULT CURRENT_TIMESTAMP,
  "updated_at" timestamp(6) NOT NULL DEFAULT CURRENT_TIMESTAMP
)
;
COMMENT ON COLUMN "public"."book_type"."id" IS '书籍主类型 ID';
COMMENT ON COLUMN "public"."book_type"."name" IS '书籍主类型名称，例如小说、轻小说、漫画、其他图书';
COMMENT ON COLUMN "public"."book_type"."sort_order" IS '排序值，非负，数值越小越靠前';
COMMENT ON COLUMN "public"."book_type"."created_at" IS '记录创建时间';
COMMENT ON COLUMN "public"."book_type"."updated_at" IS '记录最后更新时间，由应用维护';
COMMENT ON TABLE "public"."book_type" IS '书籍主类型表，题材标签继续使用通用标签表';

-- ----------------------------
-- Table structure for broadcast_type
-- ----------------------------
DROP TABLE IF EXISTS "public"."broadcast_type";
CREATE TABLE "public"."broadcast_type" (
  "id" int4 NOT NULL DEFAULT nextval('broadcast_type_id_seq'::regclass),
  "name" varchar(50) COLLATE "pg_catalog"."default" NOT NULL,
  "sort_order" int4 NOT NULL DEFAULT 0,
  "created_at" timestamp(6) NOT NULL,
  "updated_at" timestamp(6) NOT NULL
)
;
COMMENT ON COLUMN "public"."broadcast_type"."id" IS '放送类型ID';
COMMENT ON COLUMN "public"."broadcast_type"."name" IS '放送类型名称';
COMMENT ON COLUMN "public"."broadcast_type"."sort_order" IS '放送类型排序值，越小越靠前，同值时按 ID 升序';
COMMENT ON COLUMN "public"."broadcast_type"."created_at" IS '创建时间';
COMMENT ON COLUMN "public"."broadcast_type"."updated_at" IS '最后修改时间';
COMMENT ON TABLE "public"."broadcast_type" IS '放送类型表：例如 TV、WEB、OVA、剧场版、其他';

-- ----------------------------
-- Table structure for company
-- ----------------------------
DROP TABLE IF EXISTS "public"."company";
CREATE TABLE "public"."company" (
  "id" int4 NOT NULL DEFAULT nextval('company_id_seq'::regclass),
  "name" varchar(100) COLLATE "pg_catalog"."default" NOT NULL,
  "description" text COLLATE "pg_catalog"."default",
  "created_at" timestamp(6) NOT NULL,
  "updated_at" timestamp(6) NOT NULL
)
;
COMMENT ON COLUMN "public"."company"."id" IS '公司ID';
COMMENT ON COLUMN "public"."company"."name" IS '公司名称';
COMMENT ON COLUMN "public"."company"."description" IS '公司简介';
COMMENT ON COLUMN "public"."company"."created_at" IS '创建时间';
COMMENT ON COLUMN "public"."company"."updated_at" IS '最后修改时间';
COMMENT ON TABLE "public"."company" IS '制作公司表：存储动画、漫画、小说作品的制作/发行公司';

-- ----------------------------
-- Table structure for company_relation
-- ----------------------------
DROP TABLE IF EXISTS "public"."company_relation";
CREATE TABLE "public"."company_relation" (
  "id" int4 NOT NULL DEFAULT nextval('company_relation_id_seq'::regclass),
  "target_type" varchar(30) COLLATE "pg_catalog"."default" NOT NULL,
  "target_id" int4 NOT NULL,
  "company_id" int4 NOT NULL,
  "role" varchar(50) COLLATE "pg_catalog"."default",
  "sort_order" int4 NOT NULL DEFAULT 0
)
;
COMMENT ON COLUMN "public"."company_relation"."id" IS '公司关联 ID';
COMMENT ON COLUMN "public"."company_relation"."target_type" IS '关联对象类型：ANIME、MANGA、NOVEL、SERIES、OTHER';
COMMENT ON COLUMN "public"."company_relation"."target_id" IS '关联对象 ID';
COMMENT ON COLUMN "public"."company_relation"."company_id" IS '公司 ID';
COMMENT ON COLUMN "public"."company_relation"."role" IS '公司在对象中的职责，例如制作、发行、企划';
COMMENT ON COLUMN "public"."company_relation"."sort_order" IS '同一关联对象内的公司排序值，越小越靠前，同值时按 ID 升序';
COMMENT ON TABLE "public"."company_relation" IS '通用公司关联表：记录动画、漫画、小说等对象与公司的关联关系';

-- ----------------------------
-- Table structure for data_import_batch
-- ----------------------------
DROP TABLE IF EXISTS "public"."data_import_batch";
CREATE TABLE "public"."data_import_batch" (
  "import_token" varchar(36) COLLATE "pg_catalog"."default" NOT NULL,
  "account_id" int8 NOT NULL,
  "target_type" varchar(10) COLLATE "pg_catalog"."default" NOT NULL,
  "schema_version" int8 NOT NULL,
  "file_hash" char(64) COLLATE "pg_catalog"."default" NOT NULL,
  "payload_hash" char(64) COLLATE "pg_catalog"."default" NOT NULL,
  "work_count" int4 NOT NULL,
  "status" varchar(16) COLLATE "pg_catalog"."default" NOT NULL,
  "created_at" timestamptz(6) NOT NULL DEFAULT CURRENT_TIMESTAMP,
  "expires_at" timestamptz(6) NOT NULL,
  "completed_at" timestamptz(6),
  "result" jsonb,
  "reason" varchar(300) COLLATE "pg_catalog"."default"
)
;
COMMENT ON COLUMN "public"."data_import_batch"."import_token" IS '绑定账号和类型的随机批次标识，不写入日志';
COMMENT ON COLUMN "public"."data_import_batch"."payload_hash" IS '固定 UTF-8 标准化 JSON 的 SHA-256 摘要';
COMMENT ON COLUMN "public"."data_import_batch"."result" IS '成功新 ID 映射或终态错误定位，不包含完整 payload';
COMMENT ON TABLE "public"."data_import_batch" IS '导入批次状态与结果，完整预览仅在 Redis 暂存';

-- ----------------------------
-- Table structure for external_link
-- ----------------------------
DROP TABLE IF EXISTS "public"."external_link";
CREATE TABLE "public"."external_link" (
  "id" int4 NOT NULL DEFAULT nextval('external_link_id_seq'::regclass),
  "title" varchar(100) COLLATE "pg_catalog"."default" NOT NULL,
  "url" varchar(500) COLLATE "pg_catalog"."default" NOT NULL,
  "target_type" varchar(30) COLLATE "pg_catalog"."default" NOT NULL,
  "target_id" int4 NOT NULL,
  "sort_order" int4 NOT NULL DEFAULT 0
)
;
COMMENT ON COLUMN "public"."external_link"."id" IS '链接 ID';
COMMENT ON COLUMN "public"."external_link"."title" IS '链接标题，例如官网、Bangumi、维基百科';
COMMENT ON COLUMN "public"."external_link"."url" IS '链接 URL';
COMMENT ON COLUMN "public"."external_link"."target_type" IS '外链所属对象类型：ANIME、COMPANY、SERIES、MANGA、NOVEL、OTHER';
COMMENT ON COLUMN "public"."external_link"."target_id" IS '外链所属对象 ID';
COMMENT ON COLUMN "public"."external_link"."sort_order" IS '排序值，越小越靠前';
COMMENT ON TABLE "public"."external_link" IS '通用外部链接表：存储动画、公司、系列等对象的外部链接';

-- ----------------------------
-- Table structure for person
-- ----------------------------
DROP TABLE IF EXISTS "public"."person";
CREATE TABLE "public"."person" (
  "id" int4 NOT NULL GENERATED BY DEFAULT AS IDENTITY (
INCREMENT 1
MINVALUE  1
MAXVALUE 2147483647
START 1
CACHE 1
),
  "name" varchar(100) COLLATE "pg_catalog"."default" NOT NULL,
  "description" text COLLATE "pg_catalog"."default",
  "created_at" timestamp(6) NOT NULL DEFAULT CURRENT_TIMESTAMP,
  "updated_at" timestamp(6) NOT NULL DEFAULT CURRENT_TIMESTAMP
)
;
COMMENT ON COLUMN "public"."person"."id" IS '创作人员 ID';
COMMENT ON COLUMN "public"."person"."name" IS '常用署名或笔名，允许同名，不凭名称自动合并人员';
COMMENT ON COLUMN "public"."person"."description" IS '人员简介，也可用于区分同名人员';
COMMENT ON COLUMN "public"."person"."created_at" IS '记录创建时间';
COMMENT ON COLUMN "public"."person"."updated_at" IS '记录最后更新时间，由应用维护';
COMMENT ON TABLE "public"."person" IS '创作人员表，由多部作品及不同创作职责复用';

-- ----------------------------
-- Table structure for person_relation
-- ----------------------------
DROP TABLE IF EXISTS "public"."person_relation";
CREATE TABLE "public"."person_relation" (
  "id" int4 NOT NULL GENERATED BY DEFAULT AS IDENTITY (
INCREMENT 1
MINVALUE  1
MAXVALUE 2147483647
START 1
CACHE 1
),
  "target_type" varchar(30) COLLATE "pg_catalog"."default" NOT NULL,
  "target_id" int4 NOT NULL,
  "person_id" int4 NOT NULL,
  "role" varchar(50) COLLATE "pg_catalog"."default" NOT NULL,
  "sort_order" int4 NOT NULL DEFAULT 0
)
;
COMMENT ON COLUMN "public"."person_relation"."id" IS '人物关联 ID';
COMMENT ON COLUMN "public"."person_relation"."target_type" IS '关联对象类型：BOOK 书籍、ANIME 动画';
COMMENT ON COLUMN "public"."person_relation"."target_id" IS '关联对象 ID，对应目标类型的作品主键，不设置单一作品表外键';
COMMENT ON COLUMN "public"."person_relation"."person_id" IS '创作人员 ID';
COMMENT ON COLUMN "public"."person_relation"."role" IS '人员职责，使用统一的中文名称，例如作者、原作、作画、插画、导演、脚本、配音；同一人员可兼任多职';
COMMENT ON COLUMN "public"."person_relation"."sort_order" IS '署名排序值，非负，数值越小越靠前，同序按 ID 排序';
COMMENT ON TABLE "public"."person_relation" IS '通用人物关联表，参考公司关联，以目标类型和 ID 关联书籍、动画与人员，目标存在性和删除清理由应用事务维护';

-- ----------------------------
-- Table structure for personal_rating
-- ----------------------------
DROP TABLE IF EXISTS "public"."personal_rating";
CREATE TABLE "public"."personal_rating" (
  "id" int4 NOT NULL DEFAULT nextval('personal_rating_id_seq'::regclass),
  "target_type" varchar(30) COLLATE "pg_catalog"."default" NOT NULL,
  "target_id" int4 NOT NULL,
  "score" numeric(3,1) NOT NULL,
  "created_at" timestamp(6) NOT NULL DEFAULT CURRENT_TIMESTAMP,
  "updated_at" timestamp(6) NOT NULL DEFAULT CURRENT_TIMESTAMP
)
;
COMMENT ON COLUMN "public"."personal_rating"."id" IS '个人评分 ID';
COMMENT ON COLUMN "public"."personal_rating"."target_type" IS '评分对象类型：ANIME、MANGA、NOVEL';
COMMENT ON COLUMN "public"."personal_rating"."target_id" IS '评分对象 ID';
COMMENT ON COLUMN "public"."personal_rating"."score" IS '个人评分，范围 0 到 10，支持一位小数';
COMMENT ON COLUMN "public"."personal_rating"."created_at" IS '创建时间';
COMMENT ON COLUMN "public"."personal_rating"."updated_at" IS '最后修改时间';
COMMENT ON TABLE "public"."personal_rating" IS '个人评分表：记录站长/个人对动画、漫画、小说等作品的评分';

-- ----------------------------
-- Table structure for region
-- ----------------------------
DROP TABLE IF EXISTS "public"."region";
CREATE TABLE "public"."region" (
  "id" int4 NOT NULL DEFAULT nextval('region_id_seq'::regclass),
  "name" varchar(50) COLLATE "pg_catalog"."default" NOT NULL,
  "created_at" timestamp(6) NOT NULL DEFAULT CURRENT_TIMESTAMP,
  "updated_at" timestamp(6) NOT NULL DEFAULT CURRENT_TIMESTAMP
)
;
COMMENT ON COLUMN "public"."region"."id" IS '地区ID';
COMMENT ON COLUMN "public"."region"."name" IS '地区名称';
COMMENT ON COLUMN "public"."region"."created_at" IS '创建时间';
COMMENT ON COLUMN "public"."region"."updated_at" IS '最后修改时间';
COMMENT ON TABLE "public"."region" IS '地区表，用于表示作品所属国家或地区';

-- ----------------------------
-- Table structure for series
-- ----------------------------
DROP TABLE IF EXISTS "public"."series";
CREATE TABLE "public"."series" (
  "id" int4 NOT NULL DEFAULT nextval('series_id_seq'::regclass),
  "name" varchar(200) COLLATE "pg_catalog"."default" NOT NULL,
  "description" text COLLATE "pg_catalog"."default",
  "created_at" timestamp(6) NOT NULL DEFAULT now(),
  "updated_at" timestamp(6) DEFAULT now()
)
;
COMMENT ON COLUMN "public"."series"."id" IS '系列ID';
COMMENT ON COLUMN "public"."series"."name" IS '系列名称';
COMMENT ON COLUMN "public"."series"."description" IS '系列简介';
COMMENT ON COLUMN "public"."series"."created_at" IS '记录创建时间';
COMMENT ON COLUMN "public"."series"."updated_at" IS '记录最后更新时间';
COMMENT ON TABLE "public"."series" IS '系列表：用于存储一个作品系列的基础信息';

-- ----------------------------
-- Table structure for series_item
-- ----------------------------
DROP TABLE IF EXISTS "public"."series_item";
CREATE TABLE "public"."series_item" (
  "id" int4 NOT NULL DEFAULT nextval('series_item_id_seq'::regclass),
  "series_id" int4 NOT NULL,
  "work_type" varchar(50) COLLATE "pg_catalog"."default" NOT NULL,
  "work_id" int4 NOT NULL
)
;
COMMENT ON COLUMN "public"."series_item"."id" IS '系列作品条目ID';
COMMENT ON COLUMN "public"."series_item"."series_id" IS '系列ID，关联series表';
COMMENT ON COLUMN "public"."series_item"."work_type" IS '作品类型：anime 动画、book 书籍';
COMMENT ON COLUMN "public"."series_item"."work_id" IS '作品ID，对应work_type指向的作品表主键';
COMMENT ON TABLE "public"."series_item" IS '系列作品条目表：用于记录系列下包含的动画和书籍';

-- ----------------------------
-- Table structure for tag
-- ----------------------------
DROP TABLE IF EXISTS "public"."tag";
CREATE TABLE "public"."tag" (
  "id" int4 NOT NULL DEFAULT nextval('tag_id_seq'::regclass),
  "name" varchar(50) COLLATE "pg_catalog"."default" NOT NULL,
  "created_at" timestamp(6) NOT NULL,
  "updated_at" timestamp(6) NOT NULL
)
;
COMMENT ON COLUMN "public"."tag"."id" IS '类型词条ID';
COMMENT ON COLUMN "public"."tag"."name" IS '类型词条名称';
COMMENT ON COLUMN "public"."tag"."created_at" IS '记录创建时间';
COMMENT ON COLUMN "public"."tag"."updated_at" IS '记录最后更新时间';
COMMENT ON TABLE "public"."tag" IS '类型词条表：存储科幻、恋爱、奇幻等标签，可用于动画、漫画、小说';

-- ----------------------------
-- Table structure for tag_relation
-- ----------------------------
DROP TABLE IF EXISTS "public"."tag_relation";
CREATE TABLE "public"."tag_relation" (
  "id" int4 NOT NULL DEFAULT nextval('tag_relation_id_seq'::regclass),
  "target_type" varchar(30) COLLATE "pg_catalog"."default" NOT NULL,
  "target_id" int4 NOT NULL,
  "tag_id" int4 NOT NULL
)
;
COMMENT ON COLUMN "public"."tag_relation"."id" IS '标签关联 ID';
COMMENT ON COLUMN "public"."tag_relation"."target_type" IS '关联对象类型：ANIME、MANGA、NOVEL、SERIES、OTHER';
COMMENT ON COLUMN "public"."tag_relation"."target_id" IS '关联对象 ID';
COMMENT ON COLUMN "public"."tag_relation"."tag_id" IS '标签 ID';
COMMENT ON TABLE "public"."tag_relation" IS '通用标签关联表：记录动画、漫画、小说等对象与标签的关联关系';

-- ----------------------------
-- Table structure for user_account
-- ----------------------------
DROP TABLE IF EXISTS "public"."user_account";
CREATE TABLE "public"."user_account" (
  "id" int8 NOT NULL GENERATED BY DEFAULT AS IDENTITY (
INCREMENT 1
MINVALUE  1
MAXVALUE 9223372036854775807
START 1
CACHE 1
),
  "username" varchar(50) COLLATE "pg_catalog"."default" NOT NULL,
  "email" varchar(254) COLLATE "pg_catalog"."default",
  "password_hash" varchar(255) COLLATE "pg_catalog"."default" NOT NULL,
  "role" varchar(20) COLLATE "pg_catalog"."default" NOT NULL,
  "enabled" bool NOT NULL DEFAULT true,
  "email_verified_at" timestamp(6),
  "token_version" int8 NOT NULL DEFAULT 0,
  "created_at" timestamp(6) NOT NULL DEFAULT CURRENT_TIMESTAMP,
  "updated_at" timestamp(6) NOT NULL DEFAULT CURRENT_TIMESTAMP
)
;
COMMENT ON COLUMN "public"."user_account"."id" IS '用户账号 ID';
COMMENT ON COLUMN "public"."user_account"."username" IS '登录用户名，不允许使用邮箱格式';
COMMENT ON COLUMN "public"."user_account"."email" IS '登录邮箱';
COMMENT ON COLUMN "public"."user_account"."password_hash" IS '密码哈希值，不存储明文密码';
COMMENT ON COLUMN "public"."user_account"."role" IS '账号角色：ADMIN、EDITOR、USER';
COMMENT ON COLUMN "public"."user_account"."enabled" IS '账号是否启用';
COMMENT ON COLUMN "public"."user_account"."email_verified_at" IS '邮箱验证完成时间，未验证时为空';
COMMENT ON COLUMN "public"."user_account"."token_version" IS '账号令牌版本号，修改密码、角色或强制下线时递增，用于使旧 JWT 失效';
COMMENT ON COLUMN "public"."user_account"."created_at" IS '记录创建时间';
COMMENT ON COLUMN "public"."user_account"."updated_at" IS '记录最后更新时间';
COMMENT ON TABLE "public"."user_account" IS '用户账号表：存储管理员、编辑和普通用户的登录信息';

-- ----------------------------
-- Table structure for user_collection
-- ----------------------------
DROP TABLE IF EXISTS "public"."user_collection";
CREATE TABLE "public"."user_collection" (
  "user_id" int8 NOT NULL,
  "target_type" varchar(16) COLLATE "pg_catalog"."default" NOT NULL,
  "target_id" int4 NOT NULL,
  "status" varchar(16) COLLATE "pg_catalog"."default" NOT NULL,
  "rating" int2,
  "created_at" timestamp(6) NOT NULL DEFAULT CURRENT_TIMESTAMP,
  "updated_at" timestamp(6) NOT NULL DEFAULT CURRENT_TIMESTAMP
)
;
COMMENT ON COLUMN "public"."user_collection"."user_id" IS '账号 ID：关联 user_account.id，删除账号时同步删除收藏';
COMMENT ON COLUMN "public"."user_collection"."target_type" IS '作品类型：ANIME 或 BOOK，与公开站接口一致';
COMMENT ON COLUMN "public"."user_collection"."target_id" IS '作品 ID：对应 anime.id 或 book.id，动画与书籍相同 ID 互相独立';
COMMENT ON COLUMN "public"."user_collection"."status" IS '收藏状态：WANT、DOING、DONE、ON_HOLD、DROPPED';
COMMENT ON COLUMN "public"."user_collection"."rating" IS '个人评分：1 到 10 的整数，未评分为空；只用于统计社区评分';
COMMENT ON COLUMN "public"."user_collection"."created_at" IS '首次收藏时间';
COMMENT ON COLUMN "public"."user_collection"."updated_at" IS '状态或评分最后修改时间，由后端维护';
COMMENT ON TABLE "public"."user_collection" IS '用户收藏与个人评分：每个账号对同一作品最多一条记录';

-- ----------------------------
-- Table structure for user_profile
-- ----------------------------
DROP TABLE IF EXISTS "public"."user_profile";
CREATE TABLE "public"."user_profile" (
  "user_id" int8 NOT NULL,
  "nickname" varchar(20) COLLATE "pg_catalog"."default",
  "avatar_url" varchar(500) COLLATE "pg_catalog"."default",
  "created_at" timestamp(6) NOT NULL DEFAULT CURRENT_TIMESTAMP,
  "updated_at" timestamp(6) NOT NULL DEFAULT CURRENT_TIMESTAMP,
  "bio" varchar(160) COLLATE "pg_catalog"."default",
  "collection_public" bool NOT NULL DEFAULT false
)
;
COMMENT ON COLUMN "public"."user_profile"."user_id" IS '账号 ID：关联 user_account.id，删除账号时同步删除资料';
COMMENT ON COLUMN "public"."user_profile"."nickname" IS '显示昵称：允许重名，为空时显示账号编号';
COMMENT ON COLUMN "public"."user_profile"."avatar_url" IS '头像图片 URL：为空时显示默认字母头像';
COMMENT ON COLUMN "public"."user_profile"."created_at" IS '资料首次保存时间';
COMMENT ON COLUMN "public"."user_profile"."updated_at" IS '资料最后修改时间，由后端在更新资料时维护';
COMMENT ON COLUMN "public"."user_profile"."bio" IS '个人简介：最多 160 个字符的纯文本，可留空';
COMMENT ON COLUMN "public"."user_profile"."collection_public" IS '收藏列表是否公开：false 仅本人可见，true 所有人可见';
COMMENT ON TABLE "public"."user_profile" IS '用户个人资料表：每个账号最多一条资料记录';

-- ----------------------------
-- Table structure for work_comment
-- ----------------------------
DROP TABLE IF EXISTS "public"."work_comment";
CREATE TABLE "public"."work_comment" (
  "id" int8 NOT NULL GENERATED BY DEFAULT AS IDENTITY (
INCREMENT 1
MINVALUE  1
MAXVALUE 9223372036854775807
START 1
CACHE 1
),
  "target_type" varchar(16) COLLATE "pg_catalog"."default" NOT NULL,
  "target_id" int4 NOT NULL,
  "author_id" int8 NOT NULL,
  "content" text COLLATE "pg_catalog"."default" NOT NULL,
  "visibility" varchar(16) COLLATE "pg_catalog"."default" NOT NULL DEFAULT 'VISIBLE'::character varying,
  "like_count" int4 NOT NULL DEFAULT 0,
  "created_at" timestamp(6) NOT NULL DEFAULT CURRENT_TIMESTAMP
)
;
COMMENT ON COLUMN "public"."work_comment"."id" IS '评论 ID：bigint 自增，接口以十进制字符串返回';
COMMENT ON COLUMN "public"."work_comment"."target_type" IS '作品类型：ANIME 或 BOOK';
COMMENT ON COLUMN "public"."work_comment"."target_id" IS '作品 ID：对应 anime.id 或 book.id，为 integer，动画与书籍相同 ID 互相独立';
COMMENT ON COLUMN "public"."work_comment"."author_id" IS '作者账号 ID：关联 user_account.id，删除账号时同步删除评论';
COMMENT ON COLUMN "public"."work_comment"."content" IS '纯文本内容：保留换行，去除两端空白，1 到 500 个字符（Unicode 码点）';
COMMENT ON COLUMN "public"."work_comment"."visibility" IS '可见性：VISIBLE 公开，HIDDEN 管理员隐藏';
COMMENT ON COLUMN "public"."work_comment"."like_count" IS '点赞总数：PostgreSQL 保存，Redis 集合只记录当前点赞账号；只增删实际变化的成员';
COMMENT ON COLUMN "public"."work_comment"."created_at" IS '发布时间，公开列表按它倒序，同时间按评论 ID 倒序';
COMMENT ON TABLE "public"."work_comment" IS '作品评论：游客读取公开评论，作者可删除本人评论，管理员可隐藏';

-- ----------------------------
-- Table structure for work_visibility
-- ----------------------------
DROP TABLE IF EXISTS "public"."work_visibility";
CREATE TABLE "public"."work_visibility" (
  "target_type" varchar(16) COLLATE "pg_catalog"."default" NOT NULL,
  "target_id" int4 NOT NULL,
  "is_public" bool NOT NULL DEFAULT true
)
;
COMMENT ON COLUMN "public"."work_visibility"."target_type" IS '作品类型：ANIME 动画、BOOK 书籍；漫画和小说统一按书籍 ID 定位';
COMMENT ON COLUMN "public"."work_visibility"."target_id" IS '作品 ID：对应动画或书籍主表的 integer 主键，由后端校验存在性';
COMMENT ON COLUMN "public"."work_visibility"."is_public" IS '公开展示开关：true 公开，false 隐藏';
COMMENT ON TABLE "public"."work_visibility" IS '作品公开状态表：无记录默认公开，显式记录按 is_public 判断';

-- ----------------------------
-- Alter sequences owned by
-- ----------------------------
ALTER SEQUENCE "public"."adaptation_type_id_seq"
OWNED BY "public"."adaptation_type"."id";
SELECT setval('"public"."adaptation_type_id_seq"', 101, true);

-- ----------------------------
-- Alter sequences owned by
-- ----------------------------
ALTER SEQUENCE "public"."alias_id_seq"
OWNED BY "public"."alias"."id";
SELECT setval('"public"."alias_id_seq"', 323, true);

-- ----------------------------
-- Alter sequences owned by
-- ----------------------------
ALTER SEQUENCE "public"."anime_id_seq"
OWNED BY "public"."anime"."id";
SELECT setval('"public"."anime_id_seq"', 743, true);

-- ----------------------------
-- Alter sequences owned by
-- ----------------------------
ALTER SEQUENCE "public"."book_id_seq"
OWNED BY "public"."book"."id";
SELECT setval('"public"."book_id_seq"', 2, true);

-- ----------------------------
-- Alter sequences owned by
-- ----------------------------
ALTER SEQUENCE "public"."book_type_id_seq"
OWNED BY "public"."book_type"."id";
SELECT setval('"public"."book_type_id_seq"', 4, true);

-- ----------------------------
-- Alter sequences owned by
-- ----------------------------
ALTER SEQUENCE "public"."broadcast_type_id_seq"
OWNED BY "public"."broadcast_type"."id";
SELECT setval('"public"."broadcast_type_id_seq"', 97, true);

-- ----------------------------
-- Alter sequences owned by
-- ----------------------------
ALTER SEQUENCE "public"."company_id_seq"
OWNED BY "public"."company"."id";
SELECT setval('"public"."company_id_seq"', 270, true);

-- ----------------------------
-- Alter sequences owned by
-- ----------------------------
ALTER SEQUENCE "public"."company_relation_id_seq"
OWNED BY "public"."company_relation"."id";
SELECT setval('"public"."company_relation_id_seq"', 1233, true);

-- ----------------------------
-- Alter sequences owned by
-- ----------------------------
ALTER SEQUENCE "public"."external_link_id_seq"
OWNED BY "public"."external_link"."id";
SELECT setval('"public"."external_link_id_seq"', 1483, true);

-- ----------------------------
-- Alter sequences owned by
-- ----------------------------
ALTER SEQUENCE "public"."person_id_seq"
OWNED BY "public"."person"."id";
SELECT setval('"public"."person_id_seq"', 161, true);

-- ----------------------------
-- Alter sequences owned by
-- ----------------------------
ALTER SEQUENCE "public"."person_relation_id_seq"
OWNED BY "public"."person_relation"."id";
SELECT setval('"public"."person_relation_id_seq"', 1021, true);

-- ----------------------------
-- Alter sequences owned by
-- ----------------------------
ALTER SEQUENCE "public"."personal_rating_id_seq"
OWNED BY "public"."personal_rating"."id";
SELECT setval('"public"."personal_rating_id_seq"', 615, true);

-- ----------------------------
-- Alter sequences owned by
-- ----------------------------
ALTER SEQUENCE "public"."region_id_seq"
OWNED BY "public"."region"."id";
SELECT setval('"public"."region_id_seq"', 95, true);

-- ----------------------------
-- Alter sequences owned by
-- ----------------------------
ALTER SEQUENCE "public"."series_id_seq"
OWNED BY "public"."series"."id";
SELECT setval('"public"."series_id_seq"', 348, true);

-- ----------------------------
-- Alter sequences owned by
-- ----------------------------
ALTER SEQUENCE "public"."series_item_id_seq"
OWNED BY "public"."series_item"."id";
SELECT setval('"public"."series_item_id_seq"', 1228, true);

-- ----------------------------
-- Alter sequences owned by
-- ----------------------------
ALTER SEQUENCE "public"."tag_id_seq"
OWNED BY "public"."tag"."id";
SELECT setval('"public"."tag_id_seq"', 310, true);

-- ----------------------------
-- Alter sequences owned by
-- ----------------------------
ALTER SEQUENCE "public"."tag_relation_id_seq"
OWNED BY "public"."tag_relation"."id";
SELECT setval('"public"."tag_relation_id_seq"', 3728, true);

-- ----------------------------
-- Alter sequences owned by
-- ----------------------------
ALTER SEQUENCE "public"."user_account_id_seq"
OWNED BY "public"."user_account"."id";
SELECT setval('"public"."user_account_id_seq"', 4, true);

-- ----------------------------
-- Alter sequences owned by
-- ----------------------------
ALTER SEQUENCE "public"."user_account_id_seq1"
OWNED BY "public"."user_account"."id";
SELECT setval('"public"."user_account_id_seq1"', 5, true);

-- ----------------------------
-- Alter sequences owned by
-- ----------------------------
ALTER SEQUENCE "public"."work_comment_id_seq"
OWNED BY "public"."work_comment"."id";
SELECT setval('"public"."work_comment_id_seq"', 1, true);

-- ----------------------------
-- Uniques structure for table adaptation_type
-- ----------------------------
ALTER TABLE "public"."adaptation_type" ADD CONSTRAINT "adaptation_type_name_key" UNIQUE ("name");

-- ----------------------------
-- Primary Key structure for table adaptation_type
-- ----------------------------
ALTER TABLE "public"."adaptation_type" ADD CONSTRAINT "adaptation_type_pkey" PRIMARY KEY ("id");

-- ----------------------------
-- Indexes structure for table alias
-- ----------------------------
CREATE INDEX "idx_alias_name" ON "public"."alias" USING btree (
  "alias_name" COLLATE "pg_catalog"."default" "pg_catalog"."text_ops" ASC NULLS LAST
);
CREATE INDEX "idx_alias_target" ON "public"."alias" USING btree (
  "target_type" COLLATE "pg_catalog"."default" "pg_catalog"."text_ops" ASC NULLS LAST,
  "target_id" "pg_catalog"."int4_ops" ASC NULLS LAST
);
CREATE UNIQUE INDEX "uk_alias_target_name" ON "public"."alias" USING btree (
  "target_type" COLLATE "pg_catalog"."default" "pg_catalog"."text_ops" ASC NULLS LAST,
  "target_id" "pg_catalog"."int4_ops" ASC NULLS LAST,
  "alias_name" COLLATE "pg_catalog"."default" "pg_catalog"."text_ops" ASC NULLS LAST
);

-- ----------------------------
-- Checks structure for table alias
-- ----------------------------
ALTER TABLE "public"."alias" ADD CONSTRAINT "alias_target_type_check" CHECK (target_type::text = ANY (ARRAY['ANIME'::character varying, 'MANGA'::character varying, 'NOVEL'::character varying, 'SERIES'::character varying, 'OTHER'::character varying, 'BOOK'::character varying]::text[]));

-- ----------------------------
-- Primary Key structure for table alias
-- ----------------------------
ALTER TABLE "public"."alias" ADD CONSTRAINT "alias_pkey" PRIMARY KEY ("id");

-- ----------------------------
-- Primary Key structure for table anime
-- ----------------------------
ALTER TABLE "public"."anime" ADD CONSTRAINT "anime_pkey" PRIMARY KEY ("id");

-- ----------------------------
-- Indexes structure for table book
-- ----------------------------
CREATE INDEX "idx_book_adaptation_type" ON "public"."book" USING btree (
  "adaptation_type_id" "pg_catalog"."int4_ops" ASC NULLS LAST
);
CREATE INDEX "idx_book_publish_date" ON "public"."book" USING btree (
  "publish_date" "pg_catalog"."date_ops" DESC NULLS LAST,
  "id" "pg_catalog"."int4_ops" DESC NULLS FIRST
);
CREATE INDEX "idx_book_region" ON "public"."book" USING btree (
  "region_id" "pg_catalog"."int4_ops" ASC NULLS LAST
);
CREATE INDEX "idx_book_type_id" ON "public"."book" USING btree (
  "book_type_id" "pg_catalog"."int4_ops" ASC NULLS LAST,
  "id" "pg_catalog"."int4_ops" DESC NULLS FIRST
);

-- ----------------------------
-- Checks structure for table book
-- ----------------------------
ALTER TABLE "public"."book" ADD CONSTRAINT "ck_book_status" CHECK (status = ANY (ARRAY[0, 1, 2, 3, 4, 5]));
ALTER TABLE "public"."book" ADD CONSTRAINT "ck_book_volume_count" CHECK (volume_count >= 0);
ALTER TABLE "public"."book" ADD CONSTRAINT "ck_book_chapter_count" CHECK (chapter_count >= 0);
ALTER TABLE "public"."book" ADD CONSTRAINT "ck_book_name" CHECK (name::text = btrim(name::text) AND name::text <> ''::text);

-- ----------------------------
-- Primary Key structure for table book
-- ----------------------------
ALTER TABLE "public"."book" ADD CONSTRAINT "book_pkey" PRIMARY KEY ("id");

-- ----------------------------
-- Uniques structure for table book_type
-- ----------------------------
ALTER TABLE "public"."book_type" ADD CONSTRAINT "uk_book_type_name" UNIQUE ("name");

-- ----------------------------
-- Checks structure for table book_type
-- ----------------------------
ALTER TABLE "public"."book_type" ADD CONSTRAINT "ck_book_type_name" CHECK (name::text = btrim(name::text) AND name::text <> ''::text);
ALTER TABLE "public"."book_type" ADD CONSTRAINT "ck_book_type_sort_order" CHECK (sort_order >= 0);

-- ----------------------------
-- Primary Key structure for table book_type
-- ----------------------------
ALTER TABLE "public"."book_type" ADD CONSTRAINT "book_type_pkey" PRIMARY KEY ("id");

-- ----------------------------
-- Uniques structure for table broadcast_type
-- ----------------------------
ALTER TABLE "public"."broadcast_type" ADD CONSTRAINT "broadcast_type_name_key" UNIQUE ("name");

-- ----------------------------
-- Primary Key structure for table broadcast_type
-- ----------------------------
ALTER TABLE "public"."broadcast_type" ADD CONSTRAINT "broadcast_type_pkey" PRIMARY KEY ("id");

-- ----------------------------
-- Uniques structure for table company
-- ----------------------------
ALTER TABLE "public"."company" ADD CONSTRAINT "company_name_key" UNIQUE ("name");

-- ----------------------------
-- Primary Key structure for table company
-- ----------------------------
ALTER TABLE "public"."company" ADD CONSTRAINT "company_pkey" PRIMARY KEY ("id");

-- ----------------------------
-- Indexes structure for table company_relation
-- ----------------------------
CREATE INDEX "idx_company_relation_company" ON "public"."company_relation" USING btree (
  "company_id" "pg_catalog"."int4_ops" ASC NULLS LAST
);
CREATE INDEX "idx_company_relation_target" ON "public"."company_relation" USING btree (
  "target_type" COLLATE "pg_catalog"."default" "pg_catalog"."text_ops" ASC NULLS LAST,
  "target_id" "pg_catalog"."int4_ops" ASC NULLS LAST
);
CREATE UNIQUE INDEX "uk_company_relation_target_company" ON "public"."company_relation" USING btree (
  "target_type" COLLATE "pg_catalog"."default" "pg_catalog"."text_ops" ASC NULLS LAST,
  "target_id" "pg_catalog"."int4_ops" ASC NULLS LAST,
  "company_id" "pg_catalog"."int4_ops" ASC NULLS LAST
);

-- ----------------------------
-- Checks structure for table company_relation
-- ----------------------------
ALTER TABLE "public"."company_relation" ADD CONSTRAINT "company_relation_target_type_check" CHECK (target_type::text = ANY (ARRAY['ANIME'::character varying, 'MANGA'::character varying, 'NOVEL'::character varying, 'SERIES'::character varying, 'OTHER'::character varying, 'BOOK'::character varying]::text[]));

-- ----------------------------
-- Primary Key structure for table company_relation
-- ----------------------------
ALTER TABLE "public"."company_relation" ADD CONSTRAINT "company_relation_pkey" PRIMARY KEY ("id");

-- ----------------------------
-- Indexes structure for table data_import_batch
-- ----------------------------
CREATE INDEX "idx_data_import_batch_cleanup" ON "public"."data_import_batch" USING btree (
  "completed_at" "pg_catalog"."timestamptz_ops" ASC NULLS LAST
) WHERE status::text <> 'READY'::text;
CREATE INDEX "idx_data_import_batch_owner_ready" ON "public"."data_import_batch" USING btree (
  "account_id" "pg_catalog"."int8_ops" ASC NULLS LAST,
  "expires_at" "pg_catalog"."timestamptz_ops" ASC NULLS LAST
) WHERE status::text = 'READY'::text;

-- ----------------------------
-- Checks structure for table data_import_batch
-- ----------------------------
ALTER TABLE "public"."data_import_batch" ADD CONSTRAINT "data_import_batch_target_type_check" CHECK (target_type::text = ANY (ARRAY['ANIME'::character varying, 'BOOK'::character varying]::text[]));
ALTER TABLE "public"."data_import_batch" ADD CONSTRAINT "data_import_batch_schema_version_check" CHECK (schema_version = 1);
ALTER TABLE "public"."data_import_batch" ADD CONSTRAINT "data_import_batch_work_count_check" CHECK (work_count >= 1 AND work_count <= 500);
ALTER TABLE "public"."data_import_batch" ADD CONSTRAINT "data_import_batch_status_check" CHECK (status::text = ANY (ARRAY['READY'::character varying, 'SUCCEEDED'::character varying, 'INVALID'::character varying, 'CANCELLED'::character varying, 'EXPIRED'::character varying]::text[]));
ALTER TABLE "public"."data_import_batch" ADD CONSTRAINT "data_import_batch_check" CHECK (status::text = 'READY'::text AND completed_at IS NULL OR status::text <> 'READY'::text AND completed_at IS NOT NULL);

-- ----------------------------
-- Primary Key structure for table data_import_batch
-- ----------------------------
ALTER TABLE "public"."data_import_batch" ADD CONSTRAINT "data_import_batch_pkey" PRIMARY KEY ("import_token");

-- ----------------------------
-- Indexes structure for table external_link
-- ----------------------------
CREATE INDEX "idx_external_link_sort" ON "public"."external_link" USING btree (
  "target_type" COLLATE "pg_catalog"."default" "pg_catalog"."text_ops" ASC NULLS LAST,
  "target_id" "pg_catalog"."int4_ops" ASC NULLS LAST,
  "sort_order" "pg_catalog"."int4_ops" ASC NULLS LAST,
  "id" "pg_catalog"."int4_ops" ASC NULLS LAST
);
CREATE INDEX "idx_external_link_target" ON "public"."external_link" USING btree (
  "target_type" COLLATE "pg_catalog"."default" "pg_catalog"."text_ops" ASC NULLS LAST,
  "target_id" "pg_catalog"."int4_ops" ASC NULLS LAST
);
CREATE UNIQUE INDEX "uk_external_link_target_url" ON "public"."external_link" USING btree (
  "target_type" COLLATE "pg_catalog"."default" "pg_catalog"."text_ops" ASC NULLS LAST,
  "target_id" "pg_catalog"."int4_ops" ASC NULLS LAST,
  "url" COLLATE "pg_catalog"."default" "pg_catalog"."text_ops" ASC NULLS LAST
);

-- ----------------------------
-- Checks structure for table external_link
-- ----------------------------
ALTER TABLE "public"."external_link" ADD CONSTRAINT "external_link_target_type_check" CHECK (target_type::text = ANY (ARRAY['ANIME'::character varying, 'COMPANY'::character varying, 'SERIES'::character varying, 'MANGA'::character varying, 'NOVEL'::character varying, 'OTHER'::character varying, 'BOOK'::character varying]::text[]));

-- ----------------------------
-- Primary Key structure for table external_link
-- ----------------------------
ALTER TABLE "public"."external_link" ADD CONSTRAINT "external_link_pkey" PRIMARY KEY ("id");

-- ----------------------------
-- Indexes structure for table person
-- ----------------------------
CREATE INDEX "idx_person_name" ON "public"."person" USING btree (
  "name" COLLATE "pg_catalog"."default" "pg_catalog"."text_ops" ASC NULLS LAST
);

-- ----------------------------
-- Checks structure for table person
-- ----------------------------
ALTER TABLE "public"."person" ADD CONSTRAINT "ck_person_name" CHECK (name::text = btrim(name::text) AND name::text <> ''::text);

-- ----------------------------
-- Primary Key structure for table person
-- ----------------------------
ALTER TABLE "public"."person" ADD CONSTRAINT "person_pkey" PRIMARY KEY ("id");

-- ----------------------------
-- Indexes structure for table person_relation
-- ----------------------------
CREATE INDEX "idx_person_relation_person" ON "public"."person_relation" USING btree (
  "person_id" "pg_catalog"."int4_ops" ASC NULLS LAST,
  "target_type" COLLATE "pg_catalog"."default" "pg_catalog"."text_ops" ASC NULLS LAST,
  "target_id" "pg_catalog"."int4_ops" ASC NULLS LAST
);
CREATE INDEX "idx_person_relation_target_order" ON "public"."person_relation" USING btree (
  "target_type" COLLATE "pg_catalog"."default" "pg_catalog"."text_ops" ASC NULLS LAST,
  "target_id" "pg_catalog"."int4_ops" ASC NULLS LAST,
  "sort_order" "pg_catalog"."int4_ops" ASC NULLS LAST,
  "id" "pg_catalog"."int4_ops" ASC NULLS LAST
);

-- ----------------------------
-- Uniques structure for table person_relation
-- ----------------------------
ALTER TABLE "public"."person_relation" ADD CONSTRAINT "uk_person_relation_target_person_role" UNIQUE ("target_type", "target_id", "person_id", "role");

-- ----------------------------
-- Checks structure for table person_relation
-- ----------------------------
ALTER TABLE "public"."person_relation" ADD CONSTRAINT "ck_person_relation_target_type" CHECK (target_type::text = ANY (ARRAY['BOOK'::character varying, 'ANIME'::character varying]::text[]));
ALTER TABLE "public"."person_relation" ADD CONSTRAINT "ck_person_relation_role" CHECK (role::text = btrim(role::text) AND role::text <> ''::text);
ALTER TABLE "public"."person_relation" ADD CONSTRAINT "ck_person_relation_sort_order" CHECK (sort_order >= 0);

-- ----------------------------
-- Primary Key structure for table person_relation
-- ----------------------------
ALTER TABLE "public"."person_relation" ADD CONSTRAINT "person_relation_pkey" PRIMARY KEY ("id");

-- ----------------------------
-- Indexes structure for table personal_rating
-- ----------------------------
CREATE INDEX "idx_personal_rating_score" ON "public"."personal_rating" USING btree (
  "score" "pg_catalog"."numeric_ops" ASC NULLS LAST
);
CREATE UNIQUE INDEX "uk_personal_rating_target" ON "public"."personal_rating" USING btree (
  "target_type" COLLATE "pg_catalog"."default" "pg_catalog"."text_ops" ASC NULLS LAST,
  "target_id" "pg_catalog"."int4_ops" ASC NULLS LAST
);

-- ----------------------------
-- Checks structure for table personal_rating
-- ----------------------------
ALTER TABLE "public"."personal_rating" ADD CONSTRAINT "personal_rating_score_check" CHECK (score >= 0::numeric AND score <= 10::numeric);
ALTER TABLE "public"."personal_rating" ADD CONSTRAINT "personal_rating_target_type_check" CHECK (target_type::text = ANY (ARRAY['ANIME'::character varying, 'MANGA'::character varying, 'NOVEL'::character varying, 'BOOK'::character varying]::text[]));

-- ----------------------------
-- Primary Key structure for table personal_rating
-- ----------------------------
ALTER TABLE "public"."personal_rating" ADD CONSTRAINT "personal_rating_pkey" PRIMARY KEY ("id");

-- ----------------------------
-- Uniques structure for table region
-- ----------------------------
ALTER TABLE "public"."region" ADD CONSTRAINT "region_name_key" UNIQUE ("name");

-- ----------------------------
-- Primary Key structure for table region
-- ----------------------------
ALTER TABLE "public"."region" ADD CONSTRAINT "region_pkey" PRIMARY KEY ("id");

-- ----------------------------
-- Primary Key structure for table series
-- ----------------------------
ALTER TABLE "public"."series" ADD CONSTRAINT "series_pkey" PRIMARY KEY ("id");

-- ----------------------------
-- Indexes structure for table series_item
-- ----------------------------
CREATE INDEX "idx_series_item_work" ON "public"."series_item" USING btree (
  "work_type" COLLATE "pg_catalog"."default" "pg_catalog"."text_ops" ASC NULLS LAST,
  "work_id" "pg_catalog"."int4_ops" ASC NULLS LAST
);

-- ----------------------------
-- Uniques structure for table series_item
-- ----------------------------
ALTER TABLE "public"."series_item" ADD CONSTRAINT "series_item_series_work_key" UNIQUE ("series_id", "work_type", "work_id");

-- ----------------------------
-- Checks structure for table series_item
-- ----------------------------
ALTER TABLE "public"."series_item" ADD CONSTRAINT "series_item_work_type_check" CHECK (work_type::text = ANY (ARRAY['anime'::character varying, 'book'::character varying]::text[]));

-- ----------------------------
-- Primary Key structure for table series_item
-- ----------------------------
ALTER TABLE "public"."series_item" ADD CONSTRAINT "series_item_pkey" PRIMARY KEY ("id");

-- ----------------------------
-- Uniques structure for table tag
-- ----------------------------
ALTER TABLE "public"."tag" ADD CONSTRAINT "tag_name_key" UNIQUE ("name");

-- ----------------------------
-- Primary Key structure for table tag
-- ----------------------------
ALTER TABLE "public"."tag" ADD CONSTRAINT "tag_pkey" PRIMARY KEY ("id");

-- ----------------------------
-- Indexes structure for table tag_relation
-- ----------------------------
CREATE INDEX "idx_tag_relation_tag" ON "public"."tag_relation" USING btree (
  "tag_id" "pg_catalog"."int4_ops" ASC NULLS LAST
);
CREATE INDEX "idx_tag_relation_target" ON "public"."tag_relation" USING btree (
  "target_type" COLLATE "pg_catalog"."default" "pg_catalog"."text_ops" ASC NULLS LAST,
  "target_id" "pg_catalog"."int4_ops" ASC NULLS LAST
);
CREATE UNIQUE INDEX "uk_tag_relation_target_tag" ON "public"."tag_relation" USING btree (
  "target_type" COLLATE "pg_catalog"."default" "pg_catalog"."text_ops" ASC NULLS LAST,
  "target_id" "pg_catalog"."int4_ops" ASC NULLS LAST,
  "tag_id" "pg_catalog"."int4_ops" ASC NULLS LAST
);

-- ----------------------------
-- Checks structure for table tag_relation
-- ----------------------------
ALTER TABLE "public"."tag_relation" ADD CONSTRAINT "tag_relation_target_type_check" CHECK (target_type::text = ANY (ARRAY['ANIME'::character varying, 'MANGA'::character varying, 'NOVEL'::character varying, 'SERIES'::character varying, 'OTHER'::character varying, 'BOOK'::character varying]::text[]));

-- ----------------------------
-- Primary Key structure for table tag_relation
-- ----------------------------
ALTER TABLE "public"."tag_relation" ADD CONSTRAINT "tag_relation_pkey" PRIMARY KEY ("id");

-- ----------------------------
-- Indexes structure for table user_account
-- ----------------------------
CREATE UNIQUE INDEX "uk_user_account_email_lower" ON "public"."user_account" USING btree (
  "email" COLLATE "pg_catalog"."default" "pg_catalog"."text_ops" ASC NULLS LAST
);
CREATE UNIQUE INDEX "uk_user_account_single_admin" ON "public"."user_account" USING btree (
  "role" COLLATE "pg_catalog"."default" "pg_catalog"."text_ops" ASC NULLS LAST
) WHERE role::text = 'ADMIN'::text;
COMMENT ON INDEX "public"."uk_user_account_single_admin" IS '限制最多存在一个 ADMIN 账号';
CREATE UNIQUE INDEX "uk_user_account_username_lower" ON "public"."user_account" USING btree (
  lower(username::text) COLLATE "pg_catalog"."default" "pg_catalog"."text_ops" ASC NULLS LAST
);

-- ----------------------------
-- Checks structure for table user_account
-- ----------------------------
ALTER TABLE "public"."user_account" ADD CONSTRAINT "ck_user_account_email" CHECK (email::text = btrim(email::text) AND email::text <> ''::text);
ALTER TABLE "public"."user_account" ADD CONSTRAINT "ck_user_account_role" CHECK (role::text = ANY (ARRAY['ADMIN'::character varying::text, 'EDITOR'::character varying::text, 'USER'::character varying::text]));
ALTER TABLE "public"."user_account" ADD CONSTRAINT "ck_user_account_username" CHECK (username::text = btrim(username::text) AND username::text <> ''::text AND POSITION(('@'::text) IN (username)) = 0);

-- ----------------------------
-- Primary Key structure for table user_account
-- ----------------------------
ALTER TABLE "public"."user_account" ADD CONSTRAINT "user_account_pkey" PRIMARY KEY ("id");

-- ----------------------------
-- Indexes structure for table user_collection
-- ----------------------------
CREATE INDEX "idx_user_collection_target_rating" ON "public"."user_collection" USING btree (
  "target_type" COLLATE "pg_catalog"."default" "pg_catalog"."text_ops" ASC NULLS LAST,
  "target_id" "pg_catalog"."int4_ops" ASC NULLS LAST
) WHERE rating IS NOT NULL;

-- ----------------------------
-- Checks structure for table user_collection
-- ----------------------------
ALTER TABLE "public"."user_collection" ADD CONSTRAINT "ck_user_collection_target_type" CHECK (target_type::text = ANY (ARRAY['ANIME'::character varying, 'BOOK'::character varying]::text[]));
ALTER TABLE "public"."user_collection" ADD CONSTRAINT "ck_user_collection_status" CHECK (status::text = ANY (ARRAY['WANT'::character varying, 'DOING'::character varying, 'DONE'::character varying, 'ON_HOLD'::character varying, 'DROPPED'::character varying]::text[]));
ALTER TABLE "public"."user_collection" ADD CONSTRAINT "ck_user_collection_rating" CHECK (rating IS NULL OR rating >= 1 AND rating <= 10);

-- ----------------------------
-- Primary Key structure for table user_collection
-- ----------------------------
ALTER TABLE "public"."user_collection" ADD CONSTRAINT "pk_user_collection" PRIMARY KEY ("user_id", "target_type", "target_id");

-- ----------------------------
-- Primary Key structure for table user_profile
-- ----------------------------
ALTER TABLE "public"."user_profile" ADD CONSTRAINT "pk_user_profile" PRIMARY KEY ("user_id");

-- ----------------------------
-- Indexes structure for table work_comment
-- ----------------------------
CREATE INDEX "idx_work_comment_target_created" ON "public"."work_comment" USING btree (
  "target_type" COLLATE "pg_catalog"."default" "pg_catalog"."text_ops" ASC NULLS LAST,
  "target_id" "pg_catalog"."int4_ops" ASC NULLS LAST,
  "visibility" COLLATE "pg_catalog"."default" "pg_catalog"."text_ops" ASC NULLS LAST,
  "created_at" "pg_catalog"."timestamp_ops" DESC NULLS FIRST,
  "id" "pg_catalog"."int8_ops" DESC NULLS FIRST
);

-- ----------------------------
-- Checks structure for table work_comment
-- ----------------------------
ALTER TABLE "public"."work_comment" ADD CONSTRAINT "ck_work_comment_target_type" CHECK (target_type::text = ANY (ARRAY['ANIME'::character varying, 'BOOK'::character varying]::text[]));
ALTER TABLE "public"."work_comment" ADD CONSTRAINT "ck_work_comment_visibility" CHECK (visibility::text = ANY (ARRAY['VISIBLE'::character varying, 'HIDDEN'::character varying]::text[]));
ALTER TABLE "public"."work_comment" ADD CONSTRAINT "ck_work_comment_content" CHECK (char_length(content) >= 1 AND char_length(content) <= 500);
ALTER TABLE "public"."work_comment" ADD CONSTRAINT "ck_work_comment_like_count" CHECK (like_count >= 0);

-- ----------------------------
-- Primary Key structure for table work_comment
-- ----------------------------
ALTER TABLE "public"."work_comment" ADD CONSTRAINT "pk_work_comment" PRIMARY KEY ("id");

-- ----------------------------
-- Checks structure for table work_visibility
-- ----------------------------
ALTER TABLE "public"."work_visibility" ADD CONSTRAINT "ck_work_visibility_target_type" CHECK (target_type::text = ANY (ARRAY['ANIME'::character varying, 'BOOK'::character varying]::text[]));

-- ----------------------------
-- Primary Key structure for table work_visibility
-- ----------------------------
ALTER TABLE "public"."work_visibility" ADD CONSTRAINT "pk_work_visibility" PRIMARY KEY ("target_type", "target_id");

-- ----------------------------
-- Foreign Keys structure for table anime
-- ----------------------------
ALTER TABLE "public"."anime" ADD CONSTRAINT "anime_adaptation_type_id_fkey" FOREIGN KEY ("adaptation_type_id") REFERENCES "public"."adaptation_type" ("id") ON DELETE NO ACTION ON UPDATE NO ACTION;
ALTER TABLE "public"."anime" ADD CONSTRAINT "anime_broadcast_type_id_fkey" FOREIGN KEY ("broadcast_type_id") REFERENCES "public"."broadcast_type" ("id") ON DELETE NO ACTION ON UPDATE NO ACTION;
ALTER TABLE "public"."anime" ADD CONSTRAINT "anime_region_id_fkey" FOREIGN KEY ("region_id") REFERENCES "public"."region" ("id") ON DELETE NO ACTION ON UPDATE NO ACTION;

-- ----------------------------
-- Foreign Keys structure for table book
-- ----------------------------
ALTER TABLE "public"."book" ADD CONSTRAINT "fk_book_adaptation_type" FOREIGN KEY ("adaptation_type_id") REFERENCES "public"."adaptation_type" ("id") ON DELETE RESTRICT ON UPDATE NO ACTION;
ALTER TABLE "public"."book" ADD CONSTRAINT "fk_book_region" FOREIGN KEY ("region_id") REFERENCES "public"."region" ("id") ON DELETE RESTRICT ON UPDATE NO ACTION;
ALTER TABLE "public"."book" ADD CONSTRAINT "fk_book_type" FOREIGN KEY ("book_type_id") REFERENCES "public"."book_type" ("id") ON DELETE RESTRICT ON UPDATE NO ACTION;

-- ----------------------------
-- Foreign Keys structure for table company_relation
-- ----------------------------
ALTER TABLE "public"."company_relation" ADD CONSTRAINT "company_relation_company_id_fkey" FOREIGN KEY ("company_id") REFERENCES "public"."company" ("id") ON DELETE CASCADE ON UPDATE NO ACTION;

-- ----------------------------
-- Foreign Keys structure for table person_relation
-- ----------------------------
ALTER TABLE "public"."person_relation" ADD CONSTRAINT "fk_person_relation_person" FOREIGN KEY ("person_id") REFERENCES "public"."person" ("id") ON DELETE RESTRICT ON UPDATE NO ACTION;

-- ----------------------------
-- Foreign Keys structure for table series_item
-- ----------------------------
ALTER TABLE "public"."series_item" ADD CONSTRAINT "series_item_series_id_fkey" FOREIGN KEY ("series_id") REFERENCES "public"."series" ("id") ON DELETE CASCADE ON UPDATE NO ACTION;

-- ----------------------------
-- Foreign Keys structure for table tag_relation
-- ----------------------------
ALTER TABLE "public"."tag_relation" ADD CONSTRAINT "tag_relation_tag_id_fkey" FOREIGN KEY ("tag_id") REFERENCES "public"."tag" ("id") ON DELETE CASCADE ON UPDATE NO ACTION;

-- ----------------------------
-- Foreign Keys structure for table user_collection
-- ----------------------------
ALTER TABLE "public"."user_collection" ADD CONSTRAINT "fk_user_collection_user_account" FOREIGN KEY ("user_id") REFERENCES "public"."user_account" ("id") ON DELETE CASCADE ON UPDATE NO ACTION;

-- ----------------------------
-- Foreign Keys structure for table user_profile
-- ----------------------------
ALTER TABLE "public"."user_profile" ADD CONSTRAINT "fk_user_profile_user_account" FOREIGN KEY ("user_id") REFERENCES "public"."user_account" ("id") ON DELETE CASCADE ON UPDATE NO ACTION;

-- ----------------------------
-- Foreign Keys structure for table work_comment
-- ----------------------------
ALTER TABLE "public"."work_comment" ADD CONSTRAINT "fk_work_comment_author" FOREIGN KEY ("author_id") REFERENCES "public"."user_account" ("id") ON DELETE CASCADE ON UPDATE NO ACTION;
