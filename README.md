## 基于 AI-Meeting 项目的 bug 修复与 MCP 接入

### 修改内容

1. **MCP 岗位检索接入**
   将讯飞星辰 MCP 联网搜索工具接入面试评分环节，完成返回结果解析与上下文拼接。
   修改文件：`admin/src/main/resources/liteflow/用户答案评分20261215083949.yml`

2. **追问链路修复**
   移除 LiteFlow 低分裁决节点 `LowScoreJudgeNode` 及其规则链引用，改为 AI 自主判断是否追问；约束 AI 在低分/空回答时固定返回「不追问」，实现「不知道即跳过并给参考答案」。
   修改文件：
   - `admin/src/main/resources/liteflow/interview-followup-chain.xml`
   - `admin/src/main/resources/liteflow/用户答案评分20261215083949.yml`

### 效果对比
- 修改前
<img width="1820" height="1024" alt="cdaaa9cb980665b73eee147613c95ddd" src="https://github.com/user-attachments/assets/99b56210-04ce-43c2-aad4-152d0c07883e" />

-修改后
<img width="2275" height="1279" alt="622529e07ceeffaf7b530fc94ef0d6d3" src="https://github.com/user-attachments/assets/2042dcbc-48eb-4313-ac3e-2213a1f86914" />


