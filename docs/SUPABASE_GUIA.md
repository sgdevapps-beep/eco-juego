# Clasificación mundial de ECO con Supabase

Esta guía conecta el juego a un servidor gratuito para que la **Arena Imposible** tenga clasificación mundial.
Se tarda unos 10 minutos. Si no lo haces, el juego funciona igual, pero solo con la clasificación de cada ordenador.

> Los nombres de los menús de Supabase pueden cambiar un poco con el tiempo. Si no encuentras algo exactamente igual, busca la opción con un nombre parecido.

---

## 1. Crea el proyecto

1. Entra en **https://supabase.com** y crea una cuenta gratuita (puedes usar tu cuenta de GitHub).
2. Pulsa **New project**.
3. Ponle de nombre `eco-juego`, elige una contraseña para la base de datos (guárdala) y una **región de Europa**.
4. Espera un par de minutos a que se cree.

## 2. Activa las cuentas anónimas

1. Menú izquierdo: **Authentication → Sign In / Providers** (en algunas versiones: *Providers* o *Settings*).
2. Activa **Allow anonymous sign-ins** y guarda.

Esto permite que cada jugador tenga una cuenta sin dar correo ni contraseña.

## 3. Crea las tablas

1. Menú izquierdo: **SQL Editor → New query**.
2. Abre el archivo `supabase/supabase_setup.sql`, copia **todo** su contenido y pégalo.
3. Pulsa **Run**. Debe salir *Success*.

Esto crea:
- `profiles`: el nickname de cada cuenta (único, sin distinguir mayúsculas).
- `scores`: el mejor récord de cada jugador en la Arena Imposible.
- `leaderboard`: la clasificación (solo nickname y estrellas).
- Reglas de seguridad para que cada jugador solo pueda tocar lo suyo y no se acepten puntuaciones imposibles.

## 4. Copia tus claves en el juego

1. Menú izquierdo: **Project Settings → API Keys** (o **Data API**).
2. Copia:
   - la **Project URL** (algo como `https://abcdefgh.supabase.co`),
   - la clave **publishable** (empieza por `sb_publishable_...`) o, si no aparece, la clave **anon public**.
3. En `src/Eco.java`, al principio del todo, rellena:

```java
static String SUPABASE_URL = "https://abcdefgh.supabase.co";
static String SUPABASE_KEY = "sb_publishable_xxxxxxxxxxxxxxxx";
```

4. Ejecuta el juego, elige un nickname y juega una partida en la Arena Imposible. Tu récord debería aparecer en la pestaña **MUNDIAL** y en **Table Editor → scores** de Supabase.

## 5. Antes de subirlo a GitHub

- ✅ La clave **publishable/anon** se puede publicar. Está pensada para ir dentro de las apps, y las reglas de seguridad del paso 3 protegen los datos.
- ❌ **Nunca** pongas en el código ni subas a GitHub la clave **secret** / **service_role**, ni la contraseña de la base de datos. Con ellas se puede saltar toda la seguridad.

## Cosas a tener en cuenta

- **El plan gratuito se pausa** si el proyecto pasa una semana sin actividad. Si ocurre, entra en Supabase y pulsa *Restore*/*Resume*. Mientras está pausado, el juego sigue funcionando y sube los récords cuando el servidor vuelve.
- **Trampas:** como el código es público, alguien con conocimientos podría enviar récords falsos. El servidor rechaza puntuaciones de más de 1000 estrellas y envíos muy seguidos. Si ves un récord falso, bórralo en **Table Editor → scores**.
- **Nicknames ofensivos:** puedes cambiarlos o borrarlos en **Table Editor → profiles**.
- **Datos personales:** el servidor solo guarda un identificador anónimo, el nickname y el récord. No se piden correos.

## Qué pasa si un jugador cambia de dispositivo

La cuenta es anónima y solo existe en el ordenador donde se creó. En otro dispositivo, o si se borra el juego, el jugador empieza de cero y necesita un nickname nuevo, porque el anterior sigue reservado para su cuenta antigua. El juego lo explica en el botón **«?»** del menú.

Cuando el juego llegue a Google Play, se podrá vincular la cuenta a Google Play Juegos para guardar el progreso en la nube.
