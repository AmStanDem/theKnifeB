# Manuale Tecnico — The Knife

**Autori:** Riotto Thomas (760981 VA); Tullo Alessandro (760760 VA); Albé Giovanni (760117 VA); Pesavento Antonio (759933 VA)

**Data:** 02/12/2026

**Versione documento:** 1.0

---

## Indice

1. [Architettura e Scelte Progettuali](#1-architettura-e-scelte-progettuali)
2. [Progettazione del Sistema — Diagrammi UML](#2-progettazione-del-sistema--diagrammi-uml)
3. [Progettazione del Database](#3-progettazione-del-database)
4. [Documentazione del Codice — JavaDoc](#4-documentazione-del-codice--javadoc)
5. [Setup Tecnico, Compilazione ed Esecuzione](#5-setup-tecnico-compilazione-ed-esecuzione)
6. [Limiti Tecnici della Soluzione Sviluppata](#6-limiti-tecnici-della-soluzione-sviluppata)
7. [Sitografia / Bibliografia](#7-sitografia--bibliografia)

---

## 1. Architettura e Scelte Progettuali

### 1.1 Scelte architetturali

#### 1.1.1 Architettura generale

Il sistema adotta un'architettura **distribuita a più componenti**, organizzata su quattro livelli:

- **Client**: applicazione desktop **JavaFX 21.0.2**, che realizza l'interfaccia grafica e incapsula la logica di presentazione;
- **Server applicativo**: servizi Java esposti tramite **Java RMI**, che realizzano la logica di business e l'accesso ai dati;
- **Database**: **PostgreSQL 16** con estensione **PostGIS** (geometrie e indici geografici);
- **Repository**: build **Maven multi-modulo** con tre moduli (`common`, `server`, `client`).

```text
        +-------------------+          +-------------------+
        |  Client JavaFX    |          |  Server (Java)    |
        |  (MVC + RMI stub) |  <---->  |  Servizi + DAO    |
        +-------------------+  Java    +-------------------+
                                RMI              |
                                                 | JDBC / HikariCP
                                                 v
                                     +-----------------------+
                                     | PostgreSQL + PostGIS  |
                                     +-----------------------+
```

**Motivazione della scelta.** Rispetto a un'architettura **REST** o a un **monolite**, RMI è stato scelto perché:

- è una tecnologia **nativa del linguaggio Java** e si integra direttamente con la tipizzazione forte dei DTO, senza necessità di serializzazione manuale (JSON/XML) né di un framework web aggiuntivo;
- consente **chiamate a metodo remoto trasparenti** (invocazioni come se fossero locali) e il **passaggio di oggetti serializzabili** complessi (liste, DTO);
- supporta nativamente il pattern **Observer distribuito**: il server può invocare callback sui client per propagare gli aggiornamenti in tempo reale, requisito del progetto (notifica delle modifiche alle viste sottoscritte);
- richiede un'infrastruttura più leggera di un server HTTP/REST per un'applicazione desktop destinata a girare in una rete locale (laboratorio universitario).

Il modello distribuito separa inoltre **presentazione** (client) e **logica/dati** (server), permettendo di:
- modificare l'interfaccia senza toccare il server;
- centralizzare le regole di validazione e di sicurezza sul server (fonte autorevole);
- far puntare più client allo stesso server e allo stesso database.

#### 1.1.2 Moduli Maven

| Modulo | Artifact | Responsabilità |
|---|---|---|
| `common` | `theknife-common` | DTO, eccezioni applicative e contratto RMI (`ITheKnifeServer`) condivisi fra client e server |
| `server` | `theknife-server` | Servizi, DAO, configurazione database, RMI, migrazioni Flyway, import dataset |
| `client` | `theknife-client` | Applicazione JavaFX: controller FXML, util, componenti, risorse (viste, stili, immagini) |

Il modulo padre `theknife-parent` (packaging `pom`) definisce la versione `1.0-SNAPSHOT`, la `maven.compiler.release=21` e le versioni delle dipendenze. **Client e server dipendono da `common` ma non dipendono direttamente l'uno dall'altro**: l'unico punto di contatto è il contratto RMI.

#### 1.1.3 Comunicazione client-server

Componenti principali:

| Componente | Modulo | Ruolo |
|---|---|---|
| `ITheKnifeServer` | common | Interfaccia `Remote` (Facade) che espone tutti i casi d'uso |
| `TheKnifeServerImpl` | server | Implementazione del contratto; delega ai servizi |
| `RemoteObserver` | common | Interfaccia `Remote` di callback per il client |
| `RemoteSubscriptionManager` | server | Gestisce le sottoscrizioni e distribuisce gli eventi |
| `SubscriptionTopic` | common | Ambiti di sottoscrizione (`RISTORANTE`, `UTENTE`, `CATALOGO`) |
| `DataChangedEvent` | common | Evento serializzabile con tipo di modifica e istante |
| `ServerConnection` | client | Punto di accesso unico allo stub RMI |
| `RemoteRefreshManager` | client | Gestore singleton delle sottoscrizioni lato client |

**Registry RMI e porte.** All'avvio, `MainServer` crea (o riusa) un registro RMI locale tramite `LocateRegistry.createRegistry(portaRmi)`. La porta predefinita è **1099**; può essere ridefinita dalla proprietà `RMI_PORT` nel file `.env`. Il servizio viene pubblicato nel registro con il nome logico **`TheKnifeServer`**:

```java
TheKnifeServerImpl servizioServer = new TheKnifeServerImpl();
ITheKnifeServer stub = (ITheKnifeServer) UnicastRemoteObject.exportObject(servizioServer, 0);
registro.rebind("TheKnifeServer", stub);
```

Il client, tramite `ServerConnection.ottieniServer()`, esegue `LocateRegistry.getRegistry(host, porta)` e `lookup("TheKnifeServer")`, memorizzando lo stub in un **`volatile`** riutilizzato fino a invalidazione.

**Chiamate sincrone.** Tutti i casi d'uso (`accedi`, `registrazione`, `cercaRistorantePaginato`, `aggiungiRecensione`, …) sono invocazioni **RMI sincrone**: il client si blocca fino alla risposta. Per non bloccare il thread grafico JavaFX, il client esegue le chiamate su **thread virtuali** (`Thread.startVirtualThread`) e aggiorna la UI con `Platform.runLater`.

**Sottoscrizioni e propagazione degli aggiornamenti.**

1. Il client sottoscrive un `RemoteObserver` (realizzato da `RemoteRefreshManager.OsservatoreClient`, che estende `UnicastRemoteObject`) tramite `sottoscrivi(ambito, idDestinazione, osservatore)`, ricevendo un `UUID` di sottoscrizione.
2. Quando un servizio modifica i dati, chiama `RemoteSubscriptionManager.pubblica(idRistorante, idUtente, tipo)`.
3. Il manager valuta ogni sottoscrizione con `corrisponde(...)`:
   - `CATALOGO` → eventi con `idRistorante != null`, esclusi i `PREFERITI_MODIFICATI`;
   - `RISTORANTE` → eventi il cui `idRistorante` coincide con la destinazione;
   - `UTENTE` → eventi il cui `idUtente` coincide con la destinazione.
4. Le notifiche sono **asincrone**: vengono accodate su un `Executors.newVirtualThreadPerTaskExecutor()`, così il server non blocca il chiamante.
5. Se il callback remoto lancia `RemoteException` (client disconnesso), la sottoscrizione viene rimossa automaticamente.

I tipi di evento (`DataChangedEvent.ChangeType`) sono: `RISTORANTE_MODIFICATO`, `RECENSIONE_CREATA`, `RECENSIONE_MODIFICATA`, `RECENSIONE_ELIMINATA`, `RISPOSTA_RECENSIONE_MODIFICATA`, `PREFERITI_MODIFICATI`, `UTENTE_MODIFICATO`.

**Lock di istanza.** `MainServer` acquisisce un lock esclusivo su un file in `java.io.tmpdir` (`theknife-server.lock`, via `FileChannel.tryLock()`), impedendo l'avvio di due istanze dello stesso server.

#### 1.1.4 Architettura dei dati

Il flusso dei dati attraversa in modo unidirezionale i livelli, con DTO come contratto di trasferimento:

```text
Vista JavaFX (FXML)
   -> Controller (client.controller)
   -> ServerConnection (stub RMI)
      --[ RMI ]--> TheKnifeServerImpl
                      -> Service (logica applicativa + validazione)
                         -> DAO (SQL, JDBC)
                            -> PostgreSQL (+ PostGIS)
```

- La **vista** (FXML) è dichiarativa; il controller sincronizza i controlli con i dati.
- I **DTO** (`RistoranteDTO`, `UtenteDTO`, `RecensioneDTO`, …) sono `record` serializzabili: sono l'unico formato scambiato via RMI e isolano il modello SQL verso l'esterno.
- I **Service** applicano le regole di dominio (validazione, autorizzazione, prevenzione duplicati, locking ottimistico) e pubblicano gli eventi.
- I **DAO** traducono le operazioni in SQL parametrizzato e mappano i `ResultSet` in DTO.
- Il **database** mantiene l'integrità tramite vincoli, chiavi esterne, indici e migrazioni versionate.

### 1.2 Strutture dati utilizzate

Le strutture dati principali del progetto e la loro motivazione:

| Struttura | Responsabilità | Motivazione |
|---|---|---|
| `RistoranteDTO` | Trasferimento dati ristorante | Separazione dal modello SQL; serializzabile via RMI |
| `UtenteDTO` (+ enum `RuoloUtente`) | Dati e ruolo utente | Incapsulamento dei dati remoti, tipizzazione del ruolo |
| `RecensioneDTO` | Recensione e risposta del gestore | Supporto alle operazioni RMI e al locking ottimistico (`versione`) |
| `PaginaRistorantiDTO` | Risultati paginati | Riduzione dei dati trasferiti e indicatore di pagina successiva |
| `FiltriRicercaDTO` | Criteri di ricerca (forma "puntuale") | Gestione unificata dei filtri con validazione nel costruttore |
| `RicercaRistorantiPaginaDTO` | Criteri + paginazione | Ricerca geografica paginata e validazione dei parametri |
| `RiepilogoRecensioniDTO` | Media e numero recensioni | Aggregato compatto per la UI |
| `DataChangedEvent` | Evento di modifica | Comunicazione Observer client-server |
| `FasciaPrezzo.ConfiniPrezzo` | Intervalli di prezzo per fascia | Calcolo degli intervalli monetari per nazione/valuta |

Strutture dati Java utilizzate internamente:

- **`List<T>`** — collezioni di risultati (ristoranti, recensioni, preferiti, tipologie), costruite come liste non modificabili quando condivise (`List.copyOf`).
- **`Map<K,V>`** — `Map.ofEntries`/`HashMap` per le soglie di prezzo per nazione e per simbolo, e per la mappa nome-nazione → codice ISO; `ConcurrentHashMap` per le sottoscrizioni RMI (accesso concorrente).
- **`Set<T>`** — insiemi di Paesi per il coefficiente economico della stima prezzi (`PrezzoDatasetEstimator`).
- **`ObservableList` (JavaFX)** — collezioni osservabili usate dai controlli (`ComboBox`, `FlowPane`) per aggiornare automaticamente la UI.
- **Liste unite (strutture 1:N)** — le tipologie di cucina di un ristorante sono trasportate come `List<String>` denormalizzata e ricostruita lato server con `STRING_AGG`.
- **Code asincrone** — `ExecutorService` con virtual thread per le notifiche RMI.

### 1.3 Scelte algoritmiche

#### 1.3.1 Ricerca dei ristoranti

La ricerca è realizzata da `RistoranteDAO.cercaConFiltri` (ricerca "puntuale") e `RistoranteDAO.cercaPagina` (ricerca paginata), che condividono una **query base** (`costruisciQueryBase`):

```sql
SELECT r.*, COALESCE(rec_stat.media_stelle, 0.0) AS media_stelle,
       cucine.tipologie_cucina
FROM RistorantiTheKnife r
LEFT JOIN LATERAL (SELECT AVG(rec.valutazione) AS media_stelle
                   FROM Recensioni rec WHERE rec.id_ristorante = r.id_ristorante) rec_stat ON TRUE
LEFT JOIN LATERAL (SELECT STRING_AGG(DISTINCT tc.nome, ',') AS tipologie_cucina
                   FROM Ristoranti_Tipologie rt
                   JOIN Tipologia_Cucina tc ON rt.id_tipologia = tc.id_tipologia
                   WHERE rt.id_ristorante = r.id_ristorante) cucine ON TRUE
```

**Costruzione dinamica dei filtri.** I filtri valorizzati vengono concatenati alla clausola `WHERE 1=1` e i valori sono raccolti in una `List<Object>` per il binding posizionale:

- **locazione testuale** → `LOWER(nazione) LIKE ? OR LOWER(citta) LIKE ?` (pattern `%...%`);
- **geografica** → `ST_DWithin(...)`, per sfruttare l'indice GiST;
- **cucina** → sotto-query `IN (SELECT ... WHERE LOWER(tc.nome) LIKE ?)`;
- **prezzo** → confronto sul **numero di simboli** della fascia (`char_length(r.fascia_prezzo)`), non sul valore monetario;
- **servizi** → `delivery = TRUE`, `booking_online = TRUE`;
- **valutazione minima** → `COALESCE(rec_stat.media_stelle, 0.0) >= ?`.

**Filtri vuoti.** Ogni condizione è preceduta da una verifica di presenza (`!= null`, `!isBlank()`), quindi i filtri non valorizzati non aggiungono clausole né parametri; la ricerca senza filtri restituisce il catalogo ordinato per nome.

**Paginazione.** `cercaPagina` usa la tecnica del **limite+1**: richiede `LIMIT ? OFFSET ?` con `limite+1` righe; se ne arrivano più di `limite`, imposta `ciSonoAltri = true` e rimuove l'ultima. Evita una seconda query di conteggio mantenendo la complessità O(limite).

**Ordinamento.** Se sono presenti coordinate, l'ordinamento è per **distanza crescente** (`ORDER BY ST_Distance(...) ASC`); altrimenti per **nome** (`ORDER BY r.nome ASC`).

**Complessità attesa.** Con gli indici GIN trigram (su `nome`, `indirizzo`, `citta`, `nazione`, `Tipologia_Cucina.nome`) e l'indice GiST spaziale, i predicati di filtro sono indicizzati; l'aggregazione della media stelle è delegata a un `LATERAL` per ristorante (O(R·log N) sull'indice `idx_recensioni_ristorante_valutazione`). La scansione dei risultati è O(k) per pagina di k elementi.

#### 1.3.2 Ricerca geografica

Componenti coinvolti: `AutocompleteLuoghi`, `GeocodingService`, `LuogoInput`, `SelettoreLuogoDialog`.

- **Geocodifica.** `GeocodingService` interroga il servizio **Nominatim di OpenStreetMap** (endpoint `/search` per il completamento automatico, `/reverse` per risalire da coordinate a luogo) con `accept-language=it` e `addressdetails=1`.
- **Coordinate.** Ogni luogo è rappresentato dal record `GeocodingService.Luogo` (etichetta, indirizzo, località, nazione, **codice ISO alpha-2**, latitudine, longitudine), con validazione nel costruttore canonico (lat ∈ [-90, 90], lon ∈ [-180, 180], codice nazione su 2 lettere).
- **Distanze.** Il filtro geografico usa PostGIS: `ST_DWithin(ST_SetSRID(ST_MakePoint(lon, lat),4326)::geography, punto_rif, raggio_m)`. La distanza di ordinamento usa `ST_Distance` sullo stesso tipo `geography`, quindi in **metri**; il raggio in km è convertito moltiplicando per 1000.
- **Indice spaziale.** `idx_ristoranti_posizione_gist` è un indice **GiST** su `geography`, che rende efficiente `ST_DWithin`.
- **Rate limiting.** `GeocodingService.attendiLimiteNominatim()` impone almeno **1 secondo** fra richieste consecutive (sincronizzato), rispettando la policy d'uso di Nominatim.
- **Luoghi non riconosciuti.** Se la geocodifica non trova risultati, l'utente riceve un messaggio e può ripetere; la risalita a coordinate non valide non è ammessa (validazioni a monte e a valle). La valuta delle fasce di prezzo è determinata dal **codice nazione** del luogo; se non disponibile, si usa un simbolo di fallback e, sui ristoranti già salvati, un meccanismo di ricostruzione dal nome della nazione.

#### 1.3.3 Stima dei prezzi

Il dataset Michelin contiene una colonna `Price` espressa con **simboli di valuta** (es. `€€`, `$$`). La fascia è normalizzata da `FasciaPrezzo` (1–4 simboli uguali; `*` = qualsiasi) e, dove serve un valore numerico, stimata da `PrezzoDatasetEstimator`.

La stima (`stimaInEuro`) si basa su:

- **numero di simboli** → fascia (`tier` 1–4) con intervalli base `[12–25]`, `[25–50]`, `[50–80]`, `[80–160]` €;
- **coefficiente del costo della vita** per Paese: `1.45` (molto alto), `1.20` (alto), `0.95` (moderato), `0.75` (medio-basso), `0.55` (basso), `1.00` (default);
- **variazione deterministica**: un hash stabile di `nome|indirizzo|nazione` produce una posizione nella fascia (`0.35 … 0.65`), così la stessa coppia ristorante/indirizzo ottiene sempre lo stesso valore, ma ristoranti diversi si distribuiscono nell'intervallo;
- **trattamento dei valori non validi**: se la fascia è nulla o non valida (`tier == 0`) la stima restituisce `null`.

`CsvImporter` gestisce l'importazione massiva: crea **tabelle temporanee di staging**, carica in **batch da 1000**, normalizza telefoni (notazione scientifica → cifre), URL (schemi malformati → `https://`), e la colonna `Location` (città-stato, alias di Paese). L'import è **idempotente**: se i dati sono già presenti, aggiorna fasce e contatti mancanti invece di reinserire.

#### 1.3.4 Concorrenza

- **Prevenzione delle azioni duplicate.** I vincoli di unicità a livello di schema sono la fonte di verità:
  - `Preferiti`: chiave primaria `(id_utente, id_ristorante)`;
  - `Recensioni`: vincolo `uq_recensione_unica (id_utente, id_ristorante)`.

  In caso di violazione (`SQLState 23505`), il DAO intercetta e restituisce `false`, e il servizio traduce in `AzioneDuplicataException`/`RistoranteNonTrovatoException`.
- **Locking ottimistico delle recensioni.** La tabella `Recensioni` ha una colonna `versione`. La modifica è condizionata al valore atteso:

  ```sql
  UPDATE Recensioni
  SET valutazione = ?, testo = ?, data_modifica = CURRENT_TIMESTAMP, versione = versione + 1
  WHERE id_recensione = ? AND id_utente = ? AND versione = ?
  RETURNING id_ristorante
  ```

  Se il numero di righe aggiornate è 0, il DAO distingue due casi con una `EXISTS`: se la recensione **esiste** (ma con versione diversa) si genera `ModificaObsoletaException`; se **non esiste** `RecensioneNonTrovataException`.
- **Gestione dei conflitti.** L'applicativo espone esiti distinti e messaggi chiari: "modificata da un altro client, ricarica" per l'obsolescenza; messaggi dedicati per entità non più esistenti (es. ristorante eliminato mentre era aperto il form di modifica).
- **Eccezioni applicative.** Gerarchia con base `TheKnifeException`: `AzioneDuplicataException`, `CredenzialiErrateException`, `DatiMancantiException`, `ModificaObsoletaException`, `OperazioneNonConsentitaException`, `RecensioneNonTrovataException`, `RistoranteNonTrovatoException`, `SistemaIndisponibileException`, `UtenteGiaEsistenteException`. Le eccezioni applicative sono distinte da `RemoteException` (errore di trasporto), così il client può mostrare messaggi corretti.
- **Propagazione degli aggiornamenti.** Ogni mutazione pubblica un evento (`pubblica`) notificato in modo asincrono ai client sottoscritti, che ricaricano i dati interessati.
- **Test di concorrenza.** `RmiConcurrencyHarness` (modulo server, ambito `test`) avvia due "client" concorrenti su una `CyclicBarrier` e verifica: un solo successo su due `aggiungiPreferito`, un solo successo su due `aggiungiRecensione`, e un solo successo + un `ModificaObsoleta` su due modifiche concorrenti della stessa recensione, con versione finale attesa.

### 1.4 Design pattern adottati

#### 1.4.1 MVC / separazione presentazione-logica

- **Vista**: file `.fxml` in `client/src/main/resources/.../views`.
- **Controller**: package `org.uninsubria.theknife.client.controller` (uno per vista).
- **Modello/DTO**: package `org.uninsubria.theknife.common.dto`.

Vantaggio: separazione fra interfaccia dichiarativa e logica; i controller mediano fra vista e servizi remoti, senza contenere SQL.

#### 1.4.2 DAO (Data Access Object)

Ogni DAO incapsula l'accesso a una porzione di schema e traduce le righe in DTO.

| DAO | Responsabilità |
|---|---|
| `UtenteDAO` | Lettura, registrazione e aggiornamento utenti; recupero data corrente |
| `RistoranteDAO` | Persistenza, ricerca (puntuale e paginata), riepilogo recensioni |
| `RecensioneDAO` | Recensioni, aggiornamento ottimistico, risposte dei gestori |
| `PreferitiDAO` | Associazioni utente-ristorante preferite |

#### 1.4.3 Service Layer

I servizi racchiudono la logica applicativa e orchestrano i DAO e la pubblicazione degli eventi:

- `UtenteService` — autenticazione (BCrypt), registrazione, aggiornamento account;
- `RistoranteService` — validazione e gestione del catalogo ristoranti;
- `RecensioneService` — recensioni, locking ottimistico, risposte;
- `PreferitiService` — gestione dei preferiti.

#### 1.4.4 Observer

Il pattern **Observer distribuito** è realizzato da `RemoteObserver` (callback remoto), `RemoteSubscriptionManager` (subject lato server) e `RemoteRefreshManager` (subject/mediatore lato client). Gli **ambiti** (`SubscriptionTopic`) selezionano quali viste aggiornare dopo modifiche a ristoranti, recensioni, risposte, preferiti e account.

#### 1.4.5 Singleton e componenti condivisi

- `DatabaseConfig` — **holder statico** del pool HikariCP e del ciclo Flyway (inizializzazione `synchronized`, `volatile`).
- `ServerConnection` (client) — **utility statica** che memorizza lo stub RMI in un campo `volatile`.
- `SessioneUtente` (client) — **stato globale** dell'utente autenticato; al logout azzera anche gli stati condivisi collegati (`RistoranteSelezionato`, `RecensioneSelezionata`, `RecensioneDaRispondere`, `RicercaIniziale`).
- `SceneManager` (client) — **facade** di navigazione fra scene, gestione cronologia e dialoghi.
- `RemoteRefreshManager` (client) — singleton con doppio controllo `synchronized` (`ottieniIstanza`).
- `FasciaPrezzo` (common) — **utility** senza stato per la normalizzazione e la formattazione delle fasce di prezzo.

#### 1.4.6 Facade

`ITheKnifeServer` è una **Facade remota**: espone in un'unica interfaccia tutti i casi d'uso, nascondendo al client la suddivisione interna in `UtenteService`, `RistoranteService`, `RecensioneService` e `PreferitiService`.

#### 1.4.7 Codice significativo

**Classe/metodo:** `RecensioneDAO.modificaRecensione(int, int, String, double, int)`.
**Pattern applicato:** *Optimistic Locking* (concorrenza ottimistica).
**Motivazione:** evitare che due client sovrascrivano a vicenda la stessa recensione partendo da una copia obsoleta, senza ricorrere a lock pessimisti (che penalizzerebbero la concorrenza).

```java
String sql = """
        UPDATE Recensioni
        SET valutazione = ?, testo = ?, data_modifica = CURRENT_TIMESTAMP,
            versione = versione + 1
        WHERE id_recensione = ? AND id_utente = ? AND versione = ?
        RETURNING id_ristorante
        """;
```

**Flusso prima dell'esecuzione:** il client ha caricato una recensione con `versione = v` e ne invia la modifica con `versioneAttesa = v`.
**Flusso dopo l'esecuzione:**
- se nessun altro ha modificato la riga, la condizione `versione = v` è vera: la riga è aggiornata, `versione` diventa `v+1` e l'id del ristorante è restituito (`aggiornata=true`);
- se un altro client l'ha già modificata, la condizione è falsa: 0 righe aggiornate. Una `EXISTS` distingue "esiste ma versione diversa" (`ModificaObsoletaException`) da "non esiste" (`RecensioneNonTrovataException`).

---

## 2. Progettazione del Sistema — Diagrammi UML

> I diagrammi seguenti sono espressi in **Mermaid** (renderizzabili su GitHub/IDE) e costituiscono la versione testuale da convertire, se richiesto, in immagini per il documento finale.

### 2.1 Struttura statica ad alto livello

#### 2.1.1 Class Diagram

```mermaid
classDiagram
    namespace common {
        class ITheKnifeServer {
            <<interface>>
            +accedi(email, password)
            +registrazione(utente, password)
            +cercaRistorantePaginato(richiesta)
            +aggiungiRecensione(recensione, idRisto, idUtente)
            +sottoscrivi(ambito, idDest, obs)
        }
        class RemoteObserver { <<interface>> +datiCambiati(evento) }
        class RistoranteDTO
        class UtenteDTO
        class RecensioneDTO
        class FasciaPrezzo
    }
    namespace server {
        class TheKnifeServerImpl
        class UtenteService
        class RistoranteService
        class RecensioneService
        class PreferitiService
        class RemoteSubscriptionManager
        class UtenteDAO
        class RistoranteDAO
        class RecensioneDAO
        class PreferitiDAO
        class DatabaseConfig
    }
    namespace client {
        class AuthController
        class ListaRistorantiController
        class AreaRistoranteController
        class ServerConnection
        class RemoteRefreshManager
    }
    ITheKnifeServer <|.. TheKnifeServerImpl
    TheKnifeServerImpl --> UtenteService
    TheKnifeServerImpl --> RistoranteService
    TheKnifeServerImpl --> RecensioneService
    TheKnifeServerImpl --> PreferitiService
    TheKnifeServerImpl --> RemoteSubscriptionManager
    UtenteService --> UtenteDAO
    RistoranteService --> RistoranteDAO
    RecensioneService --> RecensioneDAO
    PreferitiService --> PreferitiDAO
    UtenteDAO --> DatabaseConfig
    RistoranteDAO --> DatabaseConfig
    RecensioneDAO --> DatabaseConfig
    PreferitiDAO --> DatabaseConfig
    ServerConnection ..> ITheKnifeServer : usa stub
    RemoteRefreshManager ..|> RemoteObserver
    RemoteRefreshManager ..> ServerConnection
    AuthController ..> ServerConnection
    ListaRistorantiController ..> ServerConnection
    AreaRistoranteController ..> ServerConnection
```

### 2.2 Struttura dinamica e interazioni

#### 2.2.1 Sequence Diagram — Login

```mermaid
sequenceDiagram
    actor U as Utente
    participant C as AuthController (JavaFX)
    participant SC as ServerConnection
    participant S as TheKnifeServerImpl
    participant US as UtenteService
    participant DAO as UtenteDAO
    participant DB as PostgreSQL
    U->>C: click "Accedi" (email, password)
    C->>SC: ottieniServer()
    SC-->>C: stub ITheKnifeServer
    C->>S: accedi(email, password)  [thread virtuale]
    S->>US: autentica(email, password)
    US->>DAO: trovaPerEmail(email)
    DAO->>DB: SELECT ... FROM Utenti WHERE email = ?
    DB-->>DAO: riga utente (hash)
    DAO-->>US: UtenteConHash
    US->>US: BCrypt.checkpw(password, hash)
    alt credenziali valide
        US-->>S: UtenteDTO
        S-->>C: UtenteDTO
        C->>C: Platform.runLater -> SessioneUtente.accedi + MainLayout
    else credenziali errate
        US-->>S: CredenzialiErrateException
        S-->>C: CredenzialiErrateException
        C->>C: mostra "Email o password non corretti"
    end
```

#### 2.2.2 Sequence Diagram — Ricerca

```mermaid
sequenceDiagram
    actor U as Utente
    participant C as ListaRistorantiController
    participant SC as ServerConnection
    participant S as TheKnifeServerImpl
    participant RS as RistoranteService
    participant DAO as RistoranteDAO
    participant DB as PostgreSQL+PostGIS
    U->>C: imposta filtri e località
    C->>SC: ottieniServer()
    C->>S: cercaRistorantePaginato(richiesta)
    S->>RS: cercaRistorantePaginato(richiesta)
    RS->>RS: valida località, coordinate, raggio
    RS->>DAO: cercaPagina(richiesta)
    DAO->>DB: SELECT ... WHERE <filtri> ORDER BY ST_Distance LIMIT ? OFFSET ?
    DB-->>DAO: righe (limite+1)
    DAO-->>RS: PaginaRistorantiDTO
    RS-->>S: PaginaRistorantiDTO
    S-->>C: PaginaRistorantiDTO
    C->>C: aggiorna lista (Platform.runLater)
```

#### 2.2.3 Sequence Diagram — Recensione (con locking ottimistico)

```mermaid
sequenceDiagram
    actor U as Cliente
    participant C as ScriviRecensioneController
    participant S as TheKnifeServerImpl
    participant RS as RecensioneService
    participant DAO as RecensioneDAO
    participant DB as PostgreSQL
    participant SUB as RemoteSubscriptionManager
    U->>C: salva recensione (testo, stelle, versioneAttesa)
    C->>S: modificaRecensione(idRec, idUtente, testo, stelle, versioneAttesa)
    S->>RS: modifica(...)
    RS->>RS: valida testo e valutazione (1..5, mezze stelle)
    RS->>DAO: modificaRecensione(..., versioneAttesa)
    DAO->>DB: UPDATE ... WHERE versione = ? RETURNING id_ristorante
    alt versione corrente = attesa
        DB-->>DAO: id_ristorante (riga aggiornata)
        DAO-->>RS: EsitoModifica(aggiornata=true)
        RS->>SUB: pubblica(idRisto, idUtente, RECENSIONE_MODIFICATA)
        SUB-->>C: notifica asincrona ai sottoscritti
        RS-->>C: OK
    else versione diversa
        DB-->>DAO: 0 righe
        DAO->>DB: EXISTS (id_recensione, id_utente)
        DB-->>DAO: true
        DAO-->>RS: EsitoModifica(aggiornata=false, esiste=true)
        RS-->>C: ModificaObsoletaException
        C->>U: "Recensione modificata altrove: ricarica"
    end
```

#### 2.2.4 Interaction Diagram (collaborazione)

Equivalente al sequence diagram 2.2.1, con enfasi sui legami:

```mermaid
flowchart LR
    U([Utente]) -->|email,password| AC[AuthController]
    AC -->|ottieniServer| SC[ServerConnection]
    SC -->|accedi| TS[TheKnifeServerImpl]
    TS -->|autentica| US[UtenteService]
    US -->|trovaPerEmail| DAO[UtenteDAO]
    DAO -->|SELECT| DB[(PostgreSQL)]
    US -.->|UtenteDTO| TS
    TS -.->|UtenteDTO| AC
```

#### 2.2.5 State Diagram

Ciclo di vita dei ruoli/sessione e delle sottoscrizioni:

```mermaid
stateDiagram-v2
    [*] --> Ospite
    Ospite --> Autenticato: login/registrazione riusciti
    Autenticato --> Ospite: logout
    state Autenticato {
        [*] --> Cliente
        Cliente --> Gestore: (ruolo deciso alla registrazione)
    }
```

Stati di una sottoscrizione:

```mermaid
stateDiagram-v2
    [*] --> Attiva: sottoscrivi(topic)
    Attiva --> Rimossa: annulla / disconnessione
    Rimossa --> [*]
```

Stati di una recensione rispetto alla modifica:

```mermaid
stateDiagram-v2
    [*] --> Modificabile: caricata con versione v
    Modificabile --> Aggiornata: UPDATE versione=v -> v+1
    Modificabile --> Obsoleta: versione != v
    Obsoleta --> Modificabile: ricarica dati
    Aggiornata --> [*]
```

---

## 3. Progettazione del Database

### 3.1 Documento di analisi dei requisiti ristrutturato

#### 3.1.1 Requisiti funzionali

- consultazione dei ristoranti (anche in modalità ospite);
- ricerca con filtri (testo, località, cucina, prezzo, valutazione, servizi);
- registrazione e accesso (clienti e gestori);
- gestione dei preferiti;
- inserimento, modifica ed eliminazione delle recensioni;
- gestione dei ristoranti da parte dei gestori (creazione, modifica, eliminazione);
- risposta dei gestori alle recensioni;
- notifica dei cambiamenti alle viste sottoscritte.

#### 3.1.2 Requisiti informativi

Informazioni effettivamente memorizzate:

- **utente** (anagrafica, credenziali protette, ruolo);
- **cliente** o **gestore** (specializzazione tramite il campo `ruolo`);
- **ristorante** (anagrafica, posizione geografica, fascia di prezzo, servizi, contatti);
- **recensione** (valutazione, testo, versione, date);
- **preferito** (associazione utente-ristorante);
- **risposta** (testo del gestore a una recensione);
- **luogo** (città/nazione e coordinate del ristorante);
- **tipologie di cucina** (catalogo e associazione N:M con i ristoranti).

#### 3.1.3 Requisiti non funzionali

- **Prestazioni**: ricerca tramite indici GIN trigram e indice spaziale GiST; paginazione; pool di connessioni HikariCP; import batch.
- **Integrità**: vincoli `NOT NULL`, `UNIQUE`, `CHECK`, chiavi esterne con `ON DELETE` coerenti; transazioni per le operazioni multi-tabella.
- **Sicurezza**: password memorizzate come **hash BCrypt** (work factor 12); la password in chiaro non è mai persistita né trasferita in risposta; ruoli controllati lato server.
- **Disponibilità**: notifiche asincrone che non bloccano il server; rimozione automatica delle sottoscrizioni dei client disconnessi; lock di istanza per evitare doppi server.
- **Portabilità**: JDK 21 multipiattaforma; JavaFX con native per Linux/Windows/macOS; database in container Docker.

### 3.2 Schema ER non ristrutturato

![DA INSERIRE: schema ER non ristrutturato]

Entità iniziali, attributi e relazioni emerse dall'analisi:

- **Utente** (id, email, password, nome, cognome, data_nascita, domicilio, **tipo**) — il tipo (cliente/gestore) è inizialmente un attributo.
- **Ristorante** (id, nome, indirizzo, **città**, **nazione**, prezzo, delivery, booking, telefono, sito, descrizione, coordinate).
- **Recensione** (id, voto, testo, data).
- **Preferito** (utente, ristorante, data).
- **Risposta** (recensione, gestore, testo, data).
- **Tipologia di cucina** — nel modello non ristrutturato compare come **attributo multivalore** del ristorante (es. lista di cucine come testo).

Relazioni e cardinalità:

- Utente (1) — (0..N) Recensione; Ristorante (1) — (0..N) Recensione;
- Utente (0..N) — (0..N) Ristorante (preferiti);
- Recensione (1) — (0..1) Risposta;
- Ristorante (0..N) — (0..1) cucina → **multivalore**.

Ridondanze ed elementi da normalizzare:

- città/nazione ripetute per ogni ristorante;
- attributo multivalore delle tipologie di cucina;
- derivazione del numero di stelle dalla media delle recensioni.

### 3.3 Schema ER ristrutturato

![DA INSERIRE: schema ER ristrutturato]

Interventi di ristrutturazione:

- **Normalizzazione** dell'attributo multivalore "tipologie di cucina" in `Tipologia_Cucina` + tabella ponte `Ristoranti_Tipologie` (relazione N:M).
- **Chiavi primarie surrogate** (`SERIAL`) per `Utenti`, `RistorantiTheKnife`, `Tipologia_Cucina`, `Recensioni`; **chiavi primarie composte** per le tabelle ponte (`Ristoranti_Tipologie`, `Preferiti`) e per `Risposte_Recensioni` (PK = `id_recensione`, relazione 1:1).
- **Chiavi esterne** con politiche di cancellazione coerenti:
  - `RistorantiTheKnife.id_gestore → Utenti.id_utente` (`ON DELETE RESTRICT`);
  - `Ristoranti_Tipologie.*` (`ON DELETE CASCADE`);
  - `Recensioni.*` (`ON DELETE CASCADE`);
  - `Risposte_Recensioni.*` (`id_recensione ON DELETE CASCADE`, `id_gestore ON DELETE RESTRICT`);
  - `Preferiti.*` (`ON DELETE CASCADE`).
- **Vincoli**: `CHECK` sul ruolo (`cliente`/`gestore`), sulla valutazione (`1..5` a passi di mezza stella), versione non negativa, unicità recensione per coppia utente-ristorante, fascia prezzo lunga 1–4 caratteri.
- **Indici**: GIN trigram su nome/indirizzo/città/nazione e sul nome delle tipologie; GiST spaziale sulla posizione; indici su chiavi esterne e su `(id_ristorante, valutazione)`.
- **Relazione molti-a-molti** realizzata esplicitamente: `Ristoranti_Tipologie` collega ristoranti e tipologie di cucina.

### 3.4 Documentazione dello schema

| Entità | Attributi principali | Chiave primaria | Relazioni |
|---|---|---|---|
| **Utenti** | id_utente, email (UQ), password, nome, cognome, data_nascita, domicilio, ruolo, data_registrazione | `id_utente` | Relazioni 1:N verso Ristoranti (gestore), Recensioni, Preferiti, Risposte |
| **RistorantiTheKnife** | id_ristorante, id_gestore, nome, indirizzo, citta, nazione, latitudine, longitudine, fascia_prezzo, delivery, booking_online, telefono, sito_web, descrizione, data_creazione | `id_ristorante` | N:1 Utenti (gestore); 1:N Recensioni, Preferiti; N:M Tipologia_Cucina |
| **Tipologia_Cucina** | id_tipologia, nome (UQ) | `id_tipologia` | N:M RistorantiTheKnife |
| **Ristoranti_Tipologie** | id_ristorante, id_tipologia | `(id_ristorante, id_tipologia)` | Ponte Ristoranti ↔ Tipologie |
| **Recensioni** | id_recensione, id_utente, id_ristorante, valutazione, testo, data_creazione, data_modifica, versione; UQ(id_utente, id_ristorante) | `id_recensione` | N:1 Utenti, Ristoranti; 1:1 Risposte |
| **Risposte_Recensioni** | id_recensione, id_gestore, testo, data_creazione | `id_recensione` | 1:1 Recensioni; N:1 Utenti (gestore) |
| **Preferiti** | id_utente, id_ristorante, data_aggiunta | `(id_utente, id_ristorante)` | Ponte Utenti ↔ Ristoranti |

**Vincoli di controllo rilevanti**

- `Utenti.chk_ruolo`: `ruolo IN ('cliente','gestore')`.
- `Recensioni.chk_valutazione`: `valutazione BETWEEN 1 AND 5 AND valutazione*2 = TRUNC(valutazione*2)`.
- `Recensioni.chk_recensioni_versione_non_negativa`: `versione >= 0`.
- `RistorantiTheKnife.chk_fascia_prezzo` (V4): `fascia_prezzo IS NULL OR char_length(fascia_prezzo) BETWEEN 1 AND 4`.

#### 3.4.1 Migrazioni Flyway

I file si trovano in `server/src/main/resources/db/migration/` e sono applicati automaticamente da Flyway all'avvio del server (`locations = classpath:db/migration`, `baselineOnMigrate = true`). Le migrazioni intermedie sviluppate durante il progetto sono state **consolidate** negli script correnti:

| Versione | File | Contenuto |
|---|---|---|
| V1 | `V1__createSchema.sql` | Creazione completa dello schema (tabelle, vincoli, estensioni `pg_trgm`/`postgis`, indici trigram + GiST). Consolida le evoluzioni dello schema pregresse. |
| V2 | `V2__seed_dati.sql` | Dati di prova: utenti demo (clienti e gestori, password `KnifeDemo2026!`), ristoranti, tipologie di cucina, relazioni N:M, recensioni, risposte e preferiti. |
| V3 | `V3__seed_fake_reviews.sql` | Generazione di recensioni e risposte fittizie aggiuntive, con vincolo di unicità rispettato e date distribuite. |
| V4 | `V4__symbolic_price_tiers.sql` | Introduzione della fascia di prezzo simbolica: aggiunta `fascia_prezzo`, migrazione da `prezzo_medio` a fascia, rimozione di `prezzo_medio`/`prezzo_stimato`, vincolo di lunghezza 1–4. |

### 3.5 Vincoli in linguaggio naturale

- l'email dell'utente è univoca;
- la password è memorizzata protetta (hash BCrypt), mai in chiaro;
- un utente può inserire un ristorante nei preferiti una sola volta;
- un cliente può lasciare una sola recensione per ristorante;
- il voto deve appartenere all'intervallo `1..5`, con passi di mezza stella;
- una recensione appartiene a un utente e a un ristorante;
- un ristoratore può rispondere solo alle recensioni dei propri ristoranti;
- una risposta appartiene a una sola recensione (relazione 1:1);
- un aggiornamento obsoleto di una recensione deve essere rifiutato (locking ottimistico);
- cancellazioni e aggiornamenti devono rispettare le chiavi esterne;
- le coordinate geografiche devono essere valide (lat ∈ [-90, 90], lon ∈ [-180, 180]);
- la fascia di prezzo, se presente, è composta da 1 a 4 simboli di valuta coerenti.
- le tipologie di cucina associate a un ristorante devono esistere nel catalogo.

---

## 4. Documentazione del Codice — JavaDoc

### 4.1 Generazione

Comando Maven (raccomandato, dalla radice):

```bash
mvn javadoc:javadoc
```

Comando diretto d'esempio (Unix, separatore `:`):

```bash
javadoc -d doc/javadoc \
  -sourcepath common/src/main/java:server/src/main/java:client/src/main/java \
  -subpackages org.uninsubria.theknife
```

Percorso HTML generato (con la configurazione di default del plugin): `target/site/apidocs/` (oppure `doc/javadoc/` usando il comando `javadoc` diretto). Su Windows separare i percorsi con `;`.

### 4.2 Package

Ogni package documenta la propria responsabilità con un commento descrittivo e, quando utile, riferimenti `@see`.

```java
/**
 * [Descrizione del package.]
 *
 * @author Riotto Thomas, Tullo Alessandro, Albé Giovanni, Pesavento Antonio
 * @see [Package o classe correlata]
 */
```

### 4.3 Classi e interfacce

```java
/**
 * [Descrizione della classe o interfaccia.]
 *
 * @author Riotto Thomas, Tullo Alessandro, Albé Giovanni, Pesavento Antonio
 * @see [Classe, interfaccia o package correlato]
 */
public class ClasseEsempio {
}
```

### 4.4 Attributi

```java
/**
 * <p>Indica [descrizione dell'attributo].</p>
 * <p>Valore rappresentato come <code>Tipo</code>.</p>
 */
private Tipo attributo;
```

### 4.5 Metodi

```java
/**
 * [Descrizione del metodo.]
 *
 * @param parametro descrizione del parametro
 * @return descrizione del valore restituito
 * @throws EccezioneDescrittiva se la precondizione non è soddisfatta
 */
public Tipo metodo(Tipo parametro) {
    // [Implementazione]
}
```

### 4.6 Linee guida

- documentare responsabilità e comportamento;
- usare `@author` nelle classi e interfacce;
- usare `@see` nei package e nelle API correlate;
- usare `<p>` per separare i paragrafi;
- usare `<code>` per tipi e identificatori;
- usare `@param` per ogni parametro;
- usare `@return` quando viene restituito un valore;
- usare `@throws` per ogni eccezione rilevante;
- usare `@deprecated` per API obsolete;
- evitare descrizioni che ripetono solo il nome del metodo.

---

## 5. Setup Tecnico, Compilazione ed Esecuzione

### 5.1 Requisiti tecnici

- **JDK 21** o successivo;
- **Maven 3.9** o successivo;
- **Docker Engine / Docker Desktop**;
- **PostgreSQL 16**;
- estensione **PostGIS**;
- **JavaFX 21.0.2**;
- **PostgreSQL JDBC Driver** 42.7.13;
- **HikariCP** 5.1.0;
- **Flyway** 12.11.0 (`flyway-core` + `flyway-database-postgresql`);
- **jBCrypt** 0.4;
- **ControlsFX** 11.2.1;
- **AtlantaFX** 2.1.0;
- **Apache Commons CSV** 1.14.1.

### 5.2 Configurazione ambiente

Copiare il template:

```bash
cp .env.example .env
```

Su Windows PowerShell:

```powershell
Copy-Item .env.example .env
```

Contenuto del template `.env.example`:

```properties
DB_HOST_PORT=5432
DB_USER=admin
DB_PASSWORD=admin
```

**Proprietà effettivamente lette dal server** (file `.env`, dalla directory di esecuzione):

- `DB_HOST_PORT` — porta host del database (usata solo come valore predefinito proposto a video);
- `RMI_PORT` — porta del registro RMI (default `1099`).

> ⚠️ **Nota di accuratezza.** Allo stato attuale `MainServer` legge da `.env` solo `DB_HOST_PORT` e `RMI_PORT`. I valori `DB_USER` e `DB_PASSWORD` presenti nel template **non vengono letti automaticamente**: host, porta, nome database, utente e password PostgreSQL sono **richiesti interattivamente all'avvio** (con default `localhost / 5432 / theknife / admin / admin`). Le variabili `THEKNIFE_*` sono usate esclusivamente dall'harness di test (vedi §5.8), non dal server.

### 5.3 Compilazione

Dalla directory radice:

```bash
mvn clean package
```

Risultati attesi nella cartella `bin/`:

- `bin/theknife-server.jar`;
- `bin/theknife-client-linux.jar`;
- `bin/theknife-client-windows.jar`;
- `bin/theknife-client-macos.jar`.

I JAR sono **fat/shaded**: includono le dipendenze e le librerie native JavaFX specifiche per piattaforma. Il client viene prodotto in tre varianti (una per sistema operativo) tramite il profilo Maven `client-distributions` (attivo di default); il server produce un unico JAR.

> ⚠️ Non ricompilare mentre client o server sono in esecuzione: i JAR in `bin/` vengono sovrascritti e l'istanza attiva può fallire. Chiudere le applicazioni prima di `mvn package`.

### 5.4 Avvio del database

```bash
docker compose up -d db
```

Per usare una porta host diversa:

```bash
DB_HOST_PORT=5433 docker compose up -d db
```

Il container (`knife_db`) espone PostgreSQL 16 + PostGIS sulla porta `${DB_HOST_PORT:-5432}` e usa il volume persistente `knife_db_data`.

### 5.5 Avvio del server

Profilo Maven (esegue `MainServer` in fase `integration-test`):

```bash
mvn -pl server -am -Prun-server integration-test
```

Avvio diretto dal JAR:

```bash
java -jar bin/theknife-server.jar
```

Il server:

- acquisisce il lock di istanza (`theknife-server.lock` in `java.io.tmpdir`);
- legge `RMI_PORT` e `DB_HOST_PORT` da `.env` (se presente) e chiede i parametri database;
- applica le **migrazioni Flyway**;
- inizializza il pool **HikariCP** (massimo 10 connessioni, minimo 2 idle);
- importa il dataset Michelin se necessario (`CsvImporter.importaSeNecessario()`);
- avvia il **registro RMI** e vi registra `TheKnifeServer`;
- resta attivo fino alla terminazione (Ctrl+C), gestendo lo shutdown con un hook.

### 5.6 Avvio del client

Dai sorgenti (profilo `run-client`):

```bash
mvn -pl client -am -Prun-client process-classes
```

Avvio diretto (sostituire il JAR in base al sistema operativo):

```bash
java -jar bin/theknife-client-linux.jar
# oppure
java -jar bin/theknife-client-windows.jar
java -jar bin/theknife-client-macos.jar
```

Il launcher è `MainClient` (Application JavaFX), avviato tramite `AppLauncher`. Le opzioni JVM consigliate includono `--enable-native-access=javafx.graphics`.

### 5.7 JavaDoc

```bash
mvn javadoc:javadoc
# oppure
javadoc -d doc/javadoc \
  -sourcepath common/src/main/java:server/src/main/java:client/src/main/java \
  -subpackages org.uninsubria.theknife
```

Output HTML: `target/site/apidocs/` (Maven) o `doc/javadoc/` (comando diretto).

### 5.8 Test di concorrenza RMI

L'harness `RmiConcurrencyHarness` richiede un **database dedicato di test** e un server attivo. Configurare le variabili d'ambiente:

```properties
THEKNIFE_TEST_JDBC_URL=jdbc:postgresql://localhost:5432/theknife_test
THEKNIFE_TEST_DB_USER=admin
THEKNIFE_TEST_DB_PASSWORD=admin
THEKNIFE_RMI_HOST=localhost
THEKNIFE_RMI_PORT=1099
```

Esecuzione:

```bash
mvn -pl server -am -Pconcurrency-tests integration-test
```

L'harness **rifiuta** di eseguire se il nome del database non contiene `test`. Casi verificati:

- **preferito duplicato**: due `aggiungiPreferito` concorrenti → un successo e un duplicato (`AzioneDuplicataException`), una sola riga in `Preferiti`;
- **recensione duplicata**: due `aggiungiRecensione` concorrenti → un successo e un duplicato, una sola riga in `Recensioni`;
- **conflitto tra aggiornamenti**: due `modificaRecensione` concorrenti → un successo e una `ModificaObsoletaException`, con `versione` finale attesa pari a `1`;
- **comportamento di locking ottimistico**: verificato dal caso precedente;
- **eccezioni applicative**: distinzione fra duplicato, obsolescenza e non trovato.

---

## 6. Limiti Tecnici della Soluzione Sviluppata

- **Dipendenza da Docker e PostgreSQL/PostGIS**: l'ambiente richiede un container e l'estensione spaziale; non è previsto un fallback su altri DBMS.
- **Dipendenza da servizi esterni**: la geocodifica usa **Nominatim/OpenStreetMap**; senza rete il completamento automatico e la risoluzione delle località non funzionano (con rate-limit di 1 richiesta/secondo).
- **Copertura di test limitata**: esiste l'harness di concorrenza, ma non una suite completa di test unitari e di integrazione end-to-end.
- **Modifica concorrente dei ristoranti senza locking ottimistico**: il locking è implementato solo per le recensioni; per i ristoranti un'autorizzazione fallita in caso di cancellazione concorrente produce un messaggio dedicato, ma non una versione verificata dei dati.
- **Classificazione del prezzo dal dataset**: la stima numerica è **euristica e non verificata** (coefficienti per Paese fissi), e la fascia simbolica riflette i simboli originali del dataset.
- **Validazione del dataset**: la pulizia è affidata a script esterni/import; restano possibili incoerenze nei nomi dei Paesi e nelle località.
- **Denormalizzazioni residue**: il numero di stelle è calcolato come media a runtime (aggregazione `LATERAL`), con costo crescente al crescere delle recensioni.
- **Distribuzione per sistema operativo**: il client richiede JAR separati per Linux/Windows/macOS (dipendenze native JavaFX), con dimensione dei JAR elevata.
- **Configurazione parzialmente interattiva**: i parametri database sono chiesti a video e non letti dal file `.env` (solo `DB_HOST_PORT` e `RMI_PORT` sono usati), rendendo meno agevole l'avvio automatizzato.
- **Notifiche RMI semplificate**: non è previsto un meccanismo di *riprova* o *heartbeat*; un client disconnesso viene semplicemente rimosso dalle sottoscrizioni.
- **Mancanza di autenticazione del canale RMI**: il trasporto non è cifrato; adeguato per una rete locale d'esame, non per esposizione pubblica.

---

## 7. Sitografia / Bibliografia

### 7.1 Risorse web

- Oracle. *Java 21 Documentation*. URL: <https://docs.oracle.com/en/java/javase/21/>. Ultimo accesso: 02/12/2026.
- OpenJFX. *JavaFX 21 Documentation*. URL: <https://openjfx.io/>. Ultimo accesso: 02/12/2026.
- Apache Maven. *Maven Documentation*. URL: <https://maven.apache.org/guides/>. Ultimo accesso: 02/12/2026.
- PostgreSQL. *PostgreSQL 16 Documentation*. URL: <https://www.postgresql.org/docs/16/>. Ultimo accesso: 02/12/2026.
- Flyway. *Flyway Documentation*. URL: <https://documentation.red-gate.com/fd>. Ultimo accesso: 02/12/2026.
- HikariCP. *HikariCP Documentation*. URL: <https://github.com/brettwooldridge/HikariCP>. Ultimo accesso: 02/12/2026.
- PostGIS. *PostGIS Documentation*. URL: <https://postgis.net/documentation/>. Ultimo accesso: 02/12/2026.
- Oracle. *Java RMI Documentation*. URL: <https://docs.oracle.com/javase/tutorial/rmi/>. Ultimo accesso: 02/12/2026.
- OpenStreetMap Foundation. *Nominatim Documentation*. URL: <https://nominatim.org/release-docs/latest/>. Ultimo accesso: 02/12/2026.
- Mindrot. *jBCrypt*. URL: <https://github.com/jeremyh/jBCrypt>. Ultimo accesso: 02/12/2026.
- ControlsFX. *ControlsFX Documentation*. URL: <https://controlsfx.github.io/>. Ultimo accesso: 02/12/2026.
- mkpaz. *AtlantaFX*. URL: <https://github.com/mkpaz/atlantafx>. Ultimo accesso: 02/12/2026.

### 7.2 Pubblicazioni tecniche

- Gamma, E.; Helm, R.; Johnson, R.; Vlissides, J. *Design Patterns: Elements of Reusable Object-Oriented Software*. Addison-Wesley, 1994. ISBN 978-0-201-63361-0.
- Fowler, M. *Patterns of Enterprise Application Architecture*. Addison-Wesley, 2002. ISBN 978-0-321-12742-6.
- OWASP Foundation. *Password Storage Cheat Sheet*. Ultimo accesso: 02/12/2026.

---

*Nota: le sezioni contrassegnate con immagini (`[DA INSERIRE]`) richiedono la conversione dei diagrammi Mermaid (Sezione 2) e degli schemi ER in figure per la versione impaginata finale.*
