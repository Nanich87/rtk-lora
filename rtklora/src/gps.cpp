#include <Arduino.h>
#include "gps.h"
#include "config.h"
static HardwareSerial &U = Serial1;

void Gps::send(uint8_t c, uint8_t i, const uint8_t *pl, uint16_t n) {
    uint8_t f[64];
    size_t L = ubxBuild(c, i, pl, n, f);
    U.write(f, L);
}

bool Gps::waitMsg(uint8_t c, uint8_t i, uint32_t ms) {
    uint32_t t0 = millis();
    while (millis() - t0 < ms) {
        while (U.available()) {
            if (p_.feed(U.read()) && p_.cls() == c && p_.id() == i) {
                return true;
            }
        }
        delay(1);
    }
    return false;
}

int Gps::waitAck(uint8_t c, uint8_t i, uint32_t ms) {
    uint32_t t0 = millis();
    while (millis() - t0 < ms) {
        while (U.available()) {
            if (!p_.feed(U.read()) || p_.cls() != 0x05 || p_.len() < 2) {
                continue;
            }
            if (p_.payload()[0] == c && p_.payload()[1] == i) {
                return p_.id() == 0x01 ? 1 : -1;
            }
        }
        delay(1);
    }
    return 0;
}

bool Gps::monver() {
    for (int k = 0; k < 3; k++) {
        send(0x0A, 0x04, nullptr, 0);
        if (waitMsg(0x0A, 0x04, 700)) {
            memcpy(sw, p_.payload(), 30);
            sw[30] = 0;
            return true;
        }
    }
    return false;
}

int Gps::setMsg(uint8_t c, uint8_t i, uint8_t rate) {
    uint8_t pl[3] = {c, i, rate};
    send(0x06, 0x01, pl, 3);
    return waitAck(0x06, 0x01, 500);
}

bool Gps::begin(bool sfrb, bool navsol) {
    // UART1: 8N1 115200, in UBX+NMEA, out UBX only
    static const uint8_t prt[20] = {1,    0,    0,    0, 0xD0, 0x08, 0, 0, 0x00, 0xC2,
                                    0x01, 0x00, 0x03, 0, 0x01, 0,    0, 0, 0,    0};
    U.end();
    U.setRxBufferSize(4096);
    U.begin(115200, SERIAL_8N1, GPS_RX_PIN, GPS_TX_PIN);
    if (!monver()) {  // fresh power-up: factory 9600 baud
        U.updateBaudRate(9600);
        if (!monver()) {
            return false;
        }
        send(0x06, 0x00, prt, 20);
        U.flush();
        delay(150);
        U.updateBaudRate(115200);
        delay(100);
        if (!monver()) {
            return false;
        }
    }
    else {
        send(0x06, 0x00, prt, 20);  // already 115200: make sure NMEA is off
        waitAck(0x06, 0x00, 500);
    }
    // Undocumented memory writes unlocking RXM-RAW / RXM-SFRB on NEO-6M fw 7.03
    static const uint8_t hRaw[16] = {0xC8, 0x16, 0, 0, 0, 0, 0, 0, 0x97, 0x69, 0x21, 0, 0, 0, 0x02, 0x10};
    static const uint8_t hSfrb[16] = {0x0C, 0x19, 0, 0, 0, 0, 0, 0, 0x83, 0x69, 0x21, 0, 0, 0, 0x02, 0x11};
    send(0x09, 0x01, hRaw, 16);
    waitAck(0x09, 0x01, 300);
    send(0x09, 0x01, hSfrb, 16);
    waitAck(0x09, 0x01, 300);
    if (setMsg(0x02, 0x10, 1) != 1) {
        return false;
    }
    setMsg(0x02, 0x11, sfrb ? 1 : 0);
    setMsg(0x01, 0x06, navsol ? 1 : 0);
    lastRawMs = millis();
    return true;
}

void Gps::poll(Handler h) {
    int budget = 2048;  // don't starve the rest of loop()
    while (U.available() && budget--) {
        if (!p_.feed(U.read())) {
            continue;
        }
        if (p_.cls() == 0x02 && p_.id() == 0x10) {
            lastRawMs = millis();
        }
        h(p_);
    }
}

bool Gps::stale() const {
    return millis() - lastRawMs > GPS_WATCHDOG_MS;
}
