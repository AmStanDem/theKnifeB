The Knife - build e avvio
=========================

The Knife (TheKnife) è un clone di TheFork sviluppato come progetto
universitario (Laboratorio B). Applicazione desktop distribuita: client JavaFX
e server Java che comunicano via Java RMI, con persistenza su PostgreSQL+PostGIS.


Requisiti
---------
- JDK 21 o successivo
- Maven 3.9 o successivo
- Docker con Docker Compose (per il database)
- PostgreSQL 16 con PostGIS (nel container)


Moduli
------
Il progetto è un reactor Maven composto dai moduli:
- common: DTO, eccezioni e contratto RMI condiviso
- server: servizi, DAO, implementazione RMI e migrazioni
- client: applicazione JavaFX, FXML, CSS e immagini

Client e server dipendono entrambi da common, ma mai direttamente tra loro.


Build
-----
Dalla radice del repository eseguire:
    mvn clean package

La build genera il server:
    bin/theknife-server.jar

e i client JavaFX con le librerie native specifiche della piattaforma:
    bin/theknife-client-linux.jar
    bin/theknife-client-windows.jar
    bin/theknife-client-macos.jar

Distribuire a ogni compagno il JAR corrispondente al suo sistema operativo.


Aggiornamenti tra client
------------------------
Le viste di dettaglio, ricerca, ristoranti del gestore, preferiti e recensioni
personali ricevono aggiornamenti tramite callback RMI. Le notifiche invalidano i
dati locali, che vengono ricaricati dal server; le sottoscrizioni terminano quando
si chiude la vista. Non viene eseguito polling periodico.


Database
--------
Configurare .env copiando .env.example:
    cp .env.example .env

Il database PostgreSQL usa la porta host DB_HOST_PORT (5432 per default) e la
pubblica sulla stessa porta interna. Se la porta host è occupata, impostare per
esempio DB_HOST_PORT=5433 in .env. Non modificare la porta interna 5432.

Avviare il database:
    docker compose up -d db


Avvio da Maven
--------------
Per avviare il server, in un terminale:
    mvn -pl server -am -Prun-server integration-test
Il server applica le migrazioni, chiede i parametri del database e resta attivo;
per arrestarlo usa Ctrl+C.

Per avviare il client, in un secondo terminale:
    mvn -pl client -am -Prun-client process-classes
Il profilo run-client usa le librerie JavaFX della piattaforma corrente e avvia
il client dai sorgenti, senza eseguire il packaging dei JAR.


Avvio dai JAR
-------------
In alternativa, dopo la build, avviare prima il server:
    java -jar bin/theknife-server.jar

In un secondo terminale avviare il client Linux:
    java -jar bin/theknife-client-linux.jar

Su Windows usare invece:
    java -jar bin/theknife-client-windows.jar

Su macOS usare invece:
    java -jar bin/theknife-client-macos.jar

Premere Invio per accettare i valori predefiniti dei parametri del database.
Se si sceglie una porta diversa nel prompt, configurare la stessa DB_HOST_PORT
in .env e riavviare Compose prima di connettere il server.

Il server usa RMI sulla porta 1099 per default (configurabile con
THEKNIFE_RMI_HOST e THEKNIFE_RMI_PORT).


Account dimostrativi
--------------------
Flyway crea automaticamente quattro clienti e quattro ristoratori alla prima
migrazione del database. Per tutti la password è: KnifeDemo2026!

Clienti:
    cliente.demo1@theknife.it ... cliente.demo4@theknife.it
Ristoratori:
    ristoratore.demo1@theknife.it ... ristoratore.demo4@theknife.it

Gli account con email già presenti non vengono duplicati o sovrascritti.


Test concorrenti RMI
--------------------
Solo su un database dedicato già migrato (mai contro il DB di sviluppo o
produzione). Avviare prima il server su questo database, poi eseguire:
    export THEKNIFE_TEST_JDBC_URL='jdbc:postgresql://localhost:5432/theknife_test'
    export THEKNIFE_TEST_DB_USER='admin'
    export THEKNIFE_TEST_DB_PASSWORD='...'
    mvn -pl server -am -Pconcurrency-tests integration-test

Il test sincronizza due chiamate RMI per verificare duplicati di preferiti e
recensioni e conflitti di modifica. Elimina le fixture create; non dimostra da
solo tutte le proprietà ACID del sistema.


Stima prezzi dataset
--------------------
L'importatore converte il numero di simboli nel campo Price in quattro fasce
euro e applica un coefficiente indicativo per il costo della vita del Paese,
variando deterministicamente il valore all'interno della fascia. Sono stime,
segnalate nell'interfaccia con ≈, non prezzi verificati. Le righe senza fascia
valida restano senza prezzo; all'avvio vengono stimati anche i prezzi mancanti
dei record dataset già importati.


Documentazione
--------------
- Manuale utente:  doc/Manuale_Utente_TheKnife.pdf
- Manuale tecnico: doc/Manuale_Tecnico_TheKnife.pdf
- Javadoc:         doc/javadoc/index.html


Autori
------
Progetto realizzato per il corso di Laboratorio B - Università degli Studi
dell'Insubria (VA):
    Riotto Thomas       760981
    Tullo Alessandro    760760
    Albé Giovanni       760117
    Pesavento Antonio   759933

Repository: https://github.com/AmStanDem/theKnifeB


Licenza
-------
Rilasciato sotto licenza MIT. Copyright (c) 2026 Thomas Riotto.
