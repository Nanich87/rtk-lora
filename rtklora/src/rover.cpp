// ROVER: LoRa RTCM3 from base + own NEO-6M UBX (RXM-RAW, RXM-SFRB) -> USB 115200.
// USB stream = binary UBX frames, binary RTCM3 frames, and '#'-prefixed text status lines.
// Split it on the host with tools/tbeam_demux.py.
// USB commands (text lines): key <pass> | net n | link | nokey
#include <Arduino.h>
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
static RawEpoch ep;
static uint32_t nRx = 0, nCrc = 0, nLost = 0, nFrames = 0, lastRxMs = 0;
static uint32_t nBadTag = 0, nReplay = 0, nOtherNet = 0, nNoKey = 0;
static int lastSeq = -1, gpsNsat = 0;
static float lastRssi = 0, lastSnr = 0;
static uint32_t lastBaseSec = 0;           // newest accepted base epoch
static uint32_t ownSec = 0, ownSecMs = 0;  // own GPS time + when it was seen

static void onUbx(const UbxParser &p) {
    if (p.cls() != 0x02 || (p.id() != 0x10 && p.id() != 0x11)) {
        return;
    }
    if (p.id() == 0x10 && parseRxmRaw(p.payload(), p.len(), ep)) {
        gpsNsat = 0;
        for (int i = 0; i < ep.n; i++) {
            gpsNsat += ep.sat[i].qi >= 4;
        }
        if (ep.week) {
            ownSec = ep.week * 604800UL + (ep.towMs + 500) / 1000;
            ownSecMs = millis();
        }
    }
    Serial.write(p.frame(), p.frameLen());
    bleData(p.frame(), p.frameLen());
}

// Replay check: strictly newer than the last accepted packet and, when we know
// GPS time ourselves, within REPLAY_WINDOW_S of it.
static bool fresh(uint32_t t) {
    if (t <= lastBaseSec) {
        return false;
    }
    if (ownSecMs && millis() - ownSecMs < 10000) {
        int32_t d = (int32_t)(t - (ownSec + (millis() - ownSecMs) / 1000));
        if (d > REPLAY_WINDOW_S || d < -REPLAY_WINDOW_S) {
            return false;
        }
    }
    return true;
}

static void onPacket() {
    uint8_t b[256];
    size_t n = radio.getPacketLength();
    int st = radio.readData(b, n);
    if (st == RADIOLIB_ERR_CRC_MISMATCH) {
        nCrc++;
        return;
    }
    if (st != RADIOLIB_ERR_NONE) {
        return;
    }
    const uint8_t *pl;
    size_t pn;
    uint8_t seq;
    uint32_t t;
    switch (linkOpen(b, n, &pl, &pn, &seq, &t)) {
        case LINK_OK:
            break;
        case LINK_OTHER_NET:
            nOtherNet++;
            return;
        case LINK_BAD_TAG:
            nBadTag++;
            return;
        case LINK_NO_KEY:
            nNoKey++;
            return;
        default:
            return;
    }
    if (!fresh(t)) {
        nReplay++;
        return;
    }
    lastBaseSec = t;
    nRx++;
    lastRxMs = millis();
    lastRssi = radio.getRSSI();
    lastSnr = radio.getSNR();
    if (lastSeq >= 0) {
        uint8_t gap = seq - lastSeq - 1;
        if (gap < 64) {
            nLost += gap;  // larger jump = base restarted, not loss
        }
    }
    lastSeq = seq;
    for (size_t i = 0; i < pn;) {
        int L = rtcmCheckFrame(pl + i, pn - i);
        if (L <= 0) {
            break;
        }
        Serial.write(pl + i, L);
        bleData(pl + i, L);
        nFrames++;
        i += L;
    }
}

static void command(char *s) {
    if (linkCommand(s) || roleCommand(s)) {
        return;
    }
    if (!strcmp(s, "bleclear")) {
        bleClearBonds();
        Con.println("# all Bluetooth pairings removed");
        return;
    }
    Con.println("# rover commands: key <pass> | net n | link | nokey | bleclear | role base|rover");
}

void roverSetup() {
    Serial.setTxBufferSize(4096);
    Serial.begin(115200);
    delay(300);
    Con.println("\n# rtklora ROVER");
    boardPowerOn();
    displayBegin("ROVER  starting...");
    linkLoad();
    bleBegin("rover");
    int st = radioBegin();
    Con.printf("# LoRa %.3f MHz BW%.0f SF%d sync 0x%02X: %s (%d)\n", LORA_FREQ_MHZ, LORA_BW_KHZ, LORA_SF,
               LORA_SYNC, st ? "FAIL" : "ok", st);
    linkCommand("link");
    if (!linkCfg.keySet) {
        Con.println("# NO KEY: ignoring all packets. Set one with: key <passphrase>");
    }
    radio.startReceive();
    while (!gps.begin(true, false)) {
        Con.println("# GPS init failed, retrying");
        delay(2000);
    }
    Con.printf("# GPS sw %s, RXM-RAW+SFRB on\n", gps.sw);
}

void roverLoop() {
    static uint32_t lastStat = 0, lastOled = 0;
    static char line[96];
    static int ll = 0;
    if (radioIrq) {
        radioIrq = false;
        onPacket();
        radio.startReceive();
    }
    gps.poll(onUbx);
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
        if (!gps.begin(true, false)) {
            gps.lastRawMs = millis();
        }
    }
    if (millis() - lastOled >= 1000) {
        lastOled = millis();
        {  // machine-readable status for the app (BLE only)
            char js[300], fp[12];
            linkFingerprint(fp);
            int n =
                snprintf(js, sizeof js,
                         "{\"role\":\"rover\",\"net\":%u,\"key\":\"%s\",\"rx\":%lu,\"lost\":%lu,\"crc\":%lu,"
                         "\"rssi\":%.1f,\"snr\":%.1f,\"age\":%.1f,\"gpsSat\":%d,\"frames\":%lu,"
                         "\"badKey\":%lu,\"noKey\":%lu,\"replay\":%lu,\"otherNet\":%lu}\n",
                         linkCfg.net, fp, (unsigned long)nRx, (unsigned long)nLost, (unsigned long)nCrc,
                         lastRssi, lastSnr, lastRxMs ? (millis() - lastRxMs) / 1000.0 : -1.0, gpsNsat,
                         (unsigned long)nFrames, (unsigned long)nBadTag, (unsigned long)nNoKey,
                         (unsigned long)nReplay, (unsigned long)nOtherNet);
            bleText(js, n);
        }
        if (blePasskey()) {
            displayPasskey(blePasskey());
            goto oledDone;
        }
        char t[32], l[5][32];
        snprintf(t, sizeof t, "ROVER  net %u  %.1f%s", linkCfg.net, LORA_FREQ_MHZ, blePaired() ? "  BT" : "");
        snprintf(l[0], 32, "RX %lu  lost %lu  crc %lu", (unsigned long)nRx, (unsigned long)nLost,
                 (unsigned long)nCrc);
        if (lastRxMs) {
            snprintf(l[1], 32, "RSSI %.0f  SNR %.1f  age %.0fs", lastRssi, lastSnr,
                     (millis() - lastRxMs) / 1000.0);
        }
        else {
            snprintf(l[1], 32, "no base yet");
        }
        snprintf(l[2], 32, "GPS sat %d  RTCM %lu", gpsNsat, (unsigned long)nFrames);
        snprintf(l[3], 32, "rej key %lu old %lu net %lu", (unsigned long)(nBadTag + nNoKey),
                 (unsigned long)nReplay, (unsigned long)nOtherNet);
        if (!linkCfg.keySet) {
            snprintf(l[4], 32, "NO KEY - ignoring all");
        }
        else {
            char fp[12];
            linkFingerprint(fp);
            snprintf(l[4], 32, "key %s", fp);
        }
        const char *ls[5] = {l[0], l[1], l[2], l[3], l[4]};
        displayShow(t, ls, 5);
    }
oledDone:
    if (millis() - lastStat >= STATUS_EVERY_MS) {
        lastStat = millis();
        Con.printf("# rover rx=%lu frames=%lu lost=%lu crcErr=%lu rej(badKey=%lu noKey=%lu replay=%lu "
                   "otherNet=%lu) rssi=%.1f snr=%.1f age=%.1fs gpsSat=%d\n",
                   (unsigned long)nRx, (unsigned long)nFrames, (unsigned long)nLost, (unsigned long)nCrc,
                   (unsigned long)nBadTag, (unsigned long)nNoKey, (unsigned long)nReplay,
                   (unsigned long)nOtherNet, lastRssi, lastSnr,
                   lastRxMs ? (millis() - lastRxMs) / 1000.0 : -1.0, gpsNsat);
    }
}
