#include <Arduino.h>
#include <Wire.h>
#include "board.h"
#include "config.h"
static const uint8_t AXP = 0x34;

static uint8_t rd(uint8_t r) {
    Wire.beginTransmission(AXP);
    Wire.write(r);
    Wire.endTransmission(false);
    Wire.requestFrom(AXP, (uint8_t)1);
    return Wire.read();
}

static void wr(uint8_t r, uint8_t v) {
    Wire.beginTransmission(AXP);
    Wire.write(r);
    Wire.write(v);
    Wire.endTransmission();
}

void boardPowerOn() {
    Wire.begin(I2C_SDA, I2C_SCL);
    wr(0x28, 0xFF);             // LDO2/LDO3 voltage = 3.3 V
    wr(0x12, rd(0x12) | 0x0C);  // enable LDO2 + LDO3
    delay(200);
}
