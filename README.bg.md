<div align="center">
  <img src="docs/images/icon.png" alt="RTK LoRa" width="112" />

  <h1>RTK LoRa</h1>

  <p>RTK позициониране със сантиметрова точност с две евтини платки <b>LilyGO T-Beam v1.1</b>:<br />фърмуер за ESP32 за RTK база и rover през LoRa и Android приложение за управлението им.</p>

<a href="README.bg.md"><img src="https://img.shields.io/badge/%D0%91%D1%8A%D0%BB%D0%B3%D0%B0%D1%80%D1%81%D0%BA%D0%B8-2b7de9?style=for-the-badge" alt="Български" /></a>
<a href="README.md"><img src="https://img.shields.io/badge/English-6b7685?style=for-the-badge" alt="English" /></a>

  <br />
  <br />

<a href="https://github.com/Nanich87/rtk-lora/actions/workflows/android.yml"><img src="https://github.com/Nanich87/rtk-lora/actions/workflows/android.yml/badge.svg" alt="Build" /></a>
<img src="https://img.shields.io/badge/ESP32-PlatformIO-e7352c?logo=espressif&logoColor=white" alt="ESP32 / PlatformIO" />
<img src="https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7f52ff?logo=kotlin&logoColor=white" alt="Kotlin / Jetpack Compose" />
<img src="https://img.shields.io/badge/Android-8.0%2B-34a853?logo=android&logoColor=white" alt="Android 8.0+" />
<a href="LICENSE"><img src="https://img.shields.io/badge/license-MIT-f0a500" alt="MIT License" /></a>
</div>

Приемникът u-blox **NEO-6M** на T-Beam не е RTK приемник, но (с фърмуер 7.03) може да бъде накаран да извежда сурови
фазови и псевдодалечинни измервания. Проектът превръща едната платка в **RTK база**, която кодира тези измервания като
RTCM3 и ги излъчва през **LoRa**, а другата – в **rover**, който приема корекциите и подава както собствените си сурови
данни, така и RTCM3 от базата на [RTKLIB](https://github.com/tomojitakasu/RTKLIB), където се изчислява RTK решението.
**Android приложение** управлява двете платки по Bluetooth и може да подава данните директно на приложения с RTKLIB на
телефона.

```
 BASE (T-Beam)                                       ROVER (T-Beam)
 NEO-6M ─RXM-RAW─► ESP32 ─RTCM3 1002/1006─► LoRa ~~~► LoRa ─► ESP32 ─┬─► USB ──► tools/tbeam_demux.py ─► RTKLIB
                                         433.5 MHz           NEO-6M ─┘    └─► BLE ──► Android app ──► TCP :5001 / :5002
```

## Снимки от екрана

| Свързване | База | Роля, мрежа и ключ |
| :---: | :---: | :---: |
| <img src="docs/images/screenshot-bg-scan.png" alt="Свързване" width="250" /> | <img src="docs/images/screenshot-bg-base.png" alt="База" width="250" /> | <img src="docs/images/screenshot-bg-settings.png" alt="Роля, мрежа и ключ" width="250" /> |

## Възможности

**Фърмуер** ([`rtklora/`](rtklora/), ESP32 / PlatformIO)

- Един образ за двете платки; ролята (база / rover) се пази във флаш паметта и се сменя с команда или от приложението.
- Отключва суровите измервания на NEO-6M (`RXM-RAW`, `RXM-SFRB`) и ги включва отново след всяко включване на GPS.
- RTCM3 **1002** (GPS L1 наблюдения) на всяка епоха и **1006** (позиция на базата) на всеки 10 s, побитово съвместими
  с енкодера на RTKLIB.
- Позиция на базата от **осредняване** (survey-in) или въведена ръчно като LLH / ECEF; пази се във флаш паметта.
- **Удостоверена LoRa връзка**: номер на мрежа + общ ключ (PBKDF2 → HMAC-SHA256 етикет на всеки пакет), защита от
  повторение по GPS времето. Корекциите не са криптирани – те не са тайна, – но rover-ът приема само своята база.
- Ограничител на ефирното време, който държи базата под 10 % коефициент на запълване на европейската SRD лента 433 MHz
  (~5 % на практика).
- OLED екран за състоянието и управление по Bluetooth LE със сдвояване с PIN (кодът се показва на OLED екрана).
- Помощни програми за компютъра: [`tbeam_cmd.py`](rtklora/tools/tbeam_cmd.py) (команди и задаване на ключ по USB),
  [`tbeam_demux.py`](rtklora/tools/tbeam_demux.py) (разделя потока от rover-а на TCP портове и файлове) и готова
  [конфигурация за `rtkrcv`](rtklora/tools/rtkrcv_tbeam.conf).

**Android приложение** ([`rtklora-app/`](rtklora-app/), Kotlin / Jetpack Compose)

- Търсене и сдвояване с платките (`rtklora-base-XXXX`, `rtklora-rover-XXXX`).
- База: плочки за fix и спътници, напредък на осредняването, ръчно въвеждане на позиция, използвано ефирно време.
- Rover: качество на връзката (RSSI / SNR / загубени пакети / възраст на корекциите) и броячи на отхвърлените пакети.
- Задаване на номер на мрежа и ключ, проверка дали отпечатъците на ключа съвпадат, смяна на ролята на платката.
- Препраща потока от rover-а към `127.0.0.1:5001` (UBX, rover) и `127.0.0.1:5002` (RTCM3, база) за RTKGPS+ или друго
  приложение с RTKLIB, с възможност за запис във файлове за последваща обработка.
- Журнал на конзолата на платката в реално време с възможност за споделяне.
- Интерфейс на български и английски, превключва се с бутона **BG / EN** в горната лента.

## Хардуер

| | |
|---|---|
| Платки | 2 × LilyGO T-Beam **v1.1** (ESP32, AXP192, SX1276 **433 MHz**, NEO-6M, SSD1306 OLED) |
| GPS | NEO-6M с фърмуер **7.03** (проверява се с `UBX-MON-VER`; другите версии не дават сурови данни) |
| Антени | външна активна GPS patch антена на всяка платка помага много; LoRa антена за 433 MHz (никога не предавайте без нея) |

Наличен е само GPS L1, затова fix се постига при открито небе и къса база (най-много няколко km), а решаването на
неопределеностите отнема няколко минути.

## Бърз старт

### 1. Качване на фърмуера

Нужен е [PlatformIO](https://platformio.org/).

```sh
cd rtklora
pio run -e base  -t upload --upload-port /dev/ttyUSB0   # първа платка
pio run -e rover -t upload --upload-port /dev/ttyUSB1   # втора платка
```

Средите `base` / `rover` задават само ролята по подразбиране за платка, която още няма записана роля. По-късно ролята
се сменя с `role base` / `role rover` (по USB, Bluetooth или от приложението).

### 2. Ключ и мрежа

Без ключ базата не предава, а rover-ът не приема нищо. Използвайте един и същ ключ на двете платки:

```sh
python3 tools/tbeam_cmd.py --new-key secret.key              # случаен ключ, извън git
python3 tools/tbeam_cmd.py /dev/ttyUSB0 --key-file secret.key
python3 tools/tbeam_cmd.py /dev/ttyUSB1 --key-file secret.key
python3 tools/tbeam_cmd.py /dev/ttyUSB0 "net 7"              # по избор, 0..255, по подразбиране 1 (еднакво на двете)
python3 tools/tbeam_cmd.py /dev/ttyUSB0 link                 # показва мрежата + отпечатъка на ключа
```

Ключът и мрежата могат да се зададат и от Android приложението.

### 3. Позиция на базата

Поставете антената на базата на място с открито небе и или я оставете да осредни позицията си (`survey 300`, ~2 m
абсолютна точност), или въведете известни координати (`setllh <lat> <lon> <h>`). Абсолютната позиция на rover-а е
толкова точна, колкото е позицията на базата; относителният вектор (база → rover) е с RTK точност.

### 4. Стартиране на RTKLIB

**На компютър** (rover-ът е на USB):

```sh
python3 tools/tbeam_demux.py /dev/ttyUSB1 --log run1    # записва и run1.ubx + run1.rtcm3
rtkrcv -o tools/rtkrcv_tbeam.conf
```

**На Android**: свържете се с rover-а от приложението; то отваря TCP портовете автоматично. В RTKGPS+ (или друго
приложение с RTKLIB) задайте вход 1 = TCP клиент `localhost:5001`, формат UBX, опция `-TADJ=1`; вход 2 = TCP клиент
`localhost:5002`, формат RTCM3; режим *Kinematic*, L1, GPS, AR *Fix and Hold*.

Пълното описание на командите и протокола е в [`rtklora/README.md`](rtklora/README.md).

## Android приложение

### Изтегляне

Подписаните APK файлове на версиите са на страницата [**Releases**](https://github.com/Nanich87/rtk-lora/releases).
При всеки push в `main` GitHub Actions компилира и debug APK – изтегля се от раздела **Actions** (артефакт
`rtklora-app`). Нужен е Android 8.0 (API 26) или по-нов.

> APK файловете от Releases и debug версиите от CI са подписани с различни ключове, затова при смяна между тях
> приложението трябва първо да се деинсталира.

### Локално компилиране

Нужни са JDK 17 и Android SDK (API 37):

```sh
cd rtklora-app
echo "sdk.dir=$HOME/Android/Sdk" > local.properties
./gradlew detekt lintDebug testDebugUnitTest assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

### Проверки на кода

CI спира при всяка забележка от:

- **detekt** с правилата за форматиране на ktlint – официалния стил на Kotlin (`} else {`), скоби при всеки `if`,
  както и проверки за сложност и лоши практики. Конфигурация:
  [`rtklora-app/config/detekt.yml`](rtklora-app/config/detekt.yml). `./gradlew detekt -PdetektAutoCorrect` оправя
  форматирането автоматично.
- **Android Lint** (`lintDebug`), като предупрежденията се третират като грешки.

## Издания (releases)

Качването на таг с версия компилира подписан APK и го публикува като GitHub Release
([`release.yml`](.github/workflows/release.yml)):

```sh
git tag v0.3.0
git push origin v0.3.0
```

Тагът задава версията на приложението (`v1.2.3` → versionName `1.2.3`, versionCode `10203`).
За подписването се използват следните secrets на хранилището (_Settings → Secrets and variables → Actions_):

| Secret | Стойност |
|---|---|
| `ANDROID_KEYSTORE_BASE64` | файлът с ключовете, `base64 -w0 my.jks` |
| `ANDROID_KEYSTORE_PASSWORD` | парола на keystore-а |
| `ANDROID_KEY_ALIAS` | псевдоним (alias) на ключа |
| `ANDROID_KEY_PASSWORD` | парола на ключа |

## LoRa връзка

| Параметър | Стойност |
|---|---|
| Честота | 433.5 MHz |
| Модулация | LoRa SF7, BW 500 kHz, CR 4/5, sync word 0x5A |
| Мощност | 10 dBm |
| Пакет | `B8 · net · seq · GPS време · RTCM3 … · HMAC-SHA256[0..7]` |
| Ефирно време | ~55 ms на епоха (~10 спътника) → ~5 % при 1 Hz, твърд лимит 9.9 % |

Преди да предавате, проверете местните разпоредби; настройките по подразбиране са за европейската SRD подлента
433.05–434.04 MHz (10 % коефициент на запълване).

## Структура на хранилището

```
rtklora/          фърмуер за ESP32 (PlatformIO)
  src/            база, rover, RTCM3 енкодер, GPS, LoRa, удостоверяване, BLE, OLED
  tools/          tbeam_cmd.py, tbeam_demux.py, rtkrcv_tbeam.conf
  test/           тест на компютър: UBX запис → RTCM3, сравнен с RTKLIB
rtklora-app/      Android приложение (Kotlin, Jetpack Compose)
docs/images/      икона и снимки на приложението
```

## Лиценз

[MIT](LICENSE)
