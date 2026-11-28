#include "rtcm.h"
#include "ubx.h"
#include <math.h>
#include <string.h>

static const double CLIGHT = 299792458.0;
static const double FREQL1 = 1.57542e9;
static const double PRUNIT = 299792.458;  // RTCM 1002 pseudorange unit (1 light-ms)
static const double LAM1 = CLIGHT / FREQL1;

static inline int32_t ROUND(double x) {
    return (int32_t)floor(x + 0.5);
}

static void setbitu(uint8_t *b, int pos, int len, uint32_t data) {
    uint32_t mask = 1u << (len - 1);
    for (int i = pos; i < pos + len; i++, mask >>= 1) {
        if (data & mask) {
            b[i / 8] |= 1u << (7 - i % 8);
        }
        else {
            b[i / 8] &= ~(1u << (7 - i % 8));
        }
    }
}

static void setbits(uint8_t *b, int pos, int len, int32_t data) {
    setbitu(b, pos, len, (uint32_t)data);  // two's complement, low len bits
}

static void set38bits(uint8_t *b, int pos, double value) {
    int32_t hi = (int32_t)floor(value / 64.0);
    uint32_t lo = (uint32_t)(value - hi * 64.0);
    setbits(b, pos, 32, hi);
    setbitu(b, pos + 32, 6, lo);
}

static int to_lock(int lock) {  // RTCM 1002 lock time indicator
    if (lock < 0) {
        return 0;
    }
    if (lock < 24) {
        return lock;
    }
    if (lock < 72) {
        return (lock + 24) / 2;
    }
    if (lock < 168) {
        return (lock + 120) / 4;
    }
    if (lock < 360) {
        return (lock + 408) / 8;
    }
    if (lock < 744) {
        return (lock + 1176) / 16;
    }
    if (lock < 937) {
        return (lock + 3096) / 32;
    }
    return 127;
}

uint32_t crc24q(const uint8_t *b, size_t n) {
    uint32_t crc = 0;
    for (size_t i = 0; i < n; i++) {
        crc ^= (uint32_t)b[i] << 16;
        for (int k = 0; k < 8; k++) {
            crc <<= 1;
            if (crc & 0x1000000) {
                crc ^= 0x1864CFB;
            }
        }
    }
    return crc & 0xFFFFFF;
}

// Payload bits already written starting at bit 24. Adds preamble/length/CRC.
static size_t finish(uint8_t *out, int nbits) {
    int L = (nbits - 24 + 7) / 8;
    out[0] = 0xD3;
    out[1] = (L >> 8) & 0x03;
    out[2] = L & 0xFF;
    uint32_t c = crc24q(out, 3 + L);
    out[3 + L] = c >> 16;
    out[4 + L] = c >> 8;
    out[5 + L] = c;
    return 6 + L;
}

int rtcmCheckFrame(const uint8_t *buf, size_t avail) {
    if (avail < 1) {
        return 0;
    }
    if (buf[0] != 0xD3) {
        return -1;
    }
    if (avail < 3) {
        return 0;
    }
    if (buf[1] & 0xFC) {
        return -1;
    }
    int L = ((buf[1] & 3) << 8) | buf[2];
    if ((size_t)(L + 6) > avail) {
        return 0;
    }
    uint32_t c = crc24q(buf, 3 + L);
    if (buf[3 + L] != (uint8_t)(c >> 16) || buf[4 + L] != (uint8_t)(c >> 8) || buf[5 + L] != (uint8_t)c) {
        return -1;
    }
    return L + 6;
}

bool parseRxmRaw(const uint8_t *pl, uint16_t len, RawEpoch &e) {
    if (len < 8) {
        return false;
    }
    int n = pl[6];
    if (len < 8 + 24 * n) {
        return false;
    }
    e.towMs = ubxGet<uint32_t>(pl);
    e.week = ubxGet<uint16_t>(pl + 4);
    e.n = n > 32 ? 32 : n;
    for (int i = 0; i < e.n; i++) {
        const uint8_t *p = pl + 8 + 24 * i;
        RawSat &s = e.sat[i];
        s.cp = ubxGet<double>(p);
        s.pr = ubxGet<double>(p + 8);
        s.dop = ubxGet<float>(p + 16);
        s.prn = p[20];
        s.qi = (int8_t)p[21];
        s.cno = (int8_t)p[22];
        s.lli = p[23];
    }
    return true;
}

size_t Rtcm1002Encoder::encode(const RawEpoch &e, uint8_t *out, size_t cap, int maxSats, int *nsatOut) {
    if (nsatOut) {
        *nsatOut = 0;
    }
    if (e.week == 0) {
        return 0;
    }
    double tow = e.towMs * 0.001;
    double tn = floor(tow + 0.5);
    double toff = tow - tn;  // receiver clock offset from whole second
    uint32_t week = e.week;
    if (tn >= 604800.0) {
        tn -= 604800.0;
        week++;
    }
    double tabs = week * 604800.0 + tn;

    if (maxSats > 31) {
        maxSats = 31;
    }
    int idx[32], n = 0;
    for (int i = 0; i < e.n; i++) {
        const RawSat &s = e.sat[i];
        if (s.prn < 1 || s.prn > 32) {
            continue;  // GPS only (no SBAS)
        }
        if (s.qi < 4 || s.pr <= 0.0) {
            trk_[s.prn].valid = false;
            continue;
        }
        if (n < maxSats) {
            idx[n++] = i;
        }
    }
    if (n == 0) {
        return 0;
    }
    size_t need = 6 + (64 + 74 * n + 7) / 8;
    if (need > cap) {
        return 0;
    }
    memset(out, 0, need);

    int i = 24;
    setbitu(out, i, 12, 1002);
    i += 12;
    setbitu(out, i, 12, staid_);
    i += 12;
    setbitu(out, i, 30, (uint32_t)ROUND(tn * 1000.0));
    i += 30;
    setbitu(out, i, 1, 0);
    i += 1;  // sync: no more GNSS msgs this epoch
    setbitu(out, i, 5, n);
    i += 5;
    setbitu(out, i, 1, 0);
    i += 1;
    setbitu(out, i, 3, 0);
    i += 3;

    for (int k = 0; k < n; k++) {
        const RawSat &s = e.sat[idx[k]];
        double P = s.pr - toff * CLIGHT;
        double L = s.cp - toff * FREQL1;
        int32_t amb = (int32_t)floor(P / PRUNIT);
        int32_t pr1 = ROUND((P - amb * PRUNIT) / 0.02);
        double pr1c = pr1 * 0.02 + amb * PRUNIT;

        bool phaseOk = s.qi >= 5 && L != 0.0;
        int32_t ppr1 = (int32_t)0xFFF80000;  // "invalid"
        if (phaseOk) {
            double x = fmod(L - pr1c / LAM1 + 750.0, 1500.0);
            if (x < 0) {
                x += 1500.0;
            }
            ppr1 = ROUND((x - 750.0) * LAM1 / 0.0005);
        }
        // lock time: reset on LLI, weak phase (mesQI<6 = possible slip), or tracking gap
        Track &t = trk_[s.prn];
        if (!t.valid || (s.lli & 1) || s.qi < 6 || !phaseOk || tabs - t.last > 2.5 || tabs < t.last) {
            t.valid = true;
            t.start = tabs;
        }
        t.last = tabs;
        int lock = to_lock((int)(tabs - t.start));
        int cnr = s.cno < 0 ? 0 : (s.cno > 63 ? 255 : s.cno * 4);

        setbitu(out, i, 6, s.prn);
        i += 6;
        setbitu(out, i, 1, 0);
        i += 1;  // C/A code
        setbitu(out, i, 24, (uint32_t)pr1);
        i += 24;
        setbits(out, i, 20, ppr1);
        i += 20;
        setbitu(out, i, 7, lock);
        i += 7;
        setbitu(out, i, 8, (uint32_t)amb);
        i += 8;
        setbitu(out, i, 8, cnr);
        i += 8;
    }
    if (nsatOut) {
        *nsatOut = n;
    }
    return finish(out, i);
}

size_t rtcmEncode1006(uint16_t staid, const double p[3], uint8_t *out, size_t cap) {
    if (cap < 27) {
        return 0;
    }
    memset(out, 0, 27);
    int i = 24;
    setbitu(out, i, 12, 1006);
    i += 12;
    setbitu(out, i, 12, staid & 0xFFF);
    i += 12;
    setbitu(out, i, 6, 0);
    i += 6;  // ITRF year
    setbitu(out, i, 1, 1);
    i += 1;  // GPS
    setbitu(out, i, 1, 0);
    i += 1;  // GLONASS
    setbitu(out, i, 1, 0);
    i += 1;  // Galileo
    setbitu(out, i, 1, 0);
    i += 1;  // reference-station indicator
    set38bits(out, i, floor(p[0] / 0.0001 + 0.5));
    i += 38;
    setbitu(out, i, 1, 1);
    i += 1;  // single receiver oscillator
    setbitu(out, i, 1, 0);
    i += 1;
    set38bits(out, i, floor(p[1] / 0.0001 + 0.5));
    i += 38;
    setbitu(out, i, 2, 0);
    i += 2;  // quarter cycle indicator
    set38bits(out, i, floor(p[2] / 0.0001 + 0.5));
    i += 38;
    setbitu(out, i, 16, 0);
    i += 16;  // antenna height
    return finish(out, i);
}
