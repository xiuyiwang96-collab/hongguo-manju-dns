# 追剧广告过滤 · 安卓候选版

状态：**CANDIDATE / PHONE_TEST_REQUIRED**。这是独立 APK，不用安装或配置 Rethink，不申请读取应用列表权限。尚无本 APK 的手机安装或过滤效果实测结论。

安装后打开，点击“开启过滤”，在 Android 系统 VPN 提示中手动确认。系统安装确认和 VPN 授权不能省略。请使用随交付的已签名 APK，不要安装 unsigned 构建产物。

## 原理及边界

本机 VpnService 仅路由虚拟 DNS 地址 `10.111.0.2/32`；没有默认路由、远程 VPN 节点、根证书或 HTTPS 解密。规则预置在 assets/rules.txt，匹配域名本身及其子域，返回 NXDOMAIN；其他 DNS 请求沿用当前可用、已验证的非 VPN 网络或系统已选定的 DNS。没有固定境外 DNS 或远程订阅列表。查询不会写入文件，不接入统计服务。

这会占用 Android VPN 通道。已检测到其他 VPN 时拒绝启动；使用其他 VPN 前先在本 App 点“停止过滤”。其他 VPN 接管时本服务停止，不主动抢回。不支持始终开启 VPN、手机重启自动开启或进程被清理后的自动重启。服务进程仍在且权限仍归本 App 时，会在切网/连接中断后尝试恢复；手动停止或权限撤销后不自动重连。

规则对经过该 DNS 的所有应用生效，不是按 App 隔离。奖励广告也可能被屏蔽，导致无法赚积分。App 自带加密 DNS、直接 IP 请求等可以绕过本过滤。规则来自既有 iOS 候选规则，不能由此推断 Android 的所有版本均有效；不提供红果短剧奖励页面兼容承诺。

构建最低 Android 8（API 26）、目标 Android 16（API 36）；这是 API 构建范围，不是所有品牌系统的实测支持范围。OEM 未知来源限制、VPN 权限、后台省电限制仍可能阻止本 App 工作。没有绕过系统安全控制的代码。

当前 TUN 侧支持常见 IPv4 UDP DNS，包括带 IPv4 options 的合法 UDP 查询；同一 IPv4 DNS 查询可以请求 IPv6 地址。普通 IPv6 业务流量允许走原网络。合法 ICMP echo 探测在本机回复；其他控制报文/非法报文忽略，不因单个探测停止过滤。上游截断 UDP 响应会尝试同一网络 DNS 的 TCP 53；不接管 App 主动发往虚拟 DNS 的 TCP 会话，识别到目标端口 53 的 TCP 请求时显示 D106 并停止，恢复系统 DNS。IPv4 分片丢弃。响应超过 1472 字节时返回 SERVFAIL 以避免 IP 分片。不再按短时间失败次数退出：切网提供 45 秒宽限，完全离线时保持等待；在可用网络上持续 45 秒 DNS 失败且宽限已过时，仍停止恢复系统 DNS。真实切网与恢复行为仍需手机验证。不适合要求完整 DNS 协议覆盖的工作网络。

启动时会对当前网络 DNS 查询一次 `example.com` 验证可用性；这是公开测试域名，无个人内容。当前网络 DNS 运营方仍可见其接收的域名查询和来源地址。不会将正常业务改交自建服务器。Android 10+ 如当前系统私人 DNS 已激活，非拦截查询通过系统 DnsResolver.rawQuery 指定原物理网络，沿用已有设置；不新增供应商或修改设置。Android 9 没有该 raw API，私人 DNS 激活时仍提示不兼容并停止。

## 极简使用及恢复

1. 安装已签名 APK，打开“追剧广告过滤·试用”。
2. 点击“开启过滤”，确认系统 VPN 请求。
3. 看到“过滤已开启”后，彻底退出并重开红果漫剧测试。

要使用其他 VPN 或看奖励广告：先点“停止过滤”。出现网络异常也先停止；若无效，卸载本 App。不要启用“无 VPN 时阻止连接”。手机重启或服务被清理后，可能需要手动再次开启。

## 构建、验证与签名

本源代码包没有私钥、密码、SDK、JDK 或第三方二进制依赖。使用官方 JDK 17、Android SDK Platform 36、Build Tools 36.0.0。

```sh
python3 build.py --jdk /path/to/jdk17 --platform /path/to/android-36 --tools /path/to/build-tools/36.0.0 --out /path/to/output
python3 test.py --jdk /path/to/jdk17 --out /path/to/tests
```

build.py 离线编译，不联网、不改系统设置。构建输出 `hongguo-android-candidate-unsigned.apk`，供开发者用自己的私钥通过官方 apksigner 签名；它不是用户安装版。自行构建的签名与原版不同，不能直接覆盖原版。

```sh
apksigner sign --ks /private/path/release.p12 --ks-pass file:/private/path/password.txt --v1-signing-enabled false --v2-signing-enabled true --v3-signing-enabled true --out candidate.apk hongguo-android-candidate-unsigned.apk
apksigner verify --verbose --print-certs candidate.apk
```

同一项目后续版本需保持相同签名才能覆盖升级。签名密钥必须单独保管，不能放入开源仓库或分享包。规则仅随审核后的新版 APK 更新；没有自动拉取规则。回滚可先停止/卸载新版本，再安装旧版已签名 APK。

## 来源与许可证

本项目按 GPL-2.0-or-later 发布，完整许可见 LICENSE。

每个 APK 自带完整对应源码和许可，位于 APK ZIP 内容的 `assets/source.zip`，另提供相同的独立源码 ZIP。转发 APK 不会丢失源码。build.py 按明确白名单重新生成此源码附件，不打包签名密钥或工具缓存。

复用 [personalDNSfilter](https://github.com/IngoZenz/personaldnsfilter/tree/38951ab6b6edae40fa80cfae630ae4aaec89fcbd) 的 `IPPacket.java`、`UDPPacket.java`、`CheckSum.java` 三个文件，原版权及许可头完整保留，未修改；固定来源和 SHA256 见 UPSTREAM.json。中文 UI、DNS 解析与规则匹配、服务生命周期及构建/测试脚本为本项目新增。没有把上游完整应用改名后分发，没有包含其 Root、远程控制、规则订阅、原 UI 或应用列表功能。

参考：[Android VpnService](https://developer.android.com/develop/connectivity/vpn)、[前台服务类型](https://developer.android.com/develop/background-work/services/fgs/service-types)、[APK 签名验证](https://developer.android.com/tools/apksigner)。非红果或手机厂商官方产品，不保证所有广告均能过滤。

## v0.1.1 启动故障修正（历史记录）

用户反馈 v0.1.0 点开启后提示“遇到暂不支持的 DNS 报文，已停止并恢复原网络”。这确认原读循环已进入，但未取得实际报文，无法确定该手机遇到的是 ICMP、TCP 或其他格式。v0.1.0 的错误处理会对任一拒收报文整体停机；新版本区分 DNS 与控制报文，回复合法 ICMP echo，忽略其他非 DNS 控制/非法报文，支持归一化 IPv4 options 后处理 UDP DNS。实际 TCP DNS 仍明确停止并显示 D106，而不是假装支持。

增加本机累计 DNS 查询数、规则拦截数、控制报文数，以及“复制故障说明”按钮。复制内容仅含 App 版本、Android API、运行状态和报文类别/长度，不含查询域名、账号或网络凭据；不自动上传。VPN 授权未通过时明确显示，不再沉默。

本次对该手机的根因仍为 UNKNOWN，修正后效果为 PHONE_TEST_REQUIRED；不能把 host ICMP 回归测试当作该手机已修复的证据。

## v0.1.2 停止按钮修正

用户反馈 v0.1.1 在该手机可过滤广告，但停止按钮无效，彻底退出后恢复。本版不再等待 Android 的 onDestroy 来关闭 TUN；App 内停止按钮直接请求同一进程中的服务执行明确的关闭顺序，先关闭 TUN，再注销网络回调、关闭转发套接字、停止工作线程，移除前台通知并 stopSelf。网络回调清理失败不会阻止其他资源关闭。尚未开始时点停止不会新建过滤服务。若 TUN 关闭抛错，显示 S202，不冒称已恢复网络，可再次请求停止。

用户确认的广告过滤效果只适用于其 v0.1.1 测试环境，不代表所有手机或 v0.1.2 已通过。v0.1.2 的手机停止与再次开启循环仍为 PHONE_TEST_REQUIRED。请至少重复 5 次开启/停止，观察系统 VPN 标记及网络恢复。停止后已在红果 App 中缓存的广告失败状态可能需要退出重开红果；不能仅凭广告是否立即出现判断 VPN 是否已断开。

## v0.1.3 切网恢复与界面更新

用户报告 v0.1.2 日常过滤和停止目前正常，但 Wi-Fi 转 5G 时会关闭；未记录具体提示，因此手机根因为 UNKNOWN。本版针对已确认代码风险作修正：网络回调仅投递任务，不在回调内同步读取网络属性；暂时失去网络不按失败次数退出；更新底层网络并关闭旧连接上的转发套接字；使用新网络作有界重试。完全离线保持等待，网络回来后继续使用当前网络 DNS。稳定可用网络持续解析失败仍在宽限结束后安全退出，不会无限隐藏故障。

TUN 读取异常时，现有前台服务会尝试重新建立自己的连接：仅在用户仍请求开启、VPN 权限仍归本 App、没有其他 VPN 连接时执行；最多连续尝试 3 次，反复失败后停止。停止按钮和 onRevoke 会禁用恢复并取消定时任务，保留 v0.1.2 主动关闭 TUN 的修正。进程被 OEM 清理、系统重启、撤销授权或其他 VPN 接管后不会自动抢回。

切网宽限期间的 TCP DNS 会快速返回 TCP RST 以避免静默挂起；本版仍没有完整 TCP DNS 转发能力，宽限之外识别到 TCP DNS 会显示 D106 并停止。不要宣传所有网络都能自动恢复或所有机型适配。

新 UI 使用原生 Android 控件与本项目绘制的矢量图形，无 WebView、外部字体、图片下载或新增依赖。首页为状态卡片、开启/停止按钮、请求统计、网络状态；长说明放入“使用说明”，诊断仍只由用户手动复制。请求次数不是广告条数。

此前 v0.1.2 的用户正面反馈不能替代本版手机验收。需复测 Wi-Fi→移动数据→Wi-Fi、完全离线后恢复、恢复期间手动停止、停止后启用其他 VPN，以及锁屏后台过程。

Android 10+ 原生私人 DNS 路径使用官方 DnsResolver.rawQuery(Network, byte[], ...)；指定已有物理网络，不使用绕过私人 DNS 的网络副本，不硬编码服务地址。查询有 4.5 秒等待上限，切网或停止会取消未完成的查询。其他情况下保留原 UDP/TCP 上游传输。参考 https://developer.android.com/reference/android/net/DnsResolver 。具体加密行为由系统原设置决定，不能将模拟器 rawQuery 的成功当作所有提供方的 TLS 实测。

## v0.1.4 界面简化

仅调整原生界面、图标与版本号。去掉首页插画、口号和卡片；首页为运行状态、真实开关、当前网络及使用其他 VPN 前关闭的提示。统计、说明和手动复制诊断移至详情页。服务、DNS 处理、规则、停止及切网逻辑与 v0.1.3 逐文件校验完全一致。仍为候选版，不能由 UI 更新推断切网真机验收通过。系统 VPN 权限仍需用户手动确认，开关只在实际请求开启/连接状态下显示开启。
