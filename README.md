# Thuis

Een rustig startscherm voor de Chromecast met Google TV. Alleen je apps, in grote tegels.
Geen reclame, geen account.

## Wat kan deze eerste versie?

Je opent Thuis als gewone app.

- **OK** opent een app.
- **OK lang** laat je een app verplaatsen, verbergen, bijwerken of verwijderen.
  Bijwerken opent de pagina van die app in de Play Store. Komt de app niet uit de Play Store?
  Dan opent de app zelf.
- **Aanpassen** toont al je apps, ook de verborgen apps.
- **Instellingen** opent de instellingen van de Chromecast.
- **Uiterlijk**, onder Aanpassen, laat je kiezen: tegelgrootte, achtergrond, namen, datum en uitleg.
- **Bijwerken** haalt de nieuwste versie op.
- **Gewoon startscherm** is je weg terug.

De Home-knop gaat nog naar het gewone startscherm.

## Internet

Het scherm werkt zonder internet. Alleen Bijwerken gebruikt internet.
Thuis kijkt hooguit één keer per dag zelf of er een nieuwe versie is.
Thuis verstuurt niets over jou of je apps.

## Hoe zit de app in elkaar?

| Bestand | Wat doet het? |
| --- | --- |
| `Indeling.kt` | Onthoudt welke apps je ziet, en in welke volgorde. |
| `Apps.kt` | Zoekt op welke apps er zijn. Kiest een kleur per tegel. |
| `Uiterlijk.kt` | Alle keuzes voor hoe het eruitziet. |
| `Vakken.kt` | Tekent de tegels. |
| `MainActivity.kt` | Het scherm en de knoppen van de afstandsbediening. |
| `Bijwerker.kt` | Haalt een nieuwe versie op en controleert die. |
| `Opslag.kt` | Bewaart je keuzes op de Chromecast. |

## Een nieuwe versie

1. Er komt een verbetering op `main`.
2. GitHub bouwt de app en bedient hem in een nep-tv.
3. Is alles goed? Dan komt de app bij Releases.
4. In Thuis kies je Aanpassen en dan Nieuwe versie.

De sleutel van de app staat in GitHub Secrets, niet in deze map.
Android weigert een update met een andere sleutel.

Het lettertype is Atkinson Hyperlegible. Zie `LETTERTYPE-LICENTIE.txt`.
