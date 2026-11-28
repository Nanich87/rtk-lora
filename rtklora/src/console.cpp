#include "console.h"
#include "ble.h"
Console Con;

size_t Console::write(uint8_t c) {
    Serial.write(c);
    if (n_ < sizeof line_) {
        line_[n_++] = c;
    }
    if (c == '\n') {
        bleText(line_, n_);
        n_ = 0;
    }
    return 1;
}

size_t Console::write(const uint8_t *b, size_t n) {
    for (size_t i = 0; i < n; i++) {
        write(b[i]);
    }
    return n;
}
