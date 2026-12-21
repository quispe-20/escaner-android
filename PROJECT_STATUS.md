# PROJECT_STATUS.md — Escáner documental Android (sustituto personal de CamScanner)

Última actualización: 2026-12-21 · Sesión 1 · Versión 1.0.0 (versionCode 2)

## Resumen

| Fase | Estado |
|---|---|
| 1. Auditoría funcional del XAPK | Completada (análisis estático; sin pruebas en emulador) |
| 2. Diseño del sistema | Completado (informe con arquitectura y BD). La propuesta visual previa de pantallas se omitió a pedido del usuario («termina») |
| 3. Núcleo (cámara, bordes, filtros, biblioteca, PDF) | Implementado y compilado |
| 4. Herramientas avanzadas (OCR, edición, conversión, PDF) | Implementado y compilado (con funciones parciales, ver matriz) |
| 5. Complementos (seguridad, respaldo) | PIN, huella y respaldo cifrado implementados; IA y cifrado de BD pendientes |
| 6. Pruebas | Pruebas unitarias de lógica + compilación en CI. **Falta probar en un teléfono real** |
| 7. Entrega | APK release firmado generado en GitHub Actions (47 MB, solo ARM64) |

Matriz detallada (117 funciones): `docs/matriz_funcionalidades.csv` → 58 implementadas, 17 parciales, 33 pendientes, 9 excluidas.

## Funcionalidades completadas (compiladas, sin prueba en dispositivo)

- **Escaneo:** CameraX con detección de bordes en vivo (OpenCV), disparo automático por estabilidad, flash, enfoque táctil, exposición, zoom, modo individual y lote, aviso de foto borrosa, importación múltiple desde galería, calidad configurable (2.000/3.000/4.000 px), original conservado.
- **Modos:** documento, lote, DNI/tarjeta (anverso y reverso en A4 a tamaño real), pasaporte, libro (separa páginas), pizarra, foto, lector QR/barras con historial.
- **Revisión:** recorte con 4 esquinas y lupa, detección automática, imagen completa, giro, reordenar, eliminar, vista previa del resultado, 11 filtros, aplicar filtro a todas.
- **Documentos:** carpetas y subcarpetas, renombrar, mover, duplicar, favoritos, recientes, papelera (30 días), lista/cuadrícula con miniaturas, 6 órdenes, selección múltiple (compartir como PDF o borrar), propiedades, búsqueda por nombre y por texto OCR.
- **Páginas:** editar recorte desde el original, filtros, brillo/contraste, giro, comparar con original, restaurar, agregar/duplicar/eliminar/mover páginas.
- **Anotaciones:** lápiz, resaltador, rectángulo, línea, texto, firmas y sellos (dibujar o importar foto con fondo transparente), redacción irreversible (también reemplaza la foto original), deshacer/rehacer.
- **OCR:** Tesseract 5 local (español + inglés incluidos; otros idiomas importando .traineddata), OCR automático al guardar, por página o documento, texto editable, copiar, PDF buscable.
- **Exportar:** PDF (A3, A4, A5, A6, Carta, Oficio, Legal, original, personalizado; orientación; márgenes; 5 calidades; capa OCR; contraseña AES-256; marca de agua; numeración; encabezado y pie), JPG, PNG, WEBP, ZIP, TXT, DOCX, XLSX; rango de páginas; compartir, guardar en carpeta (SAF) e imprimir.
- **Herramientas PDF:** combinar, dividir, extraer, eliminar, reordenar, rotar, comprimir, proteger, quitar contraseña, numerar/marca de agua, PDF a imágenes, importar PDF a la biblioteca, imágenes a PDF, OCR de una imagen.
- **Seguridad y respaldo:** bloqueo con PIN (PBKDF2, espera creciente tras 5 errores), huella/rostro, bloqueo al volver tras N segundos, pantalla protegida contra capturas cuando hay bloqueo, copia de seguridad completa cifrada (AES-256-GCM) y restauración.
- **Privacidad:** el APK no tiene permiso de Internet (comprobado en cada compilación); sin anuncios, cuentas ni telemetría.
- **Recepción:** «Compartir» y «Abrir con» desde otras apps (imágenes y PDF).

## Pendientes y limitaciones reales

Ver columna *Estado* de la matriz. Principales:
- Probar todo en un teléfono real (no hubo emulador ni dispositivo).
- Base de datos cifrada (SQLCipher) y protección individual de carpetas/documentos.
- Etiquetas (tabla creada, sin interfaz), búsqueda por fecha/etiqueta, notas, widget.
- PaddleOCR (más preciso en fotos), detección de idioma, OCR por región, manuscrito.
- Reducción de ruido, enderezado automático, giro libre, saturación/temperatura.
- Gran formato por costura, imagen larga, aplanado de curvatura de libros.
- IA local (clasificación, extracción de RUC/importes, resumen), traducción.
- Word/Excel/PPT a PDF (no viable sin motor de oficina: se indica alternativa).
- Respaldo automático programado.

## Archivos principales

- `core/engine/`: `imaging/` (DocumentDetector, Perspective, Filters, Compose, Quad), `ocr/OcrEngine`, `pdf/` (PdfBuilder, PdfTools, PdfOptions), `export/OfficeWriters` (DOCX, XLSX, ZIP), `util/BitmapIo`.
- `core/data/`: Room v2 (`db/`), `repository/DocumentStore`, `backup/BackupManager`, `security/Crypto`, `prefs/DataStoreSettingsRepository`.
- `core/domain/`: modelos y casos de uso de carpetas y papelera.
- `app/`: `scan/`, `ui/` (scan, review, documents, document, page, annotate, export, tools, qr, settings, lock, home), `util/` (Exporter, IncomingFiles), `navigation/`.
- `.github/workflows/build.yml`: pruebas, APK release y debug, verificación de permisos y firma.

## Decisiones técnicas

1. Kotlin 2.1, Compose + Material 3, MVVM + Clean, Hilt, módulos `:app`, `:core:domain`, `:core:data`, `:core:engine`, `:core:ui`.
2. minSdk 29 (Android 10), targetSdk 35, solo arm64-v8a.
3. Sin librerías que envíen datos: ML Kit descartado (envía métricas); OCR con Tesseract; QR con ZXing. Permiso de Internet eliminado del manifiesto.
4. OpenCV 4.12 (Maven Central), PdfBox-Android 2.0.27, Tesseract4Android 4.9.0 (JitPack), CameraX 1.4.1, Room 2.6.1 (plugin de esquemas).
5. Cada página guarda original + procesada + miniatura; recorte, giro, filtro y ajustes se rehacen desde el original.
6. Previsualización a 1.600 px; exportación desde la imagen procesada a resolución completa; PDF en streaming con temporales en disco.
7. Migración Room v1→v2 escrita a mano (nunca destructiva).
8. Release con R8 conservador: OpenCV, Tesseract, PdfBox y ZXing se conservan completos.
9. Clave de firma única en el repositorio (`keystore/compartida-debug.jks`) para que cada APK se instale encima del anterior. Uso personal: no publicar en tiendas con esta clave.
10. Identificador `pe.ecop.escaner` (release) y `pe.ecop.escaner.dev` (debug). Cambiarlo obliga a reinstalar.

## Errores detectados y corregidos

| Fecha | Error | Corrección |
|---|---|---|
| 2026-12-21 | Room: «Empty schema file» por escritura paralela de esquemas debug/release | Plugin `androidx.room` con directorio de esquemas por variante |
| 2026-12-21 | App sin acceso a la clase `Preferences` de DataStore | `api(datastore)` en `:core:data` |
| 2026-12-21 | APK de 99 MB | R8 conservador + quitar modelo OSD: 47 MB |

## Pruebas realizadas

Ver `docs/INFORME_PRUEBAS.md`.

## Próximas actividades

1. Instalar el APK en el teléfono del usuario y recoger fallos (prioridad máxima).
2. Corregir lo que aparezca en uso real (cámara, memoria con documentos grandes, OCR).
3. SQLCipher + migración; etiquetas; reducción de ruido y deskew.
4. PaddleOCR (ONNX) como motor alternativo.
5. Pruebas instrumentadas en emulador de CI (documentos de 1/10/50/100/200 páginas).
