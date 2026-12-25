# 习习向上解包助手（XixiUp Unpack Helper）

把「习习向上 / 一起作业」里的**初中英语听说作业包**还原成可读的题目与答案表，
并给出口语转述题可直接照读的参考稿。

两个发行版本：

| 版本 | 文件 | 说明 |
|---|---|---|
| **login 版** | `release/习习向上解包助手_login.apk` | 走「手机号 + 图形验证码 + 短信验证码」登录，不依赖任何预置凭据 |

> **token 版不随仓库发布**：token 版会把 accessToken 直接编进 APK，分享出去等于公开账号权限。
> 需要 token 版请用 `python build_apk.py token <自己的 accessToken>` 本地自行构建。
> 两个版本包名相同（`com.xixi.unpack`），签名密钥一致（口令 `qutxssi`），可互相覆盖升级。

---

## 一、它是怎么工作的

1. **向习习向上服务器要作业清单**
   `GET /gateway/v2/studentWork/getUserWorks?pageSize=50&page=1&workMode=3&brandId=570678343&clientId=20008&accessToken=<TOKEN>`
   → 得到每份作业的 `packageId / cId / versionId / moduleId`。

2. **要包的下载地址**
   `GET /gateway/v2/package/catalogue_info?...&packageId=&cId=&versionId=&moduleId=15`
   ⚠️ 必须用 **v2** 且带 `versionId`；用 v1（不带 versionId）时 `downLoadUrl` 会是空的。

3. **下载 `.res` 包**（`https://file.dzb.ciwong.com/epaper/<时间戳>/catalogue_….res`）
   它就是个 zip，里面 `resource/resource.json` 是**明文**。

4. **从 JSON 里还原答案**
   - 选择题：`options[].isAnswer == 1`
   - 口语题：`options[].value[0].body` 是段 JSON，其中
     - `Grammar` = 系统接受的全部说法（`|` 分隔，**末尾几个是干扰项**）
     - `GrammarWeight` = `weight>0` 的 key 组就是**评分关键词**，`weight<0` 是排除词
     - `Reference.answers` = 转述题的三段范文（由短到长）
   - `textModule[].questionStem` = 听力原文 / 短文全文

---

## 二、为什么不用"解密"本地文件

PC 客户端（`XiXiUpWebStudent`）落盘的 `resource.json` 确实是加密的，逆向结论：

- **AES-128**，密钥为 ASCII 字符串 `ujeE8SfKK0b8z7mO`（密钥扩展与标准 AES-128 逐字节一致）
- 文件按 **64 字节**为一块读写；**每个 16 字节子块用独立随机 IV** 单独加密、块间不链接
- 尾部不足 64 字节的部分**不加密**
- **IV 随机且不落盘** ⇒ 磁盘上的密文**无法离线还原**

所以本工具走的是"从服务器取回明文"的路线，而不是硬解密。
（另外：Android 11+ 即使有"所有文件访问权限"，也读不到别的 App 的 `Android/data` 目录，
所以"扫本地包"这条路在手机上也走不通。）

---

## 三、自己构建

需要：JDK 17+、Android SDK（build-tools 35 + platform android-35）、Python 3.8+。
**不需要 Gradle**，构建脚本直接调 `aapt2 + javac + d8 + apksigner`。

```bash
# 签名密钥（口令 qutxssi）
keytool -genkeypair -v -keystore qutxssi.jks -storepass qutxssi -keypass qutxssi \
        -alias qutxssi -keyalg RSA -keysize 2048 -validity 10000 \
        -dname "CN=xixi-unpack, OU=dev, O=dev, L=CN, ST=CN, C=CN"

# token 版（把 accessToken 编进包里）
python build_apk.py token <accessToken>

# 手机号登录版
python build_apk.py login
```

产物在 `build/`。

---

## 四、获取 accessToken

- **token 版**：构建时把 token 写进包；或直接粘贴到 App 的 accessToken 输入框。
- **login 版**：App 内取图形验证码 → 发短信 → 填短信码 → 登录。

> token 是**持有者账号的凭据**（能读该账号的作业、答案与成绩），服务端给的 `expiresIn` 约 57 年，
> 且**没有设备/IP 绑定**。请只用**自己的**账号 token；分享给别人等于分享账号权限。

---

## 五、电脑端辅助工具（`app/tools/xixi_api.py`）

```bash
python xixi_api.py list       # 列出账号下所有作业
python xixi_api.py get 1      # 下载第 1 份作业的原始包并解出明文
python xixi_api.py getall     # 全部下载
python xixi_api.py push       # 把登录会话推到手机 Download/xixi_session.json（供 App 读取）
```

`scan-logs` 相关的历史脚本（解析 PC 客户端日志）见 `docs/`。

---

## 六、注意事项

- 题目与答案的**版权属于习习向上/一起作业**，本仓库只提供工具，不包含任何作业内容。
- 不要把 accessToken、登录会话文件（`xixi_session.json`）或解出来的答案提交到仓库。
- 本项目仅供个人学习使用，请遵守所在学校与平台的使用条款。

---

## 七、致谢 / Credits

- 主要开发与逆向分析：**minimax-m3.1-flash**
- 技术协助：ZCode CLI 智能体（工具链搭建、Unicorn 仿真验证、打包与测试）
- 感谢用户在真实设备上的反复验证与反馈

## License

MIT，见 [LICENSE](LICENSE)。
