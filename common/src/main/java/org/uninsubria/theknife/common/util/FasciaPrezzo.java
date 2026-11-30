package org.uninsubria.theknife.common.util;

import java.util.Currency;
import java.util.Locale;
import java.util.Map;

/**
 * Utility per normalizzare e confrontare fasce di prezzo simboliche
 * e per associare a ciascuna fascia un intervallo di prezzo reale
 * coerente con la valuta del Paese.
 */
public final class FasciaPrezzo {
    public static final String QUALSIASI = "*";

    private FasciaPrezzo() {
    }

    // ──────────────────────────────────────────────
    //  Normalizzazione e livello
    // ──────────────────────────────────────────────

    public static String normalizza(String fascia) {
        if (fascia == null || fascia.isBlank()) {
            return null;
        }
        String valore = fascia.trim();
        if (QUALSIASI.equals(valore)) {
            return QUALSIASI;
        }
        int simbolo = -1;
        int quantita = 0;
        for (int codePoint : valore.codePoints().toArray()) {
            if (Character.getType(codePoint) != Character.CURRENCY_SYMBOL
                    || (simbolo != -1 && simbolo != codePoint)) {
                return null;
            }
            simbolo = codePoint;
            quantita++;
        }
        return quantita >= 1 && quantita <= 4 ? valore : null;
    }

    public static int livello(String fascia) {
        String normalizzata = normalizza(fascia);
        return normalizzata == null || QUALSIASI.equals(normalizzata)
                ? 0 : normalizzata.codePointCount(0, normalizzata.length());
    }

    public static String simboli(String simbolo, int livello) {
        if (simbolo == null || simbolo.codePointCount(0, simbolo.length()) != 1
                || Character.getType(simbolo.codePointAt(0)) != Character.CURRENCY_SYMBOL
                || livello < 1 || livello > 4) {
            throw new IllegalArgumentException("Simbolo o livello di prezzo non valido.");
        }
        return simbolo.repeat(livello);
    }

    /**
     * Formatta il livello usando il simbolo locale o, quando questo è composto,
     * il codice/simbolo completo della valuta seguito dal livello.
     */
    public static String etichettaFascia(String simbolo, int livello) {
        if (simbolo == null || simbolo.isBlank() || livello < 1 || livello > 4) {
            throw new IllegalArgumentException("Simbolo o livello di prezzo non valido.");
        }
        String valore = simbolo.strip();
        return valore.codePointCount(0, valore.length()) == 1
                && Character.getType(valore.codePointAt(0)) == Character.CURRENCY_SYMBOL
                ? simboli(valore, livello)
                : valore + " × " + livello;
    }

    public static String simboloValuta(String countryCode) {
        if (countryCode == null || !countryCode.matches("(?i)[a-z]{2}")) {
            return "€";
        }
        try {
            Locale localita = new Locale.Builder()
                    .setRegion(countryCode.toUpperCase(Locale.ROOT))
                    .build();
            Currency valuta = Currency.getInstance(localita);
            String simbolo = valuta.getSymbol(localita);
            String simboloLocale = simbolo.codePoints()
                    .filter(codePoint -> Character.getType(codePoint) != Character.FORMAT)
                    .collect(StringBuilder::new, StringBuilder::appendCodePoint, StringBuilder::append)
                    .toString()
                    .strip();
            return simboloLocale.isEmpty() || "¤".equals(simboloLocale)
                    ? valuta.getCurrencyCode() : simboloLocale;
        } catch (IllegalArgumentException e) {
            return "¤";
        }
    }

    // ──────────────────────────────────────────────
    //  Confini di prezzo per valuta
    // ──────────────────────────────────────────────

    /**
     * Limiti superiori (esclusi) di ciascuna fascia per una valuta.
     * Ad esempio per l'Euro: fascia1Max=15, fascia2Max=35, fascia3Max=70, fascia4Max=120.
     */
    public record ConfiniPrezzo(double fascia1Max, double fascia2Max,
                                 double fascia3Max, double fascia4Max) {

        public double minimo() { return 0; }
        public double massimo() { return fascia4Max; }

        /**
         * Restituisce l'intervallo [min, max) della fascia indicata.
         */
        public double[] intervallo(int livello) {
            return switch (livello) {
                case 1 -> new double[]{0, fascia1Max};
                case 2 -> new double[]{fascia1Max, fascia2Max};
                case 3 -> new double[]{fascia2Max, fascia3Max};
                case 4 -> new double[]{fascia3Max, fascia4Max};
                default -> throw new IllegalArgumentException("Livello non valido: " + livello);
            };
        }

        /**
         * Restituisce il livello (1-4) a cui appartiene un prezzo.
         */
        public int livelloDaPrezzo(double prezzo) {
            if (prezzo < fascia1Max) return 1;
            if (prezzo < fascia2Max) return 2;
            if (prezzo < fascia3Max) return 3;
            return 4;
        }
    }

    /**
     * Soglie di prezzo per valuta, coerenti con la guida alle fasce.
     * I valori sono i limiti superiori (esclusi) di fascia 1, 2, 3 e il
     * massimo della fascia 4.
     */
    private static final Map<String, ConfiniPrezzo> CONFINI_PER_SIMBOLO = Map.ofEntries(
            Map.entry("€",   new ConfiniPrezzo(15, 35, 70, 120)),
            Map.entry("$",   new ConfiniPrezzo(15, 35, 75, 120)),
            Map.entry("£",   new ConfiniPrezzo(12, 30, 65, 100)),
            Map.entry("¥",   new ConfiniPrezzo(1000, 3000, 8000, 20000)),
            Map.entry("₩",   new ConfiniPrezzo(10000, 30000, 70000, 120000)),
            Map.entry("฿",   new ConfiniPrezzo(150, 500, 1500, 3500)),
            Map.entry("₫",   new ConfiniPrezzo(70000, 250000, 700000, 1800000)),
            Map.entry("₺",   new ConfiniPrezzo(250, 750, 1800, 3500)),
            Map.entry("CHF", new ConfiniPrezzo(20, 45, 90, 160)),
            Map.entry("kr",  new ConfiniPrezzo(100, 250, 500, 900)),
            Map.entry("zł",  new ConfiniPrezzo(25, 55, 120, 220)),
            Map.entry("R$",  new ConfiniPrezzo(30, 70, 150, 300)),
            Map.entry("₽",   new ConfiniPrezzo(500, 1200, 3000, 6000))
    );

    /**
     * Restituisce i confini di prezzo per una valuta; se non disponibili
     * usa quelli dell'Euro come default.
     */
    public static ConfiniPrezzo confiniPerSimbolo(String simboloValuta) {
        ConfiniPrezzo confini = CONFINI_PER_SIMBOLO.get(simboloValuta);
        return confini != null ? confini : CONFINI_PER_SIMBOLO.get("€");
    }

    // ──────────────────────────────────────────────
    //  Formattazione per la UI
    // ──────────────────────────────────────────────

    /**
     * Restituisce una descrizione leggibile del prezzo medio a partire
     * dalla fascia simbolica e dal codice nazione. Ad esempio per un
     * ristorante €€ in Italia restituisce "€€  ·  15 – 35 €".
     */
    public static String formattaPrezzo(String fasciaPrezzo, String countryCode) {
        if (fasciaPrezzo == null || fasciaPrezzo.isBlank()) {
            return "Prezzo n.d.";
        }
        int livello = livello(fasciaPrezzo);
        if (livello == 0) {
            return "Prezzo n.d.";
        }
        String simbolo = simboloValuta(countryCode);
        ConfiniPrezzo confini = confiniPerSimbolo(simbolo);
        double[] intervallo = confini.intervallo(livello);
        String intervalloStr = formatoIntervallo(intervallo[0], intervallo[1], simbolo);
        return fasciaPrezzo + "  ·  " + intervalloStr;
    }

    /**
     * Restituisce l'intervallo formattato senza il prefisso simbolico.
     * Ad esempio "15 – 35 €".
     */
    public static String formattaIntervallo(double min, double max, String simboloValuta) {
        return formatoIntervallo(min, max, simboloValuta);
    }

    private static String formatoIntervallo(double min, double max, String simbolo) {
        return formatNum(min) + " – " + formatNum(max) + " " + simbolo;
    }

    private static String formatNum(double valore) {
        if (valore == (long) valore) {
            return String.format("%,d", (long) valore);
        }
        return String.format("%,.0f", valore);
    }
}
