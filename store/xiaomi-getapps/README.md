# Publikacja w Xiaomi GetApps (sklep na telefonach Xiaomi, Redmi i POCO)

Wszystko, co potrzebne do formularza, jest w tym folderze. Publikacja darmowej aplikacji i
rejestracja dewelopera są **bezpłatne**. Osobnego „sklepu POCO” dla aplikacji nie ma — telefony
POCO używają GetApps.

## Pliki

| Pole w formularzu | Plik |
|---|---|
| Ikona (PNG 512×512) | `icon-512.png` |
| Zrzuty ekranu (3–8, 1080×2400, < 2 MB) | `screenshots/en/1–6.png`, `screenshots/pl/1–6.png` |
| Nazwa aplikacji | `RingReminder` |
| Opis jednozdaniowy (≤ 80 znaków) | `one-line-en.txt`, `one-line-pl.txt` |
| Pełny opis | `description-en.txt`, `description-pl.txt` |
| Słowa kluczowe (rozdzielone `;`) | `keywords-en.txt`, `keywords-pl.txt` |
| Grafika promocyjna (jeśli pole wystąpi) | `feature-graphic-1024x500.png` |
| APK | `RingReminder-0.9.1.apk` z zakładki Releases na GitHubie |

Pozostałe pola:

- **Nazwa pakietu:** `dev.ringreminder`
- **Kategoria:** Narzędzia (Tools); alternatywnie Personalizacja
- **Klasyfikacja wiekowa:** 3+ / dla wszystkich
- **Cena:** darmowa, bez zakupów w aplikacji, bez reklam
- **Polityka prywatności (URL):** https://github.com/gkwiatkowski817/RingReminder/blob/main/PRIVACY.md
- **Strona / kontakt:** https://github.com/gkwiatkowski817/RingReminder ,
  zgłoszenia: https://github.com/gkwiatkowski817/RingReminder/issues
- **Języki opisu:** angielski (domyślny) i polski
- **Co nowego (0.9.1):** `../../fastlane/metadata/android/en-US/changelogs/11.txt` / `.../pl/changelogs/11.txt`

## Krok po kroku

1. Zaloguj się kontem Xiaomi (tym z telefonu albo nowym) na https://global.developer.mi.com/
2. **Zostań deweloperem → konto indywidualne.** Podaj dane zgodne z dowodem i wgraj zdjęcie
   dokumentu (Xiaomi może poprosić o zdjęcie z dokumentem w ręku). Weryfikacja trwa zwykle 1–7 dni.
3. Po akceptacji: **Create Application** → wpisz `dev.ringreminder`.
4. Uzupełnij kartę aplikacji plikami i polami z tabel powyżej, wgraj APK.
5. Wyślij do recenzji. Jeśli recenzent zapyta o uprawnienia, odpowiedzi są w
   `../../docs/PUBLISHING.md` (dostęp do powiadomień, telefon, lista aplikacji) — wszystkie dane
   zostają w telefonie, aplikacja nie ma dostępu do internetu.

## Zrzuty ekranu — uwaga

Załączone zrzuty są wyrenderowane z prawdziwych ekranów aplikacji, ale bez paska statusu
telefonu. Wytyczne GetApps preferują zrzuty z telefonu z widocznym paskiem (zasięg, godzina).
Jeśli recenzja je odrzuci, zrób 3–6 zrzutów na POCO F9 Ultra (zasilanie + ciszej) z ekranów
Start, Aplikacje i Wzorce i wgraj je zamiast tych.

## Aktualizacje

Każda nowa wersja musi mieć wyższy `versionCode` i być podpisana **tym samym kluczem**
(release keystore). Wgrywasz nowy APK w tej samej karcie aplikacji.
