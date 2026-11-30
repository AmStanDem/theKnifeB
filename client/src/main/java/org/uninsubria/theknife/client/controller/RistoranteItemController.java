/**
 * Autori: Thomas Riotto (matr. 760981, sede VA), Alessandro Tullo (matr. 760760, sede VA),
 * Giovanni Albé (matr. 760117, sede VA), Antonio Pesavento (matr. 759933, sede VA).
 */
package org.uninsubria.theknife.client.controller;

import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.FlowPane;
import org.uninsubria.theknife.client.util.CuisineTags;
import org.uninsubria.theknife.client.util.RistoranteSelezionato;
import org.uninsubria.theknife.client.util.SceneManager;
import org.uninsubria.theknife.common.dto.RistoranteDTO;
import org.uninsubria.theknife.common.util.FasciaPrezzo;
import org.uninsubria.theknife.common.util.FasciaPrezzo.ConfiniPrezzo;

import java.util.function.BiConsumer;
import java.util.function.Consumer;

/**
 * Controller JavaFX della scheda che rappresenta un ristorante in una lista.
 * <p>
 * Visualizza i dati essenziali del ristorante, inclusi nome, indirizzo,
 * valutazione, cucina, prezzo (fascia simbolica + intervallo reale) e
 * servizi disponibili.
 * </p>
 */
public class RistoranteItemController {

    @FXML private Label nameLabel;
    @FXML private Label ratingValueLabel;
    @FXML private Label addressLabel;
    @FXML private Label descriptionLabel;
    @FXML private Label metaLabel;
    @FXML private FlowPane cuisineTags;
    @FXML private Label deliveryTag;
    @FXML private Label bookingTag;
    @FXML private Button detailsButton;
    @FXML private Button editButton;
    @FXML private Button removeButton;

    private RistoranteDTO ristorante;
    private Consumer<RistoranteDTO> onDettagliAction;
    private BiConsumer<ActionEvent, RistoranteDTO> onModificaAction;
    private Consumer<RistoranteDTO> onRemoveFavoriteAction;

    /**
     * Popola la scheda con i dati del ristorante.
     *
     * @param ristorante ristorante da visualizzare
     */
    public void impostaRistorante(RistoranteDTO ristorante) {
        this.ristorante = ristorante;
        nameLabel.setText(ristorante.nome());
        addressLabel.setText(ristorante.indirizzo());
        if (descriptionLabel != null) {
            descriptionLabel.setText(ristorante.descrizione() == null || ristorante.descrizione().isBlank()
                    ? "Descrizione non disponibile."
                    : ristorante.descrizione().trim());
        }
        ratingValueLabel.setText(formattaRating(ristorante.mediaStelle()));
        CuisineTags.popola(cuisineTags, ristorante.tipologieCucina());
        metaLabel.setText(formattaMeta(ristorante.fasciaPrezzo()));

        aggiornaTag(deliveryTag, Boolean.TRUE.equals(ristorante.consegna()));
        aggiornaTag(bookingTag, Boolean.TRUE.equals(ristorante.prenotazioneOnline()));
    }

    /**
     * Imposta l'azione da eseguire quando viene richiesto di aprire i dettagli.
     */
    public void setOnDettagliAction(Consumer<RistoranteDTO> onDettagliAction) {
        this.onDettagliAction = onDettagliAction;
    }

    /**
     * Imposta l'azione di modifica e aggiorna la visibilità del relativo pulsante.
     */
    public void setOnModificaAction(BiConsumer<ActionEvent, RistoranteDTO> onModificaAction) {
        this.onModificaAction = onModificaAction;
        editButton.setVisible(onModificaAction != null);
        editButton.setManaged(onModificaAction != null);
    }

    /**
     * Imposta l'azione di rimozione dai preferiti.
     */
    public void setOnRemoveFavoriteAction(Consumer<RistoranteDTO> onRemoveFavoriteAction) {
        this.onRemoveFavoriteAction = onRemoveFavoriteAction;
        removeButton.setVisible(onRemoveFavoriteAction != null);
        removeButton.setManaged(onRemoveFavoriteAction != null);
    }

    @FXML
    private void dettagliCliccato(ActionEvent actionEvent) {
        if (ristorante == null) {
            return;
        }
        RistoranteSelezionato.impostaRistorante(ristorante);
        if (onDettagliAction != null) {
            onDettagliAction.accept(ristorante);
        }
        SceneManager.cambiaScena(actionEvent, "/org/uninsubria/theknife/client/views/Ristorante.fxml");
    }

    @FXML
    private void modificaCliccata(ActionEvent actionEvent) {
        if (ristorante != null && onModificaAction != null) {
            onModificaAction.accept(actionEvent, ristorante);
        }
    }

    @FXML
    private void rimuoviCliccato() {
        if (onRemoveFavoriteAction != null && ristorante != null) {
            onRemoveFavoriteAction.accept(ristorante);
        }
    }

    private void aggiornaTag(Label tagLabel, boolean visibile) {
        tagLabel.setVisible(visibile);
        tagLabel.setManaged(visibile);
    }

    private String formattaRating(Double mediaStelle) {
        if (mediaStelle == null) {
            return "N/D";
        }
        return String.format("%.1f", mediaStelle);
    }

    /**
     * Formatta la fascia simbolica di prezzo con l'intervallo reale corrispondente.
     */
    private String formattaMeta(String fasciaPrezzo) {
        if (fasciaPrezzo == null || fasciaPrezzo.isBlank()) {
            return "Prezzo n.d.";
        }
        int livello = FasciaPrezzo.livello(fasciaPrezzo);
        if (livello == 0) {
            return "Prezzo n.d.";
        }
        String simbolo = fasciaPrezzo.substring(0,
                fasciaPrezzo.offsetByCodePoints(0, 1));
        ConfiniPrezzo confini = FasciaPrezzo.confiniPerSimbolo(simbolo);
        double[] intv = confini.intervallo(livello);
        return fasciaPrezzo + "  ·  " + FasciaPrezzo.formattaIntervallo(intv[0], intv[1], simbolo);
    }
}
