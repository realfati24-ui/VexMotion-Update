pluginManagement {
    repositories { google(); mavenCentral(); gradlePluginPortal() }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories { google(); mavenCentral() }
}
rootProject.name = "vexmotion"
include(
    ":app", ":core", ":project", ":media", ":animation", ":audio",
    ":effects", ":renderer", ":timeline", ":export", ":editor", ":ui-components", ":vector", ":text"
)
