# GateWeave Nginx 负载实验

本目录用于验证 Nginx 如何将统一 HTTP 入口的请求分发到多个 GateWeave 数据面节点。

本实验使用两个 `traefik/whoami` 容器模拟 Engine 节点，只验证反向代理、路径改写、请求头传递、
请求追踪和故障切换，不依赖 RPC Provider、注册中心或数据库。

## 请求链路

```text
客户端
  │
  │ http://localhost:8090/gateway/**
  ▼
gateway-entry
  │
  ├── gateway-node-1
  └── gateway-node-2
```

外部 `/gateway/` 前缀不会传递给上游。例如：

```text
/gateway/api?probe=1
          ↓
/api?probe=1
```

## 文件说明

```text
deploy/nginx
├── compose.yml   Docker Compose 编排
├── nginx.conf    Nginx 负载均衡配置
├── verify.ps1    自动验收脚本
└── README.md     使用说明
```

## 环境要求

- Docker Engine；
- Docker Compose V2；
- PowerShell 7，用于运行自动验收脚本；
- 宿主机端口 `8090` 未被其他程序占用。

确认环境：

```powershell
docker version
docker compose version
pwsh --version
```

## 检查配置

在项目根目录执行：

```powershell
docker compose --file deploy/nginx/compose.yml config --quiet
```

该命令只检查 Compose 配置，不启动容器。

## 启动实验环境

```powershell
docker compose --file deploy/nginx/compose.yml up --detach
```

查看容器状态：

```powershell
docker compose --file deploy/nginx/compose.yml ps
```

检查 Nginx 配置：

```powershell
docker compose --file deploy/nginx/compose.yml exec -T gateway-entry nginx -t
```

检查统一入口：

```powershell
Invoke-WebRequest -Uri 'http://localhost:8090/health'
```

响应体应为：

```text
ok
```

该地址只表示 Nginx 入口正常，不表示任一 Engine 节点健康。

## 自动验收

在项目根目录执行：

```powershell
pwsh -NoProfile -File deploy/nginx/verify.ps1
```

指定其他入口或请求次数：

```powershell
pwsh -NoProfile -File deploy/nginx/verify.ps1 `
    -BaseUri 'http://localhost:8090' `
    -RequestCount 20
```

脚本验证以下行为：

- Compose 配置合法；
- Nginx 配置通过 `nginx -t`；
- `/gateway/` 前缀被正确移除；
- 查询参数被完整传递；
- `X-Forwarded-For` 被传递给上游；
- 客户端请求标识被保留；
- 缺少请求标识时由 Nginx 生成；
- 两个模拟节点都能收到请求；
- 节点一停止后，请求切换到节点二；
- 验证结束后恢复节点一。

脚本不会自动删除容器。验证失败时保留现场，便于查看日志。

## 手工观察负载

连续执行：

```powershell
1..10 | ForEach-Object {
    Invoke-RestMethod -Uri "http://localhost:8090/gateway/api?probe=$_"
}
```

响应中的 `name` 会在以下两个值之间变化：

```text
gateweave-engine-1
gateweave-engine-2
```

携带指定请求标识：

```powershell
curl.exe -i `
    -H 'X-Request-Id: manual-verification-request' `
    'http://localhost:8090/gateway/api?probe=manual'
```

响应头和上游收到的请求头都应包含：

```text
X-Request-Id: manual-verification-request
```

## 查看日志

查看全部服务日志：

```powershell
docker compose --file deploy/nginx/compose.yml logs --follow
```

只查看 Nginx：

```powershell
docker compose --file deploy/nginx/compose.yml logs --follow gateway-entry
```

Nginx 访问日志包含：

- 客户端地址；
- HTTP 请求；
- 响应状态；
- 请求标识；
- 实际上游地址；
- 上游响应状态；
- 上游响应时间。

## 手工验证故障切换

停止节点一：

```powershell
docker compose --file deploy/nginx/compose.yml stop gateway-node-1
```

继续请求：

```powershell
1..3 | ForEach-Object {
    Invoke-RestMethod -Uri "http://localhost:8090/gateway/api?probe=failover-$_"
}
```

请求应全部由 `gateweave-engine-2` 处理。

恢复节点一：

```powershell
docker compose --file deploy/nginx/compose.yml start gateway-node-1
```

## 停止和清理

停止但保留容器：

```powershell
docker compose --file deploy/nginx/compose.yml stop
```

删除本实验创建的容器和网络：

```powershell
docker compose --file deploy/nginx/compose.yml down --remove-orphans
```

本实验没有声明持久化卷，清理不会删除 GateWeave 的数据库或其他项目数据。

## 当前边界

- 上游节点来自静态 Nginx 配置，不会自动读取 Center 节点目录；
- 开源版 Nginx 使用被动故障检查，不包含主动健康探测；
- 模拟节点只验证 HTTP 代理，不执行 GateWeave 路由和 RPC 调用；
- `gateway-entry` 的 `/health` 不能代替 Engine 健康检查；
- 实际部署应补充 TLS、访问日志采集、监控和配置发布流程。

后续章节将在控制面节点注册能力的基础上，继续讨论如何维护负载入口的节点配置。
