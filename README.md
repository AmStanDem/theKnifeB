<div align="center">
  <img src="long_logo.png" alt="Anteprima Logo" title="logo" width="600" />
</div>

<br />

<div align="center">

![Java](https://img.shields.io/badge/Java-21-orange?logo=openjdk&logoColor=white)
![JavaFX](https://img.shields.io/badge/JavaFX-21.0.2-blue)
![Maven](https://img.shields.io/badge/build-Maven-C71A36?logo=apachemaven&logoColor=white)
![PostgreSQL](https://img.shields.io/badge/PostgreSQL-16-4169E1?logo=postgresql&logoColor=white)
![PostGIS](https://img.shields.io/badge/PostGIS-3.4-336791?logo=postgis&logoColor=white)
![Docker](https://img.shields.io/badge/Docker-Compose-2496ED?logo=docker&logoColor=white)
![License](https://img.shields.io/badge/license-MIT-green)

</div>

**Breve descrizione**: Questo è il progetto "theknife.TheKnife", un clone della famosa app TheFork come esercizio universitario (Laboratorio B).

---

## 📌 **Indice**

1. [Introduzione](#-introduzione)
2. [Funzionalità](#-funzionalità)
3. [Tecnologie](#-tecnologie)
4. [Installazione](#%EF%B8%8F-installazione)
5. [Utilizzo](#%EF%B8%8F-utilizzo)
6. [Autori](#-autori)
7. [Licenza](#-licenza)

---

## 📜 **Introduzione**

theknife.TheKnife è una piattaforma multifunzione che ha lo scopo di mettere in contatto clienti e ristoratori in modo intuitivo. Da un lato offre agli utenti la possibilità di scoprire ristoranti in tutto il mondo e selezionarli in base al luogo, alla tipologia culinaria, alla fascia di prezzo, e alla possibilità o meno di prenotare un tavolo o di ordinare da asporto. Dall’altro consente ai ristoratori di promuovere la propria attività o la propria catena di ristoranti inserendo le informazioni essenziali, ricevendo recensioni e dialogando direttamente con la clientela attraverso risposte pubbliche, favorendo così visibilità e miglioramento del servizio.

Il sistema è un'applicazione **desktop distribuita** composta da un client **JavaFX** e da un server **Java** che comunicano tramite **Java RMI**, con persistenza su **PostgreSQL + PostGIS**.

---

## ✨ **Funzionalità**

1. Modalità guest per permettere all'utente di visualizzare ristoranti vicini senza doversi registrare/login;
2. Una volta registrato, il cliente potrà mettere nella lista dei preferiti i ristoranti che gli sono piaciuti;
3. Il cliente può inserire recensioni e valutare i ristoranti e, in futuro, modificare o rimuovere le sue recensioni;
4. Il ristoratore può comodamente visualizzare tutte le recensioni e le medie di stelle dei suoi ristoranti;
5. Il ristoratore può rispondere alle recensioni lasciate dai clienti dei suoi ristoranti.

---

## 🧰 **Tecnologie**

| Ambito | Tecnologia | Versione |
|--------|-----------|----------|
| Linguaggio | Java | 21 |
| Interfaccia grafica | JavaFX | 21.0.2 |
| Componenti UI | ControlsFX | 11.2.1 |
| Tema grafico | AtlantaFX | 2.1.0 |
| Build | Maven (reactor multi-modulo) | 3.9+ |
| Persistenza | PostgreSQL + PostGIS | 16 / 3.4 |
| Connection pool | HikariCP | 5.1.0 |
| Migrazioni | Flyway | 12.11.0 |
| Driver JDBC | PostgreSQL JDBC | 42.7.13 |
| Hash password | jBCrypt | 0.4 |
| Import dataset | Apache Commons CSV | 1.14.1 |
| Comunicazione | Java RMI | — |
| Container | Docker / Docker Compose | — |

---

## ⚙️ **Installazione**

### Requisiti

- JDK 21 o successivo
- Maven 3.9 o successivo
- PostgreSQL 16 con estensione PostGIS

### Struttura Maven e build

Il repository è un reactor Maven composto da tre moduli:

- `common`: DTO, eccezioni e interfaccia RMI condivisi
- `server`: servizi, DAO, implementazione RMI e migrazioni database
- `client`: interfaccia JavaFX, FXML, CSS e immagini

Le classi sono contenute nel namespace `org.uninsubria.theknife`. Il client e il server dipendono entrambi da `common`, senza dipendenze reciproche.

Dalla directory radice:

```sh
mvn clean package
```

Una singola build genera `bin/theknife-server.jar` e i JAR client per Linux, Windows
e macOS (`bin/theknife-client-linux.jar`, `bin/theknife-client-windows.jar` e
`bin/theknife-client-macos.jar`). Ogni JAR JavaFX include le librerie native della
rispettiva piattaforma: distribuisci a ogni compagno il file corrispondente al suo
sistema operativo.

### Aggiornamento tra client

Le viste di dettaglio ristorante, ricerca, ristoranti del gestore, preferiti e
recensioni personali usano callback RMI per ricevere notifiche di invalidazione
dopo modifiche a recensioni, risposte, ristoranti o preferiti. Ogni vista ricarica
i dati dal server; le sottoscrizioni vengono rimosse quando la vista viene chiusa.
Non viene eseguito polling periodico.

### Database e avvio del serverTK

PostgreSQL nel container ascolta sulla porta interna `5432`, la sua porta predefinita. Compose la pubblica sull'host usando `DB_HOST_PORT`, anch'essa predefinita a `5432`. Se la porta host è già occupata da un PostgreSQL locale, imposta per esempio `DB_HOST_PORT=5433` in `.env`; copia `.env.example` in `.env` e avvia il database con `docker compose up -d db`. Non modificare la porta interna `5432`.

Per avviare i processi da Maven, usa due terminali dalla directory radice. Nel primo:

```sh
mvn -pl server -am -Prun-server integration-test
```

Il server applica le migrazioni, chiede i parametri del database e resta in ascolto.
Rimane attivo finché non interrompi Maven con `Ctrl+C`. Nel secondo avvia il client:

```sh
mvn -pl client -am -Prun-client process-classes
```

Il profilo `run-client` usa le librerie JavaFX native della piattaforma corrente
e avvia il client dai sorgenti; non esegue le fasi di packaging dei JAR.
La build multipiattaforma dei JAR resta disponibile con `mvn clean package`.

In alternativa, dopo la build puoi avviare i JAR con `java -jar`: prima il server e
poi il client Linux o Windows corrispondente. Premi Invio per accettare i valori
predefiniti. Se scegli una porta diversa nel prompt, configura la stessa
`DB_HOST_PORT` in `.env` e riavvia Compose prima di connettere il server.

### Account dimostrativi

Flyway crea automaticamente quattro clienti e quattro ristoratori alla prima
migrazione del database. Per tutti la password è `KnifeDemo2026!`.

Clienti: `cliente.demo1@theknife.it`, `cliente.demo2@theknife.it`,
`cliente.demo3@theknife.it`, `cliente.demo4@theknife.it`.

Ristoratori: `ristoratore.demo1@theknife.it`, `ristoratore.demo2@theknife.it`,
`ristoratore.demo3@theknife.it`, `ristoratore.demo4@theknife.it`.

La migrazione viene eseguita all'avvio del server anche su un database esistente
non ancora aggiornato alla versione 9. Gli account con email già presenti non
vengono duplicati o sovrascritti. Ricostruire l'immagine Docker, da solo, non
riapplica una migrazione già registrata; con il volume PostgreSQL persistente gli
account rimangono nel database. Su un database vuoto Flyway li crea al primo
avvio del server.

### Test concorrenti RMI

Il profilo opzionale `concurrency-tests` esegue un harness che crea fixture temporanee e verifica
via due chiamate RMI sincronizzate con barriera: aggiunta duplicata ai preferiti, recensione
duplicata e conflitto tra due aggiornamenti della stessa recensione. Il test elimina le fixture
al termine e deve essere eseguito solo contro un database dedicato già migrato (mai contro il DB
di sviluppo o produzione). Avvia prima il server connesso a quel database, poi esegui:

```sh
export THEKNIFE_TEST_JDBC_URL='jdbc:postgresql://localhost:5432/theknife_test'
export THEKNIFE_TEST_DB_USER='admin'
export THEKNIFE_TEST_DB_PASSWORD='...'
mvn -pl server -am -Pconcurrency-tests integration-test
```

Il registry RMI predefinito è `localhost:1099`; si può configurare con `THEKNIFE_RMI_HOST` e
`THEKNIFE_RMI_PORT`. Le corse verificano invarianti e conflitti per queste operazioni specifiche,
non costituiscono una dimostrazione generale di tutte le proprietà ACID del sistema.

### Stima dei prezzi del dataset

L'importatore usa la colonna `Price` del CSV Michelin: il numero di simboli valuta determina una
delle quattro fasce (€ 12–25, € 25–50, € 50–80, oltre € 80). Applica poi un coefficiente
indicativo per il costo della vita del Paese e una variazione deterministica all'interno della
fascia, così i ristoranti della stessa categoria non ricevono tutti lo stesso importo.
Gli importi sono stime in euro, non prezzi verificati; l'interfaccia li contrassegna con `≈`.
Le righe senza fascia valida restano senza prezzo. All'avvio, il server recupera le stime mancanti
anche per i record del dataset già presenti, senza modificare i prezzi dei ristoranti gestiti.

Flyway usa la stessa porta predefinita `5432`; per una porta host diversa avvia Maven indicando `-Ddb.host.port=<DB_HOST_PORT>`. Quando il server è avviato da un terminale, la password non viene mostrata. In un IDE senza terminale associato può risultare visibile durante la digitazione.

---

## 🖥️ **Utilizzo**

Dopo la build e l'avvio del server, apri il client con il JAR relativo al tuo sistema operativo (vedi [Installazione](#%EF%B8%8F-installazione)). Per esplorare l'applicazione puoi accedere con uno degli [account dimostrativi](#account-dimostrativi) oppure usare la modalità guest.

### Documentazione

📒 **Manuale utente**
[![Anteprima Manuale](https://img.shields.io/badge/📖-Vedi_Manuale-blue)](doc/Manuale_Utente_TheKnife.pdf)

🔧 **Manuale tecnico**
[![Anteprima Manuale](https://img.shields.io/badge/📖-Vedi_Manuale-blue)](doc/Manuale_Tecnico_TheKnife.pdf)

☕ **Javadoc**
[![Anteprima Javadoc](https://img.shields.io/badge/📚-Vedi_Javadoc-blue)](doc/javadoc/index.html)

---

## 👥 **Autori**

Progetto realizzato per il corso di **Laboratorio B — Università degli Studi dell'Insubria (VA)**.

| Nome | Matricola |
|------|-----------|
| Riotto Thomas | 760981 |
| Tullo Alessandro | 760760 |
| Albé Giovanni | 760117 |
| Pesavento Antonio | 759933 |

Repository: [github.com/AmStanDem/theKnifeB](https://github.com/AmStanDem/theKnifeB)

---

## 📄 **Licenza**

Rilasciato sotto licenza [MIT](LICENSE). Copyright (c) 2026 Thomas Riotto.
