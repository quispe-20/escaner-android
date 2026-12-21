# Escáner — app Android personal de escaneo y gestión documental

App propia, sin anuncios, sin cuentas, sin suscripciones y **sin permiso de Internet**, para sustituir a CamScanner en uso personal. Código independiente: no reutiliza código, modelos ni recursos de CamScanner.

- Estado y pendientes: [`PROJECT_STATUS.md`](PROJECT_STATUS.md)
- Matriz de 117 funciones con su estado: [`docs/matriz_funcionalidades.csv`](docs/matriz_funcionalidades.csv)
- Pruebas: [`docs/INFORME_PRUEBAS.md`](docs/INFORME_PRUEBAS.md)

## Instalación

1. En GitHub: pestaña **Actions** → última ejecución en verde de **Compilar APK** → sección **Artifacts** → descarga `Escaner-1.x.x-….apk` (viene en un .zip; descomprímelo).
2. Pásalo al teléfono (cable, Drive, WhatsApp a ti mismo) y ábrelo. Android pedirá permitir *instalar apps desconocidas* para la app con que lo abras.
3. Requisitos: Android 10 o superior, procesador ARM64 (casi todos los teléfonos desde 2017).

**Actualizar:** instala el APK nuevo encima del anterior. Los documentos se conservan: todas las versiones se firman con la misma clave y la base de datos migra sola. Antes de actualizar conviene crear una copia de seguridad (Configuración › Copia de seguridad).

El APK `-dev` (también en *Artifacts* de compilaciones antiguas) es otra app separada para pruebas; usa el normal.

## Manual de usuario

### Escanear
1. Toca el botón **Escanear** (centro de la barra inferior).
2. Elige el modo: Documento, Lote, DNI/tarjeta, Pasaporte, Libro, Pizarra o Foto.
3. Encuadra el documento. Con captura automática (icono verde) la foto se toma sola cuando el contorno queda quieto. También puedes tocar el disparador. Toca la pantalla para enfocar; el icono ☀ muestra exposición y zoom.
4. En modo lote toma todas las páginas y pulsa ✓.
5. En **Revisar** ajusta las esquinas (aparece una lupa), gira, elige filtro (Automático, Color mejorado, Documento limpio, B/N, B/N alto contraste, Grises, Ahorro de tinta, Texto nítido, Foto, Pizarra) y pulsa **Guardar**.
6. Al guardar se reconoce el texto (OCR) para poder buscar y copiar.

Para importar fotos ya tomadas: icono de galería en la cámara, o Inicio › Importar imágenes.

### Documentos
- Mantén pulsado para seleccionar varios: compartir como PDF o mover a la papelera.
- Dentro de un documento: tocar una página para editar recorte, filtro, brillo y contraste, girar, comparar con el original o ver el texto. **Anotar / firmar** abre lápiz, resaltador, figuras, texto, firmas, sellos y **Ocultar** (redacción irreversible).
- Menú ⋮: exportar, texto reconocido, OCR de todas las páginas, filtro para todas, mover a carpeta, duplicar, propiedades, papelera.

### Exportar y compartir
Icono de compartir = PDF rápido. **Exportar…** permite elegir PDF, JPG, PNG, WEBP, ZIP, TXT, Word o Excel; tamaño de papel (A3–A6, Carta, Oficio, Legal, original o personalizado), orientación, márgenes, calidad, texto buscable, contraseña, marca de agua, numeración, encabezado y pie, y rango de páginas. Luego **Compartir**, **Guardar** (en la carpeta que elijas) o **Imprimir**.

Word y Excel conservan el texto y el orden de líneas, no el diseño exacto ni las imágenes.

### Herramientas
Combinar, dividir, extraer, eliminar, reordenar y rotar páginas de PDF; comprimir; poner y quitar contraseña; numerar y marca de agua; PDF a imágenes; importar PDF a la biblioteca; imágenes a PDF; texto de una imagen; lector de QR y códigos de barras.

### Organizar
Menú ⋮ del documento: **Etiquetas**, **Nota**, **Proteger con PIN**, **Analizar datos** (RUC, serie, fechas, total; sugiere un nombre), **Crear contacto** (tarjetas de visita), **Enderezar todas las páginas**. En Documentos e Inicio puedes filtrar por etiqueta y por fecha. Las carpetas también se pueden proteger (menú ⋮ de la carpeta).

### Seguridad
La base de datos está cifrada (AES-256) con una clave guardada en el hardware seguro del teléfono. Configuración › Seguridad: PIN de 4 a 12 dígitos, huella o rostro, y tiempo de bloqueo al salir. Con el bloqueo activo la app no se ve en capturas ni en la vista de recientes. **Si olvidas el PIN** no hay forma de recuperarlo: tendrías que borrar los datos de la app. Mantén una copia de seguridad.

### Copia de seguridad
Configuración › Copia de seguridad › Crear copia cifrada: genera un archivo `.escb` protegido con tu contraseña con todos los documentos, firmas y ajustes. Guárdalo en la memoria, una tarjeta o la carpeta de Drive. **Restaurar** reemplaza la biblioteca actual. **Copia automática:** elige una carpeta y una contraseña; la app guarda copias diarias, semanales o mensuales y conserva las 3 últimas.

### Idiomas del OCR
Se incluyen español e inglés. Para otro idioma descarga su archivo `.traineddata` de *tessdata_fast* (por ejemplo `por.traineddata`) desde el navegador y agrégalo en Configuración › Agregar idioma OCR desde archivo.

## Compilar y modificar

- **Automático:** cada `push` a `main` ejecuta `.github/workflows/build.yml` (pruebas, APK release y debug, verificación de permisos).
- **Android Studio** (Ladybug o posterior, JDK 17): *Open* → esta carpeta → *Run*. La primera compilación descarga los modelos OCR (tarea `downloadTessdata`).
- **Consola:** `./gradlew test :app:assembleRelease` → `app/build/outputs/apk/release/`.

| Módulo | Contenido |
|---|---|
| `:app` | Pantallas Compose, ViewModels, navegación, exportación |
| `:core:engine` | OpenCV (bordes, perspectiva, filtros), OCR Tesseract, PDF, Word/Excel |
| `:core:data` | Room, archivos de páginas, ajustes, respaldo cifrado |
| `:core:domain` | Modelos y casos de uso (Kotlin puro) |
| `:core:ui` | Tema y componentes |

Para cambiar la base de datos: subir `version` en `AppDatabase`, agregar una `Migration` y conservar los esquemas de `core/data/schemas`.

## Licencias

OpenCV, Tesseract y tessdata_fast, PdfBox-Android, ZXing, AndroidX/Compose, Hilt, Coil: Apache 2.0. Ver `docs/LICENCIAS.md`.

`keystore/compartida-debug.jks` (contraseña `android`) es una clave de uso personal incluida a propósito para poder actualizar; no sirve para publicar en tiendas.
