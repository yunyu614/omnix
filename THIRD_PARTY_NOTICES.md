# 第三方组件说明

本项目的「刷入 LSPosed」功能内置了 LSPosed 官方发布的模块压缩包（`app/assets/bundle/lsposed.zip`）。

- 项目：LSPosed
- 许可证：GNU General Public License v3.0
- 源码：https://github.com/LSPosed/LSPosed
- 说明：该压缩包由 LSPosed 官方发布，本项目仅原样打包以便离线刷入，未作任何修改。按其许可证要求，源码可从上述地址获取。

其余模块均不随本项目分发，应用运行时仅从各仓库读取公开索引与下载地址。

## zstd（Zstandard 命令行）

数据备份的「zstd 压缩」选项使用一个静态编译的 zstd 可执行文件（`app/assets/bin/zstd`），运行时解压到应用私有目录执行。

- 项目：Zstandard
- 版本：v1.6.0
- 许可证：BSD 3-Clause / GPLv2 双许可
- 源码：https://github.com/facebook/zstd
- 说明：仅作为独立可执行文件调用，未修改源码。

## 图标与主题

全部图标、配色由项目内脚本（`tools/gen_*.py`）生成，无第三方素材。
