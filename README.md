# Kadr

Aplikacja na Androida odtwarza lokalne pliki MP4, zdalne MP4 przez HTTPS oraz filmy z YouTube w osadzonym odtwarzaczu. Program w `backend/` sprawdza linki i przygotowuje katalog dla aplikacji. Każdy film uruchamiasz ręcznie. Udostępnianie z Androida, automatyczna kolejka i praca w tle pozostają poza tym etapem.

## Uruchomienie na telefonie

1. W Android Studio wybierz **File → Open** i wskaż **`android/`**, czyli katalog zawierający `settings.gradle.kts`. Po zmianie układu projektu otwórz go ponownie z tej ścieżki.
2. Poczekaj na synchronizację Gradle. Projekt korzysta z Android SDK 37 i wymaga telefonu z API 36 lub nowszym. Android Studio może odtworzyć lokalny plik `android/local.properties` ze ścieżką SDK.
3. Wybierz moduł `app`, wariant `debug` i swój telefon. Kliknij **Run**.
4. Wybierz film z przykładowej listy albo **Wybierz MP4 z telefonu**. Sprawdź obraz, dźwięk, pauzę, wznowienie i przewijanie. W przypadku YouTube użyj kontrolek osadzonego odtwarzacza.

Do uruchomienia przykładu i otwierania plików z telefonu nie potrzebujesz klucza API.

## Przygotowanie własnej listy

Polecenia poniżej wykonaj w PowerShellu w katalogu głównym repozytorium, w którym są foldery `backend` i `android`. Potrzebujesz Pythona 3.10 lub nowszego.

```powershell
py -m venv backend\.venv
backend\.venv\Scripts\python.exe -m pip install -r backend\requirements-dev.txt
```

Jeśli korzystasz już z `backend\.venv`, wystarczy drugie polecenie. W systemach Linux i macOS użyj `python3 -m venv backend/.venv` i wywołuj `backend/.venv/bin/python` zamiast pliku `python.exe`.

### Klucz do pobierania opisów YouTube

1. W [Google Cloud](https://console.cloud.google.com/apis/credentials) wybierz projekt z włączonym YouTube Data API v3. Utwórz klucz i ogranicz jego dostęp do tego API. Jeśli klucz był udostępniony innym osobom, wymień go i unieważnij stary.
2. Jeśli `backend/.env` jeszcze nie istnieje, skopiuj do niego `backend/.env.example`. Wpisz wartość po `YOUTUBE_API_KEY=`. Możesz też ustawić zmienną środowiskową o tej nazwie. Ma pierwszeństwo przed plikiem.
3. Klucz pozostaje na komputerze. Nie umieszczaj go w aplikacji, w katalogu filmów, w historii Git ani w archiwach. Testy Pythona używają fikcyjnych danych.

### Od linku do aplikacji

```powershell
backend\.venv\Scripts\python.exe backend\main.py --android "https://youtu.be/t-ttQuXhhZU"
```

Zamiast linku YouTube możesz podać bezpośredni adres HTTPS do własnego pliku `.mp4`. Możesz też przekazać kilka linków oddzielonych spacjami, każdy w cudzysłowie. Bez linku program poprosi o jeden adres.

- **Z opcją `--android`** program zapisuje listę w `android/app/src/debug/assets/videos.json`. Uruchom ponownie **Run** w Android Studio, żeby wgrać nową wersję na telefon. Wgrana aplikacja nie odczytuje późniejszych zmian pliku z komputera.
- **Bez tej opcji** powstaje `videos.json` w bieżącym katalogu. Opcja `-o` pozwala wybrać inną ścieżkę w istniejącym folderze.
- **Każde udane uruchomienie zastępuje całą listę.** Przy błędzie jednego z linków program zgłasza numer filmu i zachowuje poprzedni plik.
- **Powrót do przykładu** wymaga usunięcia lokalnego `android/app/src/debug/assets/videos.json` i ponownego zbudowania aplikacji. Wariant release korzysta z `android/app/src/main/assets/videos.json`.

Lista debug jest ignorowana przez Git, ale trafia do APK debug. Nie udostępniaj APK ani wyniku z terminala, jeżeli linki zawierają prywatne tokeny.

## Co sprawdza Python

| Źródło | Weryfikacja | Dane dla Androida |
| --- | --- | --- |
| YouTube | ID z `watch?v=` lub `youtu.be`, tytuł, dostępność, możliwość osadzania, status transmisji | `type` równe `youtube`, `title`, `videoId` dla osadzonego odtwarzacza |
| MP4 | HTTPS, odpowiedź serwera, typ treści i nagłówek `ftyp` w początkowym fragmencie pliku | `type` równe `mp4`, `title` z nazwy pliku, `videoId` jako SHA-256 adresu, `url` dla ExoPlayera |

Główne pole JSON to tablica `videos`. [Wspólny przykład](android/app/src/test/resources/videos.json) służy do sprawdzania formatu w Pythonie i Kotlinie. Użyty w nim adres MP4 jest fikcyjny.

Link do samej playlisty jest odrzucany. Link `watch?v=…&list=…` wskazuje jeden film, więc program używa wyłącznie `v`. Aktywne transmisje i zaplanowane premiery są odrzucane. Ostateczną dostępność i możliwość odtworzenia sprawdź na telefonie. Metadane YouTube i nagłówek MP4 nie potwierdzają działania obrazu i dźwięku.

Do diagnostyki służą `backend/youtube.py` (ID z linku, bez sieci) oraz `backend/sprawdz_api.py` (metadane dla ID). Oba korzystają z tych samych funkcji co `main.py`.

## Testy i archiwum

```powershell
backend\.venv\Scripts\python.exe -m pytest -q
android\gradlew.bat -p android :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```

Na Linuksie lub macOS drugie polecenie zaczyna się od `./android/gradlew -p android`. Testy korzystają ze wspólnego przykładu i nie wymagają uruchomienia telefonu. Do pierwszej kompilacji Gradle pobiera zależności.

Aby utworzyć ZIP z ostatniego commitu, uruchom w katalogu głównym repozytorium

```powershell
git archive --format=zip -o projekt.zip HEAD
```

Przed udostępnieniem sprawdź zawartość ZIP-a. Archiwum z `HEAD` pomija niezapisane zmiany. Zwykła kompresja całego folderu w Eksploratorze plików może dołączyć środowisko Pythona, prywatne ustawienia i klucze.
