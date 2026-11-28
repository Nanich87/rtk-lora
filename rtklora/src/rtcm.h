#pragma once
// RTCM3 1002 / 1006 encoder for u-blox 6 RXM-RAW (GPS L1 C/A only).
// Field encoding mirrors RTKLIB rtcm3e.c (encode_type1002 / gen_obs_gps / encode_type1006).
#include <stdint.h>
#include <stddef.h>

struct RawSat {
    uint8_t prn;
    double cp, pr;
    float dop;
    int8_t qi, cno;
    uint8_t lli;
};

struct RawEpoch {
    uint32_t towMs;
    uint16_t week;
    uint8_t n;
    RawSat sat[32];
};

// Parse UBX-RXM-RAW payload. false on malformed payload.
bool parseRxmRaw(const uint8_t *pl, uint16_t len, RawEpoch &e);

class Rtcm1002Encoder {
  public:
    explicit Rtcm1002Encoder(uint16_t staid = 0) : staid_(staid) {
    }

    void setStation(uint16_t id) {
        staid_ = id & 0xFFF;
    }

    // Call for EVERY epoch (keeps lock-time continuity). Writes one complete
    // RTCM3 frame into out and returns its length, 0 if nothing to send.
    // Time tag is rounded to the nearest second and P/L are shifted accordingly
    // (same as RTKLIB ubx option -TADJ=1); nsatOut = satellites encoded.
    size_t encode(const RawEpoch &e, uint8_t *out, size_t cap, int maxSats, int *nsatOut = nullptr);

  private:
    struct Track {
        bool valid = false;
        double start = 0, last = 0;
    };

    uint16_t staid_;
    Track trk_[33];
};

// 1006: ARP ECEF in metres, antenna height 0. Returns frame length (27).
size_t rtcmEncode1006(uint16_t staid, const double ecef[3], uint8_t *out, size_t cap);

uint32_t crc24q(const uint8_t *b, size_t n);
// >0: valid frame of that total length; 0: need more bytes; <0: not a valid frame here
int rtcmCheckFrame(const uint8_t *buf, size_t avail);
