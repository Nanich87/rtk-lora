#pragma once
// BLE GATT service (NimBLE). Pairing: passkey shown on the OLED, MITM + bonding required.
//   CMD  (write, authenticated)  text command line, same syntax as USB
//   TXT  (notify)                '\n'-terminated lines: '#' log lines and '{...}' JSON status
//   DATA (notify, rover only)    raw byte stream: UBX frames + RTCM3 frames (same as USB)
#include <stdint.h>
#include <stddef.h>
#define RTK_SVC_UUID "6e7a0001-5b1c-4f3e-9b9e-72746b6c6f72"
#define RTK_CMD_UUID "6e7a0002-5b1c-4f3e-9b9e-72746b6c6f72"
#define RTK_TXT_UUID "6e7a0003-5b1c-4f3e-9b9e-72746b6c6f72"
#define RTK_DATA_UUID "6e7a0004-5b1c-4f3e-9b9e-72746b6c6f72"

void bleBegin(const char *role);             // "base" / "rover"
void bleText(const char *s, size_t n);       // queue text (only sent when paired)
void bleData(const uint8_t *b, size_t n);    // queue stream bytes (rover)
void bleLoop();                              // flush queues; call from loop()
bool bleTakeCommand(char *out, size_t cap);  // next command received over BLE
bool blePaired();
uint32_t blePasskey();  // nonzero while a pairing is in progress
void bleClearBonds();
