# Navigator

App Android personal para descubrir qué ocupa el espacio que el explorador de Samsung
llama «Otros archivos», y liberarlo con seguridad. No se publica en Play Store: se instala
desde los [releases de este repositorio](https://github.com/DonLuizKv/navigator/releases)
y se actualiza sola desde ahí.

- Kotlin, Jetpack Compose, Material 3, MVVM, corrutinas y Flow.
- minSdk 30 (Android 11), targetSdk 37 (Android 17).
- Sin root. Shizuku es opcional y solo hace falta para `Android/data` y `Android/obb`.

## Estado por fases

| Fase | Contenido | Estado |
|---|---|---|
| 1 | Escáner recursivo en segundo plano, cancelable, con progreso; lista por tamaño con ocultos; temas; actualizaciones | ✅ |
| 2 | Navegador: abrir, buscar, ordenar, selección múltiple, mover, renombrar; avisos en carpetas de apps | ✅ |
| 3 | Borrado seguro: confirmación con rutas y tamaño, papelera con restauración y vaciado | ✅ |
| 4 | Shizuku (UserService, solo lectura) para Android/data y Android/obb | ✅ |
| 5 | Análisis: categorías, archivos grandes, duplicados (tamaño + SHA-256), apps y desglose del espacio | ✅ |
| 6 | Rediseño de Inicio (dial de brújula) y limpieza en Android/data y obb con Shizuku | ✅ |

## Estructura

```
Navigator/
├─ app/                      App Android (módulo único)
│  └─ src/main/java/com/luizk/navigator/
│     ├─ core/               Kotlin puro, probado en JVM: fs/, scan/, update/
│     ├─ data/               Permisos, almacenamiento, ajustes, repositorio de escaneo
│     ├─ service/            Servicio en primer plano del escaneo
│     ├─ update/             Actualización desde GitHub Releases
│     └─ ui/                 Pantallas Compose y temas Noche / Papel
├─ CHANGELOG.md              Cambios por versión (lo crea Versioner en el primer release)
└─ version.properties        Versión actual (la modifica Versioner)
```

## Requisitos para compilar

- JDK 17 o superior (probado con JDK 21).
- Android SDK con `platforms;android-37.2` y build-tools 36 o superior.
- `local.properties` con `sdk.dir=…` (no se sube al repo).

```powershell
.\gradlew.bat testDebugUnitTest assembleDebug
```

El APK de depuración queda en `app/build/outputs/apk/debug/app-debug.apk`.

## Firma

Los releases se firman con una llave que **no está en el repositorio**:

```
%USERPROFILE%\.navigator-signing\
├─ navigator-release.jks
└─ keystore.properties      storeFile, storePassword, keyAlias, keyPassword
```

Haz una copia de seguridad de esa carpeta. Android solo instala una actualización si está
firmada con la misma llave que la versión instalada; si la llave se pierde, habrá que
desinstalar la app para instalar la siguiente versión.

## Publicar una versión

Las versiones se publican con **Versioner**, la herramienta de publicación común a los
proyectos móviles (carpeta `Versioner/`, junto a `Navigator/`; configuración en
`Versioner/projects/navigator.yaml`). Requiere Dart 3.14+, Versioner instalado y GitHub CLI
con sesión iniciada (`gh auth login`).

```powershell
versioner release navigator patch            # 0.1.0 → 0.1.1
versioner release navigator minor            # 0.1.1 → 0.2.0
versioner release navigator major            # 0.2.0 → 1.0.0
versioner release navigator 1.4.0            # versión exacta
versioner release navigator patch --notes-file cambios.md   # notas propias
versioner release navigator patch --dry-run  # compila y muestra las notas sin publicar nada
```

Dentro de `Navigator/` se puede omitir el nombre: `versioner release patch`.

Versioner comprueba que estés en `main` sin cambios pendientes y al día con `origin`,
que exista la llave de firma, sube `VERSION_NAME` y `VERSION_CODE`, ejecuta las pruebas,
compila el APK firmado, hace commit `chore(release): X.Y.Z` y tag anotado `vX.Y.Z`, los
empuja, crea el release con el APK adjunto y su SHA-256 y después borra el APK local.
Si la compilación falla, deja los archivos como estaban.

Las notas salen de `--notes-file`, de la sección `## [X.Y.Z]` de `CHANGELOG.md` si la
escribiste antes, o de los commits *Conventional Commits* (`feat:`, `fix:`…) desde la
última etiqueta. Los commits con otro formato no entran en las notas.

## Instalar en el teléfono

1. Abre el último release en el teléfono y descarga `navigator-vX.Y.Z.apk`.
2. Ábrelo y permite que el navegador o «Mis archivos» instale apps desconocidas.
   También puedes instalarlo desde el PC: `adb install navigator-vX.Y.Z.apk`.
3. En Navigator, abre **Revisar permisos** y concede **Acceso a todos los archivos**.
4. Opcional: **Acceso al uso**, para el desglose de apps y sistema en Análisis. Como la app no viene de Play Store, Android puede
   bloquear el interruptor. Abre *Información de la app → ⋮ → Permitir ajustes
   restringidos* y vuelve a intentarlo.
5. Opcional: **Instalar actualizaciones**, para que Navigator instale sus versiones nuevas.

Navigator consulta GitHub al abrirse. Cuando hay una versión nueva aparece un aviso en
Inicio; en **Ajustes → Actualizaciones** se descarga, se verifica el SHA-256 y se abre el
instalador del sistema.

## Activar Shizuku

1. Instala Shizuku desde Play Store o desde https://shizuku.rikka.app/download/.
2. Activa *Opciones de desarrollador* (Ajustes → Acerca del teléfono → Información de
   software → toca 7 veces «Número de compilación»).
3. En *Opciones de desarrollador*, activa **Depuración inalámbrica** con el teléfono
   conectado a una red Wi‑Fi.
4. Abre Shizuku → **Emparejamiento** y sigue los pasos: abre «Vincular dispositivo con
   código» en la depuración inalámbrica e introduce el código desde la notificación de
   Shizuku.
5. En Shizuku toca **Iniciar**. Tras reiniciar el teléfono hay que volver a iniciarlo.
6. En Navigator abre **Revisar permisos → Shizuku → Conceder** y acepta el aviso de Shizuku.
7. Vuelve a escanear: Android/data y Android/obb se incluyen. Con Shizuku conectado puedes enviar
   a la papelera o eliminar ahí (no renombrar ni mover entre carpetas), y limpiar cachés de apps
   desde Análisis. Si Android no deja llevar algo a la papelera (Android/data vive en otro volumen
   interno), la app ofrece eliminarlo definitivamente con una segunda confirmación.

Sin Shizuku la app funciona igual; esas dos zonas aparecen como «requiere Shizuku» y su
espacio queda dentro de lo que el escaneo no cubre.

## Licencias

Fuentes con licencia SIL Open Font License 1.1 (ver `licenses/`): Space Grotesk, Inter,
Fraunces y Atkinson Hyperlegible Next. Iconos: Material Symbols (Apache 2.0).
