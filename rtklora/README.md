# rtklora — RTK корекции по LoRa между два T-Beam v1.1 (NEO-6M)

```
БАЗА  NEO-6M ─RXM-RAW─► ESP32 ─RTCM3 1002 (+1006 / 10 s)─► SX1276 433.5 MHz ~~~►
ROVER SX1276 ─RTCM3─► ESP32 ─┬─► USB ─► tools/tbeam_demux.py ─┬─ :5001 UBX  (rover)
      NEO-6M ─RXM-RAW/SFRB──┘                                └─ :5002 RTCM3 (база) ─► RTKLIB rtkrcv / rtknavi
```

* Само GPS L1 C/A (NEO-6M, фърмуер **7.03** — суровите данни се отключват с недокументирани команди при всяко стартиране).
* RTCM 1002 се кодира както в RTKLIB `rtcm3e.c`; времевият таг се закръгля до цяла секунда (като `-TADJ=1`).
* LoRa: 433.5 MHz, BW 500 kHz, SF7, CR 4/5, sync 0x5A, 10 dBm, ~55 ms на пакет (~122 B за 10 спътника) → ~5 % заетост при 1 Hz.
  Базата има token-bucket ограничител под 10 % (EU SRD 433.05–434.04 MHz).

## Ключ и мрежа (задължително)
Без ключ базата **не излъчва**, а rover-ът **не приема**. Задава се веднъж на двете платки и се пази в NVS:
```
python3 tools/tbeam_cmd.py --new-key secret.key            # случаен ключ (файл 600, в .gitignore)
python3 tools/tbeam_cmd.py <порт-база>  --key-file secret.key
python3 tools/tbeam_cmd.py <порт-rover> --key-file secret.key
python3 tools/tbeam_cmd.py <порт> "net 7"                  # номер на мрежата 0..255 (по подразб. 1)
python3 tools/tbeam_cmd.py <порт> link                     # net + отпечатък на ключа (трябва да съвпада)
```
Пакет v2: `B8 | net | seq | GPS време (s) | RTCM3… | HMAC-SHA256[0..7]`; ключ = PBKDF2-SHA256(парола, 4096).
Rover-ът отхвърля: чужда мрежа, грешен подпис, пакет не по-нов от последния приет или на >60 s от собственото GPS време.
Няма криптиране (корекциите не са тайна) — само автентичност. Ключът е в NVS некриптиран: който има платката, може да го извади.
Брояч `lost` брои и пропуснатите пакети, докато rover-ът е бил на друга мрежа/ключ.

## Компилиране / качване
Един фърмуер за двете роли. Ролята се пази в NVS и се сменя с `role base` / `role rover`
(по USB, по Bluetooth или от приложението) — платката се рестартира.
```
pio run -e tbeam -t upload --upload-port <порт>     # роля по подразбиране: rover
pio run -e base  -t upload --upload-port <порт>     # същото, но по подразбиране база (ако NVS още няма роля)
```

## База — команди по USB (115200)
| команда | |
|---|---|
| `status` | позиция |
| `survey [s]` | осредняване на собствената позиция (по подразбиране 300 s, pAcc ≤ 10 m), записва се в NVS |
| `setllh lat lon h` / `setecef x y z` | известни координати (h = елипсоидна) |
| `clear` | забравя позицията → survey при следващо стартиране |
| `id n`, `rate n` | station ID; предаване на всяка n-та епоха |
| `key <парола>`, `net n`, `link`, `nokey` | ключ / мрежа (същите команди и на rover-а) |
| `role`, `role base`, `role rover` | роля на платката (смяната я рестартира) |
| `bleclear` | изтрива всички Bluetooth сдвоявания |

Без позиция базата пак праща 1002 (за тест на връзката), но 1006 тръгва чак след survey/set.
Абсолютната грешка на базата (~2 m при survey) отива 1:1 в абсолютната позиция на rover-а; относителната е RTK.

## Rover → RTKLIB
```
python3 tools/tbeam_demux.py /dev/serial/by-id/...022200FD... --log run1
rtkrcv -o tools/rtkrcv_tbeam.conf          # kinematic, L1, GPS, fix-and-hold, elmask 15°
```
`rtknavi`/RTKGPS+: вход 1 = TCP client localhost:5001, UBX, опция `-TADJ=1`; вход 2 = localhost:5002, RTCM3.
Записите `run1.ubx` + `run1.rtcm3` се обработват и после (`convbin` → `rnx2rtkp`).

## Тестове
`test/host_encode.cpp` — UBX лог → RTCM3; сравнение с RTKLIB декодер: P ≤ 1 cm, L остатък 0.002 cyc, SNR точно.
