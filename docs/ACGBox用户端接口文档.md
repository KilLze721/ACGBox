# ACGBox 用户端接口文档

## 1. 游客作品目录

以下路径均为后端路径，不含前端代理前缀。仅对应的 GET 请求允许匿名访问；管理端权限不变。隐藏作品由后端强制排除，不支持通过参数改变可见性。没有公开状态记录的作品视为公开。

| 路径 | 说明 |
| --- | --- |
| GET /web/anime/page | 公开动画分页 |
| GET /web/book/page | 公开书籍分页 |
| GET /web/anime/filters | 动画筛选项 |
| GET /web/book/filters | 书籍筛选项 |
| GET /web/anime/detail/{id} | 公开动画详情 |
| GET /web/book/detail/{id} | 公开书籍详情 |

### 1.1 分页查询

| 参数 | 类型 | 默认及说明 |
| --- | --- | --- |
| pageNum / pageSize | 整数 | 默认 1 / 20，页码至少为 1，每页 1～100 |
| keyword | 字符串 | 可省略；作品名、别名或所属系列名包含关键字，忽略大小写 |
| adaptationTypeId | 整数 | 可省略；改编类型 ID |
| regionId | 整数 | 可省略；地区字典的正整数 ID，不限制地区时不传 |
| broadcastTypeId / bookTypeId | 整数 | 可省略；分别用于动画和书籍 |
| status | 整数 | 可省略；对应类型的状态选项 ID |
| year | 字符串 | 省略表示全部；四位年份表示当年，`UNKNOWN` 表示未填写日期 |
| tagIds | 整数数组 | 重复参数形式；重复 ID 去重，作品须同时匹配所有标签 |
| sortBy | 字符串 | `DATE`（默认）或 `NAME` |
| sortDirection | 字符串 | `DESC`（默认）或 `ASC` |

筛选条件取交集。日期排序用开播或发表日期，空日期在两个方向均置尾；名称按忽略大小写后的名称以数据库 C 排序规则比较。同值按作品 ID 降序，不按个人评分排序。无匹配时总数、总页数为 0，`rows: []`；超页保留总数和总页数，`rows: []`。无效参数沿用 Result 错误结构。

```http
GET /web/anime/page?pageNum=1&pageSize=20&year=2024&regionId=1&tagIds=1&tagIds=2&sortBy=DATE&sortDirection=DESC
GET /web/book/page?keyword=灯塔&bookTypeId=1&regionId=1&year=UNKNOWN&sortBy=NAME&sortDirection=ASC
```

```json
{
  "code": 200, "message": "操作成功",
  "data": {
    "pageNum": 1, "pageSize": 20, "total": 1, "pages": 1,
    "rows": [{
      "id": 7, "name": "示例动画", "aliasNames": ["Example"],
      "coverImageUrl": null, "status": 3, "airDate": "2024-04-01",
      "broadcastType": {"id": 1, "name": "TV"},
      "adaptationType": {"id": 1, "name": "原创"},
      "region": {"id": 1, "name": "日本"},
      "tags": [{"id": 1, "name": "奇幻"}, {"id": 2, "name": "治愈"}],
      "persons": [{"personId": 8, "personName": "示例人物", "role": "监督"}],
      "companies": [{"companyId": 9, "companyName": "示例公司", "role": "制作"}]
    }]
  }
}
```

书籍行使用 `publishDate`、`bookType`，不返回 `airDate`、`broadcastType`；其他字段相同。日期为 `yyyy-MM-dd` 或 null。缺封面、缺字典资料（包括地区）时对应字段为 null，公司的职责也可为 null。别名、标签、人员、公司没有条目时为数组 `[]`。不返回个人评分、后台时间戳或可见性记录。

### 1.2 筛选项

```http
GET /web/anime/filters
GET /web/book/filters
```

```json
{
  "code": 200, "message": "操作成功",
  "data": {
    "broadcastTypes": [{"id": 1, "name": "TV"}],
    "adaptationTypes": [{"id": 1, "name": "原创"}],
    "statuses": [{"id": 1, "name": "未放送"}, {"id": 2, "name": "放送中"}, {"id": 3, "name": "已完结"}, {"id": 4, "name": "其他"}],
    "years": [2026, 2024],
    "hasUnknownYear": true,
    "regions": [{"id": 1, "name": "日本"}],
    "tags": [{"id": 1, "name": "奇幻"}]
  }
}
```

书籍筛选项以 `bookTypes` 替换 `broadcastTypes`；书籍状态 ID 0～5 分别为其他、未发表、连载中、已完结、暂停中、已终止。选项 ID 和年份均为 JSON 数字。类型选项沿用字典排序；标签仅取被当前类型公开作品引用的标签，按名称首字母 A→Z 返回。年份仅返回当前类型公开作品实际出现过的年份，去重后降序；公开作品有空日期时 `hasUnknownYear` 为 true。筛选项与当前页条件无关。

地区选项 `regions` 仅列出当前类型公开作品使用的地区，按地区字典的名称升序排列，同名按 ID 升序，未填写地区的作品不产生选项。已过期或没有公开作品的有效 `regionId` 查询返回空分页。

## 2. 游客作品详情

```http
GET /web/anime/detail/7
GET /web/book/detail/12
```

路径中的 `id` 为对应作品类型的正整数 ID。成功时 HTTP 200，`data` 平铺该类型目录行的所有字段，并附加：

| 字段 | 类型及空值规则 |
| --- | --- |
| description | 简介文本，未填写为 null |
| series | `{id,name}`，没有有效系列为 null |
| externalLinks | `[{title,url,sortOrder}]`，仅保留带主机名的绝对 HTTP(S) 链接，按 sortOrder 升序，同值按录入 ID 升序；没有时为 `[]` |
| relatedWorks | 同系列的其他公开作品；没有时为 `[]` |
| episodeCount | 仅动画返回，未知为 null |
| volumeCount / chapterCount | 仅书籍返回，未知为 null |

`relatedWorks` 每项含 `id`、`targetType`、`name`、`coverImageUrl`、`airDate`、`broadcastType`、`publishDate`、`bookType`。动画类型为 `ANIME`；漫画与小说都以 `BOOK` 返回，书籍侧仍通过 `bookType` 区分类型。另一种作品类型的日期和字典字段为 null，适用但欠缺的资料也为 null。按日期升序，空日期置尾，同值按类型和 ID 升序。隐藏、缺失、当前详情对应作品均不出现在同系列列表中，跨类型同 ID 可分别存在。

### 2.1 动画成功示例

```json
{
  "code": 200, "message": "操作成功",
  "data": {
    "id": 7, "name": "示例动画", "aliasNames": ["Example"],
    "coverImageUrl": null, "status": 3, "airDate": "2024-04-01",
    "broadcastType": {"id": 1, "name": "TV"},
    "adaptationType": {"id": 2, "name": "轻小说改编"},
    "tags": [{"id": 1, "name": "奇幻"}],
    "persons": [{"personId": 8, "personName": "示例人物", "role": "监督"}],
    "companies": [{"companyId": 9, "companyName": "示例公司", "role": "制作"}],
    "region": {"id": 1, "name": "日本"}, "description": "动画简介",
    "series": {"id": 3, "name": "示例系列"}, "episodeCount": 12,
    "externalLinks": [{"title": "官方网站", "url": "https://example.org/anime", "sortOrder": 0}],
    "relatedWorks": [{
      "id": 12, "targetType": "BOOK", "name": "示例小说", "coverImageUrl": null,
      "airDate": null, "broadcastType": null, "publishDate": "2023-06-12",
      "bookType": {"id": 1, "name": "轻小说"}
    }]
  }
}
```

### 2.2 书籍成功示例

```json
{
  "code": 200, "message": "操作成功",
  "data": {
    "id": 12, "name": "示例小说", "aliasNames": [],
    "coverImageUrl": null, "status": 2, "publishDate": "2023-06-12",
    "bookType": {"id": 1, "name": "轻小说"},
    "adaptationType": {"id": 1, "name": "原创"},
    "tags": [], "persons": [], "companies": [],
    "region": {"id": 1, "name": "日本"}, "description": null,
    "series": {"id": 3, "name": "示例系列"}, "volumeCount": 4, "chapterCount": null,
    "externalLinks": [],
    "relatedWorks": [{
      "id": 7, "targetType": "ANIME", "name": "示例动画", "coverImageUrl": null,
      "airDate": "2024-04-01", "broadcastType": {"id": 1, "name": "TV"},
      "publishDate": null, "bookType": null
    }]
  }
}
```

### 2.3 错误响应

隐藏和不存在均返回 HTTP 404，响应完全相同；不合法的 ID（非十进制正整数或超出作品主键范围）返回 HTTP 400。

```json
{"code": 404, "message": "资源不存在", "data": null}
```

```json
{"code": 400, "message": "请求参数错误", "data": null}
```

## 3. 本地联调

后端使用获授权的隔离配置启动后，默认直连基址为 `http://localhost:8080`；端口以启动日志为准。Vue 开发代理使用 `/api` 前缀，例如 `/api/web/anime/detail/7` 会转发至后端 `/web/anime/detail/7`。
若本地后端端口有覆盖，前端联调时需使用相同的代理目标。请求不需要 JWT，管理端权限不受影响。
