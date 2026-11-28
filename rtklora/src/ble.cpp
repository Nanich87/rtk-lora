#include <Arduino.h>
#include <NimBLEDevice.h>
#include "ble.h"

static NimBLEServer *srv;
static NimBLECharacteristic *chCmd, *chTxt, *chData;
static volatile bool paired = false;
static volatile uint32_t passkey = 0;
static volatile uint16_t mtu = 23;
static QueueHandle_t cmdQ;

// simple byte rings, written from loop() context only, drained in bleLoop()
template <size_t N> struct Ring {
    uint8_t b[N];
    size_t h = 0, t = 0;

    size_t used() const {
        return (h + N - t) % N;
    }

    void put(const uint8_t *p, size_t n) {
        if (n > N - 1 - used()) {
            t = h = 0;
            return;
        }  // overflow: drop everything (stale anyway)
        for (size_t i = 0; i < n; i++) {
            b[h] = p[i];
            h = (h + 1) % N;
        }
    }

    size_t get(uint8_t *p, size_t n) {
        size_t k = 0;
        while (k < n && t != h) {
            p[k++] = b[t];
            t = (t + 1) % N;
        }
        return k;
    }

    size_t peekLine(size_t max) const {  // length up to and including '\n', or 0
        size_t i = t, k = 0;
        while (i != h && k < max) {
            k++;
            if (b[i] == '\n') {
                return k;
            }
            i = (i + 1) % N;
        }
        return k >= max ? k : 0;
    }
};

static Ring<3072> txtQ;
static Ring<4096> dataQ;

class SrvCb : public NimBLEServerCallbacks {
    void onConnect(NimBLEServer *s, ble_gap_conn_desc *d) override {
        paired = false;
        NimBLEDevice::startSecurity(d->conn_handle);  // ask the phone to pair/encrypt right away
    }

    void onDisconnect(NimBLEServer *s, ble_gap_conn_desc *d) override {
        paired = false;
        passkey = 0;
        mtu = 23;
        NimBLEDevice::startAdvertising();
    }

    void onMTUChange(uint16_t m, ble_gap_conn_desc *d) override {
        mtu = m;
    }

    uint32_t onPassKeyRequest() override {
        passkey = 100000 + esp_random() % 900000;  // shown on the OLED
        return passkey;
    }

    void onAuthenticationComplete(ble_gap_conn_desc *d) override {
        passkey = 0;
        paired = d->sec_state.encrypted && d->sec_state.authenticated;
        if (!paired) {
            srv->disconnect(d->conn_handle);
        }
    }
};

class CmdCb : public NimBLECharacteristicCallbacks {
    void onWrite(NimBLECharacteristic *c) override {
        if (!paired) {
            return;
        }
        std::string v = c->getValue();
        char item[100] = {0};
        size_t n = 0;
        for (char ch : v) {
            if (ch == '\r' || ch == '\n') {
                break;
            }
            if (n < sizeof item - 1) {
                item[n++] = ch;
            }
        }
        xQueueSend(cmdQ, item, 0);
    }
};

void bleBegin(const char *role) {
    cmdQ = xQueueCreate(4, 100);
    uint8_t mac[6];
    esp_read_mac(mac, ESP_MAC_BT);
    char name[32];
    snprintf(name, sizeof name, "rtklora-%s-%02X%02X", role, mac[4], mac[5]);
    NimBLEDevice::init(name);
    NimBLEDevice::setMTU(247);
    NimBLEDevice::setPower(ESP_PWR_LVL_P3);
    NimBLEDevice::setSecurityAuth(true, true, true);  // bonding, MITM, LE secure connections
    NimBLEDevice::setSecurityIOCap(BLE_HS_IO_DISPLAY_ONLY);
    srv = NimBLEDevice::createServer();
    srv->setCallbacks(new SrvCb());
    NimBLEService *svc = srv->createService(RTK_SVC_UUID);
    chCmd = svc->createCharacteristic(RTK_CMD_UUID, NIMBLE_PROPERTY::WRITE | NIMBLE_PROPERTY::WRITE_ENC |
                                                        NIMBLE_PROPERTY::WRITE_AUTHEN);
    chCmd->setCallbacks(new CmdCb());
    chTxt =
        svc->createCharacteristic(RTK_TXT_UUID, NIMBLE_PROPERTY::NOTIFY | NIMBLE_PROPERTY::READ |
                                                    NIMBLE_PROPERTY::READ_ENC | NIMBLE_PROPERTY::READ_AUTHEN);
    chData = svc->createCharacteristic(RTK_DATA_UUID, NIMBLE_PROPERTY::NOTIFY | NIMBLE_PROPERTY::READ |
                                                          NIMBLE_PROPERTY::READ_ENC |
                                                          NIMBLE_PROPERTY::READ_AUTHEN);
    svc->start();
    NimBLEAdvertising *adv = NimBLEDevice::getAdvertising();
    adv->addServiceUUID(RTK_SVC_UUID);
    adv->setScanResponse(true);
    adv->start();
}

void bleText(const char *s, size_t n) {
    if (paired && srv && srv->getConnectedCount()) {
        txtQ.put((const uint8_t *)s, n);
    }
}

void bleData(const uint8_t *b, size_t n) {
    if (paired && chData && chData->getSubscribedCount()) {
        dataQ.put(b, n);
    }
}

void bleLoop() {
    if (!paired || !srv || !srv->getConnectedCount()) {
        txtQ.t = txtQ.h;
        dataQ.t = dataQ.h;
        return;
    }
    size_t chunk = mtu > 23 ? mtu - 3 : 20;
    if (chunk > 244) {
        chunk = 244;
    }
    uint8_t b[244];
    for (int k = 0; k < 4 && txtQ.used(); k++) {  // whole lines where possible
        size_t L = txtQ.peekLine(chunk);
        size_t n = txtQ.get(b, L ? L : chunk);
        chTxt->setValue(b, n);
        chTxt->notify();
    }
    for (int k = 0; k < 4 && dataQ.used(); k++) {
        size_t n = dataQ.get(b, chunk);
        chData->setValue(b, n);
        chData->notify();
    }
}

bool bleTakeCommand(char *out, size_t cap) {
    char item[100];
    if (!cmdQ || xQueueReceive(cmdQ, item, 0) != pdTRUE) {
        return false;
    }
    strncpy(out, item, cap - 1);
    out[cap - 1] = 0;
    return true;
}

bool blePaired() {
    return paired;
}

uint32_t blePasskey() {
    return passkey;
}

void bleClearBonds() {
    NimBLEDevice::deleteAllBonds();
}
