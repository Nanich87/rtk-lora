#pragma once
// Header-only UBX framing (shared by firmware and host test)
#include <stdint.h>
#include <stddef.h>
#include <string.h>

struct UbxParser {
    uint8_t buf[1100];
    uint16_t n = 0, need = 0;

    // Feed one byte; true when a complete frame with valid checksum is in buf.
    bool feed(uint8_t c) {
        if (n == 0) {
            if (c == 0xB5) {
                buf[n++] = c;
            }
            return false;
        }
        if (n == 1) {
            if (c == 0x62) {
                buf[n++] = c;
            }
            else {
                n = (c == 0xB5);
            }
            return false;
        }
        buf[n++] = c;
        if (n == 6) {
            uint16_t L = buf[4] | (buf[5] << 8);
            if (L > sizeof(buf) - 8) {
                n = 0;
                return false;
            }
            need = L + 8;
        }
        if (n >= 6 && n == need) {
            n = 0;
            uint8_t a = 0, b = 0;
            for (int i = 2; i < need - 2; i++) {
                a += buf[i];
                b += a;
            }
            return a == buf[need - 2] && b == buf[need - 1];
        }
        return false;
    }

    uint8_t cls() const {
        return buf[2];
    }

    uint8_t id() const {
        return buf[3];
    }

    uint16_t len() const {
        return need - 8;
    }

    const uint8_t *payload() const {
        return buf + 6;
    }

    const uint8_t *frame() const {
        return buf;
    }

    uint16_t frameLen() const {
        return need;
    }
};

inline size_t ubxBuild(uint8_t cls, uint8_t id, const uint8_t *pl, uint16_t len, uint8_t *out) {
    out[0] = 0xB5;
    out[1] = 0x62;
    out[2] = cls;
    out[3] = id;
    out[4] = len & 0xFF;
    out[5] = len >> 8;
    if (len) {
        memcpy(out + 6, pl, len);
    }
    uint8_t a = 0, b = 0;
    for (int i = 2; i < 6 + len; i++) {
        a += out[i];
        b += a;
    }
    out[6 + len] = a;
    out[7 + len] = b;
    return 8 + len;
}

template <typename T> inline T ubxGet(const uint8_t *p) {
    T v;
    memcpy(&v, p, sizeof v);
    return v;
}
