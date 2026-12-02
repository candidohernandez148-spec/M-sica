pluginManagement { repositories { google(); mavenCentral(); gradlePluginPortal() } }
dependencyResolutionManagement { repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS); repositories { google(); mavenCentral() } }
rootProject.name = "Musica"
include(
    ":app",
    ":core:audio",
    ":core:library",
    ":feature:design",
    ":feature:components",
    ":feature:settings",
    ":feature:playlists",
    ":feature:player",
    ":feature:library",
    ":feature:home",
    ":feature:search",
    ":feature:folders",
    ":feature:cast",
    ":feature:audiobooks",
    ":feature:wear"
)
