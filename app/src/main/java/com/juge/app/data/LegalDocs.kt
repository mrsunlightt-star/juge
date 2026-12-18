package com.juge.app.data

/**
 * 《用户协议》与《隐私政策》全文。
 *
 * 与代码实际行为保持一致，修改数据实践时必须同步更新本文件（并递增
 * [AppPrefs.CURRENT_PRIVACY_VERSION]，让老用户重新看到并同意新版本）；
 * 官网 juge-website/privacy.html、terms.html 是同一份文本的网页版，也要一起改。
 * - 金句内容、分类、样式、背景图 → 仅存本机（DbHelper / SharedPreferences）；
 *   只有用户主动「导出全部金句」时才经系统文件面板写出
 * - 相册图片 → 仅在用户主动通过系统选择器挑选后读取
 * - **没有账号体系**：不注册、不登录、不收集手机号，服务端也不存任何口令或登录令牌
 * - 设备标识 → [DeviceIdentity] 生成的随机值，只上传哈希（DeviceIdentity.kt 有完整说明）
 * - 支付 → 由支付宝在浏览器内完成，本应用不接触银行卡与支付凭证；服务端留档订单号、金额、
 *   状态、支付宝交易号、买家 OpenID（PayOrder.buyerOpenId）、脱敏后的买家登录名与通知留档
 *   （PayOrder.notifyRaw），用于对账与权益找回
 * - 换机找回 → 只在用户主动点击时，用支付宝授权换出买家标识反查订单，命中则签发一段**签名凭证**
 *   （只有服务端私钥签得出来，客户端用内置公钥验签），凭证随激活记录存本机
 * - 权限 → 本应用自己只有 INTERNET 与 VIBRATE；ACCESS_NETWORK_STATE / ACCESS_WIFI_STATE
 *   由支付宝 SDK 的 manifest 合并进来
 * - 崩溃诊断 → 仅写入应用私有目录 `filesDir/crash/`，不联网、不上传；只有用户在
 *   「PRO 会员」弹窗主动点「导出诊断信息」时内容才离开设备，也可随时「清除记录」
 */
object LegalDocs {

    const val APP_NAME = "句阁"
    const val SITE = "https://puretxt.cn"
    const val ENTITY = "于都县虞都之南科技工作室"
    const val EMAIL = "787415091@qq.com"
    /** App 备案号（工信部 App 备案，与网站备案 赣ICP备2026021624号-1 同主体不同编号） */
    const val ICP_LICENSE = "赣ICP备2026021624号-2A"
    const val ICP_QUERY_URL = "https://beian.miit.gov.cn/"

    val USER_AGREEMENT: String = """
生效日期：2026-12-07

一、协议的接受

欢迎使用《句阁》（英文名 DeskQuotes，以下简称"本应用"）。本应用是一款运行于安卓系统的桌面组件（Widget）工具，用于在手机桌面展示您自定义的文字内容并支持样式个性化设置。

在使用本应用前，请您完整阅读本协议。当您点击"同意并继续"，即表示您已阅读、理解并同意本协议全部内容；如您不同意，请点击"不同意并退出"停止使用。

二、服务内容

1. 桌面组件：在系统桌面上添加 4×2、4×4 等尺寸的组件，展示您录入的文字内容。
2. 内容管理：录入、修改、删除文字内容，并可按自建分类整理。
3. 样式自定义：内置多套组件风格，支持背景颜色、背景图片、透明度、圆角、字体、字号、加粗、斜体、颜色、阴影、对齐等参数的调整。
4. 桌面编辑：点击桌面组件可直接打开应用，并定位到该组件的编辑页。
5. 会员服务：付费激活后永久解锁全部内置风格及后续版本新增风格，并可将全部金句按分类导出为 Markdown 文件。

三、权益归属与找回

本应用不设账号：不需要注册、不需要设置密码，也不收集手机号。

会员权益与**付款时使用的支付宝账号**关联。更换设备或重装应用后，可在「PRO 会员」弹窗中点击「已购买过？用支付宝找回」，跳转支付宝确认身份后即可把授权迁移到新设备，无需填写任何资料。

若当初由家人或朋友代为付款，该笔订单的权益属于付款人的支付宝账号。此时请通过本协议末尾的联系方式提供支付宝交易记录，我们人工协助核对与找回。

四、付费与激活

1. 会员为一次性买断，永久有效，后续无订阅费用。具体金额以购买页面（$SITE/buy.html）展示为准。
2. 支付通过支付宝完成，付款过程在系统浏览器内进行（手机网站支付）。付款成功后权益即可激活。
3. 激活方式有两种，任选其一：付款完成时浏览器自动唤回本应用完成激活；或在「PRO 会员」弹窗中输入付款结果页上的 16 位激活码手动激活。激活码一次有效，签发后 7 天内可用。
4. 会员授权与激活时的设备绑定，同一份授权不能在多台设备上重复激活。更换设备或重装应用后，请通过「已购买过？用支付宝找回」把授权迁移到新设备。本机内容（金句、分类、样式、背景图）不随权益迁移，建议使用系统「云备份 / 换机迁移」一并带走。
5. 退款规则：
   （1）自付款之日起 7 日内、且尚未激活的，可申请全额退款；
   （2）已激活使用的订单属于已交付的数字化商品，不支持退款；同一支付宝账号重复付款的，可申请退还重复部分；
   （3）因我方原因导致会员权益无法正常使用、且 7 日内未能修复的，无论是否已激活，均可申请全额退款；
   （4）申请方式：发送邮件至 $EMAIL，注明付款支付宝账号、交易订单号与申请原因，以邮件发出时间为准；审核通过后 1 个工作日内发起退款，按支付宝原路退回，到账时间以支付宝处理为准；
   （5）以上规则不影响您依据《消费者权益保护法》等法律法规享有的法定权利。

五、用户行为规范

您录入或导入的文字内容、导入的背景图片均保存在您自己的设备本地。您应对所录入或导入内容的合法性负责，不得录入侵犯他人合法权益的内容。除您主动导出外，本应用不提供内容发布或分享功能，不会将您的内容公开展示。

六、知识产权

本应用及其内置的风格、图标、字体、插画等资源的知识产权归开发者或相应权利人所有。您不得对本应用进行反向工程、破解、二次打包或用于商业转售。

七、免责与责任限制

1. 桌面组件的显示效果依赖手机系统桌面的实现，不同厂商系统（如 HarmonyOS、MIUI、EMUI、ColorOS、OriginOS）可能存在组件数量上限、自动清理、刷新策略差异等情况，本应用无法保证在所有机型上表现完全一致。
2. 因您自行卸载应用、清除应用数据、更换设备导致的本地内容与激活记录丢失，本应用不承担赔偿责任。
3. 在法律允许的最大范围内，本应用对间接损失不承担责任。

八、协议变更

我们可能随版本更新调整本协议。协议更新后，我们会在新版本中重新向您展示。若您继续使用，视为接受更新后的协议。

九、其他

本协议适用中华人民共和国法律。本应用的运营主体为$ENTITY，官方网站为$SITE，联系邮箱：$EMAIL。
    """.trimIndent()

    val PRIVACY_POLICY: String = """
生效日期：2026-12-17

本政策说明《句阁》如何收集、使用、存储和保护您的信息。我们遵循"最小必要"原则：本应用的核心功能完全在您的设备本地完成。

一、我们收集哪些信息

本应用没有账号：不需要您提供姓名、手机号或邮箱。本应用不读取您的通讯录、位置、通话记录、短信，也不读取 IMEI、MAC 地址、序列号、ANDROID_ID 等系统设备标识，未接入任何广告 SDK 或统计分析 SDK。

会离开您设备的信息只有两类，且都只在您主动使用会员功能时产生：支付与激活相关的订单信息，以及一个由本应用随机生成的设备标识（均见第四节）。

唯一会处理个人信息的第三方是支付宝 SDK——它只在您主动点击「找回」时启动（付款本身在浏览器里完成）。具体见第六节第 3 项。

二、仅保存在您设备本地的信息

以下信息全部存储在您的手机本地，我们不会上传：

1. 您录入或导入的文字内容与自建分类；
2. 组件的样式配置（背景颜色、背景图片、透明度、圆角、字体、字号、阴影、对齐等）；
3. 您导入的背景图片文件；
4. 会员激活状态与激活记录。

这些信息离开设备只有两种情况，且都由您主动发起：使用「金句导入/导出」中的「导出金句」时，文件写入您在系统文件面板中选定的位置，之后由该位置所属的应用或服务按其自身规则处理；以及第七节所述的系统备份。本应用自身不提供内容分享功能。

当您主动点击「金句导入/导出」并选择「导入金句」时，本应用会调用系统文件选择器读取您明确选择的一个 Markdown 或文本文件。文件内容仅在本地解析并写入您的金句库；本应用不会扫描其他文件，也不会上传导入内容。

三、相册权限

当您主动为组件选择背景图片时，本应用会调用系统图片选择器读取您挑选的那张图片。图片仅在您确认选择后才会导入本应用，未经您选择，本应用不会读取相册中的任何内容。本应用不申请后台读取相册的权限。

四、支付与设备绑定

支付在**系统浏览器**里用支付宝完成（手机网站支付）：点击购买会打开 $SITE/buy.html，付款过程不经过本应用。
本应用不接触、不存储您的银行卡号、支付密码或支付宝账号。付款后，本应用向我们的服务端提交的只有两样东西：浏览器自动唤回本应用带回的一次性凭据，或您手动输入的 16 位激活码；以及下面这个设备标识。服务端据此签发会员授权，并记录以下与订单相关的信息，仅用于对账、权益找回与纠纷处理：

1. 本应用生成的订单号、商品名称、订单金额、订单与支付状态、创建与支付完成时间；
2. 支付宝返回的交易号；
3. 买家标识：支付宝为本应用下发的买家 OpenID（一串仅对本应用有效的字符，不含姓名、手机号、身份证号，也不能用于在其他应用中识别您；2026 年 11 月之前的历史订单保存的是支付宝用户号）；
4. 已脱敏的买家登录名（手机号保留前 3 位与后 4 位，如 `138****1234`；邮箱保留账号部分前 3 位与完整域名），以及支付宝支付通知的留档（其中的买家登录名同样已脱敏）。原始登录名不落盘、不写日志；
5. 设备标识的哈希值，以及绑定与换机的时间、次数。

保存期限：未支付的订单在 48 小时后自动删除；已支付订单与绑定记录是您的权益凭证，在您申请删除前一直保留（方式见第八节）；订单数据库的备份最多保留 90 天。

**设备标识是什么**：会员授权与激活时的设备绑定，同一份授权不能在多台设备上重复激活。为此，本应用在第一次需要时生成一个随机数并保存在应用私有目录，对外只上传它的哈希值（不可反推）。它不来自 IMEI、MAC 地址、序列号、ANDROID_ID 或任何硬件信息，也与您的支付宝账号无关；只在激活与「找回」时随请求发送；清除应用数据或卸载重装后会重新生成，届时按新设备处理，通过「找回」迁移授权即可。

签发的会员授权凭证是一段由服务端私钥签名的声明（含商品标识、买家标识的哈希值、设备标识的哈希值、付款时间），保存在您的设备本地，不含买家标识或设备标识原文，用于证明「这份 PRO 确实由服务端授予」——伪造或篡改的凭证无法通过验签。凭证不含任何登录态，也不能用来登录或代表您操作支付宝。

上述信息不会用于广告或用户画像。支付宝在支付过程中会按其自身规则处理必要信息，相关处理适用《支付宝隐私权政策》。

五、支付宝身份核验（仅当您使用「找回已购」）

本应用没有账号，平时不向任何服务器发送您的身份信息。只有当您在更换设备或重装应用后主动点击「已购买过？用支付宝找回」时，才会发生以下过程：

1. 本应用向我们的服务端请求一段授权参数，再由支付宝 SDK 拉起授权页面，由您决定是否授权；
2. 您同意后，支付宝返回一个一次性的授权码，本应用随即把它交给我们的服务端；
3. 服务端用该授权码向支付宝换取您的买家标识（OpenID），并据此查询是否存在已支付订单。

我们**只保存这个买家标识**用于订单归属核对，不获取也不保存您的支付宝昵称、头像、手机号、真实姓名或任何支付凭证。若您不点击找回，上述过程不会发生。

命中订单后，服务端会签发会员授权凭证并把授权迁移到当前设备（凭证的内容见第四节）。

六、信息的共享与转让

我们不会向任何第三方出售、出租或交易您的个人信息。除以下情形外，不对外提供：

1. 您主动选择使用支付宝支付时，为完成支付所必需的信息传递；
2. 法律法规要求或司法、行政机关依法要求提供；
3. 第三方 SDK 清单：本应用只接入一个会处理个人信息的第三方 SDK，且只在您主动点击「找回」时才会启动。

   名称：支付宝支付 SDK（由支付宝（中国）网络技术有限公司提供）
   使用目的：**仅用于换机找回**时拉起支付宝授权页（确认「这笔订单是不是这个支付宝账号付的」），以及必要的安全风控。
   付款本身走浏览器：点击购买会打开系统浏览器访问官网收银台（手机网站支付），付款在浏览器内完成，本 SDK 不参与下单与扣款。
   可能处理的个人信息：设备信息（设备标识符如 IMEI/IMSI/AndroidID、MAC 地址、SIM 卡信息、BSSID/SSID、Wi-Fi 列表、设备序列号）、应用列表与运行中应用信息、位置信息、剪切板信息、传感器信息。以上为该 SDK 官方说明中列明的采集范围，实际采集取决于支付流程与您的系统设置。
   隐私政策：https://render.alipay.com/p/c/k2cx0tg8
   它同时会把自己的两条权限合并进安装包：`ACCESS_NETWORK_STATE`（读取网络连接状态，用于在无网/弱网时给出提示而不是干等超时）与 `ACCESS_WIFI_STATE`（读取 Wi-Fi 开关与连接状态，同上，属于该 SDK 风控与网络判定的组成部分）。这两条不是本应用主动申请的，也无法在不破坏支付功能的前提下移除。

   本应用自己申请两条权限：`INTERNET`（访问网络，用于激活与找回时同我们的服务端通信）与 `VIBRATE`（振动，仅在您调节字号、行距等数值时给出一次轻微的触感反馈）。两者都是普通权限，安装即授予，不涉及个人信息。

   除上述 SDK 外，本应用未接入广告、统计、推送、社交、地图等任何其他第三方 SDK。

七、数据安全

我们采取以下措施保护您的信息：服务端不存储任何口令或登录令牌；订单查询按买家标识进行，接口有频率限制；本应用与服务端之间的通信全程使用 HTTPS，并内置了服务器证书校验；本地数据依托安卓系统提供的应用私有存储目录隔离。

服务端运行日志保留 14 天，仅用于排障与安全防护：其中不记录买家登录名，买家标识与设备标识只以不可逆的哈希片段出现；接口触发频率限制时会记录来源 IP 地址。

应用意外退出时，我们会在设备本地保存一份诊断记录（崩溃堆栈、系统版本、机型与应用版本），最多保留最近 5 份，仅用于排查问题。该记录不会自动上传，也不会发送给任何第三方；只有在「PRO 会员」弹窗中由您主动点击「导出诊断信息」并选择分享对象时，内容才会离开设备。您可随时点击「清除记录」删除，卸载应用或清除应用数据也会一并删除。诊断记录不含您的金句内容、背景图片、支付宝账号或任何持久设备标识。

关于安卓系统备份：若您开启了系统的「云备份」或「换机迁移」功能，安卓可能自动备份本应用的部分数据。我们已排除其中的敏感状态——隐私同意状态、会员激活记录（含权益凭证）与未结算的购买订单号均不参与备份；组件绑定关系会参与备份，用于换机后把桌面组件重新对回您的内容；您的文字内容、分类、样式配置、自定义背景图片与自定义颜色会参与备份，以便换机后恢复；用于授权绑定的设备标识不参与备份（否则新旧设备会拿到同一个标识），激活记录也不参与，所以换机后需要重新生成标识并「找回」一次。您可以随时在系统设置中关闭本应用的备份。

八、您的权利

1. 查看与修改：您可在应用内随时查看、修改、删除您的文字内容、分类与样式配置。
2. 删除：卸载本应用或清除应用数据，即可删除全部本地数据。
3. 删除服务端订单信息：本应用服务端只保存第四节所列的订单信息、买家标识与设备标识哈希，不含账号资料。如您需要删除，请通过下方邮箱提出，我们将在核实后处理；删除后该笔订单将无法再用于权益找回。
4. 撤回同意：您可以随时撤回对本政策的同意——在系统设置中清除本应用数据或直接卸载本应用即可，撤回后本应用将不再处理您的信息（此前基于您的同意已完成的处理不受影响）。撤回同意后，需要重新同意才能继续使用本应用。

九、未成年人保护

本应用不面向 14 周岁以下儿童单独提供服务。若您是未成年人，请在监护人陪同下阅读本政策并使用本应用。

十、政策更新

本政策可能随功能调整而更新。更新后我们会在新版本中重新向您展示。若涉及信息处理方式的重大变化，我们会以显著方式提示。

十一、联系我们

本应用运营主体：$ENTITY
官方网站：$SITE
联系邮箱：$EMAIL

如您对本政策有任何疑问、意见或投诉，或需要删除服务端保存的订单信息，请通过上述邮箱与我们联系，我们将在核实后处理。
    """.trimIndent()

    /**
     * 《字体许可》——内置字体授权情况。
     *
     * 内置字体均为第三方开源字体，为减小安装包体积已做子集化裁剪（按《通用规范汉字表》
     * 8105 字 + 常用符号，属于对字体的修改，仅删除冷僻字形，不改动保留字形的轮廓）。
     * 各字体的版权与授权声明如下，与 tools/fonts/README.md 保持一致。
     */
    val OPEN_SOURCE_LICENSES: String = """
本应用内置的字体均为第三方开源字体。为减小安装包体积，这些字体已按《通用规范汉字表》（8105 字）及常用符号、英文与西欧字母做了子集化裁剪（属于对字体的修改），裁剪仅删除冷僻字形，不改动保留字形的轮廓。

各字体的版权与授权声明如下，授权条款全文附于其后。

一、字体清单与授权

（一）SIL Open Font License 1.1 授权

1. 句阁黑体（基于思源黑体 Source Han Sans CN 子集化）
版权：© 2014-2025 Adobe (http://www.adobe.com/)，原字体保留字体名 'Source'
授权：SIL Open Font License 1.1 — https://scripts.sil.org/OFL
说明：OFL 第 3 条要求修改版不得使用保留字体名，因此子集版在字体内部改名为
「句阁黑体 / Juge Hei CN」；版权与授权声明原样保留，字形未作修改。

2. 句阁宋体（基于思源宋体 Source Han Serif CN 子集化）
版权：© 2017-2024 Adobe (http://www.adobe.com/)，原字体保留字体名 'Source'
授权：SIL Open Font License 1.1 — https://scripts.sil.org/OFL
说明：同上，子集版内部改名为「句阁宋体 / Juge Song CN」，版权与授权声明原样保留。

3. 霞鹜文楷 LXGW WenKai GB
版权：Copyright 2022-2026 LXGW (https://github.com/lxgw/LxgwWenkaiGB)；Copyright 2020 The Klee Project Authors
授权：SIL Open Font License 1.1 — https://scripts.sil.org/OFL

4. 毛笔楷书 Ma Shan Zheng
版权：Copyright 2018 The MaShanZheng Project Authors (https://github.com/googlefonts/mashanzheng)
授权：SIL Open Font License 1.1 — https://scripts.sil.org/OFL

5. jf open 粉圆 JF Open Huninn
版权：Copyright 2020-2024 justfont Co., LTD. (https://github.com/justfont/open-huninn-font)，保留字体名 'open huninn'、'huninn'；汉字部分改作自 Kosugi Maru (Copyright 2010 MOTOYA CO.,LTD.)，拉丁部分改作自 Varela Round (Copyright 2011-2016 The Varela Round Project Authors)
授权：SIL Open Font License 1.1 — https://scripts.sil.org/OFL

6. 英文衬线 EB Garamond
版权：Copyright 2017 The EB Garamond Project Authors (https://github.com/octaviopardo/EBGaramond12)
授权：SIL Open Font License 1.1 — https://scripts.sil.org/OFL
说明：纯英文字体，仅包含拉丁字母与常用符号，不包含汉字；选中它时中文金句由系统字体渲染。

7. 英文手写 Caveat
版权：Copyright 2014 The Caveat Project Authors (https://github.com/googlefonts/caveat)
授权：SIL Open Font License 1.1 — https://scripts.sil.org/OFL
说明：纯英文字体，仅包含拉丁字母与常用符号，不包含汉字；选中它时中文金句由系统字体渲染。

8. 志莽行书 Zhi Mang Xing
版权：Copyright 2018 The ZhiMangXing Project Authors (https://github.com/googlefonts/zhimangxing)
授权：SIL Open Font License 1.1 — https://scripts.sil.org/OFL
说明：字体内另有商标字段 ZhongQiFont 与厂商网址 http://www.zhongqifont.com/，该商标不属于本应用，仅随字体原样保留。本字体未声明保留字体名，子集化后仍沿用原字体名。

9. 流江草书 Liu Jian Mao Cao（钟齐流江毛笔草体）
版权：Copyright 2018 The Liu Jian Mao Cao Project Authors (https://github.com/googlefonts/liujianmaocao)；汉字书写：刘正江；拉丁部分：Kimberly Geswein；中旗字库（ZhongQi）
授权：SIL Open Font License 1.1 — https://scripts.sil.org/OFL
说明：字体内另有商标字段 ZhongQi Font Software 与厂商网址 http://www.zhongqifont.com/，该商标不属于本应用，仅随字体原样保留。本字体未声明保留字体名，子集化后仍沿用原字体名。字库仅覆盖 GB2312（6763 字），不含繁体字形。

10. WDXL 滑油字 SC WDXL Lubrifont SC
版权：Copyright 2025 The WDXL Lubrifont Project Authors (https://github.com/NightFurySL2001/WD-XL-font)；Copyright 2018-2020 The ZCOOL QingKe HuangYou Project Authors (https://github.com/googlefonts/zcool-qingke-huangyou)
授权：SIL Open Font License 1.1 — https://scripts.sil.org/OFL
说明：基于站酷庆科黄油体（ZCOOL QingKe HuangYou）扩充简体、繁体常用字与中英标点，并在 OFL 1.1 下发布。本字体未声明保留字体名，子集化后仍沿用原字体名。

（二）IPA Font License 1.0 授权

11. 霞鹜新致宋 LXGW Neo ZhiSong
版权：Copyright(c) 2023-2026 LXGW；Information-technology Promotion Agency, Japan (IPA), 2003-2019
授权：IPA Font License 1.0 — https://opensource.org/licenses/IPA/

12. 霞鹜新晰黑 Screen LXGW Neo XiHei Screen
版权：Copyright(c) 2021-2026 LXGW；Information-technology Promotion Agency, Japan (IPA), 2003-2019
授权：IPA Font License 1.0 — https://opensource.org/licenses/IPA/

二、SIL Open Font License 1.1 全文

SIL OPEN FONT LICENSE Version 1.1 - 26 February 2007

PREAMBLE
The goals of the Open Font License (OFL) are to stimulate worldwide development of collaborative font projects, to support the font creation efforts of academic and linguistic communities, and to provide a free and open framework in which fonts may be shared and improved in partnership with others.

The OFL allows the licensed fonts to be used, studied, modified and redistributed freely as long as they are not sold by themselves. The fonts, including any derivative works, can be bundled, embedded, redistributed and/or sold with any software provided that any reserved names are not used by derivative works. The fonts and derivatives, however, cannot be released under any other type of license. The requirement for fonts to remain under this license does not apply to any document created using the fonts or their derivatives.

DEFINITIONS
"Font Software" refers to the set of files released by the Copyright Holder(s) under this license and clearly marked as such. This may include source files, build scripts and documentation.

"Reserved Font Name" refers to any names specified as such after the copyright statement(s).

"Original Version" refers to the collection of Font Software components as distributed by the Copyright Holder(s).

"Modified Version" refers to any derivative made by adding to, deleting, or substituting -- in part or in whole -- any of the components of the Original Version, by changing formats or by porting the Font Software to a new environment.

"Author" refers to any designer, engineer, programmer, technical writer or other person who contributed to the Font Software.

PERMISSION & CONDITIONS
Permission is hereby granted, free of charge, to any person obtaining a copy of the Font Software, to use, study, copy, merge, embed, modify, redistribute, and sell modified and unmodified copies of the Font Software, subject to the following conditions:

1) Neither the Font Software nor any of its individual components, in Original or Modified Versions, may be sold by itself.

2) Original or Modified Versions of the Font Software may be bundled, redistributed and/or sold with any software, provided that each copy contains the above copyright notice and this license. These can be included either as stand-alone text files, human-readable headers or in the appropriate machine-readable metadata fields within text or binary files as long as those fields can be easily viewed by the user.

3) No Modified Version of the Font Software may use the Reserved Font Name(s) unless explicit written permission is granted by the corresponding Copyright Holder. This restriction only applies to the primary font name as presented to the users.

4) The name(s) of the Copyright Holder(s) or the Author(s) of the Font Software shall not be used to promote, endorse or advertise any Modified Version, except to acknowledge the contribution(s) of the Copyright Holder(s) and the Author(s) or with their explicit written permission.

5) The Font Software, modified or unmodified, in part or in whole, must be distributed entirely under this license, and must not be distributed under any other license. The requirement for fonts to remain under this license does not apply to any document created using the Font Software.

TERMINATION
This license becomes null and void if any of the above conditions are not met.

DISCLAIMER
THE FONT SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR IMPLIED, INCLUDING BUT NOT LIMITED TO ANY WARRANTIES OF MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT OF COPYRIGHT, PATENT, TRADEMARK, OR OTHER RIGHT. IN NO EVENT SHALL THE COPYRIGHT HOLDER BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER LIABILITY, INCLUDING ANY GENERAL, SPECIAL, INDIRECT, INCIDENTAL, OR CONSEQUENTIAL DAMAGES, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM, OUT OF THE USE OR INABILITY TO USE THE FONT SOFTWARE OR FROM OTHER DEALINGS IN THE FONT SOFTWARE.

三、IPA Font License Agreement v1.0 全文

IPA Font License Agreement v1.0

The Licensor provides the Licensed Program (as defined in Article 1 below) under the terms of this license agreement ("Agreement"). Any use, reproduction or distribution of the Licensed Program, or any exercise of rights under this Agreement by a Recipient (as defined in Article 1 below) constitutes the Recipient's acceptance of this Agreement.

Article 1 (Definitions)

1. "Digital Font Program" shall mean a computer program containing, or used to render or display fonts.

2. "Licensed Program" shall mean a Digital Font Program licensed by the Licensor under this Agreement.

3. "Derived Program" shall mean a Digital Font Program created as a result of a modification, addition, deletion, replacement or any other adaptation to or of a part or all of the Licensed Program, and includes a case where a Digital Font Program newly created by retrieving font information from a part or all of the Licensed Program or Embedded Fonts, from a Digital Document File with or without modification of the retrieved font information.

4. "Digital Content" shall mean products provided to end users in the form of digital data, including video content, motion and/or still pictures, TV programs or other broadcasting content and products consisting of character text, pictures, photographic images, graphic symbols and/or the like.

5. "Digital Document File" shall mean a PDF file or other Digital Content created by various software programs in which a part or all of the Licensed Program becomes embedded or contained in the file for the display of the font ("Embedded Fonts"). Embedded Fonts are used only in the display of characters in the particular Digital Document File within which they are embedded, and shall be distinguished from those in any Digital Font Program, which may be used for display of characters outside that particular Digital Document File.

6. "Computer" shall include a server in this Agreement.

7. "Reproduction and Other Exploitation" shall mean reproduction, transfer, distribution, lease, public transmission, presentation, exhibition, adaptation and any other exploitation.

8. "Recipient" shall mean anyone who receives the Licensed Program under this Agreement, including one that receives the Licensed Program from a Recipient.

Article 2 (Grant of License)

The Licensor grants to the Recipient a license to use the Licensed Program in any and all countries in accordance with each of the provisions set forth in this Agreement. However, any and all rights underlying in the Licensed Program shall be held by the Licensor. In no sense is this Agreement intended to transfer any right relating to the Licensed Program held by the Licensor except as specifically set forth herein or any right relating to any trademark, trade name, or service mark to the Recipient.

1. The Recipient may install the Licensed Program on any number of Computers and use the same in accordance with the provisions set forth in this Agreement.

2. The Recipient may use the Licensed Program, with or without modification in printed materials or in Digital Content as an expression of character texts or the like.

3. The Recipient may conduct Reproduction and Other Exploitation of the printed materials and Digital Content created in accordance with the preceding Paragraph, for commercial or non-commercial purposes and in any form of media including but not limited to broadcasting, communication and various recording media.

4. If any Recipient extracts Embedded Fonts from a Digital Document File to create a Derived Program, such Derived Program shall be subject to the terms of this agreement.

5. If any Recipient performs Reproduction or Other Exploitation of a Digital Document File in which Embedded Fonts of the Licensed Program are used only for rendering the Digital Content within such Digital Document File then such Recipient shall have no further obligations under this Agreement in relation to such actions.

6. The Recipient may reproduce the Licensed Program as is without modification and transfer such copies, publicly transmit or otherwise redistribute the Licensed Program to a third party for commercial or non-commercial purposes ("Redistribute"), in accordance with the provisions set forth in Article 3 Paragraph 2.

7. The Recipient may create, use, reproduce and/or Redistribute a Derived Program under the terms stated above for the Licensed Program: provided, that the Recipient shall follow the provisions set forth in Article 3 Paragraph 1 when Redistributing the Derived Program.

Article 3 (Restriction)

The license granted in the preceding Article shall be subject to the following restrictions:

1. If a Derived Program is Redistributed pursuant to Paragraph 4 and 6 of the preceding Article, the following conditions must be met:

(1) The following must be also Redistributed together with the Derived Program, or be made available online or by means of mailing mechanisms in exchange for a cost which does not exceed the total costs of postage, storage medium and handling fees:

(a) a copy of the Derived Program; and

(b) any additional file created by the font developing program in the course of creating the Derived Program that can be used for further modification of the Derived Program, if any.

(2) It is required to also Redistribute means to enable recipients of the Derived Program to replace the Derived Program with the Licensed Program first released under this License (the "Original Program"). Such means may be to provide a difference file from the Original Program, or instructions setting out a method to replace the Derived Program with the Original Program.

(3) The Recipient must license the Derived Program under the terms and conditions of this Agreement.

(4) No one may use or include the name of the Licensed Program as a program name, font name or file name of the Derived Program.

(5) Any material to be made available online or by means of mailing a medium to satisfy the requirements of this paragraph may be provided, verbatim, by any party wishing to do so.

2. If the Recipient Redistributes the Licensed Program pursuant to Paragraph 5 of the preceding Article, the Recipient shall meet all of the following conditions:

(1) The Recipient may not change the name of the Licensed Program.

(2) The Recipient may not alter or otherwise modify the Licensed Program.

(3) The Recipient must attach a copy of this Agreement to the Licensed Program.

3. THIS LICENSED PROGRAM IS PROVIDED BY THE LICENSOR "AS IS" AND ANY EXPRESSED OR IMPLIED WARRANTY AS TO THE LICENSED PROGRAM OR ANY DERIVED PROGRAM, INCLUDING, BUT NOT LIMITED TO, WARRANTIES OF TITLE, NON-INFRINGEMENT, MERCHANTABILITY, OR FITNESS FOR A PARTICULAR PURPOSE, ARE DISCLAIMED. IN NO EVENT SHALL THE LICENSOR BE LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXTENDED, EXEMPLARY, OR CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO; PROCUREMENT OF SUBSTITUTED GOODS OR SERVICE; DAMAGES ARISING FROM SYSTEM FAILURE; LOSS OR CORRUPTION OF EXISTING DATA OR PROGRAM; LOST PROFITS), HOWEVER CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE INSTALLATION, USE, THE REPRODUCTION OR OTHER EXPLOITATION OF THE LICENSED PROGRAM OR ANY DERIVED PROGRAM OR THE EXERCISE OF ANY RIGHTS GRANTED HEREUNDER, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGES.

4. The Licensor is under no obligation to respond to any technical questions or inquiries, or provide any other user support in connection with the installation, use or the Reproduction and Other Exploitation of the Licensed Program or Derived Programs thereof.

Article 4 (Termination of Agreement)

1. The term of this Agreement shall begin from the time of receipt of the Licensed Program by the Recipient and shall continue as long as the Recipient retains any such Licensed Program in any way.

2. Notwithstanding the provision set forth in the preceding Paragraph, in the event of the breach of any of the provisions set forth in this Agreement by the Recipient, this Agreement shall automatically terminate without any notice. In the case of such termination, the Recipient may not use or conduct Reproduction and Other Exploitation of the Licensed Program or a Derived Program: provided that such termination shall not affect any rights of any other Recipient receiving the Licensed Program or the Derived Program from such Recipient who breached this Agreement.

Article 5 (Governing Law)

1. IPA may publish revised and/or new versions of this License. In such an event, the Recipient may select either this Agreement or any subsequent version of the Agreement in using, conducting the Reproduction and Other Exploitation of, or Redistributing the Licensed Program or a Derived Program. Other matters not specified above shall be subject to the Copyright Law of Japan and other related laws and regulations of Japan.

2. This Agreement shall be construed under the laws of Japan.

四、说明

以上字体仅用于在桌面组件中渲染您录入的文字。若您是相关字体的权利人并认为本应用的使用方式不妥，请通过下方邮箱联系我们，我们将及时处理。

联系邮箱：$EMAIL
    """.trimIndent()

    /** 协议/政策/许可全文的展示标题 */
    fun titleOf(key: String): String = when (key) {
        "user" -> "《用户协议》"
        "privacy" -> "《隐私政策》"
        "license" -> "《字体许可》"
        else -> ""
    }

    /** 协议/政策/许可全文正文 */
    fun bodyOf(key: String): String = when (key) {
        "user" -> USER_AGREEMENT
        "privacy" -> PRIVACY_POLICY
        "license" -> OPEN_SOURCE_LICENSES
        else -> ""
    }
}
