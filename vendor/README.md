# 第三方依赖

此目录含构建依赖与再生成数据所需的原始资料，不是临时缓存。

- `sdk-0.7.0/maven/`：保留 scanner-core、scanner-camera、scanner-export 三个实际使用的预编译模块及校验元数据。
- `open-android-doc-scanner-0.7.0/`：保留扫描器源码、原始模型、原生库、测试和上游许可证。大盘构建直接使用 processing 与 UI 两个源码模块；其余源码用于上游独立构建与追溯。
- `ecdict/`：原始词典、来源与许可；`scripts/build-vocabulary.py` 用它重新生成词典数据。体积较大，但不是无用文件。

大盘根项目把 scanner-processing-opencv 的传递依赖统一替换为源码工程，因此本地 Maven 中重复的 processing 和 UI 发布包已移除。上游源码文件布局及所有版权声明保留。
原始扫描模型同时供构建前的 `scripts/component-catalogue.py` 使用；脚本在 `components/payloads/` 生成发布副本，不再把相同模型提交两次。
