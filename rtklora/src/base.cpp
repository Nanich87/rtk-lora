// BASE: NEO-6M RXM-RAW -> RTCM3 1002 every epoch (+1006 every 10 s) -> LoRa.
// USB console (115200, text): status | survey [s] | setllh lat lon h | setecef x y z | clear | id n | rate n
#include <Arduino.h>
#include <Preferences.h>
#include <math.h>
#include "config.h"
#include "board.h"
#include "gps.h"
#include "radio.h"
#include "rtcm.h"
#include "display.h"
#include "link.h"
#include "console.h"
#include "ble.h"
#include "role.h"

static Gps gps;
static Preferences prefs;
static Rtcm1002Encoder enc;
static RawEpoch ep;

static bool posValid = false;
static double pos[3];
static uint16_t staId = STATION_ID_DEFAULT;
static uint8_t txEvery = 1;
static bool surveying = false;
static uint32_t surveyEnd;
static double sum[3];
static uint32_t sumN;
static float lastPacc = -1;
static int lastNav = 0, lastNavSv = 0;

static bool txBusy = false;
static uint32_t txLenAir = 0;
static double tokens = DUTY_BURST_MS;
static uint32_t tokT = 0;
static uint32_t nNoKey = 0;
static uint32_t nEpoch = 0, nTx = 0, nSkipDuty = 0, nSkipBusy = 0, nEnc = 0;
static uint64_t airMs = 0;
static int lastNsat = 0;
static uint8_t seq = 0;
static uint32_t last1006 = 0;

static void llh2ecef(double lat, double lon, double h, double *r) {
    const double a = 6378137.0, f = 1 / 298.257223563, e2 = f * (2 - f);
    double sl = sin(lat * M_PI / 180), cl = cos(lat * M_PI / 180), N = a / sqrt(1 - e2 * sl * sl);
    r[0] = (N + h) * cl * cos(lon * M_PI / 180);
    r[1] = (N + h) * cl * sin(lon * M_PI / 180);
    r[2] = (N * (1 - e2) + h) * sl;
}

static void ecef2llh(const double *r, double *o) {
    const double a = 6378137.0, f = 1 / 298.257223563, e2 = f * (2 - f);
    double p = hypot(r[0], r[1]), lat = atan2(r[2], p * (1 - e2)), N = a, h = 0;
    for (int i = 0; i < 6; i++) {
        double s = sin(lat);
        N = a / sqrt(1 - e2 * s * s);
        h = p / cos(lat) - N;
        lat = atan2(r[2], p * (1 - e2 * N / (N + h)));
    }
    o[0] = lat * 180 / M_PI;
    o[1] = atan2(r[1], r[0]) * 180 / M_PI;
    o[2] = h;
}

static void savePos() {
    prefs.putBool("pv", posValid);
    prefs.putDouble("x", pos[0]);
    prefs.putDouble("y", pos[1]);
    prefs.putDouble("z", pos[2]);
}

static void printPos() {
    if (!posValid) {
        Con.println("# base position: not set");
        return;
    }
    double l[3];
    ecef2llh(pos, l);
    Con.printf("# base position ECEF %.4f %.4f %.4f  LLH %.8f %.8f %.3f\n", pos[0], pos[1], pos[2], l[0],
               l[1], l[2]);
}

static void startSurvey(uint32_t s) {
    surveying = true;
    surveyEnd = millis() + s * 1000;
    sum[0] = sum[1] = sum[2] = 0;
    sumN = 0;
    Con.printf("# survey-in started: %lu s, fixes with pAcc <= %.0f m\n", (unsigned long)s,
               SURVEY_MAX_PACC_CM / 100.0);
}

static void onNavSol(const uint8_t *pl, uint16_t len) {
    if (len < 52) {
        return;
    }
    lastNav = pl[10];
    lastNavSv = pl[47];
    uint32_t pacc = ubxGet<uint32_t>(pl + 24);
    lastPacc = pacc / 100.0f;
    if (!surveying) {
        return;
    }
    if (pl[10] == 3 && (pl[11] & 1) && pacc <= SURVEY_MAX_PACC_CM) {
        sum[0] += ubxGet<int32_t>(pl + 12) * 0.01;
        sum[1] += ubxGet<int32_t>(pl + 16) * 0.01;
        sum[2] += ubxGet<int32_t>(pl + 20) * 0.01;
        sumN++;
    }
    if ((int32_t)(millis() - surveyEnd) >= 0 && sumN >= 30) {
        for (int k = 0; k < 3; k++) {
            pos[k] = sum[k] / sumN;
        }
        posValid = true;
        surveying = false;
        savePos();
        Con.printf("# survey-in done: %lu fixes averaged (saved)\n", (unsigned long)sumN);
        printPos();
    }
}

static void onRaw(const uint8_t *pl, uint16_t len) {
    if (!parseRxmRaw(pl, len, ep)) {
        return;
    }
    nEpoch++;
    uint8_t pkt[255];
    uint8_t *body = pkt + LINK_HDR;
    size_t n = 0;
    bool want1006 = posValid && millis() - last1006 >= RTCM1006_EVERY_S * 1000UL;
    if (want1006) {
        n += rtcmEncode1006(staId, pos, body, LINK_MAX_PAYLOAD);
    }
    size_t m =
        enc.encode(ep, body + n, LINK_MAX_PAYLOAD - n, MAX_SATS_1002, &lastNsat);  // always, keeps lock times
    if (!m || ep.week == 0) {
        return;
    }
    nEnc++;
    n += m;
    if (nEpoch % txEvery) {
        return;
    }
    if (!linkCfg.keySet) {
        nNoKey++;
        return;
    }
    uint32_t gpsSec = ep.week * 604800UL + (ep.towMs + 500) / 1000;
    n = linkSeal(pkt, n, seq, gpsSec);
    if (txBusy) {
        nSkipBusy++;
        return;
    }
    uint32_t now = millis();
    tokens += (now - tokT) * DUTY_FRACTION;
    tokT = now;
    if (tokens > DUTY_BURST_MS) {
        tokens = DUTY_BURST_MS;
    }
    uint32_t toa = (radio.getTimeOnAir(n) + 999) / 1000;
    if (tokens < toa) {
        nSkipDuty++;
        return;
    }
    if (radio.startTransmit(pkt, n) != RADIOLIB_ERR_NONE) {
        return;
    }
    tokens -= toa;
    txBusy = true;
    txLenAir = toa;
    seq++;
    if (want1006) {
        last1006 = now;
    }
}

static void onUbx(const UbxParser &p) {
    if (p.cls() == 0x02 && p.id() == 0x10) {
        onRaw(p.payload(), p.len());
    }
    else if (p.cls() == 0x01 && p.id() == 0x06) {
        onNavSol(p.payload(), p.len());
    }
}

static void command(char *s) {
    double a, b, c;
    unsigned v;
    if (linkCommand(s) || roleCommand(s)) {
        return;
    }
    if (!strcmp(s, "bleclear")) {
        bleClearBonds();
        Con.println("# all Bluetooth pairings removed");
        return;
    }
    if (!strcmp(s, "status") || !*s) {
        printPos();
        linkCommand("link");
        return;
    }
    if (sscanf(s, "setllh %lf %lf %lf", &a, &b, &c) == 3) {
        llh2ecef(a, b, c, pos);
        posValid = true;
        surveying = false;
        savePos();
        printPos();
        return;
    }
    if (sscanf(s, "setecef %lf %lf %lf", &a, &b, &c) == 3) {
        pos[0] = a;
        pos[1] = b;
        pos[2] = c;
        posValid = true;
        surveying = false;
        savePos();
        printPos();
        return;
    }
    if (!strncmp(s, "survey", 6)) {
        v = SURVEY_DEFAULT_S;
        sscanf(s + 6, "%u", &v);
        startSurvey(v);
        return;
    }
    if (!strcmp(s, "clear")) {
        posValid = false;
        savePos();
        Con.println("# stored position cleared; survey on next boot");
        return;
    }
    if (sscanf(s, "id %u", &v) == 1) {
        staId = v & 0xFFF;
        enc.setStation(staId);
        prefs.putUShort("id", staId);
        Con.printf("# station id %u\n", staId);
        return;
    }
    if (sscanf(s, "rate %u", &v) == 1 && v >= 1 && v <= 30) {
        txEvery = v;
        prefs.putUChar("rate", v);
        Con.printf("# tx every %u epoch(s)\n", v);
        return;
    }
    Con.println("# commands: status | survey [s] | setllh lat lon h | setecef x y z | clear | id n | rate n "
                "| key <pass> | net n | link | nokey | bleclear | role base|rover");
}

void baseSetup() {
    Serial.begin(115200);
    delay(300);
    Con.println("\n# rtklora BASE");
    boardPowerOn();
    displayBegin("BASE  starting...");
    prefs.begin("rtklora", false);
    linkLoad();
    bleBegin("base");
    posValid = prefs.getBool("pv", false);
    pos[0] = prefs.getDouble("x", 0);
    pos[1] = prefs.getDouble("y", 0);
    pos[2] = prefs.getDouble("z", 0);
    staId = prefs.getUShort("id", STATION_ID_DEFAULT);
    txEvery = prefs.getUChar("rate", 1);
    enc.setStation(staId);
    int st = radioBegin();
    Con.printf("# LoRa %.3f MHz BW%.0f SF%d %d dBm sync 0x%02X: %s (%d)\n", LORA_FREQ_MHZ, LORA_BW_KHZ,
               LORA_SF, LORA_POWER_DBM, LORA_SYNC, st ? "FAIL" : "ok", st);
    while (!gps.begin(false, true)) {
        Con.println("# GPS init failed, retrying");
        delay(2000);
    }
    Con.printf("# GPS sw %s, RXM-RAW on\n", gps.sw);
    printPos();
    linkCommand("link");
    if (!linkCfg.keySet) {
        Con.println("# NO KEY: not transmitting. Set one with: key <passphrase>");
    }
    if (!posValid) {
        startSurvey(SURVEY_DEFAULT_S);
    }
    tokT = millis();
}

void baseLoop() {
    static char line[96];
    static int ll = 0;
    static uint32_t lastStat = 0, lastOled = 0;
    gps.poll(onUbx);
    if (radioIrq) {
        radioIrq = false;
        if (txBusy) {
            radio.finishTransmit();
            txBusy = false;
            nTx++;
            airMs += txLenAir;
        }
    }
    while (Serial.available()) {
        char c = Serial.read();
        if (c == '\r' || c == '\n') {
            line[ll] = 0;
            if (ll) {
                command(line);
            }
            ll = 0;
        }
        else if (ll < (int)sizeof line - 1) {
            line[ll++] = c;
        }
    }
    {
        char bc[100];
        while (bleTakeCommand(bc, sizeof bc)) {
            command(bc);
        }
    }
    bleLoop();
    if (gps.stale()) {
        Con.println("# no RXM-RAW for 5 s, re-initialising GPS");
        if (gps.begin(false, true)) {
            Con.println("# GPS ok");
        }
        else {
            gps.lastRawMs = millis();
        }
    }
    if (millis() - lastOled >= 1000) {
        lastOled = millis();
        {  // machine-readable status for the app (BLE only)
            char js[300], fp[12];
            linkFingerprint(fp);
            double l[3] = {0, 0, 0};
            if (posValid) {
                ecef2llh(pos, l);
            }
            int n = snprintf(
                js, sizeof js,
                "{\"role\":\"base\",\"net\":%u,\"key\":\"%s\",\"fix\":%d,\"sv\":%d,\"pacc\":%.1f,\"nsat\":%d,"
                "\"survey\":%ld,\"surveyN\":%lu,\"pos\":%s,\"lat\":%.8f,\"lon\":%.8f,\"h\":%.3f,"
                "\"tx\":%lu,\"air\":%.2f,\"skip\":%lu,\"id\":%u,\"rate\":%u}\n",
                linkCfg.net, fp, lastNav, lastNavSv, lastPacc, lastNsat,
                surveying ? (long)((int32_t)(surveyEnd - millis()) / 1000) : -1L, (unsigned long)sumN,
                posValid ? "true" : "false", l[0], l[1], l[2], (unsigned long)nTx,
                100.0 * airMs / (millis() + 1), (unsigned long)(nSkipDuty + nSkipBusy), staId, txEvery);
            bleText(js, n);
        }
        if (blePasskey()) {
            displayPasskey(blePasskey());
            goto oledDone;
        }
        char t[32], l[5][32];
        snprintf(t, sizeof t, "BASE  net %u  %.1f%s", linkCfg.net, LORA_FREQ_MHZ, blePaired() ? "  BT" : "");
        snprintf(l[0], 32, "GPS fix %d  sv %d  pAcc %.1fm", lastNav, lastNavSv, lastPacc);
        if (surveying) {
            snprintf(l[1], 32, "SURVEY %lds  n=%lu", (long)((int32_t)(surveyEnd - millis()) / 1000),
                     (unsigned long)sumN);
        }
        else {
            snprintf(l[1], 32, posValid ? "POS set (1006 on)" : "POS none (no 1006)");
        }
        snprintf(l[2], 32, "RAW sat %d  ep %lu", lastNsat, (unsigned long)nEpoch);
        snprintf(l[3], 32, "TX %lu  air %.1f%%", (unsigned long)nTx, 100.0 * airMs / (millis() + 1));
        if (!linkCfg.keySet) {
            snprintf(l[4], 32, "NO KEY - not sending");
        }
        else {
            char fp[12];
            linkFingerprint(fp);
            snprintf(l[4], 32, "key %s  skip %lu", fp, (unsigned long)(nSkipDuty + nSkipBusy));
        }
        const char *ls[5] = {l[0], l[1], l[2], l[3], l[4]};
        displayShow(t, ls, 5);
    }
oledDone:
    if (millis() - lastStat >= STATUS_EVERY_MS) {
        lastStat = millis();
        Con.printf("# base ep=%lu nsat=%d tx=%lu skip(duty=%lu busy=%lu) air=%.2f%% fix=%d sv=%d pAcc=%.1fm",
                   (unsigned long)nEpoch, lastNsat, (unsigned long)nTx, (unsigned long)nSkipDuty,
                   (unsigned long)nSkipBusy, 100.0 * airMs / (millis() + 1), lastNav, lastNavSv, lastPacc);
        if (surveying) {
            Con.printf(" survey n=%lu left=%lds", (unsigned long)sumN,
                       (long)((int32_t)(surveyEnd - millis()) / 1000));
        }
        Con.printf(" pos=%s%s\n", posValid ? "set" : "none", linkCfg.keySet ? "" : " NOKEY");
    }
}
