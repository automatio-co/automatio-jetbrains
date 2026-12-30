import org.jetbrains.intellij.platform.gradle.TestFrameworkType

plugins {
    java
    id("org.jetbrains.intellij.platform")
}

java { toolchain { languageVersion = JavaLanguageVersion.of(21) } }

dependencies {
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.opentest4j:opentest4j:1.3.0")
    intellijPlatform {
        intellijIdeaCommunity("2024.3.6")
        testFramework(TestFrameworkType.Platform)
    }
}

intellijPlatform {
    buildSearchableOptions = false
    pluginConfiguration {
        ideaVersion {
            sinceBuild = "243"
            untilBuild = provider { null }
        }
    }
    pluginVerification { ides { recommended() } }
}

tasks.runIde {
    // For the pictures that GitHub Actions takes: no questions at the first start, and a stand-in for the API.
    if (System.getenv("CI") != null) {
        systemProperties(
            "automatio.api.url" to "http://127.0.0.1:8765",
            "idea.trust.all.projects" to "true",
            "idea.initially.ask.config" to "never",
            "jb.consents.confirmation.enabled" to "false",
            "jb.privacy.policy.text" to "<!--999.999-->",
            "ide.browser.jcef.enabled" to "false",
            "ide.show.tips.on.startup.default.value" to "false",
        )
    }
}
