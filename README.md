# Thuis

Een rustig startscherm voor de Chromecast met Google TV. Alleen je apps, in grote tegels.
Geen reclame, geen account.

## Wat kan Thuis?

Je opent Thuis als gewone app.

- **OK** opent een app.
- **OK lang** laat je een app verplaatsen, verbergen, bijwerken, in een groep zetten of verwijderen.
  Bijwerken opent de pagina van die app in de Play Store. Komt de app niet uit de Play Store?
  Dan opent de app zelf.
- **Aanpassen**, en dan Apps, toont al je apps. Ook de verborgen apps.
- **Instellingen** opent de instellingen van de Chromecast.
- Aanpassen opent een paneel rechts. Je scherm blijft ernaast staan, dus je ziet elke keuze meteen.
  Je kiest de tegels, de ruimte ertussen, de hoeken, de letters en de achtergrond.
- **Groepen** zet apps bij elkaar onder een kopje, zoals Muziek. Je kiest zelf welke groep bovenaan staat.
- **Reservekopie** bewaart je indeling. Je kunt hem ook op je telefoon of computer zetten.
- **Nieuwe apps**, onder Aanpassen, opent de Play Store of installeert een app die je zelf stuurt.
- **Bijwerken** haalt de nieuwste versie op.
- **Rustscherm**, onder Aanpassen en Scherm, toont na een paar minuten alleen je achtergrond en de klok. Elke toets brengt je apps terug.
- **Home en opstarten**, onder Aanpassen, laat de Home-knop Thuis openen. Thuis start dan ook vanzelf als je Chromecast opstart.
  Je zet dat zelf aan bij Toegankelijkheid. Thuis leest niets op je scherm. Het let alleen op de Home-knop en op het startscherm van Google.
  Je kunt daar ook een app kiezen die vanzelf start. Dat staat uit tot je iets kiest.
- **Gewoon startscherm** is je weg terug. Home lang ingedrukt houden doet hetzelfde.

De Home-knop gaat nog naar het gewone startscherm.

## Internet

Het scherm werkt zonder internet. Alleen Bijwerken gebruikt internet.
Thuis kijkt hooguit één keer per dag zelf of er een nieuwe versie is.
Thuis verstuurt niets over jou of je apps.

## Iets sturen van je telefoon of computer

Zo stuur je een eigen foto of een app (.apk) naar de tv. Thuis laat dan een code zien.
Scan die met je telefoon, of typ het adres op je computer.

- Het gaat over je eigen wifi. Er zit geen dienst of account tussen.
- De pagina bestaat alleen zolang dat scherm open is. De code is elke keer anders.
- Je ziet eerst welke app het is. Daarna vraagt Android nog een keer of het mag.
- Je foto blijft op je eigen Chromecast.

## Hoe zit de app in elkaar?

| Bestand | Wat doet het? |
| --- | --- |
| `Indeling.kt` | Onthoudt welke apps je ziet, en in welke volgorde. |
| `Apps.kt` | Zoekt op welke apps er zijn. Kiest een kleur per tegel. |
| `Uiterlijk.kt` | Alle keuzes voor hoe het eruitziet. |
| `Foto.kt` | De foto achter de tegels. |
| `Ontvanger.kt` | De pagina voor je telefoon of computer. De pagina zelf is `stuur.html`. |
| `Qr.kt` | Maakt de code die je scant. |
| `AppInstalleren.kt` | Installeert een app die je zelf stuurt. |
| `Instellingen.kt` | Alle lijsten in het paneel rechts. |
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

De meegeleverde foto's zijn vrij te gebruiken (CC0). Ze zijn donkerder gemaakt.

| Foto | Maker | Bron |
| --- | --- | --- |
| Bergmeer | Pitchanok | https://skitterphoto.com/photos/8323/trakking |
| Bos | Monika Murren | https://magdeleine.co/photo-by-monika-murren-n-1640/ |
| Avond | Quangpraha | https://pixabay.com/en/boats-sea-coast-calm-rowing-boats-3051610/ |
| Sterren | Bryant Stiven Salazar Aguirre | https://magdeleine.co/photo-by-bryant-stiven-salazar-aguirre-n-1374-2/ |

Het lettertype is Atkinson Hyperlegible. Zie `LETTERTYPE-LICENTIE.txt`.
