# notes-agent-service

![CI](https://github.com/GeSangPengCuo/notes-agent-service/actions/workflows/ci.yml/badge.svg)

用 Java + Spring Boot 复刻「拾页 AI 阅读助手」的后端内核：JWT 鉴权、笔记 CRUD 与用户隔离、Function Calling 工具调用、SSE 流式输出。

- 技术栈：Java 21 · Spring Boot 3.4 · Spring Data JPA · H2（可切 MySQL）· JJWT · BCrypt · SSE
- 端口：8088
- 不提供线上演示，本地一条命令即可运行

## 一、它做什么

| 接口 | 说明 |
| --- | --- |
| `POST /api/auth/register` | 注册，返回 JWT |
| `POST /api/auth/login` | 登录，返回 JWT |
| `GET/POST/PUT/DELETE /api/notes` | 笔记 CRUD，按 `user_id` 隔离 |
| `POST /api/agent/chat` | SSE 流式对话，模型可调用 `search_notes` / `create_note` |
| `GET /api/health` | 健康检查 |

Agent 流程（两段式）：

1. 第一轮**非流式**请求模型，只为拿到 `tool_calls`；
2. 需要时在本地执行工具，把结果作为 `role=tool` 消息回传；
3. 第二轮**流式**请求，边收边推给前端（`event: delta`）。

工具调用是"想清楚再动手"，不需要逐字展示；真正给用户看的只有最终答复，所以只有第二轮流式。这样也省掉了解析"流式响应里的 tool_calls 分片"这一层复杂度。

## 二、本地跑起来

前提：JDK 21、Maven 3.9+。

```bash
mvn -DskipTests package
java -jar target/notes-agent-service-1.0.0.jar
```

配模型密钥（不配也能跑，只是 `/api/agent/chat` 会返回"未配置 DEEPSEEK_API_KEY"）：

```bash
export DEEPSEEK_API_KEY=sk-xxxx        # PowerShell: $env:DEEPSEEK_API_KEY='sk-xxxx'
```

数据库默认落在 `./data/app.mv.db`，删掉即重置。H2 控制台：http://localhost:8088/h2-console （JDBC URL `jdbc:h2:file:./data/app`，用户 `sa`，密码空）。

国内网络建议给 Maven 配镜像后再构建，否则中央仓库容易超时：

```bash
mvn -s settings-aliyun.xml clean package
```

## 三、接口自测

```bash
# 1. 注册并拿 token
curl -X POST http://localhost:8088/api/auth/register \
  -H "Content-Type: application/json" \
  -d '{"username":"demo","password":"123456"}'

# 2. 建一条笔记（token 换成上一步返回的）
curl -X POST http://localhost:8088/api/notes \
  -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
  -d '{"title":"Redis 笔记","content":"SET NX EX 加 Lua 解锁，避免误删别人的锁"}'

# 3. 问 Agent（应触发 search_notes）
curl -N -X POST http://localhost:8088/api/agent/chat \
  -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
  -d '{"message":"我之前记过关于 Redis 的内容吗？"}'
```

预期输出：先 `event: tool` / `data: search_notes`，随后若干 `event: delta`，最后 `event: done`。

## 四、测试与 CI

```bash
mvn test
```

当前 8 个用例，覆盖：

- JWT 签发与解析、被篡改的 token 拒绝、换密钥签发的 token 拒绝；
- 建笔记并列表查询；
- **B 账号访问 A 账号的笔记返回 404**；
- 无 token 返回 401；
- 标题为空返回 400；
- 重复用户名返回 409。

GitHub Actions 在每次 push 时跑 `mvn -B verify`（`.github/workflows/ci.yml`）。

## 五、越权验证（手工）

1. 用 A 账号建笔记，记下 id；
2. 用 B 账号的 token 请求 `GET /api/notes/{id}`；
3. 预期 **404**，不是 403——不暴露"这条记录存在但你无权访问"。

## 六、Docker（仅镜像构建，本项目不部署）

```bash
docker build -t notes-agent-service:1.0.0 .
docker run -d --name notes-agent -p 8088:8088 \
  -e DEEPSEEK_API_KEY=sk-xxxx \
  -e JWT_SECRET=换成32字节以上的随机串 \
  -v $(pwd)/data:/app/data notes-agent-service:1.0.0
```

如后续放到 Nginx 后面，SSE 必须关缓冲：

```nginx
location /agent/ {
    proxy_pass http://127.0.0.1:8088/;
    proxy_http_version 1.1;
    proxy_set_header Host $host;
    proxy_buffering off;
    proxy_read_timeout 300s;
}
```

## 七、和 Python 版的差异

| | Python（拾页后端） | Java（本工程） |
| --- | --- | --- |
| 框架 | FastAPI | Spring Boot |
| 工具注册 | 装饰器 + 函数表 | `AgentTool` 接口 → Spring Bean → `ToolRegistry` 按名分发 |
| 流式 | `StreamingResponse` | `SseEmitter` + `HttpClient` 逐行解析 SSE |
| 鉴权 | 依赖注入 + JWT | 自定义 `OncePerRequestFilter` 解析 Bearer |
| 数据层 | 手写 SQL / SQLite | Spring Data JPA + H2/MySQL |

同一个"工具定义 → 模型决策 → 执行 → 回传 → 最终答复"闭环，换语言后要解决的工程问题是同一批：超时、错误码、流式断连、工具参数解析、用户隔离。

## 八、目录结构

```
src/main/java/com/zhuanli/notesagent
├── auth/     JWT 签发解析、鉴权过滤器、注册登录
├── note/     笔记实体、仓库、CRUD 控制器
├── agent/    Agent 主流程、工具接口与注册表
│   └── tools/     search_notes、create_note
└── common/   统一异常、健康检查
```

新增一个工具只需要：实现 `AgentTool`（`name/description/parameters/execute`）并加 `@Component`，`ToolRegistry` 会自动收集并下发到模型的 `tools` 数组。

## 九、部署到服务器（可选）

jar 已发布到 [Release v1.0.0](https://github.com/GeSangPengCuo/notes-agent-service/releases/tag/v1.0.0)，服务器上一条命令即可：

```bash
curl -fsSL https://raw.githubusercontent.com/GeSangPengCuo/notes-agent-service/main/deploy/deploy.sh -o deploy.sh && bash deploy.sh
```

脚本会：检测 Java（低于 21 自动下载 Temurin JRE 21）→ 下载 jar 到 `/opt/notes-agent` → 生成 `/etc/notes-agent.env`（随机 JWT_SECRET）→ 注册 systemd 并启动在 `8090` → 打印 nginx 反代片段。

填模型 key 后重启：

```bash
sed -i 's|^DEEPSEEK_API_KEY=.*|DEEPSEEK_API_KEY=sk-你的key|' /etc/notes-agent.env
systemctl restart notes-agent
```

nginx 侧关键是 `proxy_buffering off;`，否则 SSE 会被攒着一次性吐出。

## 十、后续可以做的

- [ ] 切 MySQL + Flyway 管理表结构
- [ ] 用 Redis 存会话上下文，支持多轮对话
- [ ] 给 `create_note` 加一次性确认票据（TTL + 归属校验）
- [ ] 流式响应里直接解析 tool_calls 分片，去掉第一轮非流式请求
