# Orbit-ino — versione italiana (0.2.2)

Fork di Orbit di Mike Warren, con licenza MIT originale.

## Uso

- L'italiano è la lingua predefinita delle conversazioni. Per una traduzione si può chiedere temporaneamente un'altra lingua.
- In Orbit-ino: carattere (anche testo libero), loquacità sintetica/equilibrata/dettagliata, velocità lenta/normale/veloce.
- A voce: «Sii più ironico», «Rispondi in modo sintetico», «Parla più lentamente», «Torna alla velocità normale».
- La velocità modifica la riproduzione audio delle conversazioni (0,85× / 1× / 1,15×); il tono e la lunghezza dipendono da Gemini.
- L'orientamento orizzontale segue il sensore in entrambe le direzioni; GLaDOS forza il lato inverso.
- Di default la wake word e i saluti automatici sono disattivati; si può toccare l'app per parlare. Per tenerlo sempre alimentato e in vista scegliere **Consumo → Equilibrato** in Schermo e batteria. Timer e promemoria vanno verificati in standby prima di farvi affidamento.
- Gemini Live continua a richiedere Internet e la propria chiave API. Niente credenziali nel repository.
- L'app originale può rimanere installata: la nuova identità Android è io.github.paolofarina.orbitino. La preview CI ha il suffisso .preview e non è un aggiornamento della versione firmata.

## Risveglio del display
- In Schermo e batteria, abilitare **Ascolta quando riaccendo lo schermo** (opzione volontaria), scegliere **Consumo → Risparmio** e lasciare gli occhi visibili.
- Android gestisce il doppio tocco a schermo spento e il timeout. Orbit-ino reagisce al risveglio interattivo, anche se causato dal tasto o da altri eventi: apre Gemini soltanto davanti all'utente, non se si torna normalmente nelle impostazioni o si è in modalità privacy.
- In Orbit-ino → Conversazione, impostare la durata del silenzio prima della chiusura. In Android impostare il timeout schermo e disattivare Resta attivo sotto carica.
- Il test reale sul OnePlus resta necessario; se il sistema termina il processo durante lo standby, il risveglio automatico potrebbe non essere disponibile. I timer usano ora gli allarmi di Android; verificare la consegna reale sul OnePlus.

## Timer e promemoria in standby
- Su Android 13 e successivi le sveglie esatte sono autorizzate all'installazione; su Android 12 autorizzarle in Orbit-ino → Timer e promemoria. Consentire anche le notifiche (per lo STOP fuori dall'app) e controllare Non disturbare.
- Dopo il comando vocale, Android programma la prossima scadenza con AlarmManager.setAlarmClock; conserva tutte le scadenze in locale e le riprogramma dopo riavvio (dopo lo sblocco) o aggiornamento. A scadenza suona fino a STOP (massimo 2 minuti) senza aprire Gemini o il microfono; scadenze simultanee sono raggruppate, gli eventi del calendario fanno solo un breve suono. Silenzio totale, force-stop e telefono spento possono impedire l'avviso.
- Prove: timer da 2 minuti, schermo spento, Wi-Fi disattivato dopo conferma, due timer distinti, cancellazione e riavvio con un timer in corso.

## Compilazione e distribuzione

Attivare GitHub Actions sul fork e usare **Build and publish Orbit-ino**. La pipeline esegue test, build debug e lint. La preview è un artefatto temporaneo; non usare la sua firma per la distribuzione stabile.

Per produrre una build firmata occorre un secret Actions ORBIT_INO_SIGNING: JSON con i campi keystore (PKCS12 in Base64), password e alias (password uguale per store e chiave). Generare e conservare la chiave privatamente, non salvare mai il JSON nel repository. La firma deve rimanere identica per tutte le versioni. Il workflow confronta il certificato con l'ultimo APK pubblicato prima di pubblicare un aggiornamento. Gli aggiornamenti da main generano un artefatto firmato di collaudo; per una build firmata di prova da un altro ramo, usare Run workflow su quel ramo senza publish_release (da lì non può pubblicare). La pubblicazione in Releases avviene soltanto con Run workflow e publish_release attivo, dopo il collaudo sul telefono. Incrementare versionName e versionCode in app/build.gradle.kts a ogni release nuova.

## Collaudo sul telefono

1. Aprire e configurare la chiave API. Avviare due conversazioni separate: entrambe devono iniziare in italiano.
2. Provare le tre impostazioni da interfaccia e con comandi vocali, chiudere e riaprire: le preferenze devono rimanere.
3. Ruotare il OnePlus di 180 gradi mentre sono visibili gli occhi e mentre sono aperte le impostazioni.
4. Provare la rotazione e le conversazioni a schermo spento/riacceso; verificare anche la scadenza di timer.
5. Le integrazioni Home Assistant, Telegram e calendario condiviso vengono dopo questo collaudo.
