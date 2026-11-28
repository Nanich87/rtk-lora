#include <Arduino.h>
#include <Preferences.h>
#include <mbedtls/md.h>
#include <mbedtls/pkcs5.h>
#include "link.h"
#include "config.h"
#include "console.h"

LinkCfg linkCfg;
static const char *NS = "rtklink";
static const char SALT[] = "rtklora/link/v2";

static void hmac(const uint8_t *d, size_t n, uint8_t out[32]) {
    mbedtls_md_hmac(mbedtls_md_info_from_type(MBEDTLS_MD_SHA256), linkCfg.key, 32, d, n, out);
}

void linkLoad() {
    Preferences p;
    p.begin(NS, true);
    linkCfg.net = p.getUChar("net", 1);
    linkCfg.keySet = p.getBytes("key", linkCfg.key, 32) == 32;
    p.end();
}

void linkFingerprint(char out[12]) {
    if (!linkCfg.keySet) {
        strcpy(out, "no key");
        return;
    }
    uint8_t h[32];
    mbedtls_md(mbedtls_md_info_from_type(MBEDTLS_MD_SHA256), linkCfg.key, 32, h);
    snprintf(out, 12, "%02x%02x-%02x%02x", h[0], h[1], h[2], h[3]);
}

static void printLink() {
    char fp[12];
    linkFingerprint(fp);
    Con.printf("# link net=%u key=%s\n", linkCfg.net, fp);
}

bool linkCommand(const char *s) {
    unsigned v;
    if (!strcmp(s, "link")) {
        printLink();
        return true;
    }
    if (sscanf(s, "net %u", &v) == 1) {
        if (v > 255) {
            Con.println("# net must be 0..255");
            return true;
        }
        linkCfg.net = v;
        Preferences p;
        p.begin(NS, false);
        p.putUChar("net", v);
        p.end();
        printLink();
        return true;
    }
    if (!strncmp(s, "key ", 4)) {
        const char *pw = s + 4;
        size_t n = strlen(pw);
        if (n < 8) {
            Con.println("# key: passphrase must be at least 8 characters");
            return true;
        }
        mbedtls_md_context_t ctx;
        mbedtls_md_init(&ctx);
        mbedtls_md_setup(&ctx, mbedtls_md_info_from_type(MBEDTLS_MD_SHA256), 1);
        int r = mbedtls_pkcs5_pbkdf2_hmac(&ctx, (const uint8_t *)pw, n, (const uint8_t *)SALT,
                                          sizeof SALT - 1, 4096, 32, linkCfg.key);
        mbedtls_md_free(&ctx);
        if (r) {
            Con.printf("# key: derivation failed (%d)\n", r);
            return true;
        }
        linkCfg.keySet = true;
        Preferences p;
        p.begin(NS, false);
        p.putBytes("key", linkCfg.key, 32);
        p.end();
        printLink();
        return true;
    }
    if (!strcmp(s, "nokey")) {
        linkCfg.keySet = false;
        Preferences p;
        p.begin(NS, false);
        p.remove("key");
        p.end();
        printLink();
        return true;
    }
    return false;
}

size_t linkSeal(uint8_t *pkt, size_t payloadLen, uint8_t seq, uint32_t gpsSec) {
    pkt[0] = PKT_MAGIC;
    pkt[1] = linkCfg.net;
    pkt[2] = seq;
    memcpy(pkt + 3, &gpsSec, 4);
    size_t n = LINK_HDR + payloadLen;
    uint8_t h[32];
    hmac(pkt, n, h);
    memcpy(pkt + n, h, LINK_TAG);
    return n + LINK_TAG;
}

LinkResult linkOpen(const uint8_t *pkt, size_t n, const uint8_t **payload, size_t *plen, uint8_t *seq,
                    uint32_t *gpsSec) {
    if (n < LINK_HDR + LINK_TAG || pkt[0] != PKT_MAGIC) {
        return LINK_NOT_OURS;
    }
    if (pkt[1] != linkCfg.net) {
        return LINK_OTHER_NET;
    }
    if (!linkCfg.keySet) {
        return LINK_NO_KEY;
    }
    size_t m = n - LINK_TAG;
    uint8_t h[32];
    hmac(pkt, m, h);
    uint8_t diff = 0;
    for (int i = 0; i < LINK_TAG; i++) {
        diff |= h[i] ^ pkt[m + i];  // constant time
    }
    if (diff) {
        return LINK_BAD_TAG;
    }
    *seq = pkt[2];
    memcpy(gpsSec, pkt + 3, 4);
    *payload = pkt + LINK_HDR;
    *plen = m - LINK_HDR;
    return LINK_OK;
}
