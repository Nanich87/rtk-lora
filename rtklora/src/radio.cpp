#include "radio.h"
SX1276 radio = new Module(LORA_CS, LORA_DIO0, LORA_RST, LORA_DIO1);
volatile bool radioIrq = false;

static void IRAM_ATTR onDio0() {
    radioIrq = true;
}

int radioBegin() {
    SPI.begin(LORA_SCK, LORA_MISO, LORA_MOSI, LORA_CS);
    int st = radio.begin(LORA_FREQ_MHZ, LORA_BW_KHZ, LORA_SF, LORA_CR, LORA_SYNC, LORA_POWER_DBM,
                         LORA_PREAMBLE, 0);
    if (st != RADIOLIB_ERR_NONE) {
        return st;
    }
    radio.setCRC(true);
    radio.setDio0Action(onDio0, RISING);
    return st;
}
