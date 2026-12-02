/**
 * Autori: Thomas Riotto (matr. 760981, sede VA), Alessandro Tullo (matr. 760760, sede VA),
 * Giovanni Albé (matr. 760117, sede VA), Antonio Pesavento (matr. 759933, sede VA).
 */
package org.uninsubria.theknife.server.dao;

import org.uninsubria.theknife.common.dto.RistoranteDTO;
import org.uninsubria.theknife.server.config.DatabaseConfig;

import java.sql.*;
import java.util.ArrayList;
import java.util.List;

/**
 * DAO per la gestione delle associazioni tra utenti e ristoranti preferiti.
 * <p>
 * Delega a {@link RistoranteDAO} la costruzione della query base e il mapping
 * delle righe, eliminando la duplicazione della logica SQL.
 * </p>
 */
public class PreferitiDAO {

    private final RistoranteDAO ristoranteDAO = new RistoranteDAO();

    /**
     * Aggiunge un ristorante ai preferiti dell'utente.
     * Se l'associazione esiste già, non la duplica.
     */
    public boolean aggiungiPreferito(int idUtente, int idRistorante) throws SQLException {
        String sql = "INSERT INTO Preferiti (id_utente, id_ristorante) VALUES (?, ?) ON CONFLICT DO NOTHING";
        try (Connection conn = DatabaseConfig.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setInt(1, idUtente);
            stmt.setInt(2, idRistorante);
            return stmt.executeUpdate() > 0;
        }
    }

    /**
     * Rimuove un ristorante dai preferiti dell'utente.
     */
    public boolean rimuoviPreferito(int idUtente, int idRistorante) throws SQLException {
        String sql = "DELETE FROM Preferiti WHERE id_utente = ? AND id_ristorante = ?";
        try (Connection conn = DatabaseConfig.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setInt(1, idUtente);
            stmt.setInt(2, idRistorante);
            return stmt.executeUpdate() > 0;
        }
    }

    /**
     * Recupera i ristoranti preferiti dell'utente, ordinati per nome.
     * Riutilizza {@link RistoranteDAO#costruisciQueryBase()} per evitare
     * duplicazione della logica SQL.
     */
    public List<RistoranteDTO> ottieniPreferitiUtente(int idUtente) throws SQLException {
        List<RistoranteDTO> lista = new ArrayList<>();
        String sql = ristoranteDAO.costruisciQueryBase()
                + " JOIN Preferiti p ON r.id_ristorante = p.id_ristorante"
                + " WHERE p.id_utente = ? ORDER BY r.nome";

        try (Connection conn = DatabaseConfig.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setInt(1, idUtente);
            try (ResultSet rs = stmt.executeQuery()) {
                while (rs.next()) {
                    lista.add(ristoranteDAO.mappaResultSetRistorante(rs));
                }
            }
        }
        return lista;
    }
}