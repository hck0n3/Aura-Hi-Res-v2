# aura-edge — Worker «edge» de Aura Hi-Res

Tres funciones del plan (`docs/PLAN_WORKER_9_FUNCIONES.md`): **1** interruptores remotos y avisos, **2** vigilante de YouTube, **8** diagnóstico con un toque. Sin cuentas ni identificadores de usuario. **Nunca** manda código a los móviles: un interruptor solo apaga o enciende código que la app ya tiene.

## Desplegar (una vez)
```
cd docs/worker/edge
npm install
npx wrangler kv namespace create EDGE        # pega el id en wrangler.toml
npm run keygen                               # imprime la clave PRIVADA y la PÚBLICA
npx wrangler secret put SIGNING_KEY          # pega la PRIVADA
npx wrangler secret put ADMIN_TOKEN          # una cadena larga que solo tú sabes
npx wrangler deploy
```
La clave **pública** va a la app (`EDGE_PUBLIC_KEY` en `edge/EdgeConfig.kt`; para probar, se puede pegar en Ajustes ▸ Servicios Aura). La privada no se commitea nunca.

## Rutas
| Ruta | Quién | Qué |
|---|---|---|
| `GET /v1/pubkey` | cualquiera | la clave pública de verificación |
| `POST /v1/admin/test-alert` | tú | manda un aviso de prueba |
| `GET /v1/config` | la app | `{payload, sig}`; la app verifica `sig` (ECDSA P-256) y descarta lo que no verifique. `ETag`, 304. |
| `PUT /v1/admin/config` | tú (`Authorization: Bearer ADMIN_TOKEN`) | `{flags:{letras:false}, notice:{id,titulo,texto,hasta}, minVersion}`. Solo se guardan los flags de la lista cerrada. |
| `POST /v1/diag` | la app, **solo si el usuario pulsa «Enviar registro»** | cuerpo ≤ 1 MB, 7 días, 6 por IP y hora → `{code}` |
| `GET /v1/diag/<code>` | tú | el registro |
| cron `*/30` | — | mira si YouTube cambió el id del reproductor y avisa **una vez** por correo; con una GitHub App (o `GH_DISPATCH_TOKEN`), además arranca el robot «Player autoheal» de GitHub |

Ejemplo para apagar una función sin publicar versión:
```
curl -X PUT https://TU-WORKER/v1/admin/config -H "Authorization: Bearer $ADMIN_TOKEN" \
  -d '{"flags":{"letras":false},"notice":{"id":"mant-1","titulo":"Aviso","texto":"Mantenimiento esta noche","hasta":0}}'
```
Flags válidos: `cola_inteligente, portadas_animadas, pedir_musica, letras, sync_dispositivos, sync_biblioteca, radar_lanzamientos, copia_nube`. **La reproducción y la licencia no tienen flag.**

## Arrancar el robot de auto-reparación cada 30 minutos (fila 1202)
El cron de GitHub ejecuta «Player autoheal» muy de vez en cuando (5 veces en 3 días); este Worker lo arranca cada 30 minutos
con `workflow_dispatch`. El cron de GitHub se queda de respaldo. Sin credenciales, el Worker no hace nada nuevo.

**Qué puede hacer de verdad la credencial del Worker.** El permiso «Actions: escribir» no sube código ni crea etiquetas, pero
sí deja **arrancar cualquier workflow** del repositorio, también `gradle.yml` (que publica betas y versiones estables) y
`player-publish.yml` (el «Publicar» manual de `player_configs.json`). Por eso hay dos formas de darle acceso, y no valen lo mismo:

| | GitHub App (recomendada) | Token personal `GH_DISPATCH_TOKEN` (solo si no hay App) |
|---|---|---|
| Quién aparece como autor de la ejecución | `<nombre-de-la-app>[bot]` | **tú** |
| ¿Puede «Publicar» `player_configs.json` a mano? | **No**: `scripts/player_publish.py` de `main` (el que ejecutan **todas** las copias del workflow, también las de ramas viejas) rechaza a quien no seas tú, y exige el yt-dlp de referencia fijado | **Sí**: actúa como tú |
| ¿Puede sacar una versión **estable** nueva? | **No**: una estable solo sale desde `main`, y el `gradle.yml` de `main` exige que la lances tú | **Sí** |
| ¿Puede sacar una **beta**? | Desde `main`, **no**. Desde una rama o etiqueta **vieja**, **sí** (ver «Riesgo que queda» abajo) | **Sí** |
| Duración del acceso | una hora; el Worker pide uno nuevo en cada ejecución | lo que le pongas de caducidad |
| Si se filtrara | borras la clave en la página de la App (o desinstalas la App) | lo borras en la página de tokens |

> La comprobación «solo el dueño» de `gradle.yml`, `player-publish.yml` y `scripts/player_publish.py` llega a `main` **solo cuando el dueño lo ordene**
> (como cualquier cambio a `main`). Hasta entonces no está activa, así que **no pongas ninguna credencial al Worker antes de
> ese merge**.

**Riesgo que queda con la App (no se puede cerrar desde aquí).** GitHub ejecuta la copia de `gradle.yml` **de la rama o
etiqueta que se nombra** al lanzarlo, y las ramas y etiquetas viejas tienen la copia antigua, sin la comprobación «solo el
dueño». Quien robara la clave de la App podría lanzar `gradle.yml` en una de ellas: con `beta_tag` sale una **prerelease**
(que la app ofrece a quien tenga activado el canal beta), y lanzándolo sobre una etiqueta vieja `v*` se vuelve a ejecutar la
release de **esa misma versión**. En los dos casos solo puede **recompilar código que ya está en el repositorio**, firmado con
nuestra clave y con su número de versión viejo (Android no deja instalar una versión más vieja encima de una más nueva); **no**
puede meter código nuevo, ni crear una estable nueva (eso exige `main`, y `main` tiene la comprobación), ni publicar
`player_configs.json` (lo impide el script). Cómo reducirlo:
- **Borrar las ramas remotas viejas que ya no se usan** (hay decenas con copias antiguas de los workflows). Es decisión tuya:
  ningún agente borra ramas sin tu permiso. Las etiquetas `v*` no se borran (son las releases publicadas).
- Si la clave se filtrara: *Generate a private key* nueva y **borrar la vieja** en la página de la App (o desinstalarla). Con
  eso se corta todo al instante.

### Con una GitHub App (recomendado)
1. **Crear la App**: tu foto ▸ *Settings* ▸ *Developer settings* ▸ *GitHub Apps* ▸ *New GitHub App*.
   - *GitHub App name*: el que quieras (p. ej. `aura-autoheal-hck0n3`). *Homepage URL*: la del repositorio.
   - *Webhook*: **desmarca** *Active* (no hace falta).
   - *Repository permissions* ▸ **Actions: Read and write**. Nada más (GitHub añade solo *Metadata: Read-only*).
   - *Where can this GitHub App be installed?*: **Only on this account**. ▸ *Create GitHub App*.
   - Apunta el **App ID** que aparece arriba.
2. **La clave**: en la misma página, *Private keys* ▸ *Generate a private key*. Se descarga un `.pem`. Sirve tal cual (el Worker
   entiende el formato `BEGIN RSA PRIVATE KEY` que da GitHub). Guárdalo fuera del repositorio.
3. **Instalarla solo aquí**: menú de la App ▸ *Install App* ▸ tu cuenta ▸ **Only select repositories** ▸ `Aura-Hi-Res-v2` ▸
   *Install*. El número del final de la URL de esa página (`…/installations/<número>`) es el *installation id* (opcional:
   sin él, el Worker lo pregunta a GitHub en cada ejecución).
4. **Guardar los secretos y desplegar**, desde tu copia local (la que tiene el id real de KV en `wrangler.toml`; no lo
   cambies por el del repo), **después** de que estos cambios estén en `main`:
   ```
   cd docs/worker/edge
   # trae solo el código nuevo, sin tocar tu wrangler.toml:
   git fetch origin && git checkout origin/main -- src/index.js test/edge.test.mjs
   npm test                                                        # debe terminar con «fail 0»
   npx wrangler secret put GH_APP_ID                               # el App ID del paso 1
   Get-Content ruta\a\la-clave.pem -Raw | npx wrangler secret put GH_APP_PRIVATE_KEY   # PowerShell (en Linux: < la-clave.pem)
   npx wrangler secret put GH_APP_INSTALLATION_ID                  # opcional, el número del paso 3
   npx wrangler deploy
   ```
   La clave va **por tubería** desde el archivo (no pegada a mano: son muchas líneas). Si antes tenías `GH_DISPATCH_TOKEN`,
   bórralo: `npx wrangler secret delete GH_DISPATCH_TOKEN` (con la App puesta ya no se usa).

### Con un token personal (solo si no puedes usar la App)
Tu foto ▸ *Settings* ▸ *Developer settings* ▸ *Personal access tokens* ▸ *Fine-grained tokens* ▸ *Generate new token*.
*Resource owner*: `hck0n3`. *Repository access*: *Only select repositories* ▸ `Aura-Hi-Res-v2`. *Permissions* ▸
**Actions: Read and write** y nada más. Ponle caducidad. Después `npx wrangler secret put GH_DISPATCH_TOKEN` y
`npx wrangler deploy`. **Recuerda lo de la tabla:** quien tenga ese token puede lanzar una versión estable en tu nombre.

### Comprobarlo y volver atrás
- En GitHub ▸ *Actions* ▸ *Player autoheal* debe aparecer una ejecución nueva en la siguiente media hora, con
  `source = cloudflare` (lanzada por `<app>[bot]` con la App, o por ti con el token). El workflow tiene que estar ya en `main`
  (GitHub solo arranca workflows de la rama principal).
- Si GitHub rechaza la credencial (caducada, borrada, App sin instalar), el Worker lo guarda en KV (`autoheal:last-failure`) y
  te avisa por el mismo canal que el vigilante (Telegram, correo o ntfy) **como mucho una vez al día**.
- **Volver atrás**: `npx wrangler rollback` (vuelve a la versión anterior del Worker), o borrar los secretos
  (`npx wrangler secret delete GH_APP_PRIVATE_KEY` / `GH_DISPATCH_TOKEN`): el Worker sigue igual y deja de arrancar el robot.

El Worker sigue sin resolver canciones y sin mandar código a los móviles: solo pide a GitHub que ejecute un workflow que ya
existe. Para apagar el robot sin tocar el Worker: variable `AUTOHEAL_ENABLED` = `false` (también `off`, `0`, `no`, `falso`) en
GitHub ▸ *Settings* ▸ *Secrets and variables* ▸ *Actions* ▸ *Variables* (ver la fila 1202).

## Aviso del vigilante por Telegram (recomendado)
Crea un bot con `@BotFather` (`/newbot`), escríbele un mensaje, y guarda `TELEGRAM_TOKEN` y `TELEGRAM_CHAT` (tu id de chat) con `npx wrangler secret put`. `POST /v1/admin/test-alert` debe responder `"sent":true` y llegarte el mensaje al móvil.

## Correo del vigilante (alternativas)
Sin dominio (lo normal): **ntfy.sh**. `npx wrangler secret put NTFY_TOPIC` con una cadena larga y aleatoria (el tema ES el secreto) y vuelve a desplegar; ntfy reenvía el aviso por correo a `aurahires@gmail.com`. Para comprobarlo: `curl.exe -X POST https://TU-WORKER/v1/admin/test-alert -H "Authorization: Bearer $t"` debe responder `{"sent":true}` y llegar un correo. Con dominio propio, la alternativa es Cloudflare Email Routing (`[[send_email]]` y `ALERT_FROM` en `wrangler.toml`). Sin ninguna de las dos el cambio queda pendiente y se reintenta (no se pierde).

## Clave pública
`GET /v1/pubkey` devuelve la mitad pública de `SIGNING_KEY` (la que va en `EDGE_PUBLIC_KEY`). Es pública por naturaleza.

## Fase C — cachés compartidas
| Ruta | Quién | Qué |
|---|---|---|
| `GET /v1/tags?artist=` | la app | etiquetas de Last.fm del artista: de KV (30 días) o **una** consulta a Last.fm para todos. Solo viaja el nombre del artista. Tope global de 200 consultas nuevas por hora. Necesita el secreto `LASTFM_KEY` (tu clave de la API de Last.fm: `npx wrangler secret put LASTFM_KEY`). |
| `GET /v1/canvas?k=` | la app | portada animada ya encontrada para `al\|artista\|album` (7 días) o `{miss:true}` |
| `PUT /v1/canvas` | la app, solo cuando su cadena **encontró** una | se guarda si el vídeo es `https` de un dominio conocido (apple/mzstatic/tidal/monochrome/boidu) y la portada es **del álbum de esa clave**; la primera respuesta gana; tope 300 escrituras por hora |

Sin respuesta del Worker, la app sigue con su cadena de siempre: estas cachés solo ahorran peticiones y calor.

## Fase D — copia de seguridad cifrada
| Ruta | Qué |
|---|---|
| `PUT /v1/backup/<id>` | guarda una copia (≤ 24 MB, empieza por `AURAB1`); se conservan las **3** últimas y las anteriores se borran de verdad; tope de 60 escrituras por hora |
| `GET /v1/backup/<id>` (`?n=`) / `/list` | la última (o la n) / el índice (tamaño y fecha) |
| `DELETE /v1/backup/<id>` | borra todas las copias de ese id |

`<id>` = SHA-256 de un secreto que solo tiene el usuario (su código de emparejamiento, o licencia + correo) con prefijo propio: no revela el secreto y **no es** el id de la sala de sincronización. La app cifra el ZIP en el móvil (AES-256-GCM, clave PBKDF2 del mismo secreto): el Worker solo guarda bytes que no puede leer. Guarda en **R2** si enlazas un bucket como `BACKUPS` (`[[r2_buckets]] binding = "BACKUPS"` en `wrangler.toml`) y en **KV** si no; la app no cambia.

## Privacidad
Se guarda: la configuración que tú pones, los registros que el usuario decide enviar (7 días) y el último id del reproductor de YouTube. No se guarda IP (solo un contador por hash de IP durante una hora).

## Pruebas
`npm test` (workerd real vía Miniflare). También corren en CI.
