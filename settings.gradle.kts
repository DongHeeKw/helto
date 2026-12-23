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
        exclusiveContent {
            forRepository {
                ivy {
                    url = uri("https://storage.googleapis.com/download.tensorflow.org/models/tflite/task_library/object_detection/android/")
                    patternLayout { artifact("lite-model_[artifact]_[revision].[ext]") }
                    metadataSources { artifact() }
                }
            }
            filter { includeModule("tensorflow.models", "efficientdet_lite0_detection_metadata") }
        }
        google()
        mavenCentral()
    }
}

rootProject.name = "helto"
include(":core", ":app:android")
