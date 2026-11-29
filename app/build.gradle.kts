plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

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
        versionCode = 3
        versionName = "1.2.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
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
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
        // BuildConfig.DEBUG 用于把 DevProToggle 圈进 debug 构建（release 无偿失去该开关）
        buildConfig = true
    }
    testOptions {
        // WidgetStyle 默认值与 PRESETS 使用 android.graphics.Color.parseColor，
        // 本地单元测试的 mockable android.jar 需要返回默认值而不是抛 "not mocked"
        unitTests.isReturnDefaultValues = true
        // Robolectric 渲染预览图时要能读到 res/ 下的 drawable 与 assets/ 下的字体
        unitTests.isIncludeAndroidResources = true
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
    if (project.hasProperty("ciSkipPixelBaselines")) {
        listOf(
            "*WidgetRenderBaselineTest*",
            "*MainUiBaselineTest*",
            "*PrivacyDialogUiBaselineTest*",
        ).forEach { filter.excludeTestsMatching(it) }
    }
}
