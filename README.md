# NetCat 3.0

## 先选版本

- Windows 桌面开发版在解压后用 JDK 21 运行 run.bat。lib 内为 Windows x64 依赖。通过 package.bat 生成带运行时的便携目录，分发时保留整个目录。NetCat.iss 生成单文件安装包，安装后仍有 JVM。
- Linux x64 桌面包解压后运行 ./NetCat/bin/NetCat。需要图形桌面及 GTK，已包含 Java 运行时。
- NetCatCLI 是独立的原生命令行程序，可离线分析、筛选、导出、运行本机回显测试。没有图形窗口或实时采集功能。解压 Linux 命令行包并进入目录后运行以下命令。

```bash
./NetCatCLI --echo
./NetCatCLI demo.pcapng
./NetCatCLI demo.pcapng DNS dns-only.pcapng
```

输出文件必须尚不存在。控制台明细可能包含域名、地址和请求内容。离线分析会把数据读入内存，请优先使用小文件。

## 新手体验

1. 打开异常练习，按 Ctrl+J 查看 DNS 和 HTTP 请求、响应、耗时，选择记录后定位请求。配对使用当前筛选结果，按端点、DNS 事务 ID 或 HTTP 顺序估算。缺包、乱序、重传或加密都会影响结果。
2. 用 Ctrl+B 标记报文，再按 Ctrl+E。按原始序号范围或仅标记项保存 PCAPNG。截包使用窗口打开时的快照，不会拦截或改写正在传输的流量。
3. 用 Ctrl+M 打开本机发包。保留端口 0，选择 TCP 或 UDP 并发送一次即可回显。也可输入自有服务的本机端口。仅限 127.0.0.1，支持 UTF-8 和 HEX，每次最多 8192 字节。TCP 只显示首次读取到的数据。
4. 点击「流量」，观察近 60 秒变化。上下行只统计已识别方向的包。离线模式以最后一个包的时间为准。
5. 在显示设置调整行高、字号和显示列。直接拖动表头和分隔线调整顺序与宽度。布局保存于用户目录的 .netcat/display.properties。

## 原生编译与自动构建

使用 GraalVM Community JDK 21 并将其 bin 放入 PATH。Windows 需要 Visual Studio 的 C++ 桌面工具和 Windows SDK，在 x64 Native Tools 命令行运行 native\cli.bat，产物为 target\NetCatCLI.exe。Linux 和 macOS 需要系统 C 工具链，运行 bash native/cli.sh。不同平台分别编译。

桌面原生编译为实验功能。准备 Maven 与兼容 GluonFX 的 GraalVM，设置 GRAALVM_HOME，执行 native\desktop.bat 或 bash native/desktop.sh。此路径跳过 Swing 系统图标读取。JavaFX 静态库、JNA 动态代理、JNI 与系统采集接口仍需逐平台验证，不能保证生成独立单文件。

在 GitHub 仓库根目录保留 .github/workflows/native.yml 和 pom.xml。进入 Actions → NetCat builds → Run workflow。默认构建 Windows、Linux 和 macOS 的命令行原生版及带运行时桌面版。勾选 experimental_gui 可额外尝试 Windows 原生桌面编译。推送 v 开头的标签也可触发常规构建。产物在该次运行的 Artifacts 中，不会自动发布。Windows 安装包任务使用 Inno Setup 6。


中文桌面网络分析工具，使用 Java 21、JavaFX 和 JNA。支持 Windows、Ubuntu、Debian、macOS，提供实时本机流量分析和 PCAP/PCAPNG 离线查看。

## 平台支持

| 平台 | 实时采集 | 程序归属 | 打包 |
| --- | --- | --- | --- |
| Windows x64 | IPv4 使用 Winsock，双栈使用系统 Packet Monitor | Windows 连接表与程序图标 | package.bat、Inno Setup |
| Ubuntu / Debian x64、ARM64 | 系统 libpcap，IPv4 / IPv6 | lsof 快照，尝试读取桌面图标 | scripts/package.sh |
| macOS Intel、Apple Silicon | 系统 libpcap，IPv4 / IPv6 | lsof 快照，尝试读取应用图标 | scripts/package.sh 生成 .app |

实时采集需要系统允许访问网卡。Linux 和 macOS 使用非混杂模式，列表仅保留地址与所选接口匹配的 IP 包。离线文件可包含其他链路数据。Windows 不需要 Wireshark 或 Npcap。

## Ubuntu / Debian

安装完整 JDK 21 或更高版本，以及 libpcap、lsof、curl 和桌面运行库。以软件源提供的版本为准。Ubuntu 24.04 / Debian 13 可参考下面命令，较早版本可能使用 libpcap0.8 和 libgtk-3-0 包名。

```bash
sudo apt update
sudo apt install openjdk-21-jdk libpcap0.8t64 libgtk-3-0t64 lsof curl
java -version
javac -version
bash scripts/build.sh
bash scripts/run.sh
```

若发行版仓库没有 JDK 21，请先安装适合该发行版的完整 JDK 21，并让 JAVA_HOME 和 PATH 指向它。旧系统的 libpcap 包名可通过 apt search libpcap 查询。

抓包权限由内核和系统策略控制。普通账户可打开离线文件。实时采集若提示 Operation not permitted，请使用组织批准的抓包授权方式。Linux 需要相应的 CAP_NET_RAW 权限，某些配置还需 CAP_NET_ADMIN。不要给通用 java 可执行文件永久赋予网络能力。以 root 启动 GUI 会扩大权限并可能因桌面会话隔离而失败。

## macOS

安装完整的 JDK 21 或更高版本，确保 `java`、`javac`、`jpackage` 可用。系统自带 libpcap 和 lsof。运行以下命令。

```bash
java -version
javac -version
bash scripts/build.sh
bash scripts/run.sh
```

实时采集需有访问 /dev/bpf 的权限。受管理的电脑请联系管理员配置适当权限。Apple Silicon 使用 ARM64 JDK，Intel 使用 x64 JDK。首次构建会按当前系统架构下载 OpenJFX。

## 绿色版打包

在目标系统和目标架构上使用完整 JDK 构建。

```bash
bash scripts/package.sh
```

Linux 生成 `dist/linux/NetCat` 或 `dist/linux-aarch64/NetCat`。保留整个目录，运行其中的 `bin/NetCat`。macOS 生成 `dist/mac/NetCat.app` 或 `dist/mac-aarch64/NetCat.app`。分发时保留整个 .app。应用包含 Java 运行时，系统 libpcap、lsof 和桌面库仍由目标系统提供。

构建脚本会从 Maven Central 下载对应平台的 OpenJFX 21.0.5。已下载的依赖保存在 .build 目录。生成的应用尚未签名。公开分发 macOS 版本时需自行处理签名和公证。脚本拒绝覆盖已存在的应用镜像。

## Windows

完整 JDK 21 和 Inno Setup 6.5+ 可用于生成安装包。双击 `run.bat` 启动工程中的预编译 JAR。运行 `package.bat` 生成绿色版，使用 `Make-NetCat.bat` 或 `make-setup.bat` 生成安装包。抓包时以管理员身份运行。

## 快速使用

1. 打开「异常练习」并点击「异常」，选中一行查看解释。
2. 打开「HTTP 请求练习」，双击首包查看 HTTP 请求及原文。也可拖入 PCAP/PCAPNG。
3. 实时采集前取得系统权限，选择网卡，然后在本机应用中产生通信。
4. 查看程序列，悬停可见 PID、方向与匹配依据。右键按程序或 PID 筛选。

支持清屏、暂停显示、自动滚动、标记、分析概览、IPv6 诊断、CSV、PCAPNG 和匿名统计导出。Ctrl+L 清屏，Ctrl+F 搜索，Ctrl+P 暂停显示，Ctrl+B 标记，F1 帮助。

## 分析限制

- TCP 使用连接表匹配，UDP 使用端口推测。Unix 的 lsof 只能看到当前权限允许访问的进程，短连接可能遗漏。Linux 桌面图标仅尝试匹配常见 .desktop 和 PNG 图标。读取失败时显示占位符。代理、VPN 和浏览器网络进程可能代其他应用通信。
- 实时采集最多 30,000 包或 64 MiB。Unix 支持 Ethernet、NULL、RAW、Linux cooked v1/v2 链路。只展示所选网卡本机 IP 相关报文。
- 支持明文 HTTP/1.x 请求重组及部分 IPv6 扩展头。不解密 HTTPS，不支持 HTTP/2、HTTP/3 请求解析或 IP 分片重组。
- PCAPNG 不保存程序归属。离线文件无法还原历史 PID。原始报文可能包含敏感信息，请在授权范围内采集并审查导出内容。

## 开发与验证

`bash scripts/build.sh` 编译并运行八组测试。Windows 使用 `build.bat`。测试覆盖离线文件、HTTP、IPv6、进程匹配和 Unix 适配。真实网卡权限、macOS 图标与系统打包需在对应机器验证。

OpenJFX 和 JNA 的许可文件见 LICENSE-OpenJFX.txt 与 LICENSE-JNA.txt。
