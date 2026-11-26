# Cobrar los packs de ECO con Gumroad

Con esta guía, cuando alguien compre un pack en el juego, el dinero te llega a ti.

| Pack | Precio | Qué incluye |
|---|---|---|
| Pack Banderas | 2,99 € | Las 27 banderas + insignia de apoyo ♥ |
| Pack Exclusivo | 4,99 € | Los 6 diseños exclusivos + insignia de apoyo ♥ |
| Pack Completo | 5,99 € | Todo lo anterior (ahorra 1,99 €) |

> Los nombres de los menús de Gumroad pueden cambiar un poco con el tiempo. Si no encuentras algo exactamente igual, busca la opción con un nombre parecido.

---

## Cómo funciona

1. El jugador pulsa **COMPRAR** en la pestaña **PACKS** de la tienda y se abre la página de pago de Gumroad en su navegador.
2. Paga con tarjeta o PayPal. Gumroad le envía por correo un **código de licencia**.
3. El jugador pega el código en **TENGO UN CÓDIGO**. El juego lo comprueba con Gumroad y desbloquea el pack.
4. Gumroad se queda su comisión, paga el IVA de cada país y te transfiere el resto a tu cuenta bancaria.

El mismo código sirve en hasta **5 ordenadores**, para que el jugador recupere su compra si cambia de PC. Puedes cambiar el número en `MAX_DISPOSITIVOS`.

## Antes de empezar

- **Edad:** las plataformas de pago suelen exigir ser **mayor de edad** para recibir dinero. Si no lo eres, la cuenta la tiene que abrir un adulto (por ejemplo, tu padre o tu madre) con su cuenta bancaria.
- **Hacienda:** lo que ganes hay que declararlo. Si vendes de forma habitual, puede que tengas que darte de alta como autónomo. Pregunta a un gestor.

## 1. Crea tu cuenta de Gumroad

1. Entra en **https://gumroad.com** y regístrate.
2. Ve a **Settings → Payments** (Ajustes → Pagos) y añade la **cuenta bancaria** donde quieres recibir el dinero. Completa los datos que te pida, como la verificación de identidad.

## 2. Crea los 3 productos

Repite estos pasos tres veces, una por pack:

1. **Products → New product**. Tipo: **Digital product**.
2. Nombre y precio:
   - `ECO · Pack Banderas`: **2,99 €**
   - `ECO · Pack Exclusivo`: **4,99 €**
   - `ECO · Pack Completo`: **5,99 €**
   - Si la moneda de tu cuenta está en dólares, cámbiala a euros en los ajustes del producto o de la cuenta.
3. Añade una descripción y una imagen. Puedes usar `eco_icono_1024.png` o capturas del juego.
4. En la pestaña **Content** (Contenido) del producto, abre el menú de los **tres puntos** y elige **License key**. Con esto, Gumroad genera un código distinto para cada compra.
5. En ese bloque de License key verás el **product ID** (un texto como `SDGgCnivv6gTTHfVRfUBxQ==`). **Cópialo.**
6. **Publish** (publicar) y copia el **enlace del producto** (algo como `https://tunombre.gumroad.com/l/eco-banderas`).

## 3. Pon los datos en el juego

Al principio de `Eco.java` (sección «Pagos») rellena las 6 líneas con lo que has copiado:

```java
static String PAGO_BANDERAS_URL = "https://tunombre.gumroad.com/l/eco-banderas";
static String PAGO_EXCLUSIVO_URL = "https://tunombre.gumroad.com/l/eco-exclusivo";
static String PAGO_COMPLETO_URL = "https://tunombre.gumroad.com/l/eco-completo";
static String PAGO_BANDERAS_ID = "product id del Pack Banderas";
static String PAGO_EXCLUSIVO_ID = "product id del Pack Exclusivo";
static String PAGO_COMPLETO_ID = "product id del Pack Completo";
```

Estos datos **se pueden publicar en GitHub**: el enlace y el product ID son públicos. **No** pongas nunca en el código tu contraseña ni ningún *access token* de Gumroad, porque el juego no los necesita.

## 4. Pruébalo sin gastar dinero

1. En Gumroad, crea un **código de descuento del 100%** (**Checkout → Discounts**) para tus productos.
2. Compra un pack usando ese código: te llegará un correo con el código de licencia.
3. Pégalo en el juego (**Tienda → PACKS → TENGO UN CÓDIGO**). Debe salir «¡Pack desbloqueado!».
4. Cuando funcione, **borra el código de descuento** o ponle un límite de usos.

## Preguntas frecuentes

- **¿Y si alguien pide un reembolso?** Si lo reembolsas en Gumroad, el código deja de funcionar para nuevas activaciones.
- **¿Alguien puede saltarse el pago?** Como el código del juego es público, alguien con conocimientos podría desbloquear los packs editándolo. En PC pasa en cualquier juego de código abierto. La mayoría de la gente compra para apoyarte. En la versión de Google Play esto no pasará.
- **¿Cuánto me queda por venta?** Gumroad cobra un 10% + 0,50 $ más el procesamiento del pago, con el IVA incluido en su gestión. Aproximadamente: 2,99 € → 1,80 €, 4,99 € → 3,55 €, 5,99 € → 4,40 €. Revisa su página de precios, porque puede cambiar.
