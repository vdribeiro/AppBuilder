plugins {
    `kotlin-dsl`
}

group = "com.app.builder.buildlogic"

dependencies {
    compileOnly(libs.kotlin.gradle.plugin)
    compileOnly(libs.android.gradle.api)
}
