#include <Arduino.h>
#include <SSD1306Wire.h>
#include "display.h"
#include "config.h"
static SSD1306Wire oled(0x3C, I2C_SDA, I2C_SCL, GEOMETRY_128_64, I2C_ONE, 400000);  // AXP192 shares the bus
static bool ok = false;

void displayBegin(const char *title) {
    ok = oled.init();
    if (!ok) {
        return;
    }
    oled.flipScreenVertically();
    oled.setFont(ArialMT_Plain_10);
    oled.setTextAlignment(TEXT_ALIGN_LEFT);
    displayShow(title, nullptr, 0);
}

void displayShow(const char *title, const char *const *lines, int n) {
    if (!ok) {
        return;
    }
    oled.clear();
    oled.drawString(0, 0, title);
    oled.drawHorizontalLine(0, 12, 128);
    for (int i = 0; i < n && i < 5; i++) {
        oled.drawString(0, 13 + i * 10, lines[i]);
    }
    oled.display();
}

void displayPasskey(uint32_t code) {
    if (!ok) {
        return;
    }
    char s[8];
    snprintf(s, sizeof s, "%06lu", (unsigned long)code);
    oled.clear();
    oled.setFont(ArialMT_Plain_10);
    oled.drawString(0, 0, "Bluetooth PIN:");
    oled.setFont(ArialMT_Plain_24);
    oled.drawString(18, 22, s);
    oled.setFont(ArialMT_Plain_10);
    oled.display();
}
