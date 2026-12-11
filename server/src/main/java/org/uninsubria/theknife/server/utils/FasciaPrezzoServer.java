package org.uninsubria.theknife.server.utils;

/**
 * Utility lato server per normalizzare e confrontare le fasce di prezzo
 * simboliche (es. {@code "$"}, {@code "€€€"}). Non contiene logica di
 * presentazione: la formattazione per la UI è a carico del client.
 */
public final class FasciaPrezzoServer {
    public static final String QUALSIASI = "*";

    private FasciaPrezzoServer() {
    }

    /**
     * Normalizza una fascia prezzo. Restituisce {@code null} se la fascia
     * non è valida (vuota, simboli misti, numero di simboli fuori 1-4),
     * oppure {@code QUALSIASI} per il valore speciale.
     */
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

    /**
     * Restituisce il livello (1-4) di una fascia valida, {@code 0} per
     * {@code QUALSIASI} o per una fascia non valida.
     */
    public static int livello(String fascia) {
        String normalizzata = normalizza(fascia);
        return normalizzata == null || QUALSIASI.equals(normalizzata)
                ? 0 : normalizzata.codePointCount(0, normalizzata.length());
    }

    /**
     * Genera la fascia: {@code simboli("€", 2) → "€€"}.
     * Se il simbolo non è un singolo carattere di valuta (es. un codice ISO
     * come "NGN") restituisce il simbolo con il livello in apice fittizio,
     * ad esempio "NGN×2". Non lancia mai eccezioni: in caso di parametri
     * nulli o livello fuori range restituisce il fallback generico.
     */
    public static String simboli(String simbolo, int livello) {
        if (simbolo == null || livello < 1 || livello > 4) {
            return FALLBACK_SIMBOLO.repeat(Math.clamp(livello, 1, 4));
        }
        if (simbolo.codePointCount(0, simbolo.length()) == 1
                && Character.getType(simbolo.codePointAt(0)) == Character.CURRENCY_SYMBOL) {
            return simbolo.repeat(livello);
        }
        return simbolo + "×" + livello;
    }

    /**
     * Simbolo di valuta neutro usato come placeholder quando non è possibile
     * determinare la valuta effettiva del Paese.
     */
    public static final String FALLBACK_SIMBOLO = "¤";
}
