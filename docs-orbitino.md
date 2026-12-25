# Orbit-ino — prima versione italiana (0.2.0)

Fork di Orbit di Mike Warren, con licenza MIT originale.

## Uso

- L'italiano è la lingua predefinita delle conversazioni. Per una traduzione si può chiedere temporaneamente un'altra lingua.
- In Orbit-ino: carattere (anche testo libero), loquacità sintetica/equilibrata/dettagliata, velocità lenta/normale/veloce.
- A voce: «Sii più ironico», «Rispondi in modo sintetico», «Parla più lentamente», «Torna alla velocità normale».
- La velocità modifica la riproduzione audio delle conversazioni (0,85× / 1× / 1,15×); il tono e la lunghezza dipendono da Gemini.
- L'orientamento orizzontale segue il sensore in entrambe le direzioni; GLaDOS forza il lato inverso.
- Di default la wake word e i saluti automatici sono disattivati; si può toccare l'app per parlare. Attivare lo **schermo sempre acceso** in Dispositivo se si desidera il funzionamento da scrivania. Timer e promemoria vanno verificati in standby prima di farvi affidamento.
- Gemini Live continua a richiedere Internet e la propria chiave API. Niente credenziali nel repository.
- L'app originale può rimanere installata: la nuova identità Android è io.github.paolofarina.orbitino. La preview CI ha il suffisso .preview e non è un aggiornamento della versione firmata.

## Compilazione e distribuzione

Attivare GitHub Actions sul fork e usare **Build and publish Orbit-ino**. La pipeline esegue test, build debug e lint. La preview è un artefatto temporaneo; non usare la sua firma per la distribuzione stabile.

Per una release automatica occorre un secret Actions ORBIT_INO_SIGNING: JSON con i campi keystore (PKCS12 in Base64), password e alias (password uguale per store e chiave). Generare e conservare la chiave privatamente, non salvare mai il JSON nel repository. La firma deve rimanere identica per tutte le versioni. Il workflow confronta il certificato con l'ultimo APK pubblicato prima di pubblicare un aggiornamento. Incrementare versionName e versionCode in app/build.gradle.kts a ogni release nuova.

## Collaudo sul telefono

1. Aprire e configurare la chiave API. Avviare due conversazioni separate: entrambe devono iniziare in italiano.
2. Provare le tre impostazioni da interfaccia e con comandi vocali, chiudere e riaprire: le preferenze devono rimanere.
3. Ruotare il OnePlus di 180 gradi mentre sono visibili gli occhi e mentre sono aperte le impostazioni.
4. Provare la rotazione e le conversazioni a schermo spento/riacceso; verificare anche la scadenza di timer.
5. Le integrazioni Home Assistant, Telegram e calendario condiviso vengono dopo questo collaudo.
