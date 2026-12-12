// Plugins are declared per module with explicit versions. Declaring com.android.library
// in the root as well as com.android.application makes Gradle resolve AGP twice under
// conflicting classloaders ("plugin already on the classpath"), so the root build is kept
// free of plugin declarations.
