# 迁移说明（Smart Portal 便携包）

这个文件夹包含门户的程序和数据，可以把门户完整搬到另一台设备上运行，账号、应用配置、出差与项目记录等数据都保持不变。

## 目录内容

| 路径 | 说明 |
| --- | --- |
| `data/portal.mv.db` | 全部数据所在的数据库文件 |
| `.env` | 运行配置：端口、加密密钥 |
| `images-amd64.tar`、`images-arm64.tar` | 预构建好的镜像（Intel/AMD 设备用 amd64，ARM 设备用 arm64）；没有时会在目标设备上现场构建 |
| `backend/`、`frontend/` | 程序本体和构建镜像所需的文件 |
| `restore.sh`、`restore.bat` | 一键启动脚本 |
| `SHA256SUMS` | 每个文件的校验值，拷贝后可用来确认文件没有损坏 |

## 在新设备上启动

1. 安装并启动 Docker（Windows 安装 Docker Desktop，Linux 安装 Docker Engine），确认 `docker info` 能正常输出。
2. 把整个文件夹拷贝到新设备，例如 `D:\smart-portal`（建议放在本地磁盘，不要放在网络盘或 U 盘里运行）。
3. 启动：
   - Windows：双击 `restore.bat`，或在文件夹里打开终端执行 `docker compose up -d`。
   - Linux / macOS：执行 `sh restore.sh`。
4. 浏览器打开 `http://localhost:8088`，用原来的账号密码登录。

如果文件夹里没有适合当前设备 CPU 的镜像，启动脚本会现场构建镜像，这一步需要设备能联网拉取基础镜像。

## 常用操作

在文件夹里打开终端执行：

| 操作 | 命令 |
| --- | --- |
| 停止 | `docker compose down` |
| 启动 | `docker compose up -d` |
| 查看后端日志 | `docker logs -f smart-portal-backend` |
| 修改端口 | 编辑 `.env` 中的 `PORTAL_PORT`，然后重新执行 `docker compose up -d` |

## 注意事项

- **`.env` 里的 `PORTAL_JWT_SECRET` 不要修改。** 已保存的模型 API Key 是用它派生的密钥加密的，改了之后这些 Key 无法解密。
- **备份或再次搬迁前，先执行 `docker compose down` 停止门户，再复制 `data` 文件夹。** 门户运行时数据库文件可能处于写入中途，直接复制可能得到不完整的副本。
- 不要同时用两台设备打开同一份数据文件，也不要用两个容器指向同一个 `data` 文件夹，会损坏数据库。
- 应用宫格里配置的「一键启动」如果引用了本机的目录或命令，换设备后需要在新设备上重新配置。
- 迁移后如果需要在本机继续用开发模式（`spring-boot:run`），请保证只有一处使用这份数据：开发后端和容器不能同时打开同一个数据库文件。
