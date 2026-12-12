# 远程 OTA 解析：payload-dumper-go 按需 Range 读取

## 问题

原来把 `https://.../xxx.zip` 直接交给 payload-dumper-go，
而它的 `Open()` 用 `os.Open()`，**只接受本地文件**，
远程链接必然失败 —— 这是"分区提取不好用"的根因。

## 改法

在 payload-dumper-go 里加一个 `io.ReaderAt` 的 HTTP 实现：

- `payload/http_reader.go`
  - 先用 HEAD 拿大小（失败退回 `Range: bytes=0-0`）
  - 按 4 MB 块做 Range 请求，带 FIFO 缓存（16 块 ≈ 64 MB）
  - `Warmup()` 并发预取文件开头（payload 头）和文件末尾（zip 目录）
  - 顺序读时并发预取后 4 块
- `payload/input.go`
  - `Open()` 识别 `http(s)://` 前缀，走 `openRemote()`
  - zip 分支提取出 `openFromZipRA(io.ReaderAt, size)`，本地与远程共用

## 效果（实测，到新加坡 OSS，单次请求 4-5s）

| 场景 | 耗时 |
|---|---|
| 原实现（远程） | 直接失败 `os.Open` |
| 1 MB 块 | 61 s |
| 4 MB 块 + 预取 | 15.7 s |
| + 并发预热 | 12.3 s |
| + HEAD 探测 | 7.4 - 10.1 s |

列出 61 个分区只读了几 MB，不再需要下载 8 GB 整包。
提取单个分区（abl 336 KB）实测 19.9 s 产出 `abl.img`。

## 复现

```sh
git clone https://github.com/ssut/payload-dumper-go
cd payload-dumper-go
git apply docs/payload-remote-range.patch   # 或按上面两处修改
sed -i 's/^go 1.27.0$/go 1.25.0/' go.mod
GOOS=android GOARCH=arm64 CGO_ENABLED=0 go build -trimpath -ldflags="-s -w" -o libpayload_dumper.so .
```

产物放 `app/lib/arm64-v8a/libpayload_dumper.so`（native lib 方式打包，
安装后位于 nativeLibraryDir，可执行）。

## CLI 变化

标准 payload-dumper-go 用 flag，不是子命令：

```sh
payload_dumper -l -m <file|url>              # 列表，输出 name:sizeKB
payload_dumper -o <dir> -p boot,vendor -c 8 <file|url>
```

`PayloadEngine` 的调用已同步改成这套参数。
