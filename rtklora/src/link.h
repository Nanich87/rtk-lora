#pragma once
// Authenticated LoRa packet framing shared by base and rover.
//   [0]    PKT_MAGIC (0xB8, protocol v2)
//   [1]    network id
//   [2]    sequence (loss statistics only)
//   [3..6] GPS time of the epoch, whole seconds since GPS epoch (LE) - replay protection
//   [7..]  RTCM3 frames
//   [-8..] HMAC-SHA256(key, bytes 0..n-9) truncated to 8 bytes
#include <stdint.h>
#include <stddef.h>

#define LINK_HDR 7
#define LINK_TAG 8
#define LINK_MAX_PAYLOAD (255 - LINK_HDR - LINK_TAG)

enum LinkResult {
    LINK_OK = 0,
    LINK_NOT_OURS,
    LINK_OTHER_NET,
    LINK_BAD_TAG,
    LINK_NO_KEY
};

struct LinkCfg {
    bool keySet = false;
    uint8_t net = 1;
    uint8_t key[32];
};

extern LinkCfg linkCfg;

void linkLoad();  // from NVS
// Handles "key <passphrase>", "net <0-255>", "link". Returns true if s was one of them.
bool linkCommand(const char *s);
void linkFingerprint(char out[12]);  // "ab12-cd34" or "no key"

// payload already at pkt+LINK_HDR; returns total packet length
size_t linkSeal(uint8_t *pkt, size_t payloadLen, uint8_t seq, uint32_t gpsSec);
// on LINK_OK sets payload pointer/len, seq and gpsSec
LinkResult linkOpen(const uint8_t *pkt, size_t n, const uint8_t **payload, size_t *plen, uint8_t *seq,
                    uint32_t *gpsSec);
