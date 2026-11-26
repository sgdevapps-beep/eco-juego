import javax.swing.*;
import java.awt.*;
import java.awt.event.*;
import java.awt.geom.*;
import java.time.LocalDate;
import java.util.*;
import java.util.List;
import java.util.prefs.Preferences;

/**
 * ECO — Tu peor enemigo eres tú.
 * Mueve el ratón para guiar la bolita y coge la estrella antes de que acabe el tiempo.
 * Cada estrella conseguida crea un "eco": tu yo del pasado repite tus movimientos
 * en bucle durante las rondas siguientes... y tocarlo es letal.
 * Cada partida dura hasta que mueres. Según las estrellas que cojas ganas o pierdes
 * coronas, y con las coronas subes de arena. Nunca bajas de una arena ya alcanzada.
 * Los obstáculos te bloquean a ti, pero los ecos los atraviesan.
 *
 * Ejecutar (Java 17 o superior):   java Eco.java   ·   o el archivo Eco.jar de "Releases"
 */
public class Eco extends JPanel {

    // ---------- Servidor (clasificación mundial) ----------
    // Rellena estos dos valores con los de tu proyecto de Supabase (ver SUPABASE_GUIA.md).
    // Si se quedan vacíos, el juego funciona igual, con clasificación solo local.
    static String SUPABASE_URL = "https://dltcrqukobktakaoiiiu.supabase.co";
    static String SUPABASE_KEY = "sb_publishable_cg029v3dhCocHiq7p9WqHA_G-xaj6U5";   // clave pública ("publishable" o "anon"). ¡Nunca la "secret"/"service_role"!

    // ---------- Pagos (packs de apoyo con Gumroad) ----------
    // Rellena con los datos de tus productos de Gumroad (ver PAGOS_GUIA.md).
    // Si se quedan vacíos, los packs se ven en la tienda pero avisan de que aún no están a la venta.
    static String PAGO_BANDERAS_URL = "https://santiagoburgos.gumroad.com/l/eco-banderas";   // enlace de compra, ej.: "https://tunombre.gumroad.com/l/eco-banderas"
    static String PAGO_EXCLUSIVO_URL = "https://santiagoburgos.gumroad.com/l/eco-exclusivo";
    static String PAGO_COMPLETO_URL = "https://santiagoburgos.gumroad.com/l/eco-completo";
    static String PAGO_BANDERAS_ID = "QX874InEk6FaviO0dN4HfA==";    // "product_id" del producto (sección License key de Gumroad)
    static String PAGO_EXCLUSIVO_ID = "5Nr-sg3jaSTTwKho8tFhvg==";
    static String PAGO_COMPLETO_ID = "PZfE8RHYU2EMjgaLN0EJLg==";
    static String GUMROAD_API = "https://api.gumroad.com";
    static final int MAX_DISPOSITIVOS = 5;  // en cuántos ordenadores se puede usar un mismo código

    // ---------- Configuración ----------
    static final int W = 480, H = 720, TOP = 70;
    static final double CX = W / 2.0, CY = (H + TOP) / 2.0; // punto de salida
    static final double DT = 1.0 / 60.0;
    static final double R = 12, STAR_R = 14;
    static final double SPEED = 430;      // px/s máximos de la bolita
    static final double GRACE = 1.0;      // segundos en que los ecos aún no hacen daño
    static final double ICE_GRIP = 0.035; // agarre en el hielo (más bajo = resbala más)

    // ---------- Placas ----------
    /** Placa rectangular. Si ax/ay no son 0, oscila: x + ax*sin(t*speed + phase). */
    static class Plate {
        final double x, y, w, h, ax, ay, speed, phase;
        Plate(double x, double y, double w, double h, double ax, double ay, double speed, double phase) {
            this.x = x; this.y = y; this.w = w; this.h = h;
            this.ax = ax; this.ay = ay; this.speed = speed; this.phase = phase;
        }
        boolean moving() { return ax != 0 || ay != 0; }
        Rectangle2D at(double t) {
            double s = Math.sin(t * speed + phase);
            return new Rectangle2D.Double(x + ax * s, y + ay * s, w, h);
        }
        /** Zona que llega a ocupar en algún momento (para no poner estrellas debajo). */
        Rectangle2D swept() {
            return new Rectangle2D.Double(x - Math.abs(ax), y - Math.abs(ay), w + 2 * Math.abs(ax), h + 2 * Math.abs(ay));
        }
    }
    static Plate P(double x, double y, double w, double h) { return new Plate(x, y, w, h, 0, 0, 0, 0); }
    static Plate M(double x, double y, double w, double h, double ax, double ay, double speed, double phase) {
        return new Plate(x, y, w, h, ax, ay, speed, phase);
    }

    // ---------- Arenas ----------
    enum Style { NEON, LOGS, METAL, ICE, VOID }

    static class Arena {
        final String name, hint, reward; final int crowns; final double time; final Style style; final boolean ice;
        final Color bgTop, bgBottom, accent; final Plate[] plates;
        Arena(String name, int crowns, double time, String hint, Style style, boolean ice, String reward,
              Color bgTop, Color bgBottom, Color accent, Plate... plates) {
            this.name = name; this.crowns = crowns; this.time = time; this.hint = hint; this.style = style;
            this.ice = ice; this.reward = reward; this.bgTop = bgTop; this.bgBottom = bgBottom; this.accent = accent;
            this.plates = plates;
        }
    }
    static final double PI = Math.PI;
    static final Arena[] ARENAS = {
        new Arena("Arena Neón", 0, 6.0, "Coge estrellas. Esquiva a tus ecos.", Style.NEON, false, null,
            new Color(18, 16, 40), new Color(6, 6, 14), new Color(80, 200, 255)),
        new Arena("Bosque Eco", 100, 6.0, "Los troncos te frenan... a tus ecos no.", Style.LOGS, false, "hoja",
            new Color(16, 44, 28), new Color(4, 14, 8), new Color(130, 225, 110),
            P(50, 230, 150, 18), P(280, 230, 150, 18),
            P(50, 560, 150, 18), P(280, 560, 150, 18),
            P(231, 105, 18, 75), P(231, 615, 18, 75)),
        new Arena("Fábrica", 300, 6.0, "Cuidado con los pistones.", Style.METAL, false, "engranaje",
            new Color(40, 38, 44), new Color(12, 12, 14), new Color(255, 190, 40),
            M(160, 200, 160, 18, 140, 0, 2.0, 0), M(160, 590, 160, 18, 140, 0, 2.0, PI),
            M(70, 320, 18, 150, 40, 0, 1.3, 0), M(392, 320, 18, 150, 40, 0, 1.3, PI)),
        new Arena("Glaciar", 600, 6.5, "El suelo resbala. Frena con tiempo.", Style.ICE, true, "hielo",
            new Color(22, 55, 90), new Color(6, 16, 34), new Color(170, 230, 255),
            P(90, 240, 100, 26), P(290, 240, 100, 26),
            P(90, 530, 100, 26), P(290, 530, 100, 26)),
    };
    /** Arenas que vendrán (solo se muestran en el camino). */
    static class Coming {
        final String name; final int crowns; final Color top, bottom, accent;
        Coming(String n, int c, Color t, Color b, Color a) { name = n; crowns = c; top = t; bottom = b; accent = a; }
    }
    static final Coming[] COMING = {
        new Coming("Volcán", 1000, new Color(75, 22, 10), new Color(20, 5, 3), new Color(255, 110, 40)),
        new Coming("Galaxia", 1500, new Color(38, 16, 75), new Color(8, 4, 22), new Color(170, 120, 255)),
        new Coming("Leyenda", 2500, new Color(75, 58, 12), new Color(20, 15, 3), new Color(255, 215, 80)),
    };
    static final int ARENA_BONUS = 200;   // estrellas de regalo por cada arena nueva

    /** Modo aparte: sin obstáculos, sin final. */
    static final Arena IMPOSSIBLE = new Arena("Arena Imposible", 0, 6.0, "Sin obstáculos. Sin final. Solo tú y tus ecos.",
        Style.VOID, false, null, new Color(45, 8, 16), new Color(6, 2, 4), new Color(255, 60, 85));
    static final int RANK_SIZE = 10;

    /** Coronas que da una partida según las estrellas conseguidas. */
    static int crownDelta(int stars) { return stars <= 3 ? -10 : stars <= 7 ? 15 : 30; }

    static int arenaFor(int crowns) {
        int a = 0;
        for (int i = 0; i < ARENAS.length; i++) if (crowns >= ARENAS[i].crowns) a = i;
        return a;
    }

    enum St { MENU, PLAY, CLEAR, OVER, SHOP, PATH, SETTINGS, IMPOSSIBLE, NAME, HELP, REDEEM }

    // ---------- Diseños (skins) ----------
    /** Dibuja el diseño dentro de un círculo de radio r centrado en (0,0). (lx,ly) = hacia dónde mira. */
    interface Painter { void paint(Graphics2D g, double r, double t, double lx, double ly); }

    /** Categorías de la tienda. Aquí se cambian los precios. */
    enum Tier {
        ESTANDAR("ESTÁNDAR", "ESTÁNDAR", new Color(140, 180, 215), 300, null),
        PREMIUM("PREMIUM", "PREMIUM", new Color(90, 225, 130), 500, null),
        DELUXE("PREMIUM DELUXE", "DELUXE", new Color(190, 120, 255), 700, null),
        LEGENDARIA("LEGENDARIAS", "LEGENDARIA", new Color(255, 200, 60), 1000, null),
        EXCLUSIVA("EXCLUSIVAS LEGENDARIAS", "EXCLUSIVA", new Color(255, 70, 130), 0, "4,99 €"),
        ARENA("PREMIOS DE ARENA", "ARENA", new Color(255, 150, 70), 0, null),
        PAIS("PAÍSES", "PAÍS", new Color(90, 200, 255), 0, "2,99 €");

        final String title, badge; final Color color; final int stars; final String euros;
        Tier(String title, String badge, Color color, int stars, String euros) {
            this.title = title; this.badge = badge; this.color = color; this.stars = stars; this.euros = euros;
        }
        /** Las legendarias y exclusivas brillan en la tienda y dejan destellos al jugar. */
        boolean shiny() { return this == LEGENDARIA || this == EXCLUSIVA; }
    }

    static class Skin {
        final String id, name; final Tier tier; final Color trail; final Painter painter;
        int stars; final String euros;
        int arena = -1;   // si es >= 0, el diseño es el premio de esa arena (no se compra)
        Skin(Tier tier, String id, String name, Color trail, Painter painter) {
            this.tier = tier; this.id = id; this.name = name; this.trail = trail; this.painter = painter;
            this.stars = tier.stars; this.euros = tier.euros;
        }
        Skin reward(int arenaIndex) { arena = arenaIndex; return this; }
        Skin free() { stars = 0; return this; }
    }

    static Skin skin(Tier t, String id, String name, Color trail, Painter p) { return new Skin(t, id, name, trail, p); }
    static Skin flag(String id, String name, Color trail, Painter p) { return new Skin(Tier.PAIS, id, name, trail, p); }

    /** Bolita brillante de un color (estilo de las estándar). */
    static Painter glossy(Color c) {
        return (g, r, t, lx, ly) -> {
            g.setPaint(new RadialGradientPaint(new Point2D.Double(-0.35 * r, -0.4 * r), (float) (1.6 * r),
                new float[]{0f, 0.5f, 1f}, new Color[]{c.brighter().brighter(), c, c.darker().darker()}));
            g.fill(new Rectangle2D.Double(-r, -r, 2 * r, 2 * r));
            g.setColor(new Color(255, 255, 255, 150));
            g.fill(new Ellipse2D.Double(-0.6 * r, -0.72 * r, 0.62 * r, 0.34 * r));
        };
    }

    static void box(Graphics2D g, Color c, double x, double y, double w, double h) {
        g.setColor(c); g.fill(new Rectangle2D.Double(x, y, w, h));
    }
    /** Franjas horizontales con pesos (como en las banderas). */
    static void hStripes(Graphics2D g, double r, Color[] c, double[] w) {
        double total = 0; for (double v : w) total += v;
        double y = -r;
        for (int i = 0; i < c.length; i++) { double h = 2 * r * w[i] / total; box(g, c[i], -r, y, 2 * r, h + 0.5); y += h; }
    }
    static void vStripes(Graphics2D g, double r, Color... c) {
        double w = 2 * r / c.length;
        for (int i = 0; i < c.length; i++) box(g, c[i], -r + i * w, -r, w + 0.5, 2 * r);
    }
    static void dot(Graphics2D g, Color c, double x, double y, double rad) {
        g.setColor(c); g.fill(new Ellipse2D.Double(x - rad, y - rad, rad * 2, rad * 2));
    }

    static final Color RED = new Color(200, 30, 45), WHITE = Color.WHITE, YELLOW = new Color(255, 200, 0);
    static final double[] SEEDS = {0.31, 0.77, 0.12, 0.58, 0.93, 0.44, 0.66, 0.21, 0.85};

    static final Skin[] SPECIAL = {
        skin(Tier.ESTANDAR, "clasico", "Clásico", new Color(80, 220, 255),
            (g, r, t, lx, ly) -> box(g, new Color(80, 220, 255), -r, -r, 2 * r, 2 * r)).free(),
        skin(Tier.ESTANDAR, "cereza", "Cereza", new Color(235, 60, 80), glossy(new Color(220, 40, 65))),
        skin(Tier.ESTANDAR, "lima", "Lima", new Color(150, 225, 70), glossy(new Color(120, 200, 40))),
        skin(Tier.ESTANDAR, "uva", "Uva", new Color(150, 95, 230), glossy(new Color(120, 70, 200))),
        skin(Tier.ESTANDAR, "chicle", "Chicle", new Color(255, 130, 200), glossy(new Color(245, 110, 180))),
        skin(Tier.ESTANDAR, "mandarina", "Mandarina", new Color(255, 160, 50), glossy(new Color(245, 135, 25))),
        skin(Tier.PREMIUM, "feliz", "Bolita feliz", new Color(255, 215, 70), (g, r, t, lx, ly) -> {
            box(g, new Color(255, 215, 70), -r, -r, 2 * r, 2 * r);
            g.setColor(new Color(255, 130, 130, 150));
            g.fill(new Ellipse2D.Double(-0.75 * r, 0.1 * r, 0.35 * r, 0.22 * r));
            g.fill(new Ellipse2D.Double(0.4 * r, 0.1 * r, 0.35 * r, 0.22 * r));
            for (int s = -1; s <= 1; s += 2) {
                dot(g, WHITE, s * 0.35 * r, -0.2 * r, 0.24 * r);
                dot(g, new Color(40, 30, 40), s * 0.35 * r + lx * 0.1 * r, -0.2 * r + ly * 0.1 * r, 0.12 * r);
            }
            boolean blink = (t % 3.5) < 0.12;
            if (blink) { box(g, new Color(255, 215, 70), -0.65 * r, -0.46 * r, 1.3 * r, 0.5 * r); }
            g.setColor(new Color(90, 50, 30));
            g.setStroke(new BasicStroke((float) (0.1 * r), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.draw(new Arc2D.Double(-0.35 * r, 0.0, 0.7 * r, 0.5 * r, 200, 140, Arc2D.OPEN));
        }),
        skin(Tier.LEGENDARIA, "galaxia", "Galaxia", new Color(150, 110, 255), (g, r, t, lx, ly) -> {
            g.setPaint(new RadialGradientPaint(new Point2D.Double(-0.3 * r, -0.3 * r), (float) (1.5 * r),
                new float[]{0f, 0.55f, 1f}, new Color[]{new Color(150, 100, 255), new Color(45, 20, 110), new Color(8, 5, 30)}));
            g.fill(new Rectangle2D.Double(-r, -r, 2 * r, 2 * r));
            for (int i = 0; i < SEEDS.length; i++) {
                double a = i * 2.4 + t * 0.5, d = r * (0.15 + 0.75 * SEEDS[i]);
                double tw = 0.6 + 0.4 * Math.sin(t * 4 + i);
                dot(g, new Color(255, 255, 255, (int) (230 * tw)), Math.cos(a) * d, Math.sin(a) * d, r * (0.05 + 0.05 * SEEDS[(i + 3) % SEEDS.length]));
            }
        }),
        skin(Tier.DELUXE, "lava", "Lava", new Color(255, 120, 40), (g, r, t, lx, ly) -> {
            float p = (float) (0.35 + 0.1 * Math.sin(t * 3));
            g.setPaint(new RadialGradientPaint(new Point2D.Double(0, 0), (float) r,
                new float[]{0f, p, 1f}, new Color[]{new Color(255, 240, 150), new Color(255, 120, 30), new Color(130, 15, 5)}));
            g.fill(new Rectangle2D.Double(-r, -r, 2 * r, 2 * r));
            for (int i = 0; i < 3; i++) {
                double a = t * (0.7 + i * 0.3) + i * 2;
                g.setColor(new Color(90, 10, 0, 130));
                g.fill(new Ellipse2D.Double(Math.cos(a) * 0.55 * r - 0.2 * r, Math.sin(a) * 0.55 * r - 0.14 * r, 0.4 * r, 0.28 * r));
            }
        }),
        skin(Tier.DELUXE, "neon", "Neón", new Color(255, 80, 200), (g, r, t, lx, ly) -> {
            box(g, new Color(20, 8, 35), -r, -r, 2 * r, 2 * r);
            float pulse = (float) (0.6 + 0.4 * Math.sin(t * 5));
            g.setStroke(new BasicStroke((float) (0.2 * r)));
            g.setColor(new Color(255, 60, 200, (int) (255 * pulse)));
            g.draw(new Ellipse2D.Double(-0.78 * r, -0.78 * r, 1.56 * r, 1.56 * r));
            g.setStroke(new BasicStroke((float) (0.12 * r)));
            g.setColor(new Color(60, 230, 255, (int) (255 * Math.min(1.0, 1.2 - pulse * 0.6))));
            g.draw(new Ellipse2D.Double(-0.4 * r, -0.4 * r, 0.8 * r, 0.8 * r));
        }),
        skin(Tier.LEGENDARIA, "oro", "Oro", new Color(255, 205, 60), (g, r, t, lx, ly) -> {
            g.setPaint(new LinearGradientPaint(new Point2D.Double(-r, -r), new Point2D.Double(r, r),
                new float[]{0f, 0.4f, 0.6f, 1f},
                new Color[]{new Color(255, 245, 170), new Color(225, 165, 30), new Color(255, 220, 90), new Color(150, 95, 10)}));
            g.fill(new Rectangle2D.Double(-r, -r, 2 * r, 2 * r));
            double sx = -r + ((t * 0.8) % 2.5) * r * 1.4;
            g.setColor(new Color(255, 255, 255, 110));
            g.fill(new Rectangle2D.Double(sx, -r, 0.25 * r, 2 * r));
            g.setColor(new Color(255, 255, 255, 150));
            g.fill(new Ellipse2D.Double(-0.6 * r, -0.7 * r, 0.6 * r, 0.32 * r));
        }),
        skin(Tier.ARENA, "hoja", "Hoja", new Color(130, 220, 90), (g, r, t, lx, ly) -> {
            g.setPaint(new RadialGradientPaint(new Point2D.Double(-0.3 * r, -0.3 * r), (float) (1.4 * r),
                new float[]{0f, 1f}, new Color[]{new Color(170, 235, 100), new Color(35, 120, 45)}));
            g.fill(new Rectangle2D.Double(-r, -r, 2 * r, 2 * r));
            g.setColor(new Color(20, 80, 25, 200));
            g.setStroke(new BasicStroke((float) Math.max(1, 0.09 * r), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.draw(new Line2D.Double(-0.8 * r, 0.8 * r, 0.8 * r, -0.8 * r));
            for (int i = 1; i <= 3; i++) {
                double k = -0.5 * r + i * 0.3 * r;
                g.draw(new Line2D.Double(k, -k, k - 0.35 * r, -k - 0.35 * r));
                g.draw(new Line2D.Double(k, -k, k + 0.35 * r, -k + 0.35 * r));
            }
        }).reward(1),
        skin(Tier.ARENA, "engranaje", "Engranaje", new Color(255, 190, 40), (g, r, t, lx, ly) -> {
            box(g, new Color(55, 55, 62), -r, -r, 2 * r, 2 * r);
            Path2D gear = new Path2D.Double();
            int teeth = 8;
            for (int i = 0; i < teeth * 4; i++) {
                double a = t * 1.2 + i * Math.PI * 2 / (teeth * 4);
                double rad = (i % 4 < 2) ? 0.88 * r : 0.68 * r;
                double x = Math.cos(a) * rad, y = Math.sin(a) * rad;
                if (i == 0) gear.moveTo(x, y); else gear.lineTo(x, y);
            }
            gear.closePath();
            g.setPaint(new LinearGradientPaint(new Point2D.Double(-r, -r), new Point2D.Double(r, r),
                new float[]{0f, 1f}, new Color[]{new Color(255, 215, 90), new Color(200, 130, 20)}));
            g.fill(gear);
            dot(g, new Color(55, 55, 62), 0, 0, 0.3 * r);
            dot(g, new Color(255, 215, 90), 0, 0, 0.12 * r);
        }).reward(2),
        skin(Tier.ARENA, "hielo", "Hielo", new Color(150, 220, 255), (g, r, t, lx, ly) -> {
            g.setPaint(new LinearGradientPaint(new Point2D.Double(0, -r), new Point2D.Double(0, r),
                new float[]{0f, 1f}, new Color[]{new Color(230, 250, 255), new Color(80, 170, 235)}));
            g.fill(new Rectangle2D.Double(-r, -r, 2 * r, 2 * r));
            g.setColor(new Color(255, 255, 255, 150));
            g.setStroke(new BasicStroke((float) Math.max(1, 0.06 * r)));
            for (int i = 0; i < 6; i++) {
                double a = i * Math.PI / 3 + 0.3, b = a + Math.PI / 3;
                g.draw(new Line2D.Double(0.1 * r, -0.05 * r, Math.cos(a) * r, Math.sin(a) * r));
                g.draw(new Line2D.Double(Math.cos(a) * 0.6 * r, Math.sin(a) * 0.6 * r, Math.cos(b) * 0.6 * r, Math.sin(b) * 0.6 * r));
            }
        }).reward(3),
        skin(Tier.DELUXE, "arcoiris", "Arcoíris", new Color(255, 255, 255), (g, r, t, lx, ly) -> {
            for (int i = 0; i < 6; i++) {
                g.setColor(Color.getHSBColor(i / 6f, 0.75f, 1f));
                g.fill(new Arc2D.Double(-r * 1.2, -r * 1.2, 2.4 * r, 2.4 * r, i * 60 + t * 90, 61, Arc2D.PIE));
            }
            dot(g, WHITE, 0, 0, 0.3 * r);
        }),
        skin(Tier.PREMIUM, "sandia", "Sandía", new Color(240, 80, 90), (g, r, t, lx, ly) -> {
            box(g, new Color(35, 140, 55), -r, -r, 2 * r, 2 * r);
            dot(g, new Color(200, 240, 170), 0, 0, 0.84 * r);
            dot(g, new Color(235, 65, 80), 0, 0, 0.74 * r);
            g.setColor(new Color(30, 20, 20));
            for (int i = 0; i < 7; i++) {
                double a = i * 0.9 + 0.4, d = r * (0.25 + 0.3 * SEEDS[i]);
                g.fill(new Ellipse2D.Double(Math.cos(a) * d - 0.05 * r, Math.sin(a) * d - 0.08 * r, 0.1 * r, 0.16 * r));
            }
        }),
        // ---- Nuevas Premium ----
        skin(Tier.PREMIUM, "pelota", "Pelota de playa", new Color(255, 90, 90), (g, r, t, lx, ly) -> {
            Color[] cs = {new Color(235, 50, 60), WHITE, new Color(40, 110, 230), WHITE, new Color(255, 205, 30), WHITE};
            for (int i = 0; i < 6; i++) {
                g.setColor(cs[i]);
                g.fill(new Arc2D.Double(-1.2 * r, -1.2 * r, 2.4 * r, 2.4 * r, i * 60 + t * 40, 61, Arc2D.PIE));
            }
            dot(g, WHITE, 0, 0, 0.18 * r);
            g.setColor(new Color(255, 255, 255, 110));
            g.fill(new Ellipse2D.Double(-0.6 * r, -0.72 * r, 0.6 * r, 0.3 * r));
        }),
        // ---- Nuevas Legendarias ----
        skin(Tier.LEGENDARIA, "diamante", "Diamante", new Color(150, 240, 255), (g, r, t, lx, ly) -> {
            g.setPaint(new LinearGradientPaint(new Point2D.Double(-r, -r), new Point2D.Double(r, r),
                new float[]{0f, 0.5f, 1f}, new Color[]{new Color(235, 255, 255), new Color(120, 220, 250), new Color(40, 120, 200)}));
            g.fill(new Rectangle2D.Double(-r, -r, 2 * r, 2 * r));
            g.setColor(new Color(255, 255, 255, 170));
            g.setStroke(new BasicStroke((float) Math.max(1, 0.06 * r)));
            double[][] pts = {{-0.9, -0.2}, {-0.45, -0.75}, {0.45, -0.75}, {0.9, -0.2}, {0, 0.95}};
            for (int i = 0; i < pts.length; i++) {
                double[] a = pts[i], b = pts[(i + 1) % pts.length];
                g.draw(new Line2D.Double(a[0] * r, a[1] * r, b[0] * r, b[1] * r));
                g.draw(new Line2D.Double(a[0] * r, a[1] * r, 0, -0.2 * r));
            }
            g.draw(new Line2D.Double(-0.9 * r, -0.2 * r, 0.9 * r, -0.2 * r));
            double tw = Math.max(0, Math.sin(t * 3));
            g.setColor(new Color(255, 255, 255, (int) (255 * tw)));
            g.fill(star(0.4 * r, -0.45 * r, 0.32 * r * tw + 0.01, 0.07 * r, 0));
        }),
        // ---- Exclusivas legendarias (dinero real) ----
        skin(Tier.EXCLUSIVA, "dragon", "Ojo de dragón", new Color(255, 140, 30), (g, r, t, lx, ly) -> {
            g.setPaint(new RadialGradientPaint(new Point2D.Double(0, 0), (float) r,
                new float[]{0f, 0.45f, 0.85f, 1f},
                new Color[]{new Color(255, 245, 140), new Color(255, 160, 20), new Color(200, 50, 10), new Color(80, 10, 5)}));
            g.fill(new Rectangle2D.Double(-r, -r, 2 * r, 2 * r));
            g.setColor(new Color(120, 30, 0, 90));
            g.setStroke(new BasicStroke((float) Math.max(1, 0.04 * r)));
            for (int i = 0; i < 12; i++) {
                double a = i * Math.PI / 6;
                g.draw(new Line2D.Double(Math.cos(a) * 0.3 * r, Math.sin(a) * 0.3 * r, Math.cos(a) * 0.85 * r, Math.sin(a) * 0.85 * r));
            }
            double ox = lx * 0.25 * r, oy = ly * 0.2 * r;
            double open = 0.16 + 0.06 * Math.sin(t * 2);
            g.setColor(new Color(15, 5, 5));
            g.fill(new Ellipse2D.Double(ox - open * r, oy - 0.8 * r, 2 * open * r, 1.6 * r));
            g.setColor(new Color(255, 255, 255, 170));
            g.fill(new Ellipse2D.Double(-0.55 * r, -0.6 * r, 0.3 * r, 0.2 * r));
        }),
        skin(Tier.EXCLUSIVA, "agujero", "Agujero negro", new Color(255, 170, 60), (g, r, t, lx, ly) -> {
            box(g, new Color(8, 5, 20), -r, -r, 2 * r, 2 * r);
            AffineTransform old = g.getTransform();
            g.rotate(-0.35);
            for (int i = 0; i < 4; i++) {
                double w = 1.9 * r - i * 0.18 * r, h = 0.62 * r - i * 0.08 * r;
                float hue = (float) (0.08 + i * 0.03);
                g.setColor(Color.getHSBColor(hue, 0.85f, 1f - i * 0.12f));
                g.setStroke(new BasicStroke((float) Math.max(1, 0.09 * r)));
                double sh = Math.sin(t * 3 + i) * 0.04 * r;
                g.draw(new Ellipse2D.Double(-w / 2, -h / 2 + sh, w, h));
            }
            g.setTransform(old);
            g.setPaint(new RadialGradientPaint(new Point2D.Double(0, 0), (float) (0.5 * r),
                new float[]{0f, 0.7f, 1f}, new Color[]{Color.BLACK, Color.BLACK, new Color(160, 80, 255, 0)}));
            g.fill(new Ellipse2D.Double(-0.5 * r, -0.5 * r, r, r));
            for (int i = 0; i < 5; i++) {
                double a = t * (1.5 + i * 0.3) + i;
                dot(g, new Color(255, 230, 180, 200), Math.cos(a) * 0.85 * r, Math.sin(a) * 0.3 * r, 0.04 * r);
            }
        }),
        skin(Tier.EXCLUSIVA, "aurora", "Aurora", new Color(90, 255, 190), (g, r, t, lx, ly) -> {
            g.setPaint(new GradientPaint(0, (float) -r, new Color(5, 10, 40), 0, (float) r, new Color(10, 30, 60)));
            g.fill(new Rectangle2D.Double(-r, -r, 2 * r, 2 * r));
            Color[] cs = {new Color(60, 255, 170, 150), new Color(80, 200, 255, 130), new Color(190, 90, 255, 120)};
            for (int b = 0; b < 3; b++) {
                Path2D p = new Path2D.Double();
                double base = -0.4 * r + b * 0.35 * r;
                p.moveTo(-r, r);
                for (int k = 0; k <= 20; k++) {
                    double x = -r + k * r / 10;
                    p.lineTo(x, base + Math.sin(k * 0.6 + t * (1.5 + b * 0.4) + b) * 0.18 * r);
                }
                p.lineTo(r, r);
                p.closePath();
                g.setColor(cs[b]);
                g.fill(p);
            }
            for (int i = 0; i < 6; i++) dot(g, new Color(255, 255, 255, 150), (SEEDS[i] - 0.5) * 1.6 * r, -0.75 * r + SEEDS[i + 2] * 0.3 * r, 0.03 * r + 0.01 * r);
        }),
        // ---- Más estándar ----
        skin(Tier.ESTANDAR, "lunares", "Lunares", new Color(40, 200, 200), (g, r, t, lx, ly) -> {
            box(g, new Color(35, 190, 195), -r, -r, 2 * r, 2 * r);
            for (int row = -3; row <= 3; row++)
                for (int col = -3; col <= 3; col++)
                    dot(g, WHITE, col * 0.55 * r + (row % 2 == 0 ? 0 : 0.27 * r), row * 0.5 * r, 0.12 * r);
        }),
        skin(Tier.ESTANDAR, "caramelo", "Caramelo", new Color(240, 70, 80), (g, r, t, lx, ly) -> {
            box(g, WHITE, -r, -r, 2 * r, 2 * r);
            AffineTransform o = g.getTransform();
            g.rotate(Math.PI / 4);
            for (double x = -2 * r; x < 2 * r; x += 0.5 * r) box(g, new Color(230, 40, 60), x, -2 * r, 0.25 * r, 4 * r);
            g.setTransform(o);
        }),
        skin(Tier.ESTANDAR, "bicolor", "Bicolor", new Color(255, 200, 40), (g, r, t, lx, ly) -> {
            box(g, new Color(30, 50, 120), -r, -r, 2 * r, 2 * r);
            Path2D p = new Path2D.Double();
            p.moveTo(-r, r); p.lineTo(r, -r); p.lineTo(r, r); p.closePath();
            g.setColor(new Color(255, 200, 40));
            g.fill(p);
        }),
        // ---- Más premium ----
        skin(Tier.PREMIUM, "donut", "Donut", new Color(255, 140, 190), (g, r, t, lx, ly) -> {
            box(g, new Color(215, 150, 80), -r, -r, 2 * r, 2 * r);
            Path2D icing = new Path2D.Double();
            for (int k = 0; k <= 36; k++) {
                double a = k * Math.PI * 2 / 36, rad = r * (0.8 + 0.06 * Math.sin(k * 3));
                if (k == 0) icing.moveTo(Math.cos(a) * rad, Math.sin(a) * rad); else icing.lineTo(Math.cos(a) * rad, Math.sin(a) * rad);
            }
            g.setColor(new Color(255, 130, 185));
            g.fill(icing);
            dot(g, new Color(170, 110, 55), 0, 0, 0.26 * r);
            Color[] cs = {WHITE, new Color(255, 220, 60), new Color(80, 200, 255), new Color(120, 230, 120)};
            for (int k = 0; k < 14; k++) {
                double a = k * 2.3, d = r * (0.38 + 0.33 * SEEDS[k % SEEDS.length]);
                AffineTransform o = g.getTransform();
                g.translate(Math.cos(a) * d, Math.sin(a) * d);
                g.rotate(k * 1.7);
                g.setColor(cs[k % cs.length]);
                g.fill(new RoundRectangle2D.Double(-0.1 * r, -0.03 * r, 0.2 * r, 0.06 * r, 0.06 * r, 0.06 * r));
                g.setTransform(o);
            }
        }),
        skin(Tier.PREMIUM, "pizza", "Pizza", new Color(255, 190, 70), (g, r, t, lx, ly) -> {
            box(g, new Color(220, 150, 60), -r, -r, 2 * r, 2 * r);
            dot(g, new Color(255, 205, 90), 0, 0, 0.8 * r);
            for (int k = 0; k < 7; k++) {
                double a = k * 0.9 + 0.3, d = r * (0.15 + 0.45 * SEEDS[k]);
                dot(g, new Color(195, 45, 35), Math.cos(a) * d, Math.sin(a) * d, 0.13 * r);
            }
            g.setColor(new Color(200, 140, 50, 160));
            g.setStroke(new BasicStroke((float) Math.max(1, 0.04 * r)));
            for (int k = 0; k < 4; k++) {
                double a = k * Math.PI / 4;
                g.draw(new Line2D.Double(-Math.cos(a) * 0.8 * r, -Math.sin(a) * 0.8 * r, Math.cos(a) * 0.8 * r, Math.sin(a) * 0.8 * r));
            }
        }),
        skin(Tier.PREMIUM, "panda", "Panda", new Color(240, 240, 240), (g, r, t, lx, ly) -> {
            box(g, new Color(245, 245, 245), -r, -r, 2 * r, 2 * r);
            Color blk = new Color(30, 30, 35);
            g.setColor(blk);
            g.fill(new Ellipse2D.Double(-1.05 * r, -1.05 * r, 0.6 * r, 0.6 * r));
            g.fill(new Ellipse2D.Double(0.45 * r, -1.05 * r, 0.6 * r, 0.6 * r));
            for (int sd = -1; sd <= 1; sd += 2) {
                AffineTransform o = g.getTransform();
                g.translate(sd * 0.36 * r, -0.12 * r);
                g.rotate(sd * -0.5);
                g.setColor(blk);
                g.fill(new Ellipse2D.Double(-0.2 * r, -0.28 * r, 0.4 * r, 0.56 * r));
                g.setTransform(o);
                dot(g, WHITE, sd * 0.36 * r + lx * 0.05 * r, -0.14 * r + ly * 0.05 * r, 0.1 * r);
                dot(g, blk, sd * 0.36 * r + lx * 0.09 * r, -0.14 * r + ly * 0.09 * r, 0.05 * r);
            }
            g.setColor(blk);
            g.fill(new Ellipse2D.Double(-0.12 * r, 0.18 * r, 0.24 * r, 0.15 * r));
            g.setStroke(new BasicStroke((float) Math.max(1, 0.06 * r), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.draw(new Arc2D.Double(-0.2 * r, 0.2 * r, 0.2 * r, 0.25 * r, 200, 140, Arc2D.OPEN));
            g.draw(new Arc2D.Double(0.0, 0.2 * r, 0.2 * r, 0.25 * r, 200, 140, Arc2D.OPEN));
        }),
        // ---- Más deluxe ----
        skin(Tier.DELUXE, "pixel", "Pixel", new Color(90, 255, 120), (g, r, t, lx, ly) -> {
            box(g, new Color(10, 20, 15), -r, -r, 2 * r, 2 * r);
            String[][] frames = {
                {"00100100", "00011000", "00111100", "01011010", "11111111", "10111101", "10100101", "00011000"},
                {"00100100", "10011001", "10111101", "11011011", "11111111", "00111100", "01000010", "10000001"}};
            String[] f = frames[(int) (t * 2) % 2];
            double c = 1.5 * r / 8;
            g.setColor(new Color(90, 255, 120));
            for (int y = 0; y < 8; y++)
                for (int x = 0; x < 8; x++)
                    if (f[y].charAt(x) == '1') g.fill(new Rectangle2D.Double(-0.75 * r + x * c, -0.75 * r + y * c, c - 0.5, c - 0.5));
        }),
        skin(Tier.DELUXE, "hipnosis", "Hipnosis", new Color(200, 120, 255), (g, r, t, lx, ly) -> {
            box(g, new Color(30, 10, 50), -r, -r, 2 * r, 2 * r);
            g.setStroke(new BasicStroke((float) (0.12 * r)));
            for (int k = 0; k < 7; k++) {
                double rad = 0.12 * r + k * 0.13 * r;
                g.setColor(k % 2 == 0 ? new Color(210, 130, 255) : WHITE);
                g.draw(new Arc2D.Double(-rad, -rad, 2 * rad, 2 * rad, -t * 240 + k * 45, 220, Arc2D.OPEN));
            }
        }),
        skin(Tier.DELUXE, "ajedrez", "Ajedrez", new Color(230, 230, 230), (g, r, t, lx, ly) -> {
            AffineTransform o = g.getTransform();
            g.rotate(t * 0.4);
            double c = r / 2.5;
            for (int y = -4; y < 4; y++)
                for (int x = -4; x < 4; x++)
                    box(g, (x + y) % 2 == 0 ? new Color(240, 240, 240) : new Color(25, 25, 30), x * c, y * c, c + 0.5, c + 0.5);
            g.setTransform(o);
        }),
        // ---- Más legendarias ----
        skin(Tier.LEGENDARIA, "planeta", "Planeta", new Color(255, 190, 120), (g, r, t, lx, ly) -> {
            box(g, new Color(8, 8, 25), -r, -r, 2 * r, 2 * r);
            for (int k = 0; k < 6; k++) dot(g, new Color(255, 255, 255, 170), (SEEDS[k] - 0.5) * 1.8 * r, (SEEDS[k + 3] - 0.5) * 1.8 * r, 0.03 * r);
            AffineTransform o = g.getTransform();
            g.rotate(-0.4);
            Ellipse2D ring = new Ellipse2D.Double(-0.95 * r, -0.25 * r, 1.9 * r, 0.5 * r);
            g.setStroke(new BasicStroke((float) (0.1 * r)));
            g.setColor(new Color(240, 210, 160));
            g.draw(new Arc2D.Double(ring.getBounds2D(), 0, 180, Arc2D.OPEN));   // parte de atrás del anillo
            g.setPaint(new RadialGradientPaint(new Point2D.Double(-0.2 * r, -0.2 * r), (float) (0.75 * r),
                new float[]{0f, 1f}, new Color[]{new Color(255, 215, 150), new Color(190, 100, 50)}));
            g.fill(new Ellipse2D.Double(-0.55 * r, -0.55 * r, 1.1 * r, 1.1 * r));
            g.setColor(new Color(170, 90, 50, 120));
            g.fill(new Rectangle2D.Double(-0.55 * r, -0.12 * r, 1.1 * r, 0.1 * r));
            g.setColor(new Color(240, 210, 160));
            g.draw(new Arc2D.Double(ring.getBounds2D(), 180, 180, Arc2D.OPEN)); // parte de delante
            g.setTransform(o);
        }),
        skin(Tier.LEGENDARIA, "tormenta", "Tormenta", new Color(150, 200, 255), (g, r, t, lx, ly) -> {
            g.setPaint(new GradientPaint(0, (float) -r, new Color(40, 40, 90), 0, (float) r, new Color(10, 10, 30)));
            g.fill(new Rectangle2D.Double(-r, -r, 2 * r, 2 * r));
            Random rnd = new Random((long) (t * 6));
            boolean flash = rnd.nextDouble() < 0.7;
            if (flash) {
                Path2D bolt = new Path2D.Double();
                double x = (rnd.nextDouble() - 0.5) * 0.6 * r, y = -r;
                bolt.moveTo(x, y);
                while (y < r) { y += 0.3 * r; x += (rnd.nextDouble() - 0.5) * 0.6 * r; bolt.lineTo(x, y); }
                g.setStroke(new BasicStroke((float) (0.22 * r), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g.setColor(new Color(120, 170, 255, 120));
                g.draw(bolt);
                g.setStroke(new BasicStroke((float) Math.max(1, 0.08 * r), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g.setColor(new Color(240, 250, 255));
                g.draw(bolt);
            }
        }),
        skin(Tier.LEGENDARIA, "fuego", "Fuego", new Color(255, 130, 30), (g, r, t, lx, ly) -> {
            box(g, new Color(90, 10, 5), -r, -r, 2 * r, 2 * r);
            Color[] cs = {new Color(220, 40, 20), new Color(255, 120, 20), new Color(255, 200, 50), new Color(255, 250, 200)};
            for (int layer = 0; layer < 4; layer++) {
                double sc = 1.0 - layer * 0.2;
                Path2D p = new Path2D.Double();
                p.moveTo(-0.9 * sc * r, r);
                int n = 5;
                for (int k = 0; k <= n; k++) {
                    double x = -0.9 * sc * r + k * 1.8 * sc * r / n;
                    double h = (0.6 + 0.35 * Math.sin(t * 9 + k * 1.7 + layer)) * sc * r;
                    p.lineTo(x - 0.1 * r, r - h * 0.5);
                    p.lineTo(x, r - h * 1.6);
                }
                p.lineTo(0.9 * sc * r, r);
                p.closePath();
                g.setColor(cs[layer]);
                g.fill(p);
            }
        }),
        // ---- Más exclusivas ----
        skin(Tier.EXCLUSIVA, "robot", "Robot", new Color(255, 60, 60), (g, r, t, lx, ly) -> {
            g.setPaint(new LinearGradientPaint(new Point2D.Double(-r, -r), new Point2D.Double(r, r),
                new float[]{0f, 1f}, new Color[]{new Color(210, 215, 225), new Color(90, 95, 110)}));
            g.fill(new Rectangle2D.Double(-r, -r, 2 * r, 2 * r));
            g.setColor(new Color(20, 20, 28));
            g.fill(new RoundRectangle2D.Double(-0.8 * r, -0.35 * r, 1.6 * r, 0.42 * r, 0.3 * r, 0.3 * r));
            double sx = Math.sin(t * 3) * 0.6 * r;
            g.setColor(new Color(255, 40, 40, 90));
            g.fill(new Ellipse2D.Double(sx - 0.3 * r, -0.3 * r, 0.6 * r, 0.32 * r));
            dot(g, new Color(255, 70, 60), sx, -0.14 * r, 0.1 * r);
            g.setColor(new Color(60, 60, 70));
            g.setStroke(new BasicStroke((float) Math.max(1, 0.05 * r)));
            for (int k = -2; k <= 2; k++) g.draw(new Line2D.Double(k * 0.15 * r, 0.3 * r, k * 0.15 * r, 0.55 * r));
            for (int sd = -1; sd <= 1; sd += 2) dot(g, new Color(150, 155, 165), sd * 0.7 * r, 0.5 * r, 0.07 * r);
        }),
        skin(Tier.EXCLUSIVA, "cronos", "Cronos", new Color(255, 215, 90), (g, r, t, lx, ly) -> {
            g.setPaint(new LinearGradientPaint(new Point2D.Double(-r, -r), new Point2D.Double(r, r),
                new float[]{0f, 0.5f, 1f}, new Color[]{new Color(255, 240, 160), new Color(220, 160, 30), new Color(140, 90, 10)}));
            g.fill(new Rectangle2D.Double(-r, -r, 2 * r, 2 * r));
            dot(g, new Color(250, 245, 230), 0, 0, 0.74 * r);
            g.setColor(new Color(60, 40, 20));
            g.setStroke(new BasicStroke((float) Math.max(1, 0.05 * r)));
            for (int k = 0; k < 12; k++) {
                double a = k * Math.PI / 6, in = k % 3 == 0 ? 0.5 : 0.6;
                g.draw(new Line2D.Double(Math.cos(a) * in * r, Math.sin(a) * in * r, Math.cos(a) * 0.68 * r, Math.sin(a) * 0.68 * r));
            }
            double am = t * 2.5 - Math.PI / 2, ah = t * 2.5 / 12 - Math.PI / 2;
            g.setStroke(new BasicStroke((float) Math.max(1.2, 0.08 * r), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.draw(new Line2D.Double(0, 0, Math.cos(ah) * 0.35 * r, Math.sin(ah) * 0.35 * r));
            g.setStroke(new BasicStroke((float) Math.max(1, 0.05 * r), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.draw(new Line2D.Double(0, 0, Math.cos(am) * 0.58 * r, Math.sin(am) * 0.58 * r));
            g.setColor(new Color(200, 40, 40));
            double as = t * 15;
            g.draw(new Line2D.Double(0, 0, Math.cos(as) * 0.62 * r, Math.sin(as) * 0.62 * r));
            dot(g, new Color(200, 150, 30), 0, 0, 0.08 * r);
        }),
        skin(Tier.EXCLUSIVA, "espectro", "Espectro", new Color(200, 170, 255), (g, r, t, lx, ly) -> {
            g.setPaint(new RadialGradientPaint(new Point2D.Double(0, 0), (float) r,
                new float[]{0f, 1f}, new Color[]{new Color(110, 60, 180), new Color(25, 10, 50)}));
            g.fill(new Rectangle2D.Double(-r, -r, 2 * r, 2 * r));
            double bob = Math.sin(t * 3) * 0.06 * r;
            Path2D gh = new Path2D.Double();
            gh.moveTo(-0.55 * r, 0.6 * r + bob);
            gh.lineTo(-0.55 * r, -0.1 * r + bob);
            gh.append(new Arc2D.Double(-0.55 * r, -0.65 * r + bob, 1.1 * r, 1.1 * r, 180, -180, Arc2D.OPEN), true);
            gh.lineTo(0.55 * r, 0.6 * r + bob);
            for (int k = 4; k >= 0; k--) {
                double x = -0.55 * r + k * 0.275 * r;
                gh.lineTo(x, (k % 2 == 0 ? 0.6 : 0.42) * r + bob + Math.sin(t * 6 + k) * 0.04 * r);
            }
            gh.closePath();
            g.setColor(new Color(255, 255, 255, 60));
            g.setStroke(new BasicStroke((float) (0.14 * r)));
            g.draw(gh);
            g.setColor(new Color(245, 240, 255, 235));
            g.fill(gh);
            g.setColor(new Color(30, 20, 50));
            g.fill(new Ellipse2D.Double(-0.3 * r + lx * 0.08 * r, -0.2 * r + bob + ly * 0.06 * r, 0.18 * r, 0.26 * r));
            g.fill(new Ellipse2D.Double(0.12 * r + lx * 0.08 * r, -0.2 * r + bob + ly * 0.06 * r, 0.18 * r, 0.26 * r));
            g.fill(new Ellipse2D.Double(-0.08 * r, 0.15 * r + bob, 0.16 * r, 0.12 * r));
        }),
    };

    static final Skin[] FLAGS = {
        flag("es", "España", RED, (g, r, t, lx, ly) ->
            hStripes(g, r, new Color[]{RED, YELLOW, RED}, new double[]{1, 2, 1})),
        flag("mx", "México", new Color(0, 130, 70), (g, r, t, lx, ly) -> {
            vStripes(g, r, new Color(0, 104, 71), WHITE, new Color(206, 17, 38));
            dot(g, new Color(140, 90, 40), 0, 0, 0.2 * r);
        }),
        flag("ar", "Argentina", new Color(117, 170, 219), (g, r, t, lx, ly) -> {
            Color c = new Color(117, 170, 219);
            hStripes(g, r, new Color[]{c, WHITE, c}, new double[]{1, 1, 1});
            g.setColor(new Color(246, 180, 14));
            g.fill(star(0, 0, 0.26 * r, 0.16 * r, 0));
            dot(g, new Color(246, 180, 14), 0, 0, 0.15 * r);
        }),
        flag("co", "Colombia", YELLOW, (g, r, t, lx, ly) ->
            hStripes(g, r, new Color[]{new Color(252, 209, 22), new Color(0, 56, 147), new Color(206, 17, 38)}, new double[]{2, 1, 1})),
        flag("cl", "Chile", new Color(0, 57, 166), (g, r, t, lx, ly) -> {
            hStripes(g, r, new Color[]{WHITE, new Color(213, 43, 30)}, new double[]{1, 1});
            box(g, new Color(0, 57, 166), -r, -r, r * 0.9, r);
            g.setColor(WHITE);
            g.fill(star(-r + 0.45 * r, -0.5 * r, 0.25 * r, 0.1 * r, 0));
        }),
        flag("pe", "Perú", RED, (g, r, t, lx, ly) ->
            vStripes(g, r, new Color(217, 16, 35), WHITE, new Color(217, 16, 35))),
        flag("ve", "Venezuela", YELLOW, (g, r, t, lx, ly) -> {
            hStripes(g, r, new Color[]{new Color(255, 204, 0), new Color(0, 36, 125), new Color(207, 20, 43)}, new double[]{1, 1, 1});
            for (int i = 0; i < 8; i++) {
                double a = Math.PI + Math.PI * (i + 0.5) / 8;
                dot(g, WHITE, Math.cos(a) * 0.42 * r, 0.15 * r + Math.sin(a) * 0.42 * r, 0.05 * r);
            }
        }),
        flag("ec", "Ecuador", YELLOW, (g, r, t, lx, ly) -> {
            hStripes(g, r, new Color[]{new Color(255, 221, 0), new Color(3, 78, 162), new Color(237, 28, 36)}, new double[]{2, 1, 1});
            dot(g, new Color(120, 160, 80), 0, 0, 0.2 * r);
            dot(g, new Color(150, 200, 255), 0, -0.03 * r, 0.12 * r);
        }),
        flag("bo", "Bolivia", new Color(0, 122, 51), (g, r, t, lx, ly) ->
            hStripes(g, r, new Color[]{new Color(213, 43, 30), new Color(249, 228, 0), new Color(0, 122, 51)}, new double[]{1, 1, 1})),
        flag("py", "Paraguay", new Color(0, 56, 168), (g, r, t, lx, ly) -> {
            hStripes(g, r, new Color[]{new Color(213, 43, 30), WHITE, new Color(0, 56, 168)}, new double[]{1, 1, 1});
            g.setColor(new Color(0, 56, 168));
            g.setStroke(new BasicStroke((float) Math.max(1, 0.04 * r)));
            g.draw(new Ellipse2D.Double(-0.17 * r, -0.17 * r, 0.34 * r, 0.34 * r));
            g.setColor(new Color(250, 200, 0));
            g.fill(star(0, 0, 0.1 * r, 0.04 * r, 0));
        }),
        flag("uy", "Uruguay", new Color(0, 56, 168), (g, r, t, lx, ly) -> {
            Color b = new Color(0, 56, 168);
            hStripes(g, r, new Color[]{WHITE, b, WHITE, b, WHITE, b, WHITE, b, WHITE}, new double[]{1, 1, 1, 1, 1, 1, 1, 1, 1});
            box(g, WHITE, -r, -r, 0.95 * r, 2 * r * 5 / 9);
            g.setColor(new Color(252, 209, 22));
            g.fill(star(-0.52 * r, -0.45 * r, 0.3 * r, 0.17 * r, 0));
            dot(g, new Color(252, 209, 22), -0.52 * r, -0.45 * r, 0.15 * r);
        }),
        flag("cu", "Cuba", new Color(0, 42, 143), (g, r, t, lx, ly) -> {
            Color b = new Color(0, 42, 143);
            hStripes(g, r, new Color[]{b, WHITE, b, WHITE, b}, new double[]{1, 1, 1, 1, 1});
            Path2D tri = new Path2D.Double();
            tri.moveTo(-r, -r); tri.lineTo(-r, r); tri.lineTo(0.05 * r, 0); tri.closePath();
            g.setColor(new Color(207, 20, 43)); g.fill(tri);
            g.setColor(WHITE); g.fill(star(-0.62 * r, 0, 0.25 * r, 0.1 * r, 0));
        }),
        flag("do", "R. Dominicana", new Color(0, 45, 98), (g, r, t, lx, ly) -> {
            Color b = new Color(0, 45, 98), rd = new Color(206, 17, 38);
            box(g, b, -r, -r, r, r); box(g, rd, 0, -r, r, r);
            box(g, rd, -r, 0, r, r); box(g, b, 0, 0, r, r);
            box(g, WHITE, -r, -0.15 * r, 2 * r, 0.3 * r);
            box(g, WHITE, -0.15 * r, -r, 0.3 * r, 2 * r);
            dot(g, new Color(0, 110, 60), 0, 0, 0.12 * r);
        }),
        flag("pr", "Puerto Rico", new Color(0, 80, 240), (g, r, t, lx, ly) -> {
            Color rd = new Color(237, 0, 0);
            hStripes(g, r, new Color[]{rd, WHITE, rd, WHITE, rd}, new double[]{1, 1, 1, 1, 1});
            Path2D tri = new Path2D.Double();
            tri.moveTo(-r, -r); tri.lineTo(-r, r); tri.lineTo(0.15 * r, 0); tri.closePath();
            g.setColor(new Color(0, 80, 240)); g.fill(tri);
            g.setColor(WHITE); g.fill(star(-0.55 * r, 0, 0.25 * r, 0.1 * r, 0));
        }),
        flag("cr", "Costa Rica", new Color(0, 43, 127), (g, r, t, lx, ly) -> {
            Color b = new Color(0, 43, 127);
            hStripes(g, r, new Color[]{b, WHITE, new Color(206, 17, 38), WHITE, b}, new double[]{1, 1, 2, 1, 1});
        }),
        flag("pa", "Panamá", new Color(218, 18, 26), (g, r, t, lx, ly) -> {
            Color b = new Color(7, 35, 87), rd = new Color(218, 18, 26);
            box(g, WHITE, -r, -r, r, r); box(g, rd, 0, -r, r, r);
            box(g, b, -r, 0, r, r); box(g, WHITE, 0, 0, r, r);
            g.setColor(b); g.fill(star(-0.45 * r, -0.45 * r, 0.25 * r, 0.1 * r, 0));
            g.setColor(rd); g.fill(star(0.45 * r, 0.45 * r, 0.25 * r, 0.1 * r, 0));
        }),
        flag("hn", "Honduras", new Color(0, 115, 207), (g, r, t, lx, ly) -> {
            Color b = new Color(0, 115, 207);
            hStripes(g, r, new Color[]{b, WHITE, b}, new double[]{1, 1, 1});
            g.setColor(b);
            double[][] st = {{0, 0}, {-0.4, -0.12}, {-0.4, 0.12}, {0.4, -0.12}, {0.4, 0.12}};
            for (double[] p : st) g.fill(star(p[0] * r, p[1] * r, 0.11 * r, 0.045 * r, 0));
        }),
        flag("gt", "Guatemala", new Color(73, 151, 208), (g, r, t, lx, ly) -> {
            vStripes(g, r, new Color(73, 151, 208), WHITE, new Color(73, 151, 208));
            g.setColor(new Color(60, 140, 60));
            g.setStroke(new BasicStroke((float) Math.max(1, 0.06 * r)));
            g.draw(new Arc2D.Double(-0.25 * r, -0.25 * r, 0.5 * r, 0.5 * r, 200, 140, Arc2D.OPEN));
            dot(g, new Color(90, 170, 90), 0, -0.05 * r, 0.08 * r);
        }),
        flag("sv", "El Salvador", new Color(0, 71, 171), (g, r, t, lx, ly) -> {
            Color b = new Color(0, 71, 171);
            hStripes(g, r, new Color[]{b, WHITE, b}, new double[]{1, 1, 1});
            Path2D tri = new Path2D.Double();
            tri.moveTo(0, -0.2 * r); tri.lineTo(0.18 * r, 0.12 * r); tri.lineTo(-0.18 * r, 0.12 * r); tri.closePath();
            g.setColor(new Color(240, 200, 40)); g.fill(tri);
        }),
        flag("us", "EE. UU.", new Color(60, 59, 110), (g, r, t, lx, ly) -> {
            Color rd = new Color(178, 34, 52);
            Color[] cs = new Color[13]; double[] ws = new double[13];
            for (int k = 0; k < 13; k++) { cs[k] = k % 2 == 0 ? rd : WHITE; ws[k] = 1; }
            hStripes(g, r, cs, ws);
            box(g, new Color(60, 59, 110), -r, -r, 1.0 * r, 2 * r * 7 / 13);
            for (int y = 0; y < 4; y++) for (int x = 0; x < 4; x++)
                dot(g, WHITE, -0.85 * r + x * 0.24 * r + (y % 2) * 0.12 * r, -0.85 * r + y * 0.22 * r, 0.04 * r);
        }),
        flag("pt", "Portugal", new Color(0, 102, 0), (g, r, t, lx, ly) -> {
            box(g, new Color(0, 102, 0), -r, -r, 0.8 * r, 2 * r);
            box(g, new Color(255, 0, 0), -0.2 * r, -r, 1.2 * r, 2 * r);
            dot(g, new Color(255, 220, 0), -0.2 * r, 0, 0.34 * r);
            dot(g, new Color(255, 0, 0), -0.2 * r, 0, 0.22 * r);
            dot(g, WHITE, -0.2 * r, 0, 0.12 * r);
        }),
        flag("gb", "Reino Unido", new Color(1, 33, 105), (g, r, t, lx, ly) -> {
            box(g, new Color(1, 33, 105), -r, -r, 2 * r, 2 * r);
            g.setStroke(new BasicStroke((float) (0.4 * r)));
            g.setColor(WHITE);
            g.draw(new Line2D.Double(-r, -r, r, r)); g.draw(new Line2D.Double(-r, r, r, -r));
            g.setStroke(new BasicStroke((float) (0.14 * r)));
            g.setColor(new Color(200, 16, 46));
            g.draw(new Line2D.Double(-r, -r, r, r)); g.draw(new Line2D.Double(-r, r, r, -r));
            box(g, WHITE, -r, -0.28 * r, 2 * r, 0.56 * r); box(g, WHITE, -0.28 * r, -r, 0.56 * r, 2 * r);
            box(g, new Color(200, 16, 46), -r, -0.16 * r, 2 * r, 0.32 * r); box(g, new Color(200, 16, 46), -0.16 * r, -r, 0.32 * r, 2 * r);
        }),
        flag("fr", "Francia", new Color(0, 85, 164), (g, r, t, lx, ly) ->
            vStripes(g, r, new Color(0, 85, 164), WHITE, new Color(239, 65, 53))),
        flag("it", "Italia", new Color(0, 146, 70), (g, r, t, lx, ly) ->
            vStripes(g, r, new Color(0, 146, 70), WHITE, new Color(206, 43, 55))),
        flag("de", "Alemania", new Color(221, 0, 0), (g, r, t, lx, ly) ->
            hStripes(g, r, new Color[]{Color.BLACK, new Color(221, 0, 0), new Color(255, 206, 0)}, new double[]{1, 1, 1})),
        flag("br", "Brasil", new Color(0, 156, 59), (g, r, t, lx, ly) -> {
            box(g, new Color(0, 156, 59), -r, -r, 2 * r, 2 * r);
            Path2D d = new Path2D.Double();
            d.moveTo(0, -0.75 * r); d.lineTo(0.9 * r, 0); d.lineTo(0, 0.75 * r); d.lineTo(-0.9 * r, 0); d.closePath();
            g.setColor(new Color(255, 223, 0)); g.fill(d);
            dot(g, new Color(0, 39, 118), 0, 0, 0.4 * r);
            g.setColor(WHITE);
            g.setStroke(new BasicStroke((float) Math.max(1, 0.07 * r)));
            g.draw(new Arc2D.Double(-0.55 * r, -0.25 * r, 1.1 * r, 0.9 * r, 20, 140, Arc2D.OPEN));
        }),
        flag("jp", "Japón", RED, (g, r, t, lx, ly) -> {
            box(g, WHITE, -r, -r, 2 * r, 2 * r);
            dot(g, new Color(188, 0, 45), 0, 0, 0.55 * r);
        }),
    };

    // ---------- Packs de apoyo ----------
    static class Pack {
        final String id, name, price, desc, save; final Tier[] tiers; final Color color; final String[] preview;
        Pack(String id, String name, String price, String desc, String save, Color color, String[] preview, Tier... tiers) {
            this.id = id; this.name = name; this.price = price; this.desc = desc; this.save = save;
            this.color = color; this.preview = preview; this.tiers = tiers;
        }
        String url() { return switch (id) { case "banderas" -> PAGO_BANDERAS_URL; case "exclusivo" -> PAGO_EXCLUSIVO_URL; default -> PAGO_COMPLETO_URL; }; }
        String productId() { return switch (id) { case "banderas" -> PAGO_BANDERAS_ID; case "exclusivo" -> PAGO_EXCLUSIVO_ID; default -> PAGO_COMPLETO_ID; }; }
    }
    static final Pack[] PACKS = {
        new Pack("banderas", "Pack Banderas", "2,99 €", "Las 27 banderas para tu bolita y tus ecos + insignia de apoyo", null,
            new Color(90, 200, 255), new String[]{"es", "mx", "ar"}, Tier.PAIS),
        new Pack("exclusivo", "Pack Exclusivo", "4,99 €", "Los 6 diseños exclusivos con destellos de colores + insignia de apoyo", null,
            new Color(255, 70, 130), new String[]{"dragon", "agujero", "cronos"}, Tier.EXCLUSIVA),
        new Pack("completo", "Pack Completo", "5,99 €", "Todo: las 27 banderas y los 6 exclusivos + insignia de apoyo", "AHORRAS 1,99 €",
            new Color(255, 200, 60), new String[]{"aurora", "co", "espectro"}, Tier.PAIS, Tier.EXCLUSIVA),
    };
    static Pack packById(String id) { for (Pack p : PACKS) if (p.id.equals(id)) return p; return null; }
    static Pack packFor(Tier t) { return t == Tier.PAIS ? PACKS[0] : PACKS[1]; }

    static Skin skinById(String id) {
        for (Skin s : SPECIAL) if (s.id.equals(id)) return s;
        for (Skin s : FLAGS) if (s.id.equals(id)) return s;
        return SPECIAL[0];
    }

    static class Particle { double x, y, vx, vy, life, max, size; Color c; }

    // ---------- Estado ----------
    St st = St.MENU;
    double px, py, mx = CX, my = CY;
    double starX, starY;
    List<float[]> rec = new ArrayList<>();
    final List<List<float[]>> ghosts = new ArrayList<>();
    final ArrayDeque<double[]> trail = new ArrayDeque<>();
    final List<Particle> parts = new ArrayList<>();
    final Random fx = new Random();
    Random rng;
    boolean daily, impossible;
    int level;          // índice de la arena en la que se juega
    Arena playing = ARENAS[0];
    double pathScroll;
    // Arena Imposible
    int impBest, pendingScore, lastRankPos = -1;
    boolean impNewBest;
    String playerName = "", nameInput = "";
    String nickMsg = "";            // mensaje en la pantalla del nickname
    boolean nickBusy, nickRegistered, changingNick;
    int pendingBest;                // récord pendiente de subir al servidor
    int rankTab;                    // 0 = mundial, 1 = este dispositivo
    double helpScroll, helpH;
    // Pantalla: el juego se dibuja a 480x720 y se escala para llenar la ventana
    boolean fullscreen = true;
    double viewScale = 1, viewX, viewY;
    static JFrame frame;
    // Packs comprados y canje de códigos
    final Set<String> packs = new HashSet<>();
    String codeInput = "", codeMsg = "";
    boolean codeBusy;
    final List<Object[]> ranking = new ArrayList<>();   // {nombre, estrellas, fecha}
    int stars;          // estrellas conseguidas en esta partida
    int coins, crowns, bestDaily;
    int lastDelta, crownsBefore;   // resultado de la última partida
    boolean newArena;              // ¿la última partida desbloqueó arena?
    double vx, vy;                 // velocidad (para el hielo)
    String selected = "clasico";
    final Set<String> owned = new HashSet<>();
    int shopTab;              // 0 = especiales, 1 = países
    double shopScroll;
    Skin confirm;             // compra pendiente de confirmar
    String toast = ""; double toastT;
    double lookX, lookY;      // hacia dónde se mueve la bolita (para los ojos)
    double animT, clearT, overT, shake;
    String overMsg = "", banner = "", subBanner = "";

    final Preferences prefs = Preferences.userRoot().node("eco-juego-prototipo");
    final long today = LocalDate.now().toEpochDay();
    final int dailyLevel = (int) (today % ARENAS.length);

    final Rectangle btnPlay = new Rectangle(W / 2 - 140, 352, 280, 50);
    final Rectangle btnPath = new Rectangle(W / 2 - 140, 410, 280, 50);
    final Rectangle btnImp = new Rectangle(W / 2 - 140, 468, 280, 50);
    final Rectangle btnDaily = new Rectangle(W / 2 - 140, 526, 280, 50);
    final Rectangle btnShop = new Rectangle(W / 2 - 140, 584, 280, 50);
    final Rectangle btnImpPlay = new Rectangle(40, 612, 190, 52), btnImpBack = new Rectangle(250, 612, 190, 52);
    final Rectangle btnSaveName = new Rectangle(W / 2 - 110, 440, 220, 54);
    final Rectangle btnSaveNick2 = new Rectangle(40, 440, 190, 54), btnCancelNick = new Rectangle(250, 440, 190, 54);
    final Rectangle tabWorld = new Rectangle(40, 114, 195, 32), tabLocal = new Rectangle(245, 114, 195, 32);
    final Rectangle btnNick = new Rectangle(W - 180, 542, 120, 38);
    static final double helpX = 38, helpY = 38;
    final Rectangle btnBack = new Rectangle(W / 2 - 100, H - 90, 200, 52);

    long last = System.nanoTime();
    double acc = 0;

    Eco() {
        setPreferredSize(new Dimension(W, H));
        setBackground(Color.BLACK);
        load();
        MouseAdapter m = new MouseAdapter() {
            @Override public void mouseMoved(MouseEvent e) { mx = gx(e); my = gy(e); }
            @Override public void mouseDragged(MouseEvent e) { mx = gx(e); my = gy(e); if (dragging != 0) dragSlider((int) gx(e)); }
            @Override public void mousePressed(MouseEvent e) { requestFocusInWindow(); mx = gx(e); my = gy(e); click(new Point((int) mx, (int) my)); }
            @Override public void mouseReleased(MouseEvent e) { if (dragging != 0) { dragging = 0; Audio.save(prefs); Audio.play("click"); } }
        };
        addMouseListener(m);
        addMouseMotionListener(m);
        addMouseWheelListener(e -> {
            if (st == St.SHOP && confirm == null) shopScroll += e.getWheelRotation() * 45;
            if (st == St.PATH) pathScroll = clamp(pathScroll + e.getWheelRotation() * 50, 0, maxPathScroll());
            if (st == St.HELP) helpScroll = clamp(helpScroll + e.getWheelRotation() * 50, 0, Math.max(0, helpH - (H - 200)));
        });
        setFocusable(true);
        addKeyListener(new KeyAdapter() {
            @Override public void keyTyped(KeyEvent e) {
                char c = e.getKeyChar();
                if (st == St.NAME && !nickBusy && nameInput.length() < 12 && String.valueOf(c).matches("[A-Za-z0-9_ñÑ]"))
                    nameInput += c;
                if (st == St.REDEEM && !codeBusy && !e.isControlDown() && codeInput.length() < 48 && String.valueOf(c).matches("[A-Za-z0-9-]"))
                    codeInput += Character.toUpperCase(c);
            }
            @Override public void keyPressed(KeyEvent e) {
                if (e.getKeyCode() == KeyEvent.VK_F11) { toggleFullscreen(); return; }
                if (e.getKeyCode() == KeyEvent.VK_ESCAPE && fullscreen && st != St.NAME && st != St.REDEEM) { toggleFullscreen(); return; }
                if (st == St.REDEEM && !codeBusy) {
                    if (e.getKeyCode() == KeyEvent.VK_V && (e.isControlDown() || e.isMetaDown())) {
                        try {
                            String clip = (String) Toolkit.getDefaultToolkit().getSystemClipboard().getData(java.awt.datatransfer.DataFlavor.stringFlavor);
                            codeInput = clip.replaceAll("[^A-Za-z0-9-]", "").toUpperCase();
                            if (codeInput.length() > 48) codeInput = codeInput.substring(0, 48);
                        } catch (Exception ignored) { }
                        return;
                    }
                    if (e.getKeyCode() == KeyEvent.VK_BACK_SPACE && !codeInput.isEmpty()) codeInput = codeInput.substring(0, codeInput.length() - 1);
                    if (e.getKeyCode() == KeyEvent.VK_ENTER) redeemCode();
                    if (e.getKeyCode() == KeyEvent.VK_ESCAPE) { st = St.SHOP; }
                    return;
                }
                if (st == St.NAME) {
                    if (e.getKeyCode() == KeyEvent.VK_BACK_SPACE && !nameInput.isEmpty()) nameInput = nameInput.substring(0, nameInput.length() - 1);
                    if (e.getKeyCode() == KeyEvent.VK_ENTER) confirmNickname();
                }
            }
        });
        new javax.swing.Timer(8, e -> tick()).start();
        Audio.load(prefs);
        Audio.init();   // genera la música y los efectos en segundo plano
        if (playerName.isEmpty()) { st = St.NAME; nameInput = ""; }   // primera vez: elegir nickname
        else syncOnline();
    }

    // ---------- Guardado ----------
    void load() {
        crowns = prefs.getInt("crowns", 0);
        bestDaily = prefs.getInt("daily_" + today, 0);
        coins = prefs.getInt("coins", 0);
        owned.clear();
        owned.add("clasico");
        owned.addAll(Arrays.asList(prefs.get("ownedSkins", "").split(",")));
        owned.remove("");
        selected = prefs.get("skinId", "clasico");
        impBest = prefs.getInt("impBest", 0);
        playerName = prefs.get("playerName", "");
        nickRegistered = prefs.getBoolean("nickRegistered", false);
        fullscreen = prefs.getBoolean("fullscreen", true);
        packs.clear();
        packs.addAll(Arrays.asList(prefs.get("packs", "").split(",")));
        packs.remove("");
        applyPacks();
        pendingBest = prefs.getInt("pendingBest", 0);
        ranking.clear();
        for (String line : prefs.get("impRanking", "").split("\n")) {
            String[] f = line.split("\t");
            if (f.length == 3) try { ranking.add(new Object[]{f[0], Integer.parseInt(f[1]), f[2]}); } catch (NumberFormatException ignored) { }
        }
    }
    void save() {
        prefs.putInt("crowns", crowns);
        prefs.putInt("daily_" + today, bestDaily);
        prefs.putInt("coins", coins);
        prefs.put("ownedSkins", String.join(",", owned));
        prefs.put("skinId", selected);
        prefs.putInt("impBest", impBest);
        prefs.put("playerName", playerName);
        prefs.putBoolean("nickRegistered", nickRegistered);
        prefs.putBoolean("fullscreen", fullscreen);
        prefs.put("packs", String.join(",", packs));
        prefs.putInt("pendingBest", pendingBest);
        StringBuilder sb = new StringBuilder();
        for (Object[] e : ranking) sb.append(sb.length() > 0 ? "\n" : "").append(e[0]).append('\t').append(e[1]).append('\t').append(e[2]);
        prefs.put("impRanking", sb.toString());
    }

    Arena lvl() { return playing; }
    /** Arena actual del jugador según sus coronas. */
    Arena myArena() { return ARENAS[arenaFor(crowns)]; }
    /** Arena cuyo estilo se usa para pintar el fondo. */
    Arena themeArena() { return (st == St.PLAY || st == St.CLEAR || st == St.OVER) ? lvl() : myArena(); }
    double roundTime() { return lvl().time; }
    /** Tiempo dentro de la ronda actual (las placas se mueven según este reloj). */
    double roundT() { return Math.max(0, rec.size() - 1) * DT; }

    // ---------- Bucle ----------
    void tick() {
        long now = System.nanoTime();
        acc += (now - last) / 1e9;
        last = now;
        if (acc > 0.25) acc = 0.25;
        while (acc >= DT) { update(); acc -= DT; }
        repaint();
    }

    void update() {
        animT += DT;
        shake *= 0.88;
        toastT -= DT;
        for (Iterator<Particle> it = parts.iterator(); it.hasNext(); ) {
            Particle p = it.next();
            p.x += p.vx * DT; p.y += p.vy * DT;
            p.vx *= 0.96; p.vy *= 0.96;
            p.life -= DT;
            if (p.life <= 0) it.remove();
        }
        switch (st) {
            case PLAY -> stepPlay();
            case CLEAR -> { clearT -= DT; if (clearT <= 0) startRound(); }
            case OVER -> {
                double before = overT;
                overT += DT;
                if (newArena && before < 1.2 && overT >= 1.2) Audio.play("fanfare");
            }
            default -> { }
        }
    }

    void startGame(boolean isDaily) {
        daily = isDaily;
        impossible = false;
        level = isDaily ? dailyLevel : arenaFor(crowns);
        playing = ARENAS[level];
        rng = isDaily ? new Random(today * 7919L + 13) : new Random();
        ghosts.clear();
        stars = 0;
        startRound();
        banner = isDaily ? "RETO DIARIO" : lvl().name.toUpperCase();
        subBanner = lvl().hint;
        st = St.CLEAR;
        clearT = 1.8;
    }

    void startImpossible() {
        daily = false;
        impossible = true;
        playing = IMPOSSIBLE;
        rng = new Random();
        ghosts.clear();
        stars = 0;
        startRound();
        banner = "ARENA IMPOSIBLE";
        subBanner = IMPOSSIBLE.hint;
        st = St.CLEAR;
        clearT = 1.8;
    }

    // ---------- Clasificación de la Arena Imposible ----------
    boolean rankQualifies(int score) {
        return score > 0 && (ranking.size() < RANK_SIZE || score > (int) ranking.get(RANK_SIZE - 1)[1]);
    }
    int rankPosFor(int score) {
        int pos = 0;
        while (pos < ranking.size() && (int) ranking.get(pos)[1] >= score) pos++;
        return pos;
    }
    /** Mete una marca en la clasificación local (con tu nickname). */
    void addLocalRank(int score) {
        if (!rankQualifies(score)) return;
        int pos = rankPosFor(score);
        ranking.add(pos, new Object[]{playerName.isEmpty() ? "Jugador" : playerName, score,
                LocalDate.now().getDayOfMonth() + "/" + LocalDate.now().getMonthValue()});
        while (ranking.size() > RANK_SIZE) ranking.remove(ranking.size() - 1);
        lastRankPos = pos;
    }

    // ---------- Nickname y servidor ----------
    static boolean validNick(String n) { return n.matches("[A-Za-z0-9_ñÑ]{3,12}"); }

    void confirmNickname() {
        if (nickBusy) return;
        String n = nameInput.trim();
        if (!validNick(n)) { nickMsg = "Usa de 3 a 12 letras, números o _ (sin espacios)"; Audio.play("timeout"); return; }
        if (changingNick && n.equals(playerName)) { st = St.SETTINGS; return; }
        if (!Online.configured()) { acceptNick(n, false); return; }
        nickBusy = true;
        nickMsg = "Comprobando nickname...";
        Online.run(() -> {
            String r = Online.registerNickname(prefs, n);
            if (r.equals("ok")) Online.freshAccount = false;
            SwingUtilities.invokeLater(() -> onNickResult(n, r));
        });
    }

    void onNickResult(String n, String r) {
        nickBusy = false;
        switch (r) {
            case "ok" -> { acceptNick(n, true); syncOnline(); }
            case "taken" -> { nickMsg = "«" + n + "» ya está cogido. Prueba otro."; Audio.play("timeout"); }
            default -> { // sin conexión: lo guardamos y se registrará más tarde
                acceptNick(n, false);
                showToast("Sin conexión: tu nickname se registrará más tarde");
            }
        }
    }

    void acceptNick(String n, boolean registered) {
        playerName = n;
        nickRegistered = registered;
        for (Object[] e : ranking) if (changingNick && e[0].equals(nameInputOld)) e[0] = n;
        nickMsg = "";
        save();
        Audio.play("coin");
        st = changingNick ? St.SETTINGS : St.MENU;
        changingNick = false;
    }
    String nameInputOld = "";

    /** Sincroniza en segundo plano: sesión, nickname pendiente, récord pendiente y clasificación. */
    void syncOnline() {
        if (!Online.configured() || Online.busy) return;
        final String nick = playerName;
        final boolean needReg = !nickRegistered && !nick.isEmpty();
        final int best = pendingBest;
        Online.run(() -> {
            boolean session = Online.ensureSession(prefs);
            boolean mustReg = !nick.isEmpty() && (needReg || Online.freshAccount);
            String reg = !session ? "offline" : mustReg ? Online.registerNickname(prefs, nick) : "ok";
            if (reg.equals("ok")) Online.freshAccount = false;
            boolean sent = false;
            if (reg.equals("ok") && best > 0) sent = Online.submitScore(prefs, best);
            Online.refreshBoard(prefs);
            final boolean sentF = sent;
            SwingUtilities.invokeLater(() -> {
                if (mustReg && reg.equals("ok")) { nickRegistered = true; save(); }
                if (mustReg && reg.equals("taken")) {
                    changingNick = false;
                    nameInput = "";
                    nickMsg = "Alguien ya usa «" + nick + "». Elige otro nickname.";
                    playerName = "";
                    save();
                    if (st != St.PLAY && st != St.CLEAR) st = St.NAME;
                }
                if (sentF && pendingBest == best) { pendingBest = 0; save(); }
            });
        });
    }

    void startRound() {
        px = CX; py = CY;
        vx = 0; vy = 0;
        rec = new ArrayList<>();
        rec.add(new float[]{(float) px, (float) py});
        trail.clear();
        double minDist = 140 + Math.min(stars * 6, 110);
        for (int tries = 0; tries < 2000; tries++) {
            starX = 40 + rng.nextDouble() * (W - 80);
            starY = TOP + 30 + rng.nextDouble() * (H - TOP - 70);
            if (Math.hypot(starX - CX, starY - CY) < minDist) continue;
            boolean free = true;
            for (Plate p : lvl().plates) {
                Rectangle2D s = p.swept();
                Rectangle2D grown = new Rectangle2D.Double(s.getX() - STAR_R - 8, s.getY() - STAR_R - 8,
                        s.getWidth() + 2 * (STAR_R + 8), s.getHeight() + 2 * (STAR_R + 8));
                if (grown.contains(starX, starY)) { free = false; break; }
            }
            if (free) break;
        }
        st = St.PLAY;
    }

    void stepPlay() {
        double t = rec.size() * DT;

        double dx = mx - px, dy = my - py, d = Math.hypot(dx, dy);
        if (lvl().ice) {
            // Hielo: aceleras poco a poco y derrapas al frenar
            double want = Math.min(SPEED, d * 5);
            double wx = d > 0.5 ? dx / d * want : 0, wy = d > 0.5 ? dy / d * want : 0;
            vx += (wx - vx) * ICE_GRIP;
            vy += (wy - vy) * ICE_GRIP;
            px += vx * DT; py += vy * DT;
            double sp = Math.hypot(vx, vy);
            if (sp > 20) { lookX = lookX * 0.8 + vx / sp * 0.2; lookY = lookY * 0.8 + vy / sp * 0.2; }
        } else {
            // Normal: vas directo hacia el ratón con velocidad máxima
            double max = SPEED * DT;
            if (d > max) { px += dx / d * max; py += dy / d * max; } else { px = mx; py = my; }
            if (d > 2) { lookX = lookX * 0.8 + dx / d * 0.2; lookY = lookY * 0.8 + dy / d * 0.2; }
        }

        // Los obstáculos te bloquean (y los móviles te empujan)
        double bx = px, by = py;
        for (int pass = 0; pass < 2; pass++) {
            for (Plate p : lvl().plates) pushOut(p.at(t));
            px = clamp(px, R, W - R);
            py = clamp(py, TOP + R, H - R);
        }
        if (px != bx) vx *= -0.3;   // rebote suave contra la pared en el hielo
        if (py != by) vy *= -0.3;
        for (Plate p : lvl().plates) {
            if (circleHitsRect(px, py, R - 3, p.at(t))) { die("¡Aplastado!"); return; }
        }

        rec.add(new float[]{(float) px, (float) py});
        if (skin().tier.shiny() && rec.size() % 3 == 0) sparkle();
        trail.addFirst(new double[]{px, py});
        while (trail.size() > 14) trail.removeLast();

        int f = rec.size() - 1;
        if (t > GRACE) {
            for (List<float[]> g : ghosts) {
                float[] p = g.get(f % g.size()); // los ecos repiten su recorrido en bucle
                if (Math.hypot(p[0] - px, p[1] - py) < R * 2 * 0.85) { die("¡Te atrapó tu eco!"); return; }
            }
        }
        if (Math.hypot(starX - px, starY - py) < R + STAR_R) { gotStar(); return; }
        if (t >= roundTime()) die("¡Se acabó el tiempo!");
    }

    void gotStar() {
        ghosts.add(rec);
        stars++;
        coins += daily ? 2 : 1;
        burst(starX, starY, new Color(255, 230, 90), 30);
        Audio.play("star");
        banner = "";
        subBanner = "";
        clearT = 0.7;
        if (daily) bestDaily = Math.max(bestDaily, stars);
        if (impossible && stars % 10 == 0) {   // cada 10 estrellas, un aviso
            banner = stars + " ESTRELLAS";
            subBanner = ghosts.size() + " ecos te persiguen...";
            clearT = 1.1;
        }
        else if (!impossible && (stars == 4 || stars == 8)) {   // avisos de coronas
            banner = "+" + crownDelta(stars) + " CORONAS";
            subBanner = stars == 4 ? "Ya no pierdes coronas. ¡Sigue!" : "¡Recompensa máxima asegurada!";
            clearT = 1.3;
            burst(CX, CY, new Color(255, 205, 60), 50);
            Audio.play("coin");
        }
        st = St.CLEAR;
        save();
    }

    void pushOut(Rectangle2D r) {
        double nx = clamp(px, r.getMinX(), r.getMaxX());
        double ny = clamp(py, r.getMinY(), r.getMaxY());
        double ddx = px - nx, ddy = py - ny, dist = Math.hypot(ddx, ddy);
        if (dist >= R) return;
        if (dist > 1e-6) {
            px = nx + ddx / dist * R;
            py = ny + ddy / dist * R;
        } else { // el centro está dentro: sal por el lado más cercano
            double l = px - r.getMinX(), rr = r.getMaxX() - px, u = py - r.getMinY(), b = r.getMaxY() - py;
            double m = Math.min(Math.min(l, rr), Math.min(u, b));
            if (m == l) px = r.getMinX() - R; else if (m == rr) px = r.getMaxX() + R;
            else if (m == u) py = r.getMinY() - R; else py = r.getMaxY() + R;
        }
    }

    static boolean circleHitsRect(double cx, double cy, double rad, Rectangle2D r) {
        double nx = clamp(cx, r.getMinX(), r.getMaxX()), ny = clamp(cy, r.getMinY(), r.getMaxY());
        return Math.hypot(cx - nx, cy - ny) < rad;
    }

    void die(String msg) {
        overMsg = msg;
        Audio.play(msg.contains("tiempo") ? "timeout" : "death");
        burst(px, py, new Color(255, 70, 90), 45);
        shake = 14;
        newArena = false;
        lastDelta = 0;
        crownsBefore = crowns;
        impNewBest = false;
        if (impossible) {
            if (stars > impBest) { impBest = stars; impNewBest = true; }
            addLocalRank(stars);
            if (stars > 0 && stars >= impBest) { pendingBest = Math.max(pendingBest, stars); }
        } else if (!daily) {
            int before = arenaFor(crowns);
            int floor = ARENAS[before].crowns;      // nunca bajas de tu arena
            crowns = Math.max(floor, crowns + crownDelta(stars));
            lastDelta = crowns - crownsBefore;
            int after = arenaFor(crowns);
            if (after > before) {
                newArena = true;
                coins += ARENA_BONUS * (after - before);   // bonus por arena superada
                Arena a = ARENAS[after];
                if (a.reward != null) owned.add(a.reward);   // premio de la arena
            }
        }
        save();
        if (impossible) syncOnline();
        overT = 0;
        st = St.OVER;
    }

    /** Destellos que dejan las bolitas legendarias y exclusivas. */
    void sparkle() {
        Particle p = new Particle();
        p.x = px + (fx.nextDouble() - 0.5) * R * 1.6;
        p.y = py + (fx.nextDouble() - 0.5) * R * 1.6;
        p.vx = (fx.nextDouble() - 0.5) * 30; p.vy = (fx.nextDouble() - 0.5) * 30;
        p.max = p.life = 0.5 + fx.nextDouble() * 0.3;
        p.size = 2 + fx.nextDouble() * 3;
        p.c = skin().tier == Tier.EXCLUSIVA ? Color.getHSBColor(fx.nextFloat(), 0.6f, 1f) : skin().trail;
        parts.add(p);
    }

    void burst(double x, double y, Color c, int n) {
        for (int i = 0; i < n; i++) {
            Particle p = new Particle();
            double a = fx.nextDouble() * Math.PI * 2, s = 80 + fx.nextDouble() * 320;
            p.x = x; p.y = y; p.vx = Math.cos(a) * s; p.vy = Math.sin(a) * s;
            p.max = p.life = 0.4 + fx.nextDouble() * 0.6;
            p.size = 2 + fx.nextDouble() * 4;
            p.c = c;
            parts.add(p);
        }
    }

    void click(Point p) {
        if (st != St.PLAY && st != St.CLEAR && st != St.SETTINGS) Audio.play("click");
        switch (st) {
            case MENU -> {
                if (p.distance(gearX, gearY) < 24) st = St.SETTINGS;
                else if (btnPlay.contains(p)) startGame(false);
                else if (btnPath.contains(p)) openPath();
                else if (btnImp.contains(p)) { lastRankPos = -1; st = St.IMPOSSIBLE; syncOnline(); }
                else if (p.distance(helpX, helpY) < 24) { helpScroll = 0; st = St.HELP; }
                else if (btnDaily.contains(p)) startGame(true);
                else if (btnShop.contains(p)) st = St.SHOP;
            }
            case OVER -> {
                if (overT <= 0.6) return;
                if (impossible) st = St.IMPOSSIBLE; else st = St.MENU;
            }
            case IMPOSSIBLE -> {
                if (btnImpPlay.contains(p)) startImpossible();
                else if (btnImpBack.contains(p)) { lastRankPos = -1; st = St.MENU; }
                else if (tabWorld.contains(p)) rankTab = 0;
                else if (tabLocal.contains(p)) rankTab = 1;
            }
            case NAME -> {
                if (changingNick) {
                    if (btnSaveNick2.contains(p)) confirmNickname();
                    else if (btnCancelNick.contains(p) && !nickBusy) { changingNick = false; nickMsg = ""; st = St.SETTINGS; }
                } else if (btnSaveName.contains(p)) confirmNickname();
            }
            case HELP -> { if (btnBack.contains(p)) st = St.MENU; }
            case REDEEM -> {
                if (btnCodeOk.contains(p)) redeemCode();
                else if (btnCodeBack.contains(p) && !codeBusy) { st = St.SHOP; shopTab = 3; }
            }
            case SHOP -> shopClick(p);
            case PATH -> { if (btnBack.contains(p)) st = St.MENU; }
            case SETTINGS -> settingsClick(p);
            default -> { }
        }
    }

    // ---------- Ajustes ----------
    static final int SL_X = 60, SL_W = W - 120, MUSIC_Y = 215, SFX_Y = 320;
    static final double gearX = W - 38, gearY = 38;
    final Rectangle tglMusic = new Rectangle(W - 120, MUSIC_Y - 62, 60, 30), tglSfx = new Rectangle(W - 120, SFX_Y - 62, 60, 30);
    final Rectangle btnTest = new Rectangle(W / 2 - 110, 368, 220, 44);
    final Rectangle tglFull = new Rectangle(W - 120, 452, 60, 30);
    int dragging;   // 1 = deslizador de música, 2 = de efectos

    void settingsClick(Point p) {
        if (btnBack.contains(p)) { Audio.play("click"); Audio.save(prefs); st = St.MENU; return; }
        if (tglMusic.contains(p)) { Audio.musicOn = !Audio.musicOn; Audio.applyMusic(); Audio.save(prefs); Audio.play("click"); return; }
        if (tglSfx.contains(p)) { Audio.sfxOn = !Audio.sfxOn; Audio.save(prefs); Audio.play("click"); return; }
        if (btnTest.contains(p)) { Audio.play("star"); return; }
        if (tglFull.contains(p)) { Audio.play("click"); toggleFullscreen(); return; }
        if (btnNick.contains(p)) {
            Audio.play("click");
            changingNick = true; nameInputOld = playerName; nameInput = playerName; nickMsg = ""; st = St.NAME; return;
        }
        if (Math.abs(p.y - MUSIC_Y) < 18 && p.x > SL_X - 15 && p.x < SL_X + SL_W + 15) { dragging = 1; dragSlider(p.x); }
        else if (Math.abs(p.y - SFX_Y) < 18 && p.x > SL_X - 15 && p.x < SL_X + SL_W + 15) { dragging = 2; dragSlider(p.x); }
    }

    void dragSlider(int x) {
        float v = (float) clamp((x - SL_X) / (double) SL_W, 0, 1);
        if (dragging == 1) { Audio.musicVol = v; Audio.applyMusic(); }
        else if (dragging == 2) Audio.sfxVol = v;
    }

    // ---------- Tienda ----------
    static final int CARD_W = 136, CARD_H = 166, GAP = 14, GRID_TOP = 200, GRID_BOTTOM = H - 110;
    final Rectangle btnBuy = new Rectangle(W / 2 - 150, 470, 140, 50), btnCancel = new Rectangle(W / 2 + 10, 470, 140, 50);

    static final Tier[][] TAB_TIERS = {
        {Tier.ESTANDAR, Tier.PREMIUM, Tier.DELUXE, Tier.LEGENDARIA},
        {Tier.EXCLUSIVA, Tier.ARENA},
        {Tier.PAIS},
        {},
    };
    static final String[] TAB_NAMES = {"ESTRELLAS", "EXCLUSIVAS", "PAÍSES", "PACKS ♥"};
    static final Color[] TAB_COLORS = {new Color(255, 200, 60), new Color(255, 70, 130), new Color(90, 200, 255), new Color(120, 240, 140)};
    final Rectangle[] tabs = {new Rectangle(20, 145, 104, 40), new Rectangle(130, 145, 106, 40), new Rectangle(242, 145, 104, 40), new Rectangle(352, 145, 108, 40)};
    final Rectangle btnRedeem = new Rectangle(W / 2 - 130, 556, 260, 38);
    final Rectangle btnHowTo = new Rectangle(W / 2 - 100, 600, 200, 24);
    final Rectangle btnInfoGo = new Rectangle(44, 560, 186, 50), btnInfoCancel = new Rectangle(250, 560, 186, 50);
    boolean buyInfoOpen;   // ventana "Cómo comprar"
    Pack buyInfo;          // pack que se va a comprar (null = solo leer las instrucciones)

    static final String[] BUY_STEPS = {
        "Pulsa IR A PAGAR: se abrirá la página de pago de Gumroad en tu navegador. Si eres menor de edad, pide permiso a un adulto.",
        "Paga con tarjeta o PayPal y escribe tu correo electrónico.",
        "Gumroad te enviará un correo con tu CÓDIGO DE LICENCIA, parecido a XXXXXXXX-XXXXXXXX-XXXXXXXX-XXXXXXXX. Si no lo ves, mira en la carpeta de spam.",
        "Vuelve al juego: Tienda → PACKS → TENGO UN CÓDIGO. Pega el código con Ctrl+V y pulsa CANJEAR.",
        "¡Listo! Tu pack se desbloquea al momento. Guarda el correo: el código te sirve para recuperar el pack en otro ordenador (hasta " + MAX_DISPOSITIVOS + ").",
    };
    final Rectangle btnCodeOk = new Rectangle(40, 440, 190, 54), btnCodeBack = new Rectangle(250, 440, 190, 54);

    Rectangle packRect(int i) { return new Rectangle(20, 200 + i * 120, W - 40, 110); }
    Rectangle packBuy(int i) { Rectangle r = packRect(i); return new Rectangle(r.x + r.width - 122, r.y + r.height - 44, 108, 34); }

    boolean hasPack(Pack p) {
        if (packs.contains(p.id) || packs.contains("completo")) return true;
        return p.id.equals("completo") && packs.contains("banderas") && packs.contains("exclusivo");
    }
    boolean supporter() { return !packs.isEmpty(); }

    /** Añade a "owned" todos los diseños de los packs comprados. */
    void applyPacks() {
        for (String id : packs) {
            Pack p = packById(id);
            if (p == null) continue;
            for (Tier t : p.tiers) for (Skin sk : skinsOf(t)) owned.add(sk.id);
        }
    }

    void packsClick(Point p) {
        if (buyInfoOpen) {
            if (btnInfoGo.contains(p)) { if (buyInfo == null) buyInfoOpen = false; else startCheckout(buyInfo); }
            else if (btnInfoCancel.contains(p)) buyInfoOpen = false;
            return;
        }
        if (btnRedeem.contains(p)) { openRedeem(); return; }
        if (btnHowTo.contains(p)) { buyInfo = null; buyInfoOpen = true; return; }
        for (int i = 0; i < PACKS.length; i++) {
            Pack pk = PACKS[i];
            if (!packRect(i).contains(p)) continue;
            if (hasPack(pk)) { showToast("¡Ya tienes el " + pk.name + "! Gracias ♥"); return; }
            buyInfo = pk;          // primero, las instrucciones
            buyInfoOpen = true;
            return;
        }
    }

    /** Abre la página de pago y pasa a la pantalla de canjear código. */
    void startCheckout(Pack pk) {
        buyInfoOpen = false;
        if (pk.url().isBlank()) { showToast("Los packs aún no están a la venta"); return; }
        {
            try {
                Desktop.getDesktop().browse(new java.net.URI(pk.url()));
                showToast("Se ha abierto la página de pago en tu navegador");
            } catch (Exception ex) {
                showToast("No se pudo abrir el navegador");
            }
            openRedeem();
            codeMsg = "Cuando pagues, te llegará un código por correo (mira también en spam). Pégalo aquí.";
        }
    }

    /** Ventana con los pasos para comprar un pack. */
    void drawBuyInfo(Graphics2D g) {
        g.setColor(new Color(0, 0, 0, 200));
        g.fillRect(-20, -20, W + 40, H + 40);
        Color c = buyInfo == null ? new Color(120, 240, 140) : buyInfo.color;
        RoundRectangle2D panel = new RoundRectangle2D.Double(22, 62, W - 44, 566, 26, 26);
        g.setColor(new Color(28, 26, 52));
        g.fill(panel);
        g.setColor(c);
        g.setStroke(new BasicStroke(2.5f));
        g.draw(panel);
        g.setStroke(new BasicStroke(1f));
        g.setColor(Color.WHITE);
        g.setFont(new Font("SansSerif", Font.BOLD, 24));
        centerText(g, "CÓMO COMPRAR UN PACK", W / 2.0, 102);
        if (buyInfo != null) {
            g.setFont(new Font("SansSerif", Font.BOLD, 16));
            g.setColor(c);
            centerText(g, buyInfo.name + "  ·  " + buyInfo.price, W / 2.0, 128);
        }
        int y = buyInfo != null ? 158 : 140;
        for (int i = 0; i < BUY_STEPS.length; i++) {
            dot(g, c, 54, y + 6, 13);
            g.setColor(new Color(15, 12, 25));
            g.setFont(new Font("SansSerif", Font.BOLD, 14));
            centerText(g, String.valueOf(i + 1), 54, y + 11);
            g.setFont(new Font("SansSerif", Font.PLAIN, 13));
            g.setColor(new Color(225, 225, 240));
            for (String line : wrap(g, BUY_STEPS[i], W - 130)) { g.drawString(line, 78, y + 11); y += 17; }
            y += 14;
        }
        g.setFont(new Font("SansSerif", Font.ITALIC, 11));
        g.setColor(new Color(160, 160, 190));
        centerText(g, "Pago seguro con Gumroad. El juego nunca ve tus datos de pago.", W / 2.0, 545);
        if (buyInfo != null) {
            button(g, btnInfoGo, "IR A PAGAR", c);
            button(g, btnInfoCancel, "CANCELAR", new Color(180, 180, 210));
        } else {
            button(g, btnInfoGo, "ENTENDIDO", c);
            button(g, btnInfoCancel, "CERRAR", new Color(180, 180, 210));
        }
    }

    void openRedeem() { codeInput = ""; codeMsg = ""; codeBusy = false; st = St.REDEEM; }

    /** Comprueba el código con Gumroad y desbloquea el pack correspondiente. */
    void redeemCode() {
        if (codeBusy) return;
        String key = codeInput.trim();
        if (key.length() < 8) { codeMsg = "Ese código es demasiado corto."; Audio.play("timeout"); return; }
        boolean any = false;
        for (Pack pk : PACKS) if (!pk.productId().isBlank()) any = true;
        if (!any) { codeMsg = "Los packs aún no están a la venta."; return; }
        codeBusy = true;
        codeMsg = "Comprobando código...";
        Online.run(() -> {
            String res = "invalid", packId = null;
            Pack[] order = {PACKS[2], PACKS[1], PACKS[0]};
            for (Pack pk : order) {
                if (pk.productId().isBlank()) continue;
                String r = Pay.verify(pk.productId(), key);
                if (r.equals("ok")) { res = "ok"; packId = pk.id; break; }
                if (!r.equals("invalid")) res = r;   // offline, refunded, toomany
            }
            final String fr = res, fp = packId;
            SwingUtilities.invokeLater(() -> onRedeem(fr, fp, key));
        });
    }

    void onRedeem(String res, String packId, String key) {
        codeBusy = false;
        switch (res) {
            case "ok" -> {
                packs.add(packId);
                applyPacks();
                prefs.put("packKey_" + packId, key);
                save();
                Pack pk = packById(packId);
                Audio.play("fanfare");
                burst(W / 2.0, H / 2.0, pk.color, 90);
                showToast("¡" + pk.name + " desbloqueado! Gracias por tu apoyo ♥");
                st = St.SHOP;
                shopTab = 3;
            }
            case "refunded" -> codeMsg = "Esta compra fue reembolsada y el código ya no es válido.";
            case "toomany" -> codeMsg = "Este código ya se ha usado en " + MAX_DISPOSITIVOS + " dispositivos.";
            case "offline" -> codeMsg = "Sin conexión. Inténtalo de nuevo en un momento.";
            default -> { codeMsg = "Código no válido. Revisa que esté completo."; Audio.play("timeout"); }
        }
    }

    void drawPacks(Graphics2D g) {
        for (int i = 0; i < PACKS.length; i++) {
            Pack pk = PACKS[i];
            Rectangle r = packRect(i);
            boolean has = hasPack(pk);
            Color c = pk.id.equals("exclusivo") ? tierColor(Tier.EXCLUSIVA, 0) : pk.color;
            RoundRectangle2D shape = new RoundRectangle2D.Double(r.x, r.y, r.width, r.height, 22, 22);
            g.setPaint(new GradientPaint(r.x, r.y, new Color(c.getRed(), c.getGreen(), c.getBlue(), 70),
                    r.x + r.width, r.y + r.height, new Color(c.getRed() / 5, c.getGreen() / 5, c.getBlue() / 5, 200)));
            g.fill(shape);
            Shape old = g.getClip();
            g.clip(shape);
            double sx = r.x - 120 + ((animT * 110 + i * 90) % (r.width + 260));
            Path2D band = new Path2D.Double();
            band.moveTo(sx, r.y + r.height); band.lineTo(sx + 30, r.y + r.height); band.lineTo(sx + 90, r.y); band.lineTo(sx + 60, r.y); band.closePath();
            g.setColor(new Color(255, 255, 255, 30));
            g.fill(band);
            g.setClip(old);
            g.setColor(c);
            g.setStroke(new BasicStroke(pk.id.equals("completo") ? 3f : 2f));
            g.draw(shape);
            g.setStroke(new BasicStroke(1f));

            // vista previa: tres diseños superpuestos
            for (int k = pk.preview.length - 1; k >= 0; k--)
                drawSkin(g, skinById(pk.preview[k]), r.x + 38 + k * 26, r.getCenterY() + (k == 1 ? -6 : 6), 22, 1f, Math.sin(animT + k), 0);

            int tx = r.x + 122;
            g.setColor(Color.WHITE);
            g.setFont(new Font("SansSerif", Font.BOLD, 19));
            g.drawString(pk.name, tx, r.y + 30);
            g.setFont(new Font("SansSerif", Font.PLAIN, 12));
            g.setColor(new Color(220, 220, 238));
            int ly = r.y + 50;
            for (String line : wrap(g, pk.desc, r.width - 140 - (pk.save != null ? 0 : 0))) { g.drawString(line, tx, ly); ly += 15; }
            if (pk.save != null) {
                g.setFont(new Font("SansSerif", Font.BOLD, 10));
                int bw = g.getFontMetrics().stringWidth(pk.save) + 14;
                g.setColor(new Color(120, 240, 140));
                g.fillRoundRect(r.x + r.width - bw - 12, r.y + 12, bw, 18, 9, 9);
                g.setColor(new Color(15, 30, 15));
                g.drawString(pk.save, r.x + r.width - bw - 5, r.y + 25);
            }
            Rectangle b = packBuy(i);
            if (has) {
                g.setColor(new Color(120, 240, 140, 60));
                g.fillRoundRect(b.x, b.y, b.width, b.height, 17, 17);
                g.setColor(new Color(150, 255, 170));
                g.setFont(new Font("SansSerif", Font.BOLD, 15));
                centerText(g, "✓ TUYO", b.getCenterX(), b.getCenterY() + 5);
            } else {
                g.setFont(new Font("SansSerif", Font.BOLD, 20));
                g.setColor(Color.WHITE);
                g.drawString(pk.price, tx, r.y + r.height - 18);
                g.setColor(c);
                g.fillRoundRect(b.x, b.y, b.width, b.height, 17, 17);
                g.setColor(new Color(15, 12, 25));
                g.setFont(new Font("SansSerif", Font.BOLD, 14));
                centerText(g, "COMPRAR", b.getCenterX(), b.getCenterY() + 5);
            }
        }
        button(g, btnRedeem, "TENGO UN CÓDIGO", new Color(120, 240, 140));
        boolean hov = btnHowTo.contains(p(mx, my));
        g.setFont(new Font("SansSerif", Font.BOLD, 13));
        g.setColor(hov ? Color.WHITE : new Color(150, 220, 255));
        centerText(g, "¿Cómo se compra?  ›", btnHowTo.getCenterX(), btnHowTo.getCenterY() + 5);
    }

    void drawRedeem(Graphics2D g) {
        g.setColor(new Color(120, 240, 140));
        g.setFont(new Font("SansSerif", Font.BOLD, 30));
        centerText(g, "CANJEAR CÓDIGO", W / 2.0, 150);
        g.setFont(new Font("SansSerif", Font.PLAIN, 14));
        g.setColor(new Color(215, 215, 235));
        centerText(g, "Después de pagar recibirás por correo un código", W / 2.0, 195);
        centerText(g, "de licencia. Cópialo y pégalo aquí (Ctrl+V).", W / 2.0, 215);
        g.setFont(new Font("SansSerif", Font.PLAIN, 12));
        g.setColor(new Color(160, 160, 190));
        centerText(g, "¿No te llega? Mira en spam. Sirve también para recuperar tu pack en otro PC.", W / 2.0, 245);

        Rectangle box = new Rectangle(30, 290, W - 60, 58);
        g.setColor(new Color(0, 0, 0, 150));
        g.fillRoundRect(box.x, box.y, box.width, box.height, 16, 16);
        g.setColor(new Color(120, 240, 140));
        g.setStroke(new BasicStroke(2f));
        g.drawRoundRect(box.x, box.y, box.width, box.height, 16, 16);
        g.setStroke(new BasicStroke(1f));
        String shown = codeInput.isEmpty() && !codeBusy ? "" : codeInput;
        int fs = 22;
        g.setFont(new Font("Monospaced", Font.BOLD, fs));
        while (g.getFontMetrics().stringWidth(shown + "|") > box.width - 24 && fs > 11) g.setFont(new Font("Monospaced", Font.BOLD, --fs));
        g.setColor(Color.WHITE);
        centerText(g, shown + (!codeBusy && (animT % 1.0) < 0.5 ? "|" : " "), W / 2.0, box.y + 37);
        if (codeInput.isEmpty()) {
            g.setFont(new Font("SansSerif", Font.ITALIC, 13));
            g.setColor(new Color(130, 130, 160));
            centerText(g, "XXXXXXXX-XXXXXXXX-XXXXXXXX-XXXXXXXX", W / 2.0, box.y + 80);
        }
        if (!codeMsg.isEmpty()) {
            g.setFont(new Font("SansSerif", Font.BOLD, 13));
            g.setColor(codeBusy ? new Color(200, 200, 230) : codeMsg.startsWith("Cuando") ? new Color(150, 220, 255) : new Color(255, 140, 140));
            int yy = 400;
            for (String line : wrap(g, codeMsg, W - 60)) { centerText(g, line, W / 2.0, yy); yy += 17; }
        }
        button(g, btnCodeOk, codeBusy ? "..." : "CANJEAR", new Color(120, 240, 140));
        button(g, btnCodeBack, "VOLVER", new Color(180, 180, 210));
        g.setFont(new Font("SansSerif", Font.PLAIN, 11));
        g.setColor(new Color(130, 130, 160));
        centerText(g, "Pagos gestionados por Gumroad · ¿Problemas? Contacta con el creador del juego", W / 2.0, H - 16);
    }

    static List<Skin> skinsOf(Tier t) {
        List<Skin> out = new ArrayList<>();
        for (Skin s : SPECIAL) if (s.tier == t) out.add(s);
        for (Skin s : FLAGS) if (s.tier == t) out.add(s);
        return out;
    }

    /** Elemento colocado en la tienda: o una cabecera de sección o una tarjeta. */
    static class Slot { Tier header; Skin skin; int x, y; }
    double contentH;

    List<Slot> shopLayout() {
        List<Slot> out = new ArrayList<>();
        int y = GRID_TOP, x0 = (W - (3 * CARD_W + 2 * GAP)) / 2;
        for (Tier t : TAB_TIERS[shopTab]) {
            Slot h = new Slot(); h.header = t; h.y = y; out.add(h);
            y += 40;
            List<Skin> items = skinsOf(t);
            for (int i = 0; i < items.size(); i++) {
                Slot c = new Slot(); c.skin = items.get(i);
                c.x = x0 + (i % 3) * (CARD_W + GAP);
                c.y = y + (i / 3) * (CARD_H + GAP);
                out.add(c);
            }
            y += ((items.size() + 2) / 3) * (CARD_H + GAP) + 10;
        }
        contentH = y - GRID_TOP;
        return out;
    }

    Rectangle cardRect(Slot s) { return new Rectangle(s.x, (int) (s.y - shopScroll), CARD_W, CARD_H); }

    double maxScroll() { shopLayout(); return Math.max(0, contentH - (GRID_BOTTOM - GRID_TOP)); }

    void showToast(String t) { toast = t; toastT = 2.0; }

    void shopClick(Point p) {
        if (confirm != null) {
            if (btnBuy.contains(p)) buy(confirm);
            else if (btnCancel.contains(p)) confirm = null;
            return;
        }
        if (shopTab == 3 && buyInfoOpen) { packsClick(p); return; }
        if (btnBack.contains(p)) { st = St.MENU; return; }
        for (int i = 0; i < tabs.length; i++) if (tabs[i].contains(p)) { shopTab = i; shopScroll = 0; return; }
        if (shopTab == 3) { packsClick(p); return; }
        if (p.y < GRID_TOP || p.y > GRID_BOTTOM) return;
        for (Slot sl : shopLayout()) {
            if (sl.skin == null || !cardRect(sl).contains(p)) continue;
            Skin s = sl.skin;
            if (owned.contains(s.id)) { selected = s.id; save(); showToast("¡" + s.name + " equipado!"); }
            else if (s.arena >= 0) showToast("Premio de la arena " + ARENAS[s.arena].name);
            else if (s.euros != null) { shopTab = 3; shopScroll = 0; showToast("Consíguelo con el " + packFor(s.tier).name + " o el Pack Completo"); }
            else if (s.euros == null && coins < s.stars) showToast("Te faltan " + (s.stars - coins) + " ★");
            else confirm = s;
        }
    }

    void buy(Skin s) {
        if (s.euros != null) {
            // PROTOTIPO: compra simulada. En Android aquí se llamaría a Google Play Billing
            // y solo se desbloquearía cuando Google confirme el pago.
            owned.add(s.id);
        } else {
            if (coins < s.stars) { confirm = null; return; }
            coins -= s.stars;
            owned.add(s.id);
        }
        selected = s.id;
        confirm = null;
        burst(W / 2.0, H / 2.0, s.trail, 60);
        Audio.play("coin");
        showToast("¡" + s.name + " desbloqueado!");
        save();
    }

    Skin skin() { return skinById(selected); }
    Color skinColor() { return skin().trail; }

    /** Dibuja un diseño en (x,y) con radio r. alpha < 1 para los ecos. */
    void drawSkin(Graphics2D g0, Skin s, double x, double y, double r, float alpha, double lx, double ly) {
        Graphics2D g = (Graphics2D) g0.create();
        g.translate(x, y);
        if (alpha < 1f) g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, alpha));
        Shape circle = new Ellipse2D.Double(-r, -r, 2 * r, 2 * r);
        Shape outer = g.getClip();
        g.clip(circle);
        try {
            s.painter.paint(g, r, animT, lx, ly);
        } catch (RuntimeException ex) {
            box(g, s.trail, -r, -r, 2 * r, 2 * r);   // si un diseño fallara, se dibuja su color y el juego sigue
        }
        g.setClip(outer);
        g.setStroke(new BasicStroke((float) Math.max(1.2, r * 0.08)));
        g.setColor(new Color(255, 255, 255, 70));
        g.draw(circle);
        g.dispose();
    }

    static double clamp(double v, double a, double b) { return Math.max(a, Math.min(b, v)); }

    // ---------- Pantalla completa ----------
    double gx(MouseEvent e) { return (e.getX() - viewX) / viewScale; }
    double gy(MouseEvent e) { return (e.getY() - viewY) / viewScale; }

    /** Laterales decorados cuando la pantalla es más ancha que el juego. */
    void drawSides(Graphics2D g, Arena a, int pw, int ph) {
        g.setPaint(new GradientPaint(0, 0, a.bgTop.darker(), 0, ph, a.bgBottom));
        g.fillRect(0, 0, pw, ph);
        g.setColor(new Color(255, 255, 255, 8));
        double step = 40 * viewScale;
        for (double x = viewX % step; x < pw; x += step) g.draw(new Line2D.Double(x, 0, x, ph));
        for (double y = viewY % step; y < ph; y += step) g.draw(new Line2D.Double(0, y, pw, y));
        // ecos decorativos flotando a los lados
        Color acc = a.accent;
        for (int i = 0; i < 10; i++) {
            boolean left = i % 2 == 0;
            double sideW = Math.max(0, viewX);
            if (sideW < 30) break;
            double x = left ? sideW * (0.2 + 0.6 * SEEDS[i % SEEDS.length]) : pw - sideW * (0.2 + 0.6 * SEEDS[(i + 4) % SEEDS.length]);
            double y = ((i * 173 + animT * (12 + i * 3)) % (ph + 200)) - 100;
            double r = (10 + 8 * SEEDS[(i + 2) % SEEDS.length]) * viewScale;
            g.setColor(new Color(acc.getRed(), acc.getGreen(), acc.getBlue(), 30));
            g.fill(new Ellipse2D.Double(x - r * 1.6, y - r * 1.6, r * 3.2, r * 3.2));
            g.setColor(new Color(255, 70, 120, 45));
            g.setStroke(new BasicStroke((float) (2 * viewScale)));
            g.draw(new Ellipse2D.Double(x - r, y - r, r * 2, r * 2));
        }
        g.setStroke(new BasicStroke(1f));
        // marco del área de juego
        g.setColor(new Color(acc.getRed(), acc.getGreen(), acc.getBlue(), 70));
        g.setStroke(new BasicStroke(2f));
        g.draw(new Rectangle2D.Double(viewX - 1, viewY - 1, W * viewScale + 2, H * viewScale + 2));
        g.setStroke(new BasicStroke(1f));
    }

    void toggleFullscreen() {
        fullscreen = !fullscreen;
        save();
        applyWindowMode();
        showToast(fullscreen ? "Pantalla completa (F11 o Esc para salir)" : "Modo ventana (F11 para pantalla completa)");
    }

    /** Pone la ventana a pantalla completa o en modo ventana (redimensionable). */
    void applyWindowMode() {
        JFrame f = frame;
        if (f == null) return;
        GraphicsConfiguration gc = f.getGraphicsConfiguration();
        Rectangle sb = gc.getBounds();
        Insets in = Toolkit.getDefaultToolkit().getScreenInsets(gc);
        f.dispose();
        f.setUndecorated(fullscreen);
        f.setResizable(!fullscreen);
        if (fullscreen) {
            f.setBounds(sb);
        } else {
            int hh = (int) ((sb.height - in.top - in.bottom) * 0.88);
            hh = Math.max(400, Math.min(hh, 1100));
            setPreferredSize(new Dimension(hh * W / H, hh));
            f.pack();
            f.setLocationRelativeTo(null);
        }
        f.setVisible(true);
        requestFocusInWindow();
    }

    // ---------- Logo ----------
    /** Logo de ECO dibujado por código: bolita con sus ecos y ondas. Sirve de icono y de imagen. */
    static java.awt.image.BufferedImage logoIcon(int size) {
        java.awt.image.BufferedImage img = new java.awt.image.BufferedImage(size, size, java.awt.image.BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        double s = size;
        RoundRectangle2D base = new RoundRectangle2D.Double(0, 0, s, s, s * 0.44, s * 0.44);
        g.setPaint(new GradientPaint(0, 0, new Color(40, 26, 92), (float) s, (float) s, new Color(6, 6, 18)));
        g.fill(base);
        g.setClip(base);
        // brillo de fondo
        g.setPaint(new RadialGradientPaint(new Point2D.Double(s * 0.62, s * 0.42), (float) (s * 0.55),
                new float[]{0f, 1f}, new Color[]{new Color(80, 200, 255, 70), new Color(80, 200, 255, 0)}));
        g.fill(new Rectangle2D.Double(0, 0, s, s));
        // estela de ecos (rosa) que viene de abajo a la izquierda
        double cx = s * 0.6, cy = s * 0.44, r = s * 0.17;
        double[][] trail = {{0.20, 0.82, 0.075, 50}, {0.30, 0.70, 0.095, 80}, {0.40, 0.59, 0.115, 120}};
        for (double[] t : trail) {
            double tx = s * t[0], ty = s * t[1], tr = s * t[2];
            g.setColor(new Color(255, 70, 120, (int) t[3] / 2));
            g.fill(new Ellipse2D.Double(tx - tr, ty - tr, tr * 2, tr * 2));
            g.setColor(new Color(255, 80, 130, (int) Math.min(255, t[3] * 1.8)));
            g.setStroke(new BasicStroke((float) Math.max(1, s * 0.022)));
            g.draw(new Ellipse2D.Double(tx - tr, ty - tr, tr * 2, tr * 2));
        }
        // ondas de eco a la derecha
        g.setStroke(new BasicStroke((float) Math.max(1, s * 0.035), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        for (int k = 1; k <= 2; k++) {
            double rr = r + s * 0.09 * k;
            g.setColor(new Color(80, 220, 255, 200 - k * 60));
            g.draw(new Arc2D.Double(cx - rr, cy - rr, rr * 2, rr * 2, -50, 100, Arc2D.OPEN));
        }
        // halo + bolita principal
        g.setPaint(new RadialGradientPaint(new Point2D.Double(cx, cy), (float) (r * 1.9),
                new float[]{0f, 1f}, new Color[]{new Color(80, 220, 255, 140), new Color(80, 220, 255, 0)}));
        g.fill(new Ellipse2D.Double(cx - r * 1.9, cy - r * 1.9, r * 3.8, r * 3.8));
        g.setPaint(new RadialGradientPaint(new Point2D.Double(cx - r * 0.35, cy - r * 0.4), (float) (r * 1.6),
                new float[]{0f, 0.55f, 1f}, new Color[]{new Color(220, 250, 255), new Color(80, 220, 255), new Color(20, 120, 200)}));
        g.fill(new Ellipse2D.Double(cx - r, cy - r, r * 2, r * 2));
        g.setColor(new Color(255, 255, 255, 170));
        g.fill(new Ellipse2D.Double(cx - r * 0.6, cy - r * 0.72, r * 0.62, r * 0.36));
        // estrella
        g.setColor(new Color(255, 215, 70));
        g.fill(star(s * 0.24, s * 0.22, s * 0.075, s * 0.032, 0.2));
        // texto ECO (solo en tamaños grandes)
        if (size >= 96) {
            g.setColor(Color.WHITE);
            g.setFont(new Font("SansSerif", Font.BOLD, (int) (s * 0.2)));
            FontMetrics fm = g.getFontMetrics();
            g.drawString("ECO", (float) (s * 0.5 + s * 0.12 - fm.stringWidth("ECO") / 2.0), (float) (s * 0.86));
        }
        g.setClip(null);
        g.setColor(new Color(255, 255, 255, 40));
        g.setStroke(new BasicStroke((float) Math.max(1, s * 0.01)));
        g.draw(new RoundRectangle2D.Double(s * 0.005, s * 0.005, s * 0.99, s * 0.99, s * 0.44, s * 0.44));
        g.dispose();
        return img;
    }

    // ---------- Dibujo ----------
    @Override protected void paintComponent(Graphics g0) {
        super.paintComponent(g0);
        Graphics2D g = (Graphics2D) g0;
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);

        // Escalado: el área de juego (480x720) se agranda para llenar la pantalla sin deformarse
        Arena bg = st == St.SHOP || st == St.SETTINGS || st == St.REDEEM ? ARENAS[0]
                : st == St.IMPOSSIBLE || st == St.NAME ? IMPOSSIBLE : themeArena();
        int pw = Math.max(1, getWidth()), ph = Math.max(1, getHeight());
        viewScale = Math.min(pw / (double) W, ph / (double) H);
        viewX = (pw - W * viewScale) / 2;
        viewY = (ph - H * viewScale) / 2;
        if (viewX > 1 || viewY > 1) drawSides(g, bg, pw, ph);
        g.translate(viewX, viewY);
        g.scale(viewScale, viewScale);
        g.clipRect(0, 0, W, H);
        if (shake > 0.5) g.translate((fx.nextDouble() - 0.5) * shake, (fx.nextDouble() - 0.5) * shake);

        drawBackground(g, bg);

        switch (st) {
            case MENU -> drawMenu(g);
            case SETTINGS -> drawSettings(g);
            case SHOP -> drawShop(g);
            case PATH -> drawPath(g);
            case IMPOSSIBLE -> drawRanking(g);
            case NAME -> drawNameEntry(g);
            case HELP -> drawHelp(g);
            case REDEEM -> drawRedeem(g);
            default -> drawGame(g);
        }
        for (Particle p : parts) {
            float a = (float) clamp(p.life / p.max, 0, 1);
            g.setColor(new Color(p.c.getRed(), p.c.getGreen(), p.c.getBlue(), (int) (a * 255)));
            g.fill(new Ellipse2D.Double(p.x - p.size / 2, p.y - p.size / 2, p.size, p.size));
        }
        if (st == St.OVER) drawOver(g);
        if (toastT > 0 && st != St.SHOP) {
            g.setFont(new Font("SansSerif", Font.BOLD, 14));
            int tw = g.getFontMetrics().stringWidth(toast) + 30;
            g.setColor(new Color(0, 0, 0, 210));
            g.fillRoundRect((W - tw) / 2, H - 70, tw, 34, 17, 17);
            g.setColor(Color.WHITE);
            centerText(g, toast, W / 2.0, H - 48);
        }
    }

    void drawGame(Graphics2D g) {
        int f = Math.max(0, rec.size() - 1);
        double t = roundT();

        // Placas
        for (Plate p : lvl().plates) drawPlate(g, p.at(st == St.CLEAR ? 0 : t), lvl().style, p.moving());

        // Estrella
        double pulse = 1 + 0.15 * Math.sin(animT * 8);
        if (st == St.PLAY) {
            g.setColor(new Color(255, 220, 80, 50));
            fillCircle(g, starX, starY, STAR_R * 2.2 * pulse);
            g.setColor(new Color(255, 225, 90));
            g.fill(star(starX, starY, STAR_R * pulse, STAR_R * 0.45 * pulse, animT));
        }

        // Ecos
        boolean harmless = st == St.PLAY && t <= GRACE;
        for (int i = 0; i < ghosts.size(); i++) {
            List<float[]> gh = ghosts.get(i);
            if (st == St.CLEAR) continue;
            float[] p = gh.get(f % gh.size());
            if (!harmless) {
                g.setColor(new Color(255, 60, 100, 60));
                fillCircle(g, p[0], p[1], R * 2.9);
            }
            drawSkin(g, skin(), p[0], p[1], R, harmless ? 0.3f : 0.7f, 0, 0);
            if (harmless) {
                g.setColor(new Color(200, 200, 255, 110));
                g.setStroke(new BasicStroke(2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND, 1f, new float[]{4, 4}, (float) (animT * 20)));
            } else {
                g.setColor(new Color(255, 70, 110, 220));
                g.setStroke(new BasicStroke(2.5f));
            }
            g.draw(new Ellipse2D.Double(p[0] - R - 1, p[1] - R - 1, R * 2 + 2, R * 2 + 2));
            g.setStroke(new BasicStroke(1f));
        }

        // Jugador
        if (st != St.OVER) {
            Color c = skinColor();
            int k = 0;
            for (double[] tp : trail) {
                int a = (int) (110 * (1 - k / 14.0));
                g.setColor(new Color(c.getRed(), c.getGreen(), c.getBlue(), Math.max(a, 0)));
                fillCircle(g, tp[0], tp[1], R * 2 * (1 - k / 20.0));
                k++;
            }
            g.setColor(new Color(c.getRed(), c.getGreen(), c.getBlue(), 60));
            fillCircle(g, px, py, R * 3);
            drawSkin(g, skin(), px, py, R, 1f, lookX, lookY);
        }

        // HUD
        g.setColor(new Color(0, 0, 0, 120));
        g.fillRect(0, 0, W, TOP - 6);
        g.setColor(lvl().accent);
        g.setFont(new Font("SansSerif", Font.BOLD, 20));
        g.drawString((daily ? "Diario · " : "") + lvl().name + (impossible ? "  ∞" : ""), 16, 30);
        g.setColor(Color.WHITE);
        g.setFont(new Font("SansSerif", Font.PLAIN, 14));
        String next = impossible ? "   ·   Récord: " + impBest : daily ? "" : stars < 4 ? "   ·   " + (4 - stars) + " para ganar coronas"
                : stars < 8 ? "   ·   " + (8 - stars) + " para +30" : "   ·   ¡+30 asegurado!";
        g.drawString("Estrellas: " + stars + next, 16, 50);
        String c = "★ " + coins;
        g.setFont(new Font("SansSerif", Font.BOLD, 16));
        g.setColor(new Color(255, 220, 90));
        g.drawString(c, W - 16 - g.getFontMetrics().stringWidth(c), 28);
        String cr = String.valueOf(crowns);
        int cw = g.getFontMetrics().stringWidth(cr);
        g.drawString(cr, W - 16 - cw, 50);
        drawCrown(g, W - 30 - cw, 44, 8);
        double frac = st == St.PLAY ? clamp(1 - t / roundTime(), 0, 1) : 1;
        g.setColor(new Color(255, 255, 255, 40));
        g.fillRoundRect(16, TOP - 14, W - 32, 6, 6, 6);
        g.setColor(frac > 0.33 ? new Color(90, 220, 255) : new Color(255, 90, 90));
        g.fillRoundRect(16, TOP - 14, (int) ((W - 32) * frac), 6, 6, 6);

        if (st == St.CLEAR) {
            g.setColor(new Color(0, 0, 0, 90));
            g.fillRect(0, (int) CY - 60, W, 100);
            if (banner.isEmpty()) {
                g.setColor(new Color(255, 230, 120));
                g.setFont(new Font("SansSerif", Font.BOLD, 34));
                centerText(g, "¡Estrella!", CX, CY - 10);
                g.setFont(new Font("SansSerif", Font.PLAIN, 16));
                g.setColor(Color.WHITE);
                centerText(g, "Tu eco nº " + ghosts.size() + " se une a la partida...", CX, CY + 22);
            } else {
                g.setColor(banner.startsWith("+") ? new Color(255, 210, 70) : lvl().accent);
                g.setFont(new Font("SansSerif", Font.BOLD, 38));
                centerText(g, banner, CX, CY - 8);
                g.setFont(new Font("SansSerif", Font.PLAIN, 16));
                g.setColor(Color.WHITE);
                centerText(g, subBanner, CX, CY + 24);
            }
        }
    }

    void drawMenu(Graphics2D g) {
        Arena a = myArena();
        drawGearIcon(g, gearX, gearY, 15, p(mx, my).distance(gearX, gearY) < 24);
        boolean hh = p(mx, my).distance(helpX, helpY) < 24;
        g.setColor(hh ? Color.WHITE : new Color(190, 190, 215));
        g.setStroke(new BasicStroke(2.5f));
        g.draw(new Ellipse2D.Double(helpX - 15, helpY - 15, 30, 30));
        g.setStroke(new BasicStroke(1f));
        g.setFont(new Font("SansSerif", Font.BOLD, 20));
        centerText(g, "?", helpX, helpY + 7);
        if (!playerName.isEmpty()) {
            g.setFont(new Font("SansSerif", Font.BOLD, 13));
            g.setColor(new Color(200, 200, 225));
            centerText(g, "Hola, " + playerName + (supporter() ? "  ♥" : ""), W / 2.0, 43);
        }
        for (int i = 0; i < 6; i++) {
            double an = animT * 0.8 + i * Math.PI / 3;
            drawSkin(g, skin(), W / 2.0 + Math.cos(an) * 110, 190 + Math.sin(an) * 45, 12, 0.35f, 0, 0);
        }
        drawSkin(g, skin(), W / 2.0, 190, 26, 1f, Math.sin(animT), 0.2);

        g.setColor(Color.WHITE);
        g.setFont(new Font("SansSerif", Font.BOLD, 72));
        centerText(g, "ECO", W / 2.0, 110);
        g.setFont(new Font("SansSerif", Font.ITALIC, 17));
        g.setColor(new Color(200, 200, 230));
        centerText(g, "Tu peor enemigo eres tú", W / 2.0, 262);

        // Coronas y progreso a la siguiente arena
        int ai = arenaFor(crowns);
        g.setFont(new Font("SansSerif", Font.BOLD, 22));
        String cs = String.valueOf(crowns);
        int cw = g.getFontMetrics().stringWidth(cs);
        drawCrown(g, W / 2.0 - cw / 2.0 - 16, 295, 11);
        g.setColor(new Color(255, 215, 80));
        g.drawString(cs, (float) (W / 2.0 - cw / 2.0 + 4), 303);
        if (ai < ARENAS.length - 1) {
            Arena nx = ARENAS[ai + 1];
            double fr = (crowns - a.crowns) / (double) (nx.crowns - a.crowns);
            progressBar(g, W / 2.0 - 120, 312, 240, 8, fr, new Color(255, 205, 60));
            g.setFont(new Font("SansSerif", Font.PLAIN, 12));
            g.setColor(new Color(190, 190, 215));
            centerText(g, (nx.crowns - crowns) + " coronas para " + nx.name, W / 2.0, 336);
        }

        button(g, btnPlay, "JUGAR  ·  " + a.name.toUpperCase(), a.accent);
        button(g, btnPath, "CAMINO DE ARENAS", new Color(255, 205, 60));
        button(g, btnImp, "ARENA IMPOSIBLE  ∞", IMPOSSIBLE.accent);
        button(g, btnDaily, "RETO DIARIO", new Color(235, 90, 140));
        button(g, btnShop, "TIENDA", new Color(150, 110, 255));

        g.setFont(new Font("SansSerif", Font.PLAIN, 15));
        g.setColor(new Color(220, 220, 240));
        centerText(g, "★ " + coins + "   ·   Diario hoy: " + bestDaily + "   ·   Récord ∞: " + impBest, W / 2.0, H - 32);
    }

    static Point p(double x, double y) { return new Point((int) x, (int) y); }

    void drawGearIcon(Graphics2D g, double x, double y, double r, boolean hover) {
        Path2D gear = new Path2D.Double();
        for (int i = 0; i < 32; i++) {
            double a = i * Math.PI * 2 / 32, rad = (i % 4 < 2) ? r : r * 0.75;
            if (i == 0) gear.moveTo(x + Math.cos(a) * rad, y + Math.sin(a) * rad);
            else gear.lineTo(x + Math.cos(a) * rad, y + Math.sin(a) * rad);
        }
        gear.closePath();
        g.setColor(hover ? Color.WHITE : new Color(190, 190, 215));
        g.fill(gear);
        dot(g, new Color(18, 16, 40), x, y, r * 0.35);
    }

    void drawSettings(Graphics2D g) {
        g.setColor(Color.WHITE);
        g.setFont(new Font("SansSerif", Font.BOLD, 40));
        centerText(g, "AJUSTES", W / 2.0, 80);
        g.setFont(new Font("SansSerif", Font.BOLD, 14));
        g.setColor(new Color(170, 170, 200));
        g.drawString("SONIDO", SL_X, 130);
        g.fillRect(SL_X + 62, 125, W - SL_X * 2 - 62, 1);

        settingRow(g, "Música", MUSIC_Y, Audio.musicVol, Audio.musicOn, tglMusic, new Color(80, 200, 255));
        settingRow(g, "Efectos", SFX_Y, Audio.sfxVol, Audio.sfxOn, tglSfx, new Color(255, 200, 60));

        button(g, btnTest, "PROBAR EFECTO", new Color(255, 200, 60));

        if (!Audio.ok) {
            g.setFont(new Font("SansSerif", Font.PLAIN, 12));
            g.setColor(new Color(255, 120, 120));
            centerText(g, Audio.ready ? "No se ha encontrado salida de audio en este equipo." : "Preparando sonido...", W / 2.0, 432);
        }
        g.setColor(Color.WHITE);
        g.setFont(new Font("SansSerif", Font.BOLD, 20));
        g.drawString("Pantalla completa", SL_X, 470);
        g.setFont(new Font("SansSerif", Font.PLAIN, 11));
        g.setColor(new Color(160, 160, 190));
        g.drawString("También con la tecla F11 (Esc para salir)", SL_X, 488);
        g.setColor(fullscreen ? new Color(120, 240, 140) : new Color(70, 70, 90));
        g.fillRoundRect(tglFull.x, tglFull.y, tglFull.width, tglFull.height, tglFull.height, tglFull.height);
        dot(g, Color.WHITE, fullscreen ? tglFull.getMaxX() - 15 : tglFull.x + 15, tglFull.getCenterY(), 11);
        g.setFont(new Font("SansSerif", Font.BOLD, 14));
        g.setColor(new Color(170, 170, 200));
        g.drawString("CUENTA", SL_X, 525);
        g.fillRect(SL_X + 66, 520, W - SL_X * 2 - 66, 1);
        g.setColor(Color.WHITE);
        g.setFont(new Font("SansSerif", Font.BOLD, 20));
        g.drawString(playerName.isEmpty() ? "—" : playerName, SL_X, 568);
        g.setFont(new Font("SansSerif", Font.PLAIN, 11));
        String stt = !Online.configured() ? "Clasificación mundial no configurada"
                : nickRegistered ? "Cuenta anónima · " + Online.status : "Pendiente de registrar · " + Online.status;
        g.setColor(new Color(160, 160, 190));
        g.drawString(stt, SL_X, 586);
        button(g, btnNick, "CAMBIAR", new Color(150, 110, 255));
        g.setFont(new Font("SansSerif", Font.PLAIN, 11));
        g.setColor(new Color(130, 130, 160));
        centerText(g, "Música y efectos generados por el propio juego · sin derechos de autor", W / 2.0, H - 12);
        button(g, btnBack, "VOLVER", new Color(180, 180, 210));
    }

    void settingRow(Graphics2D g, String label, int y, float vol, boolean on, Rectangle tgl, Color c) {
        g.setColor(on ? Color.WHITE : new Color(140, 140, 160));
        g.setFont(new Font("SansSerif", Font.BOLD, 22));
        g.drawString(label, SL_X, y - 40);
        // interruptor
        g.setColor(on ? c : new Color(70, 70, 90));
        g.fillRoundRect(tgl.x, tgl.y, tgl.width, tgl.height, tgl.height, tgl.height);
        dot(g, Color.WHITE, on ? tgl.getMaxX() - 15 : tgl.x + 15, tgl.getCenterY(), 11);
        // deslizador
        Color cc = on ? c : new Color(110, 110, 130);
        g.setColor(new Color(255, 255, 255, 35));
        g.fillRoundRect(SL_X, y - 4, SL_W, 8, 8, 8);
        g.setColor(cc);
        g.fillRoundRect(SL_X, y - 4, (int) (SL_W * vol), 8, 8, 8);
        double kx = SL_X + SL_W * vol;
        dot(g, new Color(cc.getRed(), cc.getGreen(), cc.getBlue(), 70), kx, y, 18);
        dot(g, Color.WHITE, kx, y, 11);
        g.setFont(new Font("SansSerif", Font.BOLD, 14));
        g.setColor(on ? new Color(220, 220, 240) : new Color(130, 130, 150));
        String pct = on ? Math.round(vol * 100) + "%" : "Apagado";
        g.drawString(pct, SL_X + SL_W - g.getFontMetrics().stringWidth(pct), y + 32);
        // icono de altavoz
        double ix = SL_X + 6, iy = y + 26;
        g.fill(new Rectangle2D.Double(ix - 6, iy - 4, 5, 8));
        Path2D sp = new Path2D.Double();
        sp.moveTo(ix - 1, iy - 4); sp.lineTo(ix + 5, iy - 9); sp.lineTo(ix + 5, iy + 9); sp.lineTo(ix - 1, iy + 4); sp.closePath();
        g.fill(sp);
        g.setStroke(new BasicStroke(1.6f));
        int waves = !on ? 0 : vol > 0.66 ? 3 : vol > 0.33 ? 2 : vol > 0 ? 1 : 0;
        for (int k = 1; k <= waves; k++) g.draw(new Arc2D.Double(ix + 3 - k * 4, iy - k * 4, k * 8, k * 8, -45, 90, Arc2D.OPEN));
        g.setStroke(new BasicStroke(1f));
    }

    // ---------- Camino de arenas (estilo "camino de trofeos") ----------
    static final int PATH_TOP = 140, PATH_BOTTOM = H - 104, ITEM_H = 214, PCARD_H = 196;
    static final int PATH_ITEMS = ARENAS.length + 3;   // arenas + próximamente

    /** k = posición desde arriba. Devuelve el índice de arena real o -1 si es "próximamente". */
    static int pathArena(int k) { return k < COMING.length ? -1 : ARENAS.length - 1 - (k - COMING.length); }
    static Coming pathComing(int k) { return COMING[COMING.length - 1 - k]; }
    static int pathCrowns(int k) { int a = pathArena(k); return a >= 0 ? ARENAS[a].crowns : pathComing(k).crowns; }

    double maxPathScroll() { return Math.max(0, PATH_ITEMS * ITEM_H - (PATH_BOTTOM - PATH_TOP) + 10); }

    void openPath() {
        int kCur = COMING.length + (ARENAS.length - 1 - arenaFor(crowns));
        pathScroll = clamp(kCur * ITEM_H - ((PATH_BOTTOM - PATH_TOP) - PCARD_H) / 2.0, 0, maxPathScroll());
        st = St.PATH;
    }

    double nodeY(int k) { return PATH_TOP + k * ITEM_H - pathScroll + PCARD_H / 2.0; }

    /** Altura en el camino que corresponde a unas coronas. */
    double markerY(int c) {
        for (int k = PATH_ITEMS - 1; k > 0; k--) {
            int lo = pathCrowns(k), hi = pathCrowns(k - 1);
            if (c < hi) return nodeY(k) + (nodeY(k - 1) - nodeY(k)) * clamp((c - lo) / (double) (hi - lo), 0, 1);
        }
        return nodeY(0);
    }

    void drawPath(Graphics2D g) {
        g.setColor(Color.WHITE);
        g.setFont(new Font("SansSerif", Font.BOLD, 30));
        centerText(g, "CAMINO DE ARENAS", W / 2.0, 50);
        g.setFont(new Font("SansSerif", Font.BOLD, 20));
        String cs = String.valueOf(crowns);
        int cw = g.getFontMetrics().stringWidth(cs);
        drawCrown(g, W / 2.0 - cw / 2.0 - 16, 80, 10);
        g.setColor(new Color(255, 215, 80));
        g.drawString(cs, (float) (W / 2.0 - cw / 2.0 + 4), 87);
        g.setFont(new Font("SansSerif", Font.PLAIN, 12));
        g.setColor(new Color(180, 180, 205));
        centerText(g, "0-3 estrellas: -10   ·   4-7: +15   ·   8 o más: +30", W / 2.0, 108);
        g.setColor(new Color(255, 215, 80));
        centerText(g, "Cada arena nueva te regala su diseño + " + ARENA_BONUS + " ★", W / 2.0, 126);

        pathScroll = clamp(pathScroll, 0, maxPathScroll());
        Shape oldClip = g.getClip();
        g.clipRect(0, PATH_TOP - 8, W, PATH_BOTTOM - PATH_TOP + 16);
        int cur = arenaFor(crowns);
        double my0 = markerY(crowns);
        double roadX = 42;

        // Carretera: gris arriba, dorada hasta donde has llegado
        double top = nodeY(0), bottom = nodeY(PATH_ITEMS - 1);
        g.setStroke(new BasicStroke(8f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(new Color(255, 255, 255, 30));
        g.draw(new Line2D.Double(roadX, top, roadX, bottom));
        g.setColor(new Color(255, 205, 60));
        g.draw(new Line2D.Double(roadX, my0, roadX, bottom));
        g.setStroke(new BasicStroke(1f));

        for (int k = 0; k < PATH_ITEMS; k++) {
            double y = PATH_TOP + k * ITEM_H - pathScroll;
            if (y > PATH_BOTTOM + 10 || y + PCARD_H < PATH_TOP - 10) continue;
            int ai = pathArena(k);
            boolean reached = crowns >= pathCrowns(k);
            // nodo de la carretera
            double ny = nodeY(k);
            dot(g, reached ? new Color(255, 205, 60) : new Color(70, 70, 90), roadX, ny, 20);
            dot(g, new Color(20, 18, 35), roadX, ny, 15);
            g.setColor(reached ? new Color(255, 215, 80) : new Color(150, 150, 170));
            g.setFont(new Font("SansSerif", Font.BOLD, pathCrowns(k) >= 1000 ? 9 : 11));
            centerText(g, String.valueOf(pathCrowns(k)), roadX, ny + 4);
            drawPathCard(g, k, ai, new Rectangle(78, (int) y, W - 92, PCARD_H), cur);
        }

        // Tu bolita en el camino
        double pulse = 1 + 0.12 * Math.sin(animT * 4);
        Color sc = skinColor();
        dot(g, new Color(sc.getRed(), sc.getGreen(), sc.getBlue(), 70), roadX, my0, 22 * pulse);
        drawSkin(g, skin(), roadX, my0, 14, 1f, 0, -1);
        g.setClip(oldClip);

        // flechas de scroll
        g.setFont(new Font("SansSerif", Font.PLAIN, 11));
        g.setColor(new Color(150, 150, 180));
        centerText(g, "Rueda del ratón para recorrer el camino", W / 2.0, H - 12);
        button(g, btnBack, "VOLVER", new Color(180, 180, 210));
    }

    void drawPathCard(Graphics2D g0, int k, int ai, Rectangle r, int cur) {
        Graphics2D g = (Graphics2D) g0.create();
        boolean coming = ai < 0;
        Arena a = coming ? null : ARENAS[ai];
        Coming c = coming ? pathComing(k) : null;
        String name = coming ? c.name : a.name;
        Color topC = coming ? c.top : a.bgTop, botC = coming ? c.bottom : a.bgBottom, acc = coming ? c.accent : a.accent;
        boolean passed = !coming && ai < cur, current = !coming && ai == cur, locked = coming || ai > cur;
        RoundRectangle2D shape = new RoundRectangle2D.Double(r.x, r.y, r.width, r.height, 22, 22);

        g.setPaint(new GradientPaint(0, r.y, topC, 0, r.y + r.height, botC));
        g.fill(shape);
        if (current) {
            float pulse = (float) (0.6 + 0.4 * Math.sin(animT * 3));
            g.setColor(new Color(acc.getRed(), acc.getGreen(), acc.getBlue(), (int) (255 * pulse)));
            g.setStroke(new BasicStroke(3f));
        } else {
            g.setColor(passed ? new Color(120, 230, 140, 180) : new Color(255, 255, 255, 40));
            g.setStroke(new BasicStroke(1.5f));
        }
        g.draw(shape);
        g.setStroke(new BasicStroke(1f));

        // título y estado
        g.setColor(locked ? new Color(190, 190, 205) : Color.WHITE);
        g.setFont(new Font("SansSerif", Font.BOLD, 18));
        String num = coming ? "" : "Arena " + (ai + 1) + " · ";
        g.drawString(num + name, r.x + 14, r.y + 28);
        String badge = coming ? "PRÓXIMAMENTE" : passed ? "SUPERADA ✓" : current ? "ESTÁS AQUÍ" : "BLOQUEADA";
        Color bc = coming ? new Color(150, 150, 175) : passed ? new Color(120, 230, 140) : current ? acc : new Color(150, 150, 175);
        g.setFont(new Font("SansSerif", Font.BOLD, 10));
        int bw = g.getFontMetrics().stringWidth(badge) + 14;
        g.setColor(bc);
        g.fillRoundRect((int) r.getMaxX() - bw - 10, r.y + 12, bw, 18, 9, 9);
        g.setColor(new Color(15, 12, 25));
        g.drawString(badge, (int) r.getMaxX() - bw - 3, r.y + 25);

        // vista previa de la arena
        Rectangle pv = new Rectangle(r.x + 14, r.y + 40, 108, 146);
        Shape old = g.getClip();
        g.clip(new RoundRectangle2D.Double(pv.x, pv.y, pv.width, pv.height, 14, 14));
        if (coming) {
            g.setPaint(new GradientPaint(0, pv.y, c.top.brighter(), 0, pv.y + pv.height, c.bottom));
            g.fill(pv);
            g.setColor(new Color(255, 255, 255, 120));
            g.setFont(new Font("SansSerif", Font.BOLD, 54));
            centerText(g, "?", pv.getCenterX(), pv.getCenterY() + 18);
        } else {
            drawArenaPreview(g, a, pv);
        }
        if (locked && !coming) {
            g.setColor(new Color(0, 0, 0, 140));
            g.fill(pv);
            drawLock(g, pv.getCenterX(), pv.getCenterY(), 16);
        }
        g.setClip(old);
        g.setColor(new Color(255, 255, 255, 50));
        g.draw(new RoundRectangle2D.Double(pv.x, pv.y, pv.width, pv.height, 14, 14));

        // información
        int ix = pv.x + pv.width + 14, iw = (int) r.getMaxX() - ix - 12;
        g.setFont(new Font("SansSerif", Font.PLAIN, 12));
        g.setColor(locked ? new Color(160, 160, 180) : new Color(210, 210, 230));
        String hint = coming ? "Una arena nueva llegará muy pronto. ¿Qué habrá dentro?" : a.hint;
        int ty = r.y + 58;
        for (String line : wrap(g, hint, iw)) { g.drawString(line, ix, ty); ty += 15; }

        drawCrown(g, ix + 8, r.y + 100, 7);
        g.setFont(new Font("SansSerif", Font.BOLD, 13));
        g.setColor(new Color(255, 215, 80, locked ? 170 : 255));
        int need = coming ? c.crowns : a.crowns;
        g.drawString(need == 0 ? "Arena inicial" : need + " coronas", ix + 20, r.y + 105);
        if (locked && !coming) {
            g.setFont(new Font("SansSerif", Font.PLAIN, 11));
            g.setColor(new Color(170, 170, 190));
            g.drawString("Te faltan " + (need - crowns), ix + 20, r.y + 120);
        }

        // premios
        g.setFont(new Font("SansSerif", Font.BOLD, 11));
        g.setColor(new Color(170, 170, 200));
        g.drawString("PREMIOS", ix, r.y + 138);
        boolean hasReward = coming || a.reward != null;
        if (!hasReward) {
            g.setFont(new Font("SansSerif", Font.PLAIN, 12));
            g.setColor(new Color(170, 170, 195));
            g.drawString("Aquí empieza todo", ix, r.y + 162);
        } else {
            double sx = ix + 18, sy = r.y + 162;
            if (coming) {
                dot(g, new Color(255, 255, 255, 40), sx, sy, 17);
                g.setColor(new Color(220, 220, 235));
                g.setFont(new Font("SansSerif", Font.BOLD, 16));
                centerText(g, "?", sx, sy + 6);
            } else {
                drawSkin(g, skinById(a.reward), sx, sy, 17, locked ? 0.5f : 1f, Math.sin(animT + k), 0);
            }
            // chip de estrellas
            int chipX = ix + 44, chipY = (int) sy - 12;
            g.setColor(new Color(255, 205, 60, locked ? 40 : 60));
            g.fillRoundRect(chipX, chipY, 78, 24, 12, 12);
            g.setColor(new Color(255, 215, 80, locked ? 170 : 255));
            g.setFont(new Font("SansSerif", Font.BOLD, 14));
            g.drawString("+" + ARENA_BONUS + " ★", chipX + 10, chipY + 17);
            g.setFont(new Font("SansSerif", Font.PLAIN, 10));
            g.setColor(passed || current ? new Color(120, 230, 140) : new Color(150, 150, 175));
            g.drawString(passed || current ? "✓ Recibido" : coming ? "Sorpresa" : "Al llegar", ix, r.y + 190);
        }
        if (coming) { g.setColor(new Color(0, 0, 0, 60)); g.fill(shape); }
        g.dispose();
    }

    /** Dibuja la arena en miniatura (con sus obstáculos moviéndose). */
    void drawArenaPreview(Graphics2D g0, Arena a, Rectangle pv) {
        Graphics2D g = (Graphics2D) g0.create();
        double sc = pv.width / (double) W;
        g.translate(pv.x, pv.y);
        g.scale(sc, sc);
        g.translate(0, -TOP);
        drawBackground(g, a);
        for (Plate p : a.plates) drawPlate(g, p.at(animT), a.style, p.moving());
        g.setColor(new Color(255, 225, 90));
        g.fill(star(CX + 110, CY - 150, 26, 12, animT));
        for (int i = 0; i < 3; i++) {
            double an = animT * 0.9 + i * 2.1;
            dot(g, new Color(255, 70, 110, 170), CX + Math.cos(an) * 130, CY + Math.sin(an * 1.3) * 160, 22);
        }
        dot(g, a.accent, CX, CY + 40, 24);
        g.dispose();
    }

    static void drawLock(Graphics2D g, double x, double y, double s) {
        g.setColor(new Color(230, 230, 240));
        g.setStroke(new BasicStroke((float) (s * 0.28)));
        g.draw(new Arc2D.Double(x - s * 0.55, y - s * 1.2, s * 1.1, s * 1.2, 0, 180, Arc2D.OPEN));
        g.setStroke(new BasicStroke(1f));
        g.fill(new RoundRectangle2D.Double(x - s * 0.85, y - s * 0.6, s * 1.7, s * 1.35, s * 0.3, s * 0.3));
        dot(g, new Color(40, 40, 55), x, y + 0.05 * s, s * 0.18);
    }

    static List<String> wrap(Graphics2D g, String text, int width) {
        List<String> out = new ArrayList<>();
        String line = "";
        for (String w : text.split(" ")) {
            String t = line.isEmpty() ? w : line + " " + w;
            if (g.getFontMetrics().stringWidth(t) > width && !line.isEmpty()) { out.add(line); line = w; } else line = t;
        }
        if (!line.isEmpty()) out.add(line);
        return out;
    }

    // ---------- Arena Imposible: clasificación ----------
    void drawRanking(Graphics2D g) {
        Color acc = IMPOSSIBLE.accent;
        g.setColor(acc);
        g.setFont(new Font("SansSerif", Font.BOLD, 32));
        centerText(g, "ARENA IMPOSIBLE ∞", W / 2.0, 50);
        g.setFont(new Font("SansSerif", Font.ITALIC, 13));
        g.setColor(new Color(220, 200, 210));
        centerText(g, IMPOSSIBLE.hint, W / 2.0, 75);
        g.setFont(new Font("SansSerif", Font.BOLD, 15));
        g.setColor(new Color(255, 215, 80));
        String my = "Tu récord: " + impBest + " ★";
        if (Online.myRank > 0) my += "   ·   Puesto mundial: #" + Online.myRank;
        centerText(g, my, W / 2.0, 100);

        tabSmall(g, tabWorld, "MUNDIAL", rankTab == 0, acc);
        tabSmall(g, tabLocal, "ESTE DISPOSITIVO", rankTab == 1, acc);

        List<Object[]> rows = rankTab == 0 ? Online.board : ranking;
        int bx = 30, by = 156, bwid = W - 60, rowH = 38;
        g.setColor(new Color(0, 0, 0, 120));
        g.fillRoundRect(bx, by, bwid, 46 + RANK_SIZE * rowH, 20, 20);
        g.setColor(new Color(acc.getRed(), acc.getGreen(), acc.getBlue(), 120));
        g.drawRoundRect(bx, by, bwid, 46 + RANK_SIZE * rowH, 20, 20);
        g.setFont(new Font("SansSerif", Font.BOLD, 12));
        g.setColor(new Color(200, 170, 180));
        g.drawString("#", bx + 22, by + 28);
        g.drawString("JUGADOR", bx + 62, by + 28);
        String hs = "ESTRELLAS";
        g.drawString(hs, bx + bwid - 20 - g.getFontMetrics().stringWidth(hs), by + 28);

        Color[] medal = {new Color(255, 205, 60), new Color(200, 205, 215), new Color(215, 140, 80)};
        for (int i = 0; i < RANK_SIZE; i++) {
            int y = by + 44 + i * rowH;
            boolean me = rankTab == 0 ? (i < rows.size() && ((String) rows.get(i)[0]).equalsIgnoreCase(playerName))
                                      : i == lastRankPos;
            if (me) {
                float pulse = (float) (0.5 + 0.5 * Math.sin(animT * 4));
                g.setColor(new Color(acc.getRed(), acc.getGreen(), acc.getBlue(), (int) (60 + 60 * pulse)));
                g.fillRoundRect(bx + 6, y, bwid - 12, rowH - 4, 12, 12);
            } else if (i % 2 == 0) {
                g.setColor(new Color(255, 255, 255, 10));
                g.fillRoundRect(bx + 6, y, bwid - 12, rowH - 4, 12, 12);
            }
            double cy = y + (rowH - 4) / 2.0;
            dot(g, i < 3 ? medal[i] : new Color(70, 60, 80), bx + 26, cy, 13);
            g.setColor(i < 3 ? new Color(30, 20, 10) : Color.WHITE);
            g.setFont(new Font("SansSerif", Font.BOLD, 13));
            centerText(g, String.valueOf(i + 1), bx + 26, cy + 5);
            if (i < rows.size()) {
                Object[] e = rows.get(i);
                g.setColor(Color.WHITE);
                g.setFont(new Font("SansSerif", Font.BOLD, 16));
                g.drawString((String) e[0], bx + 62, (int) cy + 6);
                String sc = e[1] + " ★";
                g.setColor(new Color(255, 215, 80));
                g.drawString(sc, bx + bwid - 20 - g.getFontMetrics().stringWidth(sc), (int) cy + 6);
                if (e.length > 2 && e[2] != null) {
                    g.setFont(new Font("SansSerif", Font.PLAIN, 11));
                    g.setColor(new Color(170, 150, 160));
                    g.drawString((String) e[2], bx + bwid - 110, (int) cy + 5);
                }
            } else {
                g.setColor(new Color(120, 100, 110));
                g.setFont(new Font("SansSerif", Font.PLAIN, 15));
                g.drawString("—", bx + 62, (int) cy + 5);
            }
        }
        g.setFont(new Font("SansSerif", Font.PLAIN, 12));
        String note;
        Color nc = new Color(180, 160, 170);
        if (rankTab == 1) note = "Marcas hechas en este ordenador";
        else if (!Online.configured()) { note = "Clasificación mundial aún no configurada (ver SUPABASE_GUIA.md)"; nc = new Color(255, 170, 120); }
        else { note = "Clasificación mundial · " + Online.status; if (pendingBest > 0) note += " · récord pendiente de subir"; }
        g.setColor(nc);
        centerText(g, note, W / 2.0, 600);
        button(g, btnImpPlay, "JUGAR", acc);
        button(g, btnImpBack, "VOLVER", new Color(180, 180, 210));
    }

    void tabSmall(Graphics2D g, Rectangle r, String text, boolean on, Color c) {
        g.setColor(on ? new Color(c.getRed(), c.getGreen(), c.getBlue(), 80) : new Color(255, 255, 255, 14));
        g.fillRoundRect(r.x, r.y, r.width, r.height, 14, 14);
        if (on) { g.setColor(c); g.setStroke(new BasicStroke(2f)); g.drawRoundRect(r.x, r.y, r.width, r.height, 14, 14); g.setStroke(new BasicStroke(1f)); }
        g.setColor(on ? Color.WHITE : new Color(180, 170, 190));
        g.setFont(new Font("SansSerif", Font.BOLD, 13));
        centerText(g, text, r.getCenterX(), r.getCenterY() + 5);
    }

    void drawNameEntry(Graphics2D g) {
        drawSkin(g, skin(), W / 2.0, 110, 30, 1f, Math.sin(animT), 0.2);
        g.setColor(Color.WHITE);
        g.setFont(new Font("SansSerif", Font.BOLD, 30));
        centerText(g, changingNick ? "CAMBIAR NICKNAME" : "ELIGE TU NICKNAME", W / 2.0, 190);
        g.setFont(new Font("SansSerif", Font.PLAIN, 14));
        g.setColor(new Color(220, 200, 210));
        centerText(g, "Así aparecerás en la clasificación mundial.", W / 2.0, 225);
        centerText(g, "Sin correo ni contraseña: tu cuenta es anónima.", W / 2.0, 247);

        Rectangle box = new Rectangle(60, 290, W - 120, 58);
        g.setColor(new Color(0, 0, 0, 150));
        g.fillRoundRect(box.x, box.y, box.width, box.height, 16, 16);
        g.setColor(IMPOSSIBLE.accent);
        g.setStroke(new BasicStroke(2f));
        g.drawRoundRect(box.x, box.y, box.width, box.height, 16, 16);
        g.setStroke(new BasicStroke(1f));
        g.setColor(Color.WHITE);
        g.setFont(new Font("SansSerif", Font.BOLD, 26));
        String shown = nameInput + (!nickBusy && (animT % 1.0) < 0.5 ? "|" : " ");
        centerText(g, shown, W / 2.0, box.y + 39);
        g.setFont(new Font("SansSerif", Font.PLAIN, 12));
        g.setColor(new Color(170, 150, 160));
        centerText(g, "De 3 a 12 letras, números o _  ·  Enter para guardar", W / 2.0, 372);
        if (!nickMsg.isEmpty()) {
            g.setFont(new Font("SansSerif", Font.BOLD, 14));
            g.setColor(nickBusy ? new Color(200, 200, 230) : new Color(255, 140, 140));
            centerText(g, nickMsg, W / 2.0, 410);
        }
        String saveTxt = nickBusy ? "..." : "GUARDAR";
        if (changingNick) {
            button(g, btnSaveNick2, saveTxt, new Color(120, 240, 140));
            button(g, btnCancelNick, "CANCELAR", new Color(180, 180, 210));
        } else button(g, btnSaveName, saveTxt, new Color(120, 240, 140));
        g.setFont(new Font("SansSerif", Font.PLAIN, 12));
        g.setColor(new Color(150, 140, 165));
        centerText(g, "¿Qué pasa si cambio de dispositivo? Míralo en el botón «?» del menú.", W / 2.0, 540);
    }

    // ---------- Cómo se juega ----------
    static final String[][] HELP = {
        {"EL OBJETIVO", "Mueve tu bolita con el ratón y coge la estrella antes de que se acabe el tiempo (la barra de arriba). Cada estrella empieza una ronda nueva."},
        {"TUS ECOS", "Cuando coges una estrella, todo lo que hiciste en esa ronda se convierte en un eco: una copia de ti que repite tus movimientos una y otra vez. Si un eco te toca, pierdes. Durante el primer segundo de cada ronda los ecos no hacen daño (se ven con borde discontinuo). Truco: tus movimientos de ahora serán tus obstáculos después."},
        {"CORONAS Y ARENAS", "Cada partida acaba cuando te atrapan. Según tus estrellas: de 0 a 3 pierdes 10 coronas, de 4 a 7 ganas 15 y con 8 o más ganas 30. Con las coronas subes de arena: Bosque Eco (100), Fábrica (300) y Glaciar (600). Nunca bajas de una arena que ya hayas alcanzado."},
        {"CADA ARENA ES DISTINTA", "Bosque Eco: troncos que te bloquean a ti, pero tus ecos los atraviesan. Fábrica: pistones que se mueven y te pueden aplastar. Glaciar: el suelo resbala, así que frena con tiempo."},
        {"PREMIOS", "Al llegar a cada arena nueva ganas su diseño exclusivo y 200 estrellas de regalo. Puedes ver todas las arenas y sus premios en el Camino de arenas."},
        {"ARENA IMPOSIBLE", "Sin obstáculos y sin final: aguanta todo lo que puedas mientras tus ecos se acumulan. Tu mejor marca entra en la clasificación mundial con tu nickname."},
        {"RETO DIARIO", "Cada día hay un reto distinto, igual para todos. Da el doble de estrellas. ¡Comparte tu resultado en los comentarios de los vídeos!"},
        {"LA TIENDA", "Con las estrellas compras diseños para tu bolita (y tus ecos): Estándar 300, Premium 500, Premium Deluxe 700 y Legendarias 1000, que dejan destellos al jugar. Las Exclusivas y las banderas se consiguen con los packs de apoyo (pestaña PACKS): así ayudas a que el juego siga creciendo."},
        {"PACKS DE APOYO", "En la Tienda, pestaña PACKS, puedes apoyar el juego y conseguir las banderas y los diseños exclusivos: Pack Banderas (2,99 €), Pack Exclusivo (4,99 €) o Pack Completo (5,99 €). Cómo se compra: 1) Pulsa el pack y luego IR A PAGAR; se abrirá Gumroad en tu navegador. 2) Paga con tarjeta o PayPal (si eres menor, pide permiso a un adulto). 3) Te llegará un correo con un CÓDIGO DE LICENCIA (mira también en spam). 4) Vuelve al juego, pulsa TENGO UN CÓDIGO, pégalo con Ctrl+V y pulsa CANJEAR. Guarda el correo: con ese código recuperas tu pack en otro ordenador."},
        {"TU CUENTA", "Al empezar eliges un nickname y el juego crea una cuenta anónima: no se pide correo ni ningún dato personal. En el servidor solo se guardan tu nickname y tu récord de la Arena Imposible. Tus estrellas, coronas, diseños y ajustes se guardan en este dispositivo. Puedes cambiar tu nickname en Ajustes."},
        {"!¿Y SI CAMBIO DE DISPOSITIVO?", "Como la cuenta es anónima, no se puede recuperar en otro ordenador ni si borras el juego: empezarías de cero (estrellas, coronas, diseños y récord). Los packs de apoyo sí se recuperan: canjea otra vez tu código de licencia. Tu marca antigua seguirá en la clasificación con tu nickname anterior, y ese nickname quedará ocupado por tu cuenta antigua, así que tendrás que elegir otro. Cuando Eco llegue a Google Play podrás vincular tu cuenta de Google Play Juegos para guardar tu progreso en la nube y llevártelo a cualquier dispositivo."},
    };

    void drawHelp(Graphics2D g) {
        g.setColor(Color.WHITE);
        g.setFont(new Font("SansSerif", Font.BOLD, 32));
        centerText(g, "CÓMO SE JUEGA", W / 2.0, 60);
        g.setFont(new Font("SansSerif", Font.PLAIN, 12));
        g.setColor(new Color(170, 170, 200));
        centerText(g, "Rueda del ratón para leer más", W / 2.0, 84);

        int top = 100, bottom = H - 104;
        Shape old = g.getClip();
        g.clipRect(0, top, W, bottom - top);
        double y = top + 14 - helpScroll;
        int x = 34, w = W - 68;
        for (String[] sec : HELP) {
            boolean warn = sec[0].startsWith("!");
            String title = warn ? sec[0].substring(1) : sec[0];
            g.setFont(new Font("SansSerif", Font.PLAIN, 14));
            List<String> lines = wrap(g, sec[1], w - (warn ? 28 : 16));
            double boxH = 38 + lines.size() * 19 + 10;
            Color c = warn ? new Color(255, 160, 60) : new Color(80, 200, 255);
            g.setColor(warn ? new Color(255, 160, 60, 35) : new Color(255, 255, 255, 12));
            g.fill(new RoundRectangle2D.Double(x - 10, y - 8, w + 20, boxH, 16, 16));
            if (warn) {
                g.setColor(c);
                g.setStroke(new BasicStroke(2f));
                g.draw(new RoundRectangle2D.Double(x - 10, y - 8, w + 20, boxH, 16, 16));
                g.setStroke(new BasicStroke(1f));
            }
            g.setColor(c);
            g.fill(new RoundRectangle2D.Double(x, y + 4, 4, 18, 4, 4));
            g.setFont(new Font("SansSerif", Font.BOLD, 16));
            g.drawString(title, x + 12, (float) (y + 20));
            g.setFont(new Font("SansSerif", Font.PLAIN, 14));
            g.setColor(new Color(220, 220, 238));
            double ly = y + 44;
            for (String line : lines) { g.drawString(line, x + (warn ? 12 : 4), (float) ly); ly += 19; }
            y += boxH + 14;
        }
        helpH = y + helpScroll - top;
        g.setClip(old);
        if (helpH > bottom - top) {
            double frac = helpScroll / Math.max(1, helpH - (bottom - top)), barH = 60;
            g.setColor(new Color(255, 255, 255, 50));
            g.fillRoundRect(W - 8, (int) (top + frac * (bottom - top - barH)), 4, (int) barH, 4, 4);
        }
        button(g, btnBack, "VOLVER", new Color(180, 180, 210));
    }

    void drawShop(Graphics2D g) {
        g.setColor(Color.WHITE);
        g.setFont(new Font("SansSerif", Font.BOLD, 40));
        centerText(g, "TIENDA", W / 2.0, 70);
        g.setFont(new Font("SansSerif", Font.BOLD, 20));
        g.setColor(new Color(255, 220, 90));
        centerText(g, "★ " + coins, W / 2.0, 105);
        g.setFont(new Font("SansSerif", Font.PLAIN, 12));
        g.setColor(new Color(170, 170, 200));
        centerText(g, "Tu diseño se aplica a ti y a todos tus ecos", W / 2.0, 128);

        for (int i = 0; i < tabs.length; i++) tab(g, tabs[i], TAB_NAMES[i], shopTab == i, TAB_COLORS[i]);

        if (shopTab == 3) {
            drawPacks(g);
            button(g, btnBack, "VOLVER", new Color(180, 180, 210));
            g.setFont(new Font("SansSerif", Font.PLAIN, 11));
            g.setColor(new Color(130, 130, 160));
            centerText(g, "Pago seguro con Gumroad · Comprar es una forma de apoyar el juego ♥", W / 2.0, H - 16);
            drawShopToast(g);
            if (buyInfoOpen) drawBuyInfo(g);
            return;
        }
        shopScroll = clamp(shopScroll, 0, maxScroll());
        Shape oldClip = g.getClip();
        g.clipRect(0, GRID_TOP - 6, W, GRID_BOTTOM - GRID_TOP + 12);
        int idx = 0;
        for (Slot sl : shopLayout()) {
            int y = (int) (sl.y - shopScroll);
            if (sl.header != null) {
                if (y > GRID_BOTTOM || y + 40 < GRID_TOP - 6) continue;
                drawSectionHeader(g, sl.header, y);
                continue;
            }
            Rectangle r = cardRect(sl);
            idx++;
            if (r.y > GRID_BOTTOM || r.y + r.height < GRID_TOP - 6) continue;
            drawCard(g, sl.skin, r, idx);
        }
        g.setClip(oldClip);
        g.setClip(oldClip);

        if (maxScroll() > 0) { // barra de scroll
            double frac = shopScroll / maxScroll(), barH = 60;
            g.setColor(new Color(255, 255, 255, 50));
            g.fillRoundRect(W - 8, (int) (GRID_TOP + frac * (GRID_BOTTOM - GRID_TOP - barH)), 4, (int) barH, 4, 4);
        }

        button(g, btnBack, "VOLVER", new Color(180, 180, 210));
        g.setFont(new Font("SansSerif", Font.PLAIN, 11));
        g.setColor(new Color(130, 130, 160));
        centerText(g, "Rueda del ratón para bajar", W / 2.0, H - 16);

        if (confirm != null) drawConfirm(g);
        drawShopToast(g);
    }

    void drawShopToast(Graphics2D g) {
        if (toastT > 0) {
            g.setFont(new Font("SansSerif", Font.BOLD, 15));
            int tw = g.getFontMetrics().stringWidth(toast) + 30;
            g.setColor(new Color(0, 0, 0, 200));
            g.fillRoundRect((W - tw) / 2, GRID_BOTTOM - 40, tw, 34, 17, 17);
            g.setColor(Color.WHITE);
            centerText(g, toast, W / 2.0, GRID_BOTTOM - 18);
        }
    }

    Color tierColor(Tier t, double phase) {
        return t == Tier.EXCLUSIVA ? Color.getHSBColor((float) ((animT * 0.25 + phase) % 1.0), 0.65f, 1f) : t.color;
    }

    void drawSectionHeader(Graphics2D g, Tier t, int y) {
        Color c = tierColor(t, 0);
        g.setFont(new Font("SansSerif", Font.BOLD, 16));
        g.setColor(c);
        g.drawString(t.title, 26, y + 22);
        int tw = g.getFontMetrics().stringWidth(t.title);
        String price = t == Tier.ARENA ? "Se ganan subiendo de arena"
                : t.euros != null ? "En el " + packFor(t).name + " · " + t.euros : t.stars + " ★ cada uno";
        g.setFont(new Font("SansSerif", Font.PLAIN, 12));
        int pw = g.getFontMetrics().stringWidth(price);
        g.setColor(new Color(200, 200, 225));
        g.drawString(price, W - 26 - pw, y + 21);
        g.setColor(new Color(c.getRed(), c.getGreen(), c.getBlue(), 90));
        g.fillRect(26 + tw + 10, y + 15, Math.max(0, W - 26 - pw - 10 - (26 + tw + 10)), 2);
    }

    void drawCard(Graphics2D g0, Skin s, Rectangle r, int i) {
        Graphics2D g = (Graphics2D) g0.create();
        Tier t = s.tier;
        Color c = tierColor(t, i * 0.13);
        boolean has = owned.contains(s.id), eq = selected.equals(s.id);
        RoundRectangle2D shape = new RoundRectangle2D.Double(r.x, r.y, r.width, r.height, 20, 20);

        // Brillo exterior en las exclusivas
        if (t == Tier.EXCLUSIVA) {
            g.setColor(new Color(c.getRed(), c.getGreen(), c.getBlue(), 55));
            g.fill(new RoundRectangle2D.Double(r.x - 4, r.y - 4, r.width + 8, r.height + 8, 26, 26));
        }
        // Fondo con el color de la categoría
        g.setPaint(new GradientPaint(0, r.y, new Color(c.getRed(), c.getGreen(), c.getBlue(), t.shiny() ? 75 : 50),
                0, r.y + r.height, new Color(c.getRed() / 4, c.getGreen() / 4, c.getBlue() / 4, 160)));
        g.fill(shape);
        // Destello que recorre las legendarias y exclusivas
        if (t.shiny()) {
            Shape old = g.getClip();
            g.clip(shape);
            double sx = r.x - 80 + ((animT * 90 + i * 37) % (r.width + 200));
            Path2D band = new Path2D.Double();
            band.moveTo(sx, r.y + r.height); band.lineTo(sx + 26, r.y + r.height);
            band.lineTo(sx + 86, r.y); band.lineTo(sx + 60, r.y); band.closePath();
            g.setColor(new Color(255, 255, 255, 40));
            g.fill(band);
            g.setClip(old);
        }
        // Borde
        g.setColor(eq ? Color.WHITE : new Color(c.getRed(), c.getGreen(), c.getBlue(), t.shiny() ? 255 : 170));
        g.setStroke(new BasicStroke(eq ? 3f : t == Tier.EXCLUSIVA ? 2.5f : t == Tier.LEGENDARIA ? 2f : 1.5f));
        g.draw(shape);
        g.setStroke(new BasicStroke(1f));

        // Etiqueta de categoría
        g.setFont(new Font("SansSerif", Font.BOLD, 10));
        String badge = t.badge;
        int bw = g.getFontMetrics().stringWidth(badge) + 14;
        g.setColor(c);
        g.fillRoundRect((int) (r.getCenterX() - bw / 2.0), r.y + 8, bw, 16, 8, 8);
        g.setColor(new Color(15, 12, 25));
        centerText(g, badge, r.getCenterX(), r.y + 20);
        if (t.shiny()) { // estrellitas decorativas
            g.setColor(new Color(255, 255, 255, (int) (140 + 110 * Math.sin(animT * 4 + i))));
            g.fill(star(r.x + 16, r.y + 16, 5, 2, 0));
            g.fill(star(r.getMaxX() - 16, r.y + 16, 5, 2, 0));
        }

        // Vista previa
        double cx = r.getCenterX(), cy = r.y + 70;
        g.setColor(new Color(s.trail.getRed(), s.trail.getGreen(), s.trail.getBlue(), 45));
        fillCircle(g, cx, cy, 82);
        drawSkin(g, s, cx, cy, 32, 1f, Math.sin(animT * 1.3 + i), Math.cos(animT * 0.9 + i) * 0.3);

        g.setColor(Color.WHITE);
        g.setFont(new Font("SansSerif", Font.BOLD, 14));
        centerText(g, s.name, cx, r.y + 128);

        String label; Color lc;
        if (eq) { label = "EQUIPADO"; lc = new Color(150, 255, 180); }
        else if (has) { label = "Usar"; lc = new Color(150, 255, 180); }
        else if (s.arena >= 0) { label = "Arena " + (s.arena + 1); lc = Tier.ARENA.color; }
        else if (s.euros != null) { label = "EN PACK ♥"; lc = new Color(120, 220, 255); }
        else { label = "★ " + s.stars; lc = coins >= s.stars ? new Color(255, 220, 90) : new Color(150, 150, 170); }
        g.setFont(new Font("SansSerif", Font.BOLD, 13));
        int lw = g.getFontMetrics().stringWidth(label) + 20;
        g.setColor(new Color(lc.getRed(), lc.getGreen(), lc.getBlue(), 45));
        g.fillRoundRect((int) (cx - lw / 2.0), r.y + 137, lw, 21, 12, 12);
        g.setColor(lc);
        centerText(g, label, cx, r.y + 152);
        g.dispose();
    }

    void tab(Graphics2D g, Rectangle r, String text, boolean on, Color c) {
        g.setColor(on ? new Color(c.getRed(), c.getGreen(), c.getBlue(), 70) : new Color(255, 255, 255, 12));
        g.fillRoundRect(r.x, r.y, r.width, r.height, 16, 16);
        if (on) {
            g.setColor(c);
            g.setStroke(new BasicStroke(2f));
            g.drawRoundRect(r.x, r.y, r.width, r.height, 16, 16);
            g.setStroke(new BasicStroke(1f));
        }
        g.setColor(on ? Color.WHITE : new Color(170, 170, 200));
        g.setFont(new Font("SansSerif", Font.BOLD, 14));
        centerText(g, text, r.getCenterX(), r.getCenterY() + 5);
    }

    void drawConfirm(Graphics2D g) {
        Skin s = confirm;
        g.setColor(new Color(0, 0, 0, 190));
        g.fillRect(-20, -20, W + 40, H + 40);
        g.setColor(new Color(30, 28, 55));
        g.fillRoundRect(40, 190, W - 80, 350, 26, 26);
        g.setColor(tierColor(s.tier, 0));
        g.setStroke(new BasicStroke(2.5f));
        g.drawRoundRect(40, 190, W - 80, 350, 26, 26);
        g.setStroke(new BasicStroke(1f));
        g.setColor(new Color(s.trail.getRed(), s.trail.getGreen(), s.trail.getBlue(), 50));
        fillCircle(g, W / 2.0, 290, 130);
        drawSkin(g, s, W / 2.0, 290, 50, 1f, Math.sin(animT * 1.5), 0.2);
        Color tc = tierColor(s.tier, 0);
        g.setFont(new Font("SansSerif", Font.BOLD, 11));
        int bw = g.getFontMetrics().stringWidth(s.tier.badge) + 16;
        g.setColor(tc);
        g.fillRoundRect(W / 2 - bw / 2, 205, bw, 18, 9, 9);
        g.setColor(new Color(15, 12, 25));
        centerText(g, s.tier.badge, W / 2.0, 218);
        g.setColor(Color.WHITE);
        g.setFont(new Font("SansSerif", Font.BOLD, 24));
        centerText(g, s.name, W / 2.0, 385);
        g.setFont(new Font("SansSerif", Font.PLAIN, 16));
        g.setColor(new Color(210, 210, 235));
        if (s.euros != null) {
            centerText(g, "¿Comprar por " + s.euros + "?", W / 2.0, 418);
            g.setFont(new Font("SansSerif", Font.ITALIC, 12));
            g.setColor(new Color(150, 150, 180));
            centerText(g, "Prototipo: compra simulada, no se cobra nada", W / 2.0, 446);
        } else {
            centerText(g, "¿Comprar por ★ " + s.stars + "?", W / 2.0, 418);
            g.setFont(new Font("SansSerif", Font.PLAIN, 13));
            g.setColor(new Color(150, 150, 180));
            centerText(g, "Te quedarán ★ " + (coins - s.stars), W / 2.0, 446);
        }
        button(g, btnBuy, "COMPRAR", new Color(90, 230, 140));
        button(g, btnCancel, "CANCELAR", new Color(200, 200, 220));
    }

    void drawOver(Graphics2D g) {
        float a = (float) clamp(overT * 3, 0, 1);
        g.setColor(new Color(0, 0, 0, (int) (185 * a)));
        g.fillRect(-20, -20, W + 40, H + 40);
        g.setColor(new Color(255, 90, 110));
        g.setFont(new Font("SansSerif", Font.BOLD, 28));
        centerText(g, overMsg, W / 2.0, 170);
        g.setColor(lvl().accent);
        g.setFont(new Font("SansSerif", Font.BOLD, 18));
        centerText(g, (daily ? "Reto diario · " : "") + lvl().name, W / 2.0, 205);
        g.setColor(Color.WHITE);
        g.setFont(new Font("SansSerif", Font.BOLD, 64));
        centerText(g, String.valueOf(stars), W / 2.0, 275);
        g.setFont(new Font("SansSerif", Font.PLAIN, 18));
        centerText(g, stars == 1 ? "estrella" : "estrellas", W / 2.0, 302);

        if (impossible) {
            centerText(g, "Tu récord: " + impBest, W / 2.0, 350);
            if (impNewBest) {
                g.setColor(new Color(255, 215, 80));
                g.setFont(new Font("SansSerif", Font.BOLD, 22));
                centerText(g, "¡NUEVO RÉCORD PERSONAL!", W / 2.0, 395);
            }
            if (impNewBest && Online.configured()) {
                g.setColor(new Color(120, 240, 140));
                g.setFont(new Font("SansSerif", Font.BOLD, 16));
                centerText(g, pendingBest == 0 ? "✓ Récord subido a la clasificación mundial" : "Subiendo récord a la clasificación mundial...", W / 2.0, 435);
            } else if (lastRankPos >= 0) {
                g.setColor(new Color(120, 240, 140));
                g.setFont(new Font("SansSerif", Font.BOLD, 16));
                centerText(g, "Puesto nº " + (lastRankPos + 1) + " en este dispositivo", W / 2.0, 435);
            }
        } else if (daily) {
            centerText(g, "Récord de hoy: " + bestDaily, W / 2.0, 350);
            g.setColor(new Color(255, 220, 90));
            g.setFont(new Font("SansSerif", Font.ITALIC, 15));
            String d = LocalDate.now().getDayOfMonth() + "/" + LocalDate.now().getMonthValue();
            centerText(g, "\"" + stars + " estrellas en el reto del " + d + ". ¿Me superas?\"", W / 2.0, 390);
            g.setFont(new Font("SansSerif", Font.PLAIN, 13));
            g.setColor(new Color(200, 200, 220));
            centerText(g, "¡Compártelo en los comentarios del vídeo!", W / 2.0, 412);
        } else {
            // Coronas ganadas o perdidas (con animación de recuento)
            double k = clamp((overT - 0.4) / 0.8, 0, 1);
            int shown = (int) Math.round(crownsBefore + lastDelta * k);
            String delta = lastDelta > 0 ? "+" + lastDelta : lastDelta < 0 ? String.valueOf(lastDelta) : "±0";
            g.setFont(new Font("SansSerif", Font.BOLD, 34));
            int dw = g.getFontMetrics().stringWidth(delta);
            drawCrown(g, W / 2.0 - dw / 2.0 - 22, 344, 15);
            g.setColor(lastDelta > 0 ? new Color(120, 240, 140) : lastDelta < 0 ? new Color(255, 100, 110) : new Color(200, 200, 220));
            g.drawString(delta, (float) (W / 2.0 - dw / 2.0 + 4), 356);
            if (lastDelta == 0 && crownDelta(stars) < 0) {
                g.setFont(new Font("SansSerif", Font.PLAIN, 13));
                g.setColor(new Color(200, 200, 220));
                centerText(g, "Protegido: no bajas de tu arena", W / 2.0, 380);
            }

            int ai = arenaFor(shown);
            Arena cur = ARENAS[ai];
            g.setFont(new Font("SansSerif", Font.PLAIN, 15));
            g.setColor(new Color(220, 220, 240));
            if (ai < ARENAS.length - 1) {
                Arena nx = ARENAS[ai + 1];
                double fr = (shown - cur.crowns) / (double) (nx.crowns - cur.crowns);
                progressBar(g, W / 2.0 - 130, 398, 260, 10, fr, new Color(255, 205, 60));
                centerText(g, shown + " / " + nx.crowns + "  →  " + nx.name, W / 2.0, 430);
            } else {
                centerText(g, shown + " coronas  ·  Arena máxima", W / 2.0, 430);
            }

            if (newArena && overT > 1.2) {
                Arena na = myArena();
                double pop = clamp((overT - 1.2) * 4, 0, 1);
                int bw = (int) (360 * pop), bh = 135;
                g.setColor(new Color(0, 0, 0, 160));
                g.fillRoundRect((W - bw) / 2, 455, bw, bh, 22, 22);
                g.setColor(na.accent);
                g.setStroke(new BasicStroke(2.5f));
                g.drawRoundRect((W - bw) / 2, 455, bw, bh, 22, 22);
                g.setStroke(new BasicStroke(1f));
                if (pop >= 1) {
                    g.setFont(new Font("SansSerif", Font.BOLD, 22));
                    centerText(g, "¡NUEVA ARENA: " + na.name.toUpperCase() + "!", W / 2.0, 490);
                    if (na.reward != null) {
                        Skin rw = skinById(na.reward);
                        drawSkin(g, rw, W / 2.0 - 70, 526, 18, 1f, Math.sin(animT), 0);
                        g.setColor(Color.WHITE);
                        g.setFont(new Font("SansSerif", Font.PLAIN, 15));
                        g.drawString("Premio: diseño " + rw.name, (float) (W / 2.0 - 40), 531);
                    }
                    g.setColor(new Color(255, 215, 80));
                    g.setFont(new Font("SansSerif", Font.BOLD, 16));
                    centerText(g, "+ " + ARENA_BONUS + " ★ de bonus", W / 2.0, 570);
                }
            }
        }
        if (overT > 0.6) {
            g.setColor(new Color(200, 200, 230, (int) (150 + 100 * Math.sin(animT * 4))));
            g.setFont(new Font("SansSerif", Font.PLAIN, 16));
            centerText(g, "Haz clic para continuar", W / 2.0, 630);
        }
    }

    void progressBar(Graphics2D g, double x, double y, double w, double h, double frac, Color c) {
        g.setColor(new Color(255, 255, 255, 35));
        g.fill(new RoundRectangle2D.Double(x, y, w, h, h, h));
        g.setColor(c);
        g.fill(new RoundRectangle2D.Double(x, y, Math.max(h, w * clamp(frac, 0, 1)), h, h, h));
    }

    static void drawCrown(Graphics2D g, double x, double y, double s) {
        Path2D p = new Path2D.Double();
        p.moveTo(x - s, y + 0.6 * s);
        p.lineTo(x - s, y - 0.4 * s);
        p.lineTo(x - 0.5 * s, y + 0.05 * s);
        p.lineTo(x, y - 0.7 * s);
        p.lineTo(x + 0.5 * s, y + 0.05 * s);
        p.lineTo(x + s, y - 0.4 * s);
        p.lineTo(x + s, y + 0.6 * s);
        p.closePath();
        g.setColor(new Color(255, 205, 60));
        g.fill(p);
        g.setColor(new Color(200, 130, 20));
        g.fill(new Rectangle2D.Double(x - s, y + 0.35 * s, 2 * s, 0.25 * s));
    }

    // ---------- Fondos y obstáculos según la arena ----------
    void drawBackground(Graphics2D g, Arena a) {
        g.setPaint(new GradientPaint(0, 0, a.bgTop, 0, H, a.bgBottom));
        g.fillRect(-20, -20, W + 40, H + 40);
        g.setColor(new Color(255, 255, 255, 10));
        for (int x = 0; x < W; x += 40) g.drawLine(x, 0, x, H);
        for (int y = 0; y < H; y += 40) g.drawLine(0, y, W, y);
        switch (a.style) {
            case LOGS -> { // luciérnagas
                for (int i = 0; i < 18; i++) {
                    double x = (i * 137 % W) + Math.sin(animT * 0.7 + i) * 20;
                    double y = (i * 251 % (H - TOP)) + TOP + Math.cos(animT * 0.5 + i * 2) * 15;
                    int al = (int) (60 + 60 * Math.sin(animT * 2 + i));
                    g.setColor(new Color(220, 255, 120, Math.max(0, al)));
                    fillCircle(g, x, y, 4);
                }
            }
            case METAL -> { // remaches
                g.setColor(new Color(255, 255, 255, 16));
                for (int x = 20; x < W; x += 80) for (int y = TOP + 20; y < H; y += 80) fillCircle(g, x, y, 5);
            }
            case VOID -> { // ondas de eco que salen del centro
                for (int i = 0; i < 4; i++) {
                    double k = ((animT * 0.25 + i / 4.0) % 1.0);
                    g.setColor(new Color(255, 60, 85, (int) (60 * (1 - k))));
                    g.setStroke(new BasicStroke(2f));
                    double rr = 40 + k * 420;
                    g.draw(new Ellipse2D.Double(CX - rr, CY - rr, rr * 2, rr * 2));
                }
                g.setStroke(new BasicStroke(1f));
            }
            case ICE -> { // nieve
                for (int i = 0; i < 45; i++) {
                    double sp = 20 + (i % 4) * 12;
                    double x = (i * 97 % W) + Math.sin(animT + i) * 12;
                    double y = (i * 53 + animT * sp) % H;
                    g.setColor(new Color(255, 255, 255, 60 + (i % 3) * 30));
                    fillCircle(g, x, y, 2 + (i % 3));
                }
            }
            default -> { }
        }
    }

    void drawPlate(Graphics2D g0, Rectangle2D r, Style style, boolean moving) {
        Graphics2D g = (Graphics2D) g0.create();
        RoundRectangle2D shape = new RoundRectangle2D.Double(r.getX(), r.getY(), r.getWidth(), r.getHeight(), 9, 9);
        boolean horiz = r.getWidth() >= r.getHeight();
        switch (style) {
            case LOGS -> {
                g.setColor(new Color(0, 0, 0, 70));
                g.fill(new RoundRectangle2D.Double(r.getX() + 2, r.getY() + 4, r.getWidth(), r.getHeight(), 9, 9));
                g.setColor(new Color(128, 84, 46));
                g.fill(shape);
                g.setColor(new Color(160, 110, 62));
                g.setStroke(new BasicStroke(1.5f));
                if (horiz) for (double k = 0.33; k < 1; k += 0.33)
                    g.draw(new Line2D.Double(r.getX() + 8, r.getY() + r.getHeight() * k, r.getMaxX() - 8, r.getY() + r.getHeight() * k));
                else for (double k = 0.33; k < 1; k += 0.33)
                    g.draw(new Line2D.Double(r.getX() + r.getWidth() * k, r.getY() + 8, r.getX() + r.getWidth() * k, r.getMaxY() - 8));
                double e = Math.min(r.getWidth(), r.getHeight());
                g.setColor(new Color(190, 140, 85));
                if (horiz) g.fill(new Ellipse2D.Double(r.getMaxX() - e * 0.8, r.getY(), e * 0.8, e));
                else g.fill(new Ellipse2D.Double(r.getX(), r.getMaxY() - e * 0.8, e, e * 0.8));
                g.setColor(new Color(70, 45, 25));
                g.setStroke(new BasicStroke(2f));
                g.draw(shape);
            }
            case METAL -> {
                g.setColor(new Color(0, 0, 0, 90));
                g.fill(new RoundRectangle2D.Double(r.getX() + 2, r.getY() + 4, r.getWidth(), r.getHeight(), 9, 9));
                g.clip(shape);
                g.setColor(new Color(245, 190, 35));
                g.fill(r);
                g.setColor(new Color(30, 30, 30));
                double off = moving ? (animT * 30) % 20 : 0;
                for (double k = -r.getHeight() - 20 + off; k < r.getWidth() + r.getHeight(); k += 20) {
                    Path2D st = new Path2D.Double();
                    st.moveTo(r.getX() + k, r.getMaxY());
                    st.lineTo(r.getX() + k + 10, r.getMaxY());
                    st.lineTo(r.getX() + k + 10 + r.getHeight() * (horiz ? 1 : 0.4), r.getY());
                    st.lineTo(r.getX() + k + r.getHeight() * (horiz ? 1 : 0.4), r.getY());
                    st.closePath();
                    g.fill(st);
                }
                g.setClip(null);
                g.setColor(new Color(70, 70, 75));
                g.setStroke(new BasicStroke(2.5f));
                g.draw(shape);
            }
            case ICE -> {
                g.setColor(new Color(170, 225, 255, 50));
                g.fill(new RoundRectangle2D.Double(r.getX() - 5, r.getY() - 5, r.getWidth() + 10, r.getHeight() + 10, 14, 14));
                g.setPaint(new GradientPaint(0, (float) r.getY(), new Color(225, 245, 255, 220), 0, (float) r.getMaxY(), new Color(120, 190, 240, 200)));
                g.fill(shape);
                g.setColor(new Color(255, 255, 255, 200));
                g.setStroke(new BasicStroke(1.5f));
                g.draw(new Line2D.Double(r.getX() + 6, r.getY() + 4, r.getX() + r.getWidth() * 0.5, r.getY() + 4));
                g.setColor(new Color(255, 255, 255, 140));
                g.draw(shape);
            }
            default -> {
                Color c = moving ? new Color(170, 120, 255) : new Color(120, 150, 200);
                g.setColor(new Color(c.getRed(), c.getGreen(), c.getBlue(), 45));
                g.fill(new RoundRectangle2D.Double(r.getX() - 4, r.getY() - 4, r.getWidth() + 8, r.getHeight() + 8, 14, 14));
                g.setColor(c);
                g.fill(shape);
            }
        }
        g.dispose();
    }

    void button(Graphics2D g, Rectangle r, String text, Color c) {
        g.setColor(new Color(c.getRed(), c.getGreen(), c.getBlue(), 40));
        g.fillRoundRect(r.x, r.y, r.width, r.height, 20, 20);
        g.setColor(c);
        g.setStroke(new BasicStroke(2f));
        g.drawRoundRect(r.x, r.y, r.width, r.height, 20, 20);
        g.setStroke(new BasicStroke(1f));
        g.setFont(new Font("SansSerif", Font.BOLD, 20));
        centerText(g, text, r.getCenterX(), r.getCenterY() + 7);
    }

    static void fillCircle(Graphics2D g, double x, double y, double d) {
        g.fill(new Ellipse2D.Double(x - d / 2, y - d / 2, d, d));
    }

    static void centerText(Graphics2D g, String s, double x, double y) {
        FontMetrics fm = g.getFontMetrics();
        g.drawString(s, (float) (x - fm.stringWidth(s) / 2.0), (float) y);
    }

    static Shape star(double cx, double cy, double ro, double ri, double rot) {
        Path2D p = new Path2D.Double();
        for (int i = 0; i < 10; i++) {
            double r = i % 2 == 0 ? ro : ri, a = rot + i * Math.PI / 5 - Math.PI / 2;
            double x = cx + Math.cos(a) * r, y = cy + Math.sin(a) * r;
            if (i == 0) p.moveTo(x, y); else p.lineTo(x, y);
        }
        p.closePath();
        return p;
    }

    // =====================================================================
    //  SONIDO: música y efectos sintetizados por código (sin archivos ni derechos de autor)
    // =====================================================================
    static class Audio {
        static final int SR = 44100;
        static final javax.sound.sampled.AudioFormat FORMAT = new javax.sound.sampled.AudioFormat(SR, 16, 1, true, false);
        static volatile boolean ok, ready;
        static float musicVol = 0.6f, sfxVol = 0.8f;
        static boolean musicOn = true, sfxOn = true;
        static javax.sound.sampled.Clip music;
        static final Map<String, javax.sound.sampled.Clip[]> sfx = new HashMap<>();
        static final Map<String, Integer> next = new HashMap<>();
        static final String[] SFX_NAMES = {"star", "death", "timeout", "click", "coin", "fanfare"};

        static void load(Preferences p) {
            musicVol = p.getFloat("musicVol", 0.6f); sfxVol = p.getFloat("sfxVol", 0.8f);
            musicOn = p.getBoolean("musicOn", true); sfxOn = p.getBoolean("sfxOn", true);
        }
        static void save(Preferences p) {
            p.putFloat("musicVol", musicVol); p.putFloat("sfxVol", sfxVol);
            p.putBoolean("musicOn", musicOn); p.putBoolean("sfxOn", sfxOn);
        }

        static void init() {
            Thread th = new Thread(() -> {
                try {
                    for (String n : SFX_NAMES) {
                        byte[] data = toBytes(render(n));
                        javax.sound.sampled.Clip[] pool = new javax.sound.sampled.Clip[3];
                        for (int i = 0; i < pool.length; i++) {
                            pool[i] = javax.sound.sampled.AudioSystem.getClip();
                            pool[i].open(FORMAT, data, 0, data.length);
                        }
                        sfx.put(n, pool);
                    }
                    byte[] m = toBytes(render("music"));
                    music = javax.sound.sampled.AudioSystem.getClip();
                    music.open(FORMAT, m, 0, m.length);
                    ok = true;
                    applyMusic();
                } catch (Exception | LinkageError e) {
                    ok = false;   // sin tarjeta de sonido: el juego sigue funcionando en silencio
                }
                ready = true;
            }, "eco-audio");
            th.setDaemon(true);
            th.start();
        }

        static void setGain(javax.sound.sampled.Clip c, float vol) {
            try {
                javax.sound.sampled.FloatControl fc = (javax.sound.sampled.FloatControl) c.getControl(javax.sound.sampled.FloatControl.Type.MASTER_GAIN);
                float db = vol <= 0.001f ? fc.getMinimum() : (float) (20 * Math.log10(vol));
                fc.setValue(Math.max(fc.getMinimum(), Math.min(fc.getMaximum(), db)));
            } catch (Exception ignored) { }
        }

        static void applyMusic() {
            if (!ok || music == null) return;
            if (musicOn && musicVol > 0.001f) {
                setGain(music, musicVol);
                if (!music.isRunning()) music.loop(javax.sound.sampled.Clip.LOOP_CONTINUOUSLY);
            } else if (music.isRunning()) music.stop();
        }

        static void play(String name) {
            if (!ok || !sfxOn || sfxVol <= 0.001f) return;
            javax.sound.sampled.Clip[] pool = sfx.get(name);
            if (pool == null) return;
            int i = next.getOrDefault(name, 0);
            next.put(name, (i + 1) % pool.length);
            javax.sound.sampled.Clip c = pool[i];
            c.stop();
            c.setFramePosition(0);
            setGain(c, sfxVol);
            c.start();
        }

        // ---------- Síntesis ----------
        static double mtof(double m) { return 440 * Math.pow(2, (m - 69) / 12.0); }

        /** wave: 0 seno, 1 cuadrada, 2 triangular, 3 sierra, 4 pulso 25% */
        static double osc(int wave, double ph) {
            double x = ph - Math.floor(ph);
            return switch (wave) {
                case 1 -> x < 0.5 ? 1 : -1;
                case 2 -> 4 * Math.abs(x - 0.5) - 1;
                case 3 -> 2 * x - 1;
                case 4 -> x < 0.25 ? 1 : -1;
                default -> Math.sin(2 * Math.PI * x);
            };
        }

        /** Nota con ataque y caída exponencial. Si wrap, lo que sobra al final vuelve al principio (bucle perfecto). */
        static void tone(float[] b, double start, double dur, double f0, double f1, double amp, int wave,
                         double attack, double decay, boolean wrap, double vibrato) {
            int s0 = (int) (start * SR), n = (int) (dur * SR), rel = Math.min(n / 4, SR / 100);
            double ph = 0;
            for (int i = 0; i < n; i++) {
                double t = i / (double) SR;
                double f = f0 + (f1 - f0) * (i / (double) n);
                if (vibrato > 0) f *= 1 + vibrato * Math.sin(2 * Math.PI * 5.5 * t);
                ph += f / SR;
                double env = Math.min(1, t / attack) * Math.exp(-t / decay);
                if (i > n - rel) env *= (n - i) / (double) rel;
                int k = s0 + i;
                if (wrap) k %= b.length; else if (k >= b.length) break;
                b[k] += (float) (amp * env * osc(wave, ph));
            }
        }

        static void noise(float[] b, double start, double dur, double amp, double decay, boolean bright, boolean wrap, Random rnd) {
            int s0 = (int) (start * SR), n = (int) (dur * SR);
            double prev = 0;
            for (int i = 0; i < n; i++) {
                double t = i / (double) SR, x = rnd.nextDouble() * 2 - 1;
                double y = bright ? x - prev : (prev = prev * 0.7 + x * 0.3);
                if (bright) prev = x;
                int k = s0 + i;
                if (wrap) k %= b.length; else if (k >= b.length) break;
                b[k] += (float) (amp * Math.exp(-t / decay) * y);
            }
        }

        static void kick(float[] b, double start, double amp) {
            int s0 = (int) (start * SR), n = (int) (0.22 * SR);
            double ph = 0;
            for (int i = 0; i < n; i++) {
                double t = i / (double) SR, f = 45 + 110 * Math.exp(-t * 35);
                ph += f / SR;
                b[(s0 + i) % b.length] += (float) (amp * Math.exp(-t * 14) * Math.sin(2 * Math.PI * ph));
            }
        }

        static float[] render(String name) {
            Random rnd = new Random(7);
            switch (name) {
                case "star" -> {   // "¡ding!" brillante que sube
                    float[] b = new float[(int) (0.45 * SR)];
                    tone(b, 0.00, 0.12, mtof(88), mtof(88), 0.35, 4, 0.002, 0.05, false, 0);
                    tone(b, 0.06, 0.35, mtof(95), mtof(95), 0.35, 1, 0.002, 0.09, false, 0);
                    tone(b, 0.06, 0.35, mtof(107), mtof(107), 0.18, 0, 0.002, 0.12, false, 0);
                    return finish(b, 0.9);
                }
                case "coin" -> {
                    float[] b = new float[(int) (0.35 * SR)];
                    tone(b, 0.00, 0.08, mtof(83), mtof(83), 0.3, 4, 0.002, 0.05, false, 0);
                    tone(b, 0.07, 0.28, mtof(88), mtof(88), 0.3, 4, 0.002, 0.1, false, 0);
                    return finish(b, 0.6);
                }
                case "death" -> {  // te atrapa tu eco: caída grave y distorsionada
                    float[] b = new float[(int) (0.8 * SR)];
                    tone(b, 0.0, 0.7, 520, 55, 0.4, 1, 0.003, 0.35, false, 0.03);
                    tone(b, 0.0, 0.7, 523, 57, 0.3, 3, 0.003, 0.35, false, 0.02);
                    noise(b, 0.0, 0.35, 0.35, 0.08, false, false, rnd);
                    kick(b, 0.0, 0.8);
                    return finish(b, 0.95);
                }
                case "timeout" -> { // dos zumbidos graves
                    float[] b = new float[(int) (0.6 * SR)];
                    tone(b, 0.00, 0.2, 196, 196, 0.35, 1, 0.003, 0.15, false, 0);
                    tone(b, 0.22, 0.35, 147, 140, 0.35, 1, 0.003, 0.2, false, 0);
                    return finish(b, 0.5);
                }
                case "click" -> {
                    float[] b = new float[(int) (0.05 * SR)];
                    tone(b, 0, 0.04, 1400, 900, 0.35, 0, 0.001, 0.012, false, 0);
                    return finish(b, 0.6);
                }
                case "fanfare" -> { // nueva arena
                    float[] b = new float[(int) (1.4 * SR)];
                    int[] notes = {72, 76, 79, 84};
                    for (int i = 0; i < notes.length; i++)
                        tone(b, i * 0.1, 0.25, mtof(notes[i]), mtof(notes[i]), 0.25, 4, 0.003, 0.12, false, 0);
                    for (int m : new int[]{72, 76, 79, 84}) tone(b, 0.42, 0.95, mtof(m), mtof(m), 0.16, 1, 0.01, 0.45, false, 0.006);
                    noise(b, 0.42, 0.6, 0.08, 0.2, true, false, rnd);
                    return finish(b, 0.9);
                }
                default -> { return music(rnd); }
            }
        }

        /** Canción en bucle (16 compases): bajo, acordes arpegiados, pad, batería y melodía. */
        static float[] music(Random rnd) {
            double bpm = 112, beat = 60 / bpm, bar = beat * 4;
            int bars = 16;
            float[] b = new float[(int) (bars * bar * SR)];
            float[] pad = new float[b.length];
            int[][] chords = {{57, 60, 64}, {53, 57, 60}, {60, 64, 67}, {55, 59, 62}};   // Am F C G
            int[] roots = {45, 41, 48, 43};
            int[][] lead = {
                {76, 0, 74, 72, 69, 0, 72, 74}, {72, 0, 69, 0, 65, 67, 69, 0},
                {67, 0, 72, 0, 76, 74, 72, 0}, {74, 0, 71, 0, 67, 0, 0, 0},
                {76, 79, 76, 74, 72, 0, 69, 72}, {74, 0, 72, 69, 0, 65, 69, 0},
                {72, 0, 76, 0, 79, 0, 76, 74}, {74, 0, 0, 71, 74, 0, 0, 0}};
            for (int bi = 0; bi < bars; bi++) {
                double t0 = bi * bar;
                int c = bi % 4;
                // Bajo: corcheas con salto de octava
                for (int e = 0; e < 8; e++) {
                    int n = roots[c] + (e % 4 == 2 ? 12 : 0);
                    tone(b, t0 + e * beat / 2, beat / 2 * 0.95, mtof(n), mtof(n), 0.32, 2, 0.004, 0.18, true, 0);
                }
                // Arpegio en semicorcheas (entra en el compás 3)
                if (bi >= 2) for (int s = 0; s < 16; s++) {
                    int n = chords[c][s % 3] + 12 + (s % 6 >= 3 ? 12 : 0);
                    tone(b, t0 + s * beat / 4, beat / 4, mtof(n), mtof(n), 0.07, 4, 0.002, 0.06, true, 0);
                }
                // Pad suave
                for (int n : chords[c]) {
                    tone(pad, t0, bar, mtof(n), mtof(n), 0.06, 3, 0.25, 3.0, true, 0.003);
                    tone(pad, t0, bar, mtof(n) * 1.004, mtof(n) * 1.004, 0.06, 3, 0.25, 3.0, true, 0.003);
                }
                // Batería (entra en el compás 5)
                if (bi >= 4) {
                    for (int k = 0; k < 4; k++) {
                        if (k % 2 == 0) kick(b, t0 + k * beat, 0.55);
                        else { noise(b, t0 + k * beat, 0.18, 0.22, 0.05, false, true, rnd);
                               tone(b, t0 + k * beat, 0.1, 190, 160, 0.15, 2, 0.001, 0.04, true, 0); }
                    }
                    for (int e = 0; e < 8; e++) noise(b, t0 + e * beat / 2, 0.05, e % 2 == 1 ? 0.09 : 0.05, 0.012, true, true, rnd);
                }
                // Melodía en la segunda mitad
                if (bi >= 8) {
                    int[] mel = lead[bi - 8];
                    for (int e = 0; e < 8; e++) {
                        if (mel[e] == 0) continue;
                        int len = 1;
                        while (e + len < 8 && mel[e + len] == 0 && len < 2) len++;
                        double d = len * beat / 2;
                        tone(b, t0 + e * beat / 2, d, mtof(mel[e]), mtof(mel[e]), 0.13, 2, 0.01, 0.6, true, 0.004);
                        tone(b, t0 + e * beat / 2, d, mtof(mel[e]), mtof(mel[e]), 0.05, 4, 0.01, 0.3, true, 0.004);
                    }
                }
            }
            // Filtro paso bajo para el pad y mezcla
            double y = 0;
            for (int i = 0; i < pad.length * 2; i++) { int k = i % pad.length; y += (pad[k] - y) * 0.08; if (i >= pad.length) b[k] += (float) y; }
            return finish(b, 0.8);
        }

        /** Normaliza y suaviza los picos. */
        static float[] finish(float[] b, double peak) {
            double max = 1e-9;
            for (float v : b) max = Math.max(max, Math.abs(v));
            for (int i = 0; i < b.length; i++) b[i] = (float) (Math.tanh(b[i] / max * 1.2) / Math.tanh(1.2) * peak);
            return b;
        }

        static byte[] toBytes(float[] b) {
            byte[] out = new byte[b.length * 2];
            for (int i = 0; i < b.length; i++) {
                int v = (int) Math.round(Math.max(-1, Math.min(1, b[i])) * 32767);
                out[2 * i] = (byte) v; out[2 * i + 1] = (byte) (v >> 8);
            }
            return out;
        }
    }

    // =====================================================================
    //  EN LÍNEA: cuenta anónima + nickname + clasificación mundial (Supabase)
    //  Todo se hace en un hilo aparte para que el juego nunca se congele.
    // =====================================================================
    static class Online {
        static final java.net.http.HttpClient HTTP = java.net.http.HttpClient.newBuilder()
                .connectTimeout(java.time.Duration.ofSeconds(8)).build();
        static final java.util.concurrent.ExecutorService NET = java.util.concurrent.Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "eco-red"); t.setDaemon(true); return t;
        });
        static volatile boolean busy, freshAccount;
        static volatile String status = "Sin conectar";
        static volatile List<Object[]> board = new ArrayList<>();   // {nickname, estrellas}
        static volatile int myRank = -1;
        static String accessToken; static long tokenExpires;

        static boolean configured() { return !SUPABASE_URL.isBlank() && !SUPABASE_KEY.isBlank(); }

        static void run(Runnable job) {
            NET.submit(() -> {
                busy = true;
                try { job.run(); } catch (Exception e) { status = "Sin conexión"; } finally { busy = false; }
            });
        }

        /** Petición HTTP. Devuelve {código, cuerpo}; código 0 si no hay conexión. */
        static Object[] call(String method, String path, String body, String token) {
            try {
                java.net.http.HttpRequest.Builder b = java.net.http.HttpRequest.newBuilder(java.net.URI.create(SUPABASE_URL + path))
                        .timeout(java.time.Duration.ofSeconds(10))
                        .header("apikey", SUPABASE_KEY)
                        .header("Content-Type", "application/json");
                if (token != null) b.header("Authorization", "Bearer " + token);
                b.method(method, body == null ? java.net.http.HttpRequest.BodyPublishers.noBody()
                        : java.net.http.HttpRequest.BodyPublishers.ofString(body));
                java.net.http.HttpResponse<String> r = HTTP.send(b.build(), java.net.http.HttpResponse.BodyHandlers.ofString());
                return new Object[]{r.statusCode(), r.body()};
            } catch (Exception e) {
                return new Object[]{0, ""};
            }
        }

        /** Se asegura de tener sesión: renueva la guardada o crea una cuenta anónima nueva. */
        static boolean ensureSession(Preferences p) {
            if (accessToken != null && System.currentTimeMillis() < tokenExpires - 60_000) return true;
            String refresh = p.get("sbRefresh", "");
            Object[] r = null;
            if (!refresh.isEmpty()) {
                r = call("POST", "/auth/v1/token?grant_type=refresh_token", "{\"refresh_token\":\"" + Json.esc(refresh) + "\"}", null);
                if ((int) r[0] == 0) { status = "Sin conexión"; return false; }
            }
            if (r == null || (int) r[0] != 200) {
                r = call("POST", "/auth/v1/signup", "{\"data\":{}}", null);   // cuenta anónima nueva
                if ((int) r[0] != 200) { status = (int) r[0] == 0 ? "Sin conexión" : "Error del servidor"; return false; }
                freshAccount = true;   // cuenta nueva: hay que registrar el nickname
            }
            Object o = Json.parse((String) r[1]);
            if (!(o instanceof Map<?, ?> m) || m.get("access_token") == null) { status = "Error del servidor"; return false; }
            accessToken = (String) m.get("access_token");
            Object exp = m.get("expires_in");
            tokenExpires = System.currentTimeMillis() + (long) ((exp instanceof Number n ? n.doubleValue() : 3600) * 1000);
            p.put("sbRefresh", String.valueOf(m.get("refresh_token")));
            if (m.get("user") instanceof Map<?, ?> u) p.put("sbUser", String.valueOf(u.get("id")));
            status = "En línea";
            return true;
        }

        /** "ok", "taken" (nickname ocupado) u "offline". */
        static String registerNickname(Preferences p, String nick) {
            if (!ensureSession(p)) return "offline";
            String uid = p.get("sbUser", "");
            String body = "{\"id\":\"" + Json.esc(uid) + "\",\"nickname\":\"" + Json.esc(nick) + "\"}";
            Object[] r = call("POST", "/rest/v1/profiles", body, accessToken);
            int code = (int) r[0];
            if (code == 201 || code == 200 || code == 204) return "ok";
            String txt = String.valueOf(r[1]);
            if (code == 409 && txt.contains("nickname")) return "taken";
            if (code == 409) {   // ya tenía perfil: le cambiamos el nickname
                r = call("PATCH", "/rest/v1/profiles?id=eq." + uid, "{\"nickname\":\"" + Json.esc(nick) + "\"}", accessToken);
                code = (int) r[0];
                if (code == 200 || code == 204) return "ok";
                if (code == 409) return "taken";
            }
            if (code == 0) status = "Sin conexión";
            return code == 0 ? "offline" : "offline";
        }

        static boolean submitScore(Preferences p, int score) {
            if (!ensureSession(p)) return false;
            Object[] r = call("POST", "/rest/v1/rpc/submit_score", "{\"p_score\":" + score + "}", accessToken);
            return (int) r[0] == 200 || (int) r[0] == 204;
        }

        static void refreshBoard(Preferences p) {
            Object[] r = call("GET", "/rest/v1/leaderboard?select=nickname,best&order=best.desc,updated_at.asc&limit=" + RANK_SIZE,
                    null, accessToken);
            if ((int) r[0] != 200) { if ((int) r[0] == 0) status = "Sin conexión"; return; }
            List<Object[]> out = new ArrayList<>();
            if (Json.parse((String) r[1]) instanceof List<?> l)
                for (Object o : l) if (o instanceof Map<?, ?> m)
                    out.add(new Object[]{String.valueOf(m.get("nickname")), ((Number) m.get("best")).intValue()});
            board = out;
            status = "En línea";
            if (ensureSession(p)) {
                Object[] k = call("POST", "/rest/v1/rpc/my_rank", "{}", accessToken);
                if ((int) k[0] == 200) {
                    Object v = Json.parse((String) k[1]);
                    myRank = v instanceof Number n ? n.intValue() : -1;
                }
            }
        }
    }

    /** Comprobación de códigos de licencia de Gumroad (no necesita claves secretas). */
    static class Pay {
        /** "ok", "invalid", "refunded", "toomany" u "offline". */
        static String verify(String productId, String key) {
            try {
                String body = "product_id=" + java.net.URLEncoder.encode(productId, java.nio.charset.StandardCharsets.UTF_8)
                        + "&license_key=" + java.net.URLEncoder.encode(key, java.nio.charset.StandardCharsets.UTF_8)
                        + "&increment_uses_count=true";
                java.net.http.HttpRequest req = java.net.http.HttpRequest.newBuilder(java.net.URI.create(GUMROAD_API + "/v2/licenses/verify"))
                        .timeout(java.time.Duration.ofSeconds(10))
                        .header("Content-Type", "application/x-www-form-urlencoded")
                        .POST(java.net.http.HttpRequest.BodyPublishers.ofString(body)).build();
                java.net.http.HttpResponse<String> r = Online.HTTP.send(req, java.net.http.HttpResponse.BodyHandlers.ofString());
                Object o = Json.parse(r.body());
                if (!(o instanceof Map<?, ?> m)) return r.statusCode() >= 500 ? "offline" : "invalid";
                if (!Boolean.TRUE.equals(m.get("success"))) return "invalid";
                if (m.get("purchase") instanceof Map<?, ?> pu) {
                    if (Boolean.TRUE.equals(pu.get("refunded")) || Boolean.TRUE.equals(pu.get("chargebacked"))
                            || Boolean.TRUE.equals(pu.get("disputed"))) return "refunded";
                }
                if (m.get("uses") instanceof Number n && n.intValue() > MAX_DISPOSITIVOS) return "toomany";
                return "ok";
            } catch (Exception e) {
                return "offline";
            }
        }
    }

    /** Lector de JSON mínimo (para no depender de librerías externas). */
    static class Json {
        final String s; int i;
        Json(String s) { this.s = s; }
        static Object parse(String s) { try { Json j = new Json(s); j.ws(); return j.val(); } catch (Exception e) { return null; } }
        static String esc(String v) { return v.replace("\\", "\\\\").replace("\"", "\\\""); }
        void ws() { while (i < s.length() && Character.isWhitespace(s.charAt(i))) i++; }
        Object val() {
            ws();
            char c = s.charAt(i);
            if (c == '{') {
                Map<String, Object> m = new LinkedHashMap<>(); i++; ws();
                if (s.charAt(i) == '}') { i++; return m; }
                while (true) { ws(); String k = (String) val(); ws(); i++; m.put(k, val()); ws(); if (s.charAt(i++) == '}') return m; }
            }
            if (c == '[') {
                List<Object> l = new ArrayList<>(); i++; ws();
                if (s.charAt(i) == ']') { i++; return l; }
                while (true) { l.add(val()); ws(); if (s.charAt(i++) == ']') return l; }
            }
            if (c == '"') {
                StringBuilder sb = new StringBuilder(); i++;
                while (s.charAt(i) != '"') {
                    char ch = s.charAt(i++);
                    if (ch == '\\') {
                        char e = s.charAt(i++);
                        switch (e) {
                            case 'n' -> sb.append('\n'); case 't' -> sb.append('\t'); case 'r' -> sb.append('\r');
                            case 'b' -> sb.append('\b'); case 'f' -> sb.append('\f');
                            case 'u' -> { sb.append((char) Integer.parseInt(s.substring(i, i + 4), 16)); i += 4; }
                            default -> sb.append(e);
                        }
                    } else sb.append(ch);
                }
                i++;
                return sb.toString();
            }
            if (s.startsWith("true", i)) { i += 4; return true; }
            if (s.startsWith("false", i)) { i += 5; return false; }
            if (s.startsWith("null", i)) { i += 4; return null; }
            int st = i;
            while (i < s.length() && "+-0123456789.eE".indexOf(s.charAt(i)) >= 0) i++;
            return Double.parseDouble(s.substring(st, i));
        }
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            JFrame f = new JFrame("ECO");
            frame = f;
            List<Image> icons = new ArrayList<>();
            for (int sz : new int[]{16, 24, 32, 48, 64, 128, 256}) icons.add(logoIcon(sz));
            f.setIconImages(icons);
            f.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
            f.getContentPane().setBackground(Color.BLACK);
            Eco game = new Eco();
            f.add(game);
            game.applyWindowMode();
        });
    }
}
