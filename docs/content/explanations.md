# 题目解析规范

面向资深 Java 开发和架构设计面试。题解按三步走组织（速记结论 → 逐点扩展 → 发散追问），
旧版短题解保留兼容。题量、字数和格式检查都不代表内容达到资深水平。

<!-- content-status:start -->
当前解析包为 `explanations-v38`，共 1227 道：1227 道题目级正文、0 道固定样例、0 道主题正文。独立正文不等于事实核验完成；审核台账中 607 道有完整事实审核证据，其余保持待审核。结构、案例执行、事实核验及人工合并分别记录在 [审核台账](../../content/explanations/review-ledger.json)。
<!-- content-status:end -->

## 写作规则

正文按 `## 参考回答 / 参考分析 / 案例 / 总结点` 四个二级标题发布（前端与校验脚本依赖此顺序），
前端对应显示为三步走：

| 层次 | 应回答的问题 |
| --- | --- |
| 第一步 · 速记结论 | 用 2–5 个结论直接回答原题，条件与结论一起说清。 |
| 第二步 · 逐点扩展 | 每个结论补充机制、边界与取舍，逐条独立成行，不堆成整段。 |
| 第三步 · 发散追问 | 带问号的追问写成问答对，"主题=解释"式写成加粗要点，如实标注推演。 |
| 关键口诀 | 2–5 条能用于决策的短句，不用缺前提的绝对化口号。 |

场景与约束（版本、业务不变式、规模、原子边界）写在题目卡片；每题引用具体官方资料，
区分理论推演与真实中间件实验。三步走排版由 `scripts/explanation-deep.mjs` 在渲染出口统一完成，
源数据正文不改。通用骨架见 [template.md](template.md)。

## 图示规则

只为调用链、状态流转、并发交错或架构关系画图，每题最多一张；图与文字不重复讲同一件事，
手机优先纵向布局。复用图源位于 `frontend/public/explanations`（Spring 自调用、RAG 证据流程、
Outbox 投递）。

## 内容维护

- `content/explanations/answers/*.mjs` 是题目级正文源，`scripts/question-contents.mjs` 统一读取。
- `published/<摘要>/` 是发布快照，`manifest.json` 记录来源键、基线与摘要，`assignments.json`
  与 `coverage.json` 核对题目对应与覆盖，不把"匹配成功"当成"全库审查通过"。
- 改动正文后执行 `node scripts/build-explanations.mjs` 重建发布包，再执行
  `node scripts/sync-content-status.mjs` 刷新审核状态；正文哈希变化会使旧证据失效为待审核，
  不伪造恢复。
- `ExplanationImporter` 写库前校验全包结构与段落，只更新与发布基线一致的答案；手工改题、
  归档与并发冲突均保留。发布版本记录独立于单题摘要，新包不能降级覆盖更高版本。

## 验证

```powershell
node scripts/validate-explanations.mjs
node scripts/check-three-step.mjs
```

前者检查 1227 题的覆盖、哈希、段落顺序与图资源；后者自检三步走结构、围栏配对、
引用格式与短答案一致性。两者均接入 CI。内容校验只证明文件结构与哈希一致，
不代表正文技术事实已全部核实。

## 版本核对依据

1. 代理自调用、可见性与回滚边界按 [Spring Framework 6.2 文档](https://docs.spring.io/spring-framework/reference/6.2/data-access/transaction/declarative/annotations.html) 区分。
2. 快照读隔离级别按 [MySQL 8.4 一致性读](https://dev.mysql.com/doc/refman/8.4/en/innodb-consistent-read.html) 核对；H2 不替代生产数据库验证。
3. 虚拟线程固定问题区分 JDK 21 与 24 之后的实现，参见 [Oracle JDK 24 迁移指南](https://docs.oracle.com/en/java/javase/24/migrate/jdk-migration-guide.pdf)。
4. 租约与持有者校验参考 [Redis 分布式锁说明](https://redis.io/docs/latest/develop/clients/patterns/distributed-locks/)；消息投递边界参考 [Kafka 4.1 设计](https://kafka.apache.org/41/design/design/)。

## 业务库审核工作区

数据管理页的「题解审核」把结论写入 `explanation_reviews` 表（V7 迁移），按
`pending/verified/rejected/stale` 四态维护；`verified` 须填写适用版本、审核人与证据链接。
这与仓库内的 `content/explanations/review-ledger.json` 相互独立：后者由
`sync-content-status.mjs` 离线生成，页面结论不会改写仓库文件。
