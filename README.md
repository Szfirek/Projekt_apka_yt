# Kadr

Kadr odtwarza pojedyncze filmy YouTube, zdalne MP4 przez HTTPS i pliki MP4 z telefonu. Każdy film uruchamiasz ręcznie. Aplikacja nie wymaga instalacji NewPipe ani klucza YouTube Data API.

- **Python** sprawdza wklejony adres. FastAPI korzysta z istniejącego parsera i pobiera przez `yt-dlp` tytuł, autora, czas trwania oraz adres miniatury. Serwer przechowuje też historię i pozycje odtwarzania.
- **Android** przekazuje ID filmu do NewPipeExtractor. ExoPlayer pobiera media bezpośrednio ze źródła, dzięki czemu wideo i dźwięk nie przechodzą przez backend. Kadr nie używa osadzonego odtwarzacza YouTube ani modułu reklamowego. Dostępność strumieni i brak reklam nie są gwarantowane.

**Nowy link wymaga działającego API.** To samo dotyczy otwierania filmu YouTube z katalogu. Po zatwierdzeniu filmu przerwa w pracy API nie zatrzymuje odtwarzania. Film zapisany w historii telefonu możesz otworzyć bez ponownej walidacji linku. Odtwarzanie z YouTube nadal wymaga internetu. Lokalny MP4 działa bez serwera i bez sieci.

## Pierwsze uruchomienie na Windowsie

Otwórz PowerShell w katalogu repozytorium. Do testu lokalnego potrzebujesz Pythona 3.11 lub nowszego, Docker Desktop z Compose, Android Studio i narzędzia `adb` z Android SDK Platform-Tools. Uruchom Docker Desktop.

```powershell
py backend\setup_env.py
docker compose --env-file backend/.env -f backend/compose.yaml up -d --build --wait
curl.exe http://127.0.0.1:8000/health
```

Skrypt uzupełnia `backend/.env` o losowy token Kadr i hasło PostgreSQL. Zachowuje już ustawione wartości. Oczekiwana odpowiedź serwera to `{"status":"ok"}`. Jeśli kontener nie startuje, sprawdź logi poleceniem `docker compose --env-file backend/.env -f backend/compose.yaml logs api`.

1. W Android Studio wybierz **File → Open** i otwórz folder `android/`. Zainstaluj SDK 37 i poczekaj na synchronizację Gradle. Telefon wymaga API 36 lub nowszego.
2. Podłącz telefon z włączonym debugowaniem USB, zaakceptuj połączenie i wykonaj w PowerShellu `adb reverse tcp:8000 tcp:8000`. Po ponownym podłączeniu telefonu może być konieczne powtórzenie tej komendy.
3. Uruchom moduł `app` w wariancie `debug`. W aplikacji wejdź w **Ustawienia serwera** i zostaw adres `http://127.0.0.1:8000/`. Wklej samą wartość `KADR_API_TOKEN` z `backend/.env` w pole **Token Kadr** i zapisz. Hasło `POSTGRES_PASSWORD` zostaje na serwerze.
4. Wklej np. `https://youtu.be/t-ttQuXhhZU` i wybierz **Sprawdź link**. Po załadowaniu filmu sprawdź tytuł, autora, długość, miniaturę oraz jakość. Naciśnij **Odtwórz**. Sprawdź obraz, dźwięk, pauzę i przewijanie.
5. Otwórz ponownie pozycję z **Ostatnio oglądane**. Film powinien być ustawiony w miejscu ostatniej pauzy. Podczas odtwarzania możesz zatrzymać samo API poleceniem `docker compose --env-file backend/.env -f backend/compose.yaml stop api`. Sprawdź, czy film gra dalej i nowy link zgłasza błąd. Uruchom ponownie API poleceniem `docker compose --env-file backend/.env -f backend/compose.yaml start api` i wybierz **Odśwież historię**.

## Serwer zewnętrzny i telefon bez kabla

1. Na serwerze z Dockerem i Compose pobierz kod z gałęzi `branch-2`. W katalogu głównym uruchom `python3 backend/setup_env.py`, a następnie polecenie `docker compose` z pierwszego uruchomienia. Serwer ma własny plik `backend/.env`. Zachowaj go przy aktualizacjach i nie dodawaj go do Git.
2. Sprawdź `curl http://127.0.0.1:8000/health` na serwerze. Compose wystawia API tylko pod adresem lokalnym. PostgreSQL działa wewnątrz sieci Compose i zapisuje dane w wolumenie `kadr-data`. Polecenie `down -v` usuwa dane.
3. Skieruj własną domenę na serwer i skonfiguruj na hoście odwrotny serwer proxy z HTTPS. W przykładowym pliku Caddyfile podmień domenę na własną.

   ```caddyfile
   kadr.example.org {
       reverse_proxy 127.0.0.1:8000
   }
   ```

4. Sprawdź z innej sieci `https://kadr.example.org/health`. W **Ustawieniach serwera** wpisz swój adres HTTPS, np. `https://kadr.example.org/`, oraz token z serwera. Wariant `release` przyjmuje wyłącznie HTTPS. Możesz teraz sprawdzić film w sieci komórkowej przy wyłączonym komputerze.

Token daje dostęp do jednego wspólnego profilu. Urządzenia z tym samym serwerem i tokenem synchronizują historię. Telefon szyfruje token kluczem z Android Keystore. Zmiana adresu lub tokenu przełącza lokalną historię. Skopiowanie tokenu do aplikacji nie wymaga przebudowy APK.

## Jak działa API

| Żądanie | Wynik |
| --- | --- |
| `GET /health` | Stan usługi i połączenia z bazą, jeśli historia jest włączona |
| `POST /resolve` z `{"url":"https://youtu.be/t-ttQuXhhZU"}` | Tablica `videos` z jednym filmem. YouTube zwraca `type`, `videoId`, `title` i dostępne pola `author`, `durationSeconds` oraz `thumbnailUrl` |
| `GET /history` | Do 50 najnowszych wpisów w tablicy `items` |
| `POST /history` | Zapis od 1 do 50 wpisów w `items` i zwrot aktualnej historii. Wpis zawiera `videoId`, `title`, `positionMs` i `watchedAtMs` w czasie Unix w milisekundach |

Przy ustawionym tokenie wysyłaj nagłówek `Authorization: Bearer <KADR_API_TOKEN>` do `/resolve` i `/history`. Dokumentacja API działa pod `/docs`. Android zapisuje postęp filmu YouTube lokalnie podczas odtwarzania co 30 sekund oraz przy pauzie i wyjściu. Po zakończeniu filmu pozycja wraca do zera. Przy problemie z siecią aplikacja zachowuje zmiany i ponawia synchronizację po powrocie do aplikacji oraz co minutę, gdy jest otwarta. Nowszy zapis wygrywa, nawet gdy użytkownik cofnął film. Włącz automatyczny czas na urządzeniach.

- YouTube obsługuje `watch?v=` i `youtu.be`, także z parametrami udostępniania. Adres `watch?v=…&list=…` wskazuje jeden film. Same playlisty, aktywne transmisje i zaplanowane premiery są odrzucane.
- Android preferuje najlepszą dostępną jakość do 720p. Jeżeli dostępne są tylko wyższe rozdzielczości, wybiera najniższą z nich. Może połączyć osobny obraz i oryginalną ścieżkę audio. Przy braku odpowiednich bezpośrednich strumieni sprawdza HLS i DASH.
- Zdalne MP4 w API wymagają wpisania zaufanych domen do `KADR_MP4_HOSTS` w `backend/.env`, np. `KADR_MP4_HOSTS=cdn.example.org,video.example.org`. Po zmianie powtórz uruchomienie Compose. Domyślnie lista jest pusta. Serwer dopuszcza HTTPS na porcie 443 bez przekierowań, sprawdza typ odpowiedzi i nagłówek MP4.
- Prawidłowe metadane nie gwarantują dostępu do strumieni na urządzeniu. Przy ograniczeniach po stronie YouTube serwer może zwrócić błąd pobierania danych, a odtwarzacz może zgłosić odmowę dostępu do filmu.

## Python bez Dockera

Do pracy lokalnej możesz uruchomić API z SQLite. Zainstaluj też Deno 2 i upewnij się, że polecenie `deno` działa w terminalu. Obraz Dockera zawiera Deno.

```powershell
py -3.12 -m venv backend\.venv
backend\.venv\Scripts\python.exe -m pip install -r backend\requirements-dev.txt
backend\.venv\Scripts\python.exe backend\setup_env.py
backend\.venv\Scripts\python.exe -m uvicorn api:app --app-dir backend --host 127.0.0.1 --port 8000
```

Na Linuksie i macOS użyj `python3 -m venv backend/.venv` oraz `backend/.venv/bin/python`. Bez `POSTGRES_HOST` historia trafia do `backend/kadr.sqlite3`. Bez tokenu lokalne `/resolve` pozostaje otwarte, a serwer wyłącza historię. Prowadź takie testy wyłącznie na `127.0.0.1`. Compose wymaga obu sekretów.

## Przygotowanie własnej listy

Po instalacji zależności Pythona możesz przygotować katalog w terminalu.

```powershell
backend\.venv\Scripts\python.exe backend\main.py --android "https://youtu.be/t-ttQuXhhZU"
```

Podaj jeden lub więcej linków do filmów YouTube i plików MP4 przez HTTPS. Bez linku program poprosi o jeden adres. Narzędzie lokalne sprawdza MP4 niezależnie od listy domen API.

- Opcja `--android` zapisuje `android/app/src/debug/assets/videos.json`. Ponownie wybierz **Run** w Android Studio, żeby wgrać listę. Aby wrócić do przykładu, usuń lokalny plik i zbuduj aplikację ponownie. Wariant `release` korzysta z `android/app/src/main/assets/videos.json`.
- Bez tej opcji powstaje `videos.json` w bieżącym katalogu. Opcja `-o` pozwala wybrać inną ścieżkę. Program zastępuje listę dopiero po sprawdzeniu wszystkich linków.
- Katalog debug trafia do APK. Nie udostępniaj APK ani wyniku z terminala, jeśli zawierają prywatne adresy.
- Do diagnostyki służą `backend/youtube.py` do rozpoznawania ID bez sieci oraz `backend/sprawdz_api.py` do pobierania metadanych po ID.

## Testy i archiwum

```powershell
backend\.venv\Scripts\python.exe -m pytest -q
android\gradlew.bat -p android :app:testDebugUnitTest :app:lintDebug :app:assembleDebug :app:assembleRelease
```

Na Linuksie lub macOS drugie polecenie zaczyna się od `./android/gradlew -p android`. Testy Pythona i Kotlina korzystają ze [wspólnego przykładu](android/app/src/test/resources/videos.json). Testy jednostkowe nie wymagają telefonu ani połączenia z YouTube. Do pierwszej kompilacji Gradle pobiera zależności.

Archiwum ostatniego commitu utworzysz poleceniem `git archive --format=zip -o projekt.zip HEAD`. Przed udostępnieniem sprawdź jego zawartość. Pakowanie całego katalogu roboczego może dołączyć sekrety z `backend/.env`.

Udostępnianie z Androida, automatyczna kolejka, praca w tle i sterowanie prędkością pozostają poza tym etapem.
