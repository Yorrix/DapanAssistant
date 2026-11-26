# 目录说明

Android Studio 从仓库根目录打开项目。根目录的 Gradle 配置、Wrapper、许可证保留在原位置。

- `app/src/main/`：实际应用代码与资源。
- `app/src/test/`：单元测试；`legacy/` 是旧实现的测试参考，不打进 APK。
- `backend/`：服务、测试与部署配置；`tools/admin/` 为管理工具。
- `scripts/`：构建辅助、数据生成、发布与可选付费评估。
- `components/`：可下载模型和词典数据；`timetable-component/`：课表兼容组件。
- `vendor/`：第三方依赖与许可，部分由 Gradle 直接引用，不能随意删除。
- `docs/releases/`：版本说明；`docs/validation/`：当前公开验证摘要。
- `docs/history/`：旧版本证据、差异和参赛材料，按原版本留存。

静态 AI 能力目录位于 `docs/generated/assistant-capabilities.json`，由脚本生成并检查。旧 `PRODUCT_SCOPE.json` 仅描述 0.33.0，已移入 `docs/history/references/`，不再作为当前功能规格。

本地 `validation/`、`artifacts/`、`release/`、`releases/`、日志和凭据不提交；需要公开的验证摘要应先去除私人信息，再放入 `docs/validation/`。第三方源码标记为 vendored，仅影响 GitHub 展示，不改变构建。
