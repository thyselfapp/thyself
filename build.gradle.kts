import com.android.build.api.artifact.SingleArtifact
import com.android.build.api.variant.ApplicationAndroidComponentsExtension
import javax.xml.parsers.DocumentBuilderFactory

plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.kotlin.multiplatform.library) apply false
    alias(libs.plugins.kotlin.multiplatform) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.compose.multiplatform) apply false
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
// never covered by one (docs/review-policy.md).
val allowedPermissions =
    setOf(
        // Declared by androidx.core for the app's own use: signature level, so no other app can hold it.
        "io.github.thyselfapp.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION",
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
 * Fails if the merged manifest asks for a permission not in [allowed], or if it or its data extraction rules
 * let Android copy the app's data off the device.
 */
abstract class CheckMergedManifest : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val manifest: RegularFileProperty

    @get:Input
    abstract val allowed: SetProperty<String>

    /** The variant's resource directories, so a build type or flavour can't replace the rules unseen. */
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val resources: ConfigurableFileCollection

    @get:Input
    abstract val domains: SetProperty<String>

    private fun parse(file: File): org.w3c.dom.Element {
        val factory = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
        return factory.newDocumentBuilder().parse(file).documentElement
    }

    private fun children(element: org.w3c.dom.Element): List<org.w3c.dom.Element> =
        (0 until element.childNodes.length).mapNotNull { element.childNodes.item(it) as? org.w3c.dom.Element }

    /** What's wrong with the rules called [reference] in the manifest, in every file that defines them. */
    private fun ruleProblems(reference: String): List<String> {
        val name = reference.removePrefix("@xml/")
        val files =
            resources.files.flatMap { res ->
                res
                    .listFiles { dir -> dir.name == "xml" || dir.name.startsWith("xml-") }
                    .orEmpty()
                    .map { it.resolve("$name.xml") }
                    .filter { it.isFile }
            }
        if (files.isEmpty()) {
            return listOf(
                "android:dataExtractionRules is \"$reference\", which isn't in the app's resources",
            )
        }
        return files.flatMap { file ->
            val sections = children(parse(file))
            val missing =
                (listOf("cloud-backup", "device-transfer") - sections.map { it.tagName }.toSet())
                    .map { "<$it> is missing, so everything is copied" }
            val open =
                sections.flatMap { section ->
                    val rules = children(section)
                    val excluded =
                        rules
                            .filter { it.tagName == "exclude" && !it.hasAttribute("path") }
                            .map { it.getAttribute("domain") }
                            .toSet()
                    (domains.get() - excluded).sorted().map { "<${section.tagName}> doesn't exclude all of \"$it\"" } +
                        rules.filter { it.tagName == "include" }.map { "<${section.tagName}> has an <include>" }
                }
            (missing + open).map { "$it (${file.path})" }
        }
    }

    @TaskAction
    fun check() {
        val android = "http://schemas.android.com/apk/res/android"
        val root = parse(manifest.get().asFile)
        val problems = mutableListOf<String>()

        // uses-permission, uses-permission-sdk-23 and any later variant of it.
        val elements = root.getElementsByTagName("*")
        for (i in 0 until elements.length) {
            val element = elements.item(i) as org.w3c.dom.Element
            if (!element.tagName.startsWith("uses-permission")) continue
            val name = element.getAttributeNS(android, "name")
            if (name !in allowed.get()) problems += "permission not on the allowlist: $name (<${element.tagName}>)"
        }

        val application =
            root.getElementsByTagName("application").item(0) as? org.w3c.dom.Element
                ?: throw GradleException("No <application> in ${manifest.get().asFile}")
        for (attribute in listOf("allowBackup", "fullBackupContent")) {
            val value = application.getAttributeNS(android, attribute)
            if (value != "false") problems += "android:$attribute must be \"false\", but is \"$value\""
        }
        val rules = application.getAttributeNS(android, "dataExtractionRules")
        problems += if (rules.isEmpty()) listOf("android:dataExtractionRules is missing") else ruleProblems(rules)

        if (problems.isNotEmpty()) {
            throw GradleException(
                "The merged manifest breaks the app's privacy rules:\n" +
                    problems.joinToString("\n") { "  $it" } +
                    "\nSee ${manifest.get().asFile}",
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
        extensions.configure<ApplicationAndroidComponentsExtension> {
            onVariants { variant ->
                val variantName = variant.name.replaceFirstChar { it.uppercase() }
                val checkManifest =
                    tasks.register<CheckMergedManifest>("check${variantName}MergedManifest") {
                        manifest.set(variant.artifacts.get(SingleArtifact.MERGED_MANIFEST))
                        allowed.set(allowedPermissions)
                        variant.sources.res?.let { resources.from(it.all) }
                        domains.set(backupDomains)
                    }
                checkMergedManifest.configure { dependsOn(checkManifest) }
                // And before packaging, so assembleRelease or bundleRelease alone can't skip it.
                val packaging = setOf("package$variantName", "package${variantName}Bundle")
                tasks.matching { it.name in packaging }.configureEach { dependsOn(checkManifest) }
            }
        }
        tasks.matching { it.name == "check" }.configureEach { dependsOn(checkMergedManifest) }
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
