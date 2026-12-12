import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

// 릴리스 서명: android/keystore.properties 가 있으면 그것으로 서명한다(없으면 서명 안 된 릴리스).
val keystoreProps = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
val hasReleaseKey = keystoreProps.getProperty("storeFile")?.isNotBlank() == true

// 개인용 빌드: -PbundleEnv=<.env 경로> 를 주면 허용된 키만 골라 APK 의 assets/bundled.env 로 넣는다.
// 앱은 처음 켤 때 한 번 기기 설정(비밀 값은 Keystore 암호화)으로 옮긴다. 주지 않으면 아무것도 넣지 않는다.
// 이런 APK 는 개인 정보·봇 토큰이 들어 있으므로 본인 기기에만 설치하고 배포·커밋하지 않는다.
val bundledEnvDir = layout.buildDirectory.dir("generated/bundledEnv").get().asFile
run {
    val allowed = Regex("^(PROFILE_[A-Z_]+|INTEREST_KEYWORDS|KEYWORDS|TELEGRAM_BOT_TOKEN|TELEGRAM_CHAT_IDS?|EVENTUS_(EMAIL|PASSWORD)|ONOFFMIX_(EMAIL|ID|PASSWORD)|AUTO_REGISTER|ALREADY_REGISTERED)=")
    val out = File(bundledEnvDir, "bundled.env")
    val src = (findProperty("bundleEnv") as String?)?.let { rootProject.file(it) }
    if (src != null && src.exists()) {
        val lines = src.readLines().map { it.trim().removePrefix("export ").trim() }.filter { allowed.containsMatchIn(it) }
        val extra = (findProperty("bundleExtra") as String?)?.split(';')?.map { it.trim() }?.filter { allowed.containsMatchIn(it) }.orEmpty()
        out.parentFile.mkdirs()
        out.writeText((lines + extra).joinToString("\n") + "\n")
    } else {
        out.delete()
    }
}

android {
    namespace = "com.glorygem.educollector"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.glorygem.educollector"
        minSdk = 26
        targetSdk = 36
        // 출시할 때마다 versionCode 를 1씩 올린다(Play 스토어는 같은 코드를 다시 받지 않음).
        versionCode = 1
        versionName = "1.0.0"

    }

    signingConfigs {
        if (hasReleaseKey) {
            create("release") {
                storeFile = rootProject.file(keystoreProps.getProperty("storeFile"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            if (hasReleaseKey) signingConfig = signingConfigs.getByName("release")
        }
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    sourceSets["main"].assets.srcDir(bundledEnvDir)

    buildFeatures {
        compose = true
        buildConfig = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.activity.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    debugImplementation(libs.androidx.compose.ui.tooling)

    // 백그라운드 주기 수집·아침 요약
    implementation(libs.androidx.work.runtime.ktx)

    testImplementation(libs.junit)
    testImplementation(libs.org.json)
}
