# Kadr

**Kadr to odtwarzacz wideo na Androida z lokalną kolejką i backendem w Pythonie.** Udostępniasz filmy bezpośrednio z YouTube, układasz je w wybranej kolejności i uruchamiasz odtwarzanie, kiedy chcesz. Po zablokowaniu telefonu możesz dalej słuchać i sterować odtwarzaniem z ekranu blokady.

**Stan projektu** · Wersja rozwojowa na gałęzi `branch-2`. Backend działa lokalnie. Wdrożenie na zewnętrznym serwerze i przebudowa interfejsu są w planach.

[Uruchomienie](#uruchomienie-na-windowsie) · [Test na telefonie](#test-na-telefonie) · [API](#api) · [Rozwiązywanie problemów](#rozwiązywanie-problemów) · [Plan rozwoju](#plan-rozwoju)

## Funkcje

| Funkcja | Jak działa |
| --- | --- |
| Udostępnianie z YouTube | Wybierz **Udostępnij → Kadr – Dodaj do kolejki**. Pozostajesz w YouTube, a Kadr zapisuje link do sprawdzenia. |
| Wklejanie linków | **Sprawdź link** otwiera film w odtwarzaczu. **Dodaj do kolejki** zapisuje go na później. Po udanej operacji pole się czyści. |
| Lokalna kolejka | Zmieniaj kolejność, usuwaj pozycje i pomijaj bieżący film. Po zakończeniu filmu Kadr przechodzi do następnego. Ten sam film nie trafia do kolejki dwa razy. |
| Odtwarzacz | Obraz i dźwięk, pauza, przewijanie, pełny ekran, obracanie telefonu i automatyczny dobór jakości. |
| Odtwarzanie w tle | Po zminimalizowaniu aplikacji lub zablokowaniu ekranu dźwięk gra dalej. Sterowanie systemowe obejmuje pauzę, wznowienie, przewijanie dostępnych strumieni i przejście do następnego filmu w kolejce. |
| Historia YouTube | Wznawianie od zapisanej pozycji, odświeżanie, synchronizacja i czyszczenie historii po potwierdzeniu. |
| Pliki MP4 | Odtwarzanie plików z telefonu oraz zdalnych plików HTTPS z dozwolonych domen. |

## Jak działa Kadr

**Python** sprawdza adres i pobiera identyfikator filmu, tytuł, autora, czas trwania oraz adres miniatury. **Android** wybiera strumienie i odtwarza film bezpośrednio ze źródła. Obraz i dźwięk nie przechodzą przez serwer Kadru.

```mermaid
flowchart TD
    A["Udostępnij w YouTube"] --> B["Kadr na Androidzie"]
    C["Wklej link"] --> B
    B <-->|"/resolve i /history"| D["FastAPI"]
    D -->|"Walidacja i metadane"| E["Parser linków i yt-dlp"]
    B -->|"Po wybraniu filmu YouTube"| F["NewPipeExtractor"]
    F -->|"Strumienie obrazu i dźwięku"| G["PlaybackService i ExoPlayer"]
    D <--> I["PostgreSQL lub SQLite"]
```

| Obszar | Odpowiedzialność |
| --- | --- |
| [Backend](backend/) | Python, FastAPI, yt-dlp, SQLAlchemy. Rozpoznawanie źródła, walidacja, metadane i historia. |
| [Aplikacja](android/app/src/main/java/pl/kadr/player/) | Kotlin, NewPipeExtractor, Media3 ExoPlayer. Interfejs, kolejka, wybór strumieni i odtwarzanie. |
| [Usługa odtwarzania](android/app/src/main/java/pl/kadr/player/PlaybackService.kt) | Utrzymuje odtwarzacz po zamknięciu widoku, zapisuje postęp i obsługuje przejścia między filmami. |
| [Sterowanie systemowe](android/app/src/main/java/pl/kadr/player/MediaControls.kt) | Sesja multimedialna Androida, powiadomienie, tytuł, autor i polecenia odtwarzania. |
| [Docker Compose](backend/compose.yaml) | Uruchamia API i PostgreSQL. Dane bazy przechowuje wolumen `kadr-data`. |

Kadr nie wymaga instalacji aplikacji NewPipe ani klucza YouTube Data API. Korzysta z własnego odtwarzacza. Dostępność strumieni i brak reklam nie są gwarantowane.

### Co działa bez backendu

- **MP4 z telefonu** działa bez serwera i internetu.
- **Nowy link** wymaga API do weryfikacji. Jeśli skonfigurowany serwer jest chwilowo niedostępny, link udostępniony z YouTube czeka na telefonie. Po przywróceniu połączenia otwórz Kadr lub wybierz **Spróbuj ponownie**.
- **Zatwierdzony film YouTube** można odtworzyć z lokalnej kolejki lub historii bez ponownego wysyłania linku do API. Telefon nadal potrzebuje internetu do pobrania strumieni.
- **Kolejka** pozostaje na telefonie. **Historia** może synchronizować się między urządzeniami korzystającymi z tego samego serwera i tokenu.

## Uruchomienie na Windowsie

Do pełnego testu przygotuj Python 3.11 lub nowszy, Docker Desktop z Compose, Android Studio, Android SDK 37 i narzędzie `adb` z pakietu Platform-Tools. Aplikacja wymaga telefonu z **Androidem 16 (API 36) lub nowszym**.

Wszystkie polecenia PowerShell wykonuj w głównym katalogu repozytorium, w którym znajdują się foldery `android/` i `backend/`.

### 1. Uruchom API i bazę danych

Uruchom Docker Desktop, a następnie wykonaj poniższe polecenia.

```powershell
py backend\setup_env.py
docker compose --env-file backend/.env -f backend/compose.yaml up -d --build --wait
curl.exe http://127.0.0.1:8000/health
```

Oczekiwana odpowiedź to `{"status":"ok"}`. Interaktywna dokumentacja API jest dostępna pod adresem [127.0.0.1:8000/docs](http://127.0.0.1:8000/docs).

Skrypt [setup_env.py](backend/setup_env.py) uzupełnia brakujące wartości w `backend/.env` i zachowuje istniejące sekrety.

| Zmienna | Zastosowanie |
| --- | --- |
| `KADR_API_TOKEN` | Token dostępu do API. Wklej do aplikacji tylko wartość po znaku `=`. |
| `POSTGRES_PASSWORD` | Hasło bazy danych. Pozostaje na serwerze. |
| `KADR_MP4_HOSTS` | Opcjonalna lista domen MP4 oddzielonych przecinkami, np. `cdn.example.org,video.example.org`. Domyślnie pusta. |

Nie dodawaj pliku `backend/.env` do Git. Po zmianie zmiennych ponownie wykonaj polecenie `docker compose ... up` z tego kroku.

### 2. Połącz telefon z komputerem

Włącz debugowanie USB, podłącz telefon i zaakceptuj połączenie na urządzeniu.

```powershell
adb devices
adb reverse tcp:8000 tcp:8000
```

Przy urządzeniu powinien widnieć status `device`. Przekierowanie pozwala aplikacji połączyć się z API na komputerze przez adres lokalny telefonu. Po odłączeniu kabla może być konieczne ponowne wykonanie `adb reverse`.

### 3. Uruchom aplikację

1. W Android Studio wybierz **File → Open** i otwórz katalog `android/`.
2. Poczekaj na synchronizację Gradle. Wybierz moduł `app`, wariant `debug` i podłączony telefon, a następnie kliknij **Run**.
3. W Kadrze otwórz **Ustawienia serwera**. Zostaw adres `http://127.0.0.1:8000/`, wpisz token z `backend/.env` w pole **Token Kadr** i zapisz.
4. Wklej `https://youtu.be/t-ttQuXhhZU`, wybierz **Sprawdź link**, a następnie **Odtwórz**.

Token jest przechowywany na telefonie w postaci zaszyfrowanej z użyciem Android Keystore. Nie trzeba wpisywać go przy każdym uruchomieniu. Zmiana adresu serwera lub tokenu przełącza lokalną historię i kolejkę na osobny profil.

### Kolejne uruchomienia

Jeśli kontenery są zatrzymane, uruchom Docker Desktop i wykonaj:

```powershell
docker compose --env-file backend/.env -f backend/compose.yaml up -d --wait
adb reverse tcp:8000 tcp:8000
```

Po zmianach w kodzie Pythona dodaj `--build` do polecenia `up`. Aby zatrzymać usługi, użyj `docker compose --env-file backend/.env -f backend/compose.yaml stop`. Opcja `down -v` usuwa również wolumen z danymi.

## Test na telefonie

1. W YouTube udostępnij film A do **Kadr – Dodaj do kolejki**. Jeśli nie widzisz Kadru, rozwiń **Więcej**. Powtórz dla filmu B. Żaden film nie powinien sam rozpocząć odtwarzania.
2. Otwórz Kadr. Przesuń B przed A przyciskiem **W górę** i wybierz **Odtwórz kolejkę**.
3. Sprawdź obraz, dźwięk, przewijanie i pełny ekran. Obróć telefon, a następnie zminimalizuj aplikację.
4. Zablokuj ekran. Wstrzymaj i wznów odtwarzanie z panelu multimediów. Sprawdź, czy po zakończeniu B rozpoczyna się A.
5. Wróć do Kadru. Obraz powinien odpowiadać bieżącej pozycji dźwięku. Wstrzymaj film i otwórz go ponownie z **Ostatnio oglądane**.
6. Opcjonalnie sprawdź **Wyczyść historię** na danych testowych. Po potwierdzeniu synchronizowana historia zostanie usunięta także z serwera. Kolejka pozostanie na telefonie.

Po 10 minutach pauzy Kadr usuwa powiadomienie odtwarzania. Układ przycisków na ekranie blokady zależy od systemu i dostępnych akcji.

## API

Przy skonfigurowanym tokenie żądania do `/resolve` i `/history` wymagają nagłówka `Authorization: Bearer <KADR_API_TOKEN>`. Szczegóły implementacji znajdują się w [routes.py](backend/routes.py) i [schemas.py](backend/schemas.py).

| Metoda | Ścieżka | Wynik |
| --- | --- | --- |
| `GET` | `/health` | Stan usługi i połączenia z bazą, jeśli historia jest aktywna. |
| `POST` | `/resolve` | Tablica `videos` zawierająca jeden sprawdzony film. |
| `GET` | `/history` | Do 50 ostatnich wpisów w tablicy `items`. |
| `POST` | `/history` | Zapis od 1 do 50 wpisów i zwrot aktualnej historii. |
| `DELETE` | `/history` | Wyczyszczenie wspólnej historii i zwrot `{"items":[]}`. |

Przykładowe ciało żądania `POST /resolve`

```json
{
  "url": "https://youtu.be/t-ttQuXhhZU"
}
```

Dla YouTube odpowiedź zawiera typ źródła, identyfikator filmu, tytuł oraz dostępne metadane, takie jak autor, czas trwania i adres miniatury. Kadr pobiera adresy strumieni na telefonie dopiero przy otwieraniu filmu.

Wpis historii zawiera `videoId`, `title`, `positionMs` i `watchedAtMs`. Podczas odtwarzania Kadr sprawdza postęp co 30 sekund i zapisuje go również przy pauzie. Po zakończeniu filmu pozycja wraca do zera. Przy synchronizacji wygrywa nowszy zapis, dlatego warto włączyć automatyczny czas na urządzeniach.

## Obsługiwane źródła i ograniczenia

- **YouTube** · Obsługiwane są pojedyncze filmy pod adresami `youtube.com/watch?v=…` i `youtu.be/…`. Link z parametrami `v` oraz `list` wskazuje jeden film. Same playlisty, aktywne transmisje i zaplanowane premiery są odrzucane.
- **Jakość** · Kadr preferuje najlepszy zgodny strumień do 720p. Jeśli dostępne są wyłącznie wyższe rozdzielczości, wybiera najniższą z nich. Może łączyć oddzielne strumienie wideo i audio oraz korzystać z HLS i DASH.
- **Zdalne MP4** · API przyjmuje pliki HTTPS z dozwolonych domen na porcie 443. Sprawdza typ odpowiedzi i nagłówek pliku. Przekierowania są odrzucane.
- **Lokalne MP4** · Użyj przycisku **Wybierz MP4 z telefonu**. Pliki lokalne otwierasz bezpośrednio, poza kolejką linków.

## Rozwiązywanie problemów

| Objaw | Co sprawdzić |
| --- | --- |
| Telefon nie łączy się z API | Sprawdź `/health` na komputerze, status w `adb devices`, przekierowanie w `adb reverse --list` i adres w ustawieniach Kadru. |
| Błąd 401 | Porównaj token w aplikacji z `KADR_API_TOKEN` na aktywnym serwerze. W polu aplikacji pomiń prefiks `Bearer`. |
| Link czeka na sprawdzenie | Przywróć połączenie z API i wybierz **Spróbuj ponownie**. Aby przejść do następnego oczekującego adresu, wybierz **Pomiń pierwszy link**. |
| Widać tytuł i miniaturę, ale film nie gra | Sprawdź internet w telefonie i inny publiczny film. Pobranie metadanych przez Python nie gwarantuje dostępu do strumieni na urządzeniu. |
| API nie startuje | Uruchom `docker compose --env-file backend/.env -f backend/compose.yaml logs api db`. |

## Praca nad projektem

### Backend bez Dockera

Zainstaluj Deno 2 i upewnij się, że polecenie `deno` jest dostępne w terminalu. Poniższy wariant wykorzystuje Python 3.12 i SQLite. Przed uruchomieniem zwolnij port 8000, jeśli zajmuje go Docker.

```powershell
py -3.12 -m venv backend\.venv
backend\.venv\Scripts\python.exe -m pip install -r backend\requirements-dev.txt
backend\.venv\Scripts\python.exe backend\setup_env.py
backend\.venv\Scripts\python.exe -m uvicorn api:app --app-dir backend --host 127.0.0.1 --port 8000
```

Bez `POSTGRES_HOST` baza historii trafia do `backend/kadr.sqlite3`. Bez tokenu lokalne `/resolve` pozostaje otwarte, a historia serwerowa jest wyłączona. Taki wariant uruchamiaj wyłącznie na `127.0.0.1`.

### Testy i kompilacja

Polecenia uruchom w katalogu głównym po instalacji zależności deweloperskich Pythona i konfiguracji Android SDK.

```powershell
backend\.venv\Scripts\python.exe -m pytest -q
.\android\gradlew.bat -p android :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```

Na Linuksie i macOS użyj `backend/.venv/bin/python` oraz `./android/gradlew`. Testy jednostkowe działają bez telefonu i połączenia z YouTube. Fizyczne urządzenie pozwala dodatkowo sprawdzić udostępnianie, obracanie ekranu, sterowanie systemowe i zużycie baterii.

Plik instalacyjny debug znajdziesz w `android/app/build/outputs/apk/debug/app-debug.apk`.

### Narzędzia pomocnicze

[main.py](backend/main.py) tworzy katalog JSON z podanych linków. Opcja `--android` zapisuje go w `android/app/src/debug/assets/videos.json`, a `-o` pozwala wybrać inną ścieżkę. Katalog debug trafia do APK i jest niezależny od lokalnej kolejki użytkownika.

```powershell
backend\.venv\Scripts\python.exe backend\main.py --android "https://youtu.be/t-ttQuXhhZU"
```

[youtube.py](backend/youtube.py) pozwala sprawdzić rozpoznawanie identyfikatora bez sieci. [sprawdz_api.py](backend/sprawdz_api.py) pobiera metadane po identyfikatorze filmu.

## Plan rozwoju

- [ ] Wdrożenie FastAPI i PostgreSQL na zewnętrznym serwerze z HTTPS.
- [ ] Automatyzacja testów i wdrożeń backendu po zmianach w repozytorium.
- [ ] Przebudowa interfejsu odtwarzacza, kolejki i historii.
- [ ] Wybór prędkości odtwarzania, m.in. 1,25×, 1,5× i 2×.
- [ ] Dłuższe testy na telefonie przy zablokowanym ekranie i zmieniających się warunkach sieciowych.

<details>
<summary>Planowane wdrożenie na serwerze zewnętrznym</summary>

1. Na serwerze z Dockerem i Compose przygotuj własny `backend/.env` za pomocą `python3 backend/setup_env.py`. Zachowaj sekrety i wolumen bazy przy aktualizacjach.
2. Uruchom usługi poleceniem Compose z pierwszego kroku i sprawdź lokalnie `http://127.0.0.1:8000/health`.
3. Skieruj domenę na serwer. Na hoście skonfiguruj odwrotne proxy z HTTPS. W przykładowej konfiguracji Caddy zastąp domenę własną.

   ```caddyfile
   kadr.example.org {
       reverse_proxy 127.0.0.1:8000
   }
   ```

4. Sprawdź `/health` przez HTTPS z innej sieci. W **Ustawieniach serwera** wpisz nowy adres HTTPS oraz token z serwera. Wariant `release` wymaga HTTPS.
5. Wyłącz komputer i sprawdź dodanie nowego filmu oraz synchronizację historii przez sieć komórkową.

Obecny model dostępu zakłada jedną wspólną historię na serwer. Przed udostępnieniem usługi wielu niezależnym użytkownikom trzeba rozdzielić ich dane i dostęp.

</details>
