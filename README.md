# Escáner — app Android personal de escaneo y gestión documental

App propia, sin anuncios, sin cuentas, sin telemetría y sin suscripciones, pensada para sustituir a CamScanner en uso personal. Código independiente: no reutiliza código, modelos ni recursos de CamScanner.

Estado actual y plan: ver [`PROJECT_STATUS.md`](PROJECT_STATUS.md). Matriz de funcionalidades: [`docs/matriz_funcionalidades.csv`](docs/matriz_funcionalidades.csv).

## Instalar en el teléfono

1. En GitHub, abre la pestaña **Actions** → la última ejecución en verde de **Compilar APK**.
2. En **Artifacts**, descarga `Escaner-dev-….apk` (llega dentro de un .zip; descomprímelo).
3. Pásalo al teléfono y ábrelo. Android pedirá permitir *instalar apps de origen desconocido* para la app con que lo abras (Archivos, Chrome, WhatsApp…).
4. Las versiones siguientes se instalan **encima** de la anterior sin perder documentos: todas se firman con la misma clave (`keystore/compartida-debug.jks`).

Requisitos: Android 10 o superior, procesador ARM64 (prácticamente todos los teléfonos desde 2017).

## Compilar

- **Automático:** cada `push` a `main` ejecuta `.github/workflows/build.yml` (pruebas + APK).
- **Local:** Android Studio (Ladybug o posterior) → *Open* → esta carpeta → *Run*. O por consola con JDK 17 y el SDK de Android: `./gradlew test :app:assembleDebug`.

## Estructura

| Módulo | Contenido |
|---|---|
| `:app` | Navegación, pantallas Compose y ViewModels |
| `:core:domain` | Modelos y casos de uso en Kotlin puro (con pruebas unitarias) |
| `:core:data` | Room (base de datos), DataStore (ajustes), archivos de páginas |
| `:core:ui` | Tema claro/oscuro y componentes compartidos |

Los motores (`:core:imaging`, `:core:ocr`, `:core:pdf`, `:core:convert`, `:core:ai`) se agregan en las fases 3b a 5.

## Notas de seguridad

- `keystore/compartida-debug.jks` es una clave de **desarrollo** (contraseña `android`), incluida a propósito para que las actualizaciones se instalen encima. No sirve para publicar la app.
- La base de datos aún no está cifrada; el cifrado (SQLCipher) llega en la Fase 5 con migración automática.
