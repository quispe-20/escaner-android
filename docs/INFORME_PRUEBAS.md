# Informe de pruebas — versión 1.1.0

Fecha: 2026-12-21

## Lo que sí se probó

| Prueba | Cómo | Resultado |
|---|---|---|
| Compilación completa (5 módulos, debug y release) | GitHub Actions, Ubuntu, JDK 17, Gradle 8.14.3 | OK |
| Pruebas unitarias `:core:domain` (6) | Reglas de nombres, carpetas duplicadas, borrar carpeta no vacía, vaciado de papelera a 30 días | OK |
| Pruebas unitarias `:core:engine` (11) | Orden de esquinas, tamaño de salida de perspectiva, serialización del recorte, convexidad, números peruanos para Excel, separación de celdas, párrafos para Word, dígito verificador de RUC, extracción de factura (RUC, DNI, serie, fecha, total, correo, teléfono), clasificación, vCard | OK |
| Permisos del APK final | `aapt2 dump badging` en CI | Solo CAMERA, USE_BIOMETRIC, USE_FINGERPRINT (sin Internet) |
| Firma | `apksigner verify` | Firma v2 válida, certificado fijo |
| Tamaño | APK release ARM64 | ≈53 MB (incluye SQLCipher) |

## Lo que NO se probó

- **Ejecución en un teléfono o emulador.** El entorno de desarrollo no tiene emulador y la compilación es remota. Todo el comportamiento en pantalla (cámara, detección de bordes, filtros, OCR, PDF, firmas, respaldo) está **sin verificar en dispositivo**.
- Pruebas con documentos de 1, 10, 50, 100 y 200 páginas: pendientes en el teléfono. El diseño lo soporta (páginas como archivos, PDF en streaming), pero no se ha medido tiempo ni memoria.
- Calidad del OCR y de los filtros con documentos reales peruanos (DNI, facturas, planos).

## Lista de comprobación sugerida para la primera prueba en el teléfono

1. Escanear 1 hoja con captura automática; verificar recorte y filtro «Automático».
2. Escanear 10 hojas en lote; guardar; abrir el documento; exportar a PDF A4 y abrirlo en otra app.
3. Buscar en Inicio una palabra del texto escaneado (OCR).
4. Modo DNI: anverso y reverso → imprimir a tamaño real.
5. Firmar una página con firma dibujada; ocultar un dato con «Ocultar» y comprobar que «Restaurar» ya no lo recupera.
6. Herramientas: combinar dos PDF, comprimir, proteger con contraseña y quitarla.
7. Activar PIN y huella; salir y volver a la app.
8. Crear copia de seguridad; restaurarla.
9. Compartir una foto desde la Galería hacia la app.
10. Si tenías instalada la 1.0.0: actualizar y comprobar que los documentos siguen ahí y que Configuración › Almacenamiento dice «Cifrado de la base de datos: Activo».
11. Proteger un documento con PIN, salir y volver a abrirlo.
12. Escanear una factura → menú ⋮ › Analizar datos → revisar RUC, serie, fecha y total.
13. Activar la copia automática en una carpeta y pulsar «Hacer ahora».

Cualquier cierre inesperado: anotar qué se hizo justo antes y enviármelo.
