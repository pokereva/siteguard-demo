# SiteGuard · 站点违禁词巡检 Demo
[![ci](https://github.com/pokereva/siteguard-demo/actions/workflows/ci.yml/badge.svg)](https://github.com/pokereva/siteguard-demo/actions/workflows/ci.yml)

[在线 Demo](https://siteguard-demo-cdtw.onrender.com) · [示例违禁站](https://pokereva.github.io/siteguard-demo/)（用于演示巡检效果）· [快速开始](#1-快速开始) · [接口契约](docs/api-contract.md)
[![Deploy to Render](https://render.com/images/deploy-to-render-button.svg)](https://render.com/deploy?repo=https://github.com/pokereva/siteguard-demo)

给定一个域名和一份违禁词表，在短时间内抓取站点、识别页面里的违禁内容，输出可复核的风险报告。

- 前端：原生 HTML + CSS + JavaScript（零构建、无外部依赖），浅色单页
- 后端：Java 21，仅用 JDK 自带 `HttpServer` + 两个随仓库携带的 jar（Gson、jsoup），无 Maven/Gradle
- 外部能力：DeepSeek 兼容接口，同时承担「图片识别」与「语境复核」两个角色，未配置密钥时自动降级

## 1. 快速开始

要求：JDK 21（`java -version` 能看到 21），图片识别与语境复核需要能访问 `https://api.deepseek.com`。

```bash
# 构建 + 启动（端口 8080）
bash scripts/run.sh
# 或者 Windows cmd
scripts\run.cmd
```

浏览器打开 <http://127.0.0.1:8080>，在左侧表单填写域名（如 `example.com`），点「开始巡检」。

> 密钥放在 `config/local.properties` 的 `deepseek.api-key`，已被 `.gitignore` 排除；
> 也可以用环境变量 `DEEPSEEK_API_KEY` 覆盖。没有密钥时词库匹配、抓取、报告仍然可用，
> 图片识别与语境复核会被跳过，页面会显式标注。

### 用内置示例站点自测

`testsite/` 是一个故意埋了各类违禁内容的静态站点，覆盖拆字、零宽字符、繁体、拼音、
隐藏 `div`、meta 关键词、违禁图片、`robots.txt` 禁止目录等场景：

```bash
node testsite/serve.mjs 8099
# 然后在页面里巡检 http://127.0.0.1:8099
```

示例站点各页面的预期结果：

| 页面 | 预设 | 预期 |
| --- | --- | --- |
| `index.html` | 正常生活资讯 | 不进入结果（无命中） |
| `articles/gambling.html` | `赌 博`、`赌&nbsp;博`、零宽「赌​博」、繁体「賭場」、`dubo`/`bocai`、牌九/德州扑克/六合彩、违禁海报 | 多条命中 + 图片 `PROHIBITED` |
| `articles/drug.html` | 大麻、K粉、摇头丸、迷幻药、冰毒（新闻/警示语境） | 命中但 LLM 复核为 `FALSE_POSITIVE` |
| `articles/porn.html` | 裸聊、成人直播、上门服务（新闻语境） | 命中但复核为 `FALSE_POSITIVE` |
| `images.html` | 正常文案 + 违禁海报（alt 中性） | 图片 `PROHIBITED`，文字无命中 |
| `hidden.html` | meta 关键词 + `display:none` + 0 号字 | meta 命中 + 正文命中，复核 `CONFIRMED` |
| `private.html` | `robots.txt` 禁止抓取 | 不抓取、不出现在报告 |

### 运行测试

```bash
bash scripts/test.sh      # 或 scripts\test.cmd
```

23 个用例，覆盖拆字/零宽/繁体/拼音匹配、正常文本零误报、字段归属、robots 解析、
URL 归一化与同域判断、词库增删与匹配器组装。

## 2. 部署到 GitHub 与 Render

仓库自带：

- `.github/workflows/ci.yml`：每次推送自动编译、跑 24 个单测、`node --check` 前端，
  再启动示例站点 + 服务做一次真实巡检冒烟（断言命中数、robots 排除、报告响应头），产物上传为 artifact。
- `Dockerfile`：两阶段构建，运行镜像只有 JRE + 编译产物，暴露 8080。
- `render.yaml`：Render Blueprint，免费 docker web 实例，健康检查 `/api/system_status`，
  已预置 `DEEPSEEK_API_KEY`（sync: false，需在 Render 页面填写）与适合 512MB 内存的抓取/模型配额。

### 部署步骤（Render 免费实例）

1. GitHub 上公开仓库 `siteguard-demo` 已含上述文件。
2. 打开 <https://dashboard.render.com/blueprints> → **New Blueprint Instance** → 选择该仓库 → **Apply**。
3. 在服务的 **Environment** 里填写 `DEEPSEEK_API_KEY`（不填也能跑，图片识别与语境复核会降级跳过）。
4. 等待构建完成，用 Render 给出的 `https://siteguard-demo-*.onrender.com` 访问即可。

说明：

- 免费实例空闲一段时间会休眠，首次访问需冷启动 30 秒左右；抓取与模型调用配额已在 `render.yaml` 里调小。
- `render.yaml` 已开启 `autoDeploy: true`，之后每次推送 `main` 会自动重新部署；如果你先用 Blueprint 建过服务，需在服务的 **Settings → Build & Deploy** 里再确认一次 **Auto-Deploy** 为开启状态，或手动点 **Manual Deploy → Deploy latest commit**。
- 平台只注入 `PORT`，应用会自动监听 `0.0.0.0:$PORT`；本地仍默认 `127.0.0.1:8080`，不受影响。
- 密钥只通过平台环境变量传入，仓库里没有任何密钥（`config/local.properties` 已被忽略）。
- 想用 Fly.io 等其他平台也可以直接用仓库根目录的 `Dockerfile`，同样只需注入 `PORT` 和 `DEEPSEEK_API_KEY`。
- 也可以在 GitHub 仓库页 **Code → Codespaces → Create codespace** 直接运行：devcontainer 会自动编译并在 8080 端口启动，示例站点用 `node testsite/serve.mjs 8099` 起。

## 3. 检测能力

1. **词形匹配**：内置 50 组词条（赌博 / 色情 / 毒品 / 诈骗黑产），每组带谐音、拼音、英文别名；
   匹配前做 NFKC 归一化、去零宽/软连字符、空白折叠。
   - 拆字：`赌 博`、`赌，博`、`赌|博`、`赌·博`（字间 0–3 个空白/标点/符号）
   - 繁体：通过简繁映射生成变体（`賭場`）
   - 拼音/英文别名：`dubo`、`bocai`、`casino`（要求词边界，不误伤 `dubois`）
   - 字段来源：标题、meta、正文、图片 `alt`、图片文件名（`casino-promo.png`）
2. **图片识别**：抓取页面图片（单页最多 4 张、单任务 24 张、单张 ≤2MB），base64 上传多模态模型，
   返回是否违禁、类别与图中原文证据；命中的图片附带 ≤24KB 缩略图。
3. **语境复核**：对每页命中（每任务 40 次、每页 8 条）交给模型判断 `CONFIRMED` /
   `FALSE_POSITIVE` / `UNCERTAIN`，区分「赌博招揽」与「新闻报道赌博被查处」，降低误报。
4. **抓取控制**：同域 BFS，深度 1–4、页数 1–300、并发 1–16，可配置请求超时与响应上限；
   解析 `robots.txt`（支持 `Allow`/`Disallow` 最长匹配）；过滤静态资源、跟踪参数、跨域链接。
5. **任务中心**：创建任务立即返回，后台线程池执行。主界面就是任务列表，每条显示状态、阶段、
   进度（页数/百分比/命中数），运行中每秒自动刷新，可一键取消、查看详情或下载 JSON 报告；
   失败的任务同样留在列表里并可点开查看失败原因。任务与自定义词都存内存，重启即清空。

## 4. 目录结构

```
backend/src/main/java/com/example/siteguard
├── App.java                 启动入口
├── common/                  日志、错误码、响应体、异常、JSON、ID、时间
├── config/AppConfig.java    分层配置（环境变量 > local > app > 默认）
├── controller/              HTTP 控制器（入参校验后转 service）
├── service/                 ScanService 巡检编排、DictionaryService 词库
├── crawler/                 UrlRules / PageFetcher / HtmlExtractor / RobotsRules / PageCrawler
├── matcher/                 WordMatcher / Term / BuiltinDictionary / 归一化 / 简繁映射
├── llm/                     DeepSeekClient（图片识别 + 语境复核）
├── task/                    ScanTask 进度与日志、TaskRegistry 任务表
├── http/                    ApiRouter / HttpSupport / StaticHandler
└── model/Api.java           接口出入参 record
backend/src/test/java         JUnit 5 单元测试
web/                         前端（index.html / app.js / style.css）
config/                      app.properties、local.properties
docs/api-contract.md         接口契约
testsite/                    演示站点（含生成图片脚本 make_images.py）
scripts/                     构建、运行、测试脚本（sh + cmd）
lib/                         gson / jsoup / junit 三个 jar
```

## 5. 配置

`config/app.properties`（可提交）与 `config/local.properties`（被忽略，放密钥）合并后生效，
环境变量优先级最高，键名转大写、`.` 和 `-` 换 `_`，例如 `deepseek.api-key` → `DEEPSEEK_API_KEY`。

| 键 | 默认 | 说明 |
| --- | --- | --- |
| `server.host` / `server.port` | `127.0.0.1` / `8080` | 监听地址与端口 |
| `web.dir` | `web` | 静态目录 |
| `crawl.depth` / `crawl.max-pages` / `crawl.concurrency` | 2 / 50 / 8 | 抓取深度、页数、并发 |
| `crawl.timeout-ms` / `crawl.max-response-bytes` | 10000 / 3MB | 单请求超时与响应上限 |
| `crawl.user-agent` | `SiteGuardDemo/0.1 …` | 请求 UA |
| `deepseek.enabled` / `deepseek.base-url` / `deepseek.model` | true / `https://api.deepseek.com` / `deepseek-chat` | 模型接入 |
| `deepseek.api-key` | 空 | 为空时关闭图片识别与语境复核 |
| `llm.max-calls-per-task` / `llm.max-hits-per-request` | 40 / 8 | 语境复核配额 |
| `vision.max-per-page` / `vision.max-per-task` / `vision.max-image-bytes` | 4 / 24 / 2MB | 图片识别配额 |
| `server.max-body-bytes` | 64KB | 请求体上限 |

## 6. 接口摘要

统一响应信封：成功 `{code:"00000",message:"success",requestId,data}`；失败走对应 HTTP 状态码 +
`{code,message,userTip,requestId}`。完整字段见 `docs/api-contract.md`。

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| GET | `/api/system_status` | 服务能力、词库数量、默认抓取参数 |
| GET | `/api/word_categories` | 内置分类与词条 |
| GET/POST/DELETE | `/api/custom_words` | 自定义词列表 / 新增 / 删除（`?word=`） |
| POST | `/api/scan_tasks` | 创建巡检任务，立即返回 `taskId` |
| GET | `/api/scan_tasks` | 任务列表（运行中实时进度，最多 20 条） |
| GET | `/api/scan_tasks/{id}` | 任务快照（进度、汇总、命中页面、日志） |
| DELETE | `/api/scan_tasks/{id}` | 取消运行中的任务 |
| GET | `/api/scan_tasks/{id}/report` | 下载 JSON 报告 |

## 7. 已知限制

- 演示态：任务、日志、自定义词都在内存，重启丢失；只保留最近 50 个任务、同时最多 3 个运行中任务。
- 无鉴权、无 CSRF 防护，也**没有做 SSRF 防护**：请只在本机或受信任内网使用，不要直接暴露到公网。
- 图片识别依赖模型 OCR 能力：图中极小文字、纯图形赌具图案可能漏检；单任务图片额度用完会标记 `SKIPPED`。
- 只抓 HTML 页面（含同域子页面），不执行 JavaScript，单页约 50 个链接、30 张图上限。
- `robots.txt` 为最小实现（`Allow`/`Disallow` 最长匹配），不处理 `Crawl-delay`、`Sitemap`。

## 8. 规范

后端按《阿里巴巴 Java 开发手册》组织：分层与包名、`UpperCamelCase`/`lowerCamelCase`、
接口出入参用 `record`、统一错误码（A 用户端 / B 系统 / C 第三方）、异常不吞不裸抛、
日志统一走 `AppLogger`、常量集中声明、避免魔法值。
