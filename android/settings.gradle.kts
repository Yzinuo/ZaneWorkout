pluginManagement { repositories { google(); mavenCentral(); gradlePluginPortal() } }
dependencyResolutionManagement { repositories { google(); mavenCentral() } }
rootProject.name = "ZaneWorkOut"
include(":app",":core-designsystem",":core-database",":core-anatomy3d",":feature-atlas",":feature-workout",":feature-coach",":feature-settings")