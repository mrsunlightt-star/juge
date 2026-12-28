plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

import org.gradle.api.file.RelativePath
import java.util.Properties

val keystoreProperties = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.exists()) load(f.inputStream())
}

android {
    namespace = "com.juge.app"
    compileSdk = 37

    signingConfigs {
        create("release") {
            // 显式开 v3 / v4 签名方案（默认只出 v2）。
            //
            // 为什么值得管：v1 对 minSdk 24 已经没用（Android 7+ 全支持 v2），
            // 但 **v3 是密钥轮换通道** —— 没有它，将来密钥泄露或丢失时无法让新旧密钥
            // 并存过渡，只能让所有用户卸载重装，而重装会丢掉本地全部金句
            // （数据在应用私有目录，卸载即删）。
            // v4 配合 Play 的增量安装，顺带开启。
            enableV1Signing = false
            enableV2Signing = true
            enableV3Signing = true
            enableV4Signing = true
            // keystore.properties 被 .gitignore 挡在仓库外，干净 clone / CI 上没有它。
            // 早先无条件 rootProject.file(null) 会在**配置阶段**直接抛异常，
            // 连 lint / 单测都跑不起来。这里只在四项齐全时填签名配置：
            // 缺配置时 release 构建会明确报「未签名」，但 debug 构建不受影响。
            val required = listOf("keyAlias", "keyPassword", "storeFile", "storePassword")
            if (required.all { keystoreProperties.getProperty(it) != null }) {
                keyAlias = keystoreProperties.getProperty("keyAlias")
                keyPassword = keystoreProperties.getProperty("keyPassword")
                storeFile = rootProject.file(keystoreProperties.getProperty("storeFile"))
                storePassword = keystoreProperties.getProperty("storePassword")
            }
        }
    }

    defaultConfig {
        applicationId = "com.juge.app"
        minSdk = 24
        // targetSdk 跟 compileSdk 走：Google Play 对 targetSdk 有下限要求，
        // 停在被淘汰的 35 上会在提交审核时被拒；行为差异集中在对组件的边到边
        // （edge-to-edge）强制与前台服务类型声明，本应用都没有依赖旧行为。
        targetSdk = 37
        // versionCode 必须单调递增：商店据此判断「这是新包」，同号会被判成重复上传；
        // 已经装了旧版的用户也必须能覆盖升级，所以不能沿用旧号。
        // 1.0.0 是首个上架版（App 内支付时期）；
        // 1.1.0 是「只走手机网站支付」那一版；
        // 1.2.0（2026-11-29）是「一台设备授权」这一版 —— 老凭证会失效一次，
        // 用户重走一次支付宝找回即可，故仍可平滑升级。
        // 1.3.0 是风格扩充版（36 → 54 款风格、9 → 12 款字体，新增多选与数值触感），
        // 并带上 2026-12-06 上线前审查的修复（隐私政策修订、回跳防重放等）。
        // 1.4.0（2026-12-11）是「纸墨靛」UI 改版：主界面去顶栏/信息行、保存条按需出现、
        // 我的页扁平分组 + 会员卡、文库分类轨道下沉、输入框光标跟随，并带上
        // 2026-12-11 上线前审查的修复（系统栏 inset、支付失败态、退款撤回等）。
        // 版本号必须在每次发版前递增：商店按 versionCode 判断新包，官网的
        // 「风格 / 形状 / 字体」数量文案也要与这一版安装包同步。
        // 2026-12-26：教程与常见问题测试包。手机已装 versionCode 6，顺延到 7 以支持覆盖安装。
        // 2026-12-28：风格收口版（便签去底部图标、奶油闹钟去多余装饰、福字恢复到黑色、
        // 下架小黑、暗夜精灵转免费并前置、分类改名可爱活泼）。顺延到 8 以支持覆盖安装。
        versionCode = 8
        versionName = "1.4.1"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // 深链 scheme 由构建类型决定：正式包用 `juge`，设计实验包用 `jugelab`。
        // 两个版本可以同时装在一台手机上，但回跳不能落到对方的 App 上。
        manifestPlaceholders["deepLinkScheme"] = "juge"
        buildConfigField("String", "DEEP_LINK_SCHEME", "\"juge\"")
        // 设计实验包关掉「付款后自动唤起 App」：官网结果页回跳的是正式包的
        // `juge://activate`，实验包抢不到也不该抢。改为展示激活码手动兑换。
        buildConfigField("boolean", "DESIGN_LAB", "false")
        // 桌面快捷方式里的 targetPackage。资源 XML 不认 manifestPlaceholders，
        // 只能走 resValue；实验包在下面覆盖成 .lab 包名。
        resValue("string", "shortcut_target_package", "com.juge.app")
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = signingConfigs.getByName("release")
        }

        /**
         * 设计实验包（juge Design Lab）：与正式包同机共存，互不干扰。
         *
         * 继承 debug 的一切（可调试、不混淆、开发开关可用），再加一个 `.lab` 包名后缀。
         * 包名不同意味着：应用私有目录、SQLite、SharedPreferences、桌面组件
         * （RemoteViews 按包名找布局）、系统备份全都天然隔离，不需要额外改存储层。
         *
         * 刻意用 **buildType 而不是 productFlavor**：flavor 会把任务名改成
         * `assembleProductionDebug` 之类，`assembleDebug` / `testDebugUnitTest` /
         * `lintDebug` 与 `juge-website/release.sh` 的产物路径都会失效。
         * buildType 只是多出 `assembleDesignLab` 这一条独立任务，正式链路零改动。
         */
        create("designLab") {
            initWith(getByName("debug"))
            applicationIdSuffix = ".lab"
            versionNameSuffix = "-lab"
            manifestPlaceholders["deepLinkScheme"] = "jugelab"
            buildConfigField("String", "DEEP_LINK_SCHEME", "\"jugelab\"")
            buildConfigField("boolean", "DESIGN_LAB", "true")
            resValue("string", "shortcut_target_package", "com.juge.app.lab")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
        // BuildConfig.DEBUG 用于把 DevProToggle 圈进 debug 构建（release 无偿失去该开关）
        buildConfig = true
        // designLab 用 resValue 覆盖快捷方式的 targetPackage（资源 XML 不认 manifestPlaceholders）
        resValues = true
    }
    testOptions {
        // WidgetStyle 默认值与 PRESETS 使用 android.graphics.Color.parseColor，
        // 本地单元测试的 mockable android.jar 需要返回默认值而不是抛 "not mocked"
        unitTests.isReturnDefaultValues = true
        // Robolectric 渲染预览图时要能读到 res/ 下的 drawable 与 assets/ 下的字体
        unitTests.isIncludeAndroidResources = true
    }
}

// ===== Robolectric 运行时 jar（android-all-instrumented）=====
//
// Robolectric 不自带 Android 框架：每个 SDK 等级对应一个 android-all-instrumented jar
// （约 100~200MB），默认由它在第一次用到该 SDK 时自己从 Maven Central 单线程下载到本地
// Maven 仓库，没有重试也没有超时。CI 的 runner 连 Maven Central 不稳，测试任务就卡死/
// 失败在这一步，而其他依赖（同样来自 Maven Central）从来没出过事——因为 Gradle 的
// 依赖解析有重试、有校验，还能被 setup-gradle 的缓存命中。
//
// 所以把这些 jar 声明成普通依赖，让 Gradle 来下载和缓存；seedRobolectricRuntime 再把它们
// 摆成 Maven 仓库的目录布局，测试任务通过 maven.repo.local 指过去——Robolectric 发现
// jar 已在本地仓库里就直接用，不再联网。
//
// 只列测试实际用到的 SDK（各测试类 @Config(sdk = [...]) 的取值）。以后新增 SDK 等级时
// 在这里补一行：坐标看当前 Robolectric 版本的 DefaultSdkProvider，或直接看
// ~/.m2/repository/org/robolectric/android-all-instrumented/ 下它自己下载出来的目录名。
// 漏补不会坏，只是那个 SDK 退回 Robolectric 联网下载。
val robolectricRuntimeSdks = listOf(
    "15-robolectric-13954326-i7", // API 35
    "8.1.0-robolectric-4611349-i7", // API 27
)

// 这些 jar 由 Robolectric 自己的类加载器加载，不能进任何测试 classpath，所以单独建 configuration。
// **每个 SDK 一个**：同一个 configuration 里同 group:name 的两个版本会被 Gradle 的冲突解析
// 合并成一个（"15-…" 排在 "8.1.0-…" 之后、被视为更高版本），API 27 的 jar 就被悄悄丢掉了。
val robolectricRuntime = robolectricRuntimeSdks.associateWith { sdkVersion ->
    configurations.create("robolectricRuntime_${sdkVersion.substringBefore("-robolectric")}") {
        description = "Robolectric 的 android-all-instrumented 运行时 jar，仅供 seedRobolectricRuntime 摆盘"
        isCanBeConsumed = false
        isTransitive = false
        defaultDependencies { add(project.dependencies.create("org.robolectric:android-all-instrumented:$sdkVersion")) }
    }
}

val robolectricM2Repo = layout.buildDirectory.dir("robolectric-m2")

val seedRobolectricRuntime by tasks.registering(Sync::class) {
    description = "把 android-all-instrumented jar 摆成 Maven 仓库布局，供 Robolectric 不联网读取"
    from(robolectricRuntime.values)
    into(robolectricM2Repo)
    eachFile {
        // android-all-instrumented-<version>.jar → org/robolectric/android-all-instrumented/<version>/
        val version = name.removePrefix("android-all-instrumented-").removeSuffix(".jar")
        relativePath = RelativePath(true, "org", "robolectric", "android-all-instrumented", version, name)
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    // collectAsStateWithLifecycle：界面不在前台时停止收集，避免后台线程把
    // 状态推给已经不可见的界面
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.exifinterface)
    implementation(libs.coil.compose)
    implementation(libs.haze)
    implementation(libs.haze.materials)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.timber)
    implementation(libs.alipay.sdk)
    testImplementation(libs.junit)
    // WidgetStyle 的 JSON 序列化在单元测试中依赖 org.json；Android 运行时自带，测试运行时需要显式引入
    testImplementation("org.json:json:20240303")
    // 在 JVM 上以真实图形栈渲染组件预览图（无需连接真机/模拟器）
    testImplementation(libs.robolectric)
    // 在 JVM 上跑 Compose：UI 基线（截图 + 语义树）用，无需真机/模拟器
    testImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}

// CI 上跳过「像素 / UI 指纹基线」这几个类：它们用 Robolectric NATIVE 的真实 Skia
// 栅格化出图并逐像素比对，macOS 与 Linux 的抗锯齿实现有细微差异，
// 换台机器就会假红。这类基线保留在本地手动跑；CI 仍跑其余全部单测。
// 用法：./gradlew :app:testDebugUnitTest -PciSkipPixelBaselines
tasks.withType<org.gradle.api.tasks.testing.Test>().configureEach {
    // Robolectric 直接读 seedRobolectricRuntime 摆好的本地仓库，不再自己联网下载
    systemProperty("maven.repo.local", robolectricM2Repo.get().asFile.absolutePath)
    inputs.files(seedRobolectricRuntime).withPropertyName("robolectricRuntimeM2")
    if (project.hasProperty("ciSkipPixelBaselines")) {
        listOf(
            "*WidgetRenderBaselineTest*",
            "*MainUiBaselineTest*",
            "*PrivacyDialogUiBaselineTest*",
        ).forEach { filter.excludeTestsMatching(it) }
    }
}
