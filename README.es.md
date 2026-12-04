<p align="center">
  <img src="docs/media/icon.png" width="96" alt="Ícono de Kod Field">
</p>

<h1 align="center">Kod Field</h1>

<p align="center">
  <b>Planificá trabajos y hacelos en el lugar, aunque no haya señal.</b><br>
  Una app de trabajos para pequeños negocios de oficios: el dueño arma el día, los técnicos hacen los trabajos desde el teléfono y el cliente recibe un link de seguimiento en vivo y un informe en PDF.
</p>

<p align="center">
  <a href="https://github.com/zxkodas/KodField/releases/latest"><img src="https://img.shields.io/github/v/release/zxkodas/KodField?label=release&color=2A5BB5" alt="Latest release"></a>
  <a href="https://github.com/zxkodas/KodField/actions/workflows/ci.yml"><img src="https://github.com/zxkodas/KodField/actions/workflows/ci.yml/badge.svg" alt="CI"></a>
  <img src="https://img.shields.io/badge/Android-8.0%2B-34A853?logo=android&logoColor=white" alt="Android 8.0+">
  <img src="https://img.shields.io/badge/Kotlin-Multiplatform-7F52FF?logo=kotlin&logoColor=white" alt="Kotlin Multiplatform">
  <img src="https://img.shields.io/badge/Compose-Multiplatform-4285F4?logo=jetpackcompose&logoColor=white" alt="Compose Multiplatform">
  <img src="https://img.shields.io/badge/Supabase-Postgres%20%2B%20Realtime-3FCF8E?logo=supabase&logoColor=white" alt="Supabase">
  <a href="LICENSE"><img src="https://img.shields.io/badge/license-MIT-blue" alt="MIT license"></a>
</p>

<p align="center">
  <a href="https://github.com/zxkodas/KodField/releases/latest"><b>Descargá el APK</b></a> ·
  <a href="#probala-en-un-minuto"><b>Probá la demo</b></a> ·
  <a href="#cómo-funciona">Cómo funciona</a> ·
  <a href="README.md">English</a>
</p>

<p align="center">
  <img src="docs/media/es/01-jobs-list.png" width="240" alt="Panel del dueño: los trabajos de hoy con su estado y la línea de ahora">
  <img src="docs/media/es/14-worker-today.png" width="240" alt="El día del técnico: el trabajo actual destacado con su próximo paso">
  <img src="docs/media/es/03-job-detail.png" width="240" alt="Detalle del trabajo: horario, estado, cliente y lista de pasos">
</p>

## Probala en un minuto

1. Descargá `KodField-x.y.z.apk` del [último release](https://github.com/zxkodas/KodField/releases/latest) y abrilo en un teléfono Android (si te lo pide, permití instalar desde el navegador).
2. Abrí Kod Field y tocá **Probar la demo**. Sin cuenta y sin mail.
3. Sos el dueño de un negocio de ejemplo con un día completo de trabajos. En la pestaña **Equipo** tocá **Pasar a la vista de técnico** para ver el mismo día del lado del técnico.

La demo es solo tuya y se borra a la semana.

## El problema

Los negocios chicos de aire acondicionado, plomería o electricidad funcionan con WhatsApp y papel. El dueño no sabe cómo viene el día, los técnicos vuelven a escribir los mismos datos, el cliente pregunta "¿a qué hora vienen?" y la prueba del trabajo (fotos, firma, qué se hizo) se pierde en un chat.

## Qué hice

| Lo que piden los clientes | Cómo lo muestra Kod Field |
| --- | --- |
| Login, cuentas, roles | Roles de dueño y técnico, códigos de invitación, demo sin cuenta |
| "Mis datos en la nube" | Postgres en Supabase con seguridad por fila para cada empresa |
| Actualización en vivo | Los cambios de estado aparecen en todos los teléfonos en segundos (Realtime) |
| Funciona con mala señal | Modo sin conexión completo: los cambios quedan en el teléfono y se sincronizan después |
| Cámara, fotos, archivos | Fotos del antes y el después subidas al storage, aunque se saquen sin conexión |
| Documentos | Presupuestos e informes en PDF, para compartir por WhatsApp o mail |
| Notificaciones | Push cuando se asigna o se termina un trabajo (FCM) |
| Mapas | Los trabajos de hoy en un mapa, con cómo llegar al próximo |
| Android **e** iOS | Un solo código Kotlin Multiplatform; la CI compila la parte de iOS |
| Una parte web | Página de seguimiento en vivo para el cliente final |
| Dos idiomas | Español e inglés en todo: app, PDFs, push y web |

<p>
  <img src="docs/media/es/02-jobs-map.png" width="200" alt="Mapa de los trabajos de hoy, con pines del color de su estado">
  <img src="docs/media/es/06-evidence.png" width="200" alt="Fotos del antes y el después, y la firma del cliente">
  <img src="docs/media/es/07-signature.png" width="200" alt="El cliente firma en el teléfono">
  <img src="docs/media/es/16-offline-banner.png" width="200" alt="Sin conexión: la app sigue funcionando">
</p>

## Cómo funciona

```mermaid
flowchart LR
  subgraph Phone["App Android (Kotlin Multiplatform + Compose)"]
    UI[UI en Compose] --> VM[ViewModels]
    VM --> Room[(Room: copia del servidor + cola)]
    Room <--> Sync[SyncEngine]
  end
  Sync <-->|REST + Realtime| SB[(Postgres en Supabase + RLS)]
  Sync -->|fotos| ST[Supabase Storage]
  SB -->|webhook| EF[Edge Function: push]
  EF --> FCM[Firebase Cloud Messaging] --> Phone
  SB -->|broadcast| Web[Página de seguimiento en GitHub Pages]
  Cron[pg_cron] --> Clean[Edge Function: demo-cleanup] --> SB
```

- **Primero sin conexión.** Cada acción en el lugar (estado, tilde de la lista, foto, firma) se guarda en una cola local y se ve al instante. El motor de sincronización manda los cambios de cada trabajo en orden y los de trabajos distintos en paralelo. Los ids se crean en el teléfono, así que repetir un envío es seguro; los tildes y las firmas llevan la hora en que se hicieron y gana el más nuevo. Si el servidor rechaza un cambio (por ejemplo, el dueño canceló el trabajo mientras tanto), la app muestra qué se rechazó y por qué.
- **La seguridad está en la base de datos.** La seguridad por fila decide qué ve y qué puede cambiar cada persona: los técnicos solo tocan sus trabajos, el estado solo avanza y solo el dueño cancela. 331 aserciones de pgTAP prueban estas reglas en la CI.
- **Kotlin Multiplatform.** Toda la lógica y la UI están en `shared/`; la app Android es una capa fina. El framework de iOS se compila en la CI; la app de iOS con su mapa y push es el próximo hito.
- **CI.** Cada push corre las pruebas unitarias y arma el APK, corre las pruebas de seguridad de pgTAP contra un Supabase local y compila para iOS. Un tag `v*` arma el APK de release firmado y reducido con R8, y lo publica.

## Diseño

El sistema visual: Material 3 con un solo acento azul, Atkinson Hyperlegible Next para leer bien al sol, cinco colores de estado usados igual en la lista, el mapa, los PDFs y la página de seguimiento, y una línea de "ahora" que convierte la lista en un día.

## Correrlo vos mismo

Los pasos (Supabase, compilar, pruebas y CI) están en el [README en inglés](README.md#running-it-yourself).

## Créditos

- Tipografía: [Atkinson Hyperlegible Next](https://www.brailleinstitute.org/freefont/), SIL Open Font License (`licenses/`).
- Íconos: [Material Symbols](https://fonts.google.com/icons), Apache 2.0.
- Mapas: [MapLibre](https://maplibre.org/), mosaicos de [OpenFreeMap](https://openfreemap.org/), datos © colaboradores de OpenStreetMap.
- Fotos de la demo: [Pexels](https://www.pexels.com/), detalladas en [supabase/demo-assets/CREDITS.md](supabase/demo-assets/CREDITS.md).

## Licencia

MIT, ver [LICENSE](LICENSE). La tipografía y los íconos incluidos mantienen sus propias licencias (listadas arriba).
