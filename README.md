# Smart Portal 智能门户

企业级 AI 门户：**底层可插拔多模型接入** + **中层应用导航（图标点击跳转）** + **深色主题工作台**。

## 架构

```
frontend/  Vue3 + Vite + TypeScript + Element Plus（深色 / 浅色主题）
backend/   Spring Boot 3.3 + Java 21 + MyBatis-Plus + Flyway + JWT
deploy/    docker-compose（MySQL 8 + 后端 + Nginx 前端）
```

后端分层（`com.smartportal`）：

| 包 | 职责 |
|---|---|
| `common` | 统一响应 `R<T>`、错误码、全局异常 |
| `config` | 属性、MyBatis 填充、Web/CORS、OpenAPI、初始管理员 |
| `security` | 用户、JWT、登录拦截、角色权限（`@RequireAdmin`）、登录限流 |
| `module.portal` | 应用分类 / 应用 / 收藏 / 访问记录 / 图标上传 / 配置导入导出 |
| `module.model` | 模型供应商、`ChatModelClient` SPI、对话（同步 / SSE）、调用统计 |

## 功能一览

**工作台**
- 应用按分类分组展示，支持宫格 / 列表切换、分类筛选、超过 8 个折叠为「展开全部」
- 我的常用（收藏）、最近使用
- 点击按应用默认方式打开：新窗口，或站内嵌入（多页签，iframe 常驻不重载）
- 可配置小组件：待办、快捷笔记（自动保存）、用量概览；可添加、移除、拖动排序，配置按用户保存
**智能体专区：点击即与该智能体开启新对话

**周报助手（内置应用，位于「协同办公」分类）**
- 每天按日期记录工作内容（支持补充、修改、删除与关键词检索），按用户保存
- 选择时间段、模型与补充要求后一键生成周报；只依据已记录的内容，不虚构
- 可上传公司的 Word 模板（.docx）：生成时参照模板的栏目结构，导出时沿用模板的字体、标题样式与页眉页脚
- 周报以 Markdown 保存，可在页面内编辑、复制，或导出为 Word；历史周报可随时查看、重新生成

**导航**
- 多页签栏，可关闭单个或其他页签
- 全局搜索面板：`Ctrl + K`（Mac 为 `Cmd + K`）搜索应用、跳转页面、切换主题、新建对话
- 自然语言指令栏：输入一句话后按 `Tab` 交给 AI 执行，例如「打开数据看板」「搜索 xxx」「新增待办：整理笔记」「这个月用了多少」
- 深色 / 浅色主题切换；窄屏自动切换为底部导航

**AI 助手**
- 流式输出、Markdown 渲染、代码高亮
- 复制、重新生成、停止生成（Esc）、导出 Markdown
- 会话重命名、删除、清空、搜索
- 单次对话可临时调整随机性（temperature）
- 快捷指令库（内置模板 + 自定义，自定义保存在浏览器本地）
- 智能体：内置「通用助手 / 代码专家 / 文档润色 / 论文翻译」，每个智能体有自己的系统提示词，可指定模型；对话页可随时切换
- 模型并排对比：选 2～4 个模型，同一个问题并排显示回答、耗时、token 与费用，可一键「用这个模型继续」
- 故障降级：主模型调用失败时自动切换到备用模型，回答下方会注明；主模型已输出的内容会被清空重写
- 费用提醒：模型今日费用达到每日上限 80% 时在对话页与顶栏铃铛提醒，达到上限后按设置「仅提醒」或「停止调用」

**模型管理（管理员）**
- 供应商增删改、启停、设为默认、连通性测试
- 从供应商拉取可用模型列表
- 系统提示词（角色设定），带预设模板
- 为供应商设置备用模型、输入 / 输出单价（元 / 千 token）、每日费用上限及超限动作
- 智能体管理：新增、编辑、删除智能体及其提示词、指定模型

**数据看板**
- 应用 / 分类 / 供应商数量、近 7 或 30 天调用量、成功率、token 消耗与估算费用
- 调用趋势、供应商分布、热门应用 Top 10、各模型用量

**系统管理（管理员）**
- 用户管理：新增、编辑昵称与角色、启停、重置密码、删除（不能删除自己；删除后用户名可重新使用）、最近登录时间
- 应用管理：应用的打开方式有三种 —— 新窗口、站内嵌入、门户页面（地址填门户内的路径，如 `/report`）
- 一键启动：为应用配置「启动方案」，按顺序列出要启动的本机服务（目录、命令、就绪端口）。输入项目目录可自动生成草稿，识别启动命令、监听端口和依赖的服务地址，确认后保存。
  之后在工作台点「启动」即可一次拉起全部服务，并查看每个服务的状态与日志；「停止」会结束由门户启动的进程（连同子进程）
- 应用与分类的 JSON 导出 / 导入（按分类编码 + 应用名匹配，存在则更新）
- 个人中心：修改昵称与密码

## 多模型接入（底层）

新增一种模型协议只需实现 `ChatModelClient` 并标注 `@Component`，其他代码不用改：

```java
@Component
public class MyModelClient implements ChatModelClient {
    public String type() { return "MY_PROTOCOL"; }     // 对应供应商的 type 字段
    public ChatResult chat(...) { ... }                // 同步
    public void chatStream(..., StreamListener l) { ... } // 流式
    public List<String> listModels(...) { ... }        // 可选：拉取模型列表
}
```

内置实现：

| type | 实现 | 适用 |
|---|---|---|
| `OPENAI_COMPAT` | `OpenAiCompatClient` | OpenAI、DeepSeek、通义千问、智谱 GLM、Kimi、Ollama(`/v1`) 等 |
| `OLLAMA` | `OllamaClient` | 本地 Ollama 原生协议（NDJSON 流） |

## 本地运行

前置：JDK 21、Maven 3.9+、Node 18+。

```bash
# 后端（默认 dev profile，H2 文件库，无需安装数据库）
cd backend && mvn spring-boot:run

# 前端
cd frontend && npm install && npm run dev   # http://localhost:5180
```

- 默认账号：`admin / admin123`（首次启动自动创建，可用 `PORTAL_ADMIN_PASSWORD` 覆盖）
- 接口文档：http://localhost:8080/swagger-ui.html
- 健康检查：http://localhost:8080/actuator/health
- 测试：`cd backend && mvn test`。测试使用独立的 H2 内存库，不会读写开发库 `backend/data`
- 前端开发服务默认把 `/api` 转发到 `http://localhost:8080`；需要指向其他后端时设置环境变量 `PORTAL_API_TARGET`
- 没有真实模型密钥时，可用 `python deploy/mock-model-server.py 18999` 启动一个 OpenAI 兼容的模拟服务（接口地址 `http://localhost:18999/v1`，任意密钥，模型名 `boom` 会返回 500，用于验证故障降级）

## 生产部署（Docker Compose）

```bash
mvn -f backend/pom.xml package -DskipTests
cd deploy && docker compose up -d --build
```

环境变量：

| 变量 | 说明 |
|---|---|
| `MYSQL_PASSWORD` | MySQL root 密码 |
| `PORTAL_ADMIN_PASSWORD` | 初始管理员密码 |
| `PORTAL_JWT_SECRET` | JWT 密钥，至少 32 字符，务必修改 |
| `PORTAL_CORS_ORIGINS` | 允许的前端来源，逗号分隔；生产环境填具体域名 |
| `PORTAL_CRYPTO_KEY` | 模型 API Key 的加密密钥；留空则派生自 JWT 密钥。变更后已保存的 Key 将无法解密，需重新填写 |

## 已知限制 / 后续建议

- 模型 API Key 已加密存库（AES-256-GCM），但加密密钥与程序同机部署，无法防御服务器被完全控制的情况
- 角色只有「管理员 / 普通用户」两种，尚无细粒度权限
- 站内嵌入依赖对方网站允许 iframe，多数外部网站会拒绝，此时请用新窗口打开
- 登录限流为单机内存实现，多实例部署需改为共享存储
- 对话默认只带入最近 30 条历史，暂无按 token 数的精确裁剪
- 流式对话拿不到用量时，token 与费用按文本长度估算（用量记录标记为「估算」）
- 自然语言指令栏先按本地规则匹配，未命中才调用默认模型；指令依赖模型输出约定的 JSON 格式，弱模型上可能不稳定
- 费用按单价 × token 计算，只做记录与提醒，不是账单对账
- 周报模板按文字大纲识别栏目（标题层级会标注给模型）；纯表格式的模板只参照其中的文字，不会按单元格逐格填写
- 一键启动只能启动门户所在电脑上的项目（远程机器上的服务暂不支持）；数据库、Redis、环境变量、conda 环境需要事先准备好
- 一键启动依赖已保存的启动方案，启动方案只有管理员可以配置；不是门户启动的进程只识别、不处理
