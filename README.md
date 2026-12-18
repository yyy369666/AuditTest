# AuditTest

[![CI](https://github.com/yyy369666/AuditTest/actions/workflows/ci.yml/badge.svg)](https://github.com/yyy369666/AuditTest/actions/workflows/ci.yml)

用 Java 17 和 JUnit 5 对 ContentGuard 进行 HTTP 黑盒回归测试。测试通过真实接口写入随机笔记 ID，不依赖已有数据。请使用独立测试库。

[查看样例报告](example-report.md) · [测试代码](AuditTest.java) · [合成样本](cases.tsv)

## 为什么要逐条比较

24 个教学样本中，v2 的误判和漏判各从 5 条降至 2 条。但删除“福利”会漏掉“限时福利，速来”，新增“免费领取”也会误判学校教材通知。报告逐条列出 8 个修正和 2 个新增错误。样本由规则示例构造，不能推断真实社区效果。

## 本地运行

先在相邻的 ContentGuard 项目中编译并启动服务，数据库参数设为 :memory:。在当前目录执行以下命令。需要 JDK 17 和网络连接以下载 JUnit Platform 1.11.4。

Linux 或 Git Bash
```bash
bash run.sh
```

Windows PowerShell
```powershell
New-Item -ItemType Directory -Force build
curl.exe -fsSL https://repo.maven.apache.org/maven2/org/junit/platform/junit-platform-console-standalone/1.11.4/junit-platform-console-standalone-1.11.4.jar -o build/junit.jar
javac -encoding UTF-8 -cp build/junit.jar -d build AuditTest.java
java -jar build/junit.jar execute -cp build -c AuditTest --reports-dir build/results
```

## 验证范围

- 6 个参数化接口用例，检查响应头和正文的判定是否一致。
- 检查 UTF-8 字节偏移、嵌套和重复关键词、空请求、重复提交、旧版本写入和申诉历史。
- 16 个工作线程通过 CyclicBarrier 同时放行，交替提交通过和拒绝。校验 1 次成功、15 次冲突以及最终日志条数。
- cases.tsv 每行按制表符分隔标签和文本。1 表示应复审，0 表示可放行。分别请求 v1、v2，生成 build/report.md。任一错误类别的总量上升即失败，单项变化保留给人工检查。

GitHub Actions 使用同一账号下公开的 ContentGuard 默认分支，编译后启动服务，上传 Markdown 和 JUnit XML。若上游私有或不在同一账号，请使用本地流程。

## 持续集成

推送代码、提交拉取请求或手动触发时运行测试。查看 [GitHub Actions 运行记录](https://github.com/yyy369666/AuditTest/actions/workflows/ci.yml) 或 [工作流配置](.github/workflows/ci.yml)。
