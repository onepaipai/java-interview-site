# 验证

需要 Java 17 与 Node 24。CI 在每次 push / PR 自动执行 `.github/workflows/verify.yml`，包含：

- 后端：`mvn -B clean package`（不跑测试，项目不保留测试代码）。
- 前端：`npm ci`、`npm run format:check`、`npm run build`（含 TypeScript 类型检查）。
- Java 格式：固定版本 Prettier + Java 插件检查 `backend/src/**/*.java`。
- 契约与内容：`verify-contract`、`sync-content-status --check`、`validate-content`、
  `validate-explanations`、`check-three-step`、`check-deployment-config`。
- Compose 配置校验与 Docker 镜像构建。

本地执行同样的检查：

```powershell
cd backend; mvn -B clean package
cd ../frontend; npm ci; npm run format:check; npm run build
cd ..; node scripts/verify-contract.mjs; node scripts/sync-content-status.mjs --check
node scripts/validate-content.mjs; node scripts/validate-explanations.mjs
node scripts/check-three-step.mjs; node scripts/check-deployment-config.mjs
```

## 内容改动

题解采用三步走呈现（速记结论 → 逐点扩展 → 发散追问）。修改 `content/explanations/answers/`
下的正文后，依次执行：

```powershell
node scripts/build-explanations.mjs
node scripts/sync-content-status.mjs
```

`build-explanations.mjs` 增量重建发布包并原子切换清单；`sync-content-status.mjs`
重新计算 1227 道题的审核状态并刷新 `docs/project.md` 与 `docs/content/explanations.md`
的统计段落。正文哈希变化会使旧审核证据失效为待审核，不伪造恢复。

接口契约 `docs/openapi.json` 由 `scripts/api-contract.mjs` 生成；改了 Controller
路由后执行 `node scripts/api-contract.mjs --write` 更新。

## 证据边界

内容校验只证明文件结构与哈希一致，不代表正文技术事实已全部核实。审核台账
`content/explanations/review-ledger.json` 记录 50 道有完整事实审核证据的题，其余为待审核。
业务库中的人工审核结论写入 `explanation_reviews` 表，与仓库台账相互独立。
