# 后端服务

从仓库根目录按 [构建与运行](../docs/BUILD.md) 配置 Python 环境并启动；环境变量模板见 [.env.example](.env.example)。

| 文件 | 作用 |
| --- | --- |
| `app.py` | API、邮箱账号及二手信息 |
| `shared_ai.py`、`shared_speech.py`、`quota_admin.py` | 公用模型、语音与额度 |
| `conversation_feedback.py` | 用户主动提交的对话反馈 |
| `crawl_notices.py`、`sources.json` | 官网通知采集与有效来源配置 |
| `reset_radar.py` | tibo 雷达采集 |
| `speech_vocabulary.py` | 语音热词 |
| `test_*.py`、`conftest.py` | 隔离测试，阻止访问真实邮件和外部网络 |
| `deploy/`、`*.service`、`*.timer` | 维护、备份、HTTPS 与服务配置 |

`inspect_*`、`research_*`、`verify_new_sources.py`、`add_gjzgb.py` 是维护来源时使用的辅助脚本，不随 API 自动执行。来源检查的新结果写入本地 `validation/notices/`。`seed_demo.py` 只用于演示环境。

当前是否配置 SMTP、密钥及具体额度，以部署环境为准。旧版上线状态已归入 [历史资料](../docs/history/README.md)。历史下线雷达脚本及 1.0.1 单次升级脚本已退出当前维护目录。
