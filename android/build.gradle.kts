plugins {
    id("com.android.application") version "8.5.2" apply false
    id("org.jetbrains.kotlin.android") version "1.9.23" apply false
}

// La salida de la compilacion va fuera de OneDrive (que bloquea los archivos mientras sincroniza)
allprojects { layout.buildDirectory.set(file("C:/Android/build/tdaar/${project.name}")) }
