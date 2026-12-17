# ACGBox 用户端接口文档

## 1. 游客作品目录

以下路径均为后端路径，不含前端代理前缀。本节仅对应的 GET 请求允许匿名访问；公开站登录的 POST 入口见第 3 节，管理端权限不变。隐藏作品由后端强制排除，不支持通过参数改变可见性。没有公开状态记录的作品视为公开。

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
| keyword | 字符串 | 可省略；搜索名称、别名、系列、拼音及首字母、人物、公司、标签和简介（低优先级） |
| adaptationTypeId | 整数 | 可省略；改编类型 ID |
| regionId | 整数 | 可省略；地区字典的正整数 ID，不限制地区时不传 |
| broadcastTypeId / bookTypeId | 整数 | 可省略；分别用于动画和书籍 |
| status | 整数 | 可省略；对应类型的状态选项 ID |
| year | 字符串 | 省略表示全部；四位年份表示当年，`UNKNOWN` 表示未填写日期 |
| tagIds | 整数数组 | 重复参数形式；重复 ID 去重，作品须同时匹配所有标签 |
| sortBy | 字符串 | `RELEVANCE`（有关键词时默认）、`DATE`（无关键词时默认）或 `NAME` |
| sortDirection | 字符串 | `DESC`（默认）或 `ASC` |
| collectionFilter | 字符串 | 可省略，默认 `ALL`；`COLLECTED` 只看本人已收藏，`UNCOLLECTED` 只看本人未收藏 |

筛选条件取交集。日期排序用开播或发表日期，空日期在两个方向均置尾；名称按忽略大小写后的名称以数据库 C 排序规则比较。同值按作品 ID 降序，不按个人评分排序。无匹配时总数、总页数为 0，`rows: []`；超页保留总数和总页数，`rows: []`。无效参数沿用 Result 错误结构。

例如 `GET /web/anime/page?keyword=ndmz&sortBy=RELEVANCE`。相关性 DESC 为搜索原顺序，ASC 为反序。无关键词不访问搜索服务。关键词按作品类别召回有序编号，再由 PostgreSQL 复核公开状态和所有筛选条件后计数分页。索引异步更新，刚修改的关键词可能稍后生效。未配置、服务故障或超时回退至数据库名称、别名、系列名的忽略大小写包含查询；正常零命中不回退。没有搜索排名时 RELEVANCE 按日期排序。

启用：现有服务端业务 Key 对目标索引还需 `search` 和 `settings.get` 权限。升级后各目标在管理端重建一次，使新索引的 maxTotalHits 为 10001，不在线修改旧索引。每次最多处理 10000 个同类候选；候选达到索引上限（旧默认 1000）或超过处理范围时，返回业务错误提示细化关键词，不以截断结果分页。

`collectionFilter` 在分页和总数统计前执行，并复用同一套搜索、排序、公开性、标签和地区条件。游客只可使用省略或 `ALL`；`COLLECTED`、`UNCOLLECTED` 必须携带公开站 JWT，否则返回 HTTP 401。登录后的目录请求应携带公开站令牌，响应中的个人字段只属于该令牌账号，跨账号不会串数据。含个人字段的响应带 `Cache-Control: no-store`，并且响应按 `Authorization` 变化。

```http
GET /web/anime/page?pageNum=1&pageSize=20&year=2024&regionId=1&tagIds=1&tagIds=2&sortBy=DATE&sortDirection=DESC
GET /web/book/page?keyword=灯塔&bookTypeId=1&regionId=1&year=UNKNOWN&sortBy=NAME&sortDirection=ASC&collectionFilter=COLLECTED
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
      "companies": [{"companyId": 9, "companyName": "示例公司", "role": "制作"}],
      "average": 8.3, "ratingCount": 3, "myStatus": "DONE", "myRating": 8
    }]
  }
}
```

书籍行使用 `publishDate`、`bookType`，不返回 `airDate`、`broadcastType`；其他字段相同。日期为 `yyyy-MM-dd` 或 null。缺封面、缺字典资料（包括地区）时对应字段为 null，公司的职责也可为 null。别名、标签、人员、公司没有条目时为数组 `[]`。不返回个人评分以外的后台时间戳或可见性记录。上例为登录账号请求；游客响应结构相同，但 `myStatus`、`myRating` 为 null。

- `average` 是社区评分平均分，保留一位小数；没有有效评分时为 null。`ratingCount` 是参与评分的账号数，没有评分时为 0。
- `myStatus` 沿用 `WANT`、`DOING`、`DONE`、`ON_HOLD`、`DROPPED`，未收藏时为 null；`myRating` 为当前账号 1～10 的整数评分，未评分时为 null。游客后两项均为 null，但 `average` 和 `ratingCount` 仍返回。
- 社区评分与详情页 `GET /web/catalog/rating-summary` 同源，均由 `user_collection` 的有效评分聚合；列表按当前页作品 ID 批量读取，不逐条查询。评分聚合使用 Redis 缓存，Redis 故障时回退 PostgreSQL，不影响目录读取。
- 动画和书籍的相同数字 ID 分别统计收藏和社区评分，互不混用。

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

## 3. 公开站登录与注册

公开站支持已有账号登录以及通过邮箱验证码注册普通账号，不提供找回密码或第三方登录。游客浏览目录和详情无需登录；登录和注册只签发公开站令牌。

| 路径 | 方法 | 说明 |
| --- | --- | --- |
| `/web/login/email-password` | POST | 邮箱密码登录 |
| `/web/login/email-code/send` | POST | 发送邮箱登录验证码 |
| `/web/login/email-code` | POST | 邮箱验证码登录 |
| `/web/auth/captcha-config` | GET | 公开人机验证配置 |
| `/web/auth/captcha/challenge` | GET | 获取指定用途的滑块挑战 |
| `/web/auth/captcha/verify` | POST | 校验滑块轨迹并领取一次性业务票据 |

只放行表中的方法和准确路径，其余未公开路径仍需认证。POST 请求体为 `application/json`，响应沿用 `Result<T>`。普通业务反馈使用 HTTP 200，提交限流使用 HTTP 429，见 [3.6](#36-人机验证与验证码提交保护)。不会返回密码哈希、验证码或邮件内容。

### 3.1 邮箱密码登录

```http
POST /web/login/email-password
Content-Type: application/json

{"email": "reader@example.com", "password": "示例密码"}
```

| 字段 | 类型 | 必填 | 规则 |
| --- | --- | --- | --- |
| email | String | 是 | 邮箱格式，最长 254 字符；去除首尾空格后**区分大小写**精确匹配账号邮箱 |
| password | String | 是 | 按提交原值校验，不去除空格、不转换大小写 |
| captchaTicket | String | 需要挑战时必填 | 天爱滑块在 `passwordRetry` 场景验证后由后端签发，首次可以不传 |

```json
{
  "code": 200, "message": "操作成功",
  "data": {"token": "<JWT>", "expiresIn": 604800, "id": 12, "username": "reader", "role": "USER"}
}
```

`role` 返回账号真实角色，取值 `USER`、`EDITOR` 或 `ADMIN`。`expiresIn` 为令牌有效期秒数，取后端 `jwt.expiration`（`application.yml` 默认 604800，即 7 天，以部署配置为准）。账号不存在、密码错误、角色不受支持和账号禁用都返回 `500` 和「邮箱或密码错误」。启用人机验证时，前端在密码输入框下展示这次错误，不直接打开滑块；同一精确邮箱随后 10 分钟内的提交缺票才返回 `4601`，用 `passwordRetry` 验票后再试。仍输错返回 `500` 并重新计时，下一次提交需要新票；成功清除状态。三种角色都能从公开入口登录，但签发的公开站令牌不能用于管理接口，见 [3.4](#34-用途隔离令牌与角色边界)。

### 3.2 发送邮箱登录验证码

```http
POST /web/login/email-code/send

{"email": "reader@example.com"}
```

| 字段 | 类型 | 必填 | 规则 |
| --- | --- | --- | --- |
| email | String | 是 | 与 3.1 相同的邮箱格式和大小写匹配规则 |
| captchaTicket | String | 人机验证开启时必填 | 来自 `loginCode` 场景的单次票据 |

资格为：账号已存在、已启用、角色为 `USER`、`EDITOR` 或 `ADMIN`，且请求邮箱与账号当前录入的邮箱一致。**不要求 `email_verified_at` 非空**：管理端创建账号时可以录入邮箱但不写该时间，公开站也不额外要求邮箱预验证；发送地址取自账号数据库中的邮箱，成功验证并消费一次性验证码即代表本次登录持有该邮箱，接口不会因此创建账号、修改资料或回写验证时间。

不符合资格时仍返回成功且不发送邮件，避免通过响应枚举账号：

```json
{"code": 200, "message": "操作成功", "data": null}
```

可重试的服务或限流错误按现有约定返回 HTTP 200 与 `code: 500`：

| message | 含义 |
| --- | --- |
| 邮箱验证码功能尚未启用 | `account-email.enabled=false` 或私有配置未完成 |
| 验证码发送过于频繁，请 60 秒后重试 | 同一账号同一用途 60 秒冷却 |
| 验证码发送次数已达上限，请稍后重试 | 同一账号每小时最多 10 次 |
| 验证码服务暂不可用，请稍后重试 | Redis 不可用 |
| 验证码邮件发送失败，请稍后重试 | SMTP 发送失败；本次验证码不保留 |

验证码 6 位数字，5 分钟有效，只能使用一次，单个验证码最多允许 5 次错误尝试；达到上限后该验证码失效。

### 3.3 邮箱验证码登录

```http
POST /web/login/email-code

{"email": "reader@example.com", "verificationCode": "123456"}
```

| 字段 | 类型 | 必填 | 规则 |
| --- | --- | --- | --- |
| email | String | 是 | 同 3.1 |
| verificationCode | String | 是 | 6 位半角数字；含空格、全角数字或其他字符按校验失败处理 |
| captchaTicket | String | 验码失败后的重试必填 | 来自 `loginCodeRetry` 场景，首次提交不需要 |

成功后返回与 3.1 相同结构的 `LoginVO`，`role` 为账号真实角色。登录时先按邮箱重新核对账号存在、启用状态和支持的角色（`USER`、`EDITOR`、`ADMIN`），再校验并一次性消费验证码，使用当前数据库中的 `token_version` 签发令牌。以下情况统一返回 `{"code":500,"message":"验证码错误或已过期，请重新获取"}`：验证码错误、已过期、已消费、账号不存在、账号禁用、角色不受支持。格式不合法时返回 `验证码必须为 6 位数字`，缺少验证码时返回 `登录验证码不能为空`。未知邮箱不会创建账号。

启用人机验证时，验码失败由前端在验证码输入框下显示错误；同一精确邮箱 10 分钟内再次提交缺票才返回 `4601`。验票后仍输错只反馈错误，下一次提交需要新票。重发邮件不清除挑战，验证码登录成功或超时才解除。

### 3.4 用途隔离、令牌与角色边界

- 公开站登录验证码使用独立用途 `WEB_LOGIN`，与管理端登录 `LOGIN`、绑定/换绑 `BIND`/`CHANGE`、解绑 `UNBIND` 的 Redis 键互不相同，任一用途的验证码都不能代替其他用途。管理端验证码登录规则不变，仍要求邮箱已通过验证且只允许 `ADMIN`、`EDITOR`。
- 公开站令牌与管理端令牌使用同一签名密钥和 `iss`，但 `aud` 不同：公开站为 `jwt.web-audience`（默认 `acgbox-web`，可用 `ACGBOX_WEB_JWT_AUDIENCE` 覆盖），管理端为 `jwt.audience`（默认 `acgbox-admin`）。管理端解码器只接受 `acgbox-admin`，公开站令牌在解码阶段就被拒绝。
- 因此公开站令牌访问任何需要管理端身份认证的接口都返回 HTTP 401，包括 `/admin/**` 和 `/anime`、`/book` 等根路径业务接口；即使令牌中的 `role` 是 `EDITOR` 或 `ADMIN`，也不会进入权限映射。管理端登录入口仍拒绝 `USER`。`role` 只用于前端展示，不是管理权限凭证，前端不能只靠界面隐藏实现隔离。
- 账号被禁用或删除后，或修改资料、重置密码导致 `token_version` 变化后，已签发的公开站令牌在下一次请求时返回 HTTP 401，需要重新登录。
- 公开站暂无单独的退出登录接口，当前也无法通过管理端退出；客户端删除本地令牌即可结束本次使用，服务端使令牌失效需账号资料变更。令牌刷新（refresh token）仍未实现。
- 本次变更之前签发的公开站令牌使用管理端受众且只可能属于 `USER`，服务端无法单独识别来源。这类旧令牌在到期前仍按 `USER` 处理：访问管理接口返回 HTTP 403，不会获得管理权限；已有用户端会话仍可正常浏览目录和详情（这两个接口本身匿名）。删除本地令牌或等待过期即可退出。
- 当前公开站独立认证链只匹配本人资料、本人收藏可见性、本人收藏读写、本人收藏列表的 GET 以及本人评论发布、删除、点赞的 POST、DELETE、PUT，使用 `jwt.web-audience`；公开目录动画、书籍分页和公开评论列表共用另一条匿名链，携带公开站令牌时解析账号，无令牌按游客处理。游客个人主页和公开收藏列表另有单独的匿名链，不解析 Bearer 令牌；其余路径不会因此扩大访问权限。`jwt.web-audience` 与管理端 `jwt.audience` 相同会导致应用启动失败。

### 3.5 邮箱注册

| 路径 | 方法 | 说明 |
| --- | --- | --- |
| `/web/register/email-code/send` | POST | 发送注册验证码 |
| `/web/register` | POST | 提交注册 |

两个路径匿名可调用，且只放行准确的 POST；其他方法、`/web/register/*` 下未列出子路径和 `/web/**` 其他未公开路径仍需认证。

**发送注册验证码**

```http
POST /web/register/email-code/send
{"email": "reader@example.com"}
```

| 字段 | 类型 | 必填 | 规则 |
| --- | --- | --- | --- |
| email | String | 是 | 邮箱格式，最长 254 字符 |
| captchaTicket | String | 人机验证开启时必填 | 来自 `registerCode` 场景的单次票据 |

成功统一返回 `{"code":200,"message":"操作成功","data":null}`，不因邮箱是否已注册而变化。已注册邮箱也会走同一受理流程并可能收到验证码，但提交注册时会被拒绝并提示使用登录。

注册邮箱只去除首尾空格，保留原始大小写，并按这一精确值保存、发码、验码和查重。`Case-Test@example.com` 与 `case-test@example.com` 视为两个不同地址，可以分别获取验证码并各自注册；若邮件服务商本身不区分大小写，两者可能投递到同一信箱，那是邮件服务的行为，服务端仍按精确地址处理。

限流与错误：

| message | 含义 |
| --- | --- |
| 验证码发送过于频繁，请 60 秒后重试 | 同一邮箱 60 秒冷却 |
| 验证码发送次数已达上限，请稍后重试 | 同一邮箱每小时最多 10 次 |
| 请求过于频繁，请稍后再试 | 同一请求来源 10 分钟内超过 10 次 |
| 验证码服务暂不可用，请稍后重试 | Redis 不可用 |
| 验证码邮件发送失败，请稍后重试 | SMTP 发送失败，本次验证码不保留 |
| 邮件服务尚未配置 | SMTP 账号或发件地址缺失 |
| 邮箱验证码功能尚未启用 | `account-email.enabled=false` |

请求来源取后端连接的 TCP 对端地址，不读取 `X-Forwarded-For` 等客户端可伪造的转发头；部署在反向代理后时，如需按真实客户端限流，应在代理层完成并让后端只信任该代理连接。验证码 6 位数字、5 分钟有效、一次性，单个验证码最多允许 5 次错误尝试。注册验证码按注册用途和去空格后的精确邮箱建立 Redis 记录（保留大小写），不绑定账号 ID，不同大小写的验证码互不通用，也不能与登录（`LOGIN` / `WEB_LOGIN`）或绑定、换绑、解绑用途的验证码互相代替。注册键使用独立版本命名空间，本次调整后旧版按小写共享的临时验证码自然失效，需要重新获取。

**提交注册**

```http
POST /web/register
{"email": "reader@example.com", "verificationCode": "123456", "password": "示例密码"}
```

| 字段 | 类型 | 必填 | 规则 |
| --- | --- | --- | --- |
| email | String | 是 | 邮箱格式，最长 254 字符；去除首尾空格后保存，保留原始大小写，按精确值判断是否已注册 |
| verificationCode | String | 是 | 6 位半角数字 |
| password | String | 是 | 按 BCrypt 保存，最多 72 个 UTF-8 字节 |
| captchaTicket | String | 验码失败后的重试必填 | 来自 `registerCodeRetry` 场景，首次提交不需要 |

```json
{
  "code": 200, "message": "操作成功",
  "data": {"token": "<JWT>", "expiresIn": 604800, "id": 11, "username": "box_0011", "role": "USER"}
}
```

- 账号字段全部由服务端决定：`role` 固定 `USER`、`enabled` 为 true、写入 `email_verified_at`、`token_version` 为 0。请求中额外传入的 `id`、`username`、`role` 等字段会被忽略，不能借此登录、改密或修改已有账号。
- 用户名由 `user_account` 现有自增 ID 派生，格式为 `box_` 加至少四位数字：ID 11 得到 `box_0011`，ID 10000 得到 `box_10000`，不截断，允许跳号。历史手工用户名占用同一编号时，按唯一约束识别并改用下一个编号重试；重试次数有界。
- 完全相同的邮箱（仅首尾空格不同视为相同）已存在时返回 `{"code":500,"message":"该邮箱已注册，请直接登录"}`，不会创建或修改账号，也不会消耗验证码；大小写不同的邮箱属于不同地址，可以分别注册。并发提交同一精确邮箱时，由注册事务内按原始值分配的邮箱咨询锁与数据库 email 唯一索引共同保证只创建一个账号。
- 验证码错误、已过期、已消费、大小写与发码时不一致或用途不符时返回 `{"code":500,"message":"验证码错误或已过期，请重新获取"}`。
- 启用人机验证时，注册验码失败先在验证码输入框下反馈；同一精确邮箱 10 分钟内再次提交缺票才返回 `4601`，应使用 `registerCodeRetry` 领取新票。重发邮件不清除挑战。
- 注册成功立即返回公开站令牌，`aud` 为 `jwt.web-audience`，只能用于公开站请求，访问管理接口返回 HTTP 401。已有账号仍通过 [3.1](#31-邮箱密码登录) 或 [3.3](#33-邮箱验证码登录) 登录，注册不会修改已有账号。
- `account-email` 关闭时不发码和验码；SMTP 参数缺失时发送返回「邮件服务尚未配置」。提交保护依赖 Redis，Redis 不可用时返回「验证码服务暂不可用，请稍后重试」，不会跳过校验。

### 3.6 人机验证与验证码提交保护

匿名调用 `GET /web/auth/captcha-config`。关闭时 `data` 为 `{"enabled":false}`，开启时为 `{"enabled":true}`。

开启后调用 `GET /web/auth/captcha/challenge?scene=registerCode` 取图。用途支持 `registerCode`（注册发码）、`loginCode`（登录发码）、`passwordRetry`（密码登录重试）、`loginCodeRetry`（验证码登录重试）、`registerCodeRetry`（注册验码重试）。响应禁止缓存，`Result.data` 为 [天爱 Web SDK 1.5.6](https://doc.captcha.tianai.cloud/) 的原生滑块载荷：

```json
{
  "code": 200, "message": "操作成功",
  "data": {
    "id": "<挑战ID>", "type": "SLIDER",
    "backgroundImage": "<Base64 图片>", "templateImage": "<Base64 拼块>",
    "backgroundImageWidth": 590, "backgroundImageHeight": 360,
    "templateImageWidth": 110, "templateImageHeight": 360
  }
}
```

将 SDK 产生的原生 `{id,data}` 原样 POST 到 `/web/auth/captcha/verify`，其中 `data` 是 SDK 轨迹对象。不要另传用途或改写坐标；后端按挑战 ID 查用途。成功时 `Result.data` 为 `{"captchaTicket":"<单次业务票据>"}`。

每张挑战有效 **120 秒**，只能尝试校验一次；失败或过期后重新取图，页面取消不触发业务操作。通过后将 `captchaTicket` 加到对应的发码或重试请求体中。票据有效 **120 秒**、只能原子消费一次，无法跨用途使用。注册提交及邮箱验证码登录仍使用邮件中的六位验证码，成功响应不变。取票或验票失败不校验密码或邮件验证码，不延长挑战窗口。

| HTTP | Result.code | 前端处理 |
| --- | --- | --- |
| 200 | 4601 | 打开当前动作的人机验证；密码或邮件验证码输错本身返回 `500`，不自动打开滑块 |
| 200 | 4602 | 挑战、轨迹或票据无效、过期或已使用；重新请求挑战 |
| 200 | 4603 | 验证暂不可用，可稍后重试；关闭时取图和验码也返回此码 |
| 429 | 429 | 读取 `data.retryAfterSeconds` 倒计时；响应同时有 `Retry-After` |

```json
{"code": 429, "message": "操作过于频繁，请稍后再试", "data": {"retryAfterSeconds": 37}}
```

- 取图和滑块验码按来源共用 **20 次 / 60 秒**，在解析验码请求体前计数，与邮件验证码提交额度独立。
- `POST /web/register` 与 `POST /web/login/email-code` 按来源共用 **20 次 / 60 秒**，在解析请求体之前占用额度，参数不合法或验证码缺失的请求也占用。
- 同一精确邮箱、同一用途在 **10 分钟内累计最多 10 次失败**。验证码错误、未填、过期或账号不符合要求均计入；从第一次失败起计时，重发或被拦不会重置或续期，成功验码或窗口到期时清除。仍保留单码 5 分钟、5 次错误即失效及一次性消费。
- 提交保护与人机验证开关独立。来源取容器解析的远端地址，业务代码不读取客户端自填的转发头。反代后的默认来源可能是代理地址；生产应限制后端只能由可信代理访问、由代理覆盖外部传入的转发头，并配置容器仅信任这些代理，验证获得真实客户端地址后再对外开放。

**配置**：`ACGBOX_WEB_CAPTCHA_ENABLED=false` 为默认值；开启只需设为 `true` 并保证各后端实例使用同一 Redis，挑战兑换和票据消费通过 Redis Lua 原子执行。Java 使用 Maven Central 的天爱核心库 1.5.6，不引入 Spring Boot Starter；Vue 使用同版本 SDK。底图由应用本地绘制，拼块模板随核心库提供，许可随打包产物附带。旧验证码应用 ID 和密钥不再使用，腾讯云 COS 配置不受影响。配置模板见 `config/application-secrets.example.yml`。

后端专项验收使用 JDK 21、Spring Boot 4.0.6、天爱核心库 1.5.6 和隔离 Redis 7.4.12。

限流可配置为正整数：`ACGBOX_WEB_OTP_SOURCE_LIMIT`（20）、`ACGBOX_WEB_OTP_SOURCE_WINDOW_SECONDS`（60）、`ACGBOX_WEB_OTP_EMAIL_LIMIT`（10）、`ACGBOX_WEB_OTP_EMAIL_WINDOW_SECONDS`（600）。使用项目既有独立 Redis 实例部署，邮箱计数和验码在同一原子脚本执行。SMTP、Redis 与现有验证码配置仍按第 3.2、3.5 节准备。

## 4. 本地联调

后端使用获授权的隔离配置启动后，默认直连基址为 `http://localhost:8080`；端口以启动日志为准。Vue 开发代理使用 `/api` 前缀，例如 `/api/web/anime/detail/7` 会转发至后端 `/web/anime/detail/7`；登录接口同理，`/api/web/login/email-password` 转发至 `/web/login/email-password`。
若本地后端端口有覆盖，前端联调时需使用相同的代理目标。浏览目录和详情不需要 JWT；登录接口匿名可调用，成功后公开站令牌只用于公开站请求，不能携带到管理端接口。管理端权限不受影响。

## 5. 本人资料

| 方法 | 后端路径 | 用途 |
| --- | --- | --- |
| GET | `/web/account/profile` | 读取当前账号自己的资料，也可用于刷新页头 |
| POST | `/web/account/profile` | 以 `multipart/form-data` 保存当前账号资料 |

两路均传 `Authorization: Bearer <公开站JWT>`；仅接受公开站受众，已启用的 USER、EDITOR、ADMIN 都只能访问自己。账号由令牌 `sub` 决定，不接收目标用户 ID。令牌无效、会话失效、错误受众或匿名请求返回 HTTP 401，成功均使用相同的 `Result.data`：

```json
{
  "code": 200,
  "message": "操作成功",
  "data": {
    "username": "box_0001",
    "nickname": null,
    "bio": null,
    "avatarUrl": null,
    "maskedEmail": "r***@example.com",
    "emailVerified": true
  }
}
```

没有资料行时 `nickname`、`bio`、`avatarUrl` 均为 null，GET 不创建记录。展示名为空时用 `username`，头像为空时用字母头像；没有邮箱时 `maskedEmail` 为 null。账号编号、脱敏邮箱和验证状态只读。

| POST 表单 | 规则 |
| --- | --- |
| `nickname` | 每次必传，去除两端空白后最多 20 个 Unicode 码点，可重名，空白保存为 null |
| `bio` | 每次必传，最多 160 个 Unicode 码点，按纯文本展示并保留内部换行，空白保存为 null |
| `avatarAction` | 每次必传，`KEEP` 保留保存时的当前头像，`REPLACE` 更换，`RESET` 恢复默认 |
| `avatar` | 仅 `REPLACE` 时提交一个文件，真实格式为 PNG/JPEG、尺寸 512 × 512、单文件不超过 2 MiB；其他操作不得带文件 |

头像地址由后端生成，客户端不能传 URL。普通校验或上传失败沿用业务 `Result` 错误；超限返回 HTTP 413。上传失败不更新资料；数据库确认回滚时后端尝试清理刚上传的对象。替换和重置不会自动删除旧头像对象。未开 COS 时仍可保存文本和重置头像。

在目标库由用户应用 `sql/20261204_create_user_profile.sql` 后再启用资料功能。头像复用 `storage.cos` 配置；受限 COS 账号需对指定桶 `avatar/*` 允许上传及清理失败对象，不改变封面目录权限。

## 6. 本人收藏可见性

| 方法 | 后端路径 | 用途 |
| --- | --- | --- |
| GET | `/web/account/collection-visibility` | 读取本人设置，不创建资料行 |
| POST | `/web/account/collection-visibility` | 提交 JSON 保存本人设置 |

Vue 通过 `/api/web/account/collection-visibility` 访问。与本人资料相同，使用公开站 Bearer JWT；已启用的 USER、EDITOR、ADMIN 只可访问自己的设置，不传目标账号 ID。成功响应包含 `Cache-Control: no-store`。匿名、会话失效或使用管理端令牌时返回 HTTP 401。

POST 必须传 JSON 布尔字段 `collectionPublic`，例如 `{"collectionPublic":true}`；缺字段、null、字符串或数字均返回业务错误，不写入开关。两种方法成功响应形状相同：

```json
{"code":200,"message":"操作成功","data":{"collectionPublic":false}}
```

`true` 表示所有人可见，`false` 表示仅自己可见。旧资料及无资料行默认 `false`；首次保存可以建立资料行。该接口不覆盖昵称、简介和头像，原有资料保存也不会覆盖此开关。

目标库先执行 `sql/20261204_create_user_profile.sql`，再执行 `sql/20261205_add_user_collection_visibility.sql`。第二个脚本是本接口的前置条件，不是原有资料接口的前置条件。本轮没有访客收藏读取接口或公开个人主页；今后实现公开列表时，服务端必须在查询、统计或返回他人收藏前校验此开关，缺记录按私密处理。

## 7. 收藏、个人评分与社区评分

| 方法 | 后端路径 | 用途 |
| --- | --- | --- |
| GET | `/web/account/collection` | 读取本人对一部作品的收藏状态与评分 |
| POST | `/web/account/collection/status` | 设置、切换或取消本人收藏 |
| POST | `/web/account/collection/rating` | 设置或清除本人评分 |
| POST | `/web/account/collection/save` | 一次保存状态和评分，或取消收藏 |
| GET | `/web/catalog/rating-summary` | 游客读取社区评分聚合 |

两个原有写路径和新的 `/save` 都要求公开站 `Authorization: Bearer <JWT>`，只接受公开站受众；账号由令牌 `sub` 决定，不接收目标账号 ID。匿名、错误受众或会话失效返回 HTTP 401。社区评分接口匿名可读。

### 7.1 本人收藏与评分

GET 参数为 `targetType=ANIME|BOOK` 和 `targetId=正整数`。未收藏时两项均为 null：

```json
{"code":200,"message":"操作成功","data":{"status":null,"rating":null}}
```

`status` 取值：`WANT`（想看）、`DOING`（在看）、`DONE`（看过）、`ON_HOLD`（搁置）、`DROPPED`（抛弃）；动画和书籍统一使用这组展示文案。

```http
POST /web/account/collection/status

{"targetType":"ANIME","targetId":7,"status":"DOING"}
```

`status` 字段必须显式提供，值为 null 时取消收藏。切换状态保留已有评分；取消收藏连同个人评分一起删除。重复或并发提交同一作品只保留一条收藏，不会重复创建。

```http
POST /web/account/collection/rating

{"targetType":"ANIME","targetId":7,"rating":8}
```

`rating` 字段必须显式提供，只接受 1 到 10 的整数；`0`、小数、字符串、布尔值或越界值都返回业务错误，不会隐式转成 null 或整数。显式 null 清除评分并保留收藏。未收藏时评分返回“请先收藏作品后再评分”，不会自动创建收藏，也不会恢复已删除的记录。

两种写操作成功后都返回最终状态：

```json
{"code":200,"message":"操作成功","data":{"status":"DONE","rating":8}}
```

取消收藏后返回 `{"status":null,"rating":null}`。错误沿用现有业务 `Result`（HTTP 200、`code` 为 500、`message` 为可展示提示）；作品不存在、被隐藏或未公开时返回“作品不存在或未公开”。作品类型和 ID 校验与公开详情一致，动画与书籍的相同数字 ID 互相独立。

### 7.2 一次保存状态与评分

```http
POST /web/account/collection/save

{"targetType":"ANIME","targetId":7,"status":"DONE","rating":8}
```

- `status` 和 `rating` 字段都必须显式提供，允许 null；缺失字段报业务错误。
- 两者都为 null 表示取消收藏，连同个人评分一起删除。
- `status` 非空、`rating` 为 null 表示收藏但不打分；如果原记录已有评分，会明确清空该评分。
- `status` 为 null、`rating` 非空拒绝，返回“取消收藏时不能提交评分”。
- `status` 只接受 `WANT`、`DOING`、`DONE`、`ON_HOLD`、`DROPPED`；`rating` 只接受 1 到 10 的整数。状态和评分在同一条记录、同一事务中保存，避免两次写入之间出现中间状态。
- 成功返回最终状态，例如 `{"code":200,"message":"操作成功","data":{"status":"DONE","rating":8}}`；取消后为 `{"status":null,"rating":null}`。

### 7.3 社区评分

```http
GET /web/catalog/rating-summary?targetType=ANIME&targetId=7
```

匿名可读，只返回聚合值：

```json
{"code":200,"message":"操作成功","data":{"average":8.3,"count":3,"distribution":[0,0,0,0,0,0,0,2,1,0]}}
```

- `average` 是 1 到 10 分的平均分，保留一位小数；没有有效评分时为 null。
- `count` 是参与评分的账号数，没有评分时为 0。
- `distribution` 固定十项，依次对应 1 到 10 分，每项为非负整数。
- 只统计公开作品下 `user_collection.rating` 的 1 到 10 有效评分，不读取管理端 `personal_rating`，也不返回任何账号或单条评分。
- 隐藏或不存在作品返回“作品不存在或未公开”。
- 详情与目录列表共用同一 Redis 聚合缓存，按 `ANIME`/`BOOK` 和作品 ID 隔离；缓存有效期 5 分钟，零评分也会缓存。评分变化在事务提交后失效缓存，版本 CAS 防止旧查询覆盖新值；Redis 故障时自动回退 PostgreSQL，已成功的收藏或评分不会因此回滚。

### 7.4 数据库与部署

在目标库执行 `sql/20261206_create_user_collection.sql`。脚本只依赖 `public.user_account`，可在 `20261204_create_user_profile.sql`、`20261205_add_user_collection_visibility.sql` 之后或独立执行；不会修改用户资料、收藏可见性或其他既有表，可重复执行。

本轮把 `user_collection.target_id` 对齐为 `integer`，与 `anime.id`、`book.id` 一致；`user_id` 仍为 `bigint`。新装库执行 `20261206_create_user_collection.sql` 即得到 integer 列。已经执行过旧版 `20261206`（当时 `target_id` 为 bigint）的库，需在目标库补执行 `sql/20261207_align_user_collection_target_id.sql`：脚本只在 `target_id` 仍为 bigint 时转换，已经对齐或新装库不会重复改表，转换后收藏、评分、主键和索引均保留。两个脚本都可重复执行。

`20261207` 的转换与脚本事务同成败；若存量 `target_id` 超出 integer 范围，转换语句报错并回滚整个脚本，原数据保持不变，不会截断或删除记录，需要先人工核查超范围记录后再执行。该脚本使用 PostgreSQL 匿名代码块，请使用 psql、Navicat 等支持 `$$` 块的客户端执行。

`user_collection` 以 `(user_id, target_type, target_id)` 为唯一标识；`rating` 由数据库约束在 1 到 10，状态受枚举约束，删除账号时收藏随外键级联删除。`user_profile.collection_public` 仍只负责个人收藏列表可见性，与收藏内容的读写分开。

本轮目录收藏筛选、一次保存和社区评分缓存复用 `user_collection`，不新增表或数据库迁移；运行环境需具备现有 Redis 配置，Redis 故障时目录评分自动回退 PostgreSQL，收藏和评分写入仍以数据库事务结果为准。

## 8. 个人主页与收藏列表

Vue 公开站使用 `/users/:userId` 展示个人主页；本人从已登录头像进入自己的路径。后端路径与页面路径不同：

| 方法 | 后端路径 | 认证 |
| --- | --- | --- |
| GET | `/web/users/{userId}/profile` | 游客可读 |
| GET | `/web/users/{userId}/collections` | 游客可读，按本人公开设置 |
| GET | `/web/account/collections` | 公开站 Bearer JWT，只读取本人 |

两个 `/web/users/{userId}/**` 路径匿名可访问，即使请求携带本人或管理端令牌，也只按公开视角返回，不会获得本人特权。`/web/account/collections` 只按 JWT `sub` 定位账号，不接收 `userId`；退出登录、换号或令牌失效后不能再读取。三个接口成功响应都带 `Cache-Control: no-store`。

### 8.1 公开资料

```http
GET /web/users/2/profile
```

```json
{"code":200,"message":"操作成功","data":{"username":"box_0002","nickname":"昵称","avatarUrl":"https://img.example.invalid/a.png","bio":"简介"}}
```

- 只返回 `username`、`nickname`、`avatarUrl`、`bio`，不返回邮箱、脱敏邮箱、验证状态、角色或其他账号信息。
- 账号不存在或已禁用返回业务错误 `用户不存在或已被禁用`。
- 没有 `user_profile` 记录时 `username` 仍然有效，`nickname`、`avatarUrl`、`bio` 为 null，由前端沿用现有回退（昵称显示账号编号、头像显示默认字母头像）。
- 本人资料仍使用 [第 5 节](#5-本人资料) 的 `GET /web/account/profile`，不重复实现。

### 8.2 收藏列表

```http
GET /web/account/collections?targetType=ANIME&status=DONE&page=1
GET /web/users/2/collections?targetType=BOOK&page=2
```

| 参数 | 规则 |
| --- | --- |
| page | 页码从 1 开始，省略为 1，只接受正整数；非法值返回业务错误 |
| targetType | 可省略；`ANIME` 或 `BOOK`，大小写敏感 |
| status | 可省略；`WANT`、`DOING`、`DONE`、`ON_HOLD`、`DROPPED` |

每页固定 20 条，客户端不能调整。排序为 `createdAt` 倒序，同一时间按 `targetType`、`targetId` 升序稳定分页。类型和状态可以同时筛选，动画与书籍的相同数字 ID 分别成行。

公开可见：

```json
{
  "code": 200, "message": "操作成功",
  "data": {
    "visible": true,
    "rows": [{"targetType": "ANIME", "targetId": 7, "name": "示例动画", "coverUrl": null,
              "status": "DONE", "rating": 8, "createdAt": "2026-12-01T10:00:00", "available": true}],
    "total": 21, "page": 1, "pageSize": 20, "totalPages": 2
  }
}
```

私密时公开列表只返回可见性，不查询也不返回条目、总数、统计和评分：

```json
{"code":200,"message":"操作成功","data":{"visible":false}}
```

- 本人列表始终 `visible:true`，包含已下架或已删除的作品：这些行 `available:false`、`name:null`、`coverUrl:null`，页面显示“作品暂不可查看”且不提供详情入口，但仍计入本人总数。
- 公开列表只保留当前可公开、且主表仍存在的作品，`total` 与条目使用同一过滤条件，只统计这些作品；行内 `available` 为 true。
- `rating` 为本人评分，取值 1 到 10 或 null；`createdAt` 是首次收藏时间，之后修改状态或评分不会改变它。
- `user_profile.collection_public` 缺省或没有资料行时按私密处理；关闭公开后下一次请求立即生效。公开列表不返回本人已隐藏的作品名称、封面或数量。
- 账号不存在或禁用时返回 `用户不存在或已被禁用`；参数非法返回对应业务错误，均沿用现有 `Result`（HTTP 200、`code` 500）。

## 9. 公开作品评论

评论独立于收藏和个人评分，不要求先收藏作品；游客可读，登录账号可发，作者可删除本人评论。

| 方法 | 后端路径 | 认证 |
| --- | --- | --- |
| GET | `/web/catalog/comments` | 游客可读；携带公开站 JWT 时附带本人已赞状态 |
| POST | `/web/account/comments` | 公开站 Bearer JWT |
| PUT | `/web/account/comments/{commentId}/like` | 公开站 Bearer JWT |
| DELETE | `/web/account/comments/{commentId}` | 公开站 Bearer JWT |

公开读取路径允许游客；携带公开站 JWT 时解析当前账号，仅用于 `likedByMe`，公开内容、分页和排序不变；无效令牌由认证链返回 401，不降级为游客。发布、点赞和删除只按 JWT `sub` 定位当前账号，不接受请求中的作者 ID；管理端隐藏接口见管理端接口文档。

### 9.1 公开评论列表

```http
GET /web/catalog/comments?targetType=ANIME&targetId=7&page=1
```

| 参数 | 规则 |
| --- | --- |
| targetType | 必填；`ANIME` 或 `BOOK`，大小写敏感 |
| targetId | 必填；作品正整数 ID，与公开详情范围一致 |
| page | 可选；从 1 开始，省略为 1，只接受正整数 |

```json
{
  "code": 200, "message": "操作成功",
  "data": {
    "rows": [{"id": "9007199254740993", "authorId": "1", "username": "box_0001",
              "nickname": "昵称", "avatarUrl": "https://img.example.invalid/1.png",
              "content": "第一行\n第二行", "createdAt": "2026-12-07T10:00:00",
              "likeCount": 3, "likedByMe": true}],
    "total": 21, "page": 1, "pageSize": 20, "totalPages": 2
  }
}
```

- 每页固定 20 条，按 `createdAt` 倒序；同一时间按评论 ID 降序，分页不重叠。上例为登录账号；游客结构与总数相同，但 `likedByMe` 为 false。
- `id` 和 `authorId` 是十进制字符串，避免浏览器丢失 bigint 精度；`targetId` 仍为整数。
- 公开行包含 `id`、`authorId`、`username`、`nickname`、`avatarUrl`、`content`、`createdAt`、`likeCount`、`likedByMe`，不返回邮箱、角色或其他账号信息。`username` 来自账号；`nickname`、`avatarUrl` 来自个人资料，缺失时为 null，由前端沿用现有回退。头像链接使用公开站路径 `/users/:userId`。
- `likeCount` 是 PostgreSQL 保存的非负点赞总数，游客也能看到。`likedByMe` 游客固定 false；登录用户按当前账号从 Redis 集合批量读取，Redis 故障时为 null 表示未知，但列表和总数仍可正常返回。
- 只返回当前公开作品下未被管理员隐藏、且作者账号仍启用的评论；没有评论时 `total=0`、`totalPages=0`、`rows=[]`。
- 成功响应带 `Cache-Control: no-store` 和 `Vary: Authorization`，避免浏览器继续展示已被隐藏或删除的评论，也避免个人点赞状态被共享缓存。
- 作品不存在或已隐藏时返回业务错误“作品不存在或未公开”，不会返回其他作品的评论。动画和书籍的相同数字 ID 互相独立。
- 管理端隐藏或作者删除后，下一次刷新立即不再返回该评论，总数同步减少。

### 9.2 发布评论

```http
POST /web/account/comments
Authorization: Bearer <web-token>

{"targetType":"ANIME","targetId":7,"content":"第一行\n第二行"}
```

成功返回新评论的公开行，结构同 9.1：

```json
{"code":200,"message":"操作成功","data":{"id":"9","authorId":"1","username":"box_0001","nickname":"昵称","avatarUrl":"https://img.example.invalid/1.png","content":"第一行\n第二行","createdAt":"2026-12-07T10:00:00","likeCount":0,"likedByMe":false}}
```

- 新评论尚未被点赞，返回的 `likeCount` 为 0、`likedByMe` 为 false。
- `content` 必须是字符串，去除两端空白后保留内部换行；按 Unicode 码点计数 1 到 500。空内容、非文本或超长返回业务错误。
- 只允许对当前公开作品发布；作品隐藏、不存在或 ID 非法返回错误。发布不要求收藏或评分，也不自动创建收藏。
- 同一账号跨作品 10 秒最多发布一次。命中限流时返回真实 **HTTP 429**，沿用现有 `WebAuthException` 约定：

```json
{"code":429,"message":"操作过于频繁，请稍后再试","data":{"retryAfterSeconds":7}}
```

同时返回 `Retry-After` 响应头（秒）。Redis 不可用时不会写入评论，返回业务错误“评论服务暂不可用，请稍后重试”；普通业务错误仍为 HTTP 200、`code=500`。

### 9.3 点赞与取消点赞

```http
PUT /web/account/comments/9/like
Authorization: Bearer <web-token>
Content-Type: application/json

{"liked":true}
```

```json
{"code":200,"message":"操作成功","data":{"likeCount":3,"likedByMe":true}}
```

- `liked` 字段必须显式提供布尔值，`true` 点赞、`false` 取消；不接受字符串或数字。
- 同一账号重复点赞、重复取消是幂等的，不会重复增减总数；两个不同账号同时点赞分别计数，不会互相覆盖。
- 点赞总数由 PostgreSQL `work_comment.like_count` 保存，Redis 每个评论一个集合保存已点赞账号；只有集合成员实际变化时才原子增减总数，取消后不会低于 0。
- 游客可读取 `likeCount`，但不能点赞；未登录或错误受众返回 HTTP 401。
- 评论被管理员隐藏、作者已删除、评论作者已禁用或作品未公开时不能点赞，返回“评论不存在或已隐藏”或“作品不存在或未公开”。作者可以点赞自己的评论，按普通账号处理。
- Redis 不可用时，评论列表和总数仍可读取，`likedByMe` 为 null；点赞写入返回业务错误“点赞服务暂不可用，请稍后重试”。Redis 集合丢失时允许重新点赞，PostgreSQL 已有总数保留，不自动重置或反向补偿。
- 点赞切换会在 Redis 中留下短期操作标记：`PENDING` 表示集合已切换但 PostgreSQL 计数待确认，相同目标重试会补做且只补做一次增减；数据库成功后改为 `DONE`，相同目标重复请求只读取当前总数，不再增减。`DONE` 在集合成员仍存在时生效；集合丢失后忽略旧标记并允许重新点赞；取消点赞同样适用。标记有短期 TTL，不构成持久操作日志。
- 作者删除评论时尽力删除对应 Redis 集合；Redis 故障时数据库删除仍成功，残留集合由运维清理。

### 9.4 删除本人评论

```http
DELETE /web/account/comments/9
Authorization: Bearer <web-token>
```

```json
{"code":200,"message":"操作成功","data":null}
```

- 删除条件同时包含评论 ID 和当前账号 ID，只有作者本人能删除；非作者或评论不存在返回“评论不存在或无权删除”。
- 作者删除为物理删除，删除后公开列表和总数立即排除该记录，管理端也不再返回。
- 管理员隐藏不改变作者删除能力，但被隐藏评论不会出现在公开列表。

### 9.5 数据库与部署

新装库直接使用 `sql/public.sql`，其中 `public.work_comment` 已包含 `like_count integer NOT NULL DEFAULT 0`。已经存在 `work_comment` 的目标库需单独执行 `sql/20261209_add_work_comment_like_count.sql`，只新增点赞总数列和非负约束，不建点赞关系表；已有评论从 0 开始，脚本可重复执行且不会重置历史计数。

- `target_type` 与整数 `target_id` 共同定位作品，动画和书籍相同数字 ID 互不影响；`author_id` 关联 `user_account.id`，删除账号时评论级联删除；评论 ID 为独立 bigint。
- `visibility` 只取 `VISIBLE`、`HIDDEN`，管理员隐藏时保留记录；作者删除为物理删除。
- 公开分页索引为 `(target_type, target_id, visibility, created_at DESC, id DESC)`，同时支撑作品分页和管理端可见性筛选。
- 文本落库前已在应用层去除两端空白并校验 1 到 500 个 Unicode 码点，数据库 `char_length` 约束作为兜底。
- Redis 键 `acgbox:web-comment:likes:{commentId}` 保存点赞账号集合，不设固定 TTL；`like_count` 是总数事实源。点赞和取消使用短操作锁、集合原子切换和数据库原子增减；数据库写失败时按操作令牌条件撤销，避免覆盖同一账号之后的新操作。
