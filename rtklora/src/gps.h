#pragma once
#include <stdint.h>
#include "ubx.h"

class Gps {
  public:
    typedef void (*Handler)(const UbxParser &);
    // Brings NEO-6M to 115200 UBX-only, unlocks + enables RXM-RAW (and optionally
    // RXM-SFRB / NAV-SOL). Returns false if the receiver doesn't answer or NAKs RXM-RAW.
    bool begin(bool sfrb, bool navsol);
    void poll(Handler h);
    bool stale() const;
    char sw[31] = {0};
    uint32_t lastRawMs = 0;

  private:
    UbxParser p_;
    void send(uint8_t c, uint8_t i, const uint8_t *pl, uint16_t n);
    bool waitMsg(uint8_t c, uint8_t i, uint32_t ms);
    int waitAck(uint8_t c, uint8_t i, uint32_t ms);
    bool monver();
    int setMsg(uint8_t c, uint8_t i, uint8_t rate);
};
