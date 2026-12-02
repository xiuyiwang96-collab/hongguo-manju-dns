# 兼容性与证据

以下区分格式支持、真实安装、用户观察与因果证明。资料核查日：2026-12-02。

| 环境 | 配置能力 | 真实安装 | 广告效果 |
|---|---|---|---|
| iOS14之前 | 当前原生payload不支持 | UNKNOWN，未尝试安装 | UNKNOWN |
| iOS14起、27之前 | 官方schema支持；App最低系统要求另计 | PHONE_TEST_REQUIRED | UNKNOWN |
| iPhone13 Pro Max / iOS27.2.1 / 漫剧7.4.5，原始v0.1 | 传统payload已deprecated | PASS，用户提供安装页面 | 用户反馈观察期未再见广告，因果UNKNOWN |
| 同一设备，当前公开候选 | DNS设置与原始版一致；命名和标识不同 | PHONE_TEST_REQUIRED | UNKNOWN |
| 其他机型、系统、App版本和未来版本 | 需具体核对 | PHONE_TEST_REQUIRED | UNKNOWN |

公开候选没有新增真机测试记录。不要将“生成文件”“DNS返回空地址”“安装成功”混写成“广告已完全屏蔽”。此前公开DoH对照查询仅从一台Mac发出，不证明手机或所有网络下结果一致。

原始文件SHA256：`53a5c2217c9e40f50f405e791ec984f5e10d3041c8a26eddd5de079ab362aacf`。这是原版证据锚点，**不是本仓库公开候选的校验值**。公开候选校验值见根目录SHA256SUMS.json。

用户反馈没有记录精确时长、集数、前后广告次数和VPN状态，不能排除缓存、投放频率、账号分组或服务端实验。邮件/工作、重启、蜂窝数据及卸载恢复未完成完整真机门禁。

Apple官方schema显示 `com.apple.dnsSettings.managed` 从iOS14起支持手工安装，无需监管；手工安装适用于蜂窝网络。当前版本只使用DNSProtocol、ServerURL和SupplementalMatchDomains，没有加入iOS26才引入的AllowFailover等较新字段。

此传统格式从iOS27起deprecated；deprecated不等于removed，不能否定已有安装证据，也不能保证以后不移除。新声明式格式有本地安装能力，但其分发与跨版本行为不在本候选实现范围内。

手机系统能装配置，仍不代表你要用的红果App支持同一系统。App和广告接口会更新，既有VPN、HTTPDNS、缓存或直连IP可改变效果。不要求用户更改原有VPN来得到“通过”的结果。

原始反馈已脱敏存于 [initial-observation.json](../evidence/initial-observation.json)。

依据：[Apple固定版本schema](https://github.com/apple/device-management/blob/9e7fdbe23990b2551c4b29b39bc8b0de956805eb/mdm/profiles/com.apple.dnsSettings.managed.yaml)、[Apple DNS说明](https://developer.apple.com/documentation/devicemanagement/dnssettings)、[Apple加密DNS和VPN解析行为](https://developer.apple.com/videos/play/wwdc2020/10047/)。
