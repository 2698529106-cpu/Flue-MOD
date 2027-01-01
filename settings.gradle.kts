pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        // Maven Central 在这台机器上连接会被重置；阿里云镜像是同一份构件。
        maven("https://maven.aliyun.com/repository/public")
        exclusiveContent {
            forRepository { maven("https://jitpack.io") }
            filter { includeModule("com.github.Dimezis", "BlurView") }
        }
    }
}

rootProject.name = "WatchLauncher"
include(":app")
