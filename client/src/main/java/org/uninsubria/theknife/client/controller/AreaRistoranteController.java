/**
 * Autori: Thomas Riotto (matr. 760981, sede VA), Alessandro Tullo (matr. 760760, sede VA),
 * Giovanni Albé (matr. 760117, sede VA), Antonio Pesavento (matr. 759933, sede VA).
 */
package org.uninsubria.theknife.client.controller;

import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.scene.Node;
import javafx.scene.control.Alert;
import javafx.scene.chart.BarChart;
import javafx.scene.chart.CategoryAxis;
import javafx.scene.chart.NumberAxis;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Hyperlink;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.util.StringConverter;
import org.uninsubria.theknife.client.util.CuisineTags;
import org.uninsubria.theknife.client.util.SceneManager;
import org.uninsubria.theknife.client.util.RistoranteSelezionato;
import org.uninsubria.theknife.client.util.RecensioneDaRispondere;
import org.uninsubria.theknife.client.util.RecensioneSelezionata;
import org.uninsubria.theknife.client.util.RemoteRefreshManager;
import org.uninsubria.theknife.client.util.ServerConnection;
import org.uninsubria.theknife.client.util.SessioneUtente;
import org.uninsubria.theknife.common.dto.DataChangedEvent;
import org.uninsubria.theknife.client.util.stars.BaseRatingView;
import org.uninsubria.theknife.common.dto.RecensioneDTO;
import org.uninsubria.theknife.common.dto.RiepilogoRecensioniDTO;
import org.uninsubria.theknife.common.dto.RistoranteDTO;
import org.uninsubria.theknife.common.dto.UtenteDTO;
import org.uninsubria.theknife.common.exceptions.AzioneDuplicataException;
import org.uninsubria.theknife.common.exceptions.OperazioneNonConsentitaException;
import org.uninsubria.theknife.common.exceptions.RecensioneNonTrovataException;
import org.uninsubria.theknife.common.exceptions.SistemaIndisponibileException;
import org.uninsubria.theknife.common.rmi.SubscriptionTopic;

import java.rmi.NotBoundException;
import java.rmi.RemoteException;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * Controller JavaFX della pagina di dettaglio di un ristorante.
 * <p>
 * Visualizza le informazioni del ristorante selezionato, la valutazione
 * media e la distribuzione delle recensioni. Gestisce inoltre i filtri
 * delle recensioni, i collegamenti a sito e telefono e le azioni consentite
 * all'utente autenticato: preferiti e gestione della propria recensione.
 * Abilita inoltre la risposta alle recensioni per il gestore proprietario
 * del ristorante.
 * </p>
 * <p>
 * I dati vengono caricati tramite il server RMI e vengono aggiornati
 * automaticamente quando ricevono eventi di modifica pubblicati dal
 * gestore di aggiornamento remoto.
 * </p>
 */
public class AreaRistoranteController {

    @FXML
    private Label lblNomeRistorante;

    @FXML
    private Label lblNazione;

    @FXML
    private Label lblCitta;

    @FXML
    private Label lblIndirizzo;

    @FXML
    private Label lblDescrizione;

    @FXML
    private Hyperlink lblTelefono;

    @FXML
    private Hyperlink lblSitoWeb;

    @FXML
    private Label lblFasciaPrezzo;

    @FXML
    private Label lblDelivery;

    @FXML
    private Label lblPrenotazione;

    @FXML
    private FlowPane cuisineTags;

    // =========================================================
    // RECENSIONI
    // =========================================================

    @FXML
    private VBox reviewContainer;

    @FXML
    private Label resultsCountLabel;

    @FXML
    private Label reviewFilterLabel;

    @FXML
    private Button clearReviewFilterButton;

    private RistoranteDTO ristorante;
    private List<RecensioneDTO> recensioniCaricate = List.of();
    private Double valutazioneSelezionata;
    private boolean gestoreProprietario;

    @FXML
    private Label averageRatingLabel;

    @FXML
    private HBox averageRatingContainer;

    private BaseRatingView averageRating;

    @FXML
    private Button recensisci;

    @FXML
    private Button modificaRecensione;

    @FXML
    private Button rimuoviRecensione;

    @FXML
    private Button aggiungiPreferito;

    @FXML
    private Button tornaAiMieiRistoranti;

    private boolean ristorantePreferito;
    private RecensioneDTO recensioneUtente;


    @FXML
    private HBox ratingDistributionContainer;

    // =========================================================
    // INIZIALIZZAZIONE
    // =========================================================

    /**
     * Inizializza la vista del ristorante selezionato.
     * <p>
     * Configura il componente della valutazione media, recupera il
     * ristorante dalla sessione di selezione, mostra i suoi dati e attiva
     * le sottoscrizioni agli aggiornamenti remoti.
     * </p>
     */
    @FXML
    public void initialize() {

        // Il pulsante "Torna ai miei ristoranti" è riservato al gestore che
        // ha aperto la scheda dalla propria dashboard: non deve mai comparire
        // per un cliente.
        boolean mostraRitornoMieiRistoranti = SessioneUtente.eGestore()
                && RistoranteSelezionato.deveTornareAiMieiRistoranti();
        tornaAiMieiRistoranti.setVisible(mostraRitornoMieiRistoranti);
        tornaAiMieiRistoranti.setManaged(mostraRitornoMieiRistoranti);
        averageRating = new BaseRatingView(0);
        averageRating.setSpacing(2);
        averageRating.setScaleX(0.75);
        averageRating.setScaleY(0.75);
        averageRatingContainer.getChildren().add(averageRating);
        averageRatingLabel.setAlignment(javafx.geometry.Pos.CENTER);
        averageRatingLabel.setTextOverrun(javafx.scene.control.OverrunStyle.CLIP);
        HBox.setHgrow(ratingDistributionContainer, Priority.ALWAYS);
        ratingDistributionContainer.setMinWidth(0);
        ratingDistributionContainer.setMaxWidth(Double.MAX_VALUE);
        aggiornaDistribuzioneRecensioni(List.of());

        // Recupera il ristorante selezionato nella pagina precedente
        ristorante = RistoranteSelezionato.ottieniRistorante();

        if (ristorante != null) {
            mostraDatiRistorante();
            aggiornaStatoPreferito();
            RemoteRefreshManager.sottoscrivi(
                    this, SubscriptionTopic.RISTORANTE, ristorante.idRistorante(), evento -> {
                        if (evento.tipo() == DataChangedEvent.ChangeType.PREFERITI_MODIFICATI) {
                            return;
                        }
                        if (evento.tipo() == DataChangedEvent.ChangeType.RISTORANTE_MODIFICATO) {
                            aggiornaDettaglioRistorante();
                        }
                        aggiornaAzioniRecensione(SessioneUtente.eCliente());
                        caricaRecensioni();
                    }, () -> {
                        aggiornaDettaglioRistorante();
                        aggiornaAzioniRecensione(SessioneUtente.eCliente());
                        caricaRecensioni();
                    });
            UtenteDTO utente = SessioneUtente.ottieniUtenteCorrente();
            if (utente != null) {
                RemoteRefreshManager.sottoscrivi(
                        this, SubscriptionTopic.UTENTE, utente.idUtente(), evento -> {
                            if (evento.tipo() == DataChangedEvent.ChangeType.PREFERITI_MODIFICATI) {
                                aggiornaStatoPreferito();
                            }
                        }, this::aggiornaStatoPreferito);
            }
        } else {
            // Nessun ristorante selezionato: la vista resta vuota
        }
        boolean clienteLoggato = SessioneUtente.eCliente();
        aggiornaAzioniRecensione(clienteLoggato);
        caricaRecensioni();
    }

    /**
     * Aggiorna i dati dettagliati del ristorante dal server.
     */
    private void aggiornaDettaglioRistorante() {
        try {
            ristorante = ServerConnection.ottieniServer().visualizzaRistorante(ristorante.idRistorante());
            mostraDatiRistorante();
        } catch (org.uninsubria.theknife.common.exceptions.RistoranteNonTrovatoException e) {
            // Il ristorante è stato eliminato: torna alla pagina precedente
            mostraMessaggio(Alert.AlertType.WARNING, "Ristorante eliminato",
                    "Il ristorante che stavi visualizzando è stato eliminato.");
            SceneManager.tornaIndietro(
                    (javafx.stage.Stage) lblNomeRistorante.getScene().getWindow());
        } catch (RemoteException | NotBoundException | SistemaIndisponibileException e) {
            mostraMessaggio(Alert.AlertType.ERROR, "Errore di aggiornamento",
                    "Impossibile aggiornare i dati del ristorante.");
        }
    }

    /**
     * Aggiorna la disponibilità dei pulsanti per gestire le recensioni.
     *
     * @param clienteLoggato indica se l'utente autenticato ha ruolo cliente
     */
    private void aggiornaAzioniRecensione(boolean clienteLoggato) {
        recensisci.setVisible(clienteLoggato && recensioneUtente == null);
        recensisci.setManaged(clienteLoggato && recensioneUtente == null);
        modificaRecensione.setVisible(clienteLoggato && recensioneUtente != null);
        modificaRecensione.setManaged(clienteLoggato && recensioneUtente != null);
        rimuoviRecensione.setVisible(clienteLoggato && recensioneUtente != null);
        rimuoviRecensione.setManaged(clienteLoggato && recensioneUtente != null);

        if (!clienteLoggato || ristorante == null || ristorante.idRistorante() == null) {
            recensioneUtente = null;
            recensisci.setVisible(false);
            recensisci.setManaged(false);
            modificaRecensione.setVisible(false);
            modificaRecensione.setManaged(false);
            rimuoviRecensione.setVisible(false);
            rimuoviRecensione.setManaged(false);
            return;
        }

        try {
            recensioneUtente = ServerConnection.ottieniServer()
                    .visualizzaRecensioniUtente(SessioneUtente.ottieniUtenteCorrente().idUtente())
                    .stream()
                    .filter(recensione -> Objects.equals(
                            recensione.idRistorante(), ristorante.idRistorante()))
                    .findFirst()
                    .orElse(null);
            recensisci.setVisible(recensioneUtente == null);
            recensisci.setManaged(recensioneUtente == null);
            modificaRecensione.setVisible(recensioneUtente != null);
            modificaRecensione.setManaged(recensioneUtente != null);
            rimuoviRecensione.setVisible(recensioneUtente != null);
            rimuoviRecensione.setManaged(recensioneUtente != null);
        } catch (RemoteException | NotBoundException | SistemaIndisponibileException e) {
            mostraMessaggio(Alert.AlertType.ERROR, "Errore di connessione",
                    "Impossibile verificare se hai già recensito questo ristorante.");
        }
    }

    /**
     * Popola i componenti della vista con i dati del ristorante selezionato.
     */
    private void mostraDatiRistorante() {
        if (ristorante == null) {
            return;
        }

        lblNomeRistorante.setText(ristorante.nome());
        lblIndirizzo.setText(ristorante.indirizzo());
        lblDescrizione.setText(ristorante.descrizione() == null || ristorante.descrizione().isBlank()
                ? "Descrizione non disponibile."
                : ristorante.descrizione().trim());
        impostaLink(lblTelefono, ristorante.telefono());
        impostaLink(lblSitoWeb, ristorante.sitoWeb());

        lblCitta.setText(ristorante.citta());
        lblNazione.setText(ristorante.nazione());
        lblFasciaPrezzo.setText(formattaPrezzoRistorante(ristorante));

        lblDelivery.setText(
                Boolean.TRUE.equals(ristorante.consegna()) ? "Sì" : "No"
        );

        lblPrenotazione.setText(
                Boolean.TRUE.equals(ristorante.prenotazioneOnline()) ? "Sì" : "No"
        );

        CuisineTags.popola(cuisineTags, ristorante.tipologieCucina());
    }

    /**
     * Imposta il testo e lo stato di un collegamento JavaFX.
     *
     * @param link collegamento da aggiornare
     * @param valore testo da visualizzare
     */
    private void impostaLink(Hyperlink link, String valore) {
        boolean disponibile = valore != null && !valore.isBlank();
        link.setText(disponibile ? valore : "N/D");
        link.setDisable(!disponibile);
        link.setVisited(false);
    }

    /**
     * Apre il sito web del ristorante nel browser esterno.
     */
    @FXML
    private void apriSitoWeb() {
        if (ristorante == null || ristorante.sitoWeb() == null || ristorante.sitoWeb().isBlank()) {
            return;
        }
        String sito = ristorante.sitoWeb().trim();
        if (!sito.matches("(?i)^[a-z][a-z0-9+.-]*://.*$")) {
            sito = "https://" + sito;
        }
        apriURI(sito);
    }

    /**
     * Apre il numero di telefono del ristorante tramite il gestore URI.
     */
    @FXML
    private void apriTelefono() {
        if (ristorante == null || ristorante.telefono() == null || ristorante.telefono().isBlank()) {
            return;
        }
        apriURI("tel:" + ristorante.telefono().replaceAll("[^0-9+]", ""));
    }

    /**
     * Apre un collegamento esterno tramite il client principale.
     *
     * @param valore URI da aprire
     */
    private void apriURI(String valore) {
        try {
            org.uninsubria.theknife.client.MainClient.apriCollegamento(valore);
        } catch (Exception e) {
            mostraMessaggio(Alert.AlertType.ERROR, "Collegamento non disponibile",
                    "Impossibile aprire il collegamento: " + e.getMessage());
        }
    }

    /**
     * Carica dal server le recensioni del ristorante e verifica la proprietà
     * del ristorante da parte del gestore autenticato.
     */
    private void caricaRecensioni() {
        try {
            if (ristorante == null || ristorante.idRistorante() == null) {
                return;
            }
            List<RecensioneDTO> recensioni = SessioneUtente.eLoggato()
                    ? ServerConnection.ottieniServer().visualizzaRecensioni(ristorante.idRistorante())
                    : ServerConnection.ottieniServer().visualizzaRecensioniAnonimo(ristorante.idRistorante());
            RiepilogoRecensioniDTO riepilogo =
                    ServerConnection.ottieniServer().visualizzaRiepilogo(ristorante.idRistorante());
            gestoreProprietario = false;
            if (SessioneUtente.eGestore()) {
                UtenteDTO gestore = SessioneUtente.ottieniUtenteCorrente();
                gestoreProprietario = gestore != null
                        && ServerConnection.ottieniServer().ottieniRistorantiGestore(gestore.idUtente())
                        .stream()
                        .anyMatch(proprio -> Objects.equals(
                                proprio.idRistorante(), ristorante.idRistorante()));
            }

            aggiornaMediaRecensioni(riepilogo);
            aggiornaDistribuzioneRecensioni(recensioni);
            recensioniCaricate = recensioni;
            mostraRecensioniFiltrate(gestoreProprietario);

        } catch (RemoteException | SistemaIndisponibileException | NotBoundException e) {
            mostraMessaggio(Alert.AlertType.ERROR, "Errore di connessione",
                    "Impossibile caricare le recensioni o verificare la proprietà del ristorante.");
        }
    }

    /**
     * Mostra le recensioni che soddisfano il filtro di valutazione attivo.
     *
     * @param gestoreProprietario indica se il gestore può rispondere alle recensioni
     */
    private void mostraRecensioniFiltrate(boolean gestoreProprietario) {
        if (reviewContainer == null) {
            return;
        }

        List<RecensioneDTO> recensioniVisibili = recensioniCaricate.stream()
                .filter(recensione -> valutazioneSelezionata == null
                        || recensione.valutazione() != null
                        && Math.abs(recensione.valutazione() - valutazioneSelezionata) < 0.000001)
                .toList();

        reviewContainer.getChildren().clear();
        resultsCountLabel.setText(recensioniVisibili.size() + " recensioni trovate");
        boolean filtroAttivo = valutazioneSelezionata != null;
        reviewFilterLabel.setText(filtroAttivo
                ? "Filtro valutazione: " + formattaValutazione(valutazioneSelezionata)
                : "");
        reviewFilterLabel.setVisible(filtroAttivo);
        reviewFilterLabel.setManaged(filtroAttivo);
        clearReviewFilterButton.setVisible(filtroAttivo);
        clearReviewFilterButton.setManaged(filtroAttivo);

        for (RecensioneDTO recensione : recensioniVisibili) {
            try {
                FXMLLoader caricatore = new FXMLLoader(
                        getClass().getResource("/org/uninsubria/theknife/client/views/RecensioneItem.fxml")
                );
                Node elemento = caricatore.load();
                RecensioneItemController controllore = caricatore.getController();
                controllore.setRecensione(recensione);
                controllore.setRispostaAbilitata(gestoreProprietario);
                reviewContainer.getChildren().add(elemento);
            } catch (Exception e) {
                System.err.println("ERRORE caricando RecensioneItem.fxml: " + e.getMessage());
                e.printStackTrace();
            }
        }
    }

    /**
     * Rimuove il filtro di valutazione applicato alle recensioni.
     */
    @FXML
    private void azzeraFiltriRecensioni() {
        valutazioneSelezionata = null;
        mostraRecensioniFiltrate(gestoreProprietario);
    }


    /**
     * Aggiorna la valutazione media mostrata nella vista usando il riepilogo
     * calcolato dal server.
     *
     * @param riepilogo riepilogo delle recensioni del ristorante
     */
    private void aggiornaMediaRecensioni(RiepilogoRecensioniDTO riepilogo) {

        if (riepilogo == null || riepilogo.numeroRecensioni() == 0) {
            averageRatingLabel.setText("0.0 / 5");
            averageRating.impostaValutazione(0);
            return;
        }

        double media = riepilogo.mediaStelle();

        averageRatingLabel.setText(
                String.format(Locale.ROOT, "%.1f / 5", media)
        );

        averageRating.impostaValutazione(media);
    }

    /**
     * Ricrea l'istogramma della distribuzione delle valutazioni.
     *
     * @param recensioni recensioni da analizzare
     */
    private void aggiornaDistribuzioneRecensioni(List<RecensioneDTO> recensioni) {

        int[] conteggi = new int[11];
        int totale = 0;
        if (recensioni != null) {
            for (RecensioneDTO recensione : recensioni) {
                if (recensione == null || recensione.valutazione() == null) {
                    continue;
                }
                double voto = recensione.valutazione();
                int indice = (int) Math.round(voto * 2);
                if (voto >= 1 && voto <= 5 && Math.abs(voto * 2 - indice) < 0.000001) {
                    conteggi[indice]++;
                    totale++;
                }
            }
        }

        CategoryAxis asseValutazioni = new CategoryAxis();
        asseValutazioni.setLabel("Valutazione");

        NumberAxis assePercentuali = new NumberAxis();
        assePercentuali.setAutoRanging(false);
        assePercentuali.setLowerBound(0);
        assePercentuali.setUpperBound(100);
        assePercentuali.setTickUnit(25);
        assePercentuali.setMinorTickVisible(false);
        assePercentuali.setTickLabelFormatter(new StringConverter<>() {
            @Override
            public String toString(Number valore) {
                return String.format(Locale.ROOT, "%.0f%%", valore.doubleValue());
            }

            @Override
            public Number fromString(String testo) {
                return Double.parseDouble(testo.replace("%", ""));
            }
        });

        BarChart<String, Number> istogramma = new BarChart<>(asseValutazioni, assePercentuali);
        istogramma.getStyleClass().add("rating-histogram");
        istogramma.setLegendVisible(false);
        istogramma.setAnimated(false);
        istogramma.setCategoryGap(8);
        istogramma.setBarGap(0);
        istogramma.setMinHeight(190);
        istogramma.setPrefHeight(210);
        istogramma.setMaxWidth(Double.MAX_VALUE);

        BarChart.Series<String, Number> serie = new BarChart.Series<>();
        for (int indice = 2; indice < conteggi.length; indice++) {
            double valutazione = indice / 2.0;
            String voto = formattaValutazione(valutazione);
            double percentuale = totale == 0 ? 0 : conteggi[indice] * 100.0 / totale;
            BarChart.Data<String, Number> barraData = new BarChart.Data<>(voto, percentuale);
            StackPane barra = new StackPane();
            barra.getStyleClass().add("rating-histogram-node");
            Region riempimento = new Region();
            riempimento.getStyleClass().add("rating-histogram-bar");
            Label valoreLabel = new Label(String.format(Locale.ROOT, "%.1f", percentuale));
            valoreLabel.getStyleClass().add("rating-histogram-percentage");
            valoreLabel.setVisible(false);
            valoreLabel.setMouseTransparent(true);
            barra.getChildren().setAll(riempimento, valoreLabel);
            barra.setOnMouseEntered(evento -> valoreLabel.setVisible(true));
            barra.setOnMouseExited(evento -> valoreLabel.setVisible(false));
            barra.setOnMouseClicked(evento -> {
                valutazioneSelezionata = valutazione;
                mostraRecensioniFiltrate(gestoreProprietario);
                evento.consume();
            });
            barraData.setNode(barra);
            serie.getData().add(barraData);
        }
        istogramma.getData().add(serie);
        ratingDistributionContainer.getChildren().setAll(istogramma);
    }

    /**
     * Formatta una valutazione per l'interfaccia.
     *
     * @param valutazione valore da visualizzare
     * @return valutazione formattata con al massimo una cifra decimale
     */
    private String formattaValutazione(double valutazione) {
        return String.format(Locale.ROOT, "%.1f", valutazione).replace(".0", "");
    }

    /**
     * Gestisce l'aggiunta o la rimozione del ristorante dai preferiti.
     *
     * @param actionEvent evento generato dal click sul pulsante preferiti
     */
    public void onPreferitiClick(ActionEvent actionEvent) {
        UtenteDTO utente = SessioneUtente.ottieniUtenteCorrente();
        if (utente == null || !SessioneUtente.eCliente()) {
            mostraMessaggio(Alert.AlertType.WARNING, "Accesso richiesto",
                    "Accedi come cliente per aggiungere ristoranti ai preferiti.");
            return;
        }
        if (ristorante == null || ristorante.idRistorante() == null) {
            mostraMessaggio(Alert.AlertType.ERROR, "Errore",
                    "Impossibile identificare il ristorante selezionato.");
            return;
        }

        try {
            if (ristorantePreferito) {
                ServerConnection.ottieniServer().rimuoviPreferito(utente.idUtente(), ristorante.idRistorante());
                ristorantePreferito = false;
                mostraMessaggio(Alert.AlertType.INFORMATION, "Preferiti",
                        "Ristorante rimosso dai preferiti.");
            } else {
                ServerConnection.ottieniServer().aggiungiPreferito(utente.idUtente(), ristorante.idRistorante());
                ristorantePreferito = true;
                mostraMessaggio(Alert.AlertType.INFORMATION, "Preferiti",
                        "Ristorante aggiunto ai preferiti.");
            }
            aggiornaTestoPulsantePreferito();
        } catch (AzioneDuplicataException e) {
            ristorantePreferito = true;
            aggiornaTestoPulsantePreferito();
            mostraMessaggio(Alert.AlertType.INFORMATION, "Preferiti",
                    "Il ristorante è già presente nei tuoi preferiti.");
        } catch (org.uninsubria.theknife.common.exceptions.RistoranteNonTrovatoException e) {
            ristorantePreferito = false;
            aggiornaTestoPulsantePreferito();
            mostraMessaggio(Alert.AlertType.WARNING, "Preferiti",
                    "Il ristorante non risulta più presente nei tuoi preferiti.");
        } catch (RemoteException | NotBoundException | SistemaIndisponibileException e) {
            mostraMessaggio(Alert.AlertType.ERROR, "Errore di connessione",
                    "Impossibile aggiornare i preferiti. Riprova più tardi.");
        }
    }

    /**
     * Verifica lo stato del ristorante nei preferiti dell'utente cliente.
     */
    /**
     * Formatta la fascia di prezzo per la visualizzazione, con intervallo reale.
     */
    private static String formattaPrezzoRistorante(RistoranteDTO ristorante) {
        if (ristorante == null || ristorante.fasciaPrezzo() == null
                || ristorante.fasciaPrezzo().isBlank()) {
            return "N/D";
        }
        String fascia = ristorante.fasciaPrezzo();
        int livello = org.uninsubria.theknife.common.util.FasciaPrezzo.livello(fascia);
        if (livello == 0) return "N/D";

        // Estrae il simbolo dal primo code point della fascia
        String simbolo = fascia.substring(0, fascia.offsetByCodePoints(0, 1));
        var confini = org.uninsubria.theknife.common.util.FasciaPrezzo.confiniPerSimbolo(simbolo);
        double[] intv = confini.intervallo(livello);
        String intervallo = org.uninsubria.theknife.common.util.FasciaPrezzo
                .formattaIntervallo(intv[0], intv[1], simbolo);
        return fascia + "  ·  " + intervallo;
    }

    private void aggiornaStatoPreferito() {
        UtenteDTO utente = SessioneUtente.ottieniUtenteCorrente();
        boolean clienteLoggato = utente != null && SessioneUtente.eCliente();
        aggiungiPreferito.setVisible(clienteLoggato);
        aggiungiPreferito.setManaged(clienteLoggato);
        if (!clienteLoggato) {
            return;
        }

        try {
            ristorantePreferito = ServerConnection.ottieniServer()
                    .visualizzaPreferiti(utente.idUtente())
                    .stream()
                    .anyMatch(preferito -> preferito.idRistorante().equals(ristorante.idRistorante()));
            aggiornaTestoPulsantePreferito();
        } catch (RemoteException | NotBoundException | SistemaIndisponibileException e) {
            aggiungiPreferito.setDisable(true);
            mostraMessaggio(Alert.AlertType.ERROR, "Errore di connessione",
                    "Impossibile verificare lo stato dei preferiti.");
        }
    }

    /**
     * Aggiorna l'etichetta del pulsante dei preferiti in base allo stato attuale.
     */
    private void aggiornaTestoPulsantePreferito() {
        aggiungiPreferito.setText(ristorantePreferito
                ? "Rimuovi dai preferiti"
                : "Aggiungi ai preferiti");
    }

    /**
     * Visualizza una finestra di dialogo configurabile.
     *
     * @param tipo tipo dell'avviso
     * @param titolo titolo della finestra
     * @param messaggio contenuto da mostrare all'utente
     */
    private void mostraMessaggio(Alert.AlertType tipo, String titolo, String messaggio) {
        Alert avviso = new Alert(tipo);
        SceneManager.impostaProprietario(avviso);
        avviso.setTitle(titolo);
        avviso.setHeaderText(null);
        avviso.setContentText(messaggio);
        avviso.showAndWait();
    }

    // =========================================================
    // SCRIVI RECENSIONE
    // =========================================================

    /**
     * Gestisce l'apertura del modulo per creare una nuova recensione.
     *
     * @param actionEvent evento JavaFX usato per cambiare scena
     */
    @FXML
    public void onRecensioniClick(ActionEvent actionEvent) {
        RecensioneSelezionata.pulisci();
        RecensioneDaRispondere.pulisci();
        SceneManager.cambiaScena(actionEvent, "/org/uninsubria/theknife/client/views/ScriviRecensione.fxml");
    }

    /**
     * Gestisce l'apertura del modulo per modificare la recensione dell'utente.
     *
     * @param actionEvent evento JavaFX usato per cambiare scena
     */
    @FXML
    private void onModificaRecensioneClick(ActionEvent actionEvent) {
        if (recensioneUtente == null) {
            return;
        }
        RecensioneSelezionata.imposta(
                recensioneUtente,
                RecensioneSelezionata.OrigineModifica.RISTORANTE
        );
        RecensioneDaRispondere.pulisci();
        SceneManager.cambiaScena(actionEvent, "/org/uninsubria/theknife/client/views/ScriviRecensione.fxml");
    }

    /**
     * Rimuove la recensione dell'utente dopo conferma.
     */
    @FXML
    private void onRimuoviRecensioneClick() {
        if (recensioneUtente == null) {
            return;
        }

        Alert conferma = new Alert(Alert.AlertType.CONFIRMATION);
        SceneManager.impostaProprietario(conferma);
        conferma.setTitle("Rimuovi recensione");
        conferma.setHeaderText("Vuoi rimuovere la tua recensione?");
        conferma.setContentText("Questa operazione non può essere annullata.");
        if (conferma.showAndWait().orElse(ButtonType.CANCEL) != ButtonType.OK) {
            return;
        }

        UtenteDTO utente = SessioneUtente.ottieniUtenteCorrente();
        if (utente == null || !SessioneUtente.eCliente()) {
            mostraMessaggio(Alert.AlertType.WARNING, "Accesso richiesto",
                    "Accedi come cliente per rimuovere una recensione.");
            return;
        }

        try {
            ServerConnection.ottieniServer().eliminaRecensione(
                    recensioneUtente.idRecensione(), utente.idUtente());
            recensioneUtente = null;
            aggiornaAzioniRecensione(true);
            caricaRecensioni();
            mostraMessaggio(Alert.AlertType.INFORMATION, "Recensione rimossa",
                    "La tua recensione è stata rimossa.");
        } catch (RecensioneNonTrovataException | OperazioneNonConsentitaException e) {
            recensioneUtente = null;
            aggiornaAzioniRecensione(true);
            mostraMessaggio(Alert.AlertType.WARNING, "Recensione non disponibile",
                    "La recensione è già stata rimossa o non è più modificabile.");
        } catch (RemoteException | NotBoundException | SistemaIndisponibileException e) {
            mostraMessaggio(Alert.AlertType.ERROR, "Errore di connessione",
                    "Impossibile rimuovere la recensione. Riprova più tardi.");
        }
    }

    /**
     * Torna alla lista dei ristoranti gestiti dal ristoratore.
     *
     * @param evento evento JavaFX usato per cambiare scena
     */
    @FXML
    private void onTornaAiMieiRistorantiClick(ActionEvent evento) {
        SceneManager.sostituisciScenaCorrente(
                evento,
                "/org/uninsubria/theknife/client/views/DashboardGestore.fxml"
        );
    }
}