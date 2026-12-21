# PROJECT_STATUS.md — Escáner documental Android (sustituto personal de CamScanner)

Última actualización: 2026-12-21 · Sesión 1 · Versión 1.1.0 (versionCode 3)

## Resumen

| Fase | Estado |
|---|---|
| 1. Auditoría funcional del XAPK | Completada (análisis estático; sin pruebas en emulador) |
| 2. Diseño del sistema | Completado (informe con arquitectura y BD). La propuesta visual previa de pantallas se omitió a pedido del usuario («termina») |
| 3. Núcleo (cámara, bordes, filtros, biblioteca, PDF) | Implementado y compilado |
| 4. Herramientas avanzadas (OCR, edición, conversión, PDF) | Implementado y compilado (con funciones parciales, ver matriz) |
| 5. Complementos (seguridad, respaldo, IA local) | PIN, huella, documentos/carpetas protegidos, BD cifrada (SQLCipher), respaldo manual y automático, análisis de documentos por reglas |
| 6. Pruebas | Pruebas unitarias de lógica + compilación en CI. **Falta probar en un teléfono real** |
| 7. Entrega | APK release firmado generado en GitHub Actions (≈53 MB, solo ARM64) |

Matriz detallada (117 funciones): `docs/matriz_funcionalidades.csv` → 78 implementadas, 16 parciales, 13 pendientes, 10 excluidas.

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

### Agregado en 1.1.0
- **Base de datos cifrada** con SQLCipher (AES-256); la frase de paso es aleatoria y está sellada con el Android Keystore. Las bases sin cifrar (1.0.0 o copias restauradas) se cifran solas al abrir; si fallara, la app sigue sin cifrar y lo indica en Configuración.
- **Documentos y carpetas protegidos** con PIN o huella; **borrado seguro** (sobrescritura) al eliminar definitivamente.
- **Etiquetas** (crear, asignar, filtrar en Documentos e Inicio), **notas** por documento, **búsqueda por fecha**.
- **Ajustes de página:** saturación, temperatura, reducción de ruido, giro fino ±20° y **enderezado automático** (página o documento).
- **OCR por zona**, **borrador inteligente** (inpainting), **sello de fecha**, **ocultar datos personales automáticamente** (DNI, RUC, teléfonos, correos, cuentas).
- **Análisis de documentos local:** tipo (factura, boleta, contrato…), RUC con dígito verificador, serie, fechas, total, correos y teléfonos; renombrado sugerido. **Crear contacto** desde tarjeta de visita.
- **Exportar** también como imagen larga y PowerPoint; **herramientas** nuevas: unir imágenes, PDF a imagen larga, texto/Markdown a PDF, importar ZIP, contar objetos.
- **Copia de seguridad automática** (diaria, semanal o mensual) en la carpeta elegida, conservando las 3 últimas.
- **Accesos directos** al mantener pulsado el icono: Escanear, Leer QR, Importar imágenes.

## Pendientes y limitaciones reales

Quedan 13 funciones pendientes. Ninguna es viable con calidad aceptable cumpliendo a la vez «sin Internet» y «tamaño razonable»:

| Función | Motivo |
|---|---|
| Restauración HD, manuscrito, fórmulas, resumen/chat, traducción, detección de idioma | Requieren modelos de IA de 30 MB a 1,5 GB por función. Sin permiso de Internet habría que incluirlos en el APK. Se podrían agregar como archivos importables, igual que los idiomas OCR |
| Word/Excel/PPT a PDF, editar texto dentro de la imagen | Requieren un motor de oficina o de edición tipográfica |
| Gran formato por costura, corrección de arrugas, curvatura de libros, dedos y muaré, foto de carné | Visión por computadora avanzada; resultados poco confiables sin modelos entrenados |
| Cartera de tarjetas | Baja prioridad; las etiquetas y notas cubren el uso |

Además: **falta probar todo en un teléfono real** (prioridad máxima).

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
11. Base de datos v3 (migraciones 1→2→3). Respaldo con la base sin cifrar dentro de un archivo cifrado con la contraseña del usuario (la clave del Keystore no existe en otro teléfono).
12. Análisis de documentos por reglas (sin modelos): rápido, explicable y sin datos que salgan del teléfono.

## Errores detectados y corregidos

| Fecha | Error | Corrección |
|---|---|---|
| 2026-12-21 | Room: «Empty schema file» por escritura paralela de esquemas debug/release | Plugin `androidx.room` con directorio de esquemas por variante |
| 2026-12-21 | App sin acceso a la clase `Preferences` de DataStore | `api(datastore)` en `:core:data` |
| 2026-12-21 | APK de 99 MB | R8 conservador + quitar modelo OSD: 47 MB |
| 2026-12-21 | `detectDragGestures` sin importar | Importación explícita |

## Pruebas realizadas

Ver `docs/INFORME_PRUEBAS.md`.

## Próximas actividades

1. Instalar el APK en el teléfono del usuario y recoger fallos (prioridad máxima).
2. Corregir lo que aparezca en uso real (cámara, memoria con documentos grandes, OCR, cifrado de la base al actualizar desde 1.0.0).
3. Pruebas instrumentadas en emulador de CI (documentos de 1/10/50/100/200 páginas).
4. Opcional: modelos de IA importables (PaddleOCR, traducción) con el mismo mecanismo que los idiomas OCR.
