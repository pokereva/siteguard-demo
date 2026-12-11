# 违禁词站点检测 Demo · 前后端接口契约 v1

后端：Java 21（JDK HttpServer，零框架），默认监听 `http://127.0.0.1:8080`，静态页从 `web/` 目录提供。
前端：`web/index.html` + `web/style.css` + `web/app.js`，原生 HTML/CSS/JS，不引入任何 CDN 与构建步骤。

## 0. 通用约定

- 路径全部小写、下划线分隔、名词复数、不带 `.json` 后缀（手册 前后端规约 第 1 条）。
- JSON key 一律 lowerCamelCase（手册 前后端规约 第 4 条）。
- 时间字符串统一 `yyyy-MM-dd HH:mm:ss`（GMT）。
- 成功响应统一信封：

```json
{ "code": "00000", "message": "success", "requestId": "req_ab12cd", "data": {} }
```

- 失败响应使用 HTTP 4xx/5xx + 下述四段信息（手册 前后端规约 第 3 条）：

```json
{ "code": "A0400", "message": "depth must be between 1 and 4",
  "userTip": "抓取深度需在 1-4 之间", "requestId": "req_ab12cd" }
```

- 列表字段为空时返回 `[]` / `{}`，绝不返回 `null`（手册 前后端规约 第 2 条）。
- 枚举值：

| 枚举 | 取值 |
| --- | --- |
| taskStatus | `RUNNING` `SUCCESS` `FAILED` `CANCELLED` |
| phase | `RESOLVING` `CRAWLING` `IMAGE_CHECKING` `LLM_REVIEWING` `DONE` |
| riskLevel | `HIGH` `MEDIUM` `LOW` `NONE` |
| hitField | `TITLE` `TEXT` `META` `ALT` `FILENAME` `IMAGE` |
| llmReview | `CONFIRMED` `UNCERTAIN` `FALSE_POSITIVE` `SKIPPED` |
| imageVerdict | `PROHIBITED` `CLEAN` `ERROR` `SKIPPED` |
| category | `GAMBLING` `PORN` `DRUG` `FRAUD` `CUSTOM` |

## 1. GET /api/system_status

```json
{ "code": "00000", "message": "success", "requestId": "req_1", "data": {
  "status": "UP",
  "version": "0.1.0",
  "llmEnabled": true,
  "visionEnabled": true,
  "llmModel": "deepseek-chat",
  "wordCount": 42,
  "categoryCount": 4,
  "uptimeSeconds": 128,
  "crawlDefault": { "depth": 2, "maxPages": 50, "concurrency": 8, "timeoutMs": 10000 }
} }
```

## 2. GET /api/word_categories

内置词库（只读，用于界面勾选）。`enabled` 表示该词是否参与本次检测（前端本地管理）。

```json
{ "code": "00000", "message": "success", "requestId": "req_2", "data": {
  "categories": [
    { "category": "GAMBLING", "name": "赌博", "riskLevel": "HIGH", "words": [
      { "word": "赌博", "aliasCount": 6, "aliases": ["赌 博", "赌|博", "dubo"] }
    ] },
    { "category": "PORN", "name": "色情", "riskLevel": "HIGH", "words": [] },
    { "category": "DRUG", "name": "毒品", "riskLevel": "HIGH", "words": [] },
    { "category": "FRAUD", "name": "诈骗黑产", "riskLevel": "MEDIUM", "words": [] }
  ]
} }
```

## 3. GET /api/custom_words · POST /api/custom_words · DELETE /api/custom_words?word=xxx

页面上的“额外词库”入口，内存保存（进程内），重启即清空。

- GET →

```json
{ "code": "00000", "message": "success", "requestId": "req_3",
  "data": { "words": [ { "word": "测试违禁词", "category": "CUSTOM", "addedAt": "2026-12-11 10:55:01" } ] } }
```

- POST body `{ "word": "测试违禁词" }` → `{ "code": "00000", "data": { "word": "测试违禁词", "category": "CUSTOM", "addedAt": "..." } }`
  词长 1-32、不含空白；重复添加返回成功（幂等）；非法入参 → HTTP 400 + `A0400`。
- DELETE → `{ "code": "00000", "data": { "word": "测试违禁词" } }`；不存在 → HTTP 404 + `A0600`。

## 4. POST /api/scan_tasks（创建检测任务，异步执行）

请求体：

```json
{
  "domain": "example.com",
  "categories": ["GAMBLING", "PORN"],
  "customWords": ["测试违禁词"],
  "depth": 2,
  "maxPages": 50,
  "concurrency": 8,
  "useLlmReview": true,
  "useVision": true,
  "respectRobots": true
}
```

校验：`domain` 必填（允许带/不带协议，如 `example.com`、`https://example.com/a`），`depth` 1-4，`maxPages` 1-300，`concurrency` 1-16，`categories` 可为空数组（表示全部内置分类）。
响应 `data`：`{ "taskId": "st_20261211_1a2b3c", "status": "RUNNING" }`。

## 5. GET /api/scan_tasks/{taskId}（轮询任务，前端每 700ms 一次）

```json
{ "code": "00000", "message": "success", "requestId": "req_5", "data": {
  "taskId": "st_20261211_1a2b3c",
  "domain": "https://example.com",
  "status": "RUNNING",
  "startedAt": "2026-12-11 10:55:01",
  "finishedAt": null,
  "durationMs": 5321,
  "progress": {
    "phase": "CRAWLING",
    "percent": 62,
    "crawledPages": 12,
    "queuedPages": 8,
    "failedPages": 1,
    "hitPages": 3,
    "imagesChecked": 10,
    "llmCalls": 4,
    "currentUrl": "https://example.com/b"
  },
  "summary": {
    "riskLevel": "HIGH",
    "hitPages": 3,
    "hitCount": 9,
    "pagesScanned": 12,
    "imagesChecked": 10,
    "imagesProhibited": 2,
    "categoryStats": [
      { "category": "GAMBLING", "name": "赌博", "hitCount": 7 },
      { "category": "PORN", "name": "色情", "hitCount": 2 }
    ]
  },
  "pages": [
    {
      "pageId": "p_0001",
      "url": "https://example.com/a",
      "title": "首页 - 示例",
      "httpStatus": 200,
      "durationMs": 320,
      "riskLevel": "HIGH",
      "hitCount": 2,
      "imageCount": 3,
      "hits": [
        {
          "word": "赌博",
          "category": "GAMBLING",
          "categoryName": "赌博",
          "matchedText": "赌 博",
          "field": "TEXT",
          "snippet": "……本平台专注线上娱乐，赌 博、六合彩资讯一应俱全……",
          "llmReview": "CONFIRMED",
          "llmReason": "明确推广线上赌场",
          "confidence": 0.95
        }
      ],
      "images": [
        {
          "url": "https://example.com/img/casino.png",
          "alt": "活动海报",
          "width": 320,
          "height": 200,
          "verdict": "PROHIBITED",
          "evidence": "澳门赌场 六合彩 真人荷官",
          "thumbnail": "data:image/jpeg;base64,/9j/4AAQ..."
        }
      ]
    }
  ],
  "logs": [
    "10:55:01 [INFO] 目标站点解析为 https://example.com",
    "10:55:02 [INFO] robots.txt 允许抓取",
    "10:55:03 [WARN] https://example.com/x 超时（10000ms），已跳过"
  ]
} }
```

说明：
- `pages` 只包含**有命中或有图片结论**的页面，干净页面不返回（`pages` 恒为数组，可能为空）。
- `thumbnail` 仅对 `PROHIBITED` 图片返回（≤ 24KB 的 base64 JPEG），其余为 `null` 或省略。
- 任务未结束时 `summary` 为当前累计值，`status=SUCCESS` 后是最终值。
- `percent` 由后端计算，0-100 整数，终态恒为 100。

## 6. GET /api/scan_tasks（最近任务，最多 20 条）

```json
{ "code": "00000", "message": "success", "requestId": "req_6", "data": { "tasks": [
  { "taskId": "st_20261211_1a2b3c", "domain": "https://example.com", "status": "SUCCESS",
    "riskLevel": "HIGH", "hitPages": 3, "crawledPages": 12, "startedAt": "2026-12-11 10:55:01" }
] } }
```

## 7. DELETE /api/scan_tasks/{taskId}（取消任务）

```json
{ "code": "00000", "message": "success", "requestId": "req_7", "data": { "taskId": "st_20261211_1a2b3c", "status": "CANCELLED" } }
```

已结束的任务返回 409 + `A0400`；不存在的任务返回 404 + `A0600`。

## 8. GET /api/scan_tasks/{taskId}/report（导出 JSON 报告）

`Content-Type: application/json; charset=utf-8`，`Content-Disposition: attachment; filename="siteguard_report_{taskId}.json"`，
响应体为第 5 节同一份数据结构（无外层信封，直接是报告对象）。

## 9. 静态资源

- `GET /` → `web/index.html`
- `GET /app.js`、`GET /style.css` → 同名文件
- 其它未匹配路径 → 404 + `A0600`

## 10. 前端行为要求

1. 打开页面先并行拉 `system_status`、`word_categories`、`custom_words`、`scan_tasks`；任一失败只在顶部状态区提示，不阻塞表单。
2. 表单：域名输入框（自动去掉首尾空白）、深度/页数/并发（数字输入，带范围约束）、两个开关（LLM 语义复核 / 图片识别）、内置分类多选 + 单页词库预览、自定义词输入（Enter 或按钮添加，可单个删除）。
3. 提交后进入 RUNNING 视图：进度条（percent）、四个计数（已抓取/命中页面/已查图片/LLM 调用）、当前 URL、日志尾 6 行；每 700ms 轮询一次，进入终态停止。
4. 结果视图：风险横幅（HIGH 红 / MEDIUM 橙 / LOW 绿 / NONE 灰）+ 统计卡 + 分类命中条形图（按 hitCount 排序）+ 页面卡片列表（可展开：命中词 chip、带 `<mark>` 高亮的片段、图片证据缩略图与判定）。
5. 支持“导出 JSON”（下载第 8 节接口）、“取消任务”（DELETE）、“清空结果”。
6. 后端不可达时显示离线态与重试按钮；所有请求 8s 超时。
7. 中文界面，深浅色仅做深色一套；1280px 双栏（左表单 340px / 右结果自适应），≤980px 单栏。
