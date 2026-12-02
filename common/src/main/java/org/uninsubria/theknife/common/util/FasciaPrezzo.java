package org.uninsubria.theknife.common.util;

import java.util.Currency;
import java.util.HashMap;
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

    /**
     * Genera la fascia: {@code simboli("€", 2) → "€€"}.
     * Se il simbolo non è un singolo carattere di valuta (es. un codice ISO
     * come "NGN") restituisce il simbolo con il livello in apice fittizio,
     * ad esempio "NGN×2".  Non lancia mai eccezioni: in caso di parametri
     * nulli o livello fuori range restituisce il fallback generico.
     */
    public static String simboli(String simbolo, int livello) {
        if (simbolo == null || livello < 1 || livello > 4) {
            return FALLBACK_SIMBOLO.repeat(Math.clamp(livello, 1, 4));
        }
        // Simbolo singolo di valuta (€, $, £…) — ripetizione classica
        if (simbolo.codePointCount(0, simbolo.length()) == 1
                && Character.getType(simbolo.codePointAt(0)) == Character.CURRENCY_SYMBOL) {
            return simbolo.repeat(livello);
        }
        // Codice ISO o altra stringa — suffisso numerico
        return simbolo + "×" + livello;
    }

    /**
     * Simbolo di valuta neutro usato come placebolder quando non è
     * possibile determinare la valuta effettiva del Paese.
     * Pubblico perché usato anche dai controller per il fallback.
     */
    public static final String FALLBACK_SIMBOLO = "¤";
    /**
     * Simbolo di fascia di fallback, usato localmente solo per la
     * formattazione dell'intervallo quando la valuta non è riconosciuta.
     */
    private static final String FALLBACK_FASCIA = "~";

    /**
     * Restituisce un singolo simbolo di valuta adatto a comporre le fasce
     * (ad esempio per {@link #simboli}). Per nazioni che condividono lo
     * stesso simbolo (Giappone e Cina → ¥) restituisce sempre quel simbolo.
     * Usa il codice ISO della valuta come fallback (es. "NGN" per Nigeria),
     * così da non mostrare mai la valuta sbagliata.
     */
    public static String simboloFasce(String countryCode) {
        if (countryCode == null || !countryCode.matches("(?i)[a-z]{2}")) {
            return FALLBACK_SIMBOLO;
        }
        try {
            Currency valuta = Currency.getInstance(
                    new Locale("", countryCode.toUpperCase(Locale.ROOT)));
            String codice = valuta.getCurrencyCode();
            return switch (codice) {
                case "EUR" -> "€";
                case "USD", "AUD", "CAD", "SGD", "HKD", "NZD", "TWD" -> "$";
                case "GBP" -> "£";
                case "JPY", "CNY" -> "¥";
                case "KRW" -> "₩";
                case "THB" -> "฿";
                case "VND" -> "₫";
                case "TRY" -> "₺";
                case "INR" -> "₹";
                case "RUB" -> "₽";
                case "BRL" -> "R$";
                case "CHF" -> "CHF";
                case "SEK", "NOK", "DKK", "ISK" -> "kr";
                case "PLN" -> "zł";
                case "CZK" -> "Kč";
                case "HUF" -> "Ft";
                case "MXN" -> "MX$";
                case "ZAR" -> "R";
                case "PHP" -> "₱";
                // Valuta sconosciuta: usa il codice ISO (es. "NGN", "EGP", "MAD")
                default -> codice;
            };
        } catch (IllegalArgumentException e) {
            return FALLBACK_SIMBOLO;
        }
    }

    /**
     * Varianti di nome non prodotte da {@link Locale} ma frequenti nei dati
     * esterni (Nominatim, dataset Michelin).
     */
    private static final Map<String, String> ALIAS_NAZIONE = Map.of(
            "stati uniti d'america", "US",
            "usa", "US",
            "gran bretagna", "GB",
            "repubblica ceca", "CZ",
            "emirati arabi", "AE",
            "corea", "KR",
            "russia", "RU",
            "vietnam", "VN");

    /**
     * Mappa dei nomi di nazione (in italiano e in inglese) verso il codice
     * ISO 3166-1 alpha-2, costruita una sola volta a partire da {@link Locale}.
     * Serve per ricavare il codice quando è disponibile solo il nome della
     * nazione (es. dai ristoranti già memorizzati senza codice).
     */
    private static final Map<String, String> CODICI_PER_NOME = costruisciMappaCodiciNazione();

    private static Map<String, String> costruisciMappaCodiciNazione() {
        Map<String, String> mappa = new HashMap<>();
        ALIAS_NAZIONE.forEach((nome, codice) ->
                mappa.put(nome, codice.toLowerCase(Locale.ROOT)));
        for (String codice : Locale.getISOCountries()) {
            Locale nazione = Locale.of("", codice);
            for (Locale lingua : new Locale[]{Locale.ITALY, Locale.ENGLISH}) {
                String nome = nazione.getDisplayCountry(lingua);
                if (nome != null && !nome.isBlank()) {
                    mappa.putIfAbsent(nome.trim().toLowerCase(Locale.ROOT), codice);
                }
            }
        }
        return Map.copyOf(mappa);
    }

    /**
     * Ricava il codice ISO 3166-1 alpha-2 della nazione a partire dal suo nome
     * (in italiano o in inglese). Restituisce {@code null} se non riconosciuto.
     *
     * @param nomeNazione nome della nazione (es. "Italia", "Italy")
     * @return codice nazione in minuscolo, oppure {@code null}
     */
    public static String codiceNazioneDaNome(String nomeNazione) {
        if (nomeNazione == null || nomeNazione.isBlank()) {
            return null;
        }
        String codice = CODICI_PER_NOME.get(nomeNazione.trim().toLowerCase(Locale.ROOT));
        return codice == null ? null : codice.toLowerCase(Locale.ROOT);
    }

    /**
     * Restituisce una chiave univoca di valuta per la nazione, che tiene
     * conto dei Paesi con lo stesso simbolo ma soglie diverse (Giappone:
     * {@code "¥JP"}, Cina: {@code "¥CN"}). Per la formattazione usa questo.
     */
    public static String chiaveValuta(String countryCode) {
        if (countryCode == null || !countryCode.matches("(?i)[a-z]{2}")) {
            return FALLBACK_SIMBOLO;
        }
        try {
            Currency valuta = Currency.getInstance(
                    new Locale("", countryCode.toUpperCase(Locale.ROOT)));
            String codice = valuta.getCurrencyCode();
            return switch (codice) {
                case "EUR" -> "€";
                case "USD", "AUD", "CAD", "SGD", "HKD", "NZD", "TWD" -> "$";
                case "GBP" -> "£";
                case "JPY" -> "¥JP";
                case "CNY" -> "¥CN";
                case "KRW" -> "₩";
                case "THB" -> "฿";
                case "VND" -> "₫";
                case "TRY" -> "₺";
                case "INR" -> "₹";
                case "RUB" -> "₽";
                case "BRL" -> "R$";
                case "CHF" -> "CHF";
                case "SEK", "NOK", "DKK", "ISK" -> "kr";
                case "PLN" -> "zł";
                case "CZK" -> "Kč";
                case "HUF" -> "Ft";
                case "MXN" -> "MX$";
                case "ZAR" -> "R";
                case "PHP" -> "₱";
                default -> codice;
            };
        } catch (IllegalArgumentException e) {
            return FALLBACK_SIMBOLO;
        }
    }

    // ──────────────────────────────────────────────
    //  Confini di prezzo per valuta / nazione
    // ──────────────────────────────────────────────

    /**
     * Limiti superiori (esclusi) di ciascuna fascia per una valuta.
     * Ad esempio per l'Euro: fascia1Max=15, fascia2Max=35, fascia3Max=70, fascia4Max=120.
     */
    public record ConfiniPrezzo(double fascia1Max, double fascia2Max,
                                 double fascia3Max, double fascia4Max) {

        public double minimo() { return 0; }
        public double massimo() { return fascia4Max; }

        /** Restituisce l'intervallo [min, max) della fascia indicata. */
        public double[] intervallo(int livello) {
            return switch (livello) {
                case 1 -> new double[]{0, fascia1Max};
                case 2 -> new double[]{fascia1Max, fascia2Max};
                case 3 -> new double[]{fascia2Max, fascia3Max};
                case 4 -> new double[]{fascia3Max, fascia4Max};
                default -> throw new IllegalArgumentException("Livello non valido: " + livello);
            };
        }

        /** Restituisce il livello (1-4) a cui appartiene un prezzo. */
        public int livelloDaPrezzo(double prezzo) {
            if (prezzo < fascia1Max) return 1;
            if (prezzo < fascia2Max) return 2;
            if (prezzo < fascia3Max) return 3;
            return 4;
        }
    }

    /**
     * Soglie per nazione — prioritarie su quelle per simbolo.
     * Risolve il conflitto tra Giappone e Cina (entrambi ¥ ma fasce diverse).
     */
    private static final Map<String, ConfiniPrezzo> CONFINI_PER_NAZIONE = Map.ofEntries(
            Map.entry("IT", new ConfiniPrezzo(15, 35, 70, 120)),
            Map.entry("FR", new ConfiniPrezzo(18, 40, 80, 150)),
            Map.entry("DE", new ConfiniPrezzo(15, 35, 75, 140)),
            Map.entry("ES", new ConfiniPrezzo(12, 30, 60, 110)),
            Map.entry("JP", new ConfiniPrezzo(1000, 3000, 8000, 20000)),
            Map.entry("CN", new ConfiniPrezzo(50, 150, 400, 800)),
            Map.entry("US", new ConfiniPrezzo(15, 35, 75, 120)),
            Map.entry("GB", new ConfiniPrezzo(12, 30, 65, 100)),
            Map.entry("KR", new ConfiniPrezzo(10000, 30000, 70000, 120000)),
            Map.entry("TH", new ConfiniPrezzo(150, 500, 1500, 3500)),
            Map.entry("VN", new ConfiniPrezzo(70000, 250000, 700000, 1800000)),
            Map.entry("TR", new ConfiniPrezzo(250, 750, 1800, 3500)),
            Map.entry("CH", new ConfiniPrezzo(20, 45, 90, 160)),
            Map.entry("SE", new ConfiniPrezzo(100, 250, 500, 900)),
            Map.entry("PL", new ConfiniPrezzo(25, 55, 120, 220)),
            Map.entry("BR", new ConfiniPrezzo(30, 70, 150, 300)),
            Map.entry("RU", new ConfiniPrezzo(500, 1200, 3000, 6000)),
            Map.entry("IN", new ConfiniPrezzo(300, 800, 2000, 4000)),
            Map.entry("CZ", new ConfiniPrezzo(100, 250, 600, 1200)),
            Map.entry("HU", new ConfiniPrezzo(1500, 4000, 9000, 18000)),
            Map.entry("MX", new ConfiniPrezzo(150, 350, 700, 1500)),
            Map.entry("AR", new ConfiniPrezzo(5000, 12000, 25000, 50000))
    );

    /**
     * Soglie di fallback per simbolo di valuta / codice ISO quando la
     * nazione non ha soglie dedicate.  Il placeholder generico
     * {@code FALLBACK_SIMBOLO} e i codici ISO sconosciuti cadono sull'Euro.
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
            Map.entry("₽",   new ConfiniPrezzo(500, 1200, 3000, 6000)),
            Map.entry("₹",   new ConfiniPrezzo(300, 800, 2000, 4000)),
            Map.entry("Kč",  new ConfiniPrezzo(100, 250, 600, 1200)),
            Map.entry("Ft",  new ConfiniPrezzo(1500, 4000, 9000, 18000))
    );

    /** Restituisce i confini per una nazione (prioritari) o per simbolo (fallback). */
    public static ConfiniPrezzo confiniPerNazione(String countryCode) {
        if (countryCode != null) {
            String codice = countryCode.toUpperCase(Locale.ROOT);
            ConfiniPrezzo cp = CONFINI_PER_NAZIONE.get(codice);
            if (cp != null) return cp;
        }
        String simbolo = countryCode != null ? simboloFasce(countryCode) : FALLBACK_SIMBOLO;
        return confiniPerSimbolo(simbolo);
    }

    /**
     * Restituisce i confini per un simbolo. Se il simbolo non è
     * riconosciuto (es. codice ISO sconosciuto o {@code FALLBACK_SIMBOLO})
     * restituisce un range placeholder visibile e non ingannevole.
     */
    public static ConfiniPrezzo confiniPerSimbolo(String simbolo) {
        if (simbolo == null || FALLBACK_SIMBOLO.equals(simbolo)) {
            return CONFINI_PLACEHOLDER;
        }
        ConfiniPrezzo cp = CONFINI_PER_SIMBOLO.get(simbolo);
        return cp != null ? cp : CONFINI_PLACEHOLDER;
    }

    /**
     * Range placeholder visibile per valute non configurate.
     * Mostra "0 – 999" per non dare l'impressione errata che
     * siano in € o $.
     */
    private static final ConfiniPrezzo CONFINI_PLACEHOLDER =
            new ConfiniPrezzo(10, 50, 200, 999);

    /**
     * Formatta il livello usando il simbolo. Per simboli singoli (€, $, £)
     * restituisce la ripetizione (€€); per codici alfabetici (CHF) restituisce
     * "CHF × 2". Usato dai filtri della lista ristoranti e ricerca avanzata.
     */
    public static String etichettaFascia(String simbolo, int livello) {
        if (simbolo == null || simbolo.isBlank() || livello < 1 || livello > 4) {
            throw new IllegalArgumentException("Simbolo o livello di prezzo non valido.");
        }
        String valore = simbolo.strip();
        if (valore.codePointCount(0, valore.length()) == 1
                && Character.getType(valore.codePointAt(0)) == Character.CURRENCY_SYMBOL) {
            return simboli(valore, livello);
        }
        return valore + " × " + livello;
    }

    // ──────────────────────────────────────────────
    //  Formattazione per la UI
    // ──────────────────────────────────────────────

    /**
     * Restituisce una descrizione leggibile del prezzo: fascia + intervallo.
     * Esempio: {@code "€€  ·  15 – 35 €"}.
     * Usa i confini specifici per nazione quando disponibili.
     * Quando la valuta equivale al placeholder usa {@code FALLBACK_FASCIA}
     * e mostra il codice ISO per trasparenza.
     */
    public static String formattaPrezzo(String fasciaPrezzo, String countryCode) {
        if (fasciaPrezzo == null || fasciaPrezzo.isBlank()) {
            return "Prezzo n.d.";
        }
        int livello = livello(fasciaPrezzo);
        if (livello == 0) {
            return "Prezzo n.d.";
        }
        ConfiniPrezzo confini = confiniPerNazione(countryCode);
        double[] intv = confini.intervallo(livello);
        String simbolo = simboloVisuale(fasciaPrezzo);
        String intervallo = formatoIntervallo(intv[0], intv[1], simbolo);
        return fasciaPrezzo + "  ·  " + intervallo;
    }

    /**
     * Restituisce l'intervallo formattato. Esempio: {@code "15 – 35 €"}.
     */
    public static String formattaIntervallo(double min, double max, String simboloVisuale) {
        return formatoIntervallo(min, max, simboloVisuale);
    }

    /**
     * Restituisce il simbolo di valuta effettivo della fascia, correggendo il
     * simbolo di fallback {@code ¤} con quello ricavato dal nome della nazione
     * (utile per i ristoranti salvati senza codice nazione).
     */
    public static String simboloEffettivo(String fasciaPrezzo, String nomeNazione) {
        String simbolo = simboloVisuale(fasciaPrezzo);
        if (FALLBACK_SIMBOLO.equals(simbolo)) {
            String codice = codiceNazioneDaNome(nomeNazione);
            if (codice != null) {
                return simboloFasce(codice);
            }
        }
        return simbolo;
    }

    /**
     * Formatta fascia e intervallo di prezzo per la UI, ricavando la valuta
     * effettiva dalla nazione del ristorante.
     * Esempio: {@code "€€  ·  15 – 35 €"}.
     *
     * @param fasciaPrezzo fascia simbolica memorizzata (es. "€€")
     * @param nomeNazione nome della nazione del ristorante
     * @return stringa formattata, oppure {@code null} se la fascia non è valida
     */
    public static String formattaFascia(String fasciaPrezzo, String nomeNazione) {
        if (fasciaPrezzo == null || fasciaPrezzo.isBlank()) {
            return null;
        }
        int livello = livello(fasciaPrezzo);
        if (livello == 0) {
            return null;
        }
        String simbolo = simboloEffettivo(fasciaPrezzo, nomeNazione);
        ConfiniPrezzo confini = confiniPerSimbolo(simbolo);
        double[] intv = confini.intervallo(livello);
        return simboli(simbolo, livello) + "  ·  " + formatoIntervallo(intv[0], intv[1], simbolo);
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

    /**
     * Estrae il simbolo da mostrare all'utente dalla fascia salvata.
     * Per il form, invece, usa {@link #simboloFasce(String)}.
     */
    private static String simboloVisuale(String fasciaPrezzo) {
        if (fasciaPrezzo == null || fasciaPrezzo.isBlank()) return FALLBACK_SIMBOLO;
        return fasciaPrezzo.substring(0, fasciaPrezzo.offsetByCodePoints(0, 1));
    }
}
