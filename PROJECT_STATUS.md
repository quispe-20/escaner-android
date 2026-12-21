# PROJECT_STATUS.md — Escáner documental Android (sustituto personal de CamScanner)

Última actualización: 2026-12-21 · Sesión 1 (continuación: Fase 3a escrita)

## Estado general

| Fase | Estado |
|---|---|
| 1. Auditoría funcional del XAPK | Completada (análisis estático; sin pruebas dinámicas) |
| 2. Diseño del sistema (arquitectura, BD, módulos, tecnologías) | Completada en documento; propuesta visual de pantallas pendiente |
| 3. Núcleo (cámara, escaneo, bordes, filtros, biblioteca, PDF) | 3a compilada en GitHub Actions (verde); pendiente prueba en teléfono. 3b y 3c no iniciadas |
| 4. Herramientas avanzadas (OCR, edición, conversión, PDF completo) | No iniciada |
| 5. Complementos (IA, seguridad, respaldo, sincronización) | No iniciada |
| 6. Pruebas y optimización | No iniciada |
| 7. Compilación y entrega | No iniciada |

## Funcionalidades completadas

La Fase 3a compila y sus pruebas unitarias pasan en GitHub Actions (ejecución 50866941884). APK de desarrollo: 59,9 MB. Falta probarla en un teléfono real.

Fase 3a:
- Proyecto Gradle multimódulo (`:app`, `:core:domain`, `:core:data`, `:core:ui`), catálogo de versiones, wrapper Gradle 8.14.3.
- Base de datos Room v1: carpetas, documentos, páginas, OCR + índice FTS4, etiquetas; esquema exportado a `core/data/schemas`.
- Biblioteca: crear, renombrar y eliminar carpetas (solo vacías), navegación por subcarpetas con migas de pan, lista/cuadrícula, 6 órdenes, favoritos, renombrar documento, papelera con restaurar, borrar definitivo y vaciado automático a 30 días.
- Inicio con búsqueda por nombre y recientes; Configuración con tema (sistema/claro/oscuro) y versión.
- Navegación inferior de 5 secciones; Escanear y Herramientas muestran honestamente que llegan en fases siguientes.
- 6 pruebas unitarias de casos de uso (`core/domain/src/test`).
- Workflow de GitHub Actions: pruebas + APK de desarrollo firmado con clave fija.

## Funcionalidades pendientes

Las 117 de `docs/matriz_funcionalidades.csv` (108 a implementar, 9 excluidas).

## Archivos creados

- Fase 3a: `settings.gradle.kts`, `build.gradle.kts`, `gradle/libs.versions.toml`, `gradlew*`, `app/**`, `core/domain/**`, `core/data/**`, `core/ui/**`, `.github/workflows/build.yml`, `keystore/compartida-debug.jks`, `README.md`

- `PROJECT_STATUS.md` (este archivo)
- `docs/matriz_funcionalidades.csv` / `.json` — matriz comparativa completa
- `docs/auditoria/` — datos crudos de la auditoría: manifiesto parseado, lista de actividades, librerías nativas
- Informe de auditoría y arquitectura: documento compartido «Escáner documental Android: Fase 1 y 2»

## Decisiones técnicas

1. Kotlin + Jetpack Compose + Material 3, MVVM + Clean Architecture, Hilt, módulos Gradle `:app`, `:feature-*`, `:core-*`.
2. minSdk 29 (Android 10), targetSdk 35, solo arm64-v8a.
3. Compilación por defecto **sin librerías de Google que envíen métricas**: ML Kit queda como variante opcional (`flavor mlkit`) porque sus términos indican envío de métricas de uso a Google.
4. OCR: PaddleOCR (ONNX Runtime) + Tesseract 5 (Tesseract4Android); es/en incluidos, resto descargable.
5. QR/barras: ZXing. PDF: PdfBox-Android (crear/editar/cifrar) + PdfRenderer/Pdfium (render).
6. BD: Room + SQLCipher + FTS5. Páginas como archivos (original + procesada + miniatura); solo metadatos en BD.
7. Previsualización a 1.600 px; exportación desde el original a resolución completa; PDF grandes en streaming con temporal en disco.
8. Excluido: fax, firma con terceros, enlaces en la nube, cuentas, detección de imágenes IA, quitar marcas de agua ajenas, anuncios y compras.
9. Identificador de paquete propuesto: `pe.ecop.escaner` (las compilaciones de desarrollo usan `pe.ecop.escaner.dev`). Confirmar antes de la primera instalación: cambiarlo después obliga a reinstalar.
10. Búsqueda de texto con FTS4 (lo que soporta Room) en lugar de FTS5.
11. SQLCipher se pospone a la Fase 5 (con migración `sqlcipher_export`) para que la primera compilación tenga menos riesgo.
12. Las pantallas viven en `:app` por ahora; se separarán en `:feature-*` cuando crezcan.
13. Versiones: AGP 8.7.3, Kotlin 2.1.0, KSP 2.1.0-1.0.29, Hilt 2.53.1, Compose BOM 2024.12.01, Room 2.6.1. Se actualizarán cuando la primera compilación esté en verde.
14. Clave de firma de desarrollo fija en el repositorio para poder actualizar sin desinstalar; la clave release será privada (secreto de GitHub).

## Errores y limitaciones detectadas

- El entorno de trabajo no tiene SDK de Android y bloquea `dl.google.com`, `maven.google.com`, `repo1.maven.org`, `services.gradle.org`: **no se puede compilar ni probar aquí**. Opciones: GitHub Actions (recomendada), habilitar esos dominios, o compilar en Android Studio local.
- Repositorio: `quispe-20/escaner-android` (privado). Este entorno no puede descargar los artefactos de Actions (almacenamiento de Azure bloqueado); los resultados se verifican leyendo los registros.
- El APK debug pesa 59,9 MB porque no se reduce el código y incluye todos los iconos de Material; la versión release (con R8) será mucho menor. Revisar en la Fase 3c.
- No hubo emulador: disponibilidad gratis/premium de CamScanner deducida de sus textos, no verificada ejecutándola.

## Pruebas realizadas

- 2026-12-21: compilación CI en verde; `:core:domain:test` (6 pruebas de casos de uso) aprobado.
- Auditoría: parseo de manifiesto (358 actividades, 27 servicios, 29 receptores, 22 proveedores, 41 permisos), 70 librerías nativas, detección de SDK en 16 .dex, 7.387 cadenas en español.

## Próximas actividades

1. ~~Elegir vía de compilación~~ → GitHub Actions, repositorio conectado y primera compilación en verde.
2. Presentar propuesta visual de pantallas principales y flujo de navegación (Fase 2, pendiente).
3. Que el usuario instale el APK de la Fase 3a y reporte fallos.
4. Fase 3b–3c: cámara + bordes + filtros; biblioteca + PDF → primera versión instalable.
