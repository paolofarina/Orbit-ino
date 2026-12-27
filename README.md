# Orbit-ino

[![Gli occhi di Orbit-ino](docs/sito/anteprima.jpg)](https://paolofarina.github.io/Orbit-ino/)

[![Ultima versione](https://img.shields.io/github/v/release/paolofarina/Orbit-ino?label=ultima%20versione)](https://github.com/paolofarina/Orbit-ino/releases/latest)
[![Licenza: MIT](https://img.shields.io/badge/licenza-MIT-blue)](LICENSE)

**Un telefono Android diventa un assistente con due occhi: ti guarda, ti ascolta e ti risponde nella tua lingua.**

### [Apri la guida](https://paolofarina.github.io/Orbit-ino/) · [Scarica l'app](https://github.com/paolofarina/Orbit-ino/releases/latest)

## Tutto parte da Orbit

Orbit-ino sfrutta l'ottimo lavoro di **[Orbit](https://github.com/dinosaurmike/Orbit)**, il progetto
aperto creato da Mike Warren ([@dinosaurmike](https://github.com/dinosaurmike)) e dai suoi
collaboratori. Gli occhi, la conversazione, la musica, la memoria e il collo motorizzato vengono da lì.

Questa versione aggiunge soprattutto:

- sei lingue, nelle conversazioni e nelle impostazioni: italiano, inglese, spagnolo, francese, tedesco e portoghese;
- sveglie e timer affidati ad Android, con uno STOP a tutto schermo;
- impostazioni riorganizzate, più leggibili in orizzontale;
- la scelta tra due modelli di Gemini e tutte le 30 voci;
- un'app più piccola, che lavora meno quando non c'è nessuno.

Il confronto completo è nella [guida](https://paolofarina.github.io/Orbit-ino/#differenze).

## Cosa sa fare

- Conversa a voce, cerca sul web e si lascia interrompere.
- Imposta sveglie, timer e promemoria.
- Dice il meteo e lo mostra negli occhi.
- Mette radio e suoni rilassanti, e comanda le app di musica del telefono.
- Ricorda ciò che gli dici, e puoi vedere o cancellare i ricordi.
- Guarda ciò che gli mostri, quando glielo chiedi.
- Dorme quando non c'è nessuno e si sveglia quando ti rivede.

## Cosa serve

- Un telefono Android 9 o successivo, a 64 bit.
- Una [chiave Gemini](https://aistudio.google.com/apikey) personale. Il piano gratuito basta per iniziare.
- Una presa vicina, se vuoi tenerlo sempre acceso.

La [guida](https://paolofarina.github.io/Orbit-ino/) spiega l'installazione passo per passo.

## Privacy

Volti, gesti e parola di attivazione sono riconosciuti sul telefono. La voce va a Google solo durante
una conversazione, le foto solo quando le chiedi (o una al giorno, se accendi quell'opzione). Con il
piano gratuito, Google può usare ciò che invii per migliorare i suoi prodotti.
Dettagli in inglese: [docs/PRIVACY.md](docs/PRIVACY.md).

## Per chi sviluppa

- [CLAUDE.md](CLAUDE.md): com'è fatto il codice.
- [CHANGELOG.md](CHANGELOG.md): le novità di ogni versione.
- [docs-orbitino.md](docs-orbitino.md): compilazione, firma e collaudo.
- [README originale in inglese](README.en.md): funzioni complete, collo motorizzato e Orbit Desk.

La guida è in [`docs/index.html`](docs/index.html), senza strumenti di compilazione. È in sei lingue: i testi italiani sono nella pagina, le traduzioni in [`docs/sito/lingue`](docs/sito/lingue). Per provarla in locale: `python3 -m http.server -d docs`.

## Licenza

[MIT](LICENSE), come Orbit. Puoi usarla e modificarla mantenendo la nota di licenza e il nome degli autori.
Il carattere della guida è [Outfit](docs/sito/outfit-LICENSE.txt), con licenza SIL OFL.
