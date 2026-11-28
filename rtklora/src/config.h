#pragma once
// ---- T-Beam v1.1 pins ----
#define GPS_RX_PIN 34  // ESP32 RX <- GPS TX
#define GPS_TX_PIN 12  // ESP32 TX -> GPS RX
#define I2C_SDA 21
#define I2C_SCL 22
#define LORA_SCK 5
#define LORA_MISO 19
#define LORA_MOSI 27
#define LORA_CS 18
#define LORA_RST 23
#define LORA_DIO0 26
#define LORA_DIO1 33

// ---- LoRa link (must match on base and rover) ----
// 433.25-433.75 MHz occupied: inside EU SRD 433.05-434.04 (10 mW ERP, 10 % duty)
// and clear of Meshtastic EU_433 default (433.875 MHz).
#ifndef LORA_FREQ_MHZ
#define LORA_FREQ_MHZ 433.5
#endif
#define LORA_BW_KHZ 500.0
#define LORA_SF 7
#define LORA_CR 5       // 4/5
#define LORA_SYNC 0x5A  // private, != Meshtastic 0x2B
#define LORA_POWER_DBM 10
#define LORA_PREAMBLE 8
#define PKT_MAGIC 0xB8      // v2: authenticated (see link.h)
#define REPLAY_WINDOW_S 60  // rover: max |base time - own GPS time|

// ---- base ----
#define DUTY_FRACTION 0.099  // long-term airtime limit
#define DUTY_BURST_MS 3600   // token bucket depth
#define STATION_ID_DEFAULT 1
#define RTCM1006_EVERY_S 10
#define SURVEY_DEFAULT_S 300
#define SURVEY_MAX_PACC_CM 1000  // ignore fixes worse than 10 m
#define MAX_SATS_1002 20         // keeps one LoRa packet < 255 B

#define GPS_WATCHDOG_MS 5000  // no RXM-RAW for this long -> re-init GPS
#define STATUS_EVERY_MS 10000
