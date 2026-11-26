# 生成资料

`assistant-capabilities.json` 由 `python scripts/assistant-catalogue.py` 从页面适配器生成。用 `--check` 验证它和 `AssistantCatalogue.kt` 是否一致。

该文件只记录静态页面工具，不代表完整 AI 能力。TTB、大纲等动态工具由生产代码注册；通用动作及全局工具还应查看 `AssistantActions.kt`、`AssistantGlobalTools.kt` 与 `PlannerAssistant.kt`。
