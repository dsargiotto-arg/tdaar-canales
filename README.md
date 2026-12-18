# tdaar-canales

Emint360 TV: canales y radios para Android TV, celular y tablet (una sola APK).
La app descarga `channels.json` al abrir. Para arreglar un canal, editá ese archivo.

Tipos de fuente (`k`):
- `yt`: handle de un canal de YouTube con transmisión en vivo (sin @)
- `hls`: URL directa .m3u8
- `audio`: URL directa de radio (mp3/aac)
- `web`: página web oficial (último recurso)


## Carpetas
- `channels.json`: la lista de canales (la app la descarga de aqui al abrir; subir `version` al cambiarla).
- `apk/`: siempre la APK actual lista para copiar (`Emint360-TV-vN.apk`).
- `android/`: codigo fuente de la app (Kotlin).
- `tools/`: scripts usados para armar la lista.
- `build-apk.ps1`: compila y deja la APK actual en `apk/` (`.\build-apk.ps1 -Version 9` sube la version de la lista).

## Compilar
Requiere JDK 17, Android SDK en `C:\Android\sdk` y Gradle 8.7 en `C:\Android\gradle`.
