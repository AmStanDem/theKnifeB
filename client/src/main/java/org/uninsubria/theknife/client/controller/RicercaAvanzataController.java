/**
 * Autori: Thomas Riotto (matr. 760981, sede VA), Alessandro Tullo (matr. 760760, sede VA),
 * Giovanni Albé (matr. 760117, sede VA), Antonio Pesavento (matr. 759933, sede VA).
 */
package org.uninsubria.theknife.client.controller;

import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.application.Platform;
import javafx.scene.control.*;
import org.controlsfx.control.RangeSlider;
import org.uninsubria.theknife.client.util.LuogoInput;
import org.uninsubria.theknife.client.util.GeocodingService;
import org.uninsubria.theknife.client.util.RicercaIniziale;
import org.uninsubria.theknife.client.util.ServerConnection;
import org.uninsubria.theknife.client.util.SceneManager;
import org.uninsubria.theknife.client.util.components.CuisineSelector;
import org.uninsubria.theknife.common.exceptions.SistemaIndisponibileException;
import org.uninsubria.theknife.client.util.FasciaPrezzo;
import org.uninsubria.theknife.client.util.FasciaPrezzo.ConfiniPrezzo;

import java.rmi.NotBoundException;
import java.rmi.RemoteException;
import java.util.List;
import java.util.Objects;

/**
 * Controller JavaFX della schermata di ricerca avanzata dei ristoranti.
 * <p>
 * Gestisce la selezione della località, delle tipologie di cucina, della
 * fascia di prezzo (simbolica e reale), della valutazione minima e dei
 * servizi richiesti.
 * I due cursori del prezzo sono accoppiati: lo slider simbolico (1-4 fasce)
 * guida quello reale, e viceversa.
 * </p>
 */
public class RicercaAvanzataController {

    private static final int FASCIA_MINIMA = 1;
    private static final int FASCIA_MASSIMA = 4;
    private String simboloValuta = "€";
    private ConfiniPrezzo confini = FasciaPrezzo.confiniPerSimbolo("€");
    private boolean aggiornamentoInCorso;

    @FXML
    private LuogoInput txtLocalita;

    @FXML
    private RangeSlider rangeSliderPrezzo;

    @FXML
    private RangeSlider rangeSliderPrezzoReale;

    @FXML
    private Label lblFasciaPrezzoMin;

    @FXML
    private Label lblFasciaPrezzoMax;

    @FXML
    private Label lblPrezzoRealeMin;

    @FXML
    private Label lblPrezzoRealeMax;

    @FXML
    private CuisineSelector cuisineSelector;

    @FXML
    private CheckBox chkDelivery;

    @FXML
    private CheckBox chkPrenotazione;

    @FXML
    private org.uninsubria.theknife.client.util.stars.RatingContainer ratingStelleMinime;

    @FXML
    private Label lblRatingValore;

    /**
     * Inizializza i controlli della ricerca avanzata.
     */
    @FXML
    private void initialize() {
        txtLocalita.aggiungiStileCampoTesto("field-input");
        txtLocalita.setOnLuogoSelezionato(luogo -> aggiornaSimboloValuta(luogo.codiceNazione()));
        ratingStelleMinime.impostaSuValutazioneCambiata(this::aggiornaEtichettaRating);

        caricaTipologieCucina();

        // ── Slider simbolico (fasce 1-4) ──
        rangeSliderPrezzo.lowValueProperty().addListener((obs, oldVal, newVal) -> {
            if (aggiornamentoInCorso) return;
            double valore = Math.max(FASCIA_MINIMA,
                    Math.min(Math.round(newVal.doubleValue()), rangeSliderPrezzo.getHighValue()));
            if (valore != newVal.doubleValue()) {
                rangeSliderPrezzo.setLowValue(valore);
                return;
            }
            sincronizzaSuSliderReale();
        });
        rangeSliderPrezzo.highValueProperty().addListener((obs, oldVal, newVal) -> {
            if (aggiornamentoInCorso) return;
            double valore = Math.min(FASCIA_MASSIMA,
                    Math.max(Math.round(newVal.doubleValue()), rangeSliderPrezzo.getLowValue()));
            if (valore != newVal.doubleValue()) {
                rangeSliderPrezzo.setHighValue(valore);
                return;
            }
            sincronizzaSuSliderReale();
        });

        // ── Slider prezzo reale ──
        rangeSliderPrezzoReale.lowValueProperty().addListener((obs, oldVal, newVal) -> {
            if (aggiornamentoInCorso) return;
            sincronizzaSuSliderSimbolico();
        });
        rangeSliderPrezzoReale.highValueProperty().addListener((obs, oldVal, newVal) -> {
            if (aggiornamentoInCorso) return;
            sincronizzaSuSliderSimbolico();
        });

        aggiornaRangeSliderReale();
        aggiornaEtichetteFascia();
        aggiornaEtichettaRating();
    }

    // ──────────────────────────────────────────────
    //  Accoppiamento tra i due slider
    // ──────────────────────────────────────────────

    /**
     * Allinea lo slider reale ai valori dello slider simbolico.
     */
    private void sincronizzaSuSliderReale() {
        if (aggiornamentoInCorso) return;
        aggiornamentoInCorso = true;
        try {
            int livelloMin = (int) Math.round(rangeSliderPrezzo.getLowValue());
            int livelloMax = (int) Math.round(rangeSliderPrezzo.getHighValue());
            double[] intMin = confini.intervallo(livelloMin);
            double[] intMax = confini.intervallo(livelloMax);
            rangeSliderPrezzoReale.setLowValue(intMin[0]);
            rangeSliderPrezzoReale.setHighValue(intMax[1]);
            aggiornaEtichetteFascia();
            aggiornaEtichettePrezzoReale();
        } finally {
            aggiornamentoInCorso = false;
        }
    }

    /**
     * Allinea lo slider simbolico al valore dello slider reale.
     */
    private void sincronizzaSuSliderSimbolico() {
        if (aggiornamentoInCorso) return;
        aggiornamentoInCorso = true;
        try {
            double prezzoMin = rangeSliderPrezzoReale.getLowValue();
            double prezzoMax = rangeSliderPrezzoReale.getHighValue();
            int livelloMin = confini.livelloDaPrezzo(prezzoMin);
            int livelloMax = confini.livelloDaPrezzo(prezzoMax);
            if (livelloMin > livelloMax) {
                livelloMax = livelloMin;
            }
            rangeSliderPrezzo.setLowValue(livelloMin);
            rangeSliderPrezzo.setHighValue(livelloMax);
            aggiornaEtichetteFascia();
            aggiornaEtichettePrezzoReale();
        } finally {
            aggiornamentoInCorso = false;
        }
    }

    // ──────────────────────────────────────────────
    //  Valuta e slider reale
    // ──────────────────────────────────────────────

    private void aggiornaSimboloValuta(String codiceNazione) {
        String nuovoSimbolo = FasciaPrezzo.simboloFasce(codiceNazione);
        ConfiniPrezzo nuoviConfini = FasciaPrezzo.confiniPerNazione(codiceNazione);
        boolean valutaCambiata = !Objects.equals(simboloValuta, nuovoSimbolo)
                || !Objects.equals(confini, nuoviConfini);
        simboloValuta = nuovoSimbolo;
        confini = nuoviConfini;
        aggiornaRangeSliderReale();
        if (valutaCambiata) {
            sincronizzaSuSliderReale();
        } else {
            aggiornaEtichetteFascia();
            aggiornaEtichettePrezzoReale();
        }
    }

    private void aggiornaRangeSliderReale() {
        rangeSliderPrezzoReale.setMin(0);
        rangeSliderPrezzoReale.setMax(confini.massimo());
        rangeSliderPrezzoReale.setBlockIncrement(Math.max(1, confini.massimo() / 40));
    }

    // ──────────────────────────────────────────────
    //  Etichette
    // ──────────────────────────────────────────────

    private void aggiornaEtichetteFascia() {
        int minimo = (int) Math.round(rangeSliderPrezzo.getLowValue());
        int massimo = (int) Math.round(rangeSliderPrezzo.getHighValue());
        lblFasciaPrezzoMin.setText(FasciaPrezzo.etichettaFascia(simboloValuta, minimo));
        lblFasciaPrezzoMax.setText(FasciaPrezzo.etichettaFascia(simboloValuta, massimo));
    }

    private void aggiornaEtichettePrezzoReale() {
        double min = rangeSliderPrezzoReale.getLowValue();
        double max = rangeSliderPrezzoReale.getHighValue();
        lblPrezzoRealeMin.setText(formattaValore(min, simboloValuta));
        lblPrezzoRealeMax.setText(formattaValore(max, simboloValuta));
    }

    private String formattaValore(double valore, String simbolo) {
        if (valore == (long) valore) {
            return String.format("%,d %s", (long) valore, simbolo);
        }
        return String.format("%,.0f %s", valore, simbolo);
    }

    // ──────────────────────────────────────────────
    //  Tipologie cucina
    // ──────────────────────────────────────────────

    private void caricaTipologieCucina() {
        Thread.startVirtualThread(() -> {
            try {
                List<String> tipologie =
                        ServerConnection.ottieniServer().ottieniTutteTipologieCucina();
                Platform.runLater(() -> popolaMenuCucine(tipologie));
            } catch (RemoteException | NotBoundException | SistemaIndisponibileException e) {
                System.err.println("[SEARCH_WARN] Impossibile caricare le tipologie di cucina: "
                        + e.getMessage());
                Platform.runLater(() -> mostraErrore(
                        "Tipologie non disponibili",
                        "Impossibile caricare le tipologie di cucina dal server."
                ));
            }
        });
    }

    private void popolaMenuCucine(List<String> tipologie) {
        cuisineSelector.impostaCucine(tipologie);
    }

    private void aggiornaEtichettaRating() {
        double rating = ratingStelleMinime.ottieniValutazione();
        lblRatingValore.setText(rating == 0
                ? "Nessun minimo"
                : String.format(java.util.Locale.ITALY, "%.1f+ stelle", rating));
    }

    // ──────────────────────────────────────────────
    //  Ricerca
    // ──────────────────────────────────────────────

    @FXML
    private void cercaRistorante(ActionEvent evento) {
        if (txtLocalita.getText().isBlank()) {
            Alert avviso = new Alert(Alert.AlertType.WARNING);
            SceneManager.impostaProprietario(avviso);
            avviso.setTitle("Località da selezionare");
            avviso.setHeaderText(null);
            avviso.setContentText("Inserisci una località oppure selezionala sulla mappa.");
            avviso.showAndWait();
            return;
        }

        txtLocalita.risolviLuogo(
                luogo -> avviaRicerca(evento, luogo),
                messaggio -> mostraErroreLocalita(messaggio)
        );
    }

    private void avviaRicerca(ActionEvent evento, GeocodingService.Luogo luogo) {
        aggiornaSimboloValuta(luogo.codiceNazione());
        int prezzoMinimo = (int) Math.round(rangeSliderPrezzo.getLowValue());
        int prezzoMassimo = (int) Math.round(rangeSliderPrezzo.getHighValue());
        String fasciaMinima = prezzoMinimo == FASCIA_MINIMA && prezzoMassimo == FASCIA_MASSIMA
                ? FasciaPrezzo.QUALSIASI : FasciaPrezzo.simboli(simboloValuta, prezzoMinimo);
        String fasciaMassima = prezzoMinimo == FASCIA_MINIMA && prezzoMassimo == FASCIA_MASSIMA
                ? FasciaPrezzo.QUALSIASI : FasciaPrezzo.simboli(simboloValuta, prezzoMassimo);
        RicercaIniziale.imposta(
                "",
                luogo,
                cuisineSelector.ottieniCucineSelezionate(),
                fasciaMinima,
                fasciaMassima,
                ratingStelleMinime.ottieniValutazione() > 0 ? ratingStelleMinime.ottieniValutazione() : null,
                chkDelivery.isSelected(),
                chkPrenotazione.isSelected(),
                simboloValuta
        );
        SceneManager.cambiaScena(evento, "/org/uninsubria/theknife/client/views/listaRistoranti.fxml");
    }

    // ──────────────────────────────────────────────
    //  Reimposta
    // ──────────────────────────────────────────────

    @FXML
    private void reimpostaFiltri() {
        txtLocalita.setText("");
        cuisineSelector.svuotaSelezione();
        rangeSliderPrezzo.setLowValue(FASCIA_MINIMA);
        rangeSliderPrezzo.setHighValue(FASCIA_MASSIMA);
        simboloValuta = "€";
        confini = FasciaPrezzo.confiniPerSimbolo("€");
        aggiornaRangeSliderReale();
        sincronizzaSuSliderReale();
        aggiornaEtichetteFascia();
        aggiornaEtichettePrezzoReale();
        ratingStelleMinime.impostaValutazione(0);
        aggiornaEtichettaRating();
        chkDelivery.setSelected(false);
        chkPrenotazione.setSelected(false);
    }

    // ──────────────────────────────────────────────
    //  Messaggi
    // ──────────────────────────────────────────────

    private void mostraErroreLocalita(String messaggio) {
        Alert avviso = new Alert(Alert.AlertType.WARNING);
        SceneManager.impostaProprietario(avviso);
        avviso.setTitle("Località non valida");
        avviso.setHeaderText(null);
        avviso.setContentText(messaggio);
        avviso.showAndWait();
    }

    private void mostraErrore(String titolo, String messaggio) {
        Alert avviso = new Alert(Alert.AlertType.WARNING);
        SceneManager.impostaProprietario(avviso);
        avviso.setTitle(titolo);
        avviso.setHeaderText(null);
        avviso.setContentText(messaggio);
        avviso.show();
    }
}
