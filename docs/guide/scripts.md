# scripts/

脚本分两类：内容生成/校验管线，以及本地启停辅助。

## 内容生成与校验

- `build-explanations.mjs` — 题解正文改动后重建发布包（增量发布、不可变快照、原子切换清单，
  并同步 coverage/assignments/review-status 元数据）。按需手动执行，不进常规门禁。
- `sync-content-status.mjs` — 重算审核状态、刷新文档统计段落；CI 用 `--check` 校验一致性。
- `validate-content.mjs` / `validate-explanations.mjs` / `check-three-step.mjs` —
  题包结构、题解哈希/排版、三步走格式自检，均已接入 CI。
- `verify-contract.mjs` / `api-contract.mjs` — 接口契约校验与 OpenAPI 生成。
- `check-deployment-config.mjs` — 部署配置一致性检查。

## 共享模块（被上述脚本 import）

- `question-contents.mjs`、`explanation-content.mjs`、`explanation-deep.mjs`、
  `explanation-markdown.mjs`、`explanation-references.mjs` — 题面/题解加载、校验与渲染。
- `publish-explanations.mjs` — 发布快照的原子写入与旧快照清理。

## 本地辅助

- `start-local.ps1` / `stop-local.ps1` — 本地开发启动/停止（`-Rebuild` 强制全量构建）。

需要追溯已退役脚本时，从 git 历史取回：`git show bf8768a:scripts/<脚本名>`。
