#pragma once
#include <Arduino.h>

// Text console: everything printed goes to USB and, line by line, to the BLE text channel.
class Console : public Print {
  public:
    size_t write(uint8_t c) override;
    size_t write(const uint8_t *b, size_t n) override;

  private:
    char line_[200];
    size_t n_ = 0;
};

extern Console Con;
