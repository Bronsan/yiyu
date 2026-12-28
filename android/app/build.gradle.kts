// 忆隅 · app 模块
// 纯 Java + Android 框架 API，不依赖 AndroidX / Kotlin，最小依赖、最小安装包
plugins {
    id("com.android.application")
}

android {
    namespace = "com.yiyu.app"
    compileSdk = 36
    buildToolsVersion = "36.0.0"

    defaultConfig {
        applicationId = "com.yiyu.app"
        minSdk = 26          // Android 8.0+（自适应图标 / 现代 WebView）
        targetSdk = 34
        versionCode = 4
        versionName = "0.4.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

/* 网页原型单一来源：构建前把仓库根目录的 yiyu_prototype_v3.html 同步为 assets/www/index.html
   （three.module.js 已放在 assets/www/ 下，离线可用；改完原型重新构建即可） */
val syncWebAssets = tasks.register<Copy>("syncWebAssets") {
    from(rootProject.file("../yiyu_prototype_v3.html")) { rename { "index.html" } }
    into(layout.projectDirectory.dir("src/main/assets/www"))
}
tasks.named("preBuild") { dependsOn(syncWebAssets) }
