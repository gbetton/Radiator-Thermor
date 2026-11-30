plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.spotless)
}

val ktlintVersion = libs.versions.ktlint.get()

spotless {
    // Targets list source folders explicitly: scanning the whole tree would
    // also walk build/ directories that other tasks write to concurrently.
    kotlin {
        target("app/src/**/*.kt")
        ktlint(ktlintVersion)
    }
    kotlinGradle {
        target("*.gradle.kts", "app/*.gradle.kts")
        ktlint(ktlintVersion)
    }
    format("misc") {
        target(
            "*.md",
            "docs/**/*.md",
            ".github/**/*.md",
            ".github/**/*.yml",
            "app/src/**/*.xml",
            "config/**/*.yml",
            "gradle/*.toml",
            ".gitignore",
            ".editorconfig",
        )
        trimTrailingWhitespace()
        endWithNewline()
    }
}
