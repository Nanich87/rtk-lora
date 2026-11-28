# rtk-lora

RTK corrections over LoRa between two LilyGO T-Beam v1.1 boards (NEO-6M raw measurements → RTCM3).

* [`rtklora/`](rtklora/) — ESP32 firmware (PlatformIO), base/rover roles, authenticated LoRa link, BLE control, host tools for RTKLIB.
* [`rtklora-app/`](rtklora-app/) — Android app (Kotlin/Compose) to control the boards over Bluetooth and forward the rover stream to RTKLIB over TCP.

See [`rtklora/README.md`](rtklora/README.md) for setup.

## License

[MIT](LICENSE)
