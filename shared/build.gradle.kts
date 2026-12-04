import java.util.Properties

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kotlin.multiplatform.library)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.ksp)
    alias(libs.plugins.room)
}

/**
 * Writes the Supabase project URL and publishable key from local.properties into a Kotlin file.
 * The publishable key is meant to ship inside apps; it is kept out of git so each developer
 * points at their own project. Without local.properties (CI) both values are empty.
 */
abstract class GenerateSupabaseConfig : DefaultTask() {
    @get:Input abstract val url: Property<String>
    @get:Input abstract val publishableKey: Property<String>
    @get:Input abstract val firebaseApiKey: Property<String>
    @get:Input abstract val firebaseApplicationId: Property<String>
    @get:Input abstract val firebaseProjectId: Property<String>
    @get:Input abstract val firebaseSenderId: Property<String>
    @get:OutputDirectory abstract val outputDir: DirectoryProperty

    @TaskAction
    fun generate() {
        fun quote(value: String) = "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\""
        val file = outputDir.file("app/kod/field/data/SupabaseConfig.kt").get().asFile
        file.parentFile.mkdirs()
        file.writeText(
            """
            |// Generated from local.properties by :shared:generateSupabaseConfig. Do not edit.
            |package app.kod.field.data
            |
            |internal object SupabaseConfig {
            |    const val URL: String = ${quote(url.get())}
            |    const val PUBLISHABLE_KEY: String = ${quote(publishableKey.get())}
            |}
            |
            |/** The Firebase project for push notifications. Without an API key push is off (CI, new clones). */
            |object FirebaseConfig {
            |    const val API_KEY: String = ${quote(firebaseApiKey.get())}
            |    const val APPLICATION_ID: String = ${quote(firebaseApplicationId.get())}
            |    const val PROJECT_ID: String = ${quote(firebaseProjectId.get())}
            |    const val SENDER_ID: String = ${quote(firebaseSenderId.get())}
            |    val enabled: Boolean get() = API_KEY.isNotEmpty() && APPLICATION_ID.isNotEmpty()
            |}
            |""".trimMargin(),
        )
    }
}

val localProperties = providers
    .fileContents(rootProject.layout.projectDirectory.file("local.properties"))
    .asText
    .map { text -> Properties().apply { load(text.reader()) } }

val generateSupabaseConfig = tasks.register<GenerateSupabaseConfig>("generateSupabaseConfig") {
    url.set(localProperties.map { it.getProperty("supabase.url", "").trim() }.orElse(""))
    publishableKey.set(localProperties.map { it.getProperty("supabase.publishableKey", "").trim() }.orElse(""))
    firebaseApiKey.set(localProperties.map { it.getProperty("firebase.apiKey", "").trim() }.orElse(""))
    firebaseApplicationId.set(localProperties.map { it.getProperty("firebase.applicationId", "").trim() }.orElse(""))
    firebaseProjectId.set(localProperties.map { it.getProperty("firebase.projectId", "").trim() }.orElse(""))
    firebaseSenderId.set(localProperties.map { it.getProperty("firebase.senderId", "").trim() }.orElse(""))
    outputDir.set(layout.buildDirectory.dir("generated/supabaseConfig"))
}

kotlin {
    jvmToolchain(17)
    // Room's generated database constructor is an expect object.
    compilerOptions { freeCompilerArgs.add("-Xexpect-actual-classes") }

    android {
        namespace = "app.kod.field.shared"
        compileSdk {
            version = release(37) { minorApiLevel = 2 }
        }
        minSdk = 26
        withHostTest {}
        androidResources { enable = true }
    }

    listOf(iosArm64(), iosSimulatorArm64()).forEach { target ->
        target.binaries.framework {
            baseName = "Shared"
            isStatic = true
        }
    }

    sourceSets {
        all { languageSettings.optIn("kotlin.time.ExperimentalTime") }
        commonMain {
            kotlin.srcDir(generateSupabaseConfig.map { it.outputDir })
            dependencies {
                implementation(libs.compose.runtime)
                implementation(libs.compose.foundation)
                implementation(libs.compose.ui)
                implementation(libs.compose.material3)
                implementation(libs.compose.resources)
                implementation(libs.lifecycle.runtime.compose)
                implementation(libs.lifecycle.viewmodel.compose)
                implementation(project.dependencies.platform(libs.supabase.bom))
                implementation(libs.supabase.auth)
                implementation(libs.multiplatform.settings)
                implementation(libs.supabase.postgrest)
                implementation(libs.supabase.realtime)
                implementation(libs.kotlinx.datetime)
                implementation(libs.navigationevent.compose)
                implementation(libs.supabase.storage)
                implementation(libs.filekit.dialogs.compose)
                implementation(libs.coil.compose)
                implementation(libs.coil.network.ktor3)
                implementation(libs.room.runtime)
                implementation(libs.sqlite.bundled)
            }
        }
        androidMain.dependencies {
            implementation(libs.ktor.client.okhttp)
            implementation(libs.androidx.core)
            implementation(libs.androidx.activity.compose)
            implementation(libs.maplibre)
            implementation(project.dependencies.platform(libs.firebase.bom))
            implementation(libs.firebase.messaging)
        }
        iosMain.dependencies {
            implementation(libs.ktor.client.darwin)
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
        }
    }
}

// The local database's schema, kept in git so later versions can write migrations against it.
room {
    schemaDirectory("$projectDir/schemas")
}

dependencies {
    add("kspAndroid", libs.room.compiler)
    add("kspIosArm64", libs.room.compiler)
    add("kspIosSimulatorArm64", libs.room.compiler)
}

compose.resources {
    packageOfResClass = "app.kod.field.resources"
    generateResClass = always
}
