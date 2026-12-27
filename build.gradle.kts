import com.android.build.api.artifact.SingleArtifact
import com.android.build.api.variant.ApplicationAndroidComponentsExtension
import java.io.ByteArrayOutputStream
import javax.inject.Inject
import javax.xml.parsers.DocumentBuilderFactory

plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.kotlin.multiplatform.library) apply false
    alias(libs.plugins.kotlin.multiplatform) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.compose.multiplatform) apply false
    alias(libs.plugins.sqldelight) apply false
    alias(libs.plugins.detekt) apply false
    alias(libs.plugins.spotless)
}

val ktlintVersion = libs.versions.ktlint.get()

// Spotless doesn't pass .editorconfig through to ktlint, so the settings are given here too.
// Keep in sync with .editorconfig, which editors and the ktlint CLI read.
val ktlintSettings =
    mapOf(
        // Matches kotlin.code.style=official in gradle.properties.
        "ktlint_code_style" to "intellij_idea",
        "max_line_length" to "120",
        // Composables are named like types.
        "ktlint_function_naming_ignore_when_annotated_with" to "Composable",
        // Off: it splits short catalog lookups like libs.versions.android.minSdk.get().toInt()
        // over five lines.
        "ktlint_standard_chain-method-continuation" to "disabled",
    )

// Dependencies F-Droid treats as non-free, as regexes matched against "group:module:version".
// Our own list of the main offenders. F-Droid's scanner checks its full list when it builds.
val nonFreeDependencies =
    listOf(
        """^com\.google\.android\.gms[.:]""", // Play Services
        """^com\.google\.android\.ump[.:]""", // User Messaging Platform (ads consent)
        """^com\.google\.firebase[.:]""",
        """^com\.firebase[.:]""",
        """^com\.google\.android\.play[.:]""", // Play Core, in-app updates and reviews
        """^com\.google\.android\.libraries[.:]""", // Places and other closed SDKs
        """^com\.google\.android\.recaptcha[.:]""",
        """^com\.google\.mlkit[.:]""",
        """^com\.google\.ads[.:]""",
        """^com\.google\.android\.wearable[.:]""",
        """^com\.android\.billingclient[.:]""", // Play Billing
        """^com\.android\.installreferrer[.:]""",
        """^com\.huawei\.hms[.:]""",
        """^com\.crashlytics[.:]""",
        """^io\.fabric[.:]""",
        """^com\.facebook\.android[.:]""",
        """^com\.amazon\.device[.:]""",
        """^com\.onesignal[.:]""",
        """^androidx\.core:core-google-shortcuts(:|$)""",
        """^androidx\.credentials:credentials-play-services""",
        """^androidx\.work:work-gcm(:|$)""",
        """^androidx\.media3:media3-exoplayer-ima(:|$)""",
        """^com\.google\.android\.exoplayer:extension-ima(:|$)""",
    )

/** Fails if any resolved dependency matches a non-free pattern. */
abstract class CheckNonFreeDependencies : DefaultTask() {
    @get:Input
    abstract val modules: SetProperty<String>

    @get:Input
    abstract val patterns: ListProperty<String>

    @TaskAction
    fun check() {
        val regexes = patterns.get().map { Regex(it, RegexOption.IGNORE_CASE) }
        val found = modules.get().filter { dep -> regexes.any { it.containsMatchIn(dep) } }.sorted()
        if (found.isNotEmpty()) {
            throw GradleException(
                "Non-free dependencies, which F-Droid won't build:\n" + found.joinToString("\n") { "  $it" },
            )
        }
    }
}

// The only permissions the APK may ask for. Anything else needs a bolt spec that names it, and INTERNET is
// never covered by one (docs/review-policy.md). Each with the last Android version it may be asked for on, or "" for
// all of them.
val allowedPermissions =
    mapOf(
        // Declared by androidx.core for the app's own use: signature level, so no other app can hold it.
        "io.github.thyselfapp.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION" to "",
        // For the app lock, from androidx.biometric. Android gives both without asking the user. The second is
        // deprecated, and only Android 8 needs it.
        "android.permission.USE_BIOMETRIC" to "",
        "android.permission.USE_FINGERPRINT" to "27",
    )

// Every place Android can back up from. The data extraction rules have to exclude each one, whole, from every
// kind of transfer: a section that's missing, or a domain that isn't excluded, is copied in full.
val backupDomains =
    setOf(
        "root",
        "file",
        "database",
        "sharedpref",
        "external",
        "device_root",
        "device_file",
        "device_database",
        "device_sharedpref",
    )

/**
 * Fails if the merged manifest asks for a permission not in [allowed], or for longer than that says, or lets Android
 * back the app up.
 */
abstract class CheckMergedManifest : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val manifest: RegularFileProperty

    @get:Input
    abstract val allowed: MapProperty<String, String>

    @TaskAction
    fun check() {
        val android = "http://schemas.android.com/apk/res/android"
        val factory = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
        val root = factory.newDocumentBuilder().parse(manifest.get().asFile).documentElement
        val problems = mutableListOf<String>()

        // uses-permission, uses-permission-sdk-23 and any later variant of it.
        val elements = root.getElementsByTagName("*")
        for (i in 0 until elements.length) {
            val element = elements.item(i) as org.w3c.dom.Element
            if (!element.tagName.startsWith("uses-permission")) continue
            val name = element.getAttributeNS(android, "name")
            val until = allowed.get()[name]
            if (until == null) {
                problems += "permission not on the allowlist: $name (<${element.tagName}>)"
                continue
            }
            val asked = element.getAttributeNS(android, "maxSdkVersion")
            if (asked != until) problems += "$name must have maxSdkVersion \"$until\", but has \"$asked\""
        }

        val application =
            root.getElementsByTagName("application").item(0) as? org.w3c.dom.Element
                ?: throw GradleException("No <application> in ${manifest.get().asFile}")
        for (attribute in listOf("allowBackup", "fullBackupContent")) {
            val value = application.getAttributeNS(android, attribute)
            if (value != "false") problems += "android:$attribute must be \"false\", but is \"$value\""
        }
        // What the rules say is checked in the APK, by CheckApkBackupRules.
        if (application.getAttributeNS(android, "dataExtractionRules").isEmpty()) {
            problems += "android:dataExtractionRules is missing"
        }
        if (application.hasAttributeNS(android, "backupAgent")) {
            problems += "android:backupAgent is set: its code could send data the rules exclude"
        }

        if (problems.isNotEmpty()) {
            throw GradleException(
                "The merged manifest breaks the app's privacy rules:\n" +
                    problems.joinToString("\n") { "  $it" } +
                    "\nSee ${manifest.get().asFile}",
            )
        }
    }
}

/**
 * Fails if the data extraction rules in the APK let Android copy any of the app's data off the device. It reads
 * the APK, not the source files, because a library, a build type, a qualified folder (xml-v31) or a resource
 * alias can all replace the rules. Anything it can't read is a failure.
 */
abstract class CheckApkBackupRules
@Inject
constructor(private val exec: ExecOperations) : DefaultTask() {
    @get:InputDirectory
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val apkDirectory: DirectoryProperty

    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val aapt2: RegularFileProperty

    @get:Input
    abstract val domains: SetProperty<String>

    private fun dump(vararg args: String): List<String> {
        val output = ByteArrayOutputStream()
        exec.exec {
            commandLine(aapt2.get().asFile.path, "dump", *args)
            standardOutput = output
        }
        return output.toString(Charsets.UTF_8).lines()
    }

    /** The problems with one rules file, from lines like `E: exclude (line=6)` and `A: domain="root" (Raw: …)`. */
    private fun problems(lines: List<String>): List<String> {
        val elements = lines.filter { it.trimStart().startsWith("E: ") }
        val depths = elements.map { it.indexOf("E: ") }.distinct().sorted()
        if (elements.firstOrNull()?.trim()?.startsWith("E: data-extraction-rules ") != true) {
            return listOf("not a <data-extraction-rules> file")
        }
        val found = mutableListOf<String>()
        val excluded = mutableListOf<Pair<String, MutableSet<String>>>()
        lines.forEachIndexed { index, line ->
            val tag = Regex("""^\s*E: (\S+)""").find(line)?.groupValues?.get(1) ?: return@forEachIndexed
            val depth = line.indexOf("E: ")
            val attributes = lines.drop(index + 1).takeWhile { it.trimStart().startsWith("A: ") }
            when {
                depth == depths.getOrNull(1) -> excluded += tag to mutableSetOf()

                tag == "include" -> found += "<${excluded.last().first}> has an <include>"

                tag == "exclude" && depth == depths.getOrNull(2) && attributes.size == 1 ->
                    Regex("""A: domain="([a-z_]+)"""").find(attributes.single())?.let {
                        excluded.last().second += it.groupValues[1]
                    }
            }
        }
        for (section in listOf("cloud-backup", "device-transfer") - excluded.map { it.first }.toSet()) {
            found += "<$section> is missing, so everything is copied"
        }
        for ((section, names) in excluded) {
            (domains.get() - names).sorted().mapTo(found) { "<$section> doesn't exclude all of \"$it\"" }
        }
        return found
    }

    private fun problems(apk: File): List<String> {
        val id =
            dump("xmltree", "--file", "AndroidManifest.xml", apk.path)
                .firstNotNullOfOrNull { Regex(""":dataExtractionRules\(0x0101063e\)=@(0x[0-9a-f]+)""").find(it) }
                ?.groupValues
                ?.get(1)
                ?: return listOf("android:dataExtractionRules doesn't name a resource")
        // The resource, then one line for each configuration it has a value in.
        val values =
            dump("resources", apk.path)
                .dropWhile { !it.trim().startsWith("resource $id ") }
                .drop(1)
                .takeWhile { it.trim().startsWith("(") }
        if (values.isEmpty()) return listOf("the rules, resource $id, aren't in the APK")
        return values.flatMap { value ->
            val (configuration, path) =
                Regex("""^\((.*?)\) \(file\) (\S+) type=XML$""").find(value.trim())?.destructured
                    ?: return@flatMap listOf("the rules aren't a plain file: ${value.trim()}")
            val where = if (configuration.isEmpty()) "" else " (in the $configuration version)"
            problems(dump("xmltree", "--file", path, apk.path)).map { it + where }
        }
    }

    @TaskAction
    fun check() {
        val apks = apkDirectory.get().asFile.listFiles { file -> file.extension == "apk" }.orEmpty()
        if (apks.isEmpty()) throw GradleException("No APK in ${apkDirectory.get().asFile}")
        val found = apks.flatMap { apk -> problems(apk).map { "$it, in ${apk.name}" } }
        if (found.isNotEmpty()) {
            throw GradleException(
                "The data extraction rules let Android copy the app's data:\n" +
                    found.joinToString("\n") { "  $it" },
            )
        }
    }
}

fun ResolvedComponentResult.allModules(): Set<String> {
    val seen = mutableSetOf<ResolvedComponentResult>()
    val modules = mutableSetOf<String>()

    fun visit(component: ResolvedComponentResult) {
        if (!seen.add(component)) return
        (component.id as? ModuleComponentIdentifier)?.let { modules += "${it.group}:${it.module}:${it.version}" }
        component.dependencies.forEach { dependency ->
            when (dependency) {
                is ResolvedDependencyResult -> visit(dependency.selected)
                is UnresolvedDependencyResult -> modules += dependency.attempted.displayName
            }
        }
    }
    visit(this)
    return modules
}

subprojects {
    val checkNonFree =
        tasks.register<CheckNonFreeDependencies>("checkNonFreeDependencies") {
            group = "verification"
            description = "Fails if a dependency F-Droid treats as non-free is on any classpath."
            patterns.set(nonFreeDependencies)
            // Every resolvable classpath: compile, runtime, annotation processors, KSP, tests.
            configurations
                .matching { it.isCanBeResolved && it.name.endsWith("Classpath") }
                .all {
                    modules.addAll(incoming.resolutionResult.rootComponent.map { it.allModules() })
                }
        }
    // In check, and before any Android build, so assembleDebug alone can't package a non-free module.
    tasks.matching { it.name == "check" || it.name == "preBuild" }.configureEach { dependsOn(checkNonFree) }

    // The manifest that goes in the APK, so a permission a library brings in is caught too.
    plugins.withId("com.android.application") {
        val checkMergedManifest =
            tasks.register("checkMergedManifest") {
                group = "verification"
                description = "Fails if an APK's manifest has a permission that isn't allowed, or turns backup on."
            }
        val checkBackupRules =
            tasks.register("checkBackupRules") {
                group = "verification"
                description = "Fails if an APK's data extraction rules let Android copy the app's data."
            }
        extensions.configure<ApplicationAndroidComponentsExtension> {
            onVariants { variant ->
                val variantName = variant.name.replaceFirstChar { it.uppercase() }
                val checkManifest =
                    tasks.register<CheckMergedManifest>("check${variantName}MergedManifest") {
                        manifest.set(variant.artifacts.get(SingleArtifact.MERGED_MANIFEST))
                        allowed.set(allowedPermissions)
                    }
                checkMergedManifest.configure { dependsOn(checkManifest) }
                val checkRules =
                    tasks.register<CheckApkBackupRules>("check${variantName}BackupRules") {
                        apkDirectory.set(variant.artifacts.get(SingleArtifact.APK))
                        aapt2.set(sdkComponents.aapt2.flatMap { it.executable })
                        domains.set(backupDomains)
                    }
                checkBackupRules.configure { dependsOn(checkRules) }
                // Without check too: the manifest before anything is packaged, the rules once there's an APK.
                val packaging = setOf("package$variantName", "package${variantName}Bundle")
                tasks.matching { it.name in packaging }.configureEach { dependsOn(checkManifest) }
                val finishing = setOf("assemble$variantName", "install$variantName", "package${variantName}Bundle")
                tasks.matching { it.name in finishing }.configureEach { dependsOn(checkRules) }
            }
        }
        tasks.matching { it.name == "check" }.configureEach { dependsOn(checkMergedManifest, checkBackupRules) }
    }

    apply(plugin = "dev.detekt")

    extensions.configure<dev.detekt.gradle.extensions.DetektExtension> {
        buildUponDefaultConfig = true
        // Every source set, including iosMain when the iOS targets are off. Without this,
        // the plain detekt task finds no sources in a multiplatform module.
        source.setFrom(files("src"))
        config.setFrom(rootProject.file("config/detekt/detekt.yml"))
    }

    // The plain detekt task above can't resolve types, so it skips every rule that needs them: 43 of
    // detekt's defaults (UnsafeCallOnNullableType, UnusedVariable and LongParameterList among them) and
    // UnusedImport. check also runs detekt on each module's Android compilations, which can. The plain
    // task still covers every file under src, including iosMain, which has no compilation while the iOS
    // targets are off. Named per module, so a renamed task fails the build instead of dropping out.
    val typeResolvedDetekt =
        mapOf(
            "shared" to listOf("detektMainAndroid", "detektHostTestAndroid"),
            "androidApp" to listOf("detektDebug", "detektDebugUnitTest"),
        )[name] ?: error("No type-resolved detekt tasks listed for :$name in the root build.gradle.kts")
    tasks.matching { it.name == "check" }.configureEach { dependsOn(typeResolvedDetekt) }
}

allprojects {
    apply(plugin = "com.diffplug.spotless")
    extensions.configure<com.diffplug.gradle.spotless.SpotlessExtension> {
        if (this@allprojects != rootProject) {
            kotlin {
                target("src/**/*.kt")
                ktlint(ktlintVersion).editorConfigOverride(ktlintSettings)
            }
        }
        kotlinGradle {
            target("*.gradle.kts")
            ktlint(ktlintVersion).editorConfigOverride(ktlintSettings)
        }
    }
}
