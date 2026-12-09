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
 * I due cursori del prezzo condividono la stessa scala monetaria e restano
 * sincronizzati; le etichette simboliche mostrano la fascia corrispondente
 * agli importi selezionati.
 * </p>
 */
public class RicercaAvanzataController {

    private static final int FASCIA_MINIMA = 1;
    private static final int FASCIA_MASSIMA = 4;
    private String simboloValuta = "€";
    private ConfiniPrezzo confini = FasciaPrezzo.confiniPerSimbolo("€");
    private int livelloPrezzoMinimo = FASCIA_MINIMA;
    private int livelloPrezzoMassimo = FASCIA_MASSIMA;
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

        rangeSliderPrezzo.lowValueProperty().addListener((obs, oldVal, newVal) ->
                sincronizzaFascia(true, newVal.doubleValue()));
        rangeSliderPrezzo.highValueProperty().addListener((obs, oldVal, newVal) ->
                sincronizzaFascia(false, newVal.doubleValue()));
        rangeSliderPrezzoReale.lowValueProperty().addListener((obs, oldVal, newVal) ->
                sincronizzaFascia(true, newVal.doubleValue()));
        rangeSliderPrezzoReale.highValueProperty().addListener((obs, oldVal, newVal) ->
                sincronizzaFascia(false, newVal.doubleValue()));

        aggiornaRangeSliderReale();
        aggiornaSliderDaFasce();
        aggiornaEtichettaRating();
    }

    // ──────────────────────────────────────────────
    //  Accoppiamento tra i due slider
    // ──────────────────────────────────────────────

    private void sincronizzaFascia(boolean limiteMinimo, double prezzoRichiesto) {
        if (aggiornamentoInCorso) return;

        int livelloSelezionato = livelloDaLimite(prezzoRichiesto, limiteMinimo);
        if (limiteMinimo) {
            livelloPrezzoMinimo = Math.min(livelloSelezionato, livelloPrezzoMassimo);
        } else {
            livelloPrezzoMassimo = Math.max(livelloSelezionato, livelloPrezzoMinimo);
        }
        aggiornaSliderDaFasce();
    }

    private int livelloDaLimite(double prezzo, boolean limiteMinimo) {
        int livelloPiuVicino = FASCIA_MINIMA;
        double distanzaMinima = Double.POSITIVE_INFINITY;
        for (int livello = FASCIA_MINIMA; livello <= FASCIA_MASSIMA; livello++) {
            double[] intervallo = confini.intervallo(livello);
            double limite = limiteMinimo ? intervallo[0] : intervallo[1];
            double distanza = Math.abs(prezzo - limite);
            if (distanza < distanzaMinima) {
                distanzaMinima = distanza;
                livelloPiuVicino = livello;
            }
        }
        return livelloPiuVicino;
    }

    private void aggiornaSliderDaFasce() {
        double prezzoMinimo = confini.intervallo(livelloPrezzoMinimo)[0];
        double prezzoMassimo = confini.intervallo(livelloPrezzoMassimo)[1];
        aggiornamentoInCorso = true;
        try {
            rangeSliderPrezzo.setLowValue(prezzoMinimo);
            rangeSliderPrezzo.setHighValue(prezzoMassimo);
            rangeSliderPrezzoReale.setLowValue(prezzoMinimo);
            rangeSliderPrezzoReale.setHighValue(prezzoMassimo);
        } finally {
            aggiornamentoInCorso = false;
        }
        aggiornaEtichetteFascia();
        aggiornaEtichettePrezzoReale();
    }

    // ──────────────────────────────────────────────
    //  Valuta e slider reale
    // ──────────────────────────────────────────────

    private void aggiornaSimboloValuta(String codiceNazione) {
        String nuovoSimbolo = FasciaPrezzo.simboloFasce(codiceNazione);
        ConfiniPrezzo nuoviConfini = FasciaPrezzo.confiniPerNazione(codiceNazione);
        boolean valutaCambiata = !Objects.equals(simboloValuta, nuovoSimbolo)
                || !Objects.equals(confini, nuoviConfini);
        if (!valutaCambiata) {
            aggiornaEtichetteFascia();
            aggiornaEtichettePrezzoReale();
            return;
        }

        simboloValuta = nuovoSimbolo;
        confini = nuoviConfini;
        aggiornaRangeSliderReale();
        aggiornaSliderDaFasce();
    }

    private void aggiornaRangeSliderReale() {
        boolean aggiornamentoPrecedente = aggiornamentoInCorso;
        aggiornamentoInCorso = true;
        try {
            double massimo = confini.massimo();
            double blockIncrement = Math.max(1, massimo / 40);
            double majorTickUnit = Math.max(1, massimo / 4);
            for (RangeSlider slider : List.of(rangeSliderPrezzo, rangeSliderPrezzoReale)) {
                slider.setMin(0);
                slider.setMax(massimo);
                slider.setBlockIncrement(blockIncrement);
                slider.setMajorTickUnit(majorTickUnit);
            }
        } finally {
            aggiornamentoInCorso = aggiornamentoPrecedente;
        }
    }

    // ──────────────────────────────────────────────
    //  Etichette
    // ──────────────────────────────────────────────

    private void aggiornaEtichetteFascia() {
        lblFasciaPrezzoMin.setText(
                FasciaPrezzo.etichettaFascia(simboloValuta, livelloPrezzoMinimo));
        lblFasciaPrezzoMax.setText(
                FasciaPrezzo.etichettaFascia(simboloValuta, livelloPrezzoMassimo));
    }

    private void aggiornaEtichettePrezzoReale() {
        double min = confini.intervallo(livelloPrezzoMinimo)[0];
        double max = confini.intervallo(livelloPrezzoMassimo)[1];
        lblPrezzoRealeMin.setText(formattaValore(min, simboloValuta, false));
        lblPrezzoRealeMax.setText(formattaValore(
                max, simboloValuta, livelloPrezzoMassimo == FASCIA_MASSIMA));
    }

    private String formattaValore(double valore, String simbolo, boolean massimo) {
        String formattato = valore == (long) valore
                ? String.format("%,d", (long) valore)
                : String.format("%,.0f", valore);
        if (massimo && valore >= confini.massimo()) {
            formattato += "+";
        }
        return formattato + " " + simbolo;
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
        int prezzoMinimo = livelloPrezzoMinimo;
        int prezzoMassimo = livelloPrezzoMassimo;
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
        simboloValuta = "€";
        confini = FasciaPrezzo.confiniPerSimbolo("€");
        aggiornaRangeSliderReale();
        livelloPrezzoMinimo = FASCIA_MINIMA;
        livelloPrezzoMassimo = FASCIA_MASSIMA;
        aggiornaSliderDaFasce();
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
