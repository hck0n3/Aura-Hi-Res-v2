# Worker de licencias (`round-math-d64e`)

`worker.js` es todo el Worker: `/verify` (licencias), `/demo` (prueba gratis) y `/ai` (IA sin clave). Las apps publicadas lo usan
tal cual, así que sus respuestas no pueden cambiar de forma.

## Probar

```bash
cd docs/worker/license-test && npm install && npm test
```

## Desplegar (solo con la orden del dueño en ese momento)

1. Comparar lo publicado con lo que se cree publicado, y guardar una copia.
2. `cd docs/worker && npx wrangler@4 deploy --dry-run` y revisar que salen `LICENSES`, `AI`, `GATE` y `LIMITER`.
3. `npx wrangler@4 deploy`. `keep_vars` conserva `PRODUCT_ID` y `MAX_DEVICES`; los secretos no se tocan.
4. Comprobar `/verify` con una clave falsa (`invalid`) y con un equipo ya activado.

## Volver atrás

La primera vez que se despliega la clase `Gate`, Cloudflare ya no deja usar `wrangler rollback` a una versión anterior. Dos salidas:

- **Apagar solo lo nuevo:** quitar de `wrangler.toml` los bloques `durable_objects.bindings` y `ratelimits` (dejando `migrations`) y
  desplegar. Sin ellos el Worker cuenta como antes de que existieran.
- **Volver al código anterior:** desplegar el `worker.js` anterior con una última línea `export class Gate {}` y este `wrangler.toml`.

## Qué limita

| Qué | Límite | Si falla el contador |
|---|---|---|
| Equipos de una licencia | de uno en uno, por `Gate` | entra como antes, sin turno |
| IA | 30 al día por red, 8192 tokens, 128 KB | contador antiguo en KV |
| Pruebas gratis nuevas | 10 al día por grupo de redes (1024 grupos: no se guarda la dirección), 300 al día en total | se permite |
| Todo | 30 por minuto por red y ruta (aproximado) | se permite |
