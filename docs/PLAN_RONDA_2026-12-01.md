# Plan por fases — reportes del dueño del 2026-12-01 (sobre 2.0.69-beta21)

Base: rama `claude/tender-davinci-ryc6c7` = beta21 (`01c772d5`) + `main`. Todo lo de abajo está comprobado
leyendo el código de beta21 (archivo:línea) o el registro compartido (`share_all_diagnostics_3.txt`).
`K/` = `app/src/main/kotlin/com/music/echo/`. **🔒** = zona bloqueada por el hook (`eq/` o `license/`):
no se puede editar hasta que el dueño desbloquee el hook a mano.

Nada de esto se publica: cada fase va en su propio commit en la rama; la beta de prueba solo se crea cuando
el dueño lo confirme.

---

## Fase 0 — Errores del registro (los más urgentes)

| # | Lo que dice el registro | Causa en el código | Arreglo |
|---|---|---|---|
| 0.1 | `ReleaseRadarWorker: Release radar run failed — Job was cancelled` **6 de 6 veces** | El worker se cancela antes de terminar (Samsung con ahorro de batería ON) → nunca escribe `LAST_RUN_KEY` (`ReleaseRadarWorker.kt:168`) → Novedades no se renueva. Además el `catch (e: Exception)` (`:173`) captura la cancelación y pide `retry` | Ver Fase 3 (es la causa de «dos semanas viendo lo mismo») |
| 0.2 | `RESOLVE_FAIL client=IOS … http=400` en **todas** las canciones (15×) | El cliente IOS de la cascada (`YTPlayerUtils.kt:362`) ya no sirve: añade una espera muerta antes del rescate NewPipe | Sondear en vivo; si sigue en 400, sacarlo de la cascada o actualizar su huella. `[NO VERIFICADO]` hasta sondear |
| 0.3 | `No hay ninguna fuente disponible` (13×) | Coinciden con `UnknownHostException`/`connectivity=false` (red caída, DNS) y ahorro de batería ON. La mayoría las rescata NewPipe | No es un fallo de código; se mejora indirectamente con 0.2 |

## Fase 1 — Ecualizador y Sonido (🔒 la mitad necesita desbloquear `eq/`)

| # | Petición | Estado real | Plan |
|---|---|---|---|
| 1.1 | EQ por dispositivo con presets de fábrica **y** los del usuario | Solo lista perfiles guardados (`AxionEqViewModel.kt:347-349`, `AxionEqScreen.kt:1365-1385`) | Añadir los presets de fábrica a la lista (guardar un preset de fábrica como asignación). El almacén está en 🔒`eq/data/EqDeviceProfileStore.kt` |
| 1.2 | Botón Guardar flotante | Está en medio de la columna con scroll (`AxionEqScreen.kt:1009-1024`) | Sacarlo a un botón flotante fijo, visible mientras haya cambios sin guardar y el EQ esté encendido |
| 1.3 | El perfil guarda **todo** (EQ + bandas manuales + Sonido + preamp), igual al exportar | `SoundEffectsSnapshot` (🔒) **no** guarda: Tidal, de-esser, volumen seguro, headroom, proteger altavoz, graves/agudos a volumen bajo + intensidad, graves para altavoces pequeños, compresor suave, ancho estéreo de Sonido, modo fidelidad, 32 bits, dither. Al cargar un perfil de 10 bandas **no** restaura Q ni tipo de filtro (`AxionEqViewModel.kt:686-689`) | Ampliar la captura y la restauración (🔒`eq/data/SoundEffectsSnapshot.kt`) y restaurar Q/tipo en perfiles gráficos (fuera de 🔒). Los perfiles viejos siguen cargando (campos ausentes = no se tocan) |
| 1.4 | Perfil «Aura Universal Pro» (preamp +2, 10 bandas con Q exacta, descripción) | Los presets de fábrica solo llevan ganancias (🔒`EqConstants.kt:69-109`). Las bandas son 31.5/62.5/…/16k Hz: **compatibles** con tu tabla (31/62 Hz son los nombres redondeados). Q admite 0.3–10 y preamp −20…+9: tus valores caben | Añadir el preset con ganancia + Q + preamp + descripción (🔒) |
| 1.5 | Control manual: escribir los valores a mano | No existe ningún campo numérico (solo el nombre del perfil). Los botones dicen ±0.1 dB en el comentario pero son −3/−1/0/+1/+3 | Tocar el valor de una banda / Q / preamp / frecuencia abre un campo numérico; botones finos ±0.1 dB y ±0.01 de Q |
| 1.6 | Por defecto para todos: Universal Pro + Firma Tidal + De-esser + Volumen seguro + Proteger altavoz + Graves/agudos a volumen bajo al máximo + Graves para altavoces pequeños + Compresor suave; **todo lo demás de Sonido apagado** | Defaults actuales: Tidal ON, de-esser ON, volumen seguro ON, intensidad 1.0; proteger altavoz OFF, graves/agudos OFF, graves altavoces OFF, compresor OFF; dither ON (hay que apagarlo), headroom OFF, fidelidad OFF, 32 bits OFF, ancho estéreo 1.0 | Cambiar los defaults + una migración única en `App.kt` (patrón `migrateGlueCompressorOff20261124`, `App.kt:1544`) que lo aplica una vez a todos al actualizar. **Sobrescribe** el EQ y los ajustes de Sonido actuales de cada usuario una vez |
| 1.7 | Transiciones: ¿es el punto óptimo? | Tienes fundido 5 s (registro), curva 4 «Cruce natural» (equal-power, `CrossfadeMath.kt:60-110`), sin fundido entre pistas del mismo álbum | Solo investigación, ver informe al final. No requiere cambio |

## Fase 2 — Reproductor

| # | Petición | Estado real | Plan |
|---|---|---|---|
| 2.1 | Solo «Ir al artista» | Hay **dos** «Ver artista»: el chip bajo el nombre (`AuraPlayer.kt:1830`) y la fila del menu ⋯ (`AuraPlayerMenu.kt:406`) | Dejar una sola, con el texto «Ir al artista» |
| 2.2 | Suscribirse siempre visible en el reproductor | Solo aparece tras tocar el nombre o en el menú (`AuraPlayer.kt:1840-1887`) | Botón Suscribirme/Suscrito fijo junto al nombre del artista |
| 2.3 | Aleatorio: la animación va hacia atrás al ir adelante | Dirección = comparar índices de la lista (`Thumbnail.kt:517-522`), no el orden aleatorio | Decidir la dirección con el orden real de reproducción (siguiente/anterior según `nextMediaItemIndex`) |
| 2.4 | Primer inicio tras instalar + restaurar: no arranca, tarda, o la barra de tiempo se queda quieta | Tras restaurar se borra `visitorData` (`App.kt:844-869`) y el precalentado del PoToken se salta si aún es nulo (`YTPlayerUtils.kt:309`); la barra lee `currentPosition`=0 mientras resuelve (`AuraPlayer.kt:593-604`) | Esperar a `visitorData` (con tope) antes de la primera resolución y reintentar el precalentado; que la barra no "corra" ni se congele mientras carga. `[NO VERIFICADO]`: reproducirlo en el dispositivo (instalación limpia + copia) |

## Fase 3 — Novedades

| # | Petición | Plan |
|---|---|---|
| 3.1 | Deslizar hacia abajo **siempre** actualiza | El pull-to-refresh existe (`AuraNovedadesScreen.kt:348`) pero delega en WorkManager, que lo cancela (0.1). Al deslizar, ejecutar la búsqueda directamente en primer plano (misma lógica del worker), con indicador hasta que termine, y no tragarse la cancelación |
| 3.2 | Solo de tus suscripciones | Con Spotify escanea solo los artistas que sigues **en Spotify**; los suscritos **en Aura** solo filtran un feed genérico de 50 (`ReleaseRadarWorker.kt:200-248`). Escanear también la discografía de los suscritos en Aura |
| 3.3 | Estrenos reales, acumulativo, se va al escucharlo | La retirada ya existe (visto + reproducido, `DatabaseDao.kt:2564`), pero solo cuenta si el álbum de la canción coincide exactamente. Revisar esa coincidencia; con 3.1 la lista por fin se renueva |

## Fase 4 — Biblioteca, migración, cola

| # | Petición | Estado real | Plan |
|---|---|---|---|
| 4.1 | Artista ▸ «Tu biblioteca»: solo me gusta + descargadas/exportadas | La consulta también mete canciones de cualquier playlist guardada o local (`DatabaseDao.kt:263-285`) | Filtrar a `liked = 1` OR descargada OR archivo local/exportado |
| 4.2 | Amazon Music: «Canciones que te gustan» dice 0 | El 0 está escrito a mano (`AmazonMusicSource.kt:34-39`) porque Amazon no da el total | Contar las canciones al cargar la lista, o mostrar «—» en vez de «0 canciones» mientras no se sepa |
| 4.3 | Cola inteligente con la IA apagada «no sirve» | Con la IA apagada solo filtra por etiquetas y admite canciones dudosas (`ExactStyleGate.kt:617-653`) | Juez local sin IA que aplique las mismas reglas que la IA a las dudosas (género/idioma/energía con los datos que ya tiene la app). `[NO VERIFICADO]`: calidad comparable solo se mide escuchando |

## Fase 5 — TV y plegable

| # | Petición | Estado real | Plan |
|---|---|---|---|
| 5.1 | TV: reproductor a la derecha, explorar más a mano | En TV el panel lateral está apagado a propósito (`MainActivity.kt:1285`) y al reproductor solo se llega bajando hasta el final | Panel del reproductor fijo a la derecha en TV + entrada «Reproduciendo» en la barra lateral |
| 5.2 | QR en la TV que active **la suscripción** y sincronice la biblioteca | El QR solo pasa la sesión de YouTube (`tvlink/`), escondido en Ajustes ▸ Cuentas. La licencia no viaja. La sincronización es otra función aparte | QR en la pantalla de activación de la TV; el móvil (con licencia activa) la autoriza vía Worker y enlaza la sincronización. Necesita 🔒`license/` + cambio en el Worker (despliegue) |
| 5.3 | Diseño de álbumes/canciones/artistas en el plegable abierto | Dos columnas solo si el panel ≥ ~720 dp (`AuraLibraryDetailLayout.kt:34-55`) | **Falta saber qué no te gusta** (ver preguntas) |

## Fase 6 — Nube, letras, ajustes, licencia

| # | Petición | Estado real | Plan |
|---|---|---|---|
| 6.1 | Dropbox da error | Funciona vía rclone con servidor local `127.0.0.1:53682`; si sales de la pantalla o Android mata la app mientras estás en el navegador, el servidor muere y da error (`CloudAccountsViewModel.kt:30-33`) | Mantener vivo el inicio de sesión mientras dura el navegador (servicio en primer plano) |
| 6.2 | «Android» (Google Drive) | **No existe**: solo OneDrive y Dropbox (`CloudLogin.kt:23-25`) | Implementarlo requiere un ID de cliente OAuth de Google de **tu** cuenta de Google Cloud |
| 6.3 | Karaoke de «limusic» + sus proveedores de letras | Aura ya tiene 10 proveedores y estilo Karaoke palabra por palabra. «limusic» no aparece en el repo | Necesito el enlace exacto de ese proyecto y comprobar su licencia (sin licencia compatible no se copia nada) |
| 6.4 | Borrar ajustes que no hacen nada (código y pantalla) | Candidatos comprobados: `ShowAudioFallbackToastKey`, `DensityScaleKey` (se escriben, nadie los lee); 8 claves declaradas sin uso; ajustes que solo afectan a la interfaz clásica | Lista cerrada para que elijas (ver preguntas) |
| 6.5 | Fin de la prueba: sigue sonando por la barra de notificaciones; reinstalar no debe resetear | La licencia **solo bloquea la pantalla** (`MainActivity.kt:789`); notificación, Bluetooth, Android Auto y widgets no la miran (`MusicService`, `MediaLibrarySessionCallback`). La reinstalación ya recupera la fecha de inicio desde el Worker por `ANDROID_ID` | Bloquear reproducción y sesión de medios (fuera de 🔒, leyendo el estado) cuando la prueba ha terminado. Endurecer el Worker (límite de peticiones a `/demo`) requiere despliegue |

## Fase 7 — Verificación y beta

1. Cada fase: `assembleUniversalFossDebug` + tests en CI (aquí no hay Android SDK) y revisión con ojos frescos.
2. Revisar `REGRESSION_REGISTRY.md` por cada archivo compartido tocado.
3. Beta de prueba: APK con `test-build.yml` (no crea release ni avisa a nadie) o tag `v2.0.69-beta22`, **solo con tu confirmación en ese momento**.

---

## Informe: ¿son óptimas tus transiciones?

Tu configuración (fundido 5 s, curva «Cruce natural» equal-power que termina al 85 %, sin fundido dentro de
un mismo álbum en orden) es la recomendada para escucha general: la curva equal-power mantiene el volumen
percibido constante (sin hueco ni subida a mitad del cruce), y 5–6 s es el rango habitual de los
reproductores comerciales. Recomendación: **dejarla igual** y activar «Sin pausas en álbumes» si no lo está
(para discos en directo o conceptuales, donde un fundido rompe la continuidad). Esto es una recomendación de
criterio, no una medición.
