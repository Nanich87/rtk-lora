#pragma once
// SSD1306 128x64 status screen. Clears whatever the previous firmware left on it.
void displayBegin(const char *title);
// Up to 5 text lines under the title; call ~1 Hz (a full frame is ~25 ms of I2C).
void displayShow(const char *title, const char *const *lines, int n);
// Full-screen BLE pairing code
void displayPasskey(uint32_t code);
