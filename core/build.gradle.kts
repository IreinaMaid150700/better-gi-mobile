import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins { alias(libs.plugins.kotlin.jvm) }

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin { compilerOptions { jvmTarget.set(JvmTarget.JVM_17) } }

dependencies {
    // OpenCV desktop chỉ để biên dịch và chạy test; trên Android, lớp org.opencv đến từ AAR của app.
    compileOnly(libs.opencv.desktop)
    testImplementation(libs.opencv.desktop)
    testImplementation(libs.junit)
    testImplementation(libs.truth)
}

// Công cụ hiệu chỉnh chạy từ test classpath (cần OpenCV desktop và corpus). Đường dẫn tính từ gốc repo.
val testRuntime = sourceSets["test"].runtimeClasspath
tasks.register<JavaExec>("calibrationReport") {
    classpath = testRuntime; mainClass.set("io.github.ireinamaid150700.skiptale.core.tools.CalibrationReportKt")
    workingDir = rootDir
}
tasks.register<JavaExec>("cropTemplate") {
    classpath = testRuntime; mainClass.set("io.github.ireinamaid150700.skiptale.core.tools.CropTemplateKt")
    workingDir = rootDir
    argumentProviders.add(CommandLineArgumentProvider {
        listOf("sample", "rect", "out").map { providers.gradleProperty(it).get() }
    })
}
