<p align="center"><img src="docs/logo/eco_banner_1280x640.png" alt="ECO — Tu peor enemigo eres tú" width="720"></p>

# ECO — Tu peor enemigo eres tú

Un juego arcade en Java donde **cada ronda que superas se convierte en un eco**: una copia de ti que repite tus movimientos una y otra vez. Coge la estrella, esquiva a tus ecos… y recuerda que lo que haces ahora será tu obstáculo después.

<p align="center">
  <img src="docs/capturas/menu.png" width="240" alt="Menú principal">
  <img src="docs/capturas/juego.png" width="240" alt="Partida en la Fábrica">
  <img src="docs/capturas/camino.png" width="240" alt="Camino de arenas">
</p>

## 🎮 Cómo se juega

- Mueve la bolita con el **ratón** y coge la **estrella** antes de que se acabe el tiempo.
- Se juega a **pantalla completa**. Pulsa **F11** para cambiar a modo ventana (o **Esc** para salir de pantalla completa).
- Cada estrella crea un **eco** que repite tu recorrido en bucle. Si un eco te toca, pierdes.
- Durante el primer segundo de cada ronda los ecos no hacen daño.

## ✨ Qué incluye

- **4 arenas** con mecánicas distintas: Arena Neón, Bosque Eco (troncos), Fábrica (pistones que se mueven) y Glaciar (suelo resbaladizo).
- **Coronas y camino de arenas**: ganas o pierdes coronas según tus estrellas y subes de arena. Nunca bajas de una arena ya alcanzada. Cada arena nueva regala su diseño + 200 ★.
- **Arena Imposible ∞**: sin obstáculos y sin final, con **clasificación mundial**.
- **Reto diario**: el mismo nivel para todos cada día.
- **Tienda con más de 60 diseños**: Estándar, Premium, Premium Deluxe y Legendarios (con destellos), que se compran con las estrellas que ganas jugando.
- **Packs de apoyo ♥**: Pack Banderas (27 países) por 2,99 €, Pack Exclusivo (6 diseños exclusivos) por 4,99 € y Pack Completo por 5,99 €.
- **Música y efectos** generados por el propio juego (originales, sin derechos de autor) y menú de ajustes de sonido.
- **Cuenta anónima con nickname**: no se pide correo ni datos personales.

<p align="center">
  <img src="docs/capturas/tienda.png" width="240" alt="Tienda">
  <img src="docs/capturas/exclusivas.png" width="240" alt="Diseños exclusivos">
  <img src="docs/capturas/clasificacion.png" width="240" alt="Clasificación (datos de ejemplo)">
</p>
<p align="center"><sub>La captura de la clasificación usa datos de ejemplo.</sub></p>

## ⬇️ Descargar y jugar

1. Necesitas **Java 17 o superior**. Si no lo tienes, descárgalo gratis desde [adoptium.net](https://adoptium.net).
2. Ve a la sección **[Releases](../../releases)** de este repositorio y descarga `Eco.jar`.
3. Haz **doble clic** en `Eco.jar`. Si no se abre, abre una terminal en la carpeta de descarga y escribe:
   ```
   java -jar Eco.jar
   ```

## 🛠️ Compilar desde el código

Todo el juego está en un solo archivo, sin librerías externas:

```
cd src
java Eco.java
```

Para crear el `.jar`:

```
cd src
javac --release 17 -d ../build Eco.java
jar --create --file ../Eco.jar --main-class Eco -C ../build .
```

En Eclipse: crea un *Java Project* (sin `module-info.java`), copia `src/Eco.java` en la carpeta `src` y ejecútalo con *Run As → Java Application*.

## 🌍 Clasificación mundial

La clasificación de la Arena Imposible usa [Supabase](https://supabase.com) (plan gratuito). Si quieres montar tu propio servidor, sigue la guía [docs/SUPABASE_GUIA.md](docs/SUPABASE_GUIA.md) y usa el script [supabase/supabase_setup.sql](supabase/supabase_setup.sql).

La clave que aparece en el código es la **clave publicable**, pensada para ir dentro de las aplicaciones. Los datos están protegidos con reglas de seguridad (RLS) en el servidor.

## 🔒 Privacidad

- La cuenta es **anónima**: no se pide correo, nombre real ni contraseña.
- En el servidor solo se guardan un identificador anónimo, tu **nickname** y tu **récord** de la Arena Imposible.
- Las estrellas, coronas, diseños y ajustes se guardan solo en tu ordenador.
- Si cambias de ordenador o borras el juego, empiezas de cero. Está explicado dentro del juego, en el botón **«?»**.

## ♥ Packs de apoyo

| Pack | Precio | Incluye |
|---|---|---|
| Pack Banderas | 2,99 € | Las 27 banderas + insignia de apoyo ♥ |
| Pack Exclusivo | 4,99 € | Los 6 diseños exclusivos + insignia de apoyo ♥ |
| Pack Completo | 5,99 € | Todo lo anterior (ahorras 1,99 €) |

**Cómo se compra:**

1. En el juego, ve a **Tienda → PACKS**, elige un pack y pulsa **IR A PAGAR**. Se abrirá la página de pago de **Gumroad** en tu navegador.
2. Paga con tarjeta o PayPal. Si eres menor de edad, pide permiso a un adulto.
3. Recibirás un correo de Gumroad con tu **código de licencia** (algo como `XXXXXXXX-XXXXXXXX-XXXXXXXX-XXXXXXXX`). Si no lo ves, mira en spam.
4. Vuelve al juego: **Tienda → PACKS → TENGO UN CÓDIGO**, pega el código (Ctrl+V) y pulsa **CANJEAR**.
5. ¡Listo! **Guarda el correo**: con el mismo código recuperas tu pack en otro ordenador (hasta 5).

Comprar un pack es la mejor forma de apoyar el desarrollo del juego.

Si montas tu propia versión, sigue la guía [docs/PAGOS_GUIA.md](docs/PAGOS_GUIA.md).

## 🚧 Estado del proyecto

Es una **versión de prueba** para PC. La versión para móvil con Google Play está en camino.

¿Ideas, fallos o sugerencias? Abre un *Issue* en este repositorio.
