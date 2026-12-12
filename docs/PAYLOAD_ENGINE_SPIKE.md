# PAYLOAD 引擎 Spike

> 日期：2026-12-12
> 状态：容器验证 PASS，真机待验证

## 结论

采用 **`ssut/payload-dumper-go` 的 arm64 CLI 子进程**方案。

- Go 库方式需要 gomobile bind 或 c-shared + JNI，构建链复杂，且无法在 proot 容器里稳定交叉编译 c-shared（需要 NDK）。
- CLI 方式已验证：共 9.8 MB 静态二进制，ARM64 可执行，参数覆盖完整。
- 规格书 3.2 允许「只有库方式无法适配时才评估 CLI 子进程」——本轮用 CLI，后续可换 Go 库。

## 验证记录

环境：Ubuntu 24.04 proot / arm64 / Go 1.25.5

```bash
git clone --depth 1 https://github.com/ssut/payload-dumper-go /tmp/pdgo
# go.mod 要求 1.27，系统 1.25 不满足 → 降级到 1.25（API 兼容）
sed -i 's/^go 1.27.0/go 1.25/' go.mod
apt-get install -y liblzma-dev   # xz 依赖
CGO_ENABLED=1 go build -o /tmp/pdgo-bin .
# 结果：9.8 MB，arm64，可执行
```

CLI 能力（`-h` 实测）：

| 参数 | 用途 |
|---|---|
| `-l / -list` | 列分区 |
| `-m / -machine-readable` | 机器可读输出 |
| `-p / -partitions` | 选分区（逗号分隔） |
| `-o / -output` | 输出目录 |
| `-c / -concurrency` | 并发数（默认 7） |
| `-old` | 增量 OTA 旧镜像目录 |
| `-no-verify` | 跳过 sha256 |
| `-no-fec` | 跳过 FEC（禁止用于刷写） |

## 许可证

- `ssut/payload-dumper-go`：Apache-2.0
- `xishang0128/payload-dumper-go`：Apache-2.0（fork）
- `rajmani7584/Payload-Dumper-Android`：GPL-3.0（**只参考交互，不复制代码**）
- 依赖：brotli (MIT)、xz (LGPL)、protobuf (BSD)、zstd (BSD)

CLI 方案不链接 GPL 代码。

## 集成方案

1. 二进制打包进 APK `assets/payload-dumper-arm64`（9.8 MB）。
2. 首次使用时解压到 `filesDir/bin/payload-dumper`，`chmod 755`。
3. Java 层 `PayloadEngine` 进程调用：
   - `list(uri)` → `-l -m`
   - `extract(uri, partitions, outDir, concurrency)` → 执行 + 解析 stdout 进度
4. 输入文件：SAF URI 先复制到 `cacheDir`（大文件流式复制，不整读）。
5. 输出：`getExternalFilesDir("payload")` 下独立任务目录，禁止覆盖。
6. 取消：`Process.destroy()` + 清理临时文件。

## 边界

- 增量 OTA：仅当 `-old` 提供且引擎支持对应 operation 时启用；`PUFFDIFF/ZUCCHINI/LZ4DIFF` 不支持，UI 必须标失败。
- 不执行刷写；只读提取。
- 校验失败不得标成功。

## 待办

- [ ] 真机 arm64 执行测试（Android 应用沙箱内）
- [ ] 真实 OTA ZIP / payload.bin 样本测试
- [ ] 取消响应测试
- [ ] 大文件（2GB+）内存测试
