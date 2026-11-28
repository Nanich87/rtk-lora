// Host test: UBX log (with RXM-RAW) -> RTCM3 1002 (+1006 every 10 epochs) file.
// Build: g++ -O2 -I../src host_encode.cpp ../src/rtcm.cpp -o host_encode
#include "ubx.h"
#include "rtcm.h"
#include <stdio.h>
#include <stdlib.h>

int main(int argc, char **argv) {
    if (argc < 6) {
        fprintf(stderr, "usage: %s in.ubx out.rtcm3 X Y Z\n", argv[0]);
        return 2;
    }
    FILE *in = fopen(argv[1], "rb"), *out = fopen(argv[2], "wb");
    if (!in || !out) {
        perror("open");
        return 1;
    }
    double pos[3] = {atof(argv[3]), atof(argv[4]), atof(argv[5])};
    UbxParser p;
    Rtcm1002Encoder enc(1);
    RawEpoch e;
    uint8_t f[400];
    int c, ep = 0, frames = 0, maxlen = 0;
    while ((c = fgetc(in)) != EOF) {
        if (!p.feed((uint8_t)c) || p.cls() != 0x02 || p.id() != 0x10) {
            continue;
        }
        if (!parseRxmRaw(p.payload(), p.len(), e)) {
            continue;
        }
        size_t n;
        if (ep++ % 10 == 0) {
            n = rtcmEncode1006(1, pos, f, sizeof f);
            fwrite(f, 1, n, out);
            frames++;
        }
        int ns;
        n = enc.encode(e, f, sizeof f, 20, &ns);
        if (n) {
            if (rtcmCheckFrame(f, n) != (int)n) {
                fprintf(stderr, "self-check failed\n");
                return 1;
            }
            fwrite(f, 1, n, out);
            frames++;
            if ((int)n > maxlen) {
                maxlen = n;
            }
        }
    }
    fclose(out);
    printf("epochs=%d frames=%d max1002=%dB\n", ep, frames, maxlen);
    return 0;
}
