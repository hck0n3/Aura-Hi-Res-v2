# AGENTS.md — instrucciones para agentes de IA

> Este archivo está en español a propósito: el dueño del proyecto debe poder auditar sus reglas, y el
> documento más importante al que apunta (`docs/REGRESSION_REGISTRY.md`) también lo está. El **código,
> los commits y los mensajes de error siguen en inglés**.

---

## Qué es este proyecto

**Aura Hi-Res v2** — reproductor de música Hi-Res para Android (Kotlin + Compose, Gradle multi-módulo).
Es una **app de pago con beta privada**: el dueño es también el usuario que reporta los fallos, y las notas
de versión (`RELEASE_INFO.md`) se escriben para que las lea él y sus usuarios, no para otros desarrolladores.

Este repo (`hck0n3/Aura-Hi-Res-v2`) es la **identidad nueva** creada el 2026-08-25 por decisión del dueño
para cerrar el HALLAZGO-008: el certificado de release antiguo (`CN=JR MUSIC PRO`) quedó marcado por
YouTube y ningún build firmado con él resolvía streams. La v2 firma con una **keystore nueva y dedicada**
(`CN=Aura Hi-Res v2`, alias `aurav2`). El `applicationId` es `iad1tya.aura.music` y la app se instala al
lado de la anterior. La app publicada anterior (`iad1tya.echo.music`, repo `hck0n3/Aura-Hi-Res-Player`)
está **CONGELADA**: no recibe más actualizaciones ni tags; su canal de auto-reparación
(`player_configs.json` en la rama main de ESE repo) sigue vivo para sus usuarios.

El código vive en `com.music.echo` y el root project de Gradle se llama `echomusic`: es herencia del fork
del que salió, no un despiste. No lo "arregles".

---

## Antes de tocar código — reglas duras

**0. Todo cambio de código se hace con la skill `cirujano`** (`.claude/skills/cirujano/SKILL.md`), sin
excepciones: arreglos, cambios pequeños y funciones nuevas.

**1. `docs/REGRESSION_REGISTRY.md` es lectura obligatoria.** Registra 30+ fallos reportados con su causa raíz
real y el archivo:línea que hace de guardián. Antes de dar por bueno un cambio, verifica —leyendo o
grepeando el código, no solo compilando— que no revierte ninguno. Los archivos compartidos son la fuente #1
de regresiones: `MusicService.kt`, `Player.kt`, `App.kt`, `utils/Utils.kt`, `Lyrics.kt`, `YTPlayerUtils.kt`,
`BackupRestoreViewModel.kt`, `HomeScreen.kt`, `ArtistItemsViewModel.kt`, `Thumbnail.kt`.

**2. "Compila y parece correcto" NO es un arreglo.** Este proyecto ya acumula cinco placebos que llegaron a
darse por buenos. Traza todo arreglo hasta el efecto que el usuario percibe: ¿ese código se ejecuta?, ¿en su
dispositivo y su configuración?, ¿el valor llega hasta lo que produce el efecto?, ¿hay un gate o un valor por
defecto que lo anule?

**3. Confirma que el fallo reportado es real** —que se reproduce en el código actual, o que ya estaba
arreglado— antes de cambiar nada.

**4. Loguear no es solo logcat.** `utils/AppLogger.kt` persiste todo lo de nivel `INFO` o superior a
`filesDir/logs/app.log`, que es **el archivo que el usuario comparte** desde Ajustes ▸ Registros. Antes de
loguear una variable: ¿contiene datos del usuario (títulos, artistas, IDs, cuerpos de respuesta, cookies)?
Si la respuesta es sí, no se loguea.
**Excepción permitida por el dueño (2026-11-22, auditoría F-002):** el **id del vídeo/canción de YouTube y el
id de una lista o de su contexto** (`PL:<id>`, `AL:<id>`…) **sí** pueden ir a `INFO`/`WARN`: sin ellos no se
puede diagnosticar «esta canción no suena» desde el log compartido (fila #305). Siguen prohibidos los
títulos, artistas, nombres de listas, cuerpos de respuesta, URLs con su query (llevan `sig`/`pot`), cookies,
tokens, el correo y la clave de licencia.

**5. Antes de tocar la interfaz, lee `docs/UI_INVENTORY.md`.** Enumera todo lo que la app expone hoy. Lo que
no aparezca en el diseño nuevo y esté en esa lista, se habrá perdido en silencio. **Ocultar también es perder.**

**6. Zonas que no se tocan salvo petición explícita:**
- El **ecualizador** y el motor **Superpowered** (`eq/`, `app/src/main/cpp/`) — solo para mejorarlos, y solo
  si te lo piden.
- El paquete **`license/`** — la puerta de suscripción, el periodo de gracia, la master key y el Worker.
  Todo cambio debe dejar intactos el modo demo, la licencia y la suscripción.

**7. Verifica siempre el impacto en calentamiento y batería.** Es un criterio permanente de calidad, no una
consideración opcional: nada que muestree la pantalla o la red en cada fotograma mientras suena música.

---

## Cómo compilar

Requisitos: **JDK 21** (`jvmToolchain(21)`; `gradle/gradle-daemon-jvm.properties` ya fija el toolchain, así
que no hace falta tocar `JAVA_HOME`), Android SDK con **platform 36**, **build-tools 36**,
**NDK 27.0.12077973** y **CMake 3.22.1**. El `sdk.dir` va en `local.properties`, que no se commitea.

```bash
./gradlew assembleUniversalFossDebug      # sabor por defecto, sin Google Play Services
./gradlew assembleUniversalGmsDebug       # con Cast y Crashlytics
./gradlew assembleUniversalFossDebug -Pnosub=true   # sin la puerta de suscripción
```

`-Pnosub=true` compila con otro `applicationId` (`iad1tya.aura.music.dev`), así que se instala **al lado** de
la app real sin pisarla. Nunca se publica.

### Trampas conocidas de este repo

- **`./gradlew … | tail` devuelve el código de salida de `tail`, no el de Gradle.** Un fallo de compilación
  *parece verde*. Comprueba `PIPESTATUS[0]` o busca `BUILD SUCCESSFUL` en la salida.
- **"Unable to delete … classes.jar" o "Unable to delete directory"** casi nunca es un problema de código:
  suelen ser daemons de Gradle solapados (`./gradlew --stop` y reintentar) o permisos heredados de otro
  perfil de Windows sobre las carpetas `build/`.
- **`google-services.json` no existe, y es correcto.** La app publicada no lleva Firebase. Añadirlo cambia lo
  que la app hace en tiempo de ejecución; no lo hagas por iniciativa propia.

---

## Publicar — el tag decide quién recibe la actualización

El actualizador de la app consulta `releases/latest` de GitHub, que **excluye las prereleases**. El CI
(`.github/workflows/gradle.yml`) marca como prerelease cualquier tag que contenga `-beta` o `-test`:

| Tag | Quién la recibe |
|---|---|
| `v2.0.1-beta1` | **Solo el dueño**, entrando a la página de releases. |
| `v2.0.1` | **Todos los usuarios**, por el actualizador dentro de la app. |

> ### ⛔ Nunca publiques sin permiso explícito del dueño.
> Compilar y dejar el trabajo listo es correcto. Ejecutar `git push` de un tag **no lo es** salvo que él lo
> pida en ese momento. Es la única acción de todo el repositorio que llega a los móviles de terceros.
>
> **ORDEN PERMANENTE DEL DUEÑO (2026-09-15), literal:** *«siempre espera, para la próxima pide confirmación
> antes de publicar para todos, porque todos los cambios que pida de ahora en adelante solo los manejaremos
> en privado hasta que yo dé la orden de publicar»*. Es decir, **por defecto NADA llega a los usuarios**: el
> trabajo vive en su rama, con sus commits y, como mucho, un APK de prueba (`test-build.yml`, que no crea
> release ni avisa a nadie).
>
> **Ojo con la palabra «privado»: este repositorio es PÚBLICO** (comprobado 2026-09-15). Una rama pusheada y
> sus commits los ve cualquiera; lo que la orden protege es que el cambio **no llegue a los móviles de los
> usuarios**, no que sea invisible. Si alguna vez hace falta lo segundo, es una decisión del dueño (repo a
> privado), no algo que un agente resuelva por su cuenta.
>
> Requieren que él lo pida **en ese momento y con esas palabras**:
> - `git merge`/push a **`main`** y push de cualquier **tag** `v*` (el tag estable llega por el actualizador
>   a todos los usuarios; incluso un `-beta` publica una página de release);
> - lanzar **`gradle.yml`** (Android Build & Sign), que crea la release y manda los avisos;
> - publicar `player_configs.json` en `main`, que la app lee **en vivo** para todos los usuarios;
> - abrir un pull request, que es visible fuera.
>
> Pedir permiso no es una formalidad: si la respuesta no ha llegado, el trabajo se queda en la rama y se le
> dice al dueño qué está listo y esperando.
>
> **DELEGACIÓN DEL DUEÑO (2026-11-23), literal:** *«todo esto lo puedes hacer por tu parte sin necesidad mía»*,
> sobre «decidir cuándo sale cada beta», «subir los dos servidores a Cloudflare» y «las fases grandes del plan».
> Desde entonces, y solo para eso:
> - el agente puede lanzar **betas privadas** (`gradle.yml` con `beta_tag` que contenga `-beta`, que sale como
>   prerelease y solo le llega al dueño) cuando `unit-tests.yml` esté en verde sobre ese commit y las revisiones con
>   ojos frescos no tengan defectos confirmados abiertos; siempre subiendo `versionCode` y con `RELEASE_INFO.md` al día;
> - el agente puede **desplegar los Workers** `docs/worker/rooms` y `docs/worker/sync` cuando sus tests pasen y la
>   compatibilidad con apps antiguas esté comprobada, con un plan para volver atrás (`wrangler rollback`);
> - el agente puede ejecutar las fases de `docs/plan/PLAN_TODO_EN_UNO.md` (incluida la dependencia de rclone de la
>   fase 5) sin pedir permiso fase a fase.
>
> Siguen necesitando su orden en ese momento: las **versiones estables** (tag `vX.Y.Z` sin `-beta`), el push o merge
> a `main`, `player_configs.json` en `main` (salvo lo que publica el robot con la autorización de abajo) y los pull requests. Y el candado de `.claude/hooks/protect-zones.sh`
> solo lo abre él a mano: un agente nunca lo desactiva ni lo rodea (tampoco editando esas zonas por la API de GitHub).
>
> **AUTORIZACIÓN PERMANENTE DEL DUEÑO (2026-12-14), literal: «AUTORIZO TODO ESTO»**, sobre esta lista que se le
> presentó para que Aura se auto-repare cuando YouTube rota su reproductor:
> 1. que el **robot** (`player-autoheal.yml`) publique él solo `player_configs.json` en `main`, **solo si** pasa la
>    comprobación, con un **interruptor** para apagarlo, **vuelta atrás automática** si la entrada publicada falla, y
>    **aviso por Telegram**;
> 2. comprobación de verdad: publica solo si **suenan 2 canciones reales** (petición con rango, respuesta 206) y si
>    **coincide con lo que da yt-dlp** (EJS);
> 3. que el robot **arranque cada 30 minutos desde el Worker de Cloudflare**, sin depender del cron de GitHub;
> 4. en la app: aceptar de las listas ajenas (SimpMusic, Faraday) **solo lo que tenga la forma esperada**, y **firmar**
>    el archivo de configuración para que no se pueda falsificar (sale en una beta);
> 5. un robot que **actualice el resolvedor de yt-dlp (EJS)** cuando publiquen versión nueva y **prepare una beta
>    privada** para el dueño;
> 6. un **segundo motor de JavaScript** para móviles con WebView viejo (caso Huawei).
>
> Esto **solo** cubre `player_configs.json` publicado por ese robot con esas condiciones, y las betas privadas del punto 5.
> Un agente sigue sin escribir a mano en `main`; los cambios al propio flujo del robot llegan a `main` con la orden del
> dueño como cualquier otro push a `main`. Sigue prohibido: resolver canciones en un servidor propio y mandar código
> nuevo a los móviles a distancia (regla del Worker `docs/worker/edge`). La regla absoluta de abajo no cambia: **jamás
> valores adivinados**.

Antes de una versión estable, comprueba:

1. `versionName` sin `-beta`, y `versionCode` incrementado (es monótono, nunca por debajo de 955).
2. `RELEASE_INFO.md` cuenta **todo lo que el usuario va a recibir**. Si hay varias betas acumuladas desde la
   última estable, hay que fusionarlas o esa parte llega en silencio. La **línea 1 es el título** de la
   release y de la línea 3 en adelante es el cuerpo.
3. El CI genera `changelog.json` recogiendo **solo los títulos `##` y las viñetas `-`**. La prosa suelta no
   llega a la pantalla de novedades de la app: lo importante va en viñetas.
   **ORDEN DEL DUEÑO (2026-12-04), para toda actualización (beta o estable):** las notas van **lo más
   resumidas posible, en palabras que entienda cualquier usuario y con todas las novedades enumeradas**
   (`- 1. **Nombre:** una línea.`), agrupadas bajo títulos `##`. Nada de detalles técnicos. Modelo: la
   sección de la 2.0.69-beta41.
   **ORDEN DEL DUEÑO (2026-12-13):** *«cada beta [debe dar] la información a los usuarios resumida en listado
   en lengua natural que todo mundo pueda entender»*, y después: *«en las betas infórmame por separado qué hizo
   cada beta; solo en las actualizaciones estables quiero el listado más resumido y compacto de cambios, porque
   cuando actualizo hay tantos que el usuario no se da abasto para leer»*. Por tanto:
   - **Beta:** una sección `## Beta N` por cada beta desde la última estable, la más nueva arriba
     (`## Beta N — lo nuevo`), cada una solo con lo que trajo ESA beta, numerada desde 1.
   - **Estable:** se sustituyen las secciones por beta por **un único listado corto y compacto** (pocos `##`,
     unas 10–12 viñetas en total, una línea cada una) que fusione todo lo que llega a los usuarios.
4. El registro de regresiones (regla 1).
5. Ejecutar `.\scripts\pre-publish-check.ps1 -Build` (Windows) o `./scripts/pre-publish-check.sh --build`
   (Linux/CI). Debe terminar en **READY**; cualquier **FAIL** bloquea la publicación (secretos GitHub,
   clave Superpowered, certificado `CN=Aura Hi-Res v2`, coincidencia con el APK publicado).
6. **⛔ Publicar solo si GitHub está todo en verde.** Tras el push a `main`, esperar a que
   **Android Build & Sign** y **CodeQL Advanced** (y cualquier otro check del commit) terminen en
   `success`. Solo entonces crear/pushear el tag estable `vX.Y.Z` (sin `-beta`). Si algo está rojo o
   en curso, **no** taggear: corregir y reintentar. El agente debe verificar el estado de Actions
   aquí (API o badges) antes de publicar — no basta con “compila en local”.

### PC nueva o disco formateado (Windows)

Antes de formatear: `.\scripts\backup-dev-secrets.ps1` (copia keystore + `local.properties` a
`%USERPROFILE%\AuraHiResDevBackup`). En la máquina nueva, tras clonar: `.\scripts\setup-dev-environment.ps1`.

### La firma, que es lo que puede dejar a todos sin actualizar

Si el secret `RELEASE_KEYSTORE_BASE64` faltara, el CI **genera una keystore desechable en silencio** y la
build sale verde igualmente. Los usuarios recibirían "aplicación no instalada" y la única salida sería
desinstalar, perdiendo sus datos. Se distinguen de un vistazo: la de emergencia usa `CN=AURA-V2-EMERGENCY`;
la buena es `CN=Aura Hi-Res v2` (alias `aurav2`). Comprobación sobre cualquier APK publicado:

```bash
apksigner verify --print-certs <apk>
```

**Historia que no se repite (HALLAZGO-008):** la keystore antigua `CN=JR MUSIC PRO` quedó marcada por
YouTube y ningún build firmado con ella resolvía streams. Por eso existe la v2 con keystore nueva. Regla
permanente: **antes de publicar cualquier versión estable de la v2, el dueño debe haber confirmado en su
dispositivo que el certificado vigente resuelve streams** (una keystore nueva se prueba con reproducción
real, nunca se asume limpia). Si algún día una keystore vuelve a quedar marcada, la salida es otra
identidad nueva — jamás firmar un release con la keystore de debug.

### Arreglar la reproducción sin publicar una versión

Cuando YouTube rota su player, `sig`/`n` dejan de deobfuscarse y algunos streams no resuelven. La vía rápida
es publicar la config del player nuevo en `player_configs.json` de la rama `main`: la app la lee en vivo y se
auto-repara para todos, sin actualización. **Regla absoluta: jamás publicar valores adivinados** —solo
verificados ejecutando el `base.js` real—, porque romperían más de lo que arreglan.
Una edición a mano de `player_configs.json` debe volver a firmarlo o borrar `player_configs.json.sig` en el mismo
commit (`scripts/update_youtube_cipher.py` ya lo hace; fila 1203).

---

## Secretos

- `local.properties` (gitignored) lleva `sdk.dir` y `SUPERPOWERED_LICENSE_KEY`.
- `app/keystore/` (gitignored) lleva la keystore de release y sus credenciales.
- Nada de eso se commitea, se pega en un changelog, ni se escribe en un log.
- Las claves de Last.fm, Tidal y Qobuz embebidas en `app/build.gradle.kts` son deliberadas y están
  documentadas ahí mismo: son públicas por diseño. No las trates como una filtración ni las "arregles".
